//go:build windows

package wintask

import (
	"bytes"
	"encoding/xml"
	"fmt"
	"os/exec"
	"path/filepath"
	"strings"
	"unicode/utf8"

	"golang.org/x/sys/windows"
	"golang.org/x/text/encoding/unicode"
)

const (
	runLevelLeastPrivilege   = "LeastPrivilege"
	runLevelHighestAvailable = "HighestAvailable"
	xmlFalse                 = "false"
)

// Snapshot 保留可回滚的原始任务定义。Current 表示已使用最新启动方式，
// Highest 记录原有运行级别，禁止在迁移时直接覆盖用户的提权设置。
type Snapshot struct {
	text    string
	Current bool
	Highest bool
	Legacy  bool // 仅指已核实属于当前目录的 VBS 任务
}

// Restore 仅在新定义注册成功后调用。原先没有任务时只移除本次创建的任务。
func (s *Snapshot) Restore(name string) error {
	if s == nil {
		return exec.Command("schtasks", "/delete", "/tn", name, "/f").Run()
	}
	return registerXML(name, s.text, true)
}

func Inspect(dir, name string) (Snapshot, error) {
	sid, err := CurrentSID()
	if err != nil {
		return Snapshot{}, err
	}
	data, err := exec.Command("schtasks", "/query", "/tn", name, "/xml").Output()
	if err != nil {
		return Snapshot{}, err
	}
	if bytes.HasPrefix(data, []byte{0xff, 0xfe}) || bytes.HasPrefix(data, []byte{'<', 0}) {
		data, err = unicode.UTF16(unicode.LittleEndian, unicode.UseBOM).NewDecoder().Bytes(data)
		if err != nil {
			return Snapshot{}, err
		}
	}
	if !utf8.Valid(data) {
		return Snapshot{}, fmt.Errorf("cannot decode scheduled task XML")
	}
	return inspectXML(strings.TrimPrefix(string(data), "\ufeff"), dir, sid)
}

func inspectXML(text, dir, sid string) (Snapshot, error) {
	var t struct {
		Principal struct {
			UserID              string `xml:"UserId"`
			LogonType, RunLevel string
		} `xml:"Principals>Principal"`
		Actions []struct{ Command, Arguments, WorkingDirectory string } `xml:"Actions>Exec"`
		Logons  []struct {
			UserID string `xml:"UserId"`
		} `xml:"Triggers>LogonTrigger"`
		Settings struct {
			RestartOnFailure struct {
				Interval string
				Count    int
			}
			Priority                                                    int
			ExecutionTimeLimit, MultipleInstancesPolicy                 string
			DisallowStartIfOnBatteries, StopIfGoingOnBatteries, Enabled string
		}
	}
	// schtasks 的输出已解码，解析时去掉 UTF-16 声明，回滚用的原文仍保留声明。
	doc := text
	if strings.HasPrefix(doc, "<?xml") {
		_, doc, _ = strings.Cut(doc, "?>")
	}
	if err := xml.Unmarshal([]byte(doc), &t); err != nil {
		return Snapshot{}, err
	}
	p := t.Principal
	if p.LogonType != "InteractiveToken" || p.UserID != sid || len(t.Actions) != 1 || len(t.Logons) != 1 || t.Settings.Enabled == xmlFalse {
		return Snapshot{}, fmt.Errorf("not an enabled interactive task for the installing user")
	}
	action := t.Actions[0]
	// 只接管本目录的 Daemon 或两种历史脚本，避免覆盖同名的其他程序或带参数的任务。
	direct := strings.EqualFold(filepath.Clean(action.Command), filepath.Join(dir, "devopsDaemon.exe")) && action.Arguments == ""
	if !direct {
		command := strings.ToLower(filepath.Base(action.Command))
		script := filepath.Clean(strings.Trim(strings.TrimSpace(action.Arguments), `"`))
		if (command != "wscript.exe" && command != "wscript" && command != "cscript.exe" && command != "cscript") ||
			(!strings.EqualFold(script, filepath.Join(dir, "devopsctl.vbs")) &&
				!strings.EqualFold(script, filepath.Join(dir, "devopsctl-task.vbs"))) {
			return Snapshot{}, fmt.Errorf("task action does not belong to this installation")
		}
	}
	// Windows 导出时可能用 DOMAIN\user 表示触发器账户，默认的 LeastPrivilege 则可能省略。
	if p.RunLevel != "" && p.RunLevel != runLevelLeastPrivilege && p.RunLevel != runLevelHighestAvailable {
		return Snapshot{}, fmt.Errorf("unknown task run level: %s", p.RunLevel)
	}
	trigger := t.Logons[0].UserID
	if trigger != "" && trigger != sid {
		user, err := windows.StringToSid(sid)
		if err != nil {
			return Snapshot{}, err
		}
		account, domain, _, err := user.LookupAccount("")
		if err != nil || !strings.EqualFold(trigger, domain+`\`+account) {
			return Snapshot{}, fmt.Errorf("logon trigger belongs to another account")
		}
	}
	settings := t.Settings
	current := direct && strings.EqualFold(filepath.Clean(action.WorkingDirectory), filepath.Clean(dir)) &&
		settings.RestartOnFailure.Interval == "PT1M" && settings.RestartOnFailure.Count == 3 &&
		settings.Priority == 4 && settings.ExecutionTimeLimit == "PT0S" &&
		settings.DisallowStartIfOnBatteries == xmlFalse && settings.StopIfGoingOnBatteries == xmlFalse &&
		settings.MultipleInstancesPolicy == "IgnoreNew" && trigger != ""
	return Snapshot{text: text, Current: current, Highest: p.RunLevel == runLevelHighestAvailable, Legacy: !direct}, nil
}
