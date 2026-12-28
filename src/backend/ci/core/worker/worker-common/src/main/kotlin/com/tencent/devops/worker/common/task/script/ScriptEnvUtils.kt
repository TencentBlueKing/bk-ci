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

package com.tencent.devops.worker.common.task.script

import com.tencent.devops.common.api.util.MessageUtil
import com.tencent.devops.worker.common.constants.WorkerMessageCode.BK_MULTILINE_FILE_TOO_LARGE
import com.tencent.devops.worker.common.constants.WorkerMessageCode.BK_MULTILINE_READ_FAILED
import com.tencent.devops.worker.common.env.AgentEnv
import com.tencent.devops.worker.common.logger.LoggerService
import com.tencent.devops.worker.common.utils.ExecutorUtil
import org.slf4j.LoggerFactory
import java.io.File

@Suppress("TooManyFunctions")
object ScriptEnvUtils {
    private const val ENV_FILE = "result.log"
    private const val FLAG_FILE = "flag.log"
    private const val CONTEXT_FILE = "context.log"
    private const val ERROR_FILE = "setError.log"
    private const val MULTILINE_FILE = "multiLine.log"
    private const val QUALITY_GATEWAY_FILE = "gatewayValueFile.ini"
    /** 多行输出的单次内容上限与读取预算（UTF-8 字节）：脚本侧注入预检与 Kotlin 侧读取共用 */
    const val MULTILINE_FILE_MAX_LENGTH = 10 * 1024 * 1024L

    const val VAR_NAME_SEGMENT = "[a-zA-Z_][a-zA-Z0-9_]*"

    /** 合法变量名的完整匹配正则 */
    val varNameRegex = Regex("^$VAR_NAME_SEGMENT$")

    /**
     * Windows setEnv 转储目录。位于 [java.io.tmpdir]，目录名是 `bkenv-构建ID-taskId`。
     * 同一次任务的结果文件和网关文件共用这个目录，路径由进程环境变量 [ENV_DUMP_DIR_ENV] 交给 cmd。
     */
    const val ENV_DUMP_DIR_ENV = "BK_CI_ENV_DUMP_DIR"
    private const val ENV_DUMP_DIR_PREFIX = "bkenv-"

    fun dumpDir(buildId: String, taskId: String?): File {
        val tmpRoot = File(System.getProperty("java.io.tmpdir"))
        return File(tmpRoot, "$ENV_DUMP_DIR_PREFIX${sanitizePathSegment(buildId)}-${sanitizePathSegment(taskId)}")
    }

    /** Windows setEnv 结果行前缀。后面是 key、编号、env 或 file、结束标记 */
    const val ENV_DUMP_MARK = "#BKENV1"
    private val logger = LoggerFactory.getLogger(ScriptEnvUtils::class.java)

    fun cleanEnv(buildId: String, workspace: File, taskId: String? = null) {
        cleanScriptEnv(workspace, getEnvFile(buildId))
        cleanScriptEnv(workspace, getDefaultEnvFile(buildId))
        deleteEnvDump(buildId, taskId)
    }

    fun cleanContext(buildId: String, workspace: File) {
        cleanScriptEnv(workspace, getContextFile(buildId))
    }

    fun getEnv(buildId: String, workspace: File, taskId: String? = null): Map<String, String> {
        return readScriptEnv(workspace, "$buildId-$ENV_FILE", buildId, taskId)
            .plus(readScriptEnv(workspace, getEnvFile(buildId), buildId, taskId))
    }

    fun getContext(buildId: String, workspace: File): Map<String, String> {
        return readScriptContext(workspace, getContextFile(buildId))
    }

    fun getSetError(buildId: String, workspace: File): Map<String, String> {
        return readScriptContext(workspace, getSetErrorFile(buildId))
    }

    fun getEnvFile(buildId: String): String {
        val randomNum = ExecutorUtil.getThreadLocal()
        return "$buildId-$randomNum-$ENV_FILE"
    }

    fun getContextFile(buildId: String): String {
        val randomNum = ExecutorUtil.getThreadLocal()
        return "$buildId-$randomNum-$CONTEXT_FILE"
    }

