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

package agent

import (
	"sync"

	"github.com/TencentBlueKing/bk-ci/agent/src/pkg/api"
	"github.com/TencentBlueKing/bk-ci/agent/src/pkg/common/logs"
	"github.com/TencentBlueKing/bk-ci/agent/src/pkg/components"
	"github.com/TencentBlueKing/bk-ci/agent/src/pkg/config"
	"github.com/TencentBlueKing/bk-ci/agent/src/pkg/envs"
	"github.com/TencentBlueKing/bk-ci/agent/src/pkg/mcp"
	"github.com/TencentBlueKing/bk-ci/agent/src/pkg/util"
	"github.com/TencentBlueKing/bk-ci/agent/src/pkg/util/systemutil"
)

var heartbeatMu sync.Mutex

func agentHeartbeat(heartbeatResponse *api.AgentHeartbeatResponse, collector *components.Collector) {
	heartbeatMu.Lock()
	defer heartbeatMu.Unlock()
	// agent配置
	configChanged := false
	if config.GAgentConfig.ParallelTaskCount != heartbeatResponse.ParallelTaskCount {
		config.GAgentConfig.ParallelTaskCount = heartbeatResponse.ParallelTaskCount
		configChanged = true
	}
	if heartbeatResponse.Gateway != "" && heartbeatResponse.Gateway != config.GAgentConfig.Gateway {
		config.GAgentConfig.Gateway = heartbeatResponse.Gateway
		systemutil.DevopsGateway = heartbeatResponse.Gateway
		configChanged = true
	}
	if heartbeatResponse.FileGateway != "" && heartbeatResponse.FileGateway != config.GAgentConfig.FileGateway {
		config.GAgentConfig.FileGateway = heartbeatResponse.FileGateway
		configChanged = true
	}
	if config.GAgentConfig.DockerParallelTaskCount != heartbeatResponse.DockerParallelTaskCount {
		config.GAgentConfig.DockerParallelTaskCount = heartbeatResponse.DockerParallelTaskCount
		configChanged = true
	}

	if heartbeatResponse.Props.KeepLogsHours > 0 &&
		config.GAgentConfig.LogsKeepHours != heartbeatResponse.Props.KeepLogsHours {
		config.GAgentConfig.LogsKeepHours = heartbeatResponse.Props.KeepLogsHours
		configChanged = true
	}

	if heartbeatResponse.Props.IgnoreLocalIps != "" &&
		config.GAgentConfig.IgnoreLocalIps != heartbeatResponse.Props.IgnoreLocalIps {
		config.GAgentConfig.IgnoreLocalIps = heartbeatResponse.Props.IgnoreLocalIps
		configChanged = true
	}

	if heartbeatResponse.Language != "" &&
		config.GAgentConfig.Language != heartbeatResponse.Language {
		config.GAgentConfig.Language = heartbeatResponse.Language
		configChanged = true
	}

	if heartbeatResponse.Props.EnablePipeline != config.GAgentConfig.EnablePipeline {
		config.GAgentConfig.EnablePipeline = heartbeatResponse.Props.EnablePipeline
		configChanged = true
	}

	// The manifest URL comes from the Agent gateway row. Persist it for the next
	// Agent startup. A missing collector may use it for its first installation.
	previousCollectorManifestURL := config.GAgentConfig.CollectorManifestURL
	collectorManifestChanged := config.GAgentConfig.SyncCollectorManifestURL(heartbeatResponse.CollectorManifestURL)
	if collectorManifestChanged {
		configChanged = true
	}

	// agent环境变量
	if heartbeatResponse.Envs != nil {
		envChanged := false
		if envs.GApiEnvVars.Size() <= 0 {
			envs.GApiEnvVars.SetEnvs(heartbeatResponse.Envs)
			envChanged = true
		} else {
			// 检查数量是否变化（新增或删除了 key）
			if envs.GApiEnvVars.Size() != len(heartbeatResponse.Envs) {
				envChanged = true
			} else {
				// 数量相同时，检查旧值在新 map 中是否有变化
				envs.GApiEnvVars.RangeDo(func(k, v string) bool {
					if heartbeatResponse.Envs[k] != v {
						envChanged = true
						return false
					}
					return true
				})
			}
			if envChanged {
				envs.GApiEnvVars.SetEnvs(heartbeatResponse.Envs)
			}
		}

		if config.GAgentConfig.SyncPersistedProxyEnvs(heartbeatResponse.Envs) {
			configChanged = true
		}
	}

	// First installation can use the received address even if saving it fails.
	var manifest *string
	if heartbeatResponse.CollectorManifestURL != nil {
		manifest = &config.GAgentConfig.CollectorManifestURL
	}
	collector.Heartbeat(config.GAgentConfig.Gateway, manifest)

	if configChanged {
		if err := config.GAgentConfig.SaveConfig(); err != nil {
			if collectorManifestChanged {
				// Keep a failed update retryable when the next heartbeat repeats it.
				config.GAgentConfig.CollectorManifestURL = previousCollectorManifestURL
			}
			logs.Warnf("failed to persist heartbeat config: %v", err)
		}
	}

	// 根据环境变量动态启停 MCP Server
	mcp.SyncState()

	/*
	   忽略一些在Windows机器上VPN代理软件所产生的虚拟网卡（有Mac地址）的IP，一般这类IP
	   更像是一些路由器的192开头的IP，属于干扰IP，安装了这类软件的windows机器IP都会变成相同，所以需要忽略掉
	*/
	if len(config.GAgentConfig.IgnoreLocalIps) > 0 {
		splitIps := util.SplitAndTrimSpace(config.GAgentConfig.IgnoreLocalIps, ",")
		if util.Contains(splitIps, config.GAgentEnv.GetAgentIp()) { // Agent检测到的IP与要忽略的本地VPN IP相同，则更换真正IP
			config.GAgentEnv.SetAgentIp(systemutil.GetAgentIp(splitIps))
		}
	}

	logs.Debug("agent heartbeat done")
}
