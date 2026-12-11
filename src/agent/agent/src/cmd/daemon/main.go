//go:build linux || darwin
// +build linux darwin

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
	"fmt"
	"os"
	"os/exec"
	"path/filepath"
	"runtime"
	"time"

	"github.com/gofrs/flock"
	"github.com/pkg/errors"
	lumberjack "gopkg.in/natefinch/lumberjack.v2"

	"github.com/TencentBlueKing/bk-ci/agent/internal/stderrlog"
	"github.com/TencentBlueKing/bk-ci/agent/src/pkg/agentcli"
	"github.com/TencentBlueKing/bk-ci/agent/src/pkg/common/logs"
	"github.com/TencentBlueKing/bk-ci/agent/src/pkg/common/utils/fileutil"
	"github.com/TencentBlueKing/bk-ci/agent/src/pkg/config"
	"github.com/TencentBlueKing/bk-ci/agent/src/pkg/constant"
	"github.com/TencentBlueKing/bk-ci/agent/src/pkg/envs"
	"github.com/TencentBlueKing/bk-ci/agent/src/pkg/util/codesign"
	"github.com/TencentBlueKing/bk-ci/agent/src/pkg/util/process"
	"github.com/TencentBlueKing/bk-ci/agent/src/pkg/util/systemutil"
)

const (
	daemonProcess = "daemon"
	agentCheckGap = 5 * time.Second
)

func main() {
	if len(os.Args) == 2 {
		switch os.Args[1] {
		case "version":
			fmt.Println(config.AgentVersion)
			systemutil.ExitProcess(0)
		case "fullVersion":
			fmt.Println(config.AgentVersion)
			fmt.Println(config.GitCommit)
			fmt.Println(config.BuildTime)
			systemutil.ExitProcess(0)
		}
	}

	// 初始化日志
	workDir := systemutil.GetExecutableDir()
	logFilePath := filepath.Join(workDir, "logs", "devopsDaemon.log")
	err := logs.Init(logFilePath, agentcli.DebugFileExists(workDir), false)
	if err != nil {
		fmt.Printf("init daemon log error %v\n", err)
		systemutil.ExitProcess(1)
	}

	logs.Infof("GOOS=%s, GOARCH=%s", runtime.GOOS, runtime.GOARCH)

	err = os.Chdir(workDir)
	if err != nil {
		logs.Info("change work dir failed, err: ", err.Error())
		systemutil.ExitProcess(1)
	}

	defer func() {
		if err := recover(); err != nil {
			logs.Error("panic: ", err)
			systemutil.ExitProcess(1)
		}
	}()

	if ok := systemutil.CheckProcess(daemonProcess, false); !ok {
		logs.Warn("get process lock failed, exit")
		return
	}

	logs.Info("devops daemon start")
	logs.Info("pid: ", os.Getpid())
	logs.Info("workDir: ", workDir)

	// 服务模式下 .env 是唯一配置入口，提权前先读取禁用开关。
	envs.ApplyEnvFileKeys(workDir, constant.DevopsAgentDisablePriorityBoost)
	process.ElevateCurrentProcess()

	// 整个 daemon 共用一个落盘协程。磁盘卡住时只丢弃溢出的诊断日志，
	// 不能阻塞 agent stderr，也不能每次重启 agent 都新增卡住的落盘协程。
	stderrSink := stderrlog.NewSink(&lumberjack.Logger{
		Filename:   filepath.Join(workDir, "logs", "devopsAgent_stderr.log"),
		MaxSize:    10,
		MaxAge:     7,
		MaxBackups: 3,
		LocalTime:  true,
	})
	defer stderrSink.Close()

	watch(stderrSink)
	systemutil.KeepProcessAlive()
}

func watch(stderrSink *stderrlog.Sink) {
	totalLock := flock.New(fmt.Sprintf("%s/%s.lock", systemutil.GetRuntimeDir(), systemutil.TotalLock))

	// first check immediately
	totalLock.Lock()
	doCheckAndLaunchAgent(stderrSink)
	totalLock.Unlock()

	checkTimeTicker := time.NewTicker(agentCheckGap)
	for ; ; totalLock.Unlock() {
		select {
		case <-checkTimeTicker.C:
			if err := totalLock.Lock(); err != nil {
				logs.WithError(err).Error("failed to get agent lock")
				continue
			}

			doCheckAndLaunchAgent(stderrSink)
		}
	}
}

