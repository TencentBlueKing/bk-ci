/*
 * Tencent is pleased to support the open source community by making BK-CI 蓝鲸持续集成平台 available.
 *
 * Copyright (C) 2019 Tencent.  All rights reserved.
 *
 * BK-CI 蓝鲸持续集成平台 is licensed under the MIT license.
 *
 * A copy of the MIT License is included in this file.
 *
 *
 * Terms of the MIT License:
 * ---------------------------------------------------
 * Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated
 * documentation files (the "Software"), to deal in the Software without restriction, including without limitation the
 * rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the Software, and to
 * permit persons to whom the Software is furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all copies or substantial portions of
 * the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT
 * LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN
 * NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY,
 * WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE
 * SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
 */

package com.tencent.devops.repository.service.tgit

import com.fasterxml.jackson.databind.ObjectMapper
import com.tencent.devops.common.api.exception.ErrorCodeException
import com.tencent.devops.common.auth.api.AuthProjectApi
import com.tencent.devops.common.auth.code.RepoAuthServiceCode
import com.tencent.devops.common.client.Client
import com.tencent.devops.common.redis.RedisOperation
import com.tencent.devops.repository.constant.RepositoryMessageCode
import com.tencent.devops.scm.config.GitConfig
import io.mockk.Called
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class TGitOAuthServiceTest {

    private fun createService(
        gitConfig: GitConfig,
        redisOperation: RedisOperation = mockk(relaxed = true)
    ): TGitOAuthService {
        val tGitTokenService = mockk<TGitTokenService>(relaxed = true)
        every { tGitTokenService.getAccessToken(any()) } returns null
        return TGitOAuthService(
            objectMapper = ObjectMapper(),
            gitConfig = gitConfig,
            tGitTokenService = tGitTokenService,
            tGitService = mockk(relaxed = true),
            redisOperation = redisOperation,
            client = mockk<Client>(relaxed = true),
            authProjectApi = mockk<AuthProjectApi>(relaxed = true),
            repoAuthServiceCode = mockk<RepoAuthServiceCode>(relaxed = true)
        )
    }

    private fun setField(target: Any, name: String, value: String) {
        val field = target.javaClass.getDeclaredField(name)
        field.isAccessible = true
        field.set(target, value)
    }

    @Test
    fun `getOauthUrl throws error when tGit oauth config is empty`() {
        val redisOperation = mockk<RedisOperation>(relaxed = true)
        val service = createService(GitConfig(), redisOperation)

        val ex = assertThrows(ErrorCodeException::class.java) {
            service.getOauthUrl(userId = "tester", redirectUrl = "https://example.com/callback")
        }
        assertEquals(RepositoryMessageCode.REPOSITORY_NO_SUPPORT_OAUTH, ex.errorCode)
        verify { redisOperation wasNot Called }
    }

    @Test
    fun `isOAuth throws error when tGit oauth config is partial`() {
        val gitConfig = GitConfig().apply {
            setField(this, "tGitUrl", "https://example.com")
            setField(this, "tGitClientId", "client-id")
        }
        val redisOperation = mockk<RedisOperation>(relaxed = true)
        val service = createService(gitConfig, redisOperation)

        val ex = assertThrows(ErrorCodeException::class.java) {
            service.isOAuth(
                userId = "tester",
                redirectUrlType = null,
                redirectUrl = "https://example.com/callback"
            )
        }
        assertEquals(RepositoryMessageCode.REPOSITORY_NO_SUPPORT_OAUTH, ex.errorCode)
        verify { redisOperation wasNot Called }
    }

    @Test
    fun `getOauthUrl returns authorize url when tGit oauth config is complete`() {
        val gitConfig = GitConfig().apply {
            setField(this, "tGitUrl", "https://example.com")
            setField(this, "tGitClientId", "client-id")
            setField(this, "tGitWebhookUrl", "https://example.com/oauth/callback")
        }
        val service = createService(gitConfig)

        val url = service.getOauthUrl(userId = "tester", redirectUrl = "https://example.com/done")
        assertTrue(url.startsWith("https://example.com/oauth/authorize?client_id=client-id"))
        assertTrue(url.contains("redirect_uri=https://example.com/oauth/callback"))
    }
}
