package com.tencent.devops.environment.pojo

import com.tencent.devops.common.api.util.JsonUtil
import com.tencent.devops.environment.pojo.enums.NodeSelectStrategy
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * 挑选方式的前后兼容：未知值 / 缺失 都兜底为 DEFAULT，不能让解析失败。
 */
class NodeSelectStrategyCompatTest {

    private fun configJson(extra: String) = """
        {"id":1,"projectId":"p","envId":1,"strategyType":"CUSTOM","defaultStrategyCode":null,
         "strategyName":"s","scope":"ALL","nodeRule":"IDLE","labelSelector":null,
         "enabled":true,"priority":1,"createdUser":"u","updatedUser":"u"$extra}
    """.trimIndent()

    @Test
    fun parseFallsBackToDefault() {
        assertEquals(NodeSelectStrategy.RANDOM, NodeSelectStrategy.parse("RANDOM"))
        assertEquals(NodeSelectStrategy.DEFAULT, NodeSelectStrategy.parse("DEFAULT"))
        assertEquals(NodeSelectStrategy.DEFAULT, NodeSelectStrategy.parse("LEAST_RECENTLY_USED"))
        assertEquals(NodeSelectStrategy.DEFAULT, NodeSelectStrategy.parse(""))
        assertEquals(NodeSelectStrategy.DEFAULT, NodeSelectStrategy.parse(null))
    }

    @Test
    fun jsonDeserializeToleratesUnknownMissingAndNull() {
        fun read(extra: String) = JsonUtil.to(configJson(extra), DispatchStrategyConfig::class.java)
            .nodeSelectStrategy

        assertEquals(NodeSelectStrategy.RANDOM, read(""","nodeSelectStrategy":"RANDOM""""))
        // 新版本 environment 下发了老版本 dispatch 不认识的值
        assertEquals(NodeSelectStrategy.DEFAULT, read(""","nodeSelectStrategy":"LEAST_RECENTLY_USED""""))
        // 老版本 environment 不返回该字段
        assertEquals(NodeSelectStrategy.DEFAULT, read(""))
    }

    @Test
    fun updateReqKeepsNullAsNotModified() {
        val req = JsonUtil.to("""{"enabled":true}""", DispatchEnvStrategyUpdateReq::class.java)
        assertEquals(null, req.nodeSelectStrategy)
        val req2 = JsonUtil.to("""{"nodeSelectStrategy":"RANDOM"}""", DispatchEnvStrategyUpdateReq::class.java)
        assertEquals(NodeSelectStrategy.RANDOM, req2.nodeSelectStrategy)
    }
}
