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

import com.tencent.devops.ai.constant.AiInteractAttachmentKind
import com.tencent.devops.ai.constant.AiInteractAttachmentStatus
import com.tencent.devops.ai.constant.AiInteractConstants
import com.tencent.devops.ai.constant.AiInteractSessionStatus
import com.tencent.devops.ai.constant.AiMessageCode
import com.tencent.devops.ai.dao.AiInteractAttachmentDao
import com.tencent.devops.ai.dao.AiInteractSessionDao
import com.tencent.devops.ai.pojo.AiInteractAttachmentPreviewVO
import com.tencent.devops.ai.pojo.AiInteractAttachmentRef
import com.tencent.devops.ai.pojo.AiInteractAttachmentVO
import com.tencent.devops.common.api.exception.ErrorCodeException
import com.tencent.devops.model.ai.tables.records.TAiInteractAttachmentRecord
import com.tencent.devops.model.ai.tables.records.TAiInteractSessionRecord
import jakarta.servlet.http.HttpServletResponse
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.time.LocalDateTime
import java.util.Locale
import java.util.UUID
import org.jooq.DSLContext
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.stereotype.Service

/**
 * 交互式 AI 附件与产物核心服务：
 * - 构建端上传至私有仓（STAGED）+ 幂等去重 + 单文件/单会话容量限额
 * - 发卡 / done 事件事务内原子绑定（STAGED -> BOUND）+ https 外链（LINK）
 * - 用户端同源按需预览（文本 ≤256KiB JSON / 安全图片流）与强制附件下载
 */
