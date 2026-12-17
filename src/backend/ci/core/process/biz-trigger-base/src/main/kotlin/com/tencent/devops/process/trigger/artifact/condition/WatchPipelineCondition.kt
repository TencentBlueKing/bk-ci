package com.tencent.devops.process.trigger.artifact.condition

import com.tencent.devops.common.api.pojo.I18Variable
import com.tencent.devops.process.constant.TriggerMessageCode
import com.tencent.devops.process.trigger.artifact.pojo.ArtifactConditionContext

/**
 * 监听流水线条件：watchPipeline 为空时不限定来源，非空时制品生产流水线必须等于该值。
 */
class WatchPipelineCondition : ArtifactCondition {
    override fun match(context: ArtifactConditionContext): Boolean {
        val watch = context.triggerParam.watchPipeline
        if (watch.isNullOrBlank()) return true
        if (context.factParam.sourcePipelineId == watch) return true
        context.response.failedReason = I18Variable(
            code = TriggerMessageCode.BK_ARTIFACT_TRIGGER_WATCH_PIPELINE_NOT_MATCH,
            params = listOf(context.factParam.sourcePipelineId ?: "", watch)
        ).toJsonStr()
        return false
    }
}
