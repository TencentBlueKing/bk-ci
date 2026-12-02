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

import com.tencent.devops.worker.common.CommonEnv

/**
 * 环境变量替换开启后的注入规则。
 *
 * 旧实现会删除值里的引号、换行，或把含换行的变量整条丢掉。
 * 这里保留值中的符号；仍然跳过不能作为脚本变量名的上下文键，避免把 `variables.xxx` 写进脚本导致执行失败。
 */
object EnvReplaceRules {

    private val shellName = Regex("^[A-Za-z_][A-Za-z0-9_]*$")

    /**
     * Bash 赋值本身会触发整型/数组语义的名字。不能写进包装脚本的 export，应走进程环境。
     * 本列表覆盖已验证探针，不是全版本 Bash 的完备集合。
     */
    val shellReservedNames: Set<String> = setOf(
        "RANDOM",
        "SRANDOM",
        "OPTIND",
        "HISTCMD",
        "EPOCHSECONDS",
        "EPOCHREALTIME",
        "LINENO",
        "BASHPID",
        "SECONDS",
        "UID",
        "EUID",
        "PPID",
        "BASHOPTS",
        "SHELLOPTS",
        "BASH_SUBSHELL",
        "BASH_COMMAND",
        "BASH_ARGV0",
        "BASH_ARGC",
        "BASH_XTRACEFD"
    )

    /** 与旧 BatScriptUtil 相同的上下文键前缀，这些不是业务环境变量 */
    private val batContextPrefixes = listOf(
        "variables.",
        "settings.",
        "envs.",
        "ci.",
        "job.",
        "jobs.",
        "steps.",
        "matrix."
    )

    fun acceptShellName(key: String): Boolean =
        shellName.matches(key) && !shellReservedNames.contains(key)

    /**
     * bash 单引号包裹。单引号本身写成 `'\''`，换行、`&`、`"`、`$` 都按字面保留。
     */
    fun bashSingleQuote(value: String): String = "'" + value.replace("'", "'\\''") + "'"

    fun shellRuntimeEnv(runtimeVariables: Map<String, String>): Map<String, String> {
        return runtimeVariables.plus(CommonEnv.getCommonEnv()).filterKeys { acceptShellName(it) }
    }

    /**
     * 值原样进入 cmd 进程环境，包装脚本不再拼接它们。
     * Windows 单行 setEnv 可写回当前进程；含换行只进结果文件（跨步骤由引擎下发）。
     * Windows：`call :setEnv KEY "literal"`、`call :setEnv KEY @VAR`、`call :setEnvFromFile KEY path`。
     * `@VAR` 从进程环境读取；含 `"` 的值不要走字面量。同脚本 `%KEY%` 仍会按 cmd 展开元字符。
     * cmd 展开 `%NAME%` 时，换行会拆成下一条命令；未加引号的 `& | < >` 和 `"` 也会断开命令。
     * 脚本引用不可信变量时不能依赖裸的 `%NAME%`。
     */
    fun batRuntimeEnv(runtimeVariables: Map<String, String>): Map<String, String> {
        return runtimeVariables.plus(CommonEnv.getCommonEnv()).filterKeys { acceptBatName(it) }
    }

    fun acceptBatName(key: String): Boolean {
        val name = key.trim()
        if (name.isEmpty() || name.contains('=') || name.contains('\u0000') ||
            name.contains('\r') || name.contains('\n')
        ) {
            return false
        }
        return batContextPrefixes.none { name.startsWith(it) }
    }
}
