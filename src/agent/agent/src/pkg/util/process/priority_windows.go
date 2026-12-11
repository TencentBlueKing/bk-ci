//go:build windows
// +build windows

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
	"os/exec"
	"syscall"

	"golang.org/x/sys/windows"

	"github.com/TencentBlueKing/bk-ci/agent/src/pkg/common/logs"
)

const winPriorityClassMask = uint32(
	windows.IDLE_PRIORITY_CLASS |
		windows.BELOW_NORMAL_PRIORITY_CLASS |
		windows.NORMAL_PRIORITY_CLASS |
		windows.ABOVE_NORMAL_PRIORITY_CLASS |
		windows.HIGH_PRIORITY_CLASS |
		windows.REALTIME_PRIORITY_CLASS,
)

// currentPriorityClass 便于单测替换。
var currentPriorityClass = func() (uint32, error) {
	return windows.GetPriorityClass(windows.CurrentProcess())
}

func isElevatedPriorityClass(class uint32) bool {
	return class == windows.ABOVE_NORMAL_PRIORITY_CLASS ||
		class == windows.HIGH_PRIORITY_CLASS ||
		class == windows.REALTIME_PRIORITY_CLASS
}

func elevateCurrentProcess() {
	cur, err := currentPriorityClass()
	if err == nil && isElevatedPriorityClass(cur) {
		logs.Infof("current process priority class already elevated: 0x%x", cur)
		return
	}

	if err := windows.SetPriorityClass(windows.CurrentProcess(), windows.ABOVE_NORMAL_PRIORITY_CLASS); err != nil {
		logs.WithError(err).Warn("elevate current process priority to ABOVE_NORMAL_PRIORITY_CLASS failed, continuing with default")
		return
	}
	logs.Info("elevated current process priority to ABOVE_NORMAL_PRIORITY_CLASS")
}

// revertCurrentProcess 在禁用开关打开时，把恰好等于控制面目标值的 ABOVE_NORMAL 撤销回 NORMAL。
func revertCurrentProcess() {
	cur, err := currentPriorityClass()
	if err != nil || cur != windows.ABOVE_NORMAL_PRIORITY_CLASS {
		return
	}
	if err := windows.SetPriorityClass(windows.CurrentProcess(), windows.NORMAL_PRIORITY_CLASS); err != nil {
		logs.WithError(err).Warn("revert process priority class to NORMAL failed")
		return
	}
	logs.Info("reverted process priority class from ABOVE_NORMAL to NORMAL")
}

func shouldForceNormalPriority() bool {
	if PriorityBoostDisabled() {
		return false
	}
	cur, err := currentPriorityClass()
	return err == nil && isElevatedPriorityClass(cur)
}

// forceNormalPriorityClass 仅在两种情况下改写优先级：
//   - 调用方未指定任何优先级标志 → 显式补上 NORMAL（CreateProcess 的默认值本身就是 NORMAL）；
//   - 调用方指定了提权优先级（ABOVE_NORMAL / HIGH / REALTIME）→ 替换为 NORMAL。
//
// 调用方显式指定的 IDLE / BELOW_NORMAL / NORMAL 原样保留：例如 Windows 采集器刻意以
// BELOW_NORMAL_PRIORITY_CLASS 启动（观测组件不应抢占构建资源），不能被"防继承"反向提权。
func forceNormalPriorityClass(base uint32) uint32 {
	priority := base & winPriorityClassMask
	switch {
	case priority == 0:
		return base | windows.NORMAL_PRIORITY_CLASS
	case isElevatedPriorityClass(priority):
		return (base &^ winPriorityClassMask) | windows.NORMAL_PRIORITY_CLASS
	default:
		return base
	}
}

// StartCmd 以普通优先级启动子进程（worker-agent.jar 及其衍生构建/压测进程、pipeline 脚本等）。
//
// 注意 CreateProcess 的继承语义：未指定优先级标志时子进程默认为 NORMAL_PRIORITY_CLASS，
// 只有父进程为 IDLE / BELOW_NORMAL 时才会继承父进程的优先级；ABOVE_NORMAL/HIGH 本身不会被继承。
// 因此这里是纵深防御：仅当控制面确实处于提权状态（且未禁用）时才强制 NORMAL
// （见 forceNormalPriorityClass：调用方显式设置的 IDLE / BELOW_NORMAL 会被尊重）。
// 其余情况不改动 CreationFlags，保留"用户刻意以 BELOW_NORMAL 运行 Agent 时子进程同样低优先级"的原有行为。
func StartCmd(cmd *exec.Cmd) error {
	prepareCreationFlags(cmd)
	return cmd.Start()
}

// prepareCreationFlags 把"防继承"规则应用到 cmd.SysProcAttr.CreationFlags 上，不启动进程（便于单测）。
func prepareCreationFlags(cmd *exec.Cmd) {
	if !shouldForceNormalPriority() {
		return
	}
	if cmd.SysProcAttr == nil {
		cmd.SysProcAttr = &syscall.SysProcAttr{}
	}
	cmd.SysProcAttr.CreationFlags = forceNormalPriorityClass(cmd.SysProcAttr.CreationFlags)
}