    fun getSetErrorFile(buildId: String): String {
        val randomNum = ExecutorUtil.getThreadLocal()
        return "$buildId-$randomNum-$ERROR_FILE"
    }

    fun getMultipleLineFile(buildId: String): String {
        val randomNum = ExecutorUtil.getThreadLocal()
        return "$buildId-$randomNum-$MULTILINE_FILE"
    }

    /**
     * 读取本次任务的多行输出记录（每行一条 `::set-output name=KEY::VALUE`，由 `format_multiple_lines` 写入）。
     *
     * 达到读取预算时截断，**已读记录仍会返回**；读取过程中的异常同样不丢弃已读部分。
     * 截断与读取失败各以一条告警写入构建日志，告警失败不影响返回值。
     */
    fun getMultipleLines(buildId: String, workspace: File): List<String> {
        val result = mutableListOf<String>()
        val truncatedAt = try {
            readMultipleLines(buildId, workspace, result)
        } catch (ignore: Throwable) {
            warnQuietly(BK_MULTILINE_READ_FAILED, arrayOf(ignore.message ?: ""))
            return result
        }
        if (truncatedAt != null) {
            warnQuietly(
                BK_MULTILINE_FILE_TOO_LARGE,
                arrayOf(truncatedAt.toString(), MULTILINE_FILE_MAX_LENGTH.toString())
            )
        }
        return result
    }

    /**
     * 按 [messageCode] 与 [params] 渲染并写出一条多行输出告警。
     *
     * 告警链路自身抛出的异常（含静态初始化失败等 `Error`）在此被忽略，调用方的读取结果不受其影响。
     */
    private fun warnQuietly(messageCode: String, params: Array<String>) {
        try {
            LoggerService.addWarnLine(
                MessageUtil.getMessageByLocale(
                    messageCode = messageCode,
                    language = AgentEnv.getLocaleLanguage(),
                    params = params
                )
            )
        } catch (ignored: Throwable) {
        }
    }

    /**
     * 逐行读取 `<buildId>-<randomNum>-multiLine.log`，已读记录追加到 [result]。
     *
     * 读取预算 [MULTILINE_FILE_MAX_LENGTH] 按**编码后**内容的 UTF-8 字节累计，不含行分隔符；
     * 每行至少计 1 字节，达到预算即停止读取（已读部分不回退）。首行的 BOM 会被剥离。
     *
     * @param result 出参：由调用方持有，读取中途异常时其中已读记录仍然可见
     * @return 因超预算截断时的已读字节数；未截断、文件不存在或为目录时返回 null
     */
    private fun readMultipleLines(buildId: String, workspace: File, result: MutableList<String>): Long? {
        val f = File(workspace, getMultipleLineFile(buildId))
        if (!f.exists() || f.isDirectory) return null
        var consumed = 0L
        var truncatedAt: Long? = null
        f.bufferedReader(Charsets.UTF_8).useLines { lines ->
            for (line in lines) {
                // 空行按 1 字节计入预算，使换行密集内容同样消耗预算
                val cost = maxOf(line.toByteArray(Charsets.UTF_8).size, 1)
                if (consumed + cost > MULTILINE_FILE_MAX_LENGTH) {
                    truncatedAt = consumed
                    break
                }
                consumed += cost
                result.add(if (result.isEmpty()) line.removePrefix("\uFEFF") else line)
            }
        }
        return truncatedAt
    }
    /*限定文件名*/
    fun getFlagFile(buildId: String): String {
        val randomNum = ExecutorUtil.getThreadLocal()
        return "$buildId-$randomNum-$FLAG_FILE"
    }

    fun readFlagFile(buildId: String, workspace: File): String {
        val flagFile = File(workspace, getFlagFile(buildId))
        if (flagFile.exists()) {
            val flag = flagFile.readText()
            logger.info("Flag: ${flag.replace("\r", "").replace("\n", " ")}")
            return flag
        }
        return ""
    }

    fun deleteFlagFile(buildId: String, workspace: File) {
        val flagFile = getFlagFile(buildId)
        deleteFile(flagFile, workspace)
    }

    private fun getDefaultEnvFile(buildId: String): String {
        return "$buildId-$ENV_FILE"
    }

