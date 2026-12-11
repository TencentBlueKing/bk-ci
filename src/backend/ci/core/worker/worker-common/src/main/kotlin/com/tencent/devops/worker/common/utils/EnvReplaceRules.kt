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

import com.tencent.devops.common.api.enums.OSType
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

    const val VALUE_DIR_ENV = "BK_CI_ENV_VALUE_DIR"

    /**
     * Linux 一次 exec 的参数加环境默认上限，等于 8MiB 栈的 1/4。
     * 单条变量远小于 128KiB 的单字符串上限，这里限制的是总量。
     */
    const val LINUX_EXEC_ENV_LIMIT = 2 * 1024 * 1024

    /** macOS 一次 exec 的参数加环境上限。 */
    const val MAC_EXEC_ENV_LIMIT = 1 * 1024 * 1024

    /**
     * 不把上限用满。包装脚本还会追加工具 PATH，子进程自己的参数也算进同一次 exec。
     */
    const val POSIX_EXEC_ENV_MARGIN = 64 * 1024

    private const val PATH_ENV = "PATH"

    /** 值文件的文件名。拒绝 `.` 和 `..`，避免写成目录跳转。 */
    private val safeValueFileName = Regex("^[A-Za-z0-9_.-]{1,200}$")

    fun posixExecEnvLimit(os: OSType): Int = when (os) {
        OSType.MAC_OS -> MAC_EXEC_ENV_LIMIT
        else -> LINUX_EXEC_ENV_LIMIT
    }

    /** `NAME=value\0` 的 UTF-8 字节数。Linux 和 macOS 的 exec 上限按字节计。 */
    fun posixEnvEntryBytes(name: String, value: String): Long {
        return utf8Bytes(name) + utf8Bytes(value) + 2
    }

    fun posixEnvBlockBytes(env: Map<String, String>): Long {
        var size = 0L
        env.forEach { (name, value) ->
            size += posixEnvEntryBytes(name, value)
        }
        return size
    }

    /**
     * 组装子 shell 的完整环境。
     * 构建机原有环境、平台路径和业务变量的 UTF-8 总量不超过 [blockLimit] 减去 [margin]。
     * 装不下时从最大的业务变量开始改放到值文件，避免 exec 因 E2BIG 失败。
     * 溢出的名字会从环境里去掉，避免子进程还看到构建机上的旧值；`PATH` 除外，溢出时保留构建机原有的 `PATH`。
     * [reservedEnv] 最后写入，覆盖同名业务变量。
     */
    fun planPosixStartupEnv(
        runtimeVariables: Map<String, String>,
        baseEnv: Map<String, String> = emptyMap(),
        reservedEnv: Map<String, String> = emptyMap(),
        valueDirPath: String? = null,
        blockLimit: Int,
        margin: Int = POSIX_EXEC_ENV_MARGIN,
        ignoreCase: Boolean = false
    ): PosixStartupPlan {
        val reservedNames = reservedEnv.keys
        val candidates = LinkedHashMap<String, String>()
        shellRuntimeEnv(runtimeVariables).forEach { (name, value) ->
            if (name in reservedNames || name == VALUE_DIR_ENV) {
                return@forEach
            }
            candidates[name] = value
        }
        val kept = LinkedHashMap(candidates)
        val spilled = LinkedHashMap<String, String>()
        val ordered = candidates.entries.sortedWith(
            compareByDescending<Map.Entry<String, String>> { posixEnvEntryBytes(it.key, it.value) }
                .thenByDescending { it.key }
        )
        if (!fits(
                kept, baseEnv, candidates, reservedEnv, valueDirPath,
                withDir = false, blockLimit, margin, ignoreCase
            )
        ) {
            var index = 0
            while (index < ordered.size &&
                !fits(
                    kept, baseEnv, candidates, reservedEnv, valueDirPath,
                    withDir = true, blockLimit, margin, ignoreCase
                )
            ) {
                val victim = ordered[index]
                index += 1
                kept.remove(victim.key)
                if (isSafeValueFileName(victim.key)) {
                    spilled[victim.key] = victim.value
                }
            }
        }
        val environment = snapshot(
            kept = kept,
            baseEnv = baseEnv,
            candidates = candidates,
            reservedEnv = reservedEnv,
            valueDirPath = valueDirPath,
            withDir = spilled.isNotEmpty(),
            ignoreCase = ignoreCase
        )
        return PosixStartupPlan(environment, spilled)
    }

    /**
     * Windows 环境名不区分大小写。把 [System.getenv] 复制成普通 Map 之后会区分大小写，
     * 这里把只差大小写的名字收成一条：保留先出现的名字，值用后出现的。
     */
    fun collapseEnvKeys(env: Map<String, String>): LinkedHashMap<String, String> {
        val collapsed = LinkedHashMap<String, String>()
        env.forEach { (name, value) ->
            putIgnoringCase(collapsed, name, value)
        }
        return collapsed
    }

    private fun isSafeValueFileName(name: String): Boolean {
        return name != "." && name != ".." && safeValueFileName.matches(name)
    }

    private fun fits(
        kept: Map<String, String>,
        baseEnv: Map<String, String>,
        candidates: Map<String, String>,
        reservedEnv: Map<String, String>,
        valueDirPath: String?,
        withDir: Boolean,
        blockLimit: Int,
        margin: Int,
        ignoreCase: Boolean
    ): Boolean {
        val budget = blockLimit.toLong() - margin.toLong()
        if (budget < 0) {
            return false
        }
        return posixEnvBlockBytes(
            snapshot(kept, baseEnv, candidates, reservedEnv, valueDirPath, withDir, ignoreCase)
        ) <= budget
    }

    private fun snapshot(
        kept: Map<String, String>,
        baseEnv: Map<String, String>,
        candidates: Map<String, String>,
        reservedEnv: Map<String, String>,
        valueDirPath: String?,
        withDir: Boolean,
        ignoreCase: Boolean
    ): Map<String, String> {
        val env = LinkedHashMap(baseEnv)
        candidates.keys.forEach { name ->
            if (name !in kept && !name.equals(PATH_ENV, ignoreCase = ignoreCase)) {
                removeEnvKey(env, name, ignoreCase)
            }
        }
        putAllEnv(env, kept, ignoreCase)
        putAllEnv(env, reservedEnv, ignoreCase)
        if (withDir && !valueDirPath.isNullOrEmpty()) {
            putEnv(env, VALUE_DIR_ENV, valueDirPath, ignoreCase)
        }
        return env
    }

    private fun putAllEnv(env: MutableMap<String, String>, entries: Map<String, String>, ignoreCase: Boolean) {
        entries.forEach { (name, value) ->
            putEnv(env, name, value, ignoreCase)
        }
    }

    private fun putEnv(env: MutableMap<String, String>, name: String, value: String, ignoreCase: Boolean) {
        if (ignoreCase) {
            putIgnoringCase(env, name, value)
        } else {
            env[name] = value
        }
    }

    private fun removeEnvKey(env: MutableMap<String, String>, name: String, ignoreCase: Boolean) {
        if (!ignoreCase) {
            env.remove(name)
            return
        }
        env.keys.filter { it.equals(name, ignoreCase = true) }.forEach { env.remove(it) }
    }

    private fun putIgnoringCase(env: MutableMap<String, String>, name: String, value: String) {
        val existing = env.keys.firstOrNull { it.equals(name, ignoreCase = true) }
        if (existing == null) {
            env[name] = value
        } else {
            env[existing] = value
        }
    }

    private fun utf8Bytes(text: String): Long = text.toByteArray(Charsets.UTF_8).size.toLong()
}

/** 子 shell 的完整启动环境，以及因 exec 总量放不下而写出的值文件。 */
class PosixStartupPlan(
    val environment: Map<String, String>,
    val files: Map<String, String>
)
