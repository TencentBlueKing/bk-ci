package com.tencent.devops.environment.resources

import com.tencent.devops.common.api.exception.InvalidParamException
import com.tencent.devops.common.api.util.HashUtil
import com.tencent.devops.common.api.util.JsonUtil
import com.tencent.devops.common.web.handler.ErrorCodeExceptionMapper
import com.tencent.devops.common.web.utils.I18nUtil
import com.tencent.devops.environment.constant.EnvironmentMessageCode.ERROR_ENV_RESOURCE_REMAINING_INVALID
import com.tencent.devops.environment.dao.EnvDispatchStrategyDao
import com.tencent.devops.environment.permission.EnvironmentPermissionService
import com.tencent.devops.environment.pojo.DispatchEnvStrategyCreateReq
import com.tencent.devops.environment.pojo.DispatchEnvStrategyUpdateReq
import com.tencent.devops.environment.pojo.DispatchStrategyConfig
import com.tencent.devops.environment.pojo.enums.NodeRule
import com.tencent.devops.environment.pojo.enums.NodeSelectStrategy
import com.tencent.devops.environment.pojo.enums.StrategyScope
import com.tencent.devops.environment.service.EnvDispatchStrategyService
import com.tencent.devops.environment.service.EnvOperateLogService
import io.mockk.Runs
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

class UserEnvStrategyThresholdTest {
    @ParameterizedTest
    @ValueSource(ints = [0, 100])
    fun `out of range integers return the threshold error in create and update responses`(value: Int) {
        val envId = 1L
        val envHashId = HashUtil.encodeLongId(envId)
        val strategies = mockk<EnvDispatchStrategyDao>()
        every { strategies.getById(any(), 2L) } returns DispatchStrategyConfig.buildDefaults("p", envId, "u").first()
        val service = EnvDispatchStrategyService(mockk(), mockk(), strategies, mockk(), mockk(), mockk(), mockk())
        val permissions = mockk<EnvironmentPermissionService>()
        every { permissions.checkEnvPermission("u", "p", envId, any()) } returns true
        val resource = UserEnvStrategyResourceImpl(service, permissions)
        val mapper = JsonUtil.getObjectMapper()
        val json = """{"strategyName":"boundary","scope":"ALL","nodeRule":"IDLE","resourceRemaining":{"cpu":$value}}"""
        val create = mapper.readValue(json, DispatchEnvStrategyCreateReq::class.java)
        val update = mapper.readValue(json, DispatchEnvStrategyUpdateReq::class.java)
        val errors = listOf(
            assertThrows(InvalidParamException::class.java) { resource.createStrategy("u", "p", envHashId, create) },
            assertThrows(InvalidParamException::class.java) { resource.updateStrategy("u", "p", envHashId, 2L, update) }
        )
        mockkObject(I18nUtil) {
            every { I18nUtil.getLanguage(any()) } returns "en_US"
            every {
                I18nUtil.getCodeLanMessage(ERROR_ENV_RESOURCE_REMAINING_INVALID, "en_US", null, any(), false, null)
            } returns "Please enter an integer from 1 to 99"
            errors.forEach { error ->
                val response = ErrorCodeExceptionMapper().toResponse(error)
                val body = mapper.valueToTree<com.fasterxml.jackson.databind.JsonNode>(response.entity)
                assertEquals(2105086, body.get("status").intValue())
            }
        }
    }

    @Test
    fun `default strategy allows updating nodeSelectStrategy while preserving name and conditions`() {
        val envId = 1L
        val envHashId = HashUtil.encodeLongId(envId)
        val defaultStrategy = DispatchStrategyConfig.buildDefaults("p", envId, "u").first().copy(id = 2L)
        val strategies = mockk<EnvDispatchStrategyDao>()
        val operateLogs = mockk<EnvOperateLogService>(relaxed = true)
        every { strategies.getById(any(), 2L) } returns defaultStrategy
        every {
            strategies.update(
                dslContext = any(), id = 2L, strategyName = null, scope = null, nodeRule = null,
                labelSelector = null, enabled = null, updatedUser = "u",
                resourceRemaining = null, clearResourceRemaining = false,
                nodeSelectStrategy = NodeSelectStrategy.LEAST_RECENTLY_USED
            )
        } just Runs
        val service = EnvDispatchStrategyService(mockk(), mockk(), strategies, mockk(), mockk(), mockk(), operateLogs)
        val permissions = mockk<EnvironmentPermissionService>()
        every { permissions.checkEnvPermission("u", "p", envId, any()) } returns true
        val resource = UserEnvStrategyResourceImpl(service, permissions)

        // 只改挑选方式（即使附带未变更的原名称与条件，也应成功且落库不改名称/条件）
        resource.updateStrategy(
            "u", "p", envHashId, 2L,
            DispatchEnvStrategyUpdateReq(
                strategyName = defaultStrategy.strategyName,
                scope = defaultStrategy.scope,
                nodeRule = defaultStrategy.nodeRule,
                nodeSelectStrategy = NodeSelectStrategy.LEAST_RECENTLY_USED
            )
        )
        verify(exactly = 1) {
            strategies.update(
                dslContext = any(), id = 2L, strategyName = null, scope = null, nodeRule = null,
                labelSelector = null, enabled = null, updatedUser = "u",
                resourceRemaining = null, clearResourceRemaining = false,
                nodeSelectStrategy = NodeSelectStrategy.LEAST_RECENTLY_USED
            )
        }

        // 试图修改内置策略的名称或条件时应拒绝
        assertThrows(InvalidParamException::class.java) {
            resource.updateStrategy(
                "u", "p", envHashId, 2L,
                DispatchEnvStrategyUpdateReq(
                    strategyName = "renamed",
                    nodeSelectStrategy = NodeSelectStrategy.RANDOM
                )
            )
        }
        assertThrows(InvalidParamException::class.java) {
            resource.updateStrategy(
                "u", "p", envHashId, 2L,
                DispatchEnvStrategyUpdateReq(
                    scope = StrategyScope.ALL,
                    nodeRule = NodeRule.AVAILABLE,
                    nodeSelectStrategy = NodeSelectStrategy.RANDOM
                )
            )
        }
    }
}