    fun cleanWhenEnd(buildId: String, workspace: File, taskId: String? = null) {
        val defaultEnvFilePath = getDefaultEnvFile(buildId)
        val randomEnvFilePath = getEnvFile(buildId)
        val randomContextFilePath = getContextFile(buildId)
        val randomSetErrorFilePath = getSetErrorFile(buildId)
        val flagFile = getFlagFile(buildId)
        val multiLineFilePath = getMultipleLineFile(buildId)
        deleteFile(multiLineFilePath, workspace)
        cleanMultilineBlockFiles(buildId)
        deleteFile(defaultEnvFilePath, workspace)
        deleteFile(randomEnvFilePath, workspace)
        deleteFile(randomContextFilePath, workspace)
        deleteFile(randomSetErrorFilePath, workspace)
        deleteFile(flagFile, workspace)
        deleteEnvDump(buildId, taskId)
        ExecutorUtil.removeThreadLocal()
    }

    /** 内联多行块临时文件名（与 BatScriptUtil 写入时保持一致） */
    fun getMultipleLineBlockFileName(buildId: String, index: Int): String {
        return "ml_block_${buildId}_${ExecutorUtil.getThreadLocal()}_$index.txt"
    }

    /**
     * 删除内联多行块临时文件：序号由 0 连续递增，遇到第一个不存在的文件即结束。
     * 单个文件删除失败不终止循环，避免后续序号的文件残留
     */
    private fun cleanMultilineBlockFiles(buildId: String) {
        val tmpDir = System.getProperty("java.io.tmpdir") ?: return
        var index = 0
        while (true) {
            val blockFile = File(tmpDir, getMultipleLineBlockFileName(buildId, index))
            if (!blockFile.exists()) return
            if (!blockFile.delete()) {
                logger.warn("Fail to delete the multiline block file - (${blockFile.absolutePath})")
            }
            index++
        }
    }

    private fun deleteFile(filePath: String, workspace: File) {
        val defaultFile = File(workspace, filePath)
        if (defaultFile.exists()) {
            defaultFile.delete()
        }
    }

    /**
     * 删除这次构建任务的转储目录。只删 [java.io.tmpdir] 下、名字由构建 ID 和 taskId 生成的目录。
     * 同名若是文件，或解析后不在临时目录里，则保留。
     */
    fun deleteEnvDump(buildId: String, taskId: String?) {
        val dumpDir = dumpDir(buildId, taskId)
        val tmpRoot = File(System.getProperty("java.io.tmpdir")).canonicalFile
        val target = dumpDir.canonicalFile
        val tmpPath = tmpRoot.path.trimEnd(File.separatorChar) + File.separator
        if (!target.path.startsWith(tmpPath) || target.parentFile?.path != tmpRoot.path) {
            logger.warn("Refuse to delete env dump dir outside tmp - (${target.path})")
            return
        }
        if (target.isDirectory && !target.deleteRecursively()) {
            logger.warn("Fail to delete env dump dir - (${target.path})")
        }
    }

    private fun sanitizePathSegment(raw: String?): String {
        if (raw.isNullOrEmpty()) {
            return "_"
        }
        val cleaned = raw.map { ch ->
            if (ch.isLetterOrDigit() || ch == '-' || ch == '_' || ch == '.') ch else '_'
        }.joinToString("")
        return cleaned.ifEmpty { "_" }
    }

    fun getQualityGatewayEnvFile() = QUALITY_GATEWAY_FILE

    /**
     * Linux 结果行，以及 Windows 旧结果行：前缀 `\u0001`，`%` / CR / LF 分别写成 `%25` / `%0D` / `%0A`。
     * 没有该前缀的行保持旧逻辑，只去掉首尾空白。
     * Windows 新 setEnv 不走这里，结果行是 [ENV_DUMP_MARK]，值在临时目录的 UTF-16 转储里。
     */
    fun decodeScriptEnvValue(raw: String): String {
        if (!raw.startsWith(SCRIPT_ENV_MARK)) {
            return raw.trim()
        }
        val encoded = raw.substring(SCRIPT_ENV_MARK.length)
        val decoded = StringBuilder(encoded.length)
        var index = 0
        while (index < encoded.length) {
            if (encoded[index] == '%' && index + 2 < encoded.length) {
                when (encoded.substring(index + 1, index + 3).uppercase()) {
                    "25" -> {
                        decoded.append('%')
                        index += 3
                        continue
                    }
                    "0D" -> {
                        decoded.append('\r')
                        index += 3
                        continue
                    }
                    "0A" -> {
                        decoded.append('\n')
                        index += 3
                        continue
                    }
                }
            }
            decoded.append(encoded[index])
            index++
        }
        return decoded.toString()
    }

