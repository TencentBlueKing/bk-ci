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

package com.tencent.devops.repository.utils

import com.tencent.devops.common.api.enums.ScmType
import com.tencent.devops.repository.pojo.CodeGitRepository
import com.tencent.devops.repository.pojo.CodeGitlabRepository
import com.tencent.devops.repository.pojo.CodeP4Repository
import com.tencent.devops.repository.pojo.CodeSvnRepository
import com.tencent.devops.repository.pojo.CodeTGitRepository
import com.tencent.devops.repository.pojo.GithubRepository
import com.tencent.devops.repository.pojo.Repository
import com.tencent.devops.repository.pojo.ScmGitRepository
import com.tencent.devops.repository.pojo.ScmSvnRepository
import com.tencent.devops.repository.pojo.enums.RepoAuthType
import com.tencent.devops.repository.pojo.enums.RepoCredentialType
import com.tencent.devops.scm.utils.code.git.GitUtils
import com.tencent.devops.scm.utils.code.svn.SvnUtils
import java.net.URI

@Suppress("ALL")
object RepositoryUtils {
    // 自动生成的仓库别名前带上"_"
    private const val PREFIX_ALIAS_NAME = "_"

    fun buildRepository(
        projectId: String,
        userName: String,
        scmType: ScmType,
        repositoryUrl: String,
        credentialId: String?,
        scmCode: String? = null
    ): Repository {
        val realCredentialId = credentialId ?: ""
        return when (scmType) {
            ScmType.CODE_SVN -> {
                val projectName = SvnUtils.getSvnProjectName(repositoryUrl)
                CodeSvnRepository(
                    aliasName = "$PREFIX_ALIAS_NAME$projectName",
                    url = repositoryUrl,
                    credentialId = realCredentialId,
                    projectName = projectName,
                    userName = userName,
                    projectId = projectId,
                    repoHashId = null,
                    svnType = CodeSvnRepository.SVN_TYPE_HTTP
                )
            }
            ScmType.CODE_GIT -> {
                val projectName = GitUtils.getProjectName(repositoryUrl)
                CodeGitRepository(
                    aliasName = "$PREFIX_ALIAS_NAME$projectName",
                    url = repositoryUrl,
                    credentialId = realCredentialId,
                    projectName = projectName,
                    userName = userName,
                    authType = RepoAuthType.HTTP,
                    projectId = projectId,
                    repoHashId = null,
                    gitProjectId = 0L
                )
            }
            ScmType.CODE_TGIT -> {
                val projectName = GitUtils.getProjectName(repositoryUrl)
                CodeGitRepository(
                    aliasName = "$PREFIX_ALIAS_NAME$projectName",
                    url = repositoryUrl,
                    credentialId = realCredentialId,
                    projectName = projectName,
                    userName = userName,
                    authType = RepoAuthType.HTTP,
                    projectId = projectId,
                    repoHashId = null,
                    gitProjectId = 0L
                )
            }
            ScmType.CODE_GITLAB -> {
                val projectName = GitUtils.getProjectName(repositoryUrl)
                CodeGitlabRepository(
                    aliasName = "$PREFIX_ALIAS_NAME$projectName",
                    url = repositoryUrl,
                    credentialId = realCredentialId,
                    projectName = projectName,
                    userName = userName,
                    projectId = projectId,
                    repoHashId = null,
                    gitProjectId = 0L
                )
            }
            ScmType.GITHUB -> {
                val projectName = GitUtils.getProjectName(repositoryUrl)
                GithubRepository(
                    aliasName = "$PREFIX_ALIAS_NAME$projectName",
                    url = repositoryUrl,
                    userName = userName,
                    projectName = projectName,
                    projectId = projectId,
                    repoHashId = null,
                    credentialId = realCredentialId
                )
            }
            ScmType.CODE_P4 -> {
                CodeP4Repository(
                    aliasName = repositoryUrl,
                    url = repositoryUrl,
                    credentialId = credentialId!!,
                    projectName = repositoryUrl,
                    userName = userName,
                    projectId = projectId,
                    repoHashId = null
                )
            }
            ScmType.SCM_GIT -> {
                if (scmCode.isNullOrBlank()) {
                    throw IllegalArgumentException("scmCode is blank")
                }
                val projectName = GitUtils.getProjectName(repositoryUrl)
                ScmGitRepository(
                    aliasName = "$PREFIX_ALIAS_NAME$projectName",
                    url = repositoryUrl,
                    credentialId = realCredentialId,
                    projectName = projectName,
                    userName = userName,
                    authType = RepoAuthType.HTTP,
                    projectId = projectId,
                    repoHashId = null,
                    gitProjectId = 0L,
                    scmCode = scmCode
                )
            }

            ScmType.SCM_SVN -> {
                if (scmCode.isNullOrBlank()) {
                    throw IllegalArgumentException("scmCode is blank")
                }
                val projectName = SvnUtils.getSvnProjectName(repositoryUrl)
                ScmSvnRepository(
                    aliasName = "$PREFIX_ALIAS_NAME$projectName",
                    url = repositoryUrl,
                    credentialId = realCredentialId,
                    projectName = projectName,
                    userName = userName,
                    projectId = projectId,
                    repoHashId = null,
                    svnType = CodeSvnRepository.SVN_TYPE_HTTP,
                    scmCode = scmCode
                )
            }
            else -> throw IllegalArgumentException("Unknown repository type")
        }
    }

    /**
     * 归一化通用 SVN 代码库的授权类型与地址
     *
     * 前端切换授权方式时可能只提交 credentialType, 后端需保证 svnType 与 url 协议一致
     */
    fun normalizeScmSvnRepository(repository: Repository): Repository {
        if (repository !is ScmSvnRepository) {
            return repository
        }
        val svnType = when (repository.credentialType) {
            RepoCredentialType.USERNAME_PASSWORD.name,
            RepoCredentialType.TOKEN_USERNAME_PASSWORD.name -> ScmSvnRepository.SVN_TYPE_HTTP

            RepoCredentialType.SSH_PRIVATEKEY.name,
            RepoCredentialType.TOKEN_SSH_PRIVATEKEY.name -> ScmSvnRepository.SVN_TYPE_SSH

            else -> return repository
        }
        val scheme = if (svnType == ScmSvnRepository.SVN_TYPE_HTTP) "https" else "svn+ssh"
        return repository.copy(svnType = svnType, url = normalizeSvnUrl(repository.url, scheme) ?: repository.url)
    }

    private fun normalizeSvnUrl(url: String, scheme: String): String? {
        return try {
            val uri = URI(url)
            if (uri.host.isNullOrBlank() || uri.path.isNullOrBlank()) {
                return null
            }
            val result = StringBuilder().append(scheme).append("://").append(uri.host)
            if (uri.port > 0) {
                result.append(":").append(uri.port)
            }
            result.append(uri.path)
            uri.query?.let { result.append("?").append(it) }
            result.toString()
        } catch (ignored: Exception) {
            null
        }
    }

    /**
     * 获取代码库的OAUTH授权用户
     */
    fun getOauthUser(repo: Repository) = when (repo) {
        is CodeGitRepository -> {
            (repo.authType == RepoAuthType.OAUTH) to repo.userName
        }

        is CodeTGitRepository -> {
            (repo.authType == RepoAuthType.OAUTH) to repo.userName
        }

        is GithubRepository -> {
            true to repo.userName
        }

        is ScmGitRepository -> {
            (repo.authType == RepoAuthType.OAUTH) to repo.userName
        }

        else -> {
            false to ""
        }
    }
}
