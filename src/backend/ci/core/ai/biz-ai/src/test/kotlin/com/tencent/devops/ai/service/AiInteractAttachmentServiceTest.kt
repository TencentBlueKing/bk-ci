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
import com.tencent.devops.ai.pojo.AiInteractAttachmentRef
import com.tencent.devops.common.api.exception.ErrorCodeException
import com.tencent.devops.model.ai.tables.TAiInteractAttachment
import com.tencent.devops.model.ai.tables.TAiInteractSession
import com.tencent.devops.model.ai.tables.records.TAiInteractAttachmentRecord
import com.tencent.devops.model.ai.tables.records.TAiInteractSessionRecord
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import jakarta.servlet.ServletOutputStream
import jakarta.servlet.WriteListener
import jakarta.servlet.http.HttpServletResponse
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.time.LocalDateTime
import org.jooq.DSLContext
import org.jooq.SQLDialect
import org.jooq.impl.DSL
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class AiInteractAttachmentServiceTest {

    private val dslContext = mockk<DSLContext>(relaxed = true)
    private val sessionDao = mockk<AiInteractSessionDao>(relaxed = true)
    private val attachmentDao = mockk<AiInteractAttachmentDao>(relaxed = true)
    private val storage = AiInteractAttachmentStorage(bkRepoClient = null, localDirConfig = "")
    private val realDsl = DSL.using(SQLDialect.MYSQL)

    private lateinit var service: AiInteractAttachmentService

    @BeforeEach
    fun setUp() {
        every { attachmentDao.getBySessionAndIdempotencyKey(any(), any(), any()) } returns null
        service = AiInteractAttachmentService(
            dslContext = dslContext,
            sessionDao = sessionDao,
            attachmentDao = attachmentDao,
            storage = storage
        )
    }

    @Test
    fun `upload markdown succeeds and returns previewable VO`() {
        val session = buildSession("s-1")
        every { attachmentDao.sumFileSizeBySession(dslContext, "s-1") } returns 0L
        every {
            attachmentDao.create(
                dslContext = any(), attachmentId = any(), sessionId = any(), cardId = any(),
                eventSeq = any(), roundNo = any(), objectKey = any(), fileName = any(),
                kind = any(), mimeType = any(), fileSize = any(), sha256 = any(),
                externalUrl = any(), idempotencyKey = any(), status = any(), expireAt = any()
            )
        } returns 1

        val vo = service.uploadStaged(
            session = session,
            rawFileName = "../docs/plan.md",
            suggestedKind = null,
            idempotencyKey = "sha-plan-1",
            inputStream = ByteArrayInputStream("# Plan\nStep 1".toByteArray(StandardCharsets.UTF_8))
        )

        assertEquals("plan.md", vo.name)
        assertEquals(AiInteractAttachmentKind.MARKDOWN, vo.kind)
        assertEquals("text/markdown", vo.mimeType)
        assertTrue(vo.previewable)
        assertTrue(vo.id.startsWith("att-"))
    }

    @Test
    fun `html and svg are downgraded to non-previewable BINARY`() {
        val session = buildSession("s-2")
        every { attachmentDao.sumFileSizeBySession(dslContext, "s-2") } returns 0L

        val htmlVo = service.uploadStaged(
            session = session,
            rawFileName = "report.html",
            suggestedKind = "TEXT",
            idempotencyKey = null,
            inputStream = ByteArrayInputStream("<script>alert(1)</script>".toByteArray())
        )
        val svgVo = service.uploadStaged(
            session = session,
            rawFileName = "diagram.svg",
            suggestedKind = "IMAGE",
            idempotencyKey = null,
            inputStream = ByteArrayInputStream("<svg onload=alert(1)/>".toByteArray())
        )

        assertEquals(AiInteractAttachmentKind.BINARY, htmlVo.kind)
        assertFalse(htmlVo.previewable)
        assertEquals(AiInteractAttachmentKind.BINARY, svgVo.kind)
        assertFalse(svgVo.previewable)
    }

    @Test
    fun `idempotency key returns existing attachment without re-uploading`() {
        val session = buildSession("s-idem")
        val existing = buildAttachmentRecord(
            id = "att-existing",
            sessionId = "s-idem",
            fileName = "diff.patch",
            kind = AiInteractAttachmentKind.DIFF.name,
            mimeType = "text/x-diff",
            status = AiInteractAttachmentStatus.STAGED.name
        )
        every { attachmentDao.getBySessionAndIdempotencyKey(dslContext, "s-idem", "key-1") } returns existing

        val vo = service.uploadStaged(
            session = session,
            rawFileName = "diff.patch",
            suggestedKind = null,
            idempotencyKey = "key-1",
            inputStream = ByteArrayInputStream("diff".toByteArray())
        )

        assertEquals("att-existing", vo.id)
        verify(exactly = 0) {
            attachmentDao.create(
                dslContext = any(), attachmentId = any(), sessionId = any(), cardId = any(),
                eventSeq = any(), roundNo = any(), objectKey = any(), fileName = any(),
                kind = any(), mimeType = any(), fileSize = any(), sha256 = any(),
                externalUrl = any(), idempotencyKey = any(), status = any(), expireAt = any()
            )
        }
    }

    @Test
    fun `re-uploading same idempotency key after BOUND clones fresh STAGED row reusing objectKey`() {
        val session = buildSession("s-rebind")
        val bound = buildAttachmentRecord(
            id = "att-round1",
            sessionId = "s-rebind",
            objectKey = "p-1/b-1/t-1/1/s-rebind/att-round1",
            fileName = "plan.md",
            kind = AiInteractAttachmentKind.MARKDOWN.name,
            mimeType = "text/markdown",
            fileSize = 42L,
            status = AiInteractAttachmentStatus.BOUND.name
        )
        every { attachmentDao.getBySessionAndIdempotencyKey(dslContext, "s-rebind", "key-same") } returns bound
        every { attachmentDao.sumFileSizeBySession(dslContext, "s-rebind") } returns 42L
        every {
            attachmentDao.create(
                dslContext = any(), attachmentId = any(), sessionId = any(), cardId = any(),
                eventSeq = any(), roundNo = any(), objectKey = any(), fileName = any(),
                kind = any(), mimeType = any(), fileSize = any(), sha256 = any(),
                externalUrl = any(), idempotencyKey = any(), status = any(), expireAt = any()
            )
        } returns 1

        val vo = service.uploadStaged(
            session = session,
            rawFileName = "plan-v2.md",
            suggestedKind = null,
            idempotencyKey = "key-same",
            inputStream = ByteArrayInputStream("# Plan".toByteArray())
        )

        assertTrue(vo.id.startsWith("att-"))
        assertTrue(vo.id != "att-round1")
        assertEquals("plan-v2.md", vo.name)
        assertEquals(AiInteractAttachmentKind.MARKDOWN, vo.kind)
        verify(exactly = 1) {
            attachmentDao.create(
                dslContext = dslContext,
                attachmentId = vo.id,
                sessionId = "s-rebind",
                cardId = null,
                eventSeq = null,
                roundNo = null,
                objectKey = "p-1/b-1/t-1/1/s-rebind/att-round1",
                fileName = "plan-v2.md",
                kind = AiInteractAttachmentKind.MARKDOWN.name,
                mimeType = "text/markdown",
                fileSize = 42L,
                sha256 = "abc",
                externalUrl = null,
                idempotencyKey = "key-same",
                status = AiInteractAttachmentStatus.STAGED,
                expireAt = any()
            )
        }
    }

    @Test
    fun `cleanupExpiredStaged preserves shared objectKey while BOUND row still references it`() {
        val session = buildSession("s-clean")
        val sharedKey = "p-1/b-1/t-1/1/s-clean/att-shared"
        storage.upload(session.projectId, sharedKey, "keep-me".toByteArray())

        val expiredStaged = buildAttachmentRecord(
            id = "att-expired-copy",
            sessionId = "s-clean",
            objectKey = sharedKey,
            fileName = "plan.md",
            kind = AiInteractAttachmentKind.MARKDOWN.name,
            mimeType = "text/markdown",
            status = AiInteractAttachmentStatus.STAGED.name
        )
        val result = realDsl.newResult(TAiInteractAttachment.T_AI_INTERACT_ATTACHMENT)
        result.add(expiredStaged)
        every { attachmentDao.listExpiredStaged(dslContext, any(), any()) } returns result
        every { sessionDao.getById(dslContext, "s-clean") } returns session
        every { attachmentDao.countActiveByObjectKey(dslContext, "s-clean", sharedKey) } returns 1

        val cleaned = service.cleanupExpiredStaged(LocalDateTime.now())
        assertEquals(1, cleaned)
        verify(exactly = 1) { attachmentDao.markExpired(dslContext, "att-expired-copy") }
        val (bytes, _) = storage.readBytes(session.projectId, sharedKey, 1024)
        assertEquals("keep-me", String(bytes, StandardCharsets.UTF_8))
    }

    @Test
    fun `session quota exceeded throws TOO_LARGE`() {
        val session = buildSession("s-quota")
        every {
            attachmentDao.sumFileSizeBySession(dslContext, "s-quota")
        } returns AiInteractConstants.MAX_SESSION_ATTACHMENT_BYTES

        val ex = assertThrows(ErrorCodeException::class.java) {
            service.uploadStaged(
                session = session,
                rawFileName = "extra.txt",
                suggestedKind = null,
                idempotencyKey = null,
                inputStream = ByteArrayInputStream("hello".toByteArray())
            )
        }
        assertEquals(AiMessageCode.INTERACT_ATTACHMENT_TOO_LARGE, ex.errorCode)
    }

    @Test
    fun `validateAttachmentRefs rejects non-https link and excess count`() {
        assertThrows(ErrorCodeException::class.java) {
            service.validateAttachmentRefs(
                listOf(
                    AiInteractAttachmentRef(
                        kind = AiInteractAttachmentKind.LINK,
                        name = "bad",
                        url = "http://x.com"
                    )
                )
            )
        }
        assertThrows(ErrorCodeException::class.java) {
            service.validateAttachmentRefs(
                (1..6).map { AiInteractAttachmentRef(id = "att-$it") }
            )
        }
        service.validateAttachmentRefs(
            listOf(
                AiInteractAttachmentRef(id = "att-1"),
                AiInteractAttachmentRef(
                    kind = AiInteractAttachmentKind.LINK,
                    name = "TAPD",
                    url = "https://tapd.woa.com/story/123"
                )
            )
        )
    }

    @Test
    fun `bind rejects attachment from another session`() {
        val session = buildSession("s-owner")
        val other = buildAttachmentRecord(
            id = "att-foreign",
            sessionId = "s-other",
            fileName = "secret.md",
            kind = AiInteractAttachmentKind.MARKDOWN.name,
            mimeType = "text/markdown",
            status = AiInteractAttachmentStatus.STAGED.name
        )
        every { attachmentDao.getById(dslContext, "att-foreign") } returns other

        val ex = assertThrows(ErrorCodeException::class.java) {
            service.bindAttachmentsInTx(
                tx = dslContext,
                session = session,
                refs = listOf(AiInteractAttachmentRef(id = "att-foreign")),
                cardId = "card-1",
                roundNo = 1,
                eventSeq = 10L
            )
        }
        assertEquals(AiMessageCode.INTERACT_ATTACHMENT_INVALID, ex.errorCode)
    }

    @Test
    fun `previewText returns truncated content and rejects cross-session or binary`() {
        val session = buildSession("s-prev")
        val objectKey = "p-1/b-1/t-1/1/s-prev/att-big"
        val bigText = "A".repeat((AiInteractConstants.MAX_TEXT_PREVIEW_BYTES + 128).toInt())
        storage.upload(session.projectId, objectKey, bigText.toByteArray(StandardCharsets.UTF_8))

        val boundMd = buildAttachmentRecord(
            id = "att-big",
            sessionId = "s-prev",
            objectKey = objectKey,
            fileName = "long.md",
            kind = AiInteractAttachmentKind.MARKDOWN.name,
            mimeType = "text/markdown",
            fileSize = bigText.length.toLong(),
            status = AiInteractAttachmentStatus.BOUND.name
        )
        every { attachmentDao.getById(dslContext, "att-big") } returns boundMd

        val preview = service.previewText(session, "att-big")
        assertTrue(preview.truncated)
        assertEquals(AiInteractConstants.MAX_TEXT_PREVIEW_BYTES.toInt(), preview.content.length)

        val response = mockk<HttpServletResponse>(relaxed = true)
        val baos = ByteArrayOutputStream()
        every { response.outputStream } returns object : ServletOutputStream() {
            override fun write(b: Int) = baos.write(b)
            override fun isReady(): Boolean = true
            override fun setWriteListener(writeListener: WriteListener?) = Unit
        }
        service.download(session, "att-big", response)
        assertEquals(bigText.length, baos.size())
        verify { response.setHeader("X-Content-Type-Options", "nosniff") }
    }

    private fun buildSession(sessionId: String): TAiInteractSessionRecord {
        return realDsl.newRecord(TAiInteractSession.T_AI_INTERACT_SESSION).apply {
            this.sessionId = sessionId
            this.projectId = "proj-1"
            this.pipelineId = "p-1"
            this.buildId = "b-1"
            this.taskId = "t-1"
            this.executeCount = 1
            this.status = AiInteractSessionStatus.RUNNING.name
        }
    }

    private fun buildAttachmentRecord(
        id: String,
        sessionId: String,
        objectKey: String = "p-1/b-1/t-1/1/$sessionId/$id",
        fileName: String,
        kind: String,
        mimeType: String,
        fileSize: Long = 16L,
        status: String
    ): TAiInteractAttachmentRecord {
        return realDsl.newRecord(TAiInteractAttachment.T_AI_INTERACT_ATTACHMENT).apply {
            this.attachmentId = id
            this.sessionId = sessionId
            this.objectKey = objectKey
            this.fileName = fileName
            this.kind = kind
            this.mimeType = mimeType
            this.fileSize = fileSize
            this.sha256 = "abc"
            this.status = status
            this.expireAt = LocalDateTime.now().plusHours(1)
            this.createdTime = LocalDateTime.now()
            this.updatedTime = LocalDateTime.now()
        }
    }
}
