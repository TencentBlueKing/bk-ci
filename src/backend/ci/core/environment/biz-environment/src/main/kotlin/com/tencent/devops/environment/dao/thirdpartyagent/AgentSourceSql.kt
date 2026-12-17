package com.tencent.devops.environment.dao.thirdpartyagent

import com.tencent.devops.environment.pojo.thirdpartyagent.create.AgentPropsSource
import com.tencent.devops.model.environment.tables.TEnvironmentThirdpartyAgent
import org.jooq.Condition
import org.jooq.Field
import org.jooq.impl.DSL

/**
 * 节点来源的 SQL 表达式，与 AgentProps.getSourceFromRecord 规则一致：
 * AGENT_PROPS 为合法 JSON 且 source 可识别时以其为准，否则（没有 source、无法识别或非法 JSON）一律视为 REMOTEDEV。
 * DEVCLOUD 已废弃，不再按系统推断，只识别已明确保存为 DEVCLOUD 的存量数据。
 * 用于在数据库侧按来源过滤或分组，避免把项目下全部创作流 Agent 取回内存逐个解析。
 */
object AgentSourceSql {
    private val agent = TEnvironmentThirdpartyAgent.T_ENVIRONMENT_THIRDPARTY_AGENT

    // 非法 JSON 直接视为没有来源，JSON_EXTRACT 不会被执行，避免整条查询报错
    private val explicitSource: Field<String> = DSL.`when`(
        DSL.condition("JSON_VALID({0})", agent.AGENT_PROPS),
        DSL.field("JSON_UNQUOTE(JSON_EXTRACT({0}, '\$.source'))", String::class.java, agent.AGENT_PROPS)
    )

    /** 节点实际来源，取值为 [AgentPropsSource] 的名称 */
    val source: Field<String> = DSL.`when`(
        binary(explicitSource).`in`(AgentPropsSource.values().map { it.name }),
        explicitSource
    ).otherwise(DSL.inline(AgentPropsSource.REMOTEDEV.name))

    /** 节点来源属于给定集合；集合为空时不命中任何节点 */
    fun inSources(sources: Collection<AgentPropsSource>): Condition {
        if (sources.isEmpty()) return DSL.falseCondition()
        return source.`in`(sources.map { it.name })
    }

    // 与 Kotlin 的枚举名精确匹配一致，避免列排序规则大小写不敏感导致 remotedev 也被识别为 REMOTEDEV
    private fun binary(field: Field<String>): Field<String> = DSL.field("BINARY {0}", String::class.java, field)
}
