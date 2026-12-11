package com.tencent.devops.process.trigger.scm.condition

import com.tencent.devops.common.api.pojo.I18Variable
import com.tencent.devops.common.webhook.service.code.filter.ContainsFilter
import com.tencent.devops.common.webhook.util.WebhookUtils.convert
import com.tencent.devops.process.constant.TriggerMessageCode

/**
 * 动作过滤条件
 */
class ActionCondition(private val filterType: ActionFilterType) : WebhookCondition {
    companion object {
        private const val EMPTY_ACTION = "empty-action"
    }

    override fun match(context: WebhookConditionContext): Boolean {
        with(context.webhookParams) {
            val messageCode = when (filterType) {
                ActionFilterType.PUSH -> TriggerMessageCode.BK_REPO_TRIGGER_PUSH_ACTION_NOT_MATCH_V2
                ActionFilterType.PULL_REQUEST -> TriggerMessageCode.BK_REPO_TRIGGER_MR_ACTION_NOT_MATCH_V2
                ActionFilterType.ISSUE -> TriggerMessageCode.BK_REPO_TRIGGER_ISSUE_ACTION_NOT_MATCH_V2
                ActionFilterType.Note -> TriggerMessageCode.BK_REPO_TRIGGER_NOTE_ACTION_NOT_MATCH_V2
                ActionFilterType.REVIEW -> TriggerMessageCode.BK_REPO_TRIGGER_REVIEW_ACTION_NOT_MATCH_V2
                ActionFilterType.TAG -> TriggerMessageCode.BK_REPO_TRIGGER_TAG_ACTION_NOT_MATCH_V2
            }
            val includedAction = when (filterType) {
                ActionFilterType.PUSH -> convert(includePushAction)

                ActionFilterType.PULL_REQUEST -> convert(includeMrAction)

                ActionFilterType.ISSUE -> convert(includeIssueAction)

                ActionFilterType.Note -> convert(includeNoteTypes)

                ActionFilterType.REVIEW -> convert(includeCrState)

                ActionFilterType.TAG -> convert(includeTagAction)
            }.ifEmpty {
                listOf(EMPTY_ACTION)
            }
            val triggerOnAction = context.factParam.action
            val actionFilter = ContainsFilter(
                pipelineId = context.pipelineId,
                included = includedAction,
                triggerOn = triggerOnAction,
                filterName = filterType.filterName,
                failedReason = I18Variable(
                    code = messageCode,
                    params = listOf(triggerOnAction)
                ).toJsonStr()
            )
            return actionFilter.doFilter(context.response)
        }
    }
}

enum class ActionFilterType(val filterName: String) {
    PUSH("pushActionFilter"),
    PULL_REQUEST("mrAction"),
    ISSUE("issueAction"),
    Note("noteAction"),
    REVIEW("reviewAction"),
    TAG("tagAction")
}
