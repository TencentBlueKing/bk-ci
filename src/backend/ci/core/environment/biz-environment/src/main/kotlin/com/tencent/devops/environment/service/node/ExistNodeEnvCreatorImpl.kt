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

package com.tencent.devops.environment.service.node

import com.fasterxml.jackson.databind.ObjectMapper
import com.tencent.devops.common.api.exception.ErrorCodeException
import com.tencent.devops.common.api.exception.PermissionForbiddenException
import com.tencent.devops.common.api.util.HashUtil
import com.tencent.devops.common.auth.api.AuthPermission
import com.tencent.devops.common.auth.api.AuthProjectApi
import com.tencent.devops.common.auth.api.AuthResourceType
import com.tencent.devops.common.auth.code.PipelineAuthServiceCode
import com.tencent.devops.common.web.utils.I18nUtil
import com.tencent.devops.environment.constant.EnvironmentMessageCode
import com.tencent.devops.environment.constant.EnvironmentMessageCode.ERROR_NODE_TAG_NO_EDIT_PERMISSSION
import com.tencent.devops.environment.dao.EnvDao
import com.tencent.devops.environment.dao.EnvNodeDao
import com.tencent.devops.environment.dao.EnvTagDao
import com.tencent.devops.environment.dao.NodeDao
import com.tencent.devops.environment.permission.EnvironmentPermissionService
import com.tencent.devops.environment.pojo.EnvCreateInfo
import com.tencent.devops.environment.pojo.EnvironmentId
import com.tencent.devops.environment.pojo.enums.EnvNodeType
import com.tencent.devops.environment.pojo.enums.EnvType
import com.tencent.devops.environment.pojo.enums.NodeSource
import org.jooq.DSLContext
import org.jooq.impl.DSL
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.stereotype.Component

