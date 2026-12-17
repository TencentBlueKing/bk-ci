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

package com.tencent.devops.environment.resources

import com.tencent.bk.audit.annotations.AuditEntry
import com.tencent.devops.common.api.constant.CommonMessageCode
import com.tencent.devops.common.api.exception.ErrorCodeException
import com.tencent.devops.common.api.pojo.OS
import com.tencent.devops.common.api.pojo.Page
import com.tencent.devops.common.api.pojo.Result
import com.tencent.devops.common.auth.api.ActionId
import com.tencent.devops.common.auth.api.AuthPermission
import com.tencent.devops.common.service.prometheus.BkTimed
import com.tencent.devops.common.web.RestResource
import com.tencent.devops.environment.api.ServiceEnvironmentResource
import com.tencent.devops.environment.constant.EnvironmentMessageCode
import com.tencent.devops.environment.pojo.EnvCreateInfo
import com.tencent.devops.environment.pojo.EnvData
import com.tencent.devops.environment.pojo.EnvWithNodeCount
import com.tencent.devops.environment.pojo.EnvWithPermission
import com.tencent.devops.environment.pojo.EnvironmentId
import com.tencent.devops.environment.pojo.NodeBaseInfo
import com.tencent.devops.environment.pojo.SharedProjectInfoWrap
import com.tencent.devops.environment.pojo.enums.EnvType
import com.tencent.devops.environment.pojo.enums.NodeStatus
import com.tencent.devops.environment.pojo.envOperate.EnableNodeEnvData
import com.tencent.devops.environment.pojo.envOperate.EnvOperateOrigin
import com.tencent.devops.environment.service.EnvService
import org.springframework.beans.factory.annotation.Autowired

