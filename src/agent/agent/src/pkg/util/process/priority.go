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
	"os"
	"strings"

	"github.com/TencentBlueKing/bk-ci/agent/src/pkg/common/logs"
	"github.com/TencentBlueKing/bk-ci/agent/src/pkg/constant"
)

const (
	// AgentControlPlaneNice 是 Agent/Daemon 在类 Unix 系统上使用的控制面 nice 目标值。
	// 比普通构建进程(0)高一档，既保护心跳保活又不抢占内核关键线程。
	AgentControlPlaneNice = -5

	// AgentControlPlaneOOMScoreAdj 是 Linux 上 Agent/Daemon 的 OOM 保护目标值。
	// 内存打爆时优先淘汰构建工作负载，避免 OOM Killer 误杀控制面。
	AgentControlPlaneOOMScoreAdj = -500
)

// PriorityBoostDisabled 判断是否通过进程环境变量显式禁用了控制面优先级保护。
// 只读进程自身环境变量（含 Agent 加载的 .env），不受服务端下发的构建环境变量影响。
func PriorityBoostDisabled() bool {
	return strings.EqualFold(strings.TrimSpace(os.Getenv(constant.DevopsAgentDisablePriorityBoost)), "true")
}

// ElevateCurrentProcess 尝试提升当前控制面进程（Daemon/Agent）的调度优先级与 OOM 保护等级。
// 权限不足时优雅降级，不阻断进程启动。
//
// 禁用开关打开时不仅跳过提权，还会把"恰好等于本功能目标值"的设置撤销回默认值
// （来源可能是 systemd unit / launchd plist 模板，或父进程 Daemon 的提权被继承），
// 让禁用开关成为真正的逃生通道；与目标值不同的设置（如 k8s、管理员手工配置）保持不动。
func ElevateCurrentProcess() {
	if PriorityBoostDisabled() {
		logs.Infof("process priority boost disabled by %s, revert control plane priority if inherited",
			constant.DevopsAgentDisablePriorityBoost)
		revertCurrentProcess()
		return
	}
	elevateCurrentProcess()
}
