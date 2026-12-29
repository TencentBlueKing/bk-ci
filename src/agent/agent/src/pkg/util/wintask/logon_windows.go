//go:build windows

package wintask

import (
	"bytes"
	"encoding/xml"
	"fmt"
	"os"
	"os/exec"
	"path/filepath"
	"strings"

	"golang.org/x/sys/windows"
	"golang.org/x/text/encoding/unicode"
)

// logonTaskXML 将触发器和交互令牌都绑定到安装用户。优先级 4 避免系统默认的
// 后台 I/O 优先级。任务计划程序直接跟踪无控制台的 Daemon。仅系统判定为任务失败时才重试。
func logonTaskXML(sid, dir string, highest bool) string {
	var path, workDir bytes.Buffer
	_ = xml.EscapeText(&path, []byte(filepath.Join(dir, "devopsDaemon.exe")))
	_ = xml.EscapeText(&workDir, []byte(dir))
	level := runLevelLeastPrivilege
	if highest {
		level = runLevelHighestAvailable
	}
	return fmt.Sprintf(`<?xml version="1.0" encoding="UTF-16"?>
<Task version="1.2" xmlns="http://schemas.microsoft.com/windows/2004/02/mit/task">
  <Triggers><LogonTrigger><UserId>%[1]s</UserId></LogonTrigger></Triggers>
  <Principals><Principal id="Installer">
    <UserId>%[1]s</UserId>
    <LogonType>InteractiveToken</LogonType>
    <RunLevel>%[4]s</RunLevel>
  </Principal></Principals>
  <Settings>
    <MultipleInstancesPolicy>IgnoreNew</MultipleInstancesPolicy>
    <DisallowStartIfOnBatteries>false</DisallowStartIfOnBatteries>
    <StopIfGoingOnBatteries>false</StopIfGoingOnBatteries>
    <ExecutionTimeLimit>PT0S</ExecutionTimeLimit>
    <Priority>4</Priority>
    <RestartOnFailure><Interval>PT1M</Interval><Count>3</Count></RestartOnFailure>
  </Settings>
  <Actions Context="Installer"><Exec>
    <Command>%[2]s</Command>
    <WorkingDirectory>%[3]s</WorkingDirectory>
  </Exec></Actions>
</Task>`, sid, path.String(), workDir.String(), level)
}

// CurrentSID 允许通过 SSH 等非桌面会话预装，但不能把系统服务账户绑定为交互用户。
func CurrentSID() (string, error) {
	user, err := windows.GetCurrentProcessToken().GetTokenUser()
	if err != nil {
		return "", fmt.Errorf("get current SID: %w", err)
	}
	sid := user.User.Sid
	if sid.IsWellKnown(windows.WinLocalSystemSid) || sid.IsWellKnown(windows.WinLocalServiceSid) || sid.IsWellKnown(windows.WinNetworkServiceSid) {
		return "", fmt.Errorf("install task requires a user account, use install service for system accounts")
	}
	return sid.String(), nil
}

// Register 新装和手动切换到 TASK 时使用普通权限。更新已识别的 TASK 才沿用原权限，
// 不修改旧脚本，确保失败时可用原始 XML 回滚。
func Register(dir, name string, previous *Snapshot) error {
	sid, err := CurrentSID()
	if err != nil {
		return err
	}
	dir, err = filepath.Abs(dir)
	if err != nil {
		return err
	}
	highest := previous != nil && previous.Highest
	if err := registerXML(name, logonTaskXML(sid, dir, highest), previous != nil); err != nil {
		return err
	}
	// 回读注册结果。在停掉原服务或重启 Daemon 之前确认身份、启动路径和权限都正确。
	task, err := Inspect(dir, name)
	if err == nil && (!task.Current || task.Highest != highest) {
		err = fmt.Errorf("registered task %s does not match expected settings", name)
	}
	if err != nil {
		return WithRollbackError(err, previous.Restore(name))
	}
	return nil
}

func registerXML(name, text string, replace bool) error {
	data, err := unicode.UTF16(unicode.LittleEndian, unicode.UseBOM).NewEncoder().String(text)
	if err != nil {
		return err
	}
	file, err := os.CreateTemp("", "bkci-task-*.xml")
	if err != nil {
		return err
	}
	defer os.Remove(file.Name())
	_, err = file.WriteString(data)
	closeErr := file.Close()
	if err != nil {
		return err
	}
	if closeErr != nil {
		return closeErr
	}

	args := []string{"/create", "/tn", name, "/xml", file.Name()}
	if replace {
		args = append(args, "/f")
	}
	cmd := exec.Command("schtasks", args...)
	out, err := cmd.CombinedOutput()
	if err != nil {
		return fmt.Errorf("register task %s: %w (%s)", name, err, strings.TrimSpace(string(out)))
	}
	return nil
}
