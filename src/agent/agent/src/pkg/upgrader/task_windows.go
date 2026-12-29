//go:build windows

package upgrader

import (
	"debug/pe"
	"errors"
	"fmt"
	"os"
	"os/exec"
	"path/filepath"
	"strings"
	"time"

	"github.com/shirou/gopsutil/v4/process"
	"golang.org/x/sys/windows"

	"github.com/TencentBlueKing/bk-ci/agent/src/pkg/common/logs"
	"github.com/TencentBlueKing/bk-ci/agent/src/pkg/util/wintask"
)

// 迁移沿用正在执行升级的桌面会话，绝不猜测其他用户。服务账户由 wintask.CurrentSID 拒绝。
func upgradeSession() (uint32, error) {
	var id uint32
	if err := windows.ProcessIdToSessionId(uint32(os.Getpid()), &id); err != nil {
		return 0, err
	}
	if id == 0 {
		return 0, errors.New("upgrader is not in a user session")
	}
	return id, nil
}

// 新 Daemon 会在写 PID 前等待升级锁。用实际进程路径和会话确认启动，避免将旧 PID 或 /run 成功误判为启动成功。
func desktopDaemon(dir string, session uint32) *process.Process {
	procs, err := process.Processes()
	if err != nil {
		return nil
	}
	for _, p := range procs {
		if name, _ := p.Name(); !strings.EqualFold(name, "devopsDaemon.exe") {
			continue
		}
		var id uint32
		if windows.ProcessIdToSessionId(uint32(p.Pid), &id) != nil || id != session {
			continue
		}
		if path, err := p.Exe(); err == nil && strings.EqualFold(filepath.Clean(path), filepath.Join(dir, "devopsDaemon.exe")) {
			return p
		}
	}
	return nil
}

func startDesktopTask(dir, name string, session uint32) error {
	if out, err := exec.Command("schtasks", "/run", "/tn", name).CombinedOutput(); err != nil {
		return fmt.Errorf("run task %s: %w (%s)", name, err, strings.TrimSpace(string(out)))
	}
	deadline := time.Now().Add(10 * time.Second)
	for time.Now().Before(deadline) {
		if p := desktopDaemon(dir, session); p != nil {
			time.Sleep(300 * time.Millisecond)
			if alive, _ := p.IsRunning(); alive {
				return nil
			}
		}
		time.Sleep(200 * time.Millisecond)
	}
	return fmt.Errorf("desktop daemon did not start in session %d", session)
}

// checkDesktopDaemon 在仅更新 Agent 或混合版本包时避免把旧控制台版 Daemon 直接暴露到桌面。
// 仅迁移时校验一次，无法识别时保留原来的任务，等下一次完整升级。
func checkDesktopDaemon(path string) error {
	file, err := pe.Open(path)
	if err != nil {
		return err
	}
	defer file.Close()
	switch header := file.OptionalHeader.(type) {
	case *pe.OptionalHeader32:
		if header.Subsystem == pe.IMAGE_SUBSYSTEM_WINDOWS_GUI {
			return nil
		}
	case *pe.OptionalHeader64:
		if header.Subsystem == pe.IMAGE_SUBSYSTEM_WINDOWS_GUI {
			return nil
		}
	}
	return errors.New("daemon is not a Windows GUI executable")
}

// 早期的计划任务没有安装标记。已有标记和本机注册类型不一致时不改动启动方式。
func shouldUpgradeTask(start wintask.StartType, marker string) bool {
	return start == wintask.TaskStart && (marker == "" || marker == "TASK")
}

// 只有旧版 VBS 任务需要重写。替换 Daemon 后要通过任务名启动新定义，不能再用旧的 COM 对象。
// 仅替换 Agent 时让原 Daemon 继续运行，更新的任务在下次登录时生效。
func upgradeTask(dir, name string, restart bool) error {
	session, err := upgradeSession()
	if err != nil {
		return err
	}
	previous, err := wintask.Inspect(dir, name)
	if err != nil {
		return err
	}
	if previous.Legacy {
		if err := checkDesktopDaemon(filepath.Join(dir, "devopsDaemon.exe")); err != nil {
			return err
		}
		if err := wintask.Register(dir, name, &previous); err != nil {
			return err
		}
	}
	if restart {
		if err := startDesktopTask(dir, name, session); err != nil {
			if previous.Legacy {
				return wintask.WithRollbackError(err, previous.Restore(name))
			}
			return err
		}
	}
	if previous.Legacy {
		logs.Info("migrated legacy logon task to native desktop daemon")
	}
	return nil
}
