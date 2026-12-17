/*
 * Tencent is pleased to support the open source community by making BK-CI 蓝鲸持续集成平台 available.
 *
 * Copyright (C) 2019 Tencent.  All rights reserved.
 *
 * BK-CI 蓝鲸持续集成平台 is licensed under the MIT license.
 *
 * A copy of the MIT License is included in this file.
 *
 * Terms of the MIT License:
 * ---------------------------------------------------
 * Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated
 * documentation files (the "Software"), to deal in the Software without restriction, including without limitation the
 * rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the Software, and to
 * permit persons to whom the Software is furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT
 * LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN
 * NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY,
 * WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE
 * SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
 */

package com.tencent.devops.worker.common.utils

import com.tencent.devops.common.api.pojo.Result
import com.tencent.devops.common.api.util.DHUtil
import com.tencent.devops.common.pipeline.dialect.ClassicPipelineDialect
import com.tencent.devops.common.pipeline.dialect.ConstrainedPipelineDialect
import com.tencent.devops.ticket.pojo.CredentialInfo
import com.tencent.devops.ticket.pojo.enums.CredentialType
import com.tencent.devops.worker.common.api.ApiFactory
import com.tencent.devops.worker.common.api.ticket.CredentialSDKApi
import com.tencent.devops.worker.common.service.SensitiveValueService
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import io.mockk.verify
import org.junit.jupiter.api.AfterAll
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.util.Base64

internal class CredentialUtilsTest {

    companion object {
        private val mockSdkApi = mockk<CredentialSDKApi>()

        @JvmStatic
        @BeforeAll
        fun setUpClass() {
            mockkObject(ApiFactory)
            every { ApiFactory.create(CredentialSDKApi::class) } returns mockSdkApi
        }

        @JvmStatic
        @AfterAll
        fun tearDownClass() {
            unmockkObject(ApiFactory)
        }

        private fun encryptedCredential(
            clientPubKeyBase64: String,
            type: CredentialType,
            v1: String,
            v2: String? = null
        ): Result<CredentialInfo> {
            val clientPubKey = Base64.getDecoder().decode(clientPubKeyBase64)
            val serverPair = DHUtil.initKey(clientPubKey)
            val enc = Base64.getEncoder()
            fun encryptField(value: String): String =
                enc.encodeToString(DHUtil.encrypt(value.toByteArray(), clientPubKey, serverPair.privateKey))

            return Result(
                CredentialInfo(
                    publicKey = enc.encodeToString(serverPair.publicKey),
                    credentialType = type,
                    v1 = encryptField(v1),
                    v2 = v2?.let { encryptField(it) }
                )
            )
        }
    }

    @BeforeEach
    fun setUp() {
        clearMocks(mockSdkApi)
        every { mockSdkApi.get(any(), any(), any()) } answers {
            val id = firstArg<String>()
            val pubKey = secondArg<String>()
            when (id) {
                "pwd_cred" -> encryptedCredential(pubKey, CredentialType.PASSWORD, "s3cr3t-pwd")
                "user_pwd_cred" -> encryptedCredential(
                    pubKey,
                    CredentialType.USERNAME_PASSWORD,
                    "builder-user",
                    "builder-pass"
                )
                "oauth_cred" -> encryptedCredential(pubKey, CredentialType.OAUTHTOKEN, "oauth-tok-xyz")
                else -> Result(404, "credential $id not found", null)
            }
        }
        every { mockSdkApi.getAcrossProject(any(), any(), any(), any()) } answers {
            val targetProject = firstArg<String>()
            val id = secondArg<String>()
            val pubKey = thirdArg<String>()
            if (targetProject == "shared_proj" && id == "across_pwd") {
                encryptedCredential(pubKey, CredentialType.PASSWORD, "across-secret")
            } else {
                Result(404, "across credential $id not found", null)
            }
        }
    }

    @Test
    fun `non-PAC classic resolves settings in env without touching normal variables`() {
        val originalVars = linkedMapOf(
            "RIVER_SINGLE" to "\${settings.pwd_cred.password}",
            "RIVER_DOUBLE" to "\${{ settings.pwd_cred.password }}",
            "MIXED" to "\${OTHER_VAR}:\${settings.pwd_cred.password}",
            "OTHER_VAR" to "should-not-expand",
            "MULTILINE" to "line1\r\n\${OTHER_VAR}\r\nline3"
        )

        val resolved = CredentialUtils.parseCredentialVariables(
            variables = originalVars,
            context = null,
            dialect = ClassicPipelineDialect()
        )

        assertEquals("s3cr3t-pwd", resolved["RIVER_SINGLE"])
        assertEquals("s3cr3t-pwd", resolved["RIVER_DOUBLE"])
        assertEquals("\${OTHER_VAR}:s3cr3t-pwd", resolved["MIXED"])
        assertEquals("line1\r\n\${OTHER_VAR}\r\nline3", resolved["MULTILINE"])
        // 确保原始 buildVariables.variables 未被回写明文
        assertEquals("\${settings.pwd_cred.password}", originalVars["RIVER_SINGLE"])
        assertTrue(SensitiveValueService.matchSensitiveValue("s3cr3t-pwd"))
    }

