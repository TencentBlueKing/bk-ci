//go:build linux
// +build linux

/*
 * Tencent is pleased to support the open source community by making BK-CI 蓝鲸持续集成平台 available.
 *
 * Copyright (C) 2019 Tencent.  All rights reserved.
 *
 * BK-CI 蓝鲸持续集成平台 is licensed under the MIT license.
 *
 * A copy of the MIT License is included in this file.
 *
 *
 * Terms of the MIT License:
 * ---------------------------------------------------
 * Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated
 * documentation files (the "Software"), to deal in the Software without restriction, including without limitation the
 * rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the Software, and to
 * permit persons to whom the Software is furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all copies or substantial portions of
 * the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT
 * LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN
 * NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY,
 * WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE
 * SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
 */

package process

import (
	"errors"
	"fmt"
	"os"
	"os/exec"
	"runtime"
	"strconv"
	"strings"
	"sync"
	"syscall"

	"github.com/TencentBlueKing/bk-ci/agent/src/pkg/common/logs"
)

const (
	selfOOMScoreAdjPath = "/proc/self/oom_score_adj"
	selfTaskDir         = "/proc/self/task"
	// maxThreadPasses 遍历线程的最大轮数：遍历期间 Go runtime 可能新建线程，
	// 新线程继承创建者线程的 nice，多轮直到某一轮没有任何线程需要调整即收敛。
	maxThreadPasses = 5
)

// startMu 串行化 StartCmd 中"临时改动自身 OOM 分数 -> fork -> 恢复"的过程，避免并发启动交叉恢复。
var startMu sync.Mutex

// linuxGetNice 返回指定线程/进程当前的 nice 值（-20..19）。
// 注意：Linux 原始 getpriority(2) 系统调用返回 20 - nice（范围 1..40），
// Go 的 syscall.Getpriority 直接透传该值，因此需用 20 - raw 还原为标准 nice。
// who=0 表示调用线程（Linux 下 nice 是线程级属性）。
func linuxGetNice(which, who int) (int, error) {
	raw, err := syscall.Getpriority(which, who)
	if err != nil {
		return 0, err
	}
	return 20 - raw, nil
}

func readOOMScoreAdj(path string) (int, error) {
	data, err := os.ReadFile(path)
	if err != nil {
		return 0, err
	}
	return strconv.Atoi(strings.TrimSpace(string(data)))
}

func writeOOMScoreAdj(path string, score int) error {
	return os.WriteFile(path, []byte(strconv.Itoa(score)), 0644)
}

func isPermissionErr(err error) bool {
	return errors.Is(err, os.ErrPermission) || errors.Is(err, syscall.EACCES) || errors.Is(err, syscall.EPERM)
}

func listThreadIDs(taskDir string) ([]int, error) {
	entries, err := os.ReadDir(taskDir)
	if err != nil {
		return nil, err
	}
	tids := make([]int, 0, len(entries))
	for _, e := range entries {
		if tid, err := strconv.Atoi(e.Name()); err == nil {
			tids = append(tids, tid)
		}
	}
	return tids, nil
}

// setThreadsNice 对当前进程的所有线程，按 shouldChange 判断后设置为 target。
// Linux/NPTL 下 setpriority(PRIO_PROCESS, 0, n) 只作用于调用线程，Go 进程启动时已存在多个线程，
// 因此必须逐线程设置，否则只有一个随机线程被提权，且 fork 出的子进程继承的是 fork 线程的 nice。
// 返回累计调整的线程数；遇到权限错误立即返回该错误。
func setThreadsNice(taskDir string, target int, shouldChange func(cur int) bool) (int, error) {
	changed := 0
	for pass := 0; pass < maxThreadPasses; pass++ {
		tids, err := listThreadIDs(taskDir)
		if err != nil {
			return changed, err
		}
		passChanged := 0
		for _, tid := range tids {
			cur, err := linuxGetNice(syscall.PRIO_PROCESS, tid)
			if err != nil || !shouldChange(cur) {
				continue // ESRCH：线程已退出
			}
			if err := syscall.Setpriority(syscall.PRIO_PROCESS, tid, target); err != nil {
				if errors.Is(err, syscall.ESRCH) {
					continue
				}
				return changed, err
			}
			passChanged++
		}
		changed += passChanged
		if passChanged == 0 {
			break
		}
	}
	return changed, nil
}

