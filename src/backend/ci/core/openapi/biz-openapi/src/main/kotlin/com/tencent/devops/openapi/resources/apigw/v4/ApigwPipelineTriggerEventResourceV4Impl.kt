package com.tencent.devops.openapi.resources.apigw.v4

import com.tencent.devops.common.api.model.SQLPage
import com.tencent.devops.common.api.pojo.Result
import com.tencent.devops.common.client.Client
import com.tencent.devops.common.web.RestResource
import com.tencent.devops.openapi.api.apigw.v4.ApigwPipelineTriggerEventResourceV4
import com.tencent.devops.openapi.utils.ApigwParamUtil
import com.tencent.devops.process.api.service.ServicePipelineTriggerEventResource
import com.tencent.devops.process.pojo.trigger.PipelineTriggerEventVo
import com.tencent.devops.process.pojo.trigger.PipelineTriggerReason
import com.tencent.devops.process.pojo.trigger.RepoTriggerEventVo
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired

@RestResource
class ApigwPipelineTriggerEventResourceV4Impl @Autowired constructor(
    private val client: Client
) : ApigwPipelineTriggerEventResourceV4 {

    override fun listPipelineTriggerEvent(
        appCode: String?,
        apigwType: String?,
        userId: String,
        projectId: String,
        pipelineId: String,
        eventSubject: String?,
        eventId: Long?,
        eventType: String?,
        triggerType: String?,
        triggerUser: String?,
        reason: PipelineTriggerReason?,
        startTime: Long?,
        endTime: Long?,
        page: Int?,
        pageSize: Int?
    ): Result<SQLPage<PipelineTriggerEventVo>> {
        logger.info(
            "OPENAPI_TRIGGER_EVENT_V4|$userId|list pipeline trigger event|$projectId|$pipelineId|$eventSubject" +
                "|$eventId|$eventType|$triggerType|$triggerUser|$reason|$startTime|$endTime|$page|$pageSize"
        )
        return client.get(ServicePipelineTriggerEventResource::class).listPipelineTriggerEvent(
            userId = userId,
            projectId = projectId,
            pipelineId = pipelineId,
            eventType = eventType,
            triggerType = triggerType,
            triggerUser = triggerUser,
            eventId = eventId,
            reason = reason,
            startTime = startTime,
            endTime = endTime,
            page = page ?: 1,
            pageSize = ApigwParamUtil.standardSize(pageSize) ?: 20,
            eventSubject = eventSubject
        )
    }

    override fun listRepoTriggerEvent(
        appCode: String?,
        apigwType: String?,
        userId: String,
        projectId: String,
        repoHashId: String,
        eventSubject: String?,
        eventId: Long?,
        pipelineId: String?,
        eventType: String?,
        triggerType: String?,
        triggerUser: String?,
        reason: PipelineTriggerReason?,
        startTime: Long?,
        endTime: Long?,
        page: Int?,
        pageSize: Int?
    ): Result<SQLPage<RepoTriggerEventVo>> {
        logger.info(
            "OPENAPI_TRIGGER_EVENT_V4|$userId|list repo trigger event|$projectId|$repoHashId|$eventSubject" +
                "|$eventId|$pipelineId|$eventType|$triggerType|$triggerUser|$reason|$startTime|$endTime" +
                "|$page|$pageSize"
        )
        return client.get(ServicePipelineTriggerEventResource::class).listRepoTriggerEvent(
            userId = userId,
            projectId = projectId,
            repoHashId = repoHashId,
            eventType = eventType,
            triggerType = triggerType,
            triggerUser = triggerUser,
            pipelineId = pipelineId,
            eventId = eventId,
            reason = reason,
            startTime = startTime,
            endTime = endTime,
            page = page ?: 1,
            pageSize = ApigwParamUtil.standardSize(pageSize) ?: 20,
            eventSubject = eventSubject
        )
    }

    override fun listEventDetail(
        appCode: String?,
        apigwType: String?,
        userId: String,
        projectId: String,
        eventId: Long,
        pipelineId: String?,
        reason: PipelineTriggerReason?,
        page: Int?,
        pageSize: Int?
    ): Result<SQLPage<PipelineTriggerEventVo>> {
        logger.info(
            "OPENAPI_TRIGGER_EVENT_V4|$userId|list event detail|$projectId|$eventId|$pipelineId|$reason" +
                "|$page|$pageSize"
        )
        return client.get(ServicePipelineTriggerEventResource::class).listEventDetail(
            userId = userId,
            projectId = projectId,
            eventId = eventId,
            pipelineId = pipelineId,
            reason = reason,
            page = page ?: 1,
            pageSize = ApigwParamUtil.standardSize(pageSize) ?: 20
        )
    }

    companion object {
        private val logger = LoggerFactory.getLogger(ApigwPipelineTriggerEventResourceV4Impl::class.java)
    }
}
