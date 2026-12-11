//go:build darwin
// +build darwin

package process

import (
	"bytes"
	"os"
	"os/exec"
	"strings"
	"syscall"
	"testing"

	"github.com/TencentBlueKing/bk-ci/agent/src/pkg/constant"
)

func TestElevateAndReset_Darwin(t *testing.T) {
	// 非 root 下应优雅降级不 panic，root 下应成功提权。
	ElevateCurrentProcess()

	ResetChildProcessPriority(0, false)
	ResetChildProcessPriority(-1, true)

	cmd := exec.Command("sleep", "1")
	cmd.SysProcAttr = &syscall.SysProcAttr{Setpgid: true}
	if err := StartCmd(cmd); err != nil {
		t.Fatalf("start child failed: %v", err)
	}
	defer func() {
		_ = cmd.Process.Kill()
		_ = cmd.Wait()
	}()

	ResetChildProcessPriority(cmd.Process.Pid, true)

	childNice, err := syscall.Getpriority(syscall.PRIO_PROCESS, cmd.Process.Pid)
	if err != nil {
		t.Fatalf("Getpriority child failed: %v", err)
	}
	if childNice < 0 {
		t.Errorf("child nice = %d, expected >= 0 after ResetChildProcessPriority", childNice)
	}
}

// TestStartCmd_RootZeroRace 需要 root 才能构造负 nice 的控制面状态。
func TestStartCmd_RootZeroRace(t *testing.T) {
	if os.Geteuid() != 0 {
		t.Skip("requires root to elevate nice")
	}
	t.Setenv(constant.DevopsAgentDisablePriorityBoost, "")
	orig, _ := syscall.Getpriority(syscall.PRIO_PROCESS, 0)
	defer func() { _ = syscall.Setpriority(syscall.PRIO_PROCESS, 0, orig) }()

	ElevateCurrentProcess()

	var out bytes.Buffer
	cmd := exec.Command("nice")
	cmd.Stdout = &out
	if err := StartCmd(cmd); err != nil {
		t.Fatalf("StartCmd error: %v", err)
	}
	_ = cmd.Wait()
	if got := strings.TrimSpace(out.String()); got != "0" {
		t.Errorf("child nice = %q, want 0 (inherited before reset?)", got)
	}
	if cur, _ := syscall.Getpriority(syscall.PRIO_PROCESS, 0); cur != AgentControlPlaneNice {
		t.Errorf("control plane nice = %d after StartCmd, want restored %d", cur, AgentControlPlaneNice)
	}
}
