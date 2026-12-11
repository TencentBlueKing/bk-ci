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

package constant

import "os"

const (
	DaemonExitCode = 88

	// DevopsAgentEnableNewConsole 如果设为true 则windows启动进程时使用 newConsole
	DevopsAgentEnableNewConsole = "DEVOPS_AGENT_ENABLE_NEW_CONSOLE"
	// DevopsAgentEnableExitGroup 启动Agent杀掉构建进程组的兜底逻辑
	DevopsAgentEnableExitGroup = "DEVOPS_AGENT_ENABLE_EXIT_GROUP"
	// DevopsAgentDockerCapAdd 启动docker时的capadd参数，为空则不添加
	DevopsAgentDockerCapAdd = "DEVOPS_AGENT_DOCKER_CAP_ADD"
	// DevopsAgentDockerRunArgs 启动docker容器时追加的额外参数，
	// 用法与 docker 命令一致，可指定任意 flags，支持用单/双引号包裹带空格的值，
	// 例如：--shm-size 256m --dns 8.8.8.8 --label "team=ci build"，为空则不追加
	DevopsAgentDockerRunArgs = "DEVOPS_AGENT_DOCKER_RUN_ARGS"
	// DevopsAgentContainerRuntime 容器运行时命令，默认 docker，可切换为 podman
	DevopsAgentContainerRuntime = "DEVOPS_AGENT_CONTAINER_RUNTIME"

	// CommonFileModePerm 公共文件权限
	CommonFileModePerm os.FileMode = 0644

	// WinCommandNewConsole windwos启动进程时打开新的console窗口
	WinCommandNewConsole = 0x00000010

	// DevopsAgentTimeoutExitTime 设置一个次数，达到超时次数 Agent 进程退出
	DevopsAgentTimeoutExitTime = "DEVOPS_AGENT_TIMEOUT_EXIT_TIME"

	// DevopsAgentCloseFdInherit 如果设为true 则启动构建进程时关闭 fd 继承
	// (Setpgid + stdin/stdout/stderr → /dev/null + ExtraFiles 清空)，
	// Windows 使用 NoInheritHandles，防止 daemon 管道泄漏到构建进程
	DevopsAgentCloseFdInherit = "DEVOPS_AGENT_CLOSE_FD_INHERIT"

	// DevopsAgentEnableMCP 如果设为true 则随 agent 主进程启动 MCP Server 协程，
	// 通过 Streamable HTTP (127.0.0.1) 暴露 agent 信息给外部 AI 工具，
	// 端口号持久化到 .agent.properties 的 devops.mcp.server.port，
	// 支持通过后台心跳环境变量动态启停
	DevopsAgentEnableMCP = "DEVOPS_AGENT_ENABLE_MCP"

	// DevopsAgentDisablePriorityBoost 如果设为true 则禁用 Agent/Daemon 进程优先级与 OOM 保护提权。
	// 默认不禁用：Windows 提升至 ABOVE_NORMAL_PRIORITY_CLASS，Linux/macOS 尝试降低 nice 并在 Linux 降低 oom_score_adj；
	// 启动构建子进程时会显式重置回默认优先级，避免高优先级被构建/压测进程继承。
	DevopsAgentDisablePriorityBoost = "DEVOPS_AGENT_DISABLE_PRIORITY_BOOST"

	// docker不挂载工作空间的默认关键字
	DockerNoMount = "__NO_MOUNT__"
)
