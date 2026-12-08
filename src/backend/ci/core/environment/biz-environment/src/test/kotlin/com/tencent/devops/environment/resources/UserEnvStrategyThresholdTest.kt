package com.tencent.devops.environment.resources

import com.tencent.devops.common.api.exception.InvalidParamException
import com.tencent.devops.common.api.util.HashUtil
import com.tencent.devops.common.api.util.JsonUtil
import com.tencent.devops.common.redis.RedisOperation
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
import com.tencent.devops.environment.pojo.enums.StrategyType
import com.tencent.devops.environment.pojo.envOperate.EnvOperateOrigin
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
import org.springframework.data.redis.core.script.RedisScript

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
                nodeSelectStrategy = NodeSelectStrategy.RANDOM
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
                nodeSelectStrategy = NodeSelectStrategy.RANDOM
            )
        )
        verify(exactly = 1) {
            strategies.update(
                dslContext = any(), id = 2L, strategyName = null, scope = null, nodeRule = null,
                labelSelector = null, enabled = null, updatedUser = "u",
                resourceRemaining = null, clearResourceRemaining = false,
                nodeSelectStrategy = NodeSelectStrategy.RANDOM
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

    @Test
    fun `delete and batchDelete reject strategies from other projects or envs`() {
        val redis = mockk<RedisOperation>(relaxed = true)
        every { redis.getKeyByRedisName(any()) } answers { firstArg() }
        every { redis.setNxEx(any(), any(), any(), any()) } returns true
        every { redis.execute(any<RedisScript<Long>>(), any(), any(), isRedisLock = any()) } returns 1L

        val strategies = mockk<EnvDispatchStrategyDao>()
        val operateLogs = mockk<EnvOperateLogService>(relaxed = true)
        val ownStrategy = DispatchStrategyConfig(
            id = 10L, projectId = "p1", envId = 1L, strategyType = StrategyType.CUSTOM,
            defaultStrategyCode = null, strategyName = "own", scope = StrategyScope.ALL,
            nodeRule = NodeRule.IDLE, labelSelector = null, enabled = true, priority = 5,
            createdUser = "u", updatedUser = "u"
        )
        val otherProjectStrategy = ownStrategy.copy(id = 11L, projectId = "p2")
        val otherEnvStrategy = ownStrategy.copy(id = 12L, envId = 2L)

        every { strategies.getById(any(), 10L) } returns ownStrategy
        every { strategies.getById(any(), 11L) } returns otherProjectStrategy
        every { strategies.getById(any(), 12L) } returns otherEnvStrategy
        every { strategies.delete(any(), "p1", 1L, 10L) } just Runs
        every { strategies.getByIds(any(), setOf(10L, 11L)) } returns listOf(ownStrategy, otherProjectStrategy)
        every { strategies.getByIds(any(), setOf(10L, 12L)) } returns listOf(ownStrategy, otherEnvStrategy)
        every { strategies.getByIds(any(), setOf(10L, 99L)) } returns listOf(ownStrategy)
        every { strategies.getByIds(any(), setOf(10L)) } returns listOf(ownStrategy)
        every { strategies.count(any(), "p1", 1L, true) } returns 2L
        every { strategies.batchDelete(any(), "p1", 1L, setOf(10L)) } just Runs

        val service = EnvDispatchStrategyService(mockk(), redis, strategies, mockk(), mockk(), mockk(), operateLogs)

        assertThrows(InvalidParamException::class.java) {
            service.deleteStrategy("u", "p1", 1L, 11L, EnvOperateOrigin.WEB)
        }
        assertThrows(InvalidParamException::class.java) {
            service.deleteStrategy("u", "p1", 1L, 12L, EnvOperateOrigin.WEB)
        }
        assertThrows(InvalidParamException::class.java) {
            service.batchDeleteStrategy("u", "p1", 1L, setOf(10L, 11L), EnvOperateOrigin.WEB)
        }
        assertThrows(InvalidParamException::class.java) {
            service.batchDeleteStrategy("u", "p1", 1L, setOf(10L, 12L), EnvOperateOrigin.WEB)
        }
        assertThrows(InvalidParamException::class.java) {
            service.batchDeleteStrategy("u", "p1", 1L, setOf(10L, 99L), EnvOperateOrigin.WEB)
        }
        verify(exactly = 0) { strategies.delete(any(), any(), any(), any()) }
        verify(exactly = 0) { strategies.batchDelete(any(), any(), any(), any()) }

        service.deleteStrategy("u", "p1", 1L, 10L, EnvOperateOrigin.WEB)
        service.batchDeleteStrategy("u", "p1", 1L, setOf(10L), EnvOperateOrigin.WEB)
        verify(exactly = 1) { strategies.delete(any(), "p1", 1L, 10L) }
        verify(exactly = 1) { strategies.batchDelete(any(), "p1", 1L, setOf(10L)) }
    }

    @Test
    fun `delete and batchDelete forbid removing the last enabled strategy`() {
        val redis = mockk<RedisOperation>(relaxed = true)
        every { redis.getKeyByRedisName(any()) } answers { firstArg() }
        every { redis.setNxEx(any(), any(), any(), any()) } returns true
        every { redis.execute(any<RedisScript<Long>>(), any(), any(), isRedisLock = any()) } returns 1L

        val strategies = mockk<EnvDispatchStrategyDao>()
        val operateLogs = mockk<EnvOperateLogService>(relaxed = true)
        val enabledA = DispatchStrategyConfig(
            id = 20L, projectId = "p1", envId = 1L, strategyType = StrategyType.CUSTOM,
            defaultStrategyCode = null, strategyName = "a", scope = StrategyScope.ALL,
            nodeRule = NodeRule.IDLE, labelSelector = null, enabled = true, priority = 5,
            createdUser = "u", updatedUser = "u"
        )
        val enabledB = enabledA.copy(id = 21L, strategyName = "b")
        val disabledC = enabledA.copy(id = 22L, strategyName = "c", enabled = false)

        every { strategies.getById(any(), 20L) } returns enabledA
        every { strategies.getById(any(), 22L) } returns disabledC
        every { strategies.getByIds(any(), setOf(20L, 21L)) } returns listOf(enabledA, enabledB)
        every { strategies.getByIds(any(), setOf(20L, 22L)) } returns listOf(enabledA, disabledC)
        every { strategies.delete(any(), "p1", 1L, 22L) } just Runs
        every { strategies.batchDelete(any(), "p1", 1L, setOf(20L, 22L)) } just Runs

        val service = EnvDispatchStrategyService(mockk(), redis, strategies, mockk(), mockk(), mockk(), operateLogs)

        // 只剩 1 条启用策略时，不允许删除该启用策略，但允许删除已禁用的策略
        every { strategies.count(any(), "p1", 1L, true) } returns 1L
        assertThrows(InvalidParamException::class.java) {
            service.deleteStrategy("u", "p1", 1L, 20L, EnvOperateOrigin.WEB)
        }
        service.deleteStrategy("u", "p1", 1L, 22L, EnvOperateOrigin.WEB)
        verify(exactly = 1) { strategies.delete(any(), "p1", 1L, 22L) }

        // 共 2 条启用策略时，批量删掉全部 2 条启用策略应被拒绝，只删 1 条启用 + 1 条禁用应放行
        every { strategies.count(any(), "p1", 1L, true) } returns 2L
        assertThrows(InvalidParamException::class.java) {
            service.batchDeleteStrategy("u", "p1", 1L, setOf(20L, 21L), EnvOperateOrigin.WEB)
        }
        service.batchDeleteStrategy("u", "p1", 1L, setOf(20L, 22L), EnvOperateOrigin.WEB)
        verify(exactly = 1) { strategies.batchDelete(any(), "p1", 1L, setOf(20L, 22L)) }
    }
}