    private const val SCRIPT_ENV_MARK = "\u0001"

    private fun cleanScriptEnv(workspace: File, file: String) {
        val scriptFile = File(workspace, file)
        if (scriptFile.exists()) {
            scriptFile.delete()
        }
        if (!scriptFile.createNewFile()) {
            logger.warn("Fail to create the file - (${scriptFile.absolutePath})")
        } else {
            scriptFile.deleteOnExit()
        }
    }

    private fun readScriptEnv(
        workspace: File,
        file: String,
        buildId: String,
        taskId: String?
    ): Map<String, String> {
        return readEnvFile(File(workspace, file), buildId = buildId, taskId = taskId)
    }

    /**
     * 读取 setEnv 结果文件。旧行仍是 `KEY=值`；Windows 新行是 [ENV_DUMP_MARK]，值在临时目录里，
     * 目录由 [buildId] 和 [taskId] 定位。
     * [strict] 为 true 时，既不是旧行也不是转储行就抛错，给质量红线用。
     */
    fun readEnvFile(
        file: File,
        strict: Boolean = false,
        validateKey: Boolean = true,
        buildId: String? = null,
        taskId: String? = null
    ): Map<String, String> {
        if (!file.exists() || file.isDirectory) {
            return mapOf()
        }
        val dumpDir = if (buildId.isNullOrBlank()) null else dumpDir(buildId, taskId)
        val result = linkedMapOf<String, String>()
        for (line in file.readLines()) {
            if (line.startsWith("$ENV_DUMP_MARK ")) {
                val parsed = parseWindowsDumpRecord(line, dumpDir)
                if (parsed == null) {
                    if (strict) {
                        throw IllegalArgumentException("Illegal env record: ${line.take(100)}")
                    }
                    logger.warn("skip env dump record - (${line.take(100)})")
                    continue
                }
                if (!validateKey || varNameRegex.matches(parsed.first)) {
                    result[parsed.first] = parsed.second
                }
                continue
            }
            if (!line.contains("=")) {
                if (strict) {
                    throw IllegalArgumentException("Illegal gateway key set: ${line.take(100)}")
                }
                continue
            }
            val split = line.split("=", ignoreCase = false, limit = 2)
            val key = split[0].trim()
            if (validateKey && !varNameRegex.matches(key)) {
                continue
            }
            result[key] = decodeScriptEnvValue(split[1])
        }
        return result
    }

    /**
     * 从 `cmd /u /c set` 的 UTF-16LE 转储里取出目标变量。
     * `set` 按名字排序，`名字 + SOH` 可能排在目标变量前面，也可能排在后面。
     * 只取目标变量自己的赋值，后面的同名前缀变量不算进来。
     * 变量不存在时只有结束标记，返回 null。空值是 `名字=`。
     */
    fun extractWindowsSetDump(bytes: ByteArray, sentinel: String): String? {
        if (sentinel.isEmpty() || sentinel.any { it == '\u0000' || it == '\u0001' || it == '\r' || it == '\n' }) {
            return null
        }
        var data = bytes
        if (data.size >= 2 && data[0] == 0xFF.toByte() && data[1] == 0xFE.toByte()) {
            data = data.copyOfRange(2, data.size)
        }
        if (data.isEmpty() || data.size % 2 != 0) {
            return null
        }
        val text = String(data, Charsets.UTF_16LE)
        val needle = "\u0001=$sentinel"
        var searchFrom = 0
        var markerLineStart = -1
        var name = ""
        while (searchFrom < text.length) {
            val at = text.indexOf(needle, searchFrom)
            if (at < 0) {
                return null
            }
            val lineStart = lineStartOf(text, at)
            val candidate = text.substring(lineStart, at).removeSuffix("\r")
            if (candidate.isNotEmpty() && candidate.none { it == '\r' || it == '\n' || it == '=' }) {
                markerLineStart = lineStart
                name = candidate
                break
            }
            searchFrom = at + needle.length
        }
        if (markerLineStart < 0 || name.isEmpty()) {
            return null
        }
        // Windows 环境变量名不区分大小写，转储里沿用已存在变量的原始大小写（如 path -> Path），
        // 因此查找赋值行时必须忽略大小写。
        val valueLineStart = findAssignmentLine(text, name) ?: return null
        val valueStart = valueLineStart + name.length + 1
        val valueEnd = if (markerLineStart > valueLineStart) {
            markerLineStart
        } else {
            endOfPrefixedValue(text, valueStart, name)
        }
        var value = text.substring(valueStart, valueEnd)
        if (value.endsWith("\r\n")) {
            value = value.dropLast(2)
        } else if (value.endsWith("\n") || value.endsWith("\r")) {
            value = value.dropLast(1)
        }
        return value
    }

