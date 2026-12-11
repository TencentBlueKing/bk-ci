//go:build darwin
// +build darwin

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
	"os/exec"
	"sync"
	"syscall"

	"github.com/TencentBlueKing/bk-ci/agent/src/pkg/common/logs"
)

// startMu 串行化 StartCmd 中"临时调回自身 nice -> fork -> 恢复"的过程，避免并发启动交叉恢复。
var startMu sync.Mutex

// macOS 通过 libSystem getpriority 直接返回标准 nice 值（-20..20），且 nice 为进程级属性（作用于全部线程）。
func darwinGetNice(which, who int) (int, error) {
	return syscall.Getpriority(which, who)
}

func elevateCurrentProcess() {
	curNice, err := darwinGetNice(syscall.PRIO_PROCESS, 0)
	if err == nil && curNice <= AgentControlPlaneNice {
		logs.Infof("current process nice already elevated: %d", curNice)
		return
	}
	if err := syscall.Setpriority(syscall.PRIO_PROCESS, 0, AgentControlPlaneNice); err != nil {
		if errors.Is(err, syscall.EACCES) || errors.Is(err, syscall.EPERM) {
			logs.Infof("skip elevating process nice to %d (insufficient privilege): %v", AgentControlPlaneNice, err)
			return
		}
		logs.WithError(err).Warnf("elevate current process nice to %d failed", AgentControlPlaneNice)
		return
	}
	logs.Infof("elevated current process nice to %d", AgentControlPlaneNice)
}

// revertCurrentProcess 在禁用开关打开时，把恰好等于控制面目标值的 nice 撤销回 0（调高 nice 无需特权）。
func revertCurrentProcess() {
	cur, err := darwinGetNice(syscall.PRIO_PROCESS, 0)
	if err != nil || cur != AgentControlPlaneNice {
		return
	}
	if err := syscall.Setpriority(syscall.PRIO_PROCESS, 0, 0); err != nil {
		logs.WithError(err).Warn("revert process nice to 0 failed")
		return
	}
	logs.Infof("reverted process nice from %d to 0", AgentControlPlaneNice)
}

// StartCmd 以普通优先级启动子进程，零竞态阻断其继承控制面的负 nice：
// 持锁临时把自身 nice 调回 0 -> fork -> 恢复原值（恢复需要 root；能处于负 nice 说明本身就是 root 场景）。
// 控制面降级的窗口仅为一次 fork 的耗时；恢复失败时仅告警，控制面退化为 0。
// 禁用开关打开时等价于 cmd.Start()。
func StartCmd(cmd *exec.Cmd) error {
	if PriorityBoostDisabled() {
		return cmd.Start()
	}

	startMu.Lock()
	defer startMu.Unlock()

	orig, err := darwinGetNice(syscall.PRIO_PROCESS, 0)
	if err != nil || orig >= 0 {
		return cmd.Start()
	}
	if err := syscall.Setpriority(syscall.PRIO_PROCESS, 0, 0); err != nil {
		logs.WithError(err).Warn("temporarily lower process nice before fork failed")
		return cmd.Start()
	}
	// defer 保证 cmd.Start() panic 时也会恢复（LIFO：先恢复 nice，再释放 startMu）。
	defer func() {
		if err := syscall.Setpriority(syscall.PRIO_PROCESS, 0, orig); err != nil {
			logs.WithError(err).Warnf("restore process nice to %d after fork failed, control plane priority lost", orig)
		}
	}()
	return cmd.Start()
}

// ResetChildProcessPriority 是 StartCmd 之外的兜底：以子进程（及进程组）自身的实际 nice 为准，
// 若 < 0 则复位为 0。禁用开关打开时不做任何处理。
func ResetChildProcessPriority(pid int, isProcessGroup bool) {
	if pid <= 0 || PriorityBoostDisabled() {
		return
	}
	if nice, err := darwinGetNice(syscall.PRIO_PROCESS, pid); err == nil && nice < 0 {
		if err := syscall.Setpriority(syscall.PRIO_PROCESS, pid, 0); err != nil && !errors.Is(err, syscall.ESRCH) {
			logs.WithError(err).Warnf("reset child pid=%d nice to 0 failed", pid)
		}
	}
	if isProcessGroup {
		if nice, err := darwinGetNice(syscall.PRIO_PGRP, pid); err == nil && nice < 0 {
			if err := syscall.Setpriority(syscall.PRIO_PGRP, pid, 0); err != nil && !errors.Is(err, syscall.ESRCH) {
				logs.WithError(err).Warnf("reset child pgid=%d nice to 0 failed", pid)
			}
		}
	}
}
