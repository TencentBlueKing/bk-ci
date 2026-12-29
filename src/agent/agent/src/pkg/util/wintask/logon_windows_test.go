//go:build windows
// +build windows

package wintask

import (
	"strings"
	"testing"
)

// 新任务直接指定 Daemon 路径，支持中文、空格和 XML 特殊字符，且不能再依赖脚本宿主。
func TestLogonTaskXML(t *testing.T) {
	const sid = "S-1-5-21-123-456-789-1001"
	got := logonTaskXML(sid, `D:\构建 & CI`, false)
	if strings.Count(got, "<UserId>"+sid+"</UserId>") != 2 {
		t.Fatal("trigger and principal must use installer SID")
	}
	for _, want := range []string{
		"<Priority>4</Priority>",
		"<LogonType>InteractiveToken</LogonType>",
		"<RunLevel>LeastPrivilege</RunLevel>",
		"<ExecutionTimeLimit>PT0S</ExecutionTimeLimit>",
		"<MultipleInstancesPolicy>IgnoreNew</MultipleInstancesPolicy>",
		"<RestartOnFailure><Interval>PT1M</Interval><Count>3</Count></RestartOnFailure>",
		`<Command>D:\构建 &amp; CI\devopsDaemon.exe</Command>`,
		`<WorkingDirectory>D:\构建 &amp; CI</WorkingDirectory>`,
	} {
		if !strings.Contains(got, want) {
			t.Errorf("missing %s", want)
		}
	}
	if strings.Contains(got, "script") || strings.Contains(got, ".vbs") || strings.Contains(got, "<Arguments>") {
		t.Fatalf("unexpected launcher: %s", got)
	}
}

// 系统导出时可能省略默认权限。未按预期设置的本机任务可以修复，其他用户或用途的任务不可接管。
func TestInspectLogonTask(t *testing.T) {
	const sid = "S-1-5-21-123-456-789-1001"
	const dir = `C:\构建 & CI`
	text := logonTaskXML(sid, dir, false)
	for _, tt := range []struct {
		name, from, to  string
		current, reject bool
	}{
		{"current", "noop", "", true, false},
		{"default run level", "<RunLevel>LeastPrivilege</RunLevel>", "", true, false},
		{"old priority", "<Priority>4", "<Priority>7", false, false},
		{"wrong working directory", "<WorkingDirectory>C:", "<WorkingDirectory>D:", false, false},
		{"no recovery", "<RestartOnFailure><Interval>PT1M</Interval><Count>3</Count></RestartOnFailure>", "", false, false},
		{"unexpected arguments", "</Command>", "</Command><Arguments>version</Arguments>", false, true},
		{"different owner", sid, "S-1-5-18", false, true},
		{"different directory", "构建", "other", false, true},
		{"wrong logon", "InteractiveToken", "Password", false, true},
		{"disabled", "<Settings>", "<Settings><Enabled>false</Enabled>", false, true},
	} {
		t.Run(tt.name, func(t *testing.T) {
			task, err := inspectXML(strings.ReplaceAll(text, tt.from, tt.to), dir, sid)
			if (err != nil) != tt.reject || task.Current != tt.current || task.Legacy {
				t.Errorf("current=%v legacy=%v error=%v", task.Current, task.Legacy, err)
			}
		})
	}
}

// 识别两个历史任务版本，但不能将同名目录以外的脚本或任意其他脚本迁移为 Daemon。
func TestInspectLegacyTask(t *testing.T) {
	const sid = "S-1-5-21-123-456-789-1001"
	const dir = `D:\Agent`
	for _, tt := range []struct {
		host, script    string
		highest, reject bool
	}{
		{"wscript.exe", `D:\Agent\devopsctl.vbs`, true, false},
		{"cscript", `D:\Agent\devopsctl.vbs`, false, false},
		{`%SystemRoot%\System32\wscript.exe`, `D:\Agent\devopsctl-task.vbs`, false, false},
		{"cmd.exe", `D:\Agent\devopsctl.vbs`, true, true},
		{"wscript.exe", `D:\Other\devopsctl.vbs`, true, true},
		{"wscript.exe", `D:\Agent\other.vbs`, true, true},
	} {
		latest := logonTaskXML(sid, dir, tt.highest)
		text := strings.Replace(latest, `<Command>D:\Agent\devopsDaemon.exe</Command>`,
			"<Command>"+tt.host+`</Command><Arguments>"`+tt.script+`"</Arguments>`, 1)
		previous, err := inspectXML(text, dir, sid)
		if tt.reject {
			if err == nil {
				t.Errorf("unexpectedly adopted task %s %s", tt.host, tt.script)
			}
			continue
		}
		if err != nil || !previous.Legacy || previous.Current || previous.Highest != tt.highest || previous.text != text {
			t.Errorf("wrong legacy snapshot for %s: %+v %v", tt.script, previous, err)
		}
		updated, err := inspectXML(logonTaskXML(sid, dir, previous.Highest), dir, sid)
		if err != nil || updated.Legacy || !updated.Current || updated.Highest != tt.highest {
			t.Errorf("wrong migrated task for %s: %+v %v", tt.script, updated, err)
		}
	}
}