    private fun lineStartOf(text: String, index: Int): Int {
        if (index <= 0) {
            return 0
        }
        val previousBreak = text.lastIndexOf('\n', index - 1)
        return if (previousBreak < 0) 0 else previousBreak + 1
    }

    private fun findAssignmentLine(text: String, name: String): Int? {
        var lineStart = 0
        while (lineStart < text.length) {
            if (text.regionMatches(lineStart, name, 0, name.length, ignoreCase = true) &&
                lineStart + name.length < text.length &&
                text[lineStart + name.length] == '='
            ) {
                return lineStart
            }
            val nextBreak = text.indexOf('\n', lineStart)
            if (nextBreak < 0) {
                return null
            }
            lineStart = nextBreak + 1
        }
        return null
    }

    private fun endOfPrefixedValue(text: String, valueStart: Int, name: String): Int {
        var lineStart = valueStart
        while (lineStart < text.length) {
            val nextBreak = text.indexOf('\n', lineStart)
            if (nextBreak < 0) {
                return text.length
            }
            lineStart = nextBreak + 1
            if (lineStart >= text.length) {
                return text.length
            }
            val lineEnd = text.indexOf('\n', lineStart).let { if (it < 0) text.length else it }
            val line = text.substring(lineStart, lineEnd).removeSuffix("\r")
            val eq = line.indexOf('=')
            if (eq > 0) {
                val nextName = line.substring(0, eq)
                if (nextName.startsWith(name, ignoreCase = true) && nextName.none { it == '\u0001' }) {
                    return lineStart
                }
            }
        }
        return text.length
    }

    private fun parseWindowsDumpRecord(line: String, dumpDir: File?): Pair<String, String>? {
        if (dumpDir == null) {
            return null
        }
        val parts = line.trimEnd().split(' ')
        if (parts.size != 5 || parts[0] != ENV_DUMP_MARK) {
            return null
        }
        val key = parts[1]
        val id = parts[2]
        val kind = parts[3]
        val sentinel = parts[4]
        if (!varNameRegex.matches(key) || !DUMP_ID_REGEX.matches(id)) {
            return null
        }
        val dump = File(dumpDir, "$id.dmp")
        if (!dump.isFile) {
            return null
        }
        val bytes = dump.readBytes()
        val value = when (kind) {
            "env" -> extractWindowsSetDump(bytes, sentinel) ?: return null
            "file" -> String(bytes, Charsets.UTF_8).removePrefix("\uFEFF")
            else -> return null
        }
        return key to value
    }

    private val DUMP_ID_REGEX = Regex("^[0-9]{1,15}$")

    private fun readScriptContext(workspace: File, file: String): Map<String, String> {
        val f = File(workspace, file)
        if (!f.exists() || f.isDirectory) {
            return mapOf()
        }

        val lines = f.readLines()
        return if (lines.isEmpty()) {
            mapOf()
        } else {
            // KEY-VALUE
            lines.filter { it.contains("=") }.map {
                val split = it.split("=", ignoreCase = false, limit = 2)
                split[0].trim() to split[1].trim()
            }.toMap()
        }
    }
}
