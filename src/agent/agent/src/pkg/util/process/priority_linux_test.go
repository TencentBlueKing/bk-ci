//go:build linux
// +build linux

package process

import (
	"bytes"
	"os"
	"os/exec"
	"path/filepath"
	"runtime"
	"syscall"
	"testing"
	"time"

	"github.com/TencentBlueKing/bk-ci/agent/src/pkg/constant"
)

func TestLinuxGetNice(t *testing.T) {
	nice, err := linuxGetNice(syscall.PRIO_PROCESS, 0)
	if err != nil {
		t.Fatalf("linuxGetNice(0) error: %v", err)
	}
	if nice < -20 || nice > 19 {
		t.Errorf("linuxGetNice(0) = %d, out of valid range [-20, 19]", nice)
	}
}

func TestListThreadIDs(t *testing.T) {
	tids, err := listThreadIDs(selfTaskDir)
	if err != nil {
		t.Fatalf("listThreadIDs error: %v", err)
	}
	// Go 运行时至少有 main + sysmon 等多个线程。
	if len(tids) < 2 {
		t.Errorf("listThreadIDs() = %v, expected multiple Go runtime threads", tids)
	}
}

func TestSetThreadsNice_CoversAllThreads(t *testing.T) {
	cur, err := linuxGetNice(syscall.PRIO_PROCESS, 0)
	if err != nil {
		t.Fatalf("linuxGetNice error: %v", err)
	}
	visited := 0
	// 目标值与当前值相同，对测试进程无副作用；用于验证遍历覆盖全部线程且无权限问题。
	changed, err := setThreadsNice(selfTaskDir, cur, func(n int) bool {
		visited++
		return false
	})
	if err != nil {
		t.Fatalf("setThreadsNice error: %v", err)
	}
	if changed != 0 {
		t.Errorf("changed = %d, want 0 when shouldChange always false", changed)
	}
	if visited < 2 {
		t.Errorf("visited %d thread(s), expected all Go runtime threads", visited)
	}
}

func TestReadWriteOOMScoreAdj(t *testing.T) {
	p := filepath.Join(t.TempDir(), "oom_score_adj")
	if err := writeOOMScoreAdj(p, -500); err != nil {
		t.Fatalf("writeOOMScoreAdj error: %v", err)
	}
	got, err := readOOMScoreAdj(p)
	if err != nil {
		t.Fatalf("readOOMScoreAdj error: %v", err)
	}
	if got != -500 {
		t.Errorf("readOOMScoreAdj() = %d, want -500", got)
	}

	if err := os.WriteFile(p, []byte("0\n"), 0644); err != nil {
		t.Fatalf("write newline file: %v", err)
	}
	got, err = readOOMScoreAdj(p)
	if err != nil {
		t.Fatalf("readOOMScoreAdj with newline error: %v", err)
	}
	if got != 0 {
		t.Errorf("readOOMScoreAdj() = %d, want 0", got)
	}
}

func TestResetChildProcessPriority_InvalidPidNoPanic(t *testing.T) {
	ResetChildProcessPriority(0, false)
	ResetChildProcessPriority(-1, true)
}

func TestStartCmd_Unprivileged(t *testing.T) {
	cmd := exec.Command("sleep", "1")
	if err := StartCmd(cmd); err != nil {
		t.Fatalf("StartCmd error: %v", err)
	}
	defer func() { _ = cmd.Process.Kill(); _ = cmd.Wait() }()
	if nice, err := linuxGetNice(syscall.PRIO_PROCESS, cmd.Process.Pid); err == nil && nice < 0 {
		t.Errorf("child nice = %d, want >= 0", nice)
	}
}

// TestStartCmd_PdeathsigChildSurvives 回归用例：StartCmd 不能销毁 fork 线程，
// 否则设置了 Pdeathsig 的子进程（如采集器）会在父线程退出时被立即杀死。
func TestStartCmd_PdeathsigChildSurvives(t *testing.T) {
	cmd := exec.Command("sleep", "5")
	cmd.SysProcAttr = &syscall.SysProcAttr{Pdeathsig: syscall.SIGKILL}
	if err := StartCmd(cmd); err != nil {
		t.Fatalf("StartCmd error: %v", err)
	}
	defer func() { _ = cmd.Process.Kill(); _ = cmd.Wait() }()

	// 促使 runtime 调度/回收线程，给 Pdeathsig 触发的机会。
	for i := 0; i < 20; i++ {
		go func() { runtime.Gosched() }()
	}
	time.Sleep(300 * time.Millisecond)
	if err := cmd.Process.Signal(syscall.Signal(0)); err != nil {
		t.Fatalf("child with Pdeathsig died after StartCmd returned: %v", err)
	}
}

