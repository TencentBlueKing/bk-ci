package com.tencent.devops.common.webhook.service.code.filter

import com.tencent.devops.common.api.pojo.I18Variable
import com.tencent.devops.process.constant.TriggerMessageCode
import org.slf4j.LoggerFactory
import java.util.regex.Pattern

class CommitMessageFilter(
    private val includeCommitMsg: String?,
    private val excludeCommitMsg: String?,
    private val eventCommitMessage: String,
    private val pipelineId: String
) : WebhookFilter {

    override fun doFilter(response: WebhookFilterResponse): Boolean {
        return isCommitMessageNotExcluded(response) && isCommitMessageIncluded(response)
    }

    private fun isCommitMessageNotExcluded(response: WebhookFilterResponse): Boolean {
        if (excludeCommitMsg.isNullOrBlank()) return true
        regex.split(excludeCommitMsg).toSet().forEach {
            if (eventCommitMessage.contains(it)) {
                logger.warn(
                    "The exclude commit msg match the git event commit msg for pipeline: " +
                        "$pipelineId, $eventCommitMessage"
                )
                response.failedReason = I18Variable(
                    code = TriggerMessageCode.BK_REPO_TRIGGER_COMMIT_MSG_IGNORED,
                    params = listOf(it)
                ).toJsonStr()
                return false
            }
        }
        logger.warn(
            "The exclude commit msg not match the git event commit msg for pipeline: " +
                "$pipelineId, event: $eventCommitMessage, setting: $includeCommitMsg"
        )
        return true
    }

    private fun isCommitMessageIncluded(response: WebhookFilterResponse): Boolean {
        if (includeCommitMsg.isNullOrBlank()) return true
        val includeCommitMsgSet = regex.split(includeCommitMsg).toSet()
        includeCommitMsgSet.forEach {
            if (eventCommitMessage.contains(it)) {
                logger.warn(
                    "The include commit msg match the git event commit msg for pipeline: " +
                        "$pipelineId, $eventCommitMessage"
                )
                response.addParam(MATCH_COMMIT_MESSAGE, eventCommitMessage)
                return true
            }
        }
        logger.warn(
            "The include commit msg not match the git event commit msg for pipeline: " +
                "$pipelineId, event: $eventCommitMessage, setting: $includeCommitMsg"
        )
        response.failedReason = I18Variable(
            code = TriggerMessageCode.BK_REPO_TRIGGER_COMMIT_MSG_NOT_MATCH,
            params = listOf(WebhookFilterResponse.joinParam(includeCommitMsgSet))
        ).toJsonStr()
        return false
    }

    companion object {
        private val logger = LoggerFactory.getLogger(CommitMessageFilter::class.java.name)
        private const val MATCH_COMMIT_MESSAGE = "matchCommitMessage"
        private val regex = Pattern.compile("[,;]")
    }
}
