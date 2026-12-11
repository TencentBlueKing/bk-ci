//go:build windows
// +build windows

package process

import (
	"os/exec"
	"syscall"
	"testing"

	"golang.org/x/sys/windows"

	"github.com/TencentBlueKing/bk-ci/agent/src/pkg/constant"
)

func stubPriorityClass(t *testing.T, class uint32) {
	t.Helper()
	orig := currentPriorityClass
	currentPriorityClass = func() (uint32, error) { return class, nil }
	t.Cleanup(func() { currentPriorityClass = orig })
}

func TestForceNormalPriorityClass(t *testing.T) {
	tests := []struct {
		name string
		base uint32
		want uint32
	}{
		{"zero_base_sets_normal", 0, windows.NORMAL_PRIORITY_CLASS},
		{"preserves_create_new_console", windows.CREATE_NEW_CONSOLE, windows.CREATE_NEW_CONSOLE | windows.NORMAL_PRIORITY_CLASS},
		{"replaces_above_normal_with_normal", windows.CREATE_NEW_CONSOLE | windows.ABOVE_NORMAL_PRIORITY_CLASS, windows.CREATE_NEW_CONSOLE | windows.NORMAL_PRIORITY_CLASS},
		{"replaces_high_with_normal", windows.HIGH_PRIORITY_CLASS, windows.NORMAL_PRIORITY_CLASS},
		// 调用方显式设置的 IDLE / BELOW_NORMAL / NORMAL 必须原样保留（例如 Windows 采集器刻意 BELOW_NORMAL），
		// 不能被"防继承"反向提权。
		{"keeps_below_normal", windows.BELOW_NORMAL_PRIORITY_CLASS, windows.BELOW_NORMAL_PRIORITY_CLASS},
		{"keeps_below_normal_with_flags", windows.BELOW_NORMAL_PRIORITY_CLASS | windows.CREATE_SUSPENDED,
			windows.BELOW_NORMAL_PRIORITY_CLASS | windows.CREATE_SUSPENDED},
		{"keeps_idle", windows.IDLE_PRIORITY_CLASS, windows.IDLE_PRIORITY_CLASS},
		{"keeps_normal_with_hide_window", windows.NORMAL_PRIORITY_CLASS | windows.CREATE_NO_WINDOW,
			windows.NORMAL_PRIORITY_CLASS | windows.CREATE_NO_WINDOW},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			if got := forceNormalPriorityClass(tt.base); got != tt.want {
				t.Errorf("forceNormalPriorityClass(0x%x) = 0x%x, want 0x%x", tt.base, got, tt.want)
			}
		})
	}
}

func TestShouldForceNormalPriority(t *testing.T) {
	tests := []struct {
		name     string
		class    uint32
		disabled string
		want     bool
	}{
		{"above_normal", windows.ABOVE_NORMAL_PRIORITY_CLASS, "", true},
		{"high", windows.HIGH_PRIORITY_CLASS, "", true},
		{"normal_keeps_default", windows.NORMAL_PRIORITY_CLASS, "", false},
		// 用户刻意以 BELOW_NORMAL 运行 Agent 时，子进程保持继承 BELOW_NORMAL 的原有行为。
		{"below_normal_keeps_inherit", windows.BELOW_NORMAL_PRIORITY_CLASS, "", false},
		{"disabled", windows.ABOVE_NORMAL_PRIORITY_CLASS, "true", false},
	}
	for _, tt := range tests {
		t.Run(tt.name, func(t *testing.T) {
			stubPriorityClass(t, tt.class)
			t.Setenv(constant.DevopsAgentDisablePriorityBoost, tt.disabled)
			if got := shouldForceNormalPriority(); got != tt.want {
				t.Errorf("shouldForceNormalPriority() = %v, want %v", got, tt.want)
			}
		})
	}
}

func TestStartCmd_ForcesNormalWhenElevated(t *testing.T) {
	stubPriorityClass(t, windows.ABOVE_NORMAL_PRIORITY_CLASS)
	t.Setenv(constant.DevopsAgentDisablePriorityBoost, "")

	cmd := exec.Command("cmd.exe", "/c", "exit", "0")
	if err := StartCmd(cmd); err != nil {
		t.Fatalf("StartCmd failed: %v", err)
	}
	_ = cmd.Wait()
	if cmd.SysProcAttr == nil || cmd.SysProcAttr.CreationFlags&windows.NORMAL_PRIORITY_CLASS == 0 {
		t.Errorf("NORMAL_PRIORITY_CLASS not set on child when control plane elevated")
	}
}

// TestStartCmd_KeepsExplicitBelowNormal 回归用例：控制面提权时，采集器等显式以
// BELOW_NORMAL_PRIORITY_CLASS 启动的子进程不得被反向提权为 NORMAL。
func TestStartCmd_KeepsExplicitBelowNormal(t *testing.T) {
	stubPriorityClass(t, windows.ABOVE_NORMAL_PRIORITY_CLASS)
	t.Setenv(constant.DevopsAgentDisablePriorityBoost, "")

	cmd := exec.Command("cmd.exe", "/c", "exit", "0")
	cmd.SysProcAttr = &syscall.SysProcAttr{
		HideWindow:    true,
		CreationFlags: windows.BELOW_NORMAL_PRIORITY_CLASS | windows.CREATE_SUSPENDED,
	}
	// 不真正启动（CREATE_SUSPENDED 需要后续恢复），只验证 StartCmd 对 CreationFlags 的改写结果。
	prepareCreationFlags(cmd)
	if got := cmd.SysProcAttr.CreationFlags & winPriorityClassMask; got != windows.BELOW_NORMAL_PRIORITY_CLASS {
		t.Errorf("priority class = 0x%x, want BELOW_NORMAL preserved", got)
	}
	if cmd.SysProcAttr.CreationFlags&windows.CREATE_SUSPENDED == 0 {
		t.Error("CREATE_SUSPENDED must be preserved")
	}
}

func TestElevateAndRevert_Windows(t *testing.T) {
	h := windows.CurrentProcess()
	orig, err := windows.GetPriorityClass(h)
	if err != nil {
		t.Fatalf("GetPriorityClass failed: %v", err)
	}
	defer func() {
		_ = windows.SetPriorityClass(h, orig)
	}()

	if err := windows.SetPriorityClass(h, windows.NORMAL_PRIORITY_CLASS); err != nil {
		t.Fatalf("reset priority to NORMAL failed: %v", err)
	}

	t.Setenv(constant.DevopsAgentDisablePriorityBoost, "")
	ElevateCurrentProcess()
	got, err := windows.GetPriorityClass(h)
	if err != nil {
		t.Fatalf("GetPriorityClass after elevate failed: %v", err)
	}
	if got != windows.ABOVE_NORMAL_PRIORITY_CLASS {
		t.Errorf("priority class = 0x%x, want ABOVE_NORMAL_PRIORITY_CLASS (0x%x)", got, windows.ABOVE_NORMAL_PRIORITY_CLASS)
	}

	t.Setenv(constant.DevopsAgentDisablePriorityBoost, "true")
	ElevateCurrentProcess()
	got, _ = windows.GetPriorityClass(h)
	if got != windows.NORMAL_PRIORITY_CLASS {
		t.Errorf("priority class = 0x%x after disabled revert, want NORMAL", got)
	}
}
