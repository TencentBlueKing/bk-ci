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

package main

import (
	"math/rand"
	"os"
	"os/signal"
	"path/filepath"
	"runtime"
	"strings"
	"syscall"
	"time"

	"github.com/TencentBlueKing/bk-ci/agent/src/pkg/agent"
	"github.com/TencentBlueKing/bk-ci/agent/src/pkg/agentcli"
	"github.com/TencentBlueKing/bk-ci/agent/src/pkg/common/logs"
	"github.com/TencentBlueKing/bk-ci/agent/src/pkg/config"
	"github.com/TencentBlueKing/bk-ci/agent/src/pkg/envs"
	"github.com/TencentBlueKing/bk-ci/agent/src/pkg/util/process"
	"github.com/TencentBlueKing/bk-ci/agent/src/pkg/util/systemutil"
)

const (
	agentProcess = "agent"
)

func main() {
	rand.Seed(time.Now().UnixNano())

	if cliArgs, ok := resolveCLIArgs(os.Args); ok {
		workDir := systemutil.GetExecutableDir()
		if err := os.Chdir(workDir); err != nil {
			logs.WithError(err).Errorf("Failed to change working directory to %s", workDir)
			systemutil.ExitProcess(1)
		}
		agentcli.Run(workDir, cliArgs)
		return
	}

	workDir := systemutil.GetExecutableDir()
	isDebug := agentcli.DebugFileExists(workDir)

	logFilePath := filepath.Join(systemutil.GetWorkDir(), "logs", "devopsAgent.log")
	err := logs.Init(logFilePath, isDebug, false)
	if err != nil {
		logs.WithError(err).Error("init agent log error")
		systemutil.ExitProcess(1)
	}

	logs.Infof("GOOS=%s, GOARCH=%s", runtime.GOOS, runtime.GOARCH)

	err = os.Chdir(workDir)
	if err != nil {
		logs.Info("change work dir failed, err: ", err.Error())
		systemutil.ExitProcess(1)
	}

	if ok := systemutil.CheckProcess(agentProcess, false); !ok {
		logs.Warn("get process lock failed, exit")
		return
	}

	logs.Info("agent start")
	logs.Info("pid: ", os.Getpid())
	logs.Info("agent version: ", config.AgentVersion)
	logs.Info("git commit: ", config.GitCommit)
	logs.Info("build time: ", config.BuildTime)
	logs.Info("current user userName: ", systemutil.GetCurrentUser().Username)
	logs.Info("work dir: ", systemutil.GetWorkDir())

	envs.LoadEnvFiles(workDir)

	// 必须在 LoadEnvFiles 之后，才能读取到 .env 中配置的 DEVOPS_AGENT_DISABLE_PRIORITY_BOOST。
	process.ElevateCurrentProcess()

	go envs.InitEnvPolling()

	if isDebug {
		logEnv()
	}

	stop := make(chan os.Signal, 1)
	signal.Notify(stop, os.Interrupt, syscall.SIGTERM)
	go func() { <-stop; systemutil.ExitProcess(0) }()
	agent.Run(isDebug)
}

func resolveCLIArgs(args []string) ([]string, bool) {
	if len(args) < 2 {
		return nil, false
	}
	return args[1:], true
}

func logEnv() {
	logs.Info("agent envs: ")
	for _, v := range envs.Envs() {
		if index := strings.Index(v, "="); index >= 0 {
			logs.Info("    " + v[0:index] + " = " + v[index+1:])
		}
	}
}
