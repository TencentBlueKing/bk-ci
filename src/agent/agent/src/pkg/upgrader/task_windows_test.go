//go:build windows

package upgrader

import (
	"os"
	"testing"

	"github.com/TencentBlueKing/bk-ci/agent/src/pkg/util/wintask"
)

func TestShouldUpgradeTask(t *testing.T) {
	for _, tt := range []struct {
		start  wintask.StartType
		marker string
		want   bool
	}{
		{wintask.TaskStart, "TASK", true},
		{wintask.TaskStart, "", true},
		{wintask.TaskStart, "SESSION", false},
		{wintask.TaskStart, "SERVICE", false},
		{wintask.TaskStart, "unknown", false},
		{wintask.ServiceStart, "SESSION", false},
		{wintask.ServiceStart, "SERVICE", false},
		{wintask.ServiceStart, "TASK", false},
		{wintask.ManualStart, "TASK", false},
	} {
		if got := shouldUpgradeTask(tt.start, tt.marker); got != tt.want {
			t.Errorf("start %s marker %q: got %v, want %v", tt.start, tt.marker, got, tt.want)
		}
	}
}

// 混合版本升级时，旧控制台版 Daemon 不应触发自动迁移。用当前测试程序模拟普通控制台程序。
func TestRejectConsoleDaemon(t *testing.T) {
	testExe, err := os.Executable()
	if err != nil {
		t.Fatal(err)
	}
	if err := checkDesktopDaemon(testExe); err == nil {
		t.Fatal("console binary unexpectedly accepted")
	}
}
