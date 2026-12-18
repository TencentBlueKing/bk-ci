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

package com.tencent.devops.repository.resources.scm

import com.tencent.devops.common.api.enums.RepositoryType
import com.tencent.devops.common.api.pojo.Result
import com.tencent.devops.common.web.RestResource
import com.tencent.devops.repository.api.scm.ServiceScmRepositoryApiResource
import com.tencent.devops.repository.pojo.Repository
import com.tencent.devops.repository.pojo.credential.AuthRepository
import com.tencent.devops.repository.service.hub.ScmRepositoryApiService
import com.tencent.devops.scm.api.pojo.CheckRun
import com.tencent.devops.scm.api.pojo.CheckRunInput
import com.tencent.devops.scm.api.pojo.CommentInput
import com.tencent.devops.scm.api.pojo.Perm
import com.tencent.devops.scm.api.pojo.Reference
import com.tencent.devops.scm.api.pojo.repository.ScmServerRepository
import org.springframework.beans.factory.annotation.Autowired

@RestResource
class ServiceScmRepositoryApiResourceImpl @Autowired constructor(
    private val repositoryApiService: ScmRepositoryApiService
) : ServiceScmRepositoryApiResource {

    override fun getServerRepositoryById(
        projectId: String,
        repositoryType: RepositoryType?,
        repoHashIdOrName: String
    ): Result<ScmServerRepository> {
        return Result(
            repositoryApiService.findRepository(
                projectId = projectId,
                repositoryType = repositoryType,
                repoHashIdOrName = repoHashIdOrName
            )
        )
    }

    override fun getServerRepository(
        projectId: String,
        authRepository: AuthRepository
    ): Result<ScmServerRepository> {
        return Result(
            repositoryApiService.findRepository(
                projectId = projectId,
                authRepository = authRepository
            )
        )
    }

    override fun findPerm(projectId: String, username: String, authRepository: AuthRepository): Result<Perm> {
        return Result(
            repositoryApiService.findPerm(
                projectId = projectId,
                username = username,
                authRepository = authRepository
            )
        )
    }

    override fun listBranches(
        projectId: String,
        authRepository: AuthRepository,
        search: String?,
        page: Int,
        pageSize: Int
    ): Result<List<Reference>> {
        return Result(
            repositoryApiService.listBranches(
                projectId = projectId,
                authRepository = authRepository,
                search = search,
                page = page,
                pageSize = pageSize
            )
        )
    }

    override fun getBranch(
        projectId: String,
        authRepository: AuthRepository,
        branch: String
    ): Result<Reference?> {
        return Result(
            repositoryApiService.getBranch(
                projectId = projectId,
                authRepository = authRepository,
                branch = branch
            )
        )
    }

    override fun listTags(
        projectId: String,
        authRepository: AuthRepository,
        search: String?,
        page: Int,
        pageSize: Int
    ): Result<List<Reference>> {
        return Result(
            repositoryApiService.listTags(
                projectId = projectId,
                authRepository = authRepository,
                search = search,
                page = page,
                pageSize = pageSize
            )
        )
    }

    override fun listBranchesByHashIdOrName(
        userId: String,
        projectId: String,
        repositoryType: RepositoryType?,
        repoHashIdOrName: String,
        search: String?,
        page: Int,
        pageSize: Int
    ): Result<List<Reference>> {
        return Result(
            repositoryApiService.listBranches(
                userId = userId,
                projectId = projectId,
                repositoryType = repositoryType,
                repoHashIdOrName = repoHashIdOrName,
                search = search,
                page = page,
                pageSize = pageSize
            )
        )
    }

    override fun listTagsByHashIdOrName(
        userId: String,
        projectId: String,
        repositoryType: RepositoryType?,
        repoHashIdOrName: String,
        search: String?,
        page: Int,
        pageSize: Int
    ): Result<List<Reference>> {
        return Result(
            repositoryApiService.listTags(
                userId = userId,
                projectId = projectId,
                repositoryType = repositoryType,
                repoHashIdOrName = repoHashIdOrName,
                search = search,
                page = page,
                pageSize = pageSize
            )
        )
    }

    override fun registerWebhook(
        projectId: String,
        eventType: String,
        repository: Repository
    ) {
        repositoryApiService.createHook(
            projectId = projectId,
            authRepository = AuthRepository(repository),
            events = listOf(eventType),
            externalId = repository.getExternalId(),
            scmType = repository.getScmType(),
            scmCode = repository.scmCode
        )
    }

    override fun createCheckRun(
        projectId: String,
        repoType: RepositoryType,
        repoId: String,
        checkRunInput: CheckRunInput
    ): Result<CheckRun> {
        return Result(
            repositoryApiService.createCheckRun(
                projectId = projectId,
                repositoryType = repoType,
                repoId = repoId,
                checkRunInput = checkRunInput
            )
        )
    }

    override fun updateCheckRun(
        projectId: String,
        repoType: RepositoryType,
        repoId: String,
        checkRunInput: CheckRunInput
    ): Result<CheckRun> {
        return Result(
            repositoryApiService.updateCheckRun(
                projectId = projectId,
                repositoryType = repoType,
                repoId = repoId,
                checkRunInput = checkRunInput
            )
        )
    }

    override fun addComment(
        projectId: String,
        repoType: RepositoryType,
        repoId: String,
        number: Int,
        input: CommentInput
    ): Result<Boolean> {
        repositoryApiService.addComment(
            projectId = projectId,
            repositoryType = repoType,
            repoId = repoId,
            number = number,
            input = input
        )
        return Result(true)
    }
}
