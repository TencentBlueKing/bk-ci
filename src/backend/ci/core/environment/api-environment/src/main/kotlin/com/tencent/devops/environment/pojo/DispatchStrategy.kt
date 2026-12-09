package com.tencent.devops.environment.pojo

import com.tencent.devops.environment.pojo.enums.DefaultStrategyCode
import com.tencent.devops.environment.pojo.enums.LabelOp
import com.tencent.devops.environment.pojo.enums.NodeRule
import com.tencent.devops.environment.pojo.enums.NodeSelectStrategy
import com.tencent.devops.environment.pojo.enums.StrategyScope
import com.tencent.devops.environment.pojo.enums.StrategyType
import io.swagger.v3.oas.annotations.media.Schema

data class LabelSelector(
    val tagKeyId: Long,
    val op: LabelOp,
    val values: Set<String>
)

data class DispatchStrategyConfig(
    val id: Long?,
    val projectId: String,
    val envId: Long,
    val strategyType: StrategyType,
    val defaultStrategyCode: DefaultStrategyCode?,
    val strategyName: String?,
    val scope: StrategyScope,
    val nodeRule: NodeRule?,
    val labelSelector: List<LabelSelector>?,
    val enabled: Boolean,
    val priority: Int,
    val createdUser: String,
    val updatedUser: String,
    val resourceRemaining: ResourceRemaining? = null,
    val nodeSelectStrategy: NodeSelectStrategy = NodeSelectStrategy.DEFAULT
) {
    companion object {
        fun buildDefaults(projectId: String, envId: Long, userId: String): List<DispatchStrategyConfig> {
            return DefaultStrategyCode.entries.toTypedArray().mapIndexed { index, code ->
                DispatchStrategyConfig(
                    id = null,
                    projectId = projectId,
                    envId = envId,
                    strategyType = StrategyType.DEFAULT,
                    defaultStrategyCode = code,
                    strategyName = code.displayName,
                    scope = code.scope,
                    nodeRule = code.nodeRule,
                    labelSelector = null,
                    enabled = true,
                    priority = index,
                    createdUser = userId,
                    updatedUser = userId
                )
            }
        }
    }
}

data class EnabledStrategiesWithTags(
    val strategies: List<DispatchStrategyConfig>,
    /** nodeId -> (tagKeyId -> tagValues) */
    val nodeTagValues: Map<Long, Map<Long, Set<String>>>,
    val tagKeys: Map<Long, String>
)

@Schema(title = "标签选择器条件")
data class LabelSelectorVO(
    @get:Schema(title = "标签Key名称", required = true)
    val tagKeyName: String,
    @get:Schema(title = "标签KeyID", required = true)
    val tagKeyId: Long,
    @get:Schema(title = "操作符", required = true)
    val op: LabelOp,
    @get:Schema(title = "对比值列表", required = true)
    val values: Set<String>
)

@Schema(title = "调度策略详情")
data class DispatchEnvStrategyVO(
    @get:Schema(title = "策略ID")
    val id: Long,
    @get:Schema(title = "项目ID")
    val projectId: String,
    @get:Schema(title = "环境ID")
    val envId: Long,
    @get:Schema(title = "策略类型")
    val strategyType: StrategyType,
    @get:Schema(title = "默认策略标识")
    val defaultStrategyCode: DefaultStrategyCode?,
    @get:Schema(title = "策略名称")
    val strategyName: String?,
    @get:Schema(title = "Agent范围")
    val scope: StrategyScope,
    @get:Schema(title = "节点规则")
    val nodeRule: NodeRule?,
    @get:Schema(title = "标签选择器")
    val labelSelector: List<LabelSelectorVO>?,
    @get:Schema(title = "是否启用")
    val enabled: Boolean,
    @get:Schema(title = "优先级")
    val priority: Int,
    @get:Schema(title = "创建者")
    val createdUser: String,
    @get:Schema(title = "修改者")
    val updatedUser: String,
    val resourceRemaining: ResourceRemaining? = null,
    @get:Schema(title = "多节点挑选方式")
    val nodeSelectStrategy: NodeSelectStrategy = NodeSelectStrategy.DEFAULT
) {
    constructor(c: DispatchStrategyConfig, label: List<LabelSelectorVO>?) : this(
        id = c.id!!, projectId = c.projectId, envId = c.envId,
        strategyType = c.strategyType, defaultStrategyCode = c.defaultStrategyCode,
        strategyName = c.strategyName, scope = c.scope, nodeRule = c.nodeRule,
        labelSelector = label,
        enabled = c.enabled, priority = c.priority,
        createdUser = c.createdUser, updatedUser = c.updatedUser, resourceRemaining = c.resourceRemaining,
        nodeSelectStrategy = c.nodeSelectStrategy
    )
}

@Schema(title = "创建自定义调度策略请求")
data class DispatchEnvStrategyCreateReq(
    @get:Schema(title = "策略名称", required = true)
    val strategyName: String?,
    @get:Schema(title = "Agent范围", required = true)
    val scope: StrategyScope,
    @get:Schema(title = "节点规则", required = true)
    val nodeRule: NodeRule?,
    @get:Schema(title = "标签选择器", required = false)
    val labelSelector: List<LabelSelector>?,
    val resourceRemaining: ResourceRemaining? = null,
    @get:Schema(title = "多节点挑选方式", required = false)
    val nodeSelectStrategy: NodeSelectStrategy? = null
)

@Schema(title = "更新调度策略请求")
data class DispatchEnvStrategyUpdateReq(
    @get:Schema(title = "策略名称", required = false)
    val strategyName: String? = null,
    @get:Schema(title = "Agent范围", required = false)
    val scope: StrategyScope? = null,
    @get:Schema(title = "节点规则", required = false)
    val nodeRule: NodeRule? = null,
    @get:Schema(title = "标签选择器", required = false)
    val labelSelector: List<LabelSelector>? = null,
    @get:Schema(title = "是否启用", required = false)
    val enabled: Boolean? = null,
    val resourceRemaining: ResourceRemaining? = null,
    // Explicit clear distinguishes removal from enabled-only PATCH requests.
    val clearResourceRemaining: Boolean = false,
    @get:Schema(title = "多节点挑选方式", required = false)
    val nodeSelectStrategy: NodeSelectStrategy? = null
)

@Schema(title = "策略排序请求")
data class DispatchEnvStrategyReorderReq(
    @get:Schema(title = "按优先级排列的策略ID列表", required = true)
    val orderedIds: List<Long>
)
