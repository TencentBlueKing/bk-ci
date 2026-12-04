package com.tencent.devops.process.yaml.transfer

import com.tencent.devops.common.redis.RedisOperation
import com.tencent.devops.process.yaml.transfer.schema.CodeSchemaCheck
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertDoesNotThrow
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class MountWorkspaceSchemaTest {
    private val redisOperation = mockk<RedisOperation>()
    private val schemaCheck = CodeSchemaCheck(redisOperation)

    init {
        every { redisOperation.get(any<String>()) } returns null
    }

    @Test
    fun `mount workspace accepts both boolean values in all job locations`() {
        listOf("true", "false").forEach { value ->
            pipelines("options:\n  mount-workspace: $value").forEach { yaml ->
                assertDoesNotThrow({ schemaCheck.check(yaml) }, yaml)
            }
        }
    }

    @Test
    fun `omitted mount workspace remains valid`() {
        listOf("", "options: {}", "options:\n  memory: 2g\n  cpus: 2").forEach { options ->
            pipelines(options).forEach { yaml ->
                assertDoesNotThrow({ schemaCheck.check(yaml) }, yaml)
            }
        }
    }

    @Test
    fun `mount workspace rejects strings numbers null and collections`() {
        listOf("\"false\"", "0", "null", "[]", "{}").forEach { value ->
            pipelines("options:\n  mount-workspace: $value").forEach { yaml ->
                val error = assertThrows(PipelineTransferException::class.java) { schemaCheck.check(yaml) }
                assertTrue(error.params?.any { it.contains("mount-workspace") } == true, yaml)
            }
        }
    }

    @Test
    fun `unknown container options are still rejected`() {
        pipelines("options:\n  mount-workspace: false\n  unsupported-option: true").forEach { yaml ->
            val error = assertThrows(PipelineTransferException::class.java) { schemaCheck.check(yaml) }
            assertTrue(error.params?.any { it.contains("unsupported-option") } == true, yaml)
        }
    }

    private fun pipelines(options: String): List<String> {
        val container = "image: alpine:3.20" + if (options.isBlank()) "" else "\n$options"
        val job = "build:\n  runs-on:\n    self-hosted: true\n    pool-name: test-pool\n    container:\n" +
            container.prependIndent("      ") + "\n  steps:\n    - run: echo test"
        return listOf(
            "version: v3.0\njobs:\n" + job.prependIndent("  "),
            "version: v3.0\nstages:\n  - name: test\n    jobs:\n" + job.prependIndent("      "),
            "version: v3.0\nfinally:\n" + job.prependIndent("  ")
        )
    }
}
