package com.tencent.devops.process.api

import com.tencent.devops.common.api.pojo.Result
import com.tencent.devops.common.auth.api.AuthPermission
import com.tencent.devops.common.web.RestResource
import com.tencent.devops.process.api.user.UserPipelineRealtimeResource
import com.tencent.devops.process.engine.dao.PipelineInfoDao
import com.tencent.devops.process.permission.PipelinePermissionService
import com.tencent.devops.process.pojo.PipelineStatus
import com.tencent.devops.process.service.PipelineListFacadeService
import org.jooq.DSLContext

@RestResource
class UserPipelineRealtimeResourceImpl(
    private val dslContext: DSLContext,
    private val pipelineListFacadeService: PipelineListFacadeService,
    private val pipelinePermissionService: PipelinePermissionService,
    private val pipelineInfoDao: PipelineInfoDao
) : UserPipelineRealtimeResource {
    override fun status(
        userId: String,
        projectId: String,
        pipelineIds: Set<String>
    ): Result<Map<String, PipelineStatus>> {
        require(userId.isNotBlank() && projectId.isNotBlank() && pipelineIds.size in 1..128)
        require(pipelineIds.all { it.length in 1..128 })
        val existing = pipelineInfoDao.listInfoByPipelineIds(
            dslContext = dslContext,
            projectId = projectId,
            pipelineIds = pipelineIds
        ).map { it.pipelineId }.toSet()
        if (existing.isEmpty()) return Result(emptyMap())
        val allowed = pipelinePermissionService.filterRealtimePipelines(
            userId, projectId, AuthPermission.VIEW, existing.toList()
        ).toSet()
        if (allowed.isEmpty()) return Result(emptyMap())
        val pipelines = pipelineListFacadeService.getPipelineStatus(userId, projectId, allowed, queryByWeb = true)
        val now = System.currentTimeMillis()
        return Result(pipelines.associate { pipeline ->
            pipeline.pipelineId to PipelineStatus(
                taskCount = pipeline.taskCount,
                buildCount = pipeline.buildCount,
                lock = pipeline.lock,
                canManualStartup = pipeline.canManualStartup,
                latestBuildStartTime = pipeline.latestBuildStartTime,
                latestBuildEndTime = pipeline.latestBuildEndTime,
                latestBuildStatus = pipeline.latestBuildStatus,
                latestBuildNum = pipeline.latestBuildNum,
                latestBuildTaskName = pipeline.latestBuildTaskName,
                latestBuildEstimatedExecutionSeconds = pipeline.latestBuildEstimatedExecutionSeconds,
                latestBuildId = pipeline.latestBuildId,
                currentTimestamp = now,
                runningBuildCount = pipeline.runningBuildCount,
                hasCollect = pipeline.hasCollect,
                lastBuildTotalCount = pipeline.lastBuildTotalCount,
                lastBuildFinishCount = pipeline.lastBuildFinishCount,
                trigger = pipeline.trigger,
                latestBuildStageStatus = pipeline.latestBuildStageStatus,
                latestBuildNumAlias = pipeline.latestBuildNumAlias,
                lastBuildMsg = pipeline.lastBuildMsg,
                latestBuildUserId = pipeline.latestBuildUserId,
                startType = pipeline.startType,
                webhookAliasName = pipeline.webhookAliasName,
                webhookMessage = pipeline.webhookMessage,
                webhookRepoUrl = pipeline.webhookRepoUrl,
                webhookType = pipeline.webhookType
            )
        })
    }
}
