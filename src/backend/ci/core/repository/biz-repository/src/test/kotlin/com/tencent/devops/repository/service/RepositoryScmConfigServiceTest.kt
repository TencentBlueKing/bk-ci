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

package com.tencent.devops.repository.service

import com.tencent.devops.common.api.enums.ScmType
import com.tencent.devops.repository.pojo.enums.RepoCredentialType
import com.tencent.devops.scm.config.GitConfig
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class RepositoryScmConfigServiceTest {

    private fun createService(gitConfig: GitConfig): RepositoryScmConfigService {
        return RepositoryScmConfigService(
            dslContext = mockk(relaxed = true),
            repositoryScmConfigDao = mockk(relaxed = true),
            repositoryScmProviderDao = mockk(relaxed = true),
            repositoryDao = mockk(relaxed = true),
            uploadFileService = mockk(relaxed = true),
            authPlatformApi = mockk(relaxed = true),
            repositoryConfigVisibilityService = mockk(relaxed = true),
            gitConfig = gitConfig
        )
    }

    private fun setField(target: Any, name: String, value: String) {
        val field = target.javaClass.getDeclaredField(name)
        field.isAccessible = true
        field.set(target, value)
    }

    @Test
    fun `resolveCredentialTypes removes OAUTH for CODE_TGIT when tGit oauth is not configured`() {
        val service = createService(GitConfig())
        val result = service.resolveCredentialTypes(
            credentialTypeList = listOf(
                RepoCredentialType.OAUTH,
                RepoCredentialType.TOKEN_USERNAME_PASSWORD,
                RepoCredentialType.TOKEN_SSH_PRIVATEKEY
            ),
            scmType = ScmType.CODE_TGIT
        )
        assertEquals(
            listOf(
                RepoCredentialType.TOKEN_USERNAME_PASSWORD,
                RepoCredentialType.TOKEN_SSH_PRIVATEKEY
            ),
            result
        )
    }

    @Test
    fun `resolveCredentialTypes prepends OAUTH for CODE_TGIT when tGit oauth is configured`() {
        val gitConfig = GitConfig().apply {
            setField(this, "tGitUrl", "https://example.com")
            setField(this, "tGitClientId", "client-id")
            setField(this, "tGitWebhookUrl", "https://example.com/oauth/callback")
        }
        val service = createService(gitConfig)

        val added = service.resolveCredentialTypes(
            credentialTypeList = listOf(
                RepoCredentialType.TOKEN_USERNAME_PASSWORD,
                RepoCredentialType.TOKEN_SSH_PRIVATEKEY
            ),
            scmType = ScmType.CODE_TGIT
        )
        assertEquals(
            listOf(
                RepoCredentialType.OAUTH,
                RepoCredentialType.TOKEN_USERNAME_PASSWORD,
                RepoCredentialType.TOKEN_SSH_PRIVATEKEY
            ),
            added
        )

        val existing = service.resolveCredentialTypes(
            credentialTypeList = listOf(
                RepoCredentialType.OAUTH,
                RepoCredentialType.TOKEN_USERNAME_PASSWORD
            ),
            scmType = ScmType.CODE_TGIT
        )
        assertEquals(
            listOf(
                RepoCredentialType.OAUTH,
                RepoCredentialType.TOKEN_USERNAME_PASSWORD
            ),
            existing
        )
    }

    @Test
    fun `resolveCredentialTypes keeps non-tgit types unchanged`() {
        val service = createService(GitConfig())
        val original = listOf(
            RepoCredentialType.OAUTH,
            RepoCredentialType.TOKEN_USERNAME_PASSWORD
        )
        assertEquals(original, service.resolveCredentialTypes(original, ScmType.CODE_GIT))
        assertEquals(original, service.resolveCredentialTypes(original, ScmType.SCM_GIT))
    }
}
