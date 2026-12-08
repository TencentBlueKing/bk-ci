package com.tencent.devops.process.pojo.trigger

import com.tencent.devops.common.api.pojo.I18Variable
import com.tencent.devops.common.api.util.JsonUtil
import com.tencent.devops.common.web.utils.I18nUtil.getCodeLanMessage
import com.tencent.devops.process.constant.TriggerMessageCode
import io.swagger.v3.oas.annotations.media.Schema

@Schema(title = "流水线触发事件原因详情-触发匹配失败")
data class PipelineTriggerFailedMatch(
    @get:Schema(title = "匹配失败的插件")
    val elements: List<PipelineTriggerFailedMatchElement>
) : PipelineTriggerReasonDetail {
    companion object {
        const val classType = "match"
        private const val PARAM_SEPARATOR = ", "

        /**
         * 参数为插件选项值的失败原因code -> 选项名称国际化key前缀,实际值和期望值都需要转换
         */
        private val OPTION_LABEL_PREFIX = mapOf(
            TriggerMessageCode.BK_REPO_TRIGGER_PUSH_ACTION_NOT_MATCH_V2 to
                TriggerMessageCode.BK_REPO_TRIGGER_PUSH_ACTION_LABEL_PREFIX,
            TriggerMessageCode.BK_REPO_TRIGGER_TAG_ACTION_NOT_MATCH_V2 to
                TriggerMessageCode.BK_REPO_TRIGGER_TAG_ACTION_LABEL_PREFIX,
            TriggerMessageCode.BK_REPO_TRIGGER_MR_ACTION_NOT_MATCH_V2 to
                TriggerMessageCode.BK_REPO_TRIGGER_MR_ACTION_LABEL_PREFIX,
            TriggerMessageCode.BK_REPO_TRIGGER_PR_ACTION_NOT_MATCH_V2 to
                TriggerMessageCode.BK_REPO_TRIGGER_MR_ACTION_LABEL_PREFIX,
            TriggerMessageCode.BK_REPO_TRIGGER_ISSUE_ACTION_NOT_MATCH_V2 to
                TriggerMessageCode.BK_REPO_TRIGGER_ISSUE_ACTION_LABEL_PREFIX,
            TriggerMessageCode.BK_REPO_TRIGGER_REVIEW_ACTION_NOT_MATCH_V2 to
                TriggerMessageCode.BK_REPO_TRIGGER_REVIEW_STATE_LABEL_PREFIX,
            TriggerMessageCode.BK_REPO_TRIGGER_CR_TYPE_NOT_MATCH to
                TriggerMessageCode.BK_REPO_TRIGGER_CR_TYPE_LABEL_PREFIX,
            TriggerMessageCode.BK_TAPD_TRIGGER_ACTION_NOT_MATCH to
                TriggerMessageCode.BK_TAPD_TRIGGER_ACTION_LABEL_PREFIX,
            TriggerMessageCode.BK_TAPD_TRIGGER_EVENT_FROM_NOT_MATCH to
                TriggerMessageCode.BK_TAPD_TRIGGER_EVENT_FROM_LABEL_PREFIX,
            TriggerMessageCode.BK_ARTIFACT_TRIGGER_REPO_TYPE_NOT_MATCH to
                TriggerMessageCode.BK_ARTIFACT_TRIGGER_REPO_TYPE_LABEL_PREFIX
        )
    }

    override fun getReasonDetailList(): List<String> {
        return elements.filter { it.reasonMsg.isNotBlank() }.map {
            val i18nReason = translateOptionParams(
                JsonUtil.to(it.reasonMsg, I18Variable::class.java)
            ).getCodeLanMessage()
            "${it.elementName} | $i18nReason"
        }
    }

    private fun translateOptionParams(reason: I18Variable): I18Variable {
        val prefix = OPTION_LABEL_PREFIX[reason.code] ?: return reason
        val params = reason.params?.map { param ->
            param.split(PARAM_SEPARATOR).joinToString(PARAM_SEPARATOR) { value ->
                if (value.isBlank()) {
                    value
                } else {
                    getCodeLanMessage(messageCode = "$prefix.$value", defaultMessage = value)
                }
            }
        }
        return reason.copy(params = params)
    }
}

@Schema(title = "流水线触发匹配失败")
data class PipelineTriggerFailedMatchElement(
    @get:Schema(title = "触发插件ID")
    val elementId: String?,
    @get:Schema(title = "触发插件Code")
    val elementAtomCode: String,
    @get:Schema(title = "触发插件名称")
    val elementName: String,
    @get:Schema(title = "触发原因，JSON字符串，便于国际化")
    val reasonMsg: String
)
