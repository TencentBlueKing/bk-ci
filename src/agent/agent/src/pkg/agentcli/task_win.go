//go:build windows

package agentcli

import (
	"bytes"
	"errors"
	"fmt"
	"os"
	"path/filepath"
	"strings"

	"golang.org/x/sys/windows"
	"golang.org/x/sys/windows/svc"

	"github.com/TencentBlueKing/bk-ci/agent/src/pkg/util/fileutil"
	"github.com/TencentBlueKing/bk-ci/agent/src/pkg/util/wintask"
)

func installTask(workDir string) error {
	name, err := getServiceName(workDir)
	if err != nil {
		return err
	}
	if _, err := os.Stat(filepath.Join(workDir, daemonBinary())); err != nil {
		return err
	}
	prepareWorkDir(workDir)
	if err := registerTask(workDir, name); err != nil {
		return err
	}
	stopProcesses(workDir)
	printStep(msgf("Registered logon task %s for current user", "已为当前用户注册登录计划任务 %s", name))
	if err := startSchtasks(name); err != nil {
		printWarn(err.Error())
	}
	return nil
}

// registerTask 只覆盖已核实的任务。注册、标记和服务切换都成功后，调用方才停止旧任务实例。
// 当前没有桌面会话时仍可安装，能否立即启动不作为提交条件。
func registerTask(dir, name string) (err error) {
	var previous *wintask.Snapshot
	if schtasksExists(name) {
		task, err := wintask.Inspect(dir, name)
		if err != nil {
			return fmt.Errorf("refuse to replace task %s: %w", name, err)
		}
		previous = &task
	}
	service, err := wintask.OpenDesktopService(dir, name)
	if err != nil && !errors.Is(err, windows.ERROR_SERVICE_DOES_NOT_EXIST) {
		return fmt.Errorf("cannot switch service %s to task: %w", name, err)
	}
	if service != nil {
		defer service.Close()
	}
	marker := filepath.Join(dir, installTypeFile)
	original, readErr := os.ReadFile(marker)
	if readErr != nil && !os.IsNotExist(readErr) {
		return readErr
	}
	if err = wintask.Register(dir, name, previous); err != nil {
		return err
	}
	// 不提前结束原任务。后续切换失败时恢复原定义，或仅删除本次新建的任务。
	stopped := false
	defer func() {
		if err == nil {
			return
		}
		err = wintask.WithRollbackError(err, previous.Restore(name))
		if stopped {
			if startErr := service.Start(); startErr != nil {
				err = wintask.WithRollbackError(err, startErr)
			} else {
				err = wintask.WithRollbackError(err, wintask.WaitServiceState(service, svc.Running))
			}
		}
	}()
	if service != nil {
		if _, err = service.Control(svc.Stop); err == nil {
			stopped = true
			if err = wintask.WaitServiceState(service, svc.Stopped); err != nil {
				return err
			}
		} else if !errors.Is(err, windows.ERROR_SERVICE_NOT_ACTIVE) {
			return err
		}
	}
	if err = fileutil.AtomicWriteFile(marker, strings.NewReader(modeTaskUpper), 0600); err != nil {
		return err
	}
	if service != nil {
		if err = service.Delete(); err != nil {
			if os.IsNotExist(readErr) {
				return wintask.WithRollbackError(err, os.Remove(marker))
			}
			return wintask.WithRollbackError(err, fileutil.AtomicWriteFile(marker, bytes.NewReader(original), 0600))
		}
	}
	if previous != nil {
		endScheduledTask(dir, name)
	}
	return nil
}
