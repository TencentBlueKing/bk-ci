package com.tencent.devops.process.engine.service.record

import com.tencent.devops.common.pipeline.Model
import com.tencent.devops.common.pipeline.container.Stage
import com.tencent.devops.common.pipeline.container.TriggerContainer
import com.tencent.devops.common.pipeline.enums.BuildStatus
import com.tencent.devops.common.pipeline.enums.ChannelCode
import com.tencent.devops.common.pipeline.pojo.PendingItemType
import com.tencent.devops.common.pipeline.pojo.StagePauseCheck
import com.tencent.devops.common.pipeline.pojo.StageReviewGroup
import com.tencent.devops.common.web.utils.I18nUtil
import com.tencent.devops.process.engine.pojo.BuildInfo
import com.tencent.devops.process.engine.service.PipelineContainerService
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkAll
import io.mockk.verify
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class BuildRunningInfoResolverStageSuccessTest {

    private val containerService = mockk<PipelineContainerService>(relaxed = true)
    private val resolver = BuildRunningInfoResolver(
        dslContext = mockk(relaxed = true),
        pipelineBuildDao = mockk(relaxed = true),
        recordContainerDao = mockk(relaxed = true),
        pipelineContainerService = containerService,
        pipelineRepositoryService = mockk(relaxed = true),
        pipelineBuildQualityService = mockk(relaxed = true)
    )

    @BeforeEach
    fun setUp() {
        mockkObject(I18nUtil)
        every { I18nUtil.getRequestUserId() } returns "tester"
        every { I18nUtil.getLanguage(any()) } returns "zh_CN"
        every {
            I18nUtil.getCodeLanMessage(any(), any(), any(), any(), any(), any())
        } answers { firstArg() }
    }

    @AfterEach
    fun tearDown() {
        unmockkAll()
    }

    @Test
    fun stageSuccessKeepsCurrentReviewGroupAsPendingItem() {
        val ctx = context(
            status = BuildStatus.STAGE_SUCCESS,
            checkIn = reviewingCheck(
                StageReviewGroup(id = "g1", name = "开发审核", reviewers = listOf("alice"), status = "PROCESS"),
                StageReviewGroup(id = "g2", name = "运维审核", reviewers = listOf("bob", "cindy"))
            )
        )
        // 完整运行态仍不受理阶段挂起
        assertNull(resolver.resolve(ctx))
        val info = resolver.resolveStageReviewPending(ctx)

        val item = info?.pendingItems?.single()
        assertEquals(1, info?.pendingItemCount)
        assertEquals(PendingItemType.STAGE_REVIEW, item?.itemType)
        assertEquals(listOf("bob", "cindy"), item?.handlers)
        assertEquals("stage-2", item?.stageId)
        // 位置编码是 Model 下标，触发器阶段占 0，页面上的第一个阶段是 1
        assertEquals("1", item?.position)
        assertEquals("绿集群发布", item?.componentPath)
        assertEquals("请确认发布", item?.reviewDesc)
        assertNull(item?.taskId)
        assertNull(info?.waitingJobs)
        assertEquals(0, info?.waitingJobCount)
        verify(exactly = 0) {
            containerService.listContainers(any(), any(), any(), any(), any(), any())
        }
    }

    @Test
    fun stageSuccessWithoutWaitingReviewDoesNotBuildRunningCard() {
        val processed = reviewingCheck(
            StageReviewGroup(id = "g1", name = "开发审核", reviewers = listOf("alice"), status = "PROCESS")
        ).apply { status = BuildStatus.REVIEW_PROCESSED.name }

        assertNull(
            resolver.resolveStageReviewPending(
                context(status = BuildStatus.STAGE_SUCCESS, checkIn = processed)
            )
        )
        assertNull(
            resolver.resolve(
                context(status = BuildStatus.SUCCEED, checkIn = reviewingCheck(
                    StageReviewGroup(id = "g1", name = "开发审核", reviewers = listOf("alice"))
                ))
            )
        )
    }

    @Test
    fun stageQualityGateWaitIsStillPendingOnStageSuccess() {
        val info = resolver.resolveStageReviewPending(
            context(
                status = BuildStatus.STAGE_SUCCESS,
                checkIn = StagePauseCheck(status = BuildStatus.QUALITY_CHECK_WAIT.name)
            )
        )
        val item = info?.pendingItems?.single()
        assertEquals(PendingItemType.STAGE_QUALITY_GATE, item?.itemType)
        assertEquals("stage-2", item?.stageId)
        assertTrue(item?.handlers.isNullOrEmpty())
    }

    private fun reviewingCheck(vararg groups: StageReviewGroup) = StagePauseCheck(
        manualTrigger = true,
        status = BuildStatus.REVIEWING.name,
        reviewDesc = "请确认发布",
        reviewGroups = groups.toMutableList()
    )

    private fun context(status: BuildStatus, checkIn: StagePauseCheck): BuildRunningContext {
        val model = Model(
            name = "pipeline",
            desc = "",
            stages = listOf(
                Stage(id = "stage-0", name = "触发", containers = listOf(TriggerContainer(id = "c0"))),
                Stage(id = "stage-2", name = "绿集群发布", containers = emptyList(), checkIn = checkIn)
            )
        )
        return BuildRunningContext(
            buildInfo = buildInfo(status),
            model = model,
            executeCount = 1,
            queueTime = 1L,
            startTime = 2L,
            triggerDesc = "手动触发"
        )
    }

    private fun buildInfo(status: BuildStatus) = BuildInfo(
        projectId = "p",
        pipelineId = "pipeline",
        buildId = "b",
        version = 1,
        versionName = null,
        yamlVersion = null,
        buildNum = 1,
        trigger = "manual",
        status = status,
        queueTime = 1L,
        executeTime = 0L,
        startUser = "user",
        triggerUser = "user",
        startTime = 2L,
        endTime = null,
        taskCount = 1,
        firstTaskId = "t1",
        parentBuildId = null,
        parentTaskId = null,
        channelCode = ChannelCode.BS,
        buildParameters = null,
        errorInfoList = null,
        stageStatus = null,
        debug = false,
        webhookType = null,
        recommendVersion = null,
        buildNumAlias = null
    )
}