    @Test
    fun `PAC mode preserves nested context variable resolution`() {
        val taskBuildVariable = mapOf(
            "INNER_REF" to "\${{ settings.pwd_cred.password }}"
        )
        val vars = mapOf(
            "OUTER" to "prefix-\${INNER_REF}",
            "INNER_REF" to "\${{ settings.pwd_cred.password }}"
        )

        val resolved = CredentialUtils.parseCredentialVariables(
            variables = vars,
            context = taskBuildVariable,
            dialect = ClassicPipelineDialect()
        )

        assertEquals("prefix-s3cr3t-pwd", resolved["OUTER"])
        assertEquals("s3cr3t-pwd", resolved["INNER_REF"])
    }

    @Test
    fun `resolves OAUTHTOKEN credential type in env`() {
        val vars = mapOf(
            "OAUTH_SINGLE" to "\${settings.oauth_cred.oauth_token}",
            "OAUTH_DOUBLE" to "\${{ settings.oauth_cred.oauth_token }}"
        )

        val resolved = CredentialUtils.parseCredentialVariables(
            variables = vars,
            context = null,
            dialect = ClassicPipelineDialect()
        )

        assertEquals("oauth-tok-xyz", resolved["OAUTH_SINGLE"])
        assertEquals("oauth-tok-xyz", resolved["OAUTH_DOUBLE"])
        assertTrue(SensitiveValueService.matchSensitiveValue("oauth-tok-xyz"))
    }

    @Test
    fun `resolves across-project template credential in env`() {
        val vars = mapOf(
            "ACROSS_ENV" to "\${{ settings.across_pwd.password }}"
        )

        val resolved = CredentialUtils.parseCredentialVariables(
            variables = vars,
            context = null,
            acrossProjectId = "shared_proj",
            dialect = ClassicPipelineDialect()
        )

        assertEquals("across-secret", resolved["ACROSS_ENV"])
    }

    @Test
    fun `constrained dialect resolves complex settings expressions in env`() {
        val vars = mapOf(
            "INDEX_FIELD" to "\${{ settings.user_pwd_cred['password'] }}",
            "INDEX_ID" to "\${{ settings['user_pwd_cred'].username }}",
            "FORMAT_EXPR" to "\${{ format('{0}:{1}', settings.user_pwd_cred.username, " +
                "settings.user_pwd_cred.password) }}",
            "FALLBACK_EXPR" to "\${{ settings.user_pwd_cred.password || 'fallback' }}",
            "SIMPLE_EXPR" to "\${{ settings.pwd_cred.password }}"
        )

        val resolved = CredentialUtils.parseCredentialVariables(
            variables = vars,
            context = null,
            dialect = ConstrainedPipelineDialect()
        )

        assertEquals("builder-pass", resolved["INDEX_FIELD"])
        assertEquals("builder-user", resolved["INDEX_ID"])
        assertEquals("builder-user:builder-pass", resolved["FORMAT_EXPR"])
        assertEquals("builder-pass", resolved["FALLBACK_EXPR"])
        assertEquals("s3cr3t-pwd", resolved["SIMPLE_EXPR"])
        // CredentialRuntimeNamedValue 缓存生效，4 个表达式只请求一次 user_pwd_cred
        verify(exactly = 1) { mockSdkApi.get("user_pwd_cred", any(), any()) }
    }

    @Test
    fun `missing simple settings credential in constrained dialect preserves placeholder without duplicate request`() {
        val vars = mapOf(
            "MISSING" to "\${{ settings.not_exist.password }}"
        )

        val resolved = CredentialUtils.parseCredentialVariables(
            variables = vars,
            context = null,
            dialect = ConstrainedPipelineDialect()
        )

        assertEquals("\${{ settings.not_exist.password }}", resolved["MISSING"])
        verify(exactly = 1) { mockSdkApi.get("not_exist", any(), any()) }
    }
}