// TestStartCmd_RootZeroRace 需要 root（CAP_SYS_NICE / CAP_SYS_RESOURCE）才能构造控制面提权状态。
func TestStartCmd_RootZeroRace(t *testing.T) {
	if os.Geteuid() != 0 {
		t.Skip("requires root to elevate nice / oom_score_adj")
	}
	t.Setenv(constant.DevopsAgentDisablePriorityBoost, "")
	origScore, _ := readOOMScoreAdj(selfOOMScoreAdjPath)
	defer func() {
		_, _ = setThreadsNice(selfTaskDir, 0, func(int) bool { return true })
		_ = writeOOMScoreAdj(selfOOMScoreAdjPath, origScore)
	}()

	ElevateCurrentProcess()

	tids, _ := listThreadIDs(selfTaskDir)
	for _, tid := range tids {
		if n, err := linuxGetNice(syscall.PRIO_PROCESS, tid); err == nil && n > AgentControlPlaneNice {
			t.Errorf("thread %d nice = %d, want <= %d after elevate", tid, n, AgentControlPlaneNice)
		}
	}

	// 子进程第一时间读取自身值：若存在继承竞态（先继承、后复位），这里会读到负值。
	var out bytes.Buffer
	cmd := exec.Command("sh", "-c", "cat /proc/self/oom_score_adj; nice")
	cmd.Stdout = &out
	if err := StartCmd(cmd); err != nil {
		t.Fatalf("StartCmd error: %v", err)
	}
	if err := cmd.Wait(); err != nil {
		t.Fatalf("child exit error: %v", err)
	}
	if got := out.String(); got != "0\n0\n" {
		t.Errorf("child (oom_score_adj, nice) = %q, want %q", got, "0\n0\n")
	}

	if score, _ := readOOMScoreAdj(selfOOMScoreAdjPath); score != AgentControlPlaneOOMScoreAdj {
		t.Errorf("control plane oom_score_adj = %d after StartCmd, want restored %d", score, AgentControlPlaneOOMScoreAdj)
	}
}

// TestStartCmd_PanicRestoresProtection 回归用例：cmd.Start() panic（如传入 nil）时，
// 临时下调的 oom_score_adj / 线程 nice 必须通过 defer 恢复，控制面不能永久失去保护。
func TestStartCmd_PanicRestoresProtection(t *testing.T) {
	if os.Geteuid() != 0 {
		t.Skip("requires root to elevate nice / oom_score_adj")
	}
	origScore, _ := readOOMScoreAdj(selfOOMScoreAdjPath)
	defer func() {
		_, _ = setThreadsNice(selfTaskDir, 0, func(int) bool { return true })
		_ = writeOOMScoreAdj(selfOOMScoreAdjPath, origScore)
	}()

	t.Setenv(constant.DevopsAgentDisablePriorityBoost, "")
	ElevateCurrentProcess()

	func() {
		defer func() {
			if recover() == nil {
				t.Fatal("StartCmd(nil) should panic")
			}
		}()
		_ = StartCmd(nil)
	}()

	if score, _ := readOOMScoreAdj(selfOOMScoreAdjPath); score != AgentControlPlaneOOMScoreAdj {
		t.Errorf("oom_score_adj = %d after panic, want restored %d", score, AgentControlPlaneOOMScoreAdj)
	}
	if n, err := linuxGetNice(syscall.PRIO_PROCESS, 0); err == nil && n != AgentControlPlaneNice {
		t.Errorf("current thread nice = %d after panic, want restored %d", n, AgentControlPlaneNice)
	}
	// startMu 必须已释放：再次正常启动不能被死锁阻塞。
	cmd := exec.Command("true")
	if err := StartCmd(cmd); err != nil {
		t.Fatalf("StartCmd after panic failed (startMu leaked?): %v", err)
	}
	_ = cmd.Wait()
}

func TestRevertCurrentProcess_RootOnly(t *testing.T) {
	if os.Geteuid() != 0 {
		t.Skip("requires root to construct elevated state")
	}
	origScore, _ := readOOMScoreAdj(selfOOMScoreAdjPath)
	defer func() { _ = writeOOMScoreAdj(selfOOMScoreAdjPath, origScore) }()

	t.Setenv(constant.DevopsAgentDisablePriorityBoost, "")
	ElevateCurrentProcess()
	t.Setenv(constant.DevopsAgentDisablePriorityBoost, "true")
	ElevateCurrentProcess()

	if score, _ := readOOMScoreAdj(selfOOMScoreAdjPath); score != 0 {
		t.Errorf("oom_score_adj = %d after disabled revert, want 0", score)
	}
	tids, _ := listThreadIDs(selfTaskDir)
	for _, tid := range tids {
		if n, err := linuxGetNice(syscall.PRIO_PROCESS, tid); err == nil && n == AgentControlPlaneNice {
			t.Errorf("thread %d nice still %d after disabled revert", tid, n)
		}
	}
}
