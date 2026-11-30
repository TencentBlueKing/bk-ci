package com.tencent.devops.process.trigger.pac.listener

import com.tencent.devops.process.pojo.pipeline.PipelineYamlVersionFailure
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.stereotype.Service

@Service
class PipelineYamlChangeManager @Autowired constructor(
    private val pipelineYamlChangeListeners: List<PipelineYamlChangeListener>
) {

    fun fireChangeSuccess(context: PipelineYamlChangeContext) {
        pipelineYamlChangeListeners.forEach { listener ->
            listener.onChangeSuccess(context = context)
        }
    }

    fun fireChangeError(context: PipelineYamlChangeContext, exception: Exception) {
        pipelineYamlChangeListeners.forEach { listener ->
            listener.onChangeError(context = context, exception = exception)
        }
    }

    fun fireVersionFailure(context: PipelineYamlChangeContext, failure: PipelineYamlVersionFailure) {
        pipelineYamlChangeListeners.forEach { listener ->
            listener.onVersionFailure(context = context, failure = failure)
        }
    }
}
