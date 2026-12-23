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

package com.tencent.devops.ai.service

import com.github.benmanes.caffeine.cache.Caffeine
import com.tencent.devops.ai.constant.AiInteractConstants
import com.tencent.devops.common.api.constant.SYSTEM
import com.tencent.devops.common.api.exception.RemoteServiceException
import com.tencent.devops.common.archive.client.BkRepoClient
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Service

/**
 * 交互式 AI 过程附件私有对象存储（BKRepo 独立私有仓 `ai-interact`，display=false）。
 *
 * - 与 `pipeline`/`custom`/`report` 仓物理隔离，不会污染「构建制品」或「产出报告」Tab；
 * - 未启用 BKRepo 时（如本地单测/磁盘模式）自动降级到隔离临时目录，便于端到端开发与单测。
 */
@Service
class AiInteractAttachmentStorage @Autowired constructor(
    private val bkRepoClient: BkRepoClient?,
    @Value("\${ai.interact.attachment.local-dir:}")
    private val localDirConfig: String
) {

    fun upload(projectId: String, objectKey: String, bytes: ByteArray) {
        val cleanKey = sanitizeObjectKey(objectKey)
        if (useBkRepo()) {
            ensurePrivateRepo(projectId)
            bkRepoClient!!.uploadFile(
                userId = SYSTEM,
                projectId = projectId,
                repoName = AiInteractConstants.REPO_AI_INTERACT,
                path = cleanKey,
                inputStream = ByteArrayInputStream(bytes)
            )
            return
        }
        val target = resolveLocalFile(projectId, cleanKey)
        target.parentFile?.mkdirs()
        target.writeBytes(bytes)
    }

    fun readBytes(projectId: String, objectKey: String, maxBytes: Int): Pair<ByteArray, Boolean> {
        val cleanKey = sanitizeObjectKey(objectKey)
        val probeLimit = maxBytes + 1
        val out = BoundedCaptureOutputStream(probeLimit)
        if (useBkRepo()) {
            try {
                bkRepoClient!!.downloadFile(
                    userId = SYSTEM,
                    projectId = projectId,
                    repoName = AiInteractConstants.REPO_AI_INTERACT,
                    fullPath = cleanKey,
                    outputStream = out,
                    connectTimeoutSeconds = DOWNLOAD_CONNECT_TIMEOUT_SEC,
                    readTimeoutSeconds = DOWNLOAD_READ_TIMEOUT_SEC
                )
            } catch (e: BoundedLimitReachedException) {
                logger.debug("[AiInteractStorage] Truncated preview read at {} bytes: {}", maxBytes, cleanKey)
            }
        } else {
            val file = resolveLocalFile(projectId, cleanKey)
            if (!file.isFile) {
                throw IOException("Attachment object not found: $cleanKey")
            }
            file.inputStream().use { input ->
                val buf = ByteArray(8192)
                var remaining = probeLimit
                while (remaining > 0) {
                    val read = input.read(buf, 0, minOf(buf.size, remaining))
                    if (read <= 0) break
                    out.write(buf, 0, read)
                    remaining -= read
                }
            }
        }
        val raw = out.toByteArray()
        return if (raw.size > maxBytes) {
            raw.copyOf(maxBytes) to true
        } else {
            raw to false
        }
    }

    fun streamTo(projectId: String, objectKey: String, outputStream: OutputStream) {
        val cleanKey = sanitizeObjectKey(objectKey)
        if (useBkRepo()) {
            bkRepoClient!!.downloadFile(
                userId = SYSTEM,
                projectId = projectId,
                repoName = AiInteractConstants.REPO_AI_INTERACT,
                fullPath = cleanKey,
                outputStream = outputStream,
                connectTimeoutSeconds = DOWNLOAD_CONNECT_TIMEOUT_SEC,
                readTimeoutSeconds = DOWNLOAD_READ_TIMEOUT_SEC
            )
            return
        }
        val file = resolveLocalFile(projectId, cleanKey)
        if (!file.isFile) {
            throw IOException("Attachment object not found: $cleanKey")
        }
        file.inputStream().use { it.copyTo(outputStream) }
    }

    fun deleteQuietly(projectId: String, objectKey: String) {
        val cleanKey = objectKey.trim().removePrefix("/")
        if (cleanKey.isBlank()) return
        runCatching {
            if (useBkRepo()) {
                bkRepoClient!!.delete(
                    userId = SYSTEM,
                    projectId = projectId,
                    repoName = AiInteractConstants.REPO_AI_INTERACT,
                    path = cleanKey
                )
            } else {
                resolveLocalFile(projectId, cleanKey).delete()
            }
        }.onFailure {
            logger.warn(
                "[AiInteractStorage] Delete object failed: projectId={}, key={}, err={}",
                projectId, cleanKey, it.message
            )
        }
    }

    private fun useBkRepo(): Boolean = bkRepoClient != null && bkRepoClient.useBkRepo()

    private fun ensurePrivateRepo(projectId: String) {
        repoReadyCache.get(projectId) {
            bkRepoClient!!.ensureHiddenGenericRepo(
                userId = REPO_CREATE_USER,
                projectId = projectId,
                repoName = AiInteractConstants.REPO_AI_INTERACT
            )
            true
        }
    }

    private fun sanitizeObjectKey(raw: String): String {
        val cleaned = raw.trim().removePrefix("/")
        if (cleaned.isBlank() || cleaned.contains("..") || cleaned.contains('\\')) {
            throw IllegalArgumentException("Invalid attachment object key: $raw")
        }
        return cleaned
    }

    private fun resolveLocalFile(projectId: String, cleanKey: String): File {
        val baseDir: Path = if (localDirConfig.isNotBlank()) {
            Paths.get(localDirConfig).toAbsolutePath().normalize()
        } else {
            Paths.get(System.getProperty("java.io.tmpdir"), "bkci-ai-interact-attachments")
                .toAbsolutePath()
                .normalize()
        }
        Files.createDirectories(baseDir)
        val resolved = baseDir.resolve(projectId).resolve(cleanKey).normalize()
        if (!resolved.startsWith(baseDir)) {
            throw IllegalArgumentException("Resolved attachment path escapes storage root")
        }
        return resolved.toFile()
    }

    private class BoundedLimitReachedException : RuntimeException()

    private class BoundedCaptureOutputStream(private val limit: Int) : ByteArrayOutputStream() {
        override fun write(b: Int) {
            if (count >= limit) throw BoundedLimitReachedException()
            super.write(b)
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            if (count >= limit) throw BoundedLimitReachedException()
            val allowed = minOf(len, limit - count)
            super.write(b, off, allowed)
            if (allowed < len) throw BoundedLimitReachedException()
        }
    }

    companion object {
        private val logger = LoggerFactory.getLogger(AiInteractAttachmentStorage::class.java)
        private const val REPO_CREATE_USER = "admin"
        private const val ERROR_REPO_EXISTED = 251007
        private const val DOWNLOAD_CONNECT_TIMEOUT_SEC = 10L
        private const val DOWNLOAD_READ_TIMEOUT_SEC = 30L
        private const val REPO_CACHE_MAX = 100_000L

        private val repoReadyCache = Caffeine.newBuilder()
            .maximumSize(REPO_CACHE_MAX)
            .build<String, Boolean>()
    }
}
