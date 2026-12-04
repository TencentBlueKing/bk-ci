package com.tencent.devops.dispatch.utils

import com.tencent.devops.common.web.utils.I18nUtil
import com.tencent.devops.dispatch.constants.BK_STRATEGY_CPU_REMAINING_LOW
import com.tencent.devops.dispatch.constants.BK_STRATEGY_CPU_REMAINING_MISSING
import com.tencent.devops.dispatch.constants.BK_STRATEGY_DISK_REMAINING_LOW
import com.tencent.devops.dispatch.constants.BK_STRATEGY_DISK_REMAINING_MISSING
import com.tencent.devops.dispatch.constants.BK_STRATEGY_MEMORY_REMAINING_LOW
import com.tencent.devops.dispatch.constants.BK_STRATEGY_MEMORY_REMAINING_MISSING
import com.tencent.devops.environment.pojo.AgentResourceSnapshot
import com.tencent.devops.environment.pojo.DispatchStrategyConfig
import com.tencent.devops.environment.pojo.LabelSelector
import com.tencent.devops.environment.pojo.ResourceRemaining
import com.tencent.devops.environment.pojo.enums.LabelOp
import com.tencent.devops.environment.pojo.enums.NodeRule
import com.tencent.devops.environment.pojo.enums.StrategyScope
import com.tencent.devops.environment.pojo.thirdpartyagent.ThirdPartyAgent
import java.math.BigDecimal
import java.math.RoundingMode
import org.slf4j.LoggerFactory

/**
 * 调度策略执行器，纯逻辑类，不依赖 Spring，不做任何 IO 操作。
 * 所有数据由调用方传入，方便单元测试和复用。
 *
 * @param input 调度所需的全部数据
 * @param logAction 流水线日志回调，在策略匹配的关键节点输出过程日志
 */
