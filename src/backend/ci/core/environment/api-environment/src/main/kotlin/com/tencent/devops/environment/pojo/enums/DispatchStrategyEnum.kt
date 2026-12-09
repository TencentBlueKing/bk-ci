package com.tencent.devops.environment.pojo.enums

import com.fasterxml.jackson.annotation.JsonCreator

enum class StrategyType { DEFAULT, CUSTOM }

enum class DefaultStrategyCode(
    val scope: StrategyScope,
    val nodeRule: NodeRule,
    val displayName: String
) {
    PRE_BUILD_IDLE(StrategyScope.PRE_BUILD, NodeRule.IDLE, "最近使用+空闲节点"),
    PRE_BUILD_AVAILABLE(StrategyScope.PRE_BUILD, NodeRule.AVAILABLE, "最近使用+可用节点"),
    ALL_IDLE(StrategyScope.ALL, NodeRule.IDLE, "空闲节点"),
    ALL_AVAILABLE(StrategyScope.ALL, NodeRule.AVAILABLE, "可用节点");
}

enum class StrategyScope { PRE_BUILD, ALL }

enum class NodeRule { IDLE, AVAILABLE }

enum class NodeSelectStrategy {
    DEFAULT,
    RANDOM;

    companion object {
        /**
         * 未知值（如新版本新增的挑选方式、脏数据）统一兜底为 DEFAULT，
         * 避免 DB 读取或服务间反序列化失败导致整个环境的策略不可用、构建无法调度。
         * 用 @JsonCreator 而非 @JsonEnumDefaultValue：后者依赖 ObjectMapper 开启
         * READ_UNKNOWN_ENUM_VALUES_USING_DEFAULT_VALUE，项目内未开启。
         */
        @JvmStatic
        @JsonCreator
        fun parse(value: String?): NodeSelectStrategy =
            entries.firstOrNull { it.name == value?.trim() } ?: DEFAULT
    }
}

enum class LabelOp(val symbol: String) {
    EQUAL("=="),
    GTE(">="),
    LTE("<="),
    GT(">"),
    LT("<"),
    START_WITH("StartWith"),
    END_WITH("EndWith"),
    CONTAINS("Contains"),
    IN("in");
}
