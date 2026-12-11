package com.tencent.devops.process.trigger.scm.condition

import com.tencent.devops.common.api.pojo.I18Variable
import com.tencent.devops.common.webhook.service.code.filter.RegexContainFilter
import com.tencent.devops.common.webhook.util.WebhookUtils.convert
import com.tencent.devops.process.constant.TriggerMessageCode

/**
 * 动作过滤条件
 */
class RegexCondition : WebhookCondition {
    override fun match(context: WebhookConditionContext): Boolean {
        with(context.webhookParams) {
            val actionFilter = RegexContainFilter(
                pipelineId = context.pipelineId,
                included = convert(includeNoteComment),
                triggerOn = context.factParam.comment,
                filterName = "noteCommentAction",
                failedReason = I18Variable(
                    code = TriggerMessageCode.BK_REPO_TRIGGER_NOTE_CONTENT_NOT_MATCH_V2,
                    params = listOf()
                ).toJsonStr()
            )
            return actionFilter.doFilter(context.response)
        }
    }
}