func elevateCurrentProcess() {
	elevateNice()
	elevateOOMScoreAdj()
}

func elevateNice() {
	changed, err := setThreadsNice(selfTaskDir, AgentControlPlaneNice, func(cur int) bool {
		return cur > AgentControlPlaneNice
	})
	switch {
	case err != nil && isPermissionErr(err):
		logs.Infof("skip elevating process nice to %d (insufficient privilege): %v", AgentControlPlaneNice, err)
	case err != nil:
		logs.WithError(err).Warnf("elevate process nice to %d failed", AgentControlPlaneNice)
	case changed == 0:
		logs.Infof("all threads nice already <= %d", AgentControlPlaneNice)
	default:
		logs.Infof("elevated %d thread(s) nice to %d", changed, AgentControlPlaneNice)
	}
}

func elevateOOMScoreAdj() {
	curScore, err := readOOMScoreAdj(selfOOMScoreAdjPath)
	if err == nil && curScore <= AgentControlPlaneOOMScoreAdj {
		logs.Infof("current process oom_score_adj already protected: %d", curScore)
		return
	}
	if err := writeOOMScoreAdj(selfOOMScoreAdjPath, AgentControlPlaneOOMScoreAdj); err != nil {
		if isPermissionErr(err) {
			logs.Infof("skip setting oom_score_adj to %d (insufficient privilege): %v", AgentControlPlaneOOMScoreAdj, err)
			return
		}
		logs.WithError(err).Warnf("set %s to %d failed", selfOOMScoreAdjPath, AgentControlPlaneOOMScoreAdj)
		return
	}
	logs.Infof("set current process oom_score_adj to %d", AgentControlPlaneOOMScoreAdj)
}

// revertCurrentProcess 在禁用开关打开时，把恰好等于控制面目标值的 nice / oom_score_adj 撤销回 0。
// 调高 nice、调高 oom_score_adj 均不需要特权。
func revertCurrentProcess() {
	changed, err := setThreadsNice(selfTaskDir, 0, func(cur int) bool { return cur == AgentControlPlaneNice })
	if err != nil {
		logs.WithError(err).Warn("revert process nice to 0 failed")
	} else if changed > 0 {
		logs.Infof("reverted %d thread(s) nice from %d to 0", changed, AgentControlPlaneNice)
	}

	if cur, err := readOOMScoreAdj(selfOOMScoreAdjPath); err == nil && cur == AgentControlPlaneOOMScoreAdj {
		if err := writeOOMScoreAdj(selfOOMScoreAdjPath, 0); err != nil {
			logs.WithError(err).Warn("revert oom_score_adj to 0 failed")
		} else {
			logs.Infof("reverted oom_score_adj from %d to 0", AgentControlPlaneOOMScoreAdj)
		}
	}
}

// StartCmd 以"普通优先级"启动子进程，零竞态阻断其从控制面继承负 nice / 负 oom_score_adj：
//   - nice 在 Linux 是线程级属性，子进程继承执行 fork 的线程的 nice。
//     这里把当前 goroutine 锁定到 OS 线程，临时把该线程 nice 调回 0 -> fork -> 恢复原值 -> 解锁，
//     子进程从第一条指令起就是 0。
//   - oom_score_adj 是进程级属性：持锁临时把自身调为 0 -> fork -> 立即恢复原值，
//     控制面失去 OOM 保护的窗口仅为一次 fork 的耗时（微秒级）。
//
// 注意：不能采用"锁定线程后不解锁、让 runtime 销毁该线程"的做法。Linux 的 PR_SET_PDEATHSIG
// 是在**父线程**退出时触发的，采集器等子进程设置了 SysProcAttr.Pdeathsig，fork 线程一旦被销毁，
// 子进程会立刻收到信号被杀。因此必须恢复线程 nice 并解锁，让线程继续存活。
//
// 禁用开关打开时等价于 cmd.Start()，保持本功能引入前的行为。
func StartCmd(cmd *exec.Cmd) error {
	if PriorityBoostDisabled() {
		return cmd.Start()
	}

	startMu.Lock()
	defer startMu.Unlock()

	// LockOSThread 支持嵌套计数，调用方已锁定线程时同样安全。
	runtime.LockOSThread()
	defer runtime.UnlockOSThread()

	// defer 保证 cmd.Start() panic（例如传入 nil cmd）时也一定恢复，且 LIFO 顺序为：
	// restoreOOM -> restoreNice -> UnlockOSThread -> startMu.Unlock。
	defer dropThreadNice()()
	defer dropSelfOOMScoreAdj()()
	return cmd.Start()
}

