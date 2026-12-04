package com.tencent.devops.process.api.service

import com.tencent.devops.common.api.constant.CommonMessageCode
import com.tencent.devops.common.api.exception.ErrorCodeException
import com.tencent.devops.common.api.model.SQLPage
import com.tencent.devops.common.api.pojo.Result
import com.tencent.devops.common.api.util.MessageUtil
import com.tencent.devops.common.auth.api.AuthPermission
import com.tencent.devops.common.client.Client
import com.tencent.devops.common.web.RestResource
import com.tencent.devops.common.web.utils.I18nUtil
import com.tencent.devops.process.constant.ProcessMessageCode
import com.tencent.devops.process.permission.PipelinePermissionService
import com.tencent.devops.process.pojo.trigger.PipelineTriggerEventVo
import com.tencent.devops.process.pojo.trigger.PipelineTriggerReason
import com.tencent.devops.process.pojo.trigger.PipelineTriggerType
import com.tencent.devops.process.pojo.trigger.RepoTriggerEventVo
import com.tencent.devops.process.trigger.PipelineTriggerEventService
import com.tencent.devops.repository.api.ServiceRepositoryPermissionResource
import org.springframework.beans.factory.annotation.Autowired

@RestResource
class ServicePipelineTriggerEventResourceImpl @Autowired constructor(
    private val client: Client,
    private val pipelinePermissionService: PipelinePermissionService,
    private val pipelineTriggerEventService: PipelineTriggerEventService
) : ServicePipelineTriggerEventResource {

    override fun listPipelineTriggerEvent(
        userId: String,
        projectId: String,
        pipelineId: String,
        eventType: String?,
        triggerType: String?,
        triggerUser: String?,
        eventId: Long?,
        reason: PipelineTriggerReason?,
        startTime: Long?,
        endTime: Long?,
        page: Int?,
        pageSize: Int?,
        eventSubject: String?
    ): Result<SQLPage<PipelineTriggerEventVo>> {
        validPipelineViewPermission(userId = userId, projectId = projectId, pipelineId = pipelineId)
        return Result(
            pipelineTriggerEventService.listPipelineTriggerEvent(
                userId = userId,
                projectId = projectId,
                pipelineId = pipelineId,
                eventType = eventType,
                triggerType = triggerType,
                triggerUser = triggerUser,
                eventId = eventId,
                reason = reason?.name,
                startTime = startTime,
                endTime = endTime,
                page = page,
                pageSize = pageSize,
                eventSubject = eventSubject
            )
        )
    }

    override fun listRepoTriggerEvent(
        userId: String,
        projectId: String,
        repoHashId: String,
        eventType: String?,
        triggerType: String?,
        triggerUser: String?,
        pipelineId: String?,
        eventId: Long?,
        reason: PipelineTriggerReason?,
        startTime: Long?,
        endTime: Long?,
        page: Int?,
        pageSize: Int?,
        eventSubject: String?
    ): Result<SQLPage<RepoTriggerEventVo>> {
        validRepoViewPermission(userId = userId, projectId = projectId, repoHashId = repoHashId)
        return Result(
            pipelineTriggerEventService.listRepoTriggerEvent(
                projectId = projectId,
                repoHashId = repoHashId,
                triggerType = triggerType,
                eventType = eventType,
                triggerUser = triggerUser,
                pipelineId = pipelineId,
                eventId = eventId,
                reason = reason?.name,
                startTime = startTime,
                endTime = endTime,
                page = page,
                pageSize = pageSize,
                userId = userId,
                eventSubject = eventSubject
            )
        )
    }

    override fun listEventDetail(
        userId: String,
        projectId: String,
        eventId: Long,
        pipelineId: String?,
        reason: PipelineTriggerReason?,
        page: Int?,
        pageSize: Int?
    ): Result<SQLPage<PipelineTriggerEventVo>> {
        if (!pipelineId.isNullOrBlank()) {
            validPipelineViewPermission(userId = userId, projectId = projectId, pipelineId = pipelineId)
        } else {
            val triggerEvent = pipelineTriggerEventService.getTriggerEventWithoutBody(
                projectId = projectId,
                eventId = eventId
            ) ?: throw ErrorCodeException(
                errorCode = ProcessMessageCode.ERROR_TRIGGER_EVENT_NOT_FOUND,
                params = arrayOf(eventId.toString())
            )
            // 只有代码库事件的事件源是代码库,其他事件需指定流水线
            val repoHashId = triggerEvent.eventSource.takeIf {
                PipelineTriggerType.parse(triggerEvent.triggerType)?.toScmType() != null
            } ?: throw ErrorCodeException(
                errorCode = CommonMessageCode.PARAMETER_IS_NULL,
                params = arrayOf("pipelineId")
            )
            validRepoViewPermission(userId = userId, projectId = projectId, repoHashId = repoHashId)
        }
        return Result(
            pipelineTriggerEventService.listRepoTriggerEventDetail(
                projectId = projectId,
                eventId = eventId,
                pipelineId = pipelineId,
                reason = reason?.name,
                page = page,
                pageSize = pageSize,
                userId = userId
            )
        )
    }

    private fun validPipelineViewPermission(userId: String, projectId: String, pipelineId: String) {
        val permission = AuthPermission.VIEW
        pipelinePermissionService.validPipelinePermission(
            userId = userId,
            projectId = projectId,
            pipelineId = pipelineId,
            permission = permission,
            message = MessageUtil.getMessageByLocale(
                CommonMessageCode.USER_NOT_PERMISSIONS_OPERATE_PIPELINE,
                I18nUtil.getLanguage(userId),
                arrayOf(userId, projectId, permission.getI18n(I18nUtil.getLanguage(userId)), pipelineId)
            )
        )
    }

    private fun validRepoViewPermission(userId: String, projectId: String, repoHashId: String) {
        client.get(ServiceRepositoryPermissionResource::class).validatePermission(
            userId = userId,
            projectId = projectId,
            repositoryHashId = repoHashId,
            permission = AuthPermission.VIEW
        )
    }
}