class DispatchStrategyExecutor(
    private val input: StrategyInput,
    private val logAction: ((String) -> Unit)? = null
) {

    data class StrategyInput(
        val allAgents: List<ThirdPartyAgent>,
        val preBuildAgentIds: Set<String>,
        val agentRunningCounts: Map<String, Int>,
        val dockerRunningCounts: Map<String, Int>,
        /** agentId -> 该 agent 拥有的标签键值: Map<tagKeyId, values> */
        val agentTagValues: Map<String, Map<Long, Set<String>>>,
        val tagKeys: Map<Long, String>,
        val isDockerBuilder: Boolean
    )

    private val hasTryAgents = mutableSetOf<String>()

    fun execute(
        strategies: List<DispatchStrategyConfig>,
        tryAgent: (ThirdPartyAgent) -> Boolean
    ): ThirdPartyAgent? = executeWithRule(strategies) { agent, _ ->
        if (tryAgent(agent)) TryAgentResult.SUCCESS else TryAgentResult.REJECTED
    }

    // LOAD_CHANGED 只表示快照过期，可继续匹配后续更宽松规则；真正入队失败仍按 agent 去重。
    enum class TryAgentResult { SUCCESS, REJECTED, LOAD_CHANGED }

    fun executeWithRule(
        strategies: List<DispatchStrategyConfig>,
        tryAgent: (ThirdPartyAgent, NodeRule?) -> TryAgentResult
    ): ThirdPartyAgent? {
        val envId = strategies.firstOrNull()?.envId
        val tag = "[Strategy|env:$envId]"

        pipelineLog(
            "$tag Start matching, ${strategies.size} strategies, " +
                    "${input.allAgents.size} agents, preBuild=${input.preBuildAgentIds.size}"
        )

        for ((index, strategy) in strategies.withIndex()) {
            if (!strategy.enabled) continue
            val lv = "$tag[Lv.${index + 1}]"

            pipelineLog(
                "$lv \"${strategy.strategyName ?: ""}\" scope=${strategy.scope} rule=${strategy.nodeRule}" + " labels=${
                    strategy.labelSelector?.joinToString(separator = ",") {
                        "{${input.tagKeys[it.tagKeyId] ?: ""} ${it.op.symbol} ${it.values}}"
                    }
                }"
            )

            // 检测是否命中范围
            val candidates = getCandidates(strategy.scope)
            if (candidates.isEmpty()) {
                pipelineLog("$lv No candidates for scope=${strategy.scope}, skip")
                continue
            }

            val resourceCandidates = filterByResources(lv, candidates, strategy.resourceRemaining)
            if (resourceCandidates.isEmpty()) {
                pipelineLog("$lv All ${candidates.size} agents filtered out by resource thresholds, skip")
                continue
            }
            val filtered = filterByLabels(lv, resourceCandidates, strategy.labelSelector)
            if (filtered.isEmpty()) {
                pipelineLog("$lv All ${resourceCandidates.size} agents filtered out by labels, skip")
                continue
            }
            if (!strategy.labelSelector.isNullOrEmpty() && filtered.size < resourceCandidates.size) {
                pipelineLog("$lv Label filter: ${resourceCandidates.size} -> ${filtered.size} agents")
            }

            val sorted = sortByLoad(filtered)
            val matched = matchAndTry(sorted, strategy.nodeRule, tryAgent, lv)
            if (matched != null) {
                pipelineLog("$lv Matched agent [${matched.agentId}]${matched.hostname}/${matched.ip}")
                logger.info(
                    "DispatchStrategyExecutor|env:$envId|matched|strategy=${strategy.strategyName ?: ""}" +
                            "|agent=${matched.agentId}|scope=${strategy.scope}|rule=${strategy.nodeRule}"
                )
                return matched
            }
            pipelineLog("$lv No agent matched for rule=${strategy.nodeRule}")
        }

        pipelineLog("$tag All strategies exhausted, no agent available")
        return null
    }

    private fun getCandidates(scope: StrategyScope): List<ThirdPartyAgent> {
        return when (scope) {
            StrategyScope.PRE_BUILD -> {
                val idSet = input.preBuildAgentIds
                input.allAgents.filter { it.agentId in idSet }
            }

            StrategyScope.ALL -> input.allAgents
        }
    }

    private fun filterByResources(
        logTag: String,
        agents: List<ThirdPartyAgent>,
        threshold: ResourceRemaining?
    ): List<ThirdPartyAgent> {
        if (threshold == null) return agents
        val now = System.currentTimeMillis()
        return agents.filter { agent ->
            val snapshot = agent.resourceSnapshot
            val fields = listOf(
                ResourceCheck(
                    minimum = threshold.cpu, value = snapshot?.cpu, time = snapshot?.cpuTime,
                    lowCode = BK_STRATEGY_CPU_REMAINING_LOW, missingCode = BK_STRATEGY_CPU_REMAINING_MISSING
                ),
                ResourceCheck(
                    minimum = threshold.memory, value = snapshot?.memory, time = snapshot?.memoryTime,
                    lowCode = BK_STRATEGY_MEMORY_REMAINING_LOW, missingCode = BK_STRATEGY_MEMORY_REMAINING_MISSING
                ),
                ResourceCheck(
                    minimum = threshold.disk, value = snapshot?.disk, time = snapshot?.diskTime,
                    lowCode = BK_STRATEGY_DISK_REMAINING_LOW, missingCode = BK_STRATEGY_DISK_REMAINING_MISSING
                )
            )
            var passed = true
            fields.forEach { check ->
                val minimum = check.minimum ?: return@forEach
                val value = AgentResourceSnapshot.fresh(check.value, check.time, now)
                if (value == null) {
                    pipelineLogI18n("$logTag [${agent.agentId}]${agent.hostname} ", check.missingCode)
                } else if (value < minimum) {
                    pipelineLogI18n(
                        "$logTag ", check.lowCode,
arrayOf(agent.hostname.ifBlank { agent.agentId }, formatPercent(value), minimum.toString())
                    )
                    passed = false
                }
            }
            passed
        }
    }

    private data class ResourceCheck(
        val minimum: Int?,
        val value: Double?,
        val time: Long?,
        val lowCode: String,
        val missingCode: String
    )

    /** 向下保留 1 位小数，避免 19.96 显示成 20 却提示低于 20 */
    private fun formatPercent(value: Double): String =
        BigDecimal.valueOf(value).setScale(1, RoundingMode.DOWN).stripTrailingZeros().toPlainString()

    private fun filterByLabels(
        logTag: String,
        agents: List<ThirdPartyAgent>,
        labelSelector: List<LabelSelector>?
    ): List<ThirdPartyAgent> {
        if (labelSelector.isNullOrEmpty()) return agents
        return agents.filter { agent ->
            val agentTags = input.agentTagValues[agent.agentId] ?: run {
                pipelineLog("$logTag match label [${agent.agentId}] no tag skip")
                return@filter false
            }
            labelSelector.all { selector ->
                matchLabel(
                    logTag = "$logTag match label [${agent.agentId}]",
                    selector = selector,
                    agentTags = agentTags
                )
            }
        }
    }

    private fun matchLabel(
        logTag: String,
        selector: LabelSelector,
        agentTags: Map<Long, Set<String>>
    ): Boolean {
        val agentValues = agentTags[selector.tagKeyId] ?: run {
            pipelineLog("$logTag no tag key [${input.tagKeys[selector.tagKeyId]}] skip")
            return false
        }
        val expected = selector.values
        if (expected.isEmpty()) return false
        val result = when (selector.op) {
            LabelOp.IN -> agentValues.any { it in expected }
            LabelOp.EQUAL -> expected.any { exp -> agentValues.any { it == exp } }
            LabelOp.GT -> expected.any { exp -> agentValues.any { compareValues(it, exp) > 0 } }
            LabelOp.GTE -> expected.any { exp -> agentValues.any { compareValues(it, exp) >= 0 } }
            LabelOp.LT -> expected.any { exp -> agentValues.any { compareValues(it, exp) < 0 } }
            LabelOp.LTE -> expected.any { exp -> agentValues.any { compareValues(it, exp) <= 0 } }
            LabelOp.START_WITH -> expected.any { exp -> agentValues.any { it.startsWith(exp) } }
            LabelOp.END_WITH -> expected.any { exp -> agentValues.any { it.endsWith(exp) } }
            LabelOp.CONTAINS -> expected.any { exp -> agentValues.any { it.contains(exp) } }
        }
        if (result) {
            pipelineLog("$logTag $agentValues${selector.op.symbol}$expected")
        }
        return result
    }

    /**
     * 比较两个值：优先尝试数值比较，失败则回退到字符串字典序比较。
     */
    private fun compareValues(agentValue: String, expected: String): Int {
        val aNum = agentValue.toDoubleOrNull()
        val bNum = expected.toDoubleOrNull()
        if (aNum != null && bNum != null) {
            return aNum.compareTo(bNum)
        }
        return agentValue.compareTo(expected)
    }

    private fun sortByLoad(agents: List<ThirdPartyAgent>): List<AgentWithLoad> {
        return agents.map { agent ->
            AgentWithLoad(
                agent = agent,
                runningCnt = input.agentRunningCounts[agent.agentId] ?: 0,
                dockerRunningCnt = input.dockerRunningCounts[agent.agentId] ?: 0
            )
        }.sortedBy {
            if (input.isDockerBuilder) it.dockerRunningCnt else it.runningCnt
        }
    }

    private fun matchAndTry(
        agents: List<AgentWithLoad>,
        nodeRule: NodeRule?,
        tryAgent: (ThirdPartyAgent, NodeRule?) -> TryAgentResult,
        lv: String
    ): ThirdPartyAgent? {
        for (al in agents) {
            if (al.agent.agentId in hasTryAgents) continue

            val matched = matchesNodeRule(
                al.agent, nodeRule, input.isDockerBuilder, al.runningCnt, al.dockerRunningCnt
            )

            val a = al.agent
            val loadDesc = if (input.isDockerBuilder) {
                "dockerJobs=${al.dockerRunningCnt}/${a.dockerParallelTaskCount ?: 0}"
            } else {
                "jobs=${al.runningCnt}/${a.parallelTaskCount ?: 0}"
            }

            if (!matched) {
                pipelineLog(
                    "$lv [${a.agentId}]${a.hostname}/${a.ip} " +
                            "$loadDesc -> ${nodeRule?.name ?: "NULL"} not satisfied"
                )
                continue
            }

            pipelineLog(
                "$lv [${a.agentId}]${a.hostname}/${a.ip} " +
                        "$loadDesc -> ${nodeRule?.name ?: "NULL"} matched, trying to dispatch"
            )

            when (tryAgent(al.agent, nodeRule)) {
                TryAgentResult.SUCCESS -> return al.agent
                TryAgentResult.REJECTED -> hasTryAgents.add(al.agent.agentId)
                TryAgentResult.LOAD_CHANGED -> pipelineLog("$lv [${a.agentId}] load changed, recheck next rule")
            }

            pipelineLog("$lv [${a.agentId}] dispatch failed, try next")
        }
        return null
    }

    private fun pipelineLog(message: String) {
        logAction?.invoke(message)
    }

    private fun pipelineLogI18n(prefix: String, messageCode: String, params: Array<String>? = null) {
        val action = logAction ?: return
        action(
            prefix + I18nUtil.getCodeLanMessage(
                messageCode = messageCode,
                language = I18nUtil.getDefaultLocaleLanguage(),
                params = params
            )
        )
    }

    data class AgentWithLoad(
        val agent: ThirdPartyAgent,
        val runningCnt: Int,
        val dockerRunningCnt: Int
    )

    companion object {
        /** 快照筛选与锁内复检共用完全相同的规则，包括 0/null 容量表示不限、null 规则直接放行。 */
        fun matchesNodeRule(
            agent: ThirdPartyAgent,
            nodeRule: NodeRule?,
            isDocker: Boolean,
            normalCount: Int,
            dockerCount: Int
        ): Boolean {
            val count = if (isDocker) dockerCount else normalCount
            val limit = if (isDocker) agent.dockerParallelTaskCount ?: 0 else agent.parallelTaskCount ?: 0
            return when (nodeRule) {
                NodeRule.IDLE -> count == 0
                NodeRule.AVAILABLE -> count != 0 && (limit == 0 || limit > count)
                null -> true
            }
        }

        private val logger = LoggerFactory.getLogger(DispatchStrategyExecutor::class.java)
    }
}