@Service
class AiInteractAttachmentService @Autowired constructor(
    private val dslContext: DSLContext,
    private val sessionDao: AiInteractSessionDao,
    private val attachmentDao: AiInteractAttachmentDao,
    private val storage: AiInteractAttachmentStorage
) {

    fun uploadStaged(
        session: TAiInteractSessionRecord,
        rawFileName: String?,
        suggestedKind: String?,
        idempotencyKey: String?,
        inputStream: InputStream
    ): AiInteractAttachmentVO {
        val status = runCatching { AiInteractSessionStatus.valueOf(session.status) }
            .getOrDefault(AiInteractSessionStatus.FAILED)
        if (status.isTerminal()) {
            throw ErrorCodeException(
                errorCode = AiMessageCode.INTERACT_SESSION_INVALID_STATE,
                defaultMessage = "Cannot upload attachment to terminal session (status=${session.status})"
            )
        }
        val cleanIdem = idempotencyKey?.trim()?.takeIf { it.isNotBlank() }?.take(128)
        if (cleanIdem != null) {
            val existing = attachmentDao.getBySessionAndIdempotencyKey(dslContext, session.sessionId, cleanIdem)
            if (existing != null) {
                if (existing.status == AiInteractAttachmentStatus.STAGED.name) {
                    return toVO(existing)
                }
                if (existing.status == AiInteractAttachmentStatus.BOUND.name && existing.objectKey.isNotBlank()) {
                    return cloneStagedFromBound(
                        session = session,
                        existing = existing,
                        rawFileName = rawFileName,
                        idempotencyKey = cleanIdem
                    )
                }
            }
        }

        val bytes = readBoundedBytes(inputStream, AiInteractConstants.MAX_ATTACHMENT_BYTES)
        val currentTotal = attachmentDao.sumFileSizeBySession(dslContext, session.sessionId)
        if (currentTotal + bytes.size.toLong() > AiInteractConstants.MAX_SESSION_ATTACHMENT_BYTES) {
            throw ErrorCodeException(
                errorCode = AiMessageCode.INTERACT_ATTACHMENT_TOO_LARGE,
                defaultMessage = "Session total attachment size exceeds 50MiB limit"
            )
        }

        val safeName = sanitizeDisplayName(rawFileName)
        val (kind, mimeType) = classifyFile(safeName, suggestedKind)
        val sha256 = sha256Hex(bytes)
        val attachmentId = "att-${UUID.randomUUID().toString().replace("-", "").take(20)}"
        val pipelineSegment = session.pipelineId.ifBlank { "default" }
        val objectKey = "$pipelineSegment/${session.buildId}/${session.taskId}/" +
            "${session.executeCount}/${session.sessionId}/$attachmentId"

        storage.upload(session.projectId, objectKey, bytes)
        val expireAt = LocalDateTime.now().plusHours(AiInteractConstants.STAGED_ATTACHMENT_TTL_HOURS)
        attachmentDao.create(
            dslContext = dslContext,
            attachmentId = attachmentId,
            sessionId = session.sessionId,
            objectKey = objectKey,
            fileName = safeName,
            kind = kind.name,
            mimeType = mimeType,
            fileSize = bytes.size.toLong(),
            sha256 = sha256,
            idempotencyKey = cleanIdem,
            status = AiInteractAttachmentStatus.STAGED,
            expireAt = expireAt
        )
        return AiInteractAttachmentVO(
            id = attachmentId,
            name = safeName,
            kind = kind,
            mimeType = mimeType,
            size = bytes.size.toLong(),
            sha256 = sha256,
            url = null,
            previewable = isPreviewable(kind, mimeType)
        )
    }

    fun validateAttachmentRefs(refs: List<AiInteractAttachmentRef>?) {
        if (refs.isNullOrEmpty()) return
        if (refs.size > AiInteractConstants.MAX_ATTACHMENTS_PER_CARD) {
            throw invalidAttachment(
                "Attachments per card/summary cannot exceed ${AiInteractConstants.MAX_ATTACHMENTS_PER_CARD}"
            )
        }
        val seenIds = mutableSetOf<String>()
        refs.forEach { ref ->
            val isLink = ref.kind == AiInteractAttachmentKind.LINK || !ref.url.isNullOrBlank()
            if (isLink) {
                val url = ref.url?.trim().orEmpty()
                val name = ref.name?.trim().orEmpty()
                if (name.isBlank() || name.length > 255) {
                    throw invalidAttachment("LINK attachment requires non-blank name (<= 255 chars)")
                }
                validateSafeHttpsUrl(url)
            } else {
                val id = ref.id?.trim().orEmpty()
                if (id.isBlank() || id.length > 64) {
                    throw invalidAttachment("File attachment requires valid uploaded attachment id")
                }
                if (!seenIds.add(id)) {
                    throw invalidAttachment("Duplicate attachment id: $id")
                }
            }
        }
    }

    fun bindAttachmentsInTx(
        tx: DSLContext,
        session: TAiInteractSessionRecord,
        refs: List<AiInteractAttachmentRef>?,
        cardId: String?,
        roundNo: Int?,
        eventSeq: Long
    ): List<AiInteractAttachmentVO> {
        if (refs.isNullOrEmpty()) return emptyList()
        validateAttachmentRefs(refs)
        val boundExpireAt = LocalDateTime.now().plusDays(AiInteractConstants.BOUND_ATTACHMENT_TTL_DAYS)
        return refs.map { ref ->
            val isLink = ref.kind == AiInteractAttachmentKind.LINK || !ref.url.isNullOrBlank()
            if (isLink) {
                val url = ref.url!!.trim()
                val name = sanitizeDisplayName(ref.name)
                val linkId = "lnk-${UUID.randomUUID().toString().replace("-", "").take(20)}"
                attachmentDao.create(
                    dslContext = tx,
                    attachmentId = linkId,
                    sessionId = session.sessionId,
                    cardId = cardId,
                    eventSeq = eventSeq,
                    roundNo = roundNo,
                    objectKey = "",
                    fileName = name,
                    kind = AiInteractAttachmentKind.LINK.name,
                    mimeType = "text/uri-list",
                    fileSize = 0L,
                    sha256 = "",
                    externalUrl = url,
                    status = AiInteractAttachmentStatus.BOUND,
                    expireAt = boundExpireAt
                )
                AiInteractAttachmentVO(
                    id = linkId,
                    name = name,
                    kind = AiInteractAttachmentKind.LINK,
                    mimeType = "text/uri-list",
                    size = 0L,
                    sha256 = "",
                    url = url,
                    previewable = false
                )
            } else {
                val id = ref.id!!.trim()
                val record = attachmentDao.getById(tx, id)
                    ?: throw ErrorCodeException(
                        errorCode = AiMessageCode.INTERACT_ATTACHMENT_NOT_FOUND,
                        defaultMessage = "Attachment not found: $id"
                    )
                if (record.sessionId != session.sessionId) {
                    throw invalidAttachment("Attachment $id does not belong to session ${session.sessionId}")
                }
                val displayName = ref.name?.trim()?.takeIf { it.isNotBlank() }?.let { sanitizeDisplayName(it) }
                if (record.status == AiInteractAttachmentStatus.STAGED.name) {
                    val updated = if (cardId != null && roundNo != null) {
                        attachmentDao.bindToCard(
                            dslContext = tx,
                            sessionId = session.sessionId,
                            attachmentId = id,
                            cardId = cardId,
                            roundNo = roundNo,
                            eventSeq = eventSeq,
                            displayName = displayName,
                            expireAt = boundExpireAt
                        )
                    } else {
                        attachmentDao.bindToDoneEvent(
                            dslContext = tx,
                            sessionId = session.sessionId,
                            attachmentId = id,
                            eventSeq = eventSeq,
                            displayName = displayName,
                            expireAt = boundExpireAt
                        )
                    }
                    if (updated <= 0) {
                        throw invalidAttachment("Attachment $id is already bound or expired")
                    }
                } else if (record.status != AiInteractAttachmentStatus.BOUND.name || record.cardId != cardId) {
                    throw invalidAttachment("Attachment $id is already bound to another target")
                }
                val finalName = displayName ?: record.fileName
                val kind = parseKind(record.kind)
                AiInteractAttachmentVO(
                    id = record.attachmentId,
                    name = finalName,
                    kind = kind,
                    mimeType = record.mimeType,
                    size = record.fileSize,
                    sha256 = record.sha256,
                    url = record.externalUrl,
                    previewable = isPreviewable(kind, record.mimeType)
                )
            }
        }
    }

    fun listBoundGrouped(
        sessionId: String,
        dslContext: DSLContext = this.dslContext
    ): Pair<Map<String, List<AiInteractAttachmentVO>>, List<AiInteractAttachmentVO>> {
        val records = attachmentDao.listBoundBySession(dslContext, sessionId)
        val byCardId = linkedMapOf<String, MutableList<AiInteractAttachmentVO>>()
        val summaryList = mutableListOf<AiInteractAttachmentVO>()
        records.forEach { rec ->
            val vo = toVO(rec)
            val cid = rec.cardId
            if (cid.isNullOrBlank()) {
                summaryList.add(vo)
            } else {
                byCardId.computeIfAbsent(cid) { mutableListOf() }.add(vo)
            }
        }
        return byCardId to summaryList
    }

    fun previewText(
        session: TAiInteractSessionRecord,
        attachmentId: String
    ): AiInteractAttachmentPreviewVO {
        val record = requireBoundAttachment(session.sessionId, attachmentId)
        val kind = parseKind(record.kind)
        if (kind !in TEXT_PREVIEW_KINDS) {
            throw ErrorCodeException(
                errorCode = AiMessageCode.INTERACT_ATTACHMENT_PREVIEW_UNSUPPORTED,
                defaultMessage = "Text preview is not supported for attachment kind=$kind"
            )
        }
        val (bytes, truncated) = storage.readBytes(
            projectId = session.projectId,
            objectKey = record.objectKey,
            maxBytes = AiInteractConstants.MAX_TEXT_PREVIEW_BYTES
        )
        return AiInteractAttachmentPreviewVO(
            id = record.attachmentId,
            name = record.fileName,
            kind = kind,
            mimeType = record.mimeType,
            size = record.fileSize,
            content = String(bytes, StandardCharsets.UTF_8),
            truncated = truncated
        )
    }

    fun streamImage(
        session: TAiInteractSessionRecord,
        attachmentId: String,
        response: HttpServletResponse
    ) {
        val record = requireBoundAttachment(session.sessionId, attachmentId)
        val kind = parseKind(record.kind)
        if (kind != AiInteractAttachmentKind.IMAGE || record.mimeType !in SAFE_IMAGE_MIMES) {
            throw ErrorCodeException(
                errorCode = AiMessageCode.INTERACT_ATTACHMENT_PREVIEW_UNSUPPORTED,
                defaultMessage = "Safe image preview is not supported for mimeType=${record.mimeType}"
            )
        }
        response.contentType = record.mimeType
        response.setHeader("X-Content-Type-Options", "nosniff")
        response.setHeader("Cache-Control", "private, max-age=3600")
        response.setHeader("Content-Security-Policy", "default-src 'none'; sandbox")
        storage.streamTo(session.projectId, record.objectKey, response.outputStream)
        response.flushBuffer()
    }

    fun download(
        session: TAiInteractSessionRecord,
        attachmentId: String,
        response: HttpServletResponse
    ) {
        val record = requireBoundAttachment(session.sessionId, attachmentId)
        val kind = parseKind(record.kind)
        if (kind == AiInteractAttachmentKind.LINK || record.objectKey.isBlank()) {
            throw ErrorCodeException(
                errorCode = AiMessageCode.INTERACT_ATTACHMENT_PREVIEW_UNSUPPORTED,
                defaultMessage = "External link attachment cannot be downloaded from storage"
            )
        }
        val encodedName = URLEncoder.encode(record.fileName, StandardCharsets.UTF_8.name())
            .replace("+", "%20")
        val asciiFallback = record.fileName.replace(Regex("[^A-Za-z0-9._-]"), "_")
            .ifBlank { "attachment.bin" }
        response.contentType = "application/octet-stream"
        response.setHeader("X-Content-Type-Options", "nosniff")
        response.setHeader(
            "Content-Disposition",
            "attachment; filename=\"$asciiFallback\"; filename*=UTF-8''$encodedName"
        )
        storage.streamTo(session.projectId, record.objectKey, response.outputStream)
        response.flushBuffer()
    }

    fun cleanupExpiredStaged(now: LocalDateTime): Int {
        val expired = attachmentDao.listExpiredStaged(dslContext, now)
        if (expired.isEmpty()) return 0
        var count = 0
        expired.forEach { record ->
            attachmentDao.markExpired(dslContext, record.attachmentId)
            val session = sessionDao.getById(dslContext, record.sessionId)
            if (session != null && record.objectKey.isNotBlank()) {
                val activeRefs = attachmentDao.countActiveByObjectKey(
                    dslContext = dslContext,
                    sessionId = record.sessionId,
                    objectKey = record.objectKey
                )
                if (activeRefs <= 0) {
                    storage.deleteQuietly(session.projectId, record.objectKey)
                }
            }
            count++
        }
        if (count > 0) {
            logger.info("[AiInteractAttachment] Cleaned up {} expired STAGED attachments", count)
        }
        return count
    }

    /**
     * 同内容附件已在早期轮次 BOUND 后再次上传时，复用既有 objectKey（免重复传仓），
     * 新建一条 STAGED 元数据记录返回新 attachmentId，确保可绑定到新轮次卡片或摘要。
     */
    private fun cloneStagedFromBound(
        session: TAiInteractSessionRecord,
        existing: TAiInteractAttachmentRecord,
        rawFileName: String?,
        idempotencyKey: String
    ): AiInteractAttachmentVO {
        val currentTotal = attachmentDao.sumFileSizeBySession(dslContext, session.sessionId)
        if (currentTotal + existing.fileSize > AiInteractConstants.MAX_SESSION_ATTACHMENT_BYTES) {
            throw ErrorCodeException(
                errorCode = AiMessageCode.INTERACT_ATTACHMENT_TOO_LARGE,
                defaultMessage = "Session total attachment size exceeds 50MiB limit"
            )
        }
        val attachmentId = "att-${UUID.randomUUID().toString().replace("-", "").take(20)}"
        val safeName = rawFileName?.takeIf { it.isNotBlank() }?.let { sanitizeDisplayName(it) } ?: existing.fileName
        val expireAt = LocalDateTime.now().plusHours(AiInteractConstants.STAGED_ATTACHMENT_TTL_HOURS)
        attachmentDao.create(
            dslContext = dslContext,
            attachmentId = attachmentId,
            sessionId = session.sessionId,
            objectKey = existing.objectKey,
            fileName = safeName,
            kind = existing.kind,
            mimeType = existing.mimeType,
            fileSize = existing.fileSize,
            sha256 = existing.sha256,
            idempotencyKey = idempotencyKey,
            status = AiInteractAttachmentStatus.STAGED,
            expireAt = expireAt
        )
        val kind = parseKind(existing.kind)
        return AiInteractAttachmentVO(
            id = attachmentId,
            name = safeName,
            kind = kind,
            mimeType = existing.mimeType,
            size = existing.fileSize,
            sha256 = existing.sha256,
            url = null,
            previewable = isPreviewable(kind, existing.mimeType)
        )
    }

    private fun requireBoundAttachment(
        sessionId: String,
        attachmentId: String
    ): TAiInteractAttachmentRecord {
        val record = attachmentDao.getById(dslContext, attachmentId)
            ?: throw ErrorCodeException(
                errorCode = AiMessageCode.INTERACT_ATTACHMENT_NOT_FOUND,
                defaultMessage = "Attachment not found: $attachmentId"
            )
        if (record.sessionId != sessionId || record.status != AiInteractAttachmentStatus.BOUND.name) {
            throw ErrorCodeException(
                errorCode = AiMessageCode.INTERACT_ATTACHMENT_NOT_FOUND,
                defaultMessage = "Attachment $attachmentId is not accessible in session $sessionId"
            )
        }
        return record
    }

    private fun readBoundedBytes(inputStream: InputStream, maxBytes: Long): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0L
        inputStream.use { stream ->
            while (true) {
                val read = stream.read(buf)
                if (read <= 0) break
                total += read
                if (total > maxBytes) {
                    throw ErrorCodeException(
                        errorCode = AiMessageCode.INTERACT_ATTACHMENT_TOO_LARGE,
                        defaultMessage = "Attachment exceeds single-file limit of ${maxBytes / (1024 * 1024)}MiB"
                    )
                }
                out.write(buf, 0, read)
            }
        }
        return out.toByteArray()
    }

    private fun validateSafeHttpsUrl(rawUrl: String) {
        if (rawUrl.isBlank() || rawUrl.length > 1024 || rawUrl.any { it.isWhitespace() || it.isISOControl() }) {
            throw invalidAttachment("Invalid LINK url")
        }
        val uri = runCatching { URI(rawUrl) }.getOrNull()
            ?: throw invalidAttachment("Malformed LINK url")
        if (!uri.scheme.equals("https", ignoreCase = true) || uri.host.isNullOrBlank()) {
            throw invalidAttachment("LINK attachment only accepts https:// URLs")
        }
    }

    private fun sanitizeDisplayName(raw: String?): String {
        val base = raw.orEmpty()
            .replace('\\', '/')
            .substringAfterLast('/')
            .replace(Regex("[\\r\\n\\t\\x00-\\x1F]"), "")
            .trim()
            .take(200)
        return base.ifBlank { "attachment.bin" }
    }

    private fun classifyFile(
        fileName: String,
        suggestedKind: String?
    ): Pair<AiInteractAttachmentKind, String> {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        // HTML / SVG 一律归为不可在线预览的 BINARY，防止 XSS
        if (ext in FORBIDDEN_INLINE_EXTS) {
            return AiInteractAttachmentKind.BINARY to "application/octet-stream"
        }
        return when (ext) {
            "md", "markdown" -> AiInteractAttachmentKind.MARKDOWN to "text/markdown"
            "diff", "patch" -> AiInteractAttachmentKind.DIFF to "text/x-diff"
            "png" -> AiInteractAttachmentKind.IMAGE to "image/png"
            "jpg", "jpeg" -> AiInteractAttachmentKind.IMAGE to "image/jpeg"
            "webp" -> AiInteractAttachmentKind.IMAGE to "image/webp"
            "gif" -> AiInteractAttachmentKind.IMAGE to "image/gif"
            in CODE_EXTS -> AiInteractAttachmentKind.CODE to "text/plain"
            "txt", "log", "csv" -> AiInteractAttachmentKind.TEXT to "text/plain"
            else -> {
                val hint = suggestedKind?.trim()?.uppercase(Locale.ROOT)
                when (hint) {
                    "MARKDOWN" -> AiInteractAttachmentKind.MARKDOWN to "text/markdown"
                    "DIFF" -> AiInteractAttachmentKind.DIFF to "text/x-diff"
                    "CODE" -> AiInteractAttachmentKind.CODE to "text/plain"
                    "TEXT" -> AiInteractAttachmentKind.TEXT to "text/plain"
                    else -> AiInteractAttachmentKind.BINARY to "application/octet-stream"
                }
            }
        }
    }

    private fun isPreviewable(kind: AiInteractAttachmentKind, mimeType: String): Boolean {
        return kind in TEXT_PREVIEW_KINDS ||
            (kind == AiInteractAttachmentKind.IMAGE && mimeType in SAFE_IMAGE_MIMES)
    }

    private fun parseKind(raw: String?): AiInteractAttachmentKind {
        return runCatching { AiInteractAttachmentKind.valueOf(raw.orEmpty()) }
            .getOrDefault(AiInteractAttachmentKind.BINARY)
    }

    private fun toVO(record: TAiInteractAttachmentRecord): AiInteractAttachmentVO {
        val kind = parseKind(record.kind)
        return AiInteractAttachmentVO(
            id = record.attachmentId,
            name = record.fileName,
            kind = kind,
            mimeType = record.mimeType,
            size = record.fileSize,
            sha256 = record.sha256,
            url = record.externalUrl,
            previewable = isPreviewable(kind, record.mimeType)
        )
    }

    private fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun invalidAttachment(message: String) = ErrorCodeException(
        errorCode = AiMessageCode.INTERACT_ATTACHMENT_INVALID,
        params = arrayOf(message),
        defaultMessage = message
    )

    companion object {
        private val logger = LoggerFactory.getLogger(AiInteractAttachmentService::class.java)

        private val TEXT_PREVIEW_KINDS = setOf(
            AiInteractAttachmentKind.MARKDOWN,
            AiInteractAttachmentKind.TEXT,
            AiInteractAttachmentKind.CODE,
            AiInteractAttachmentKind.DIFF
        )

        private val SAFE_IMAGE_MIMES = setOf(
            "image/png",
            "image/jpeg",
            "image/webp",
            "image/gif"
        )

        private val FORBIDDEN_INLINE_EXTS = setOf("html", "htm", "xhtml", "svg", "svgz")

        private val CODE_EXTS = setOf(
            "kt", "kts", "java", "ts", "tsx", "js", "jsx", "mjs", "cjs", "vue",
            "py", "go", "rs", "c", "cc", "cpp", "h", "hpp", "sh", "bash", "zsh",
            "json", "yaml", "yml", "toml", "xml", "sql", "css", "scss", "less",
            "properties", "ini", "conf", "dockerfile", "gradle", "groovy"
        )
    }
}
