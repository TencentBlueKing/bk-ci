package com.tencent.devops.process.pojo

data class SetContextVarData(
    val projectId: String,
    val pipelineId: String,
    val buildId: String,
    val contextName: String,
    val contextVal: String,
    val readOnly: Boolean?,
    val rewriteReadOnly: Boolean?,
    // 仅环境复用根 Job 写入 agent_id 时携带。
    val agentEnvId: Long? = null
)
