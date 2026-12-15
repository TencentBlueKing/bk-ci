package com.tencent.devops.environment.model

import com.fasterxml.jackson.databind.JsonNode
import com.tencent.devops.common.api.pojo.agent.AgentErrorExitData
import com.tencent.devops.common.api.pojo.agent.DockerInitFileInfo
import com.tencent.devops.common.api.util.JsonUtil
import com.tencent.devops.environment.pojo.thirdpartyagent.create.AgentPropsSource
import org.slf4j.LoggerFactory

/**
 * Agent 系统属性
 * @see com.tencent.devops.environment.model arch 系统架构
 * @param jdkVersion jdk版本
 * @param dockerInitFileInfo dockerInit文件信息
 * @param exitError agent错误退出信息
 * @param osVersion 系统版本信息
 * @param source 来源信息
 */
data class AgentProps(
    val arch: String,
    val jdkVersion: List<String>,
    val userProps: Map<String, Any>?,
    val dockerInitFileInfo: DockerInitFileInfo?,
    val exitError: AgentErrorExitData?,
    val osVersion: String?,
    val source: AgentPropsSource? = null
) {
    companion object {
        private val logger = LoggerFactory.getLogger(AgentProps::class.java)

        fun emptyBySource(source: AgentPropsSource) = AgentProps(
            arch = "",
            jdkVersion = emptyList(),
            userProps = emptyMap(),
            dockerInitFileInfo = null,
            exitError = null,
            osVersion = null,
            source = source
        )

        /**
         * 解析节点来源：明确保存的来源优先；没有 source 或无法识别的历史数据一律视为 REMOTEDEV。
         * DEVCLOUD（TEG iMate）已废弃，不再按系统推断出该来源，仅保留对已明确保存为 DEVCLOUD 的存量数据的识别。
         */
        fun getSourceFromRecord(props: String?): AgentPropsSource {
            val source = if (props == null) {
                null
            } else {
                try {
                    AgentPropsSource.parse(JsonUtil.to(props, JsonNode::class.java).path("source").asText())
                } catch (e: Exception) {
                    logger.warn("Failed to parse agent props source|props=$props", e)
                    null
                }
            }
            return source ?: AgentPropsSource.REMOTEDEV
        }
    }
}