@RestResource
class ServiceEnvironmentResourceImpl @Autowired constructor(
    private val envService: EnvService
) : ServiceEnvironmentResource {

    @BkTimed(extraTags = ["operate", "getEnv"])
    override fun listUsableServerEnvs(userId: String, projectId: String): Result<List<EnvWithPermission>> {
        return Result(envService.listUsableServerEnvs(userId, projectId))
    }

    @BkTimed(extraTags = ["operate", "getEnv"])
    override fun listRawByEnvHashIds(
        userId: String,
        projectId: String,
        envHashIds: List<String>
    ): Result<List<EnvWithPermission>> {
        return Result(envService.listRawEnvByHashIds(userId, projectId, envHashIds))
    }

    @BkTimed(extraTags = ["operate", "getEnv"])
    override fun list(
        userId: String,
        projectId: String,
        envName: String?,
        envType: EnvType?,
        nodeHashId: String?,
        createMode: Boolean?
    ): Result<List<EnvWithPermission>> {
        return Result(
            envService.listEnvironment(
                userId = userId,
                projectId = projectId,
                envName = envName,
                envType = envType,
                nodeHashId = nodeHashId,
                createMode = createMode
            )
        )
    }

    @BkTimed(extraTags = ["operate", "createEnvironment"])
    @AuditEntry(actionId = ActionId.ENVIRONMENT_CREATE)
    override fun create(userId: String, projectId: String, environment: EnvCreateInfo): Result<EnvironmentId> {
        if (environment.name.isBlank()) {
            throw ErrorCodeException(errorCode = EnvironmentMessageCode.ERROR_ENV_NAME_NULL)
        }

        return Result(envService.createEnvironment(userId, projectId, environment))
    }

    override fun createEnvAndTransferNodes(
        userId: String,
        projectId: String,
        targetProjectId: String,
        sourceEnvHashId: String
    ) = Result(
        envService.createEnvAndTransferNodes(
            userId = userId,
            sourceProjectId = projectId,
            targetProjectId = targetProjectId,
            sourceEnvHashId = sourceEnvHashId
        )
    )

    override fun createEnvAndRelateSameNameNodes(
        userId: String,
        projectId: String,
        targetProjectId: String,
        sourceEnvHashId: String
    ) = Result(
        envService.createEnvAndRelateSameNameNodes(
            userId = userId,
            sourceProjectId = projectId,
            targetProjectId = targetProjectId,
            sourceEnvHashId = sourceEnvHashId
        )
    )

    @AuditEntry(actionId = ActionId.ENVIRONMENT_VIEW)
    override fun get(
        userId: String,
        projectId: String,
        envHashId: String,
        checkPermission: Boolean?
    ): Result<EnvWithPermission> {
        if (envHashId.isBlank()) {
            throw ErrorCodeException(errorCode = EnvironmentMessageCode.ERROR_ENV_ID_NULL)
        }

        return Result(envService.getEnvironment(userId, projectId, envHashId, checkPermission ?: true))
    }

    @AuditEntry(actionId = ActionId.ENVIRONMENT_VIEW)
    override fun getByName(
        userId: String,
        projectId: String,
        envName: String,
        checkPermission: Boolean?
    ): Result<EnvWithPermission?> {
        if (envName.isBlank()) {
            throw ErrorCodeException(errorCode = EnvironmentMessageCode.ERROR_ENV_NAME_NULL)
        }

        return Result(envService.getByName(projectId, envName))
    }

    @AuditEntry(actionId = ActionId.ENVIRONMENT_DELETE)
    override fun delete(userId: String, projectId: String, envHashId: String): Result<Boolean> {
        if (envHashId.isBlank()) {
            throw ErrorCodeException(errorCode = EnvironmentMessageCode.ERROR_ENV_ID_NULL)
        }
        envService.deleteEnvironment(userId, projectId, envHashId)
        return Result(true)
    }

    @BkTimed(extraTags = ["operate", "createNode"])
    @AuditEntry(actionId = ActionId.ENVIRONMENT_EDIT)
    override fun addNodes(
        userId: String,
        projectId: String,
        envHashId: String,
        nodeHashIds: List<String>
    ): Result<Boolean> {
        if (envHashId.isBlank()) {
            throw ErrorCodeException(errorCode = EnvironmentMessageCode.ERROR_ENV_ID_NULL)
        }

        if (nodeHashIds.isEmpty()) {
            throw ErrorCodeException(errorCode = EnvironmentMessageCode.ERROR_ENV_NODE_HASH_ID_ILLEGAL)
        }

        envService.addEnvNodes(userId, projectId, envHashId, nodeHashIds, EnvOperateOrigin.API)
        return Result(true)
    }

    @AuditEntry(actionId = ActionId.ENVIRONMENT_EDIT)
    override fun deleteNodes(
        userId: String,
        projectId: String,
        envHashId: String,
        nodeHashIds: List<String>
    ): Result<Boolean> {
        if (envHashId.isBlank()) {
            throw ErrorCodeException(errorCode = EnvironmentMessageCode.ERROR_ENV_ID_NULL)
        }

        if (nodeHashIds.isEmpty()) {
            throw ErrorCodeException(errorCode = EnvironmentMessageCode.ERROR_ENV_NODE_HASH_ID_ILLEGAL)
        }

        envService.deleteEnvNodes(userId, projectId, envHashId, nodeHashIds, EnvOperateOrigin.API)
        return Result(true)
    }

    @BkTimed(extraTags = ["operate", "getNode"])
    override fun listNodesByEnvIds(
        userId: String,
        projectId: String,
        envHashIds: List<String>
    ): Result<List<NodeBaseInfo>> {
        if (envHashIds.isEmpty()) {
            throw ErrorCodeException(errorCode = CommonMessageCode.ERROR_NEED_PARAM_, params = arrayOf("envHashIds"))
        }
        return Result(envService.listAllEnvNodes(userId, projectId, envHashIds))
    }

    @BkTimed(extraTags = ["operate", "getNode"])
    override fun listNodesByEnvIdsNew(
        userId: String,
        projectId: String,
        page: Int?,
        pageSize: Int?,
        envHashIds: List<String>
    ): Result<Page<NodeBaseInfo>> {
        if (envHashIds.isEmpty()) {
            throw ErrorCodeException(errorCode = CommonMessageCode.ERROR_NEED_PARAM_, params = arrayOf("envHashIds"))
        }
        return Result(envService.listAllEnvNodesNew(
            userId = userId,
            projectId = projectId,
            page = page,
            pageSize = pageSize,
            envHashIds = envHashIds,
            envName = null,
            nodeIp = null,
            displayName = null,
            createdUser = null,
            nodeStatus = null
        ))
    }

    @BkTimed(extraTags = ["operate", "getNode"])
    override fun fetchEnvFirstAgentHashId(
        userId: String,
        projectId: String,
        envHashId: String
    ): Result<String?> {
        if (envHashId.isBlank()) {
            throw ErrorCodeException(errorCode = EnvironmentMessageCode.ERROR_ENV_ID_NULL)
        }
        return Result(envService.fetchEnvFirstAgentHashId(userId, projectId, envHashId))
    }

    @BkTimed(extraTags = ["operate", "getNode"])
    override fun listNodesNew(
        userId: String,
        projectId: String,
        nodeIp: String?,
        displayName: String?,
        createdUser: String?,
        nodeStatus: NodeStatus?,
        page: Int?,
        pageSize: Int?,
        envHashId: String,
        agentVersion: String?,
        osName: String?,
        keywords: String?,
        lastModifiedUser: String?,
        parallelTaskCount: String?,
        dockerParallelTaskCount: String?,
        ncpus: Int?,
        memTotal: String?,
        sortType: String?,
        collation: String?
    ): Result<Page<NodeBaseInfo>> {
        if (envHashId.isBlank()) {
            throw ErrorCodeException(errorCode = EnvironmentMessageCode.ERROR_ENV_ID_NULL)
        }
        val hasExtendedQuery = !agentVersion.isNullOrBlank() ||
            !osName.isNullOrBlank() ||
            !keywords.isNullOrBlank() ||
            !lastModifiedUser.isNullOrBlank() ||
            !parallelTaskCount.isNullOrBlank() ||
            !dockerParallelTaskCount.isNullOrBlank() ||
            ncpus != null ||
            !memTotal.isNullOrBlank() ||
            !sortType.isNullOrBlank()
        return if (hasExtendedQuery || nodeIp?.contains(",") == true) {
            Result(
                envService.listEnvNodes(
                    userId = userId,
                    projectId = projectId,
                    envHashId = envHashId,
                    envName = null,
                    nodeIp = nodeIp,
                    displayName = displayName,
                    createdUser = createdUser,
                    nodeStatus = nodeStatus,
                    page = page,
                    pageSize = pageSize,
                    // 仅传多 IP 时沿用普通列表的节点使用权限。
                    nodePermission = if (hasExtendedQuery) AuthPermission.VIEW else AuthPermission.USE,
                    agentVersion = agentVersion,
                    osName = osName,
                    keywords = keywords,
                    lastModifiedUser = lastModifiedUser,
                    parallelTaskCount = parallelTaskCount,
                    dockerParallelTaskCount = dockerParallelTaskCount,
                    ncpus = ncpus,
                    memTotal = memTotal,
                    sortType = sortType,
                    collation = collation
                )
            )
        } else {
            Result(
                envService.listAllEnvNodesNew(
                    userId = userId,
                    projectId = projectId,
                    page = page,
                    pageSize = pageSize,
                    envHashIds = listOf(envHashId),
                    envName = null,
                    nodeIp = nodeIp,
                    displayName = displayName,
                    createdUser = createdUser,
                    nodeStatus = nodeStatus
                )
            )
        }
    }

    @BkTimed(extraTags = ["operate", "getEnv"])
    override fun listRawByEnvNames(
        userId: String,
        projectId: String,
        envNames: List<String>
    ): Result<List<EnvWithPermission>> {
        if (envNames.isEmpty()) {
            throw ErrorCodeException(errorCode = CommonMessageCode.ERROR_NEED_PARAM_, params = arrayOf("envNames"))
        }
        return Result(envService.listRawEnvByEnvNames(userId, projectId, envNames))
    }

    @BkTimed(extraTags = ["operate", "getEnv"])
    override fun listBuildEnvs(userId: String, projectId: String, os: OS): Result<List<EnvWithNodeCount>> {
        return Result(envService.listBuildEnvs(userId, projectId, os))
    }

    @AuditEntry(actionId = ActionId.ENVIRONMENT_EDIT)
    override fun setShareEnv(
        userId: String,
        projectId: String,
        envHashId: String,
        sharedProjects: SharedProjectInfoWrap
    ): Result<Boolean> {
        checkParam(userId, projectId, envHashId)
        envService.setShareEnv(userId, projectId, envHashId, sharedProjects.sharedProjects, EnvOperateOrigin.API)
        return Result(true)
    }

    override fun enableNodeEnv(
        userId: String,
        projectId: String,
        envHashId: String?,
        nodeHashId: String?,
        envName: String?,
        nodeName: String?,
        enableNode: Boolean,
        data: EnableNodeEnvData
    ): Result<Boolean> {
        if (envHashId.isNullOrBlank() && envName.isNullOrBlank()) {
            throw ErrorCodeException(
                errorCode = CommonMessageCode.ERROR_NEED_PARAM_,
                params = arrayOf("envHashId or envName")
            )
        }
        val batchMode = !data.nodeHashIds.isNullOrEmpty() || !data.nodeNames.isNullOrEmpty()
        if (!batchMode && nodeHashId.isNullOrBlank() && nodeName.isNullOrBlank()) {
            throw ErrorCodeException(
                errorCode = CommonMessageCode.ERROR_NEED_PARAM_,
                params = arrayOf("nodeHashId or nodeName")
            )
        }
        return envService.enableNodeEnv(
            projectId = projectId,
            userId = userId,
            envHashId = envHashId,
            nodeHashId = nodeHashId?.takeIf { it.isNotBlank() },
            envName = envName,
            nodeName = nodeName?.takeIf { it.isNotBlank() },
            enableNode = enableNode,
            data = data,
            operateOrigin = EnvOperateOrigin.API
        )
    }

    private fun checkParam(
        userId: String,
        projectId: String,
        envHashId: String
    ) {
        if (userId.isBlank()) {
            throw ErrorCodeException(errorCode = EnvironmentMessageCode.ERROR_ENV_ID_NULL)
        }

        if (envHashId.isBlank()) {
            throw ErrorCodeException(errorCode = EnvironmentMessageCode.ERROR_ENV_ID_NULL)
        }

        if (projectId.isEmpty()) {
            throw ErrorCodeException(errorCode = EnvironmentMessageCode.ERROR_NODE_SHARE_PROJECT_EMPTY)
        }
    }

    override fun fetchAllNodeEnvListByWorkspace(
        userId: String,
        projectId: String?,
        workspaceName: String,
        noCheckPerm: Boolean
    ): Result<List<EnvData>> {
        return Result(envService.fetchAllNodeEnvList(userId, projectId, workspaceName, noCheckPerm))
    }

    override fun listNodesNewByName(
        userId: String,
        projectId: String,
        page: Int?,
        pageSize: Int?,
        envName: String
    ): Result<Page<NodeBaseInfo>> {
        if (envName.isBlank()) {
            throw ErrorCodeException(errorCode = EnvironmentMessageCode.ERROR_ENV_ID_NULL)
        }
        return Result(
            envService.listAllEnvNodesNew(
                userId = userId,
                projectId = projectId,
                page = page,
                pageSize = pageSize,
                envHashIds = null,
                envName = envName,
                nodeIp = null,
                displayName = null,
                createdUser = null,
                nodeStatus = null
            )
        )
    }

    override fun checkEnvPermission(
        userId: String,
        projectId: String,
        envId: Long,
        permission: AuthPermission
    ): Result<Boolean> {
        return Result(envService.checkEnvPermission(userId, projectId, envId, permission))
    }
}