@Component
class ExistNodeEnvCreatorImpl @Autowired constructor(
    private val dslContext: DSLContext,
    private val envDao: EnvDao,
    private val nodeDao: NodeDao,
    private val envNodeDao: EnvNodeDao,
    private val envTagDao: EnvTagDao,
    private val environmentPermissionService: EnvironmentPermissionService,
    private val authProjectApi: AuthProjectApi,
    private val pipelineAuthServiceCode: PipelineAuthServiceCode
) : EnvCreator {

    override fun id(): String {
        return NodeSource.EXISTING.name
    }

    override fun createEnv(projectId: String, userId: String, envCreateInfo: EnvCreateInfo): EnvironmentId {
        if (envCreateInfo.source.name != id()) {
            throw IllegalArgumentException("wrong nodeSourceType [${envCreateInfo.source}] in [${id()}]")
        }

        // TODO：收敛标签环境、含节点环境和空环境的公共创建代码，保留各分支校验与事务边界；当前分支互斥，不会重复执行。
        if (envCreateInfo.envNodeType == EnvNodeType.TAG && !envCreateInfo.nodeTags.isNullOrEmpty()) {
            if (!authProjectApi.checkProjectManager(userId, pipelineAuthServiceCode, projectId)) {
                throw PermissionForbiddenException(
                    message = I18nUtil.getCodeLanMessage(
                        ERROR_NODE_TAG_NO_EDIT_PERMISSSION,
                        language = I18nUtil.getLanguage(userId)
                    )
                )
            }
            var envId = 0L
            dslContext.transaction { configuration ->
                val context = DSL.using(configuration)
                envId = envDao.create(
                    dslContext = context,
                    userId = userId,
                    projectId = projectId,
                    envName = envCreateInfo.name,
                    envDesc = envCreateInfo.desc,
                    envType = envCreateInfo.envType.name,
                    envNodeType = envCreateInfo.envNodeType,
                    envVars = ObjectMapper().writeValueAsString(envCreateInfo.envVars),
                    os = envCreateInfo.os,
                    nodeSource = envCreateInfo.nodeSource
                )
                envTagDao.batchStoreEnvTag(
                    dslContext = context,
                    tags = envCreateInfo.nodeTags!!,
                    envId = envId,
                    projectId = projectId
                )
                environmentPermissionService.createEnv(
                    userId = userId,
                    projectId = projectId,
                    envId = envId,
                    envName = envCreateInfo.name
                )
            }
            return EnvironmentId(HashUtil.encodeLongId(envId))
        }

        if (envCreateInfo.envNodeType == EnvNodeType.NODE && !envCreateInfo.nodeHashIds.isNullOrEmpty()) {
            val nodeLongIds = envCreateInfo.nodeHashIds!!.map { HashUtil.decodeIdToLong(it) }
            // 检查 node 权限，创作流环境的节点按创作流节点（CREATIVE_STREAM_NODE）鉴权
            val canUseNodeIds =
                environmentPermissionService.listNodeByPermission(
                    userId, projectId, AuthPermission.USE,
                    resourceType = if (envCreateInfo.envType == EnvType.CREATE) {
                        AuthResourceType.CREATIVE_STREAM_NODE
                    } else AuthResourceType.ENVIRONMENT_ENV_NODE
                )
            val unauthorizedNodeIds = nodeLongIds.filterNot { canUseNodeIds.contains(it) }
            if (unauthorizedNodeIds.isNotEmpty()) {
                throw ErrorCodeException(
                    errorCode = EnvironmentMessageCode.ERROR_NODE_NO_USE_PERMISSSION,
                    params = arrayOf(unauthorizedNodeIds.joinToString(",") { HashUtil.encodeLongId(it) })
                )
            }

            // 检查 node 是否存在
            val existNodes = nodeDao.listByIds(dslContext, projectId, nodeLongIds)
            val existNodeIds = existNodes.map { it.nodeId }.toSet()
            val notExistNodeIds = nodeLongIds.filterNot { existNodeIds.contains(it) }
            if (notExistNodeIds.isNotEmpty()) {
                throw ErrorCodeException(
                    errorCode = EnvironmentMessageCode.ERROR_NODE_NOT_EXISTS,
                    params = arrayOf(notExistNodeIds.joinToString(",") { HashUtil.encodeLongId(it) })
                )
            }

            var envId = 0L
            dslContext.transaction { configuration ->
                val context = DSL.using(configuration)
                envId = envDao.create(
                    dslContext = context,
                    userId = userId,
                    projectId = projectId,
                    envName = envCreateInfo.name,
                    envDesc = envCreateInfo.desc,
                    envType = envCreateInfo.envType.name,
                    envNodeType = envCreateInfo.envNodeType,
                    envVars = ObjectMapper().writeValueAsString(envCreateInfo.envVars),
                    os = envCreateInfo.os,
                    nodeSource = envCreateInfo.nodeSource
                )
                envNodeDao.batchStoreEnvNode(
                    context, nodeLongIds, envId, projectId, envCreateInfo.nodeSource?.name
                )
                environmentPermissionService.createEnv(userId, projectId, envId, envCreateInfo.name)
            }
            return EnvironmentId(HashUtil.encodeLongId(envId))
        }

        var envId = 0L
        dslContext.transaction { configuration ->
            val context = DSL.using(configuration)
            envId = envDao.create(
                dslContext = context,
                userId = userId,
                projectId = projectId,
                envName = envCreateInfo.name,
                envDesc = envCreateInfo.desc,
                envType = envCreateInfo.envType.name,
                envNodeType = envCreateInfo.envNodeType,
                envVars = ObjectMapper().writeValueAsString(envCreateInfo.envVars),
                os = envCreateInfo.os,
                nodeSource = envCreateInfo.nodeSource
            )
            environmentPermissionService.createEnv(userId, projectId, envId, envCreateInfo.name)
        }
        return EnvironmentId(HashUtil.encodeLongId(envId))
    }
}
