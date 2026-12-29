//go:build windows
// +build windows

package agentcli

import (
	"fmt"
	"os"
	"os/exec"
	"path/filepath"
	"testing"
	"time"

	"github.com/TencentBlueKing/bk-ci/agent/src/pkg/util/wintask"
)

func TestInvalidInstallPreservesMode(t *testing.T) {
	dir := t.TempDir()
	writeInstallType(dir, "TASK")
	for _, args := range [][]string{{"session", "--auto-logon"}, {"task", "other-user"}, {"invalid"}} {
		if err := handleInstall(dir, args); err == nil || readInstallMode(dir) != "TASK" {
			t.Errorf("unexpected install result for %v: %v", args, err)
		}
	}
}

func TestInstallTaskMissingDaemonPreservesServiceMode(t *testing.T) {
	dir := t.TempDir()
	if err := os.WriteFile(filepath.Join(dir, ".agent.properties"), []byte("devops.agent.id=test-missing-daemon\n"), 0600); err != nil {
		t.Fatal(err)
	}
	for _, mode := range []string{"SESSION", "SERVICE"} {
		writeInstallType(dir, mode)
		if err := handleInstall(dir, []string{"task"}); !os.IsNotExist(err) {
			t.Fatalf("expected missing daemon error, got %v", err)
		}
		if got := readInstallTypeFile(dir); got != mode {
			t.Fatalf("failed task installation changed %s to %s", mode, got)
		}
	}
}

// 在临时目录注册独立任务，验证同名实例互不覆盖，提交标记失败也不能替换旧任务。
// 测试仅操作注册信息，不启动 Agent，不修改系统的自动登录配置。
func TestRegisterTaskOwnership(t *testing.T) {
	if os.Getenv("BKCI_MIGRATION_TEST_DESKTOP_ID") == "" {
		t.Skip("requires Windows Task Scheduler")
	}
	dir := t.TempDir()
	name := fmt.Sprintf("devops_agent_test_%d_%d", os.Getpid(), time.Now().UnixNano())
	action := "wscript.exe \"" + filepath.Join(dir, "devopsctl.vbs") + "\""
	if out, err := exec.Command("schtasks", "/create", "/tn", name, "/sc", "onlogon", "/tr", action).CombinedOutput(); err != nil {
		t.Fatalf("register fixture: %v %s", err, out)
	}
	defer exec.Command("schtasks", "/delete", "/tn", name, "/f").Run()
	checkOriginal := func() {
		t.Helper()
		if task, err := wintask.Inspect(dir, name); err != nil || task.Current {
			t.Fatalf("legacy task lost: %v", err)
		}
	}
	checkOriginal()
	if err := registerTask(t.TempDir(), name); err == nil {
		t.Fatal("overwrote a task belonging to a different installation")
	}
	checkOriginal()

	// Windows 打开的只读句柄禁止替换标记，模拟注册成功后本地写入失败。
	marker := filepath.Join(dir, installTypeFile)
	if err := os.WriteFile(marker, []byte(modeTaskUpper), 0600); err != nil {
		t.Fatal(err)
	}
	f, err := os.Open(marker)
	if err != nil {
		t.Fatal(err)
	}
	defer f.Close()
	if err := registerTask(dir, name); err == nil {
		t.Fatal("expected install marker write failure")
	}
	checkOriginal()
}
