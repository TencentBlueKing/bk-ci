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

package com.tencent.devops.worker.common.utils

import com.tencent.devops.store.pojo.app.BuildEnv
import java.io.File

/**
 * 按环境变量替换开关选择脚本实现。关闭时走原有 [ShellUtil] / [BatScriptUtil]。
 */
object ScriptEnvCommand {

    fun executeShell(
        buildId: String,
        script: String,
        dir: File,
        buildEnvs: List<BuildEnv>,
        runtimeVariables: Map<String, String>,
        continueNoneZero: Boolean = false,
        prefix: String = "",
        errorMessage: String? = null,
        workspace: File = dir,
        print2Logger: Boolean = true,
        jobId: String? = null,
        stepId: String? = null,
        taskId: String? = null
    ): String {
        return if (EnvReplaceRuntime.enabled(runtimeVariables)) {
            EnvReplaceShellUtil.execute(
                buildId = buildId,
                script = script,
                dir = dir,
                buildEnvs = buildEnvs,
                runtimeVariables = runtimeVariables,
                continueNoneZero = continueNoneZero,
                prefix = prefix,
                errorMessage = errorMessage,
                workspace = workspace,
                print2Logger = print2Logger,
                jobId = jobId,
                stepId = stepId,
                taskId = taskId
            )
        } else {
            ShellUtil.execute(
                buildId = buildId,
                script = script,
                dir = dir,
                buildEnvs = buildEnvs,
                runtimeVariables = runtimeVariables,
                continueNoneZero = continueNoneZero,
                prefix = prefix,
                errorMessage = errorMessage,
                workspace = workspace,
                print2Logger = print2Logger,
                jobId = jobId,
                stepId = stepId,
                taskId = taskId
            )
        }
    }

    fun executeBat(
        buildId: String,
        script: String,
        runtimeVariables: Map<String, String>,
        dir: File,
        prefix: String = "",
        errorMessage: String? = null,
        workspace: File = dir,
        print2Logger: Boolean = true,
        jobId: String? = null,
        stepId: String? = null,
        charsetType: String? = null,
        taskId: String? = null,
        echoOff: Boolean = true
    ): String {
        return if (EnvReplaceRuntime.enabled(runtimeVariables)) {
            EnvReplaceBatScriptUtil.execute(
                buildId = buildId,
                script = script,
                runtimeVariables = runtimeVariables,
                dir = dir,
                prefix = prefix,
                errorMessage = errorMessage,
                workspace = workspace,
                print2Logger = print2Logger,
                jobId = jobId,
                stepId = stepId,
                charsetType = charsetType,
                taskId = taskId,
                echoOff = echoOff
            )
        } else {
            BatScriptUtil.execute(
                buildId = buildId,
                script = script,
                runtimeVariables = runtimeVariables,
                dir = dir,
                prefix = prefix,
                errorMessage = errorMessage,
                workspace = workspace,
                print2Logger = print2Logger,
                jobId = jobId,
                stepId = stepId,
                charsetType = charsetType,
                taskId = taskId,
                echoOff = echoOff
            )
        }
    }
}