// dropThreadNice 若当前（已锁定的）线程 nice < 0，临时调为 0 并返回恢复函数。
// 恢复（调低 nice）需要 CAP_SYS_NICE：能处于负 nice 通常意味着 root / systemd 场景，恢复会成功；
// 失败时该线程保持 0 回到线程池，仅是控制面少一个提权线程，不会造成泄漏。
func dropThreadNice() func() {
	orig, err := linuxGetNice(syscall.PRIO_PROCESS, 0)
	if err != nil || orig >= 0 {
		return func() {}
	}
	if err := syscall.Setpriority(syscall.PRIO_PROCESS, 0, 0); err != nil {
		logs.WithError(err).Warn("temporarily lower fork thread nice before fork failed")
		return func() {}
	}
	return func() {
		if err := syscall.Setpriority(syscall.PRIO_PROCESS, 0, orig); err != nil {
			logs.WithError(err).Warnf("restore fork thread nice to %d failed", orig)
		}
	}
}

// dropSelfOOMScoreAdj 若自身 oom_score_adj < 0，临时调为 0 并返回恢复函数。
// 恢复（调低）需要 CAP_SYS_RESOURCE，或原值不低于内核记录的 oom_score_adj_min
// （由特权进程 systemd/root 写入时会同步设置 min，因此恢复通常成功）；失败时仅告警，控制面退化为 0。
func dropSelfOOMScoreAdj() func() {
	orig, err := readOOMScoreAdj(selfOOMScoreAdjPath)
	if err != nil || orig >= 0 {
		return func() {}
	}
	if err := writeOOMScoreAdj(selfOOMScoreAdjPath, 0); err != nil {
		logs.WithError(err).Warn("temporarily drop oom_score_adj before fork failed")
		return func() {}
	}
	return func() {
		if err := writeOOMScoreAdj(selfOOMScoreAdjPath, orig); err != nil {
			logs.WithError(err).Warnf("restore oom_score_adj to %d after fork failed, control plane OOM protection lost", orig)
		}
	}
}

// ResetChildProcessPriority 是 StartCmd 之外的兜底：以子进程自身的实际值为准，
// 若其 nice < 0 或 oom_score_adj < 0（例如未经 StartCmd 启动），则复位为 0。
// 将 nice / oom_score_adj 调高至 0 对同 uid 进程不需要特权；runUser 切换用户时 Agent 必为 root，同样可写。
// 禁用开关打开时不做任何处理，保持本功能引入前的行为。
func ResetChildProcessPriority(pid int, isProcessGroup bool) {
	if pid <= 0 || PriorityBoostDisabled() {
		return
	}

	if nice, err := linuxGetNice(syscall.PRIO_PROCESS, pid); err == nil && nice < 0 {
		if err := syscall.Setpriority(syscall.PRIO_PROCESS, pid, 0); err != nil && !errors.Is(err, syscall.ESRCH) {
			logs.WithError(err).Warnf("reset child pid=%d nice to 0 failed", pid)
		}
	}
	if isProcessGroup {
		// PRIO_PGRP 的 getpriority 返回组内最高优先级（最小 nice）。
		if nice, err := linuxGetNice(syscall.PRIO_PGRP, pid); err == nil && nice < 0 {
			if err := syscall.Setpriority(syscall.PRIO_PGRP, pid, 0); err != nil && !errors.Is(err, syscall.ESRCH) {
				logs.WithError(err).Warnf("reset child pgid=%d nice to 0 failed", pid)
			}
		}
	}

	childPath := fmt.Sprintf("/proc/%d/oom_score_adj", pid)
	if score, err := readOOMScoreAdj(childPath); err == nil && score < 0 {
		if err := writeOOMScoreAdj(childPath, 0); err != nil && !errors.Is(err, os.ErrNotExist) && !errors.Is(err, syscall.ESRCH) {
			logs.WithError(err).Warnf("reset child pid=%d oom_score_adj to 0 failed", pid)
		}
	}
}