func doCheckAndLaunchAgent(stderrSink *stderrlog.Sink) {
	// 使用可执行文件所在目录作为可信基准，与 main() 中 Chdir 的来源一致，
	// 避免因 CWD 被外部修改导致启动不受控的二进制文件。
	workDir := systemutil.GetExecutableDir()
	agentLock := flock.New(fmt.Sprintf("%s/agent.lock", systemutil.GetRuntimeDir()))

	locked, err := agentLock.TryLock()
	if err == nil && locked {
		// #1613 fix open too many files
		defer func() {
			err = agentLock.Unlock()
			if err != nil {
				logs.WithError(err).Error("try to unlock agent.lock failed")
			}
		}()
	}
	if err != nil {
		logs.WithError(err).Error("try to get agent.lock failed")
		return
	}
	if !locked {
		return
	}

	logs.Warn("agent is not available, will launch it")

	process, err := launch(filepath.Join(workDir, config.AgentFileClientLinux), stderrSink)
	if err != nil {
		logs.WithError(err).Error("launch agent failed")
		return
	}
	if process == nil {
		logs.Error("launch agent failed: got a nil process")
		return
	}
	logs.Infof("success to launch agent, pid: %d", process.Pid)
}

func launch(agentPath string, stderrSink *stderrlog.Sink) (*os.Process, error) {
	cmd := exec.Command(agentPath)
	cmd.Dir = systemutil.GetExecutableDir()

	logs.Infof("start devops agent: %s", cmd.String())
	if !fileutil.Exists(agentPath) {
		return nil, fmt.Errorf("agent file %s not exists", agentPath)
	}

	// 拒绝符号链接：daemon 以高权限运行，若 agentPath 被替换为符号链接，
	// 可导致任意二进制以 daemon 权限执行（Symlink Following 攻击）。
	info, err := os.Lstat(agentPath)
	if err != nil {
		return nil, fmt.Errorf("agent file %s lstat failed: %w", agentPath, err)
	}
	if info.Mode()&os.ModeSymlink != 0 {
		return nil, fmt.Errorf("agent file %s is a symlink, refusing to execute for security", agentPath)
	}

	// 代码签名校验：拒绝被替换/未签名的 agent 二进制。
	// 配置的信任锚（WinCertOrgName / MacosTeamId）为空时内部会跳过并返回 nil。
	if err := codesign.Verify(agentPath); err != nil {
		return nil, errors.Wrap(err, "agent signature verify failed")
	}

	err = fileutil.SetExecutable(agentPath)
	if err != nil {
		return nil, errors.Wrap(err, "chmod agent file failed")
	}

	// stderr 必须从启动起持续消费，不能等 agent 退出后再读取。
	// 使用独立管道所有权，兼容 Go 1.19，并限制后代继承写端时的排空等待。
	child, err := stderrlog.Start(cmd, stderrSink)
	if err != nil {
		return nil, errors.Wrap(err, "start agent failed")
	}

	go func() {
		report, err := child.Wait()
		if exiterr, ok := err.(*exec.ExitError); ok && exiterr.ExitCode() == constant.DaemonExitCode {
			logs.Warnf("exit code %d daemon exit", constant.DaemonExitCode)
			systemutil.ExitProcess(constant.DaemonExitCode)
		}
		if report.ReadError != nil {
			logs.WithError(report.ReadError).Warnf("read agent stderr failed, pid: %d", cmd.Process.Pid)
		}
		if report.DrainTimedOut {
			logs.Warnf("agent stderr drain timed out after exit, pid: %d; a descendant may still hold stderr", cmd.Process.Pid)
		}
		if stats := stderrSink.Stats(); stats.DroppedBytes > 0 || stats.WriteErrors > 0 {
			logs.Warnf("agent stderr log lifetime stats: droppedBytes=%d, writeErrors=%d, lastError=%v",
				stats.DroppedBytes, stats.WriteErrors, stats.LastError)
		}
		if err != nil {
			logs.WithError(err).Errorf("agent process error, pid: %d", cmd.Process.Pid)
			if report.Tail != "" {
				logs.Errorf("agent process error out, pid: %d, last %d of %d stderr bytes:\n%s",
					cmd.Process.Pid, len(report.Tail), report.TotalBytes, report.Tail)
			}
		}
	}()

	return cmd.Process, nil
}
