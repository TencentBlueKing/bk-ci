package com.tencent.devops.dispatch.service

import com.tencent.devops.common.api.pojo.Error
import com.tencent.devops.common.api.pojo.ErrorType
import com.tencent.devops.common.api.pojo.SimpleResult
import com.tencent.devops.common.api.util.JsonUtil
import com.tencent.devops.common.client.Client
import com.tencent.devops.common.dispatch.sdk.BuildFailureException
import com.tencent.devops.common.dispatch.sdk.DispatchSdkErrorCode
import com.tencent.devops.common.dispatch.sdk.service.DispatchService
import com.tencent.devops.common.dispatch.sdk.service.JobQuotaService
import com.tencent.devops.common.stream.constants.StreamHeader.X_DELAY
import com.tencent.devops.common.stream.utils.DefaultBindingUtils
import com.tencent.devops.common.web.utils.I18nUtil
import com.tencent.devops.dispatch.constants.BK_AGENT_CLAIM_TIMEOUT
import com.tencent.devops.dispatch.constants.BK_AGENT_REASSIGN_TIMEOUT
import com.tencent.devops.dispatch.constants.BK_ENV_WORKER_ERROR_IGNORE
import com.tencent.devops.dispatch.constants.BK_WORKER_START_TIMEOUT
import com.tencent.devops.dispatch.dao.DockerStartupDao
import com.tencent.devops.dispatch.exception.DispatchRetryMQException
import com.tencent.devops.dispatch.exception.StaleDockerAssignment
import com.tencent.devops.dispatch.pojo.TPAMonitorEvent
import com.tencent.devops.dispatch.pojo.ThirdPartyAgentDispatchData
import com.tencent.devops.dispatch.pojo.ThirdPartyAgentDispatchDataSqlJson
import com.tencent.devops.dispatch.utils.TPACommonUtil
import com.tencent.devops.process.api.service.ServiceBuildResource
import java.time.LocalDateTime
import org.jooq.DSLContext
import org.jooq.impl.DSL
import org.slf4j.LoggerFactory
import org.springframework.cloud.stream.function.StreamBridge
import org.springframework.messaging.support.MessageBuilder
import org.springframework.stereotype.Service

/** 换机状态只保存在启动记录中。沿用 Agent 监控消息，丢失时由 Process 的启动轮询补发。 */
@Service
class AgentReassignmentService(
    private val dsl: DSLContext,
    private val startup: DockerStartupDao,
    private val dispatch: DispatchService,
    private val client: Client,
    private val bridge: StreamBridge,
    private val common: TPACommonUtil,
    private val quota: JobQuotaService
) {
    fun wake(
        data: ThirdPartyAgentDispatchData,
        first: Boolean,
        unclaimed: Boolean,
        timeoutMinutes: Long?
    ) = with(data) {
        val previous = requireNotNull(ignoreEnvAgentIds).single()
        val event = TPAMonitorEvent(
            delayMills = 0, timeoutMin = queueTimeoutMinutes?.toLong() ?: 10,
            projectId = projectId, pipelineId = pipelineId, userId = userId, buildId = buildId,
            vmSeqId = vmSeqId, containerHashId = containerHashId, executeCount = executeCount, stepId = null,
            agentId = previous, reassignAttemptId = id
        )
        if (first) {
            try {
                if (timeoutMinutes != null) {
                    val code = if (unclaimed) BK_AGENT_CLAIM_TIMEOUT else BK_WORKER_START_TIMEOUT
                    common.logI18n(data, code, arrayOf(previous, timeoutMinutes.toString()))
                } else {
                    common.logI18n(data, BK_ENV_WORKER_ERROR_IGNORE, arrayOf(previous))
                }
            } catch (e: Exception) {
                logger.warn("Cannot print reassignment log for build={}", buildId, e)
            }
        }
        publish(event)
    }

    fun retry(event: TPAMonitorEvent, selector: ThirdPartyDispatchService) = with(event) {
        val count = requireNotNull(executeCount)
        val attempt = requireNotNull(reassignAttemptId)
        val row = dsl.transactionResult { cfg ->
            startup.takeRetry(DSL.using(cfg), buildId, vmSeqId, count, attempt)
        } ?: return
        val data = ThirdPartyAgentDispatchData(
            row.projectId, pipelineId, buildId, vmSeqId,
            JsonUtil.to(row.request.data(), ThirdPartyAgentDispatchDataSqlJson::class.java)
        )
        if (row.projectId != projectId || data.id != attempt) return
        val deadline = row.updatedTime.plusMinutes(timeoutMin)
        try {
            if (!dispatch.checkRunning(projectId, buildId, vmSeqId, retryTime + 1, count, data.toLog())) {
                if (startup.cancelReassignment(dsl, data)) {
                    quota.removeRunningJob(projectId, pipelineId, buildId, vmSeqId, count)
                }
                return
            }
            if (LocalDateTime.now().isBefore(deadline)) {
                selector.reassign(data, retryTime)
                return
            }
        } catch (e: StaleDockerAssignment) {
            return
        } catch (e: BuildFailureException) {
            fail(data, e)
            return
        } catch (e: Exception) {
            if (e !is DispatchRetryMQException) logger.warn("Agent reassignment failed for build={}", buildId, e)
            if (LocalDateTime.now().isBefore(deadline)) {
                retryTime++
                delayMills = 5000
                publish(event)
                return
            }
        }
        fail(data, null)
    }

    private fun fail(data: ThirdPartyAgentDispatchData, error: BuildFailureException?) {
        // 与取消和并发重选争用同一条启动记录。通知失败时保留 TIMED_OUT 供下一轮监控补发。
        if (!startup.failReassignment(dsl, data)) return
        val result = client.get(ServiceBuildResource::class).workerBuildFinish(
            projectId = data.projectId, pipelineId = data.pipelineId, buildId = data.buildId, vmSeqId = data.vmSeqId,
            executeCount = data.executeCount, nodeHashId = null, createMode = false,
            simpleResult = if (error == null) startupTimeoutResult() else SimpleResult(
                success = false, message = error.message,
                error = Error(error.errorType.name, error.message.orEmpty(), error.errorCode), ignoreAgentIds = null
            )
        )
        if (result.isOk()) startup.closeTimeout(dsl, data)
    }

    private fun publish(event: TPAMonitorEvent) {
        try {
            val message = MessageBuilder.withPayload(event)
            if (event.delayMills > 0) message.setHeader(X_DELAY, event.delayMills)
            if (!bridge.send(DefaultBindingUtils.getOutBindingName(TPAMonitorEvent::class.java), message.build())) {
                logger.warn("Reassignment message rejected for build={}", event.buildId)
            }
        } catch (e: Exception) {
            logger.warn("Cannot deliver reassignment for build={}", event.buildId, e)
        }
    }

    companion object {
        private val logger = LoggerFactory.getLogger(AgentReassignmentService::class.java)
    }
}

internal fun startupTimeoutResult(): SimpleResult {
    val message = I18nUtil.getCodeLanMessage(
        messageCode = BK_AGENT_REASSIGN_TIMEOUT,
        language = I18nUtil.getDefaultLocaleLanguage(),
        defaultMessage = "The job did not start after agent reassignment."
    )
    return SimpleResult(
        success = false, message = message, ignoreAgentIds = null,
        error = Error(ErrorType.SYSTEM.name, message, DispatchSdkErrorCode.RETRY_STARTUP_FAIL)
    )
}
