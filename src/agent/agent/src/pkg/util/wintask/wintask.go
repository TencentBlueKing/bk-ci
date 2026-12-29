//go:build windows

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

package wintask

import (
	"strings"

	"github.com/capnspacehook/taskmaster"
	"golang.org/x/sys/windows"

	"github.com/TencentBlueKing/bk-ci/agent/src/pkg/common/logs"
)

type StartType string

const (
	// ServiceStart 服务
	ServiceStart StartType = "SERVICE"
	// TaskStart 执行计划
	TaskStart StartType = "TASK"
	// ManualStart 手动
	ManualStart StartType = "MANUAL"
)

// FindService 仅查询注册状态。指定服务账号运行的升级器通常没有管理 SCM 的权限。
func FindService(name string) bool {
	ptr, err := windows.UTF16PtrFromString(name)
	if err != nil {
		return false
	}
	scm, err := windows.OpenSCManager(nil, nil, windows.SC_MANAGER_CONNECT)
	if err != nil {
		logs.WithError(err).Error("connect manager failed")
		return false
	}
	defer windows.CloseServiceHandle(scm)

	service, err := windows.OpenService(scm, ptr, windows.SERVICE_QUERY_STATUS)
	if err != nil {
		if err != windows.ERROR_SERVICE_DOES_NOT_EXIST {
			logs.WithError(err).Warnf("query service %s failed", name)
		}
		return false
	}
	windows.CloseServiceHandle(service)
	return true
}

// FindTask 查找windows执行计划
func FindTask(name string) (*taskmaster.RegisteredTask, bool) {
	service, err := taskmaster.Connect()
	if err != nil {
		logs.WithError(err).Error("connect taskmaster failed")
		return nil, false
	}

	task, err := service.GetRegisteredTask("\\" + name)
	if err != nil && !strings.Contains(err.Error(), "error parsing registered task") {
		logs.WithError(err).Error("get registered task failed")
		return nil, false
	}

	return &task, true
}
