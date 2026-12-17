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

package com.tencent.devops.environment.service

import com.fasterxml.jackson.core.type.TypeReference
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import com.tencent.bk.audit.annotations.ActionAuditRecord
import com.tencent.bk.audit.annotations.AuditAttribute
import com.tencent.bk.audit.annotations.AuditInstanceRecord
import com.tencent.bk.audit.context.ActionAuditContext
import com.tencent.devops.common.api.constant.CommonMessageCode
import com.tencent.devops.common.api.enums.AgentStatus
import com.tencent.devops.common.api.exception.ErrorCodeException
import com.tencent.devops.common.api.exception.InvalidParamException
import com.tencent.devops.common.api.exception.PermissionForbiddenException
import com.tencent.devops.common.api.pojo.OS
import com.tencent.devops.common.api.pojo.Page
import com.tencent.devops.common.api.pojo.Result
import com.tencent.devops.common.api.util.HashUtil
import com.tencent.devops.common.api.util.JsonUtil
import com.tencent.devops.common.api.util.PageUtil
import com.tencent.devops.common.api.util.timestamp
import com.tencent.devops.common.audit.ActionAuditContent
import com.tencent.devops.common.audit.ActionAuditContent.PROJECT_ENABLE_OR_DISABLE_TEMPLATE
import com.tencent.devops.common.auth.api.ActionId
import com.tencent.devops.common.auth.api.AuthPermission
import com.tencent.devops.common.auth.api.AuthProjectApi
import com.tencent.devops.common.auth.api.AuthResourceType
import com.tencent.devops.common.auth.api.ResourceTypeId
import com.tencent.devops.common.auth.code.PipelineAuthServiceCode
import com.tencent.devops.common.client.Client
import com.tencent.devops.common.web.utils.I18nUtil
import com.tencent.devops.environment.constant.EnvironmentMessageCode.BK_ENV_BATCH_DISABLE_NODE_ALL_FAILED
import com.tencent.devops.environment.constant.EnvironmentMessageCode.BK_ENV_BATCH_DISABLE_NODE_ALL_SUCCESS
import com.tencent.devops.environment.constant.EnvironmentMessageCode.BK_ENV_BATCH_DISABLE_NODE_PARTIAL
import com.tencent.devops.environment.constant.EnvironmentMessageCode.BK_ENV_BATCH_ENABLE_NODE_ALL_FAILED
import com.tencent.devops.environment.constant.EnvironmentMessageCode.BK_ENV_BATCH_ENABLE_NODE_ALL_SUCCESS
import com.tencent.devops.environment.constant.EnvironmentMessageCode.BK_ENV_BATCH_ENABLE_NODE_PARTIAL
import com.tencent.devops.environment.constant.EnvironmentMessageCode.BK_ENV_NODE_NAME_SEPARATOR
import com.tencent.devops.environment.constant.EnvironmentMessageCode.ERROR_ENV_ADD_NODE_OS_ERROR
import com.tencent.devops.environment.constant.EnvironmentMessageCode.ERROR_ENV_BATCH_ENABLE_NODE_EMPTY
import com.tencent.devops.environment.constant.EnvironmentMessageCode.ERROR_ENV_BATCH_ENABLE_NODE_EXCEEDED
import com.tencent.devops.environment.constant.EnvironmentMessageCode.ERROR_ENV_BATCH_ENABLE_ONLY_BUILD
import com.tencent.devops.environment.constant.EnvironmentMessageCode.ERROR_ENV_ENABLE_NODE_REASON_INVALID
import com.tencent.devops.environment.constant.EnvironmentMessageCode.ERROR_ENV_ENABLE_NODE_UPDATE_FAILED
import com.tencent.devops.environment.constant.EnvironmentMessageCode.ERROR_ENV_BUILD_2_DEPLOY_DENY
import com.tencent.devops.environment.constant.EnvironmentMessageCode.ERROR_ENV_BUILD_CAN_NOT_ADD_SVR
import com.tencent.devops.environment.constant.EnvironmentMessageCode.ERROR_ENV_DEPLOY_2_BUILD_DENY
import com.tencent.devops.environment.constant.EnvironmentMessageCode.ERROR_ENV_DEPLOY_CAN_NOT_ADD_AGENT
import com.tencent.devops.environment.constant.EnvironmentMessageCode.ERROR_ENV_COPY_TARGET_MISMATCH
import com.tencent.devops.environment.constant.EnvironmentMessageCode.ERROR_ENV_ID_NULL
import com.tencent.devops.environment.constant.EnvironmentMessageCode.ERROR_ENV_NODE_SOURCE_ONLY_CREATE
import com.tencent.devops.environment.constant.EnvironmentMessageCode.ERROR_ENV_NOT_EXISTS
import com.tencent.devops.environment.constant.EnvironmentMessageCode.ERROR_ENV_NO_CREATE_PERMISSSION
import com.tencent.devops.environment.constant.EnvironmentMessageCode.ERROR_ENV_NO_DEL_PERMISSSION
import com.tencent.devops.environment.constant.EnvironmentMessageCode.ERROR_ENV_NO_EDIT_PERMISSSION
import com.tencent.devops.environment.constant.EnvironmentMessageCode.ERROR_ENV_NO_VIEW_PERMISSSION
import com.tencent.devops.environment.constant.EnvironmentMessageCode.ERROR_NODE_NAME_DUPLICATE
import com.tencent.devops.environment.constant.EnvironmentMessageCode.ERROR_NODE_NAME_INVALID_CHARACTER
import com.tencent.devops.environment.constant.EnvironmentMessageCode.ERROR_NODE_NOT_EXISTS
import com.tencent.devops.environment.constant.EnvironmentMessageCode.ERROR_NODE_NO_USE_PERMISSSION
import com.tencent.devops.environment.constant.EnvironmentMessageCode.ERROR_NODE_NO_VIEW_PERMISSSION
import com.tencent.devops.environment.constant.EnvironmentMessageCode.ERROR_NODE_SHARE_PROJECT_TYPE_ERROR
import com.tencent.devops.environment.constant.EnvironmentMessageCode.ERROR_QUOTA_LIMIT
import com.tencent.devops.environment.dao.DockerConfigDao
import com.tencent.devops.environment.dao.EnvDao
import com.tencent.devops.environment.dao.EnvNodeDao
import com.tencent.devops.environment.dao.EnvShareProjectDao
import com.tencent.devops.environment.dao.EnvTagDao
import com.tencent.devops.environment.dao.EnvTagNodeEnableDao
import com.tencent.devops.environment.dao.NodeDao
import com.tencent.devops.environment.dao.thirdpartyagent.ThirdPartyAgentDao
import com.tencent.devops.environment.model.AgentProps
import com.tencent.devops.environment.model.EnvNode
import com.tencent.devops.environment.permission.EnvironmentPermissionService
import com.tencent.devops.environment.pojo.AddSharedProjectInfo
import com.tencent.devops.environment.pojo.AllCreateNodeEnv
import com.tencent.devops.environment.pojo.AllCreateNodeEnvInfo
import com.tencent.devops.environment.pojo.EnvAddNodesData
import com.tencent.devops.environment.pojo.EnvCreateInfo
import com.tencent.devops.environment.pojo.EnvData
import com.tencent.devops.environment.pojo.EnvUpdateInfo
import com.tencent.devops.environment.pojo.EnvVar
import com.tencent.devops.environment.pojo.EnvWithNode
import com.tencent.devops.environment.pojo.EnvWithNodeCount
import com.tencent.devops.environment.pojo.EnvWithPermission
import com.tencent.devops.environment.pojo.EnvironmentId
import com.tencent.devops.environment.pojo.NodeBaseInfo
import com.tencent.devops.environment.pojo.NodeTag
import com.tencent.devops.environment.pojo.NodeTagAndEnvItem
import com.tencent.devops.environment.pojo.NodeWithPermission
import com.tencent.devops.environment.pojo.SharedProjectInfo
import com.tencent.devops.environment.pojo.enums.AgentType
import com.tencent.devops.environment.pojo.enums.CreateEnvType
import com.tencent.devops.environment.pojo.enums.EnvNodeType
import com.tencent.devops.environment.pojo.enums.EnvType
import com.tencent.devops.environment.pojo.enums.NodeStatus
import com.tencent.devops.environment.pojo.enums.NodeType
import com.tencent.devops.environment.pojo.enums.SharedEnvType
import com.tencent.devops.environment.pojo.envOperate.EnableNodeEnvData
import com.tencent.devops.environment.pojo.envOperate.EnvOperateContent
import com.tencent.devops.environment.pojo.envOperate.EnvOperateName
import com.tencent.devops.environment.pojo.envOperate.EnvOperateOrigin
import com.tencent.devops.environment.service.node.EnvCreatorFactory
import com.tencent.devops.environment.service.slave.SlaveGatewayService
import com.tencent.devops.environment.utils.AgentStatusUtils.getAgentStatus
import com.tencent.devops.environment.utils.NodeStringIdUtils
import com.tencent.devops.model.environment.tables.records.TEnvRecord
import com.tencent.devops.model.environment.tables.records.TNodeRecord
import com.tencent.devops.model.environment.tables.records.TEnvironmentThirdpartyAgentRecord
import com.tencent.devops.project.api.service.ServiceProjectResource
import jakarta.ws.rs.NotFoundException
import org.jooq.DSLContext
import org.jooq.impl.DSL
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.stereotype.Service
import java.text.SimpleDateFormat
import java.time.LocalDateTime
import kotlin.Long
import kotlin.collections.Map

@Service
@Suppress("ALL")
class EnvService @Autowired constructor(
    private val dslContext: DSLContext,
    private val objectMapper: ObjectMapper,
    private val dockerConfigDao: DockerConfigDao,
    private val envDao: EnvDao,
    private val nodeDao: NodeDao,
    private val envNodeDao: EnvNodeDao,
    private val envTagDao: EnvTagDao,
    private val envTagService: EnvTagService,
    private val thirdPartyAgentDao: ThirdPartyAgentDao,
    private val slaveGatewayService: SlaveGatewayService,
    private val environmentPermissionService: EnvironmentPermissionService,
    private val envShareProjectDao: EnvShareProjectDao,
    private val envTagNodeEnableDao: EnvTagNodeEnableDao,
    private val nodeService: NodeService,
    private val client: Client,
    private val authProjectApi: AuthProjectApi,
    private val pipelineAuthServiceCode: PipelineAuthServiceCode,
    private val createEnvService: CreateEnvService,
    private val envOperateLogService: EnvOperateLogService,
    private val nodeAgentRuntimeService: NodeAgentRuntimeService? = null
) : IEnvService {

    override fun checkName(projectId: String, envId: Long?, envName: String) {
        if (envName.contains("@")) {
            throw ErrorCodeException(errorCode = ERROR_NODE_NAME_INVALID_CHARACTER, params = arrayOf(envName))
        }
        if (envDao.isNameExist(dslContext, projectId, envId, envName)) {
            throw ErrorCodeException(errorCode = ERROR_NODE_NAME_DUPLICATE, params = arrayOf(envName))
        }
    }

    @ActionAuditRecord(
        actionId = ActionId.ENVIRONMENT_CREATE,
        instance = AuditInstanceRecord(
            resourceType = ResourceTypeId.ENVIRONMENT
        ),
        attributes = [AuditAttribute(name = ActionAuditContent.PROJECT_CODE_TEMPLATE, value = "#projectId")],
        scopeId = "#projectId",
        content = ActionAuditContent.ENVIRONMENT_CREATE_CONTENT
    )
    override fun createEnvironment(userId: String, projectId: String, envCreateInfo: EnvCreateInfo): EnvironmentId {
        if (!environmentPermissionService.checkEnvPermission(userId, projectId, AuthPermission.CREATE)) {
            throw PermissionForbiddenException(
                message = I18nUtil.getCodeLanMessage(ERROR_ENV_NO_CREATE_PERMISSSION)
            )
        }

        // 只有创作流环境可以限定节点类型，且只能是数字同事(IEG_IMATE，含 REMOTEDEV)或云桌面(CLOUD_DESKTOP_NODE)
        if (envCreateInfo.nodeSource != null && envCreateInfo.envType != EnvType.CREATE) {
            throw ErrorCodeException(errorCode = ERROR_ENV_NODE_SOURCE_ONLY_CREATE)
        }
        checkName(projectId, null, envCreateInfo.name)

        val envCreator = EnvCreatorFactory.load(envCreateInfo.source.name)
            ?: throw IllegalArgumentException("unsupported nodeSourceType ${envCreateInfo.source}")

        val environmentId = envCreator.createEnv(
            projectId = projectId,
            userId = userId,
            envCreateInfo = envCreateInfo
        )
        // 审计
        ActionAuditContext.current()
            .setInstanceId(HashUtil.decodeIdToLong(environmentId.hashId).toString())
            .setInstanceName(envCreateInfo.name)
            .setInstance(envCreateInfo)
        return environmentId
    }

    @ActionAuditRecord(
        actionId = ActionId.ENVIRONMENT_EDIT,
        instance = AuditInstanceRecord(
            resourceType = ResourceTypeId.ENVIRONMENT
        ),
        attributes = [AuditAttribute(name = ActionAuditContent.PROJECT_CODE_TEMPLATE, value = "#projectId")],
        scopeId = "#projectId",
        content = ActionAuditContent.ENVIRONMENT_EDIT_CONTENT
    )
    override fun updateEnvironment(
        userId: String,
        projectId: String,
        envHashId: String,
        envUpdateInfo: EnvUpdateInfo,
        envOperateOrigin: EnvOperateOrigin
    ) {
        val envId = HashUtil.decodeIdToLong(envHashId)
        if (!environmentPermissionService.checkEnvPermission(userId, projectId, envId, AuthPermission.EDIT)) {
            throw PermissionForbiddenException(
                message = I18nUtil.getCodeLanMessage(ERROR_ENV_NO_EDIT_PERMISSSION)
            )
        }
        checkName(projectId, envId, envUpdateInfo.name)

        val existEnv = envDao.get(dslContext, projectId, envId)
        if (existEnv.envType == EnvType.BUILD.name && envUpdateInfo.envType != EnvType.BUILD) {
            throw ErrorCodeException(errorCode = ERROR_ENV_BUILD_2_DEPLOY_DENY)
        }
        if (existEnv.envType != EnvType.BUILD.name && envUpdateInfo.envType == EnvType.BUILD) {
            throw ErrorCodeException(errorCode = ERROR_ENV_DEPLOY_2_BUILD_DENY)
        }

        ActionAuditContext.current()
            .addInstanceInfo(
                envId.toString(),
                envUpdateInfo.name,
                getEnvironment(userId, projectId, envHashId),
                envUpdateInfo
            )
        envUpdateInfo.envVars?.forEach {
            it.lastUpdateUser = userId
            it.lastUpdateTime = LocalDateTime.now().timestamp()
        }
        dslContext.transaction { configuration ->
            val context = DSL.using(configuration)

            envDao.update(
                dslContext = context,
                envId = HashUtil.decodeIdToLong(envHashId),
                name = envUpdateInfo.name,
                desc = envUpdateInfo.desc,
                envType = if (existEnv.envType != EnvType.CREATE.name) {
                    envUpdateInfo.envType.name
                } else {
                    existEnv.envType
                },
                envVars = objectMapper.writeValueAsString(envUpdateInfo.envVars)
            )

            if (existEnv.envName != envUpdateInfo.name) {
                environmentPermissionService.updateEnv(
                    userId = userId,
                    projectId = projectId,
                    envId = envId,
                    envName = envUpdateInfo.name
                )
            }
        }

        envOperateLogService.addOperateLog(
            projectId = projectId,
            envId = envId,
            operateOrigin = envOperateOrigin,
            operateName = if (envUpdateInfo.envVars != null) {
                EnvOperateName.UPDATE_ENV_VAR
            } else {
                EnvOperateName.UPDATE_INFO
            },
            operateContent = if (envUpdateInfo.envVars != null) {
                EnvOperateContent(
                    content = JsonUtil.toJson(envUpdateInfo.envVars!!, false),
                    resourceCount = null
                )
            } else {
                null
            },
            operator = userId
        )
    }

    override fun listEnvironment(
        userId: String,
        projectId: String,
        envName: String?,
        envType: EnvType?,
        nodeHashId: String?,
        createMode: Boolean?,
        nodeSource: CreateEnvType?
    ): List<EnvWithPermission> {
        if (createMode == true || envType == EnvType.CREATE || nodeSource != null) {
            return listEnvironmentCreate(
                userId = userId,
                projectId = projectId,
                envName = envName,
                envType = envType,
                nodeHashId = nodeHashId,
                nodeSource = nodeSource
            )
        }
        val envIds = nodeHashId?.let {
            envNodeDao.listNodeIds(
                dslContext,
                projectId,
                listOf(HashUtil.decodeIdToLong(nodeHashId))
            ).map { it.envId }.toSet()
        }
        val envRecordList = envDao.list(
            dslContext = dslContext,
            projectId = projectId,
            envName = envName,
            envTypeList = if (envType != null) {
                listOf(envType.name)
            } else {
                null
            },
            noEnvTypeList = listOf(EnvType.CREATE.name),
            envIds = envIds
        )
        val result = mutableListOf<EnvWithPermission>()
        if (envRecordList.isEmpty()) {
            return result
        }

        val permissionMap = environmentPermissionService.listEnvByPermissions(
            userId,
            projectId,
            setOf(AuthPermission.LIST, AuthPermission.EDIT, AuthPermission.DELETE, AuthPermission.USE)
        )
        val canListEnvIds = if (permissionMap.containsKey(AuthPermission.LIST)) {
            permissionMap[AuthPermission.LIST]?.map { HashUtil.decodeIdToLong(it) } ?: emptyList()
        } else {
            emptyList()
        }

        val canEditEnvIds = if (permissionMap.containsKey(AuthPermission.EDIT)) {
            permissionMap[AuthPermission.EDIT]?.map { HashUtil.decodeIdToLong(it) } ?: emptyList()
        } else {
            emptyList()
        }

        val canDeleteEnvIds = if (permissionMap.containsKey(AuthPermission.DELETE)) {
            permissionMap[AuthPermission.DELETE]?.map { HashUtil.decodeIdToLong(it) } ?: emptyList()
        } else {
            emptyList()
        }

        val canUseEnvIds = if (permissionMap.containsKey(AuthPermission.USE)) {
            permissionMap[AuthPermission.USE]?.map { HashUtil.decodeIdToLong(it) } ?: emptyList()
        } else {
            emptyList()
        }
        val canListEnv = envRecordList.filter { canListEnvIds.contains(it.envId) }
        // 用于兼容rbac和其他版本权限，rbac只会展示出用户有列表权限的环境。而其
        // 他权限版本，则只要用户具有某个环境的列表权限，就会把该项目下所有的环境都返回
        val envListResult = if (canListEnv.isEmpty()) {
            return result
        } else {
            environmentPermissionService.getEnvListResult(
                canListEnv = canListEnv,
                envRecordList = envRecordList
            )
        }
        val tagEnvs = envRecordList.filter { it.envNodeType == EnvNodeType.TAG.name }
        val tagNodeCount = envTagService.getTagNodeCount(projectId, tagEnvs)
        val nodeCountMap = envNodeDao.batchCount(
            dslContext = dslContext,
            projectId = projectId,
            envIds = envRecordList.filter { it.envNodeType == EnvNodeType.NODE.name }.map { it.envId }.toList()
        ).associateBy({ it.value1() }, { it.value2() })
        val resEnvList = envListResult.map {
            it.toEnvWithPermission(
                nodeCount = if (it.envNodeType == EnvNodeType.TAG.name) {
                    tagNodeCount[it.envId] ?: 0
                } else {
                    nodeCountMap[it.envId] ?: 0
                },
                canEdit = canEditEnvIds.contains(it.envId),
                canDelete = canDeleteEnvIds.contains(it.envId),
                canUse = canUseEnvIds.contains(it.envId)
            )
        }
        result.addAll(resEnvList)
        return result
    }

    fun listEnvironmentCreate(
        userId: String,
        projectId: String,
        envName: String?,
        envType: EnvType?,
        nodeHashId: String?,
        nodeSource: CreateEnvType? = null
    ): List<EnvWithPermission> {
        val envIds = nodeHashId?.let {
            envNodeDao.listNodeIds(
                dslContext,
                projectId,
                listOf(HashUtil.decodeIdToLong(nodeHashId))
            ).map { it.envId }.toSet()
        }
        val envRecordList = envDao.list(
            dslContext = dslContext,
            projectId = projectId,
            envName = envName,
            envTypeList = listOf(EnvType.CREATE.name),
            nodeSource = nodeSource,
            noEnvTypeList = null,
            envIds = envIds
        )

        val result = mutableListOf<EnvWithPermission>()
        // 预置环境与普通环境的节点数量都按 VIEW 口径统计，惰性计算保证一次请求最多算一遍，用不到时不算
        val viewNodes by lazy { listCreateNodeByPermission(userId, projectId, AuthPermission.VIEW) }
        // 按 OS 聚合的数字分身预置环境：不限类型或筛选数字分身时展示，仍仅管理员可见，并按环境名称过滤。
        if ((nodeSource == null || nodeSource == CreateEnvType.IEG_IMATE) &&
            authProjectApi.checkProjectManager(userId, pipelineAuthServiceCode, projectId)
        ) {
            // 展示数量只统计当前用户有 VIEW 权限的节点，与普通创作环境的数量口径一致
            val createNodes = thirdPartyAgentDao.fetchCreateAgent(
                dslContext = dslContext,
                projectId = projectId,
                os = null,
                sources = CreateEnvType.IEG_IMATE.toAgentSources()
            ).filter { it.nodeId in viewNodes }
            AllCreateNodeEnv.list().filter {
                envName.isNullOrBlank() || it.name.contains(envName, ignoreCase = true)
            }.forEach { ace ->
                result.add(
                    EnvWithPermission(
                        envHashId = ace.hashId,
                        name = ace.name,
                        envType = EnvType.CREATE,
                        envNodeType = EnvNodeType.NODE,
                        os = ace.os,
                        nodeCount = createNodes.filter { it.os == ace.os.name }.size,
                        userId = userId, now = LocalDateTime.now().timestamp()
                    )
                )
            }
        }

        if (envRecordList.isEmpty()) {
            return result
        }

        val permissionMap = environmentPermissionService.listEnvByPermissions(
            userId,
            projectId,
            setOf(AuthPermission.LIST, AuthPermission.EDIT, AuthPermission.DELETE, AuthPermission.USE)
        )
        val canListEnvIds = if (permissionMap.containsKey(AuthPermission.LIST)) {
            permissionMap[AuthPermission.LIST]?.map { HashUtil.decodeIdToLong(it) } ?: emptyList()
        } else {
            emptyList()
        }

        val canEditEnvIds = if (permissionMap.containsKey(AuthPermission.EDIT)) {
            permissionMap[AuthPermission.EDIT]?.map { HashUtil.decodeIdToLong(it) } ?: emptyList()
        } else {
            emptyList()
        }

        val canDeleteEnvIds = if (permissionMap.containsKey(AuthPermission.DELETE)) {
            permissionMap[AuthPermission.DELETE]?.map { HashUtil.decodeIdToLong(it) } ?: emptyList()
        } else {
            emptyList()
        }

        val canUseEnvIds = if (permissionMap.containsKey(AuthPermission.USE)) {
            permissionMap[AuthPermission.USE]?.map { HashUtil.decodeIdToLong(it) } ?: emptyList()
        } else {
            emptyList()
        }
        val canListEnv = envRecordList.filter { canListEnvIds.contains(it.envId) }
        // 用于兼容rbac和其他版本权限，rbac只会展示出用户有列表权限的环境。而其
        // 他权限版本，则只要用户具有某个环境的列表权限，就会把该项目下所有的环境都返回
        val envListResult = if (canListEnv.isEmpty()) {
            return result
        } else {
            environmentPermissionService.getEnvListResult(
                canListEnv = canListEnv,
                envRecordList = envRecordList
            )
        }
        val tagEnvs = envRecordList.filter { it.envNodeType == EnvNodeType.TAG.name }
        val tagNodeCount = envTagService.getCreateTagNodeCount(projectId, tagEnvs, viewNodes)
        val nodeCountMap = mutableMapOf<Long, Int>()
        envNodeDao.list(
            dslContext = dslContext,
            projectId = projectId,
            envIds = envRecordList.filter { it.envNodeType == EnvNodeType.NODE.name }.map { it.envId }.toList()
        ).filter { it.nodeId in viewNodes }.forEach {
            val old = nodeCountMap[it.envId] ?: 0
            nodeCountMap[it.envId] = old + 1
        }
        val resEnvList = envListResult.map {
            it.toEnvWithPermission(
                nodeCount = if (it.envNodeType == EnvNodeType.TAG.name) {
                    tagNodeCount[it.envId] ?: 0
                } else {
                    nodeCountMap[it.envId] ?: 0
                },
                canEdit = canEditEnvIds.contains(it.envId),
                canDelete = canDeleteEnvIds.contains(it.envId),
                canUse = canUseEnvIds.contains(it.envId)
            )
        }
        result.addAll(resEnvList)
        return result
    }

    override fun listUsableServerEnvs(userId: String, projectId: String): List<EnvWithPermission> {
        val envRecordList = envDao.listServerEnv(dslContext, projectId)
        if (envRecordList.isEmpty()) {
            return listOf()
        }

        val canUseEnvIds = environmentPermissionService.listEnvByPermission(userId, projectId, AuthPermission.USE)

        val validRecordList = envRecordList.filter { canUseEnvIds.contains(it.envId) }
        if (validRecordList.isEmpty()) {
            return listOf()
        }

        val tagNodeCount = envTagService.batchEnvTagNodeCount(
            envIds = envRecordList.filter { it.envNodeType == EnvNodeType.TAG.name }.map { it.envId }.toSet(),
            projectId = projectId,
            nodeType = setOf(NodeType.CMDB.name)
        )
        val nodeCountMap = envNodeDao.batchCount(
            dslContext = dslContext,
            projectId = projectId,
            envIds = envRecordList.filter { it.envNodeType == EnvNodeType.NODE.name }.map { it.envId }.toList()
        ).associateBy({ it.value1() }, { it.value2() })
        return validRecordList.map {
            it.toEnvWithPermission(
                nodeCount = if (it.envNodeType == EnvNodeType.TAG.name) {
                    tagNodeCount[it.envId] ?: 0
                } else {
                    nodeCountMap[it.envId] ?: 0
                }
            )
        }
    }

    override fun listEnvironmentByType(userId: String, projectId: String, envType: EnvType): List<EnvWithNodeCount> {
        val envRecordList = envDao.listByType(dslContext, projectId, envType)
        if (envRecordList.isEmpty()) {
            return emptyList()
        }

        val canListEnvIds = environmentPermissionService.listEnvByPermission(userId, projectId, AuthPermission.LIST)
        val validRecordList = envRecordList.filter { canListEnvIds.contains(it.envId) }.map {
            EnvWithNode(
                envId = it.envId, envName = it.envName, sharedProjectId = null, sharedUserId = null
            )
        }.plus(
            envShareProjectDao.listByShare(
                dslContext = dslContext,
                envName = null,
                sharedProjectId = projectId
            ).map {
                EnvWithNode(
                    envId = it.envId,
                    envName = it.envName,
                    sharedProjectId = it.mainProjectId,
                    sharedUserId = it.creator
                )
            }
        )
        if (validRecordList.isEmpty()) {
            return emptyList()
        }

        return validRecordList.map {
            val nodeIds = fetchEnvNodes(projectId, listOf(it.envId), userId).map { node ->
                node.nodeId
            }.toSet()

            val normalNodeCount = if (nodeIds.isEmpty()) {
                0
            } else {
                nodeDao.countNodeByStatus(dslContext, projectId, nodeIds, NodeStatus.NORMAL)
            }

            val abnormalNodeCount = if (nodeIds.isEmpty()) {
                0
            } else {
                nodeIds.size - normalNodeCount
            }

            EnvWithNodeCount(
                projectId = projectId,
                envHashId = HashUtil.encodeLongId(it.envId),
                name = it.envName,
                normalNodeCount = normalNodeCount,
                abnormalNodeCount = abnormalNodeCount,
                sharedProjectId = it.sharedProjectId,
                sharedUserId = it.sharedUserId
            )
        }
    }

    override fun listBuildEnvs(userId: String, projectId: String, os: OS): List<EnvWithNodeCount> {
        val envRecordList = envDao.listByType(dslContext, projectId, EnvType.BUILD)

        val canListEnvIds = environmentPermissionService.listEnvByPermission(userId, projectId, AuthPermission.LIST)
        val validRecordList = envRecordList.filter { canListEnvIds.contains(it.envId) }.map {
            EnvWithNode(
                envId = it.envId, envName = it.envName, sharedProjectId = null, sharedUserId = null
            )
        }.plus(
            envShareProjectDao.listByShare(
                dslContext = dslContext,
                envName = null,
                sharedProjectId = projectId
            ).map {
                EnvWithNode(
                    envId = it.envId,
                    envName = it.envName,
                    sharedProjectId = it.mainProjectId,
                    sharedUserId = it.creator
                )
            }
        )

        if (validRecordList.isEmpty()) {
            return emptyList()
        }

        return validRecordList.map {
            val nodeProjectId = it.sharedProjectId ?: projectId
            val nodeIds = fetchEnvNodes(nodeProjectId, listOf(it.envId), userId).map { node -> node.nodeId }.toSet()

            val normalNodeCount = if (nodeIds.isEmpty()) {
                0
            } else {
                thirdPartyAgentDao.countAgentByStatusAndOS(
                    dslContext = dslContext,
                    projectId = nodeProjectId,
                    nodeIds = nodeIds,
                    status = AgentStatus.IMPORT_OK,
                    os = os,
                    agentType = AgentType.BUILD
                )
            }

            val abnormalNodeCount = if (nodeIds.isEmpty()) {
                0
            } else {
                thirdPartyAgentDao.countAgentByStatusAndOS(
                    dslContext = dslContext,
                    projectId = nodeProjectId,
                    nodeIds = nodeIds,
                    status = AgentStatus.IMPORT_EXCEPTION,
                    os = os,
                    agentType = AgentType.BUILD
                )
            }

            EnvWithNodeCount(
                projectId = projectId,
                envHashId = HashUtil.encodeLongId(it.envId),
                name = it.envName,
                normalNodeCount = normalNodeCount,
                abnormalNodeCount = abnormalNodeCount,
                sharedProjectId = it.sharedProjectId,
                sharedUserId = it.sharedUserId
            )
        }
    }

    @ActionAuditRecord(
        actionId = ActionId.ENVIRONMENT_VIEW,
        instance = AuditInstanceRecord(
            resourceType = ResourceTypeId.ENVIRONMENT
        ),
        attributes = [AuditAttribute(name = ActionAuditContent.PROJECT_CODE_TEMPLATE, value = "#projectId")],
        scopeId = "#projectId",
        content = ActionAuditContent.ENVIRONMENT_VIEW_CONTENT
    )
    override fun getEnvironment(
        userId: String,
        projectId: String,
        envHashId: String,
        checkPermission: Boolean
    ): EnvWithPermission {
        // 创作流特供
        if (AllCreateNodeEnv.hasHashId(envHashId)) {
            if (!authProjectApi.checkProjectManager(userId, pipelineAuthServiceCode, projectId)) {
                throw ErrorCodeException(
                    errorCode = ERROR_ENV_NO_VIEW_PERMISSSION,
                    params = arrayOf(envHashId)
                )
            }
            return EnvWithPermission(
                envHashId = envHashId,
                name = AllCreateNodeEnv.hashIdToName(envHashId) ?: "",
                desc = AllCreateNodeEnv.hashIdToName(envHashId) ?: "",
                envType = EnvType.CREATE.name, // 兼容性代码
                envNodeType = EnvNodeType.NODE.name,
                os = AllCreateNodeEnv.list().firstOrNull { it.hashId == envHashId }?.os,
                nodeCount = null,
                tags = null,
                envVars = null,
                createdUser = "",
                createdTime = 0,
                updatedUser = "",
                updatedTime = 0,
                canEdit = false,
                canDelete = false,
                canUse = null,
                projectName = client.get(ServiceProjectResource::class).get(projectId).data?.projectName
            )
        }
        val envId = HashUtil.decodeIdToLong(envHashId)
        if (checkPermission && !environmentPermissionService.checkEnvPermission(
                userId = userId,
                projectId = projectId,
                envId = envId,
                permission = AuthPermission.VIEW
            )
        ) {
            throw PermissionForbiddenException(
                message = I18nUtil.getCodeLanMessage(ERROR_ENV_NO_VIEW_PERMISSSION)
            )
        }
        val env = envDao.get(dslContext, projectId, envId)
        ActionAuditContext.current()
            .setInstanceId(envId.toString())
            .setInstanceName(env.envName)
        val tags = envTagDao.fetchEnvTag(dslContext, projectId, envId)
        return env.toEnvWithPermission(
            tags = tags,
            canEdit = environmentPermissionService.checkEnvPermission(userId, projectId, envId, AuthPermission.EDIT),
            canDelete = environmentPermissionService.checkEnvPermission(
                userId,
                projectId,
                envId,
                AuthPermission.DELETE
            ),
            projectName = client.get(ServiceProjectResource::class).get(env.projectId).data?.projectName
        )
    }

    override fun getEnvEnvVar(
        userId: String,
        projectId: String,
        envHashId: String,
        envName: String?,
        envValue: String?,
        secure: Boolean?,
        lastUpdateUser: String?,
        checkPermission: Boolean
    ): List<EnvVar> {
        val envId = HashUtil.decodeIdToLong(envHashId)
        if (checkPermission && !environmentPermissionService.checkEnvPermission(
                userId = userId,
                projectId = projectId,
                envId = envId,
                permission = AuthPermission.VIEW
            )
        ) {
            throw PermissionForbiddenException(
                message = I18nUtil.getCodeLanMessage(ERROR_ENV_NO_VIEW_PERMISSSION)
            )
        }
        val env = envDao.get(dslContext, projectId, envId)
        ActionAuditContext.current()
            .setInstanceId(envId.toString())
            .setInstanceName(env.envName)
        val envs: List<EnvVar> = if (env.envVars.isNullOrBlank()) {
            listOf()
        } else {
            JsonUtil.to(env.envVars, object : TypeReference<List<EnvVar>>() {})
        }
        return envs.filter { envName.isNullOrBlank() || it.name == envName }
            .filter { envValue.isNullOrBlank() || it.value == envValue }
            .filter { secure == null || it.secure == secure }
            .filter { lastUpdateUser.isNullOrBlank() || it.lastUpdateUser == lastUpdateUser }
            .sortedByDescending { it.lastUpdateTime }
    }

    override fun listRawEnvByHashIds(
        userId: String,
        projectId: String,
        envHashIds: List<String>
    ): List<EnvWithPermission> {
        val envRecords =
            envDao.listServerEnvByIds(dslContext, projectId, envHashIds.map { HashUtil.decodeIdToLong(it) })
        return format(envRecords)
    }

    override fun listRawEnvByHashIdsAllType(envHashIds: List<String>): List<EnvWithPermission> {
        val envRecords =
            envDao.listServerEnvByIdsAllType(dslContext, envHashIds.map { HashUtil.decodeIdToLong(it) })
        return format(envRecords)
    }

    override fun listRawEnvByEnvNames(
        userId: String,
        projectId: String,
        envNames: List<String>
    ): List<EnvWithPermission> {
        val envRecords = envDao.listServerEnvByEnvNames(dslContext, projectId, envNames)
        val canUseEnvIds = environmentPermissionService.listEnvByPermission(userId, projectId, AuthPermission.USE)

        return envRecords.map { it.toEnvWithPermission(canUse = canUseEnvIds.contains(it.envId)) }
    }

    @ActionAuditRecord(
        actionId = ActionId.ENVIRONMENT_DELETE,
        instance = AuditInstanceRecord(
            resourceType = ResourceTypeId.ENVIRONMENT
        ),
        attributes = [AuditAttribute(name = ActionAuditContent.PROJECT_CODE_TEMPLATE, value = "#projectId")],
        scopeId = "#projectId",
        content = ActionAuditContent.ENVIRONMENT_DELETE_CONTENT
    )
    override fun deleteEnvironment(userId: String, projectId: String, envHashId: String) {
        val envId = HashUtil.decodeIdToLong(envHashId)
        val envInfo = envDao.getOrNull(dslContext, projectId, envId) ?: return
        if (!environmentPermissionService.checkEnvPermission(userId, projectId, envId, AuthPermission.DELETE)) {
            throw PermissionForbiddenException(
                message = I18nUtil.getCodeLanMessage(ERROR_ENV_NO_DEL_PERMISSSION)
            )
        }
        ActionAuditContext.current()
            .setInstanceId(envId.toString())
            .setInstanceName(envInfo.envName)
        dslContext.transaction { configuration ->
            val context = DSL.using(configuration)
            envDao.deleteEnv(context, envId)
            dockerConfigDao.deleteEnvConfig(context, projectId, envId)
            environmentPermissionService.deleteEnv(projectId, envId)
            // 删除环境时需要同时删除EnvTag,EnvNode和EnvShareProject相关数据
            envTagDao.deleteByEnvId(dslContext, envId)
            envNodeDao.deleteByEnvId(context, envId)
            envShareProjectDao.deleteByEnvId(context, envId)
        }
    }

    override fun listRawServerNodeByEnvHashIds(
        userId: String,
        projectId: String,
        envHashIds: List<String>
    ): Map<String, List<NodeBaseInfo>> {
        val envIds = envHashIds.map { HashUtil.decodeIdToLong(it) }
        val envNodes = fetchEnvNodes(projectId, envIds, userId)
        val nodeRecords = nodeDao.listServerNodesByIds(dslContext, projectId, envNodes.map { it.nodeId })
        val nodeBaseInfos = nodeRecords.map { NodeStringIdUtils.getNodeBaseInfo(it) }
        val hashIdToNodeBaseInfoMap = nodeBaseInfos.associateBy { it.nodeHashId }

        val resultMap = mutableMapOf<String, MutableList<NodeBaseInfo>>()
        envHashIds.forEach {
            resultMap[it] = mutableListOf()
        }
        envNodes.forEach {
            val envHashId = HashUtil.encodeLongId(it.envId)
            val nodeHashId = HashUtil.encodeLongId(it.nodeId)
            if (hashIdToNodeBaseInfoMap.containsKey(nodeHashId)) {
                resultMap[envHashId]!!.add(hashIdToNodeBaseInfoMap[nodeHashId]!!)
            }
        }
        return resultMap
    }

    fun thirdPartyEnv2Nodes(
        userId: String,
        projectId: String,
        envHashId: String
    ): List<NodeWithPermission> {
        val envId = HashUtil.decodeIdToLong(envHashId)
        if (!environmentPermissionService.checkEnvPermission(userId, projectId, envId, AuthPermission.VIEW)) {
            throw PermissionForbiddenException(
                message = I18nUtil.getCodeLanMessage(ERROR_ENV_NO_VIEW_PERMISSSION)
            )
        }
        val envNodes = fetchEnvNodes(projectId, listOf(envId), userId)
        val nodes = nodeDao.listThirdpartyNodes(dslContext, projectId, envNodes.map { it.nodeId })
        return nodeService.formatNodeWithPermissions(userId, projectId, nodes, envId = envId)
    }

    override fun listAllEnvNodes(userId: String, projectId: String, envHashIds: List<String>): List<NodeBaseInfo> {
        val envIds = envHashIds.map { HashUtil.decodeIdToLong(it) }
        val canViewEnvIdList = environmentPermissionService.listEnvByViewPermission(userId, projectId)
        val invalidEnvIds = envIds.filterNot { canViewEnvIdList.contains(it) }
        if (invalidEnvIds.isNotEmpty()) {
            throw ErrorCodeException(
                errorCode = ERROR_ENV_NO_VIEW_PERMISSSION,
                params = arrayOf(invalidEnvIds.joinToString(","))
            )
        }
        val nodeIdMaps = fetchEnvNodes(projectId, envIds, userId).associate { it.nodeId to it.enableNode }
        val nodeList = nodeDao.listByIds(dslContext, projectId, nodeIdMaps.keys)
        if (nodeList.isEmpty()) {
            return emptyList()
        }
        val thirdPartyAgentMap =
            thirdPartyAgentDao.getAgentsByNodeIds(dslContext, nodeIdMaps.keys, projectId).associateBy { it.nodeId }
        return nodeList.map {
            val thirdPartyAgent = thirdPartyAgentMap[it.nodeId]
            val gatewayShowName = thirdPartyAgent?.gateway?.let { gw ->
                slaveGatewayService.getShowName(gw)
            } ?: ""
            val nodeType = I18nUtil.getCodeLanMessage("ENV_NODE_TYPE_${it.nodeType}")
            val nodeStatus = I18nUtil.getCodeLanMessage("envNodeStatus.${it.nodeStatus}")
            val nodeStringId = NodeStringIdUtils.getNodeStringId(it)
            NodeBaseInfo(
                nodeHashId = HashUtil.encodeLongId(it.nodeId),
                nodeId = nodeStringId,
                name = it.nodeName,
                ip = it.nodeIp,
                nodeStatus = nodeStatus,
                agentStatus = getAgentStatus(it),
                nodeType = nodeType,
                osName = it.osName,
                createdUser = it.createdUser,
                operator = it.operator,
                bakOperator = it.bakOperator,
                gateway = gatewayShowName,
                displayName = NodeStringIdUtils.getRefineDisplayName(nodeStringId, it.displayName),
                envEnableNode = nodeIdMaps[it.nodeId] ?: true,
                agentHashId = if (thirdPartyAgent == null) {
                    null
                } else {
                    HashUtil.encodeLongId(thirdPartyAgent.id)
                },
                agentId = thirdPartyAgent?.id,
                createWorkspaceId = thirdPartyAgent?.createWorkspaceName,
                agentVersion = it.agentVersion
            )
        }
    }

    override fun listAllEnvNodesNew(
        userId: String,
        projectId: String,
        page: Int?,
        pageSize: Int?,
        envHashIds: List<String>?,
        envName: String?,
        nodeIp: String?,
        displayName: String?,
        createdUser: String?,
        nodeStatus: NodeStatus?
    ): Page<NodeBaseInfo> {
        val envIds = envHashIds?.map { AllCreateNodeEnv.hashIdToId(it.trim())!! } ?: if (envName != null) {
            if (AllCreateNodeEnv.hasName(envName)) {
                listOf(AllCreateNodeEnv.nameToId(envName)!!)
            } else {
                envDao.getByEnvName(dslContext, projectId, envName)?.envId?.let { listOf(it) } ?: emptyList()
            }
        } else {
            emptyList()
        }
        checkEnvNodesViewPermission(userId, projectId, envIds)
        val nodeIdMaps = fetchEnvNodes(projectId, envIds, userId).associate { it.nodeId to it.enableNode }
        val nodeList = if (-1 != page) {
            val sqlLimit = PageUtil.convertPageSizeToSQLLimit(page ?: 1, pageSize ?: 20)
            nodeDao.listNodesByIdListWithPageLimit(
                dslContext = dslContext,
                projectId = projectId,
                nodeIp = nodeIp,
                displayName = displayName,
                createdUser = createdUser,
                nodeStatus = nodeStatus,
                limit = sqlLimit.limit,
                offset = sqlLimit.offset,
                nodeIds = nodeIdMaps.keys
            )
        } else {
            nodeDao.listByIds(
                dslContext = dslContext,
                projectId = projectId,
                nodeIds = nodeIdMaps.keys,
                nodeIp = nodeIp,
                displayName = displayName,
                createdUser = createdUser,
                nodeStatus = nodeStatus
            )
        }
        if (nodeList.isEmpty()) {
            return Page(0, 0, 0, emptyList())
        }
        val nodeRecList = toEnvNodeBaseInfos(
            projectId = projectId,
            nodeList = nodeList,
            nodeIdMaps = nodeIdMaps,
            includeRuntime = page != -1
        )
        val count = nodeDao.countByNodeIdList(dslContext, projectId, nodeIdMaps.keys).toLong()
        return Page(
            page = page ?: 1,
            pageSize = pageSize ?: 20,
            count = count,
            records = nodeRecList
        )
    }

    /**
     * 分页查询单个环境下的节点，envHashId 与 envName 二选一，同时传入时以 envHashId 为准。
     * 创作流节点按 nodePermission 过滤：展示传 VIEW，使用传 USE；环境本身要求 VIEW 权限，预置环境要求项目管理员。
     * 总数与筛选条件一致，节点权限过滤发生在分页之前。
     */
    fun listEnvNodes(
        userId: String,
        projectId: String,
        envHashId: String?,
        envName: String?,
        nodeIp: String?,
        displayName: String?,
        createdUser: String?,
        nodeStatus: NodeStatus?,
        page: Int?,
        pageSize: Int?,
        nodePermission: AuthPermission,
        agentVersion: String? = null,
        osName: String? = null,
        keywords: String? = null,
        lastModifiedUser: String? = null,
        parallelTaskCount: String? = null,
        dockerParallelTaskCount: String? = null,
        ncpus: Int? = null,
        memTotal: String? = null,
        sortType: String? = null,
        collation: String? = null
    ): Page<NodeBaseInfo> {
        val resolvedEnv = resolveSingleEnv(projectId, envHashId, envName)
        val envId = resolvedEnv.id
        val canView = if (AllCreateNodeEnv.hasId(envId)) {
            authProjectApi.checkProjectManager(userId, pipelineAuthServiceCode, projectId)
        } else {
            environmentPermissionService.checkEnvPermission(userId, projectId, envId, AuthPermission.VIEW)
        }
        if (!canView) {
            throw ErrorCodeException(
                errorCode = ERROR_ENV_NO_VIEW_PERMISSSION,
                params = arrayOf(envHashId ?: envName ?: "")
            )
        }
        val realPage = page ?: 1
        val realPageSize = pageSize ?: 20
        // 复用解析时已查询的环境记录；预置环境已通过上方管理员校验，无需再次鉴权。
        val envNodes = resolvedEnv.record?.let {
            fetchNormalEnvNodes(userId, projectId, listOf(it), nodePermission)
        } ?: fetchAuthorizedCreateEnvNodes(
            userId, projectId, AllCreateNodeEnv.list().filter { it.id == envId }, nodePermission
        )
        val nodeIdMaps = envNodes.associate { it.nodeId to it.enableNode }
        if (nodeIdMaps.isEmpty()) {
            return Page(realPage, realPageSize, 0, emptyList())
        }
        val parallelFilter = parallelTaskCount?.trim()?.takeIf { it.isNotEmpty() }
        val dockerParallelFilter = dockerParallelTaskCount?.trim()?.takeIf { it.isNotEmpty() }
        val memTotalFilter = memTotal?.trim()?.takeIf { it.isNotEmpty() }
        val sqlSortType = sortType?.trim()?.takeIf { it.isNotEmpty() }
        val hasExtendedQuery = !keywords.isNullOrBlank() ||
            !lastModifiedUser.isNullOrBlank() ||
            !agentVersion.isNullOrBlank() ||
            !osName.isNullOrBlank() ||
            parallelFilter != null ||
            dockerParallelFilter != null ||
            ncpus != null ||
            memTotalFilter != null ||
            sqlSortType != null ||
            nodeIp?.contains(",") == true
        val sqlLimit = if (page == -1) null else PageUtil.convertPageSizeToSQLLimit(realPage, realPageSize)
        // 全量查询或首屏不足一页时，返回条数就是过滤后的总数。后续空页仍需查询总数。
        fun knownTotal(size: Int): Long? =
            if (sqlLimit == null || (sqlLimit.offset == 0 && size < sqlLimit.limit)) size.toLong() else null

        val (nodeList, count) = if (hasExtendedQuery) {
            val candidateIds = nodeIdMaps.keys.toList()
            val list = nodeDao.listNodesWithPageLimitAndSearchCondition(
                dslContext = dslContext,
                projectId = projectId,
                limit = sqlLimit?.limit,
                offset = sqlLimit?.offset,
                nodeIp = nodeIp,
                displayName = displayName,
                createdUser = createdUser,
                lastModifiedUser = lastModifiedUser,
                keywords = keywords,
                nodeType = null,
                nodeStatus = nodeStatus,
                agentVersion = agentVersion,
                osName = osName,
                latestBuildPipelineId = null,
                latestBuildTimeStart = null,
                latestBuildTimeEnd = null,
                sortType = sqlSortType,
                collation = collation,
                tagValueIds = null,
                nodeIds = candidateIds,
                parallelTaskCount = parallelFilter,
                dockerParallelTaskCount = dockerParallelFilter,
                ncpus = ncpus,
                memTotal = memTotalFilter,
                includeAllNodeTypes = true,
                defaultOrderByNodeIdDesc = true
            )
            val total = knownTotal(list.size) ?: nodeDao.countForAuthWithSearchCondition(
                dslContext = dslContext,
                projectId = projectId,
                nodeIp = nodeIp,
                displayName = displayName,
                createdUser = createdUser,
                lastModifiedUser = lastModifiedUser,
                keywords = keywords,
                nodeType = null,
                nodeStatus = nodeStatus,
                agentVersion = agentVersion,
                osName = osName,
                latestBuildPipelineId = null,
                latestBuildTimeStart = null,
                latestBuildTimeEnd = null,
                sortType = sqlSortType,
                collation = collation,
                tagValueIds = null,
                nodeIds = candidateIds,
                parallelTaskCount = parallelFilter,
                dockerParallelTaskCount = dockerParallelFilter,
                ncpus = ncpus,
                memTotal = memTotalFilter,
                includeAllNodeTypes = true
            ).toLong()
            list to total
        } else {
            val list = if (sqlLimit == null) {
                nodeDao.listByIds(
                    dslContext = dslContext,
                    projectId = projectId,
                    nodeIds = nodeIdMaps.keys,
                    nodeIp = nodeIp,
                    displayName = displayName,
                    createdUser = createdUser,
                    nodeStatus = nodeStatus
                )
            } else {
                nodeDao.listNodesByIdListWithPageLimit(
                    dslContext = dslContext,
                    projectId = projectId,
                    nodeIp = nodeIp,
                    displayName = displayName,
                    createdUser = createdUser,
                    nodeStatus = nodeStatus,
                    limit = sqlLimit.limit,
                    offset = sqlLimit.offset,
                    nodeIds = nodeIdMaps.keys
                )
            }
            val total = knownTotal(list.size) ?: nodeDao.countNodesByIdList(
                dslContext = dslContext,
                projectId = projectId,
                nodeIds = nodeIdMaps.keys,
                nodeIp = nodeIp,
                displayName = displayName,
                createdUser = createdUser,
                nodeStatus = nodeStatus
            )
            list to total
        }
        return Page(
            page = realPage,
            pageSize = realPageSize,
            count = count,
            records = toEnvNodeBaseInfos(
                projectId = projectId,
                nodeList = nodeList,
                nodeIdMaps = nodeIdMaps,
                includeRuntime = page != -1
            )
        )
    }

    /** 解析单个环境并保留查询结果供成员查询复用；优先 envHashId，其次 envName。 */
    private fun resolveSingleEnv(projectId: String, envHashId: String?, envName: String?): ResolvedEnv {
        val hashId = envHashId?.trim()?.takeIf { it.isNotEmpty() }
        if (hashId != null) {
            if (AllCreateNodeEnv.hasHashId(hashId)) {
                return ResolvedEnv(AllCreateNodeEnv.hashIdToId(hashId)!!, null)
            }
            val envId = HashUtil.decodeIdToLong(hashId)
            val record = envDao.getOrNull(dslContext, projectId, envId)
                ?: throw ErrorCodeException(errorCode = ERROR_ENV_NOT_EXISTS, params = arrayOf(hashId))
            return ResolvedEnv(envId, record)
        }
        val name = envName?.takeIf { it.isNotBlank() } ?: throw ErrorCodeException(errorCode = ERROR_ENV_ID_NULL)
        AllCreateNodeEnv.nameToId(name)?.let { return ResolvedEnv(it, null) }
        val record = envDao.getByEnvName(dslContext, projectId, name)
            ?: throw ErrorCodeException(errorCode = ERROR_ENV_NOT_EXISTS, params = arrayOf(name))
        return ResolvedEnv(record.envId, record)
    }

    /** 预置环境仅有固定 ID，record 为空；真实环境必须携带已查询的记录。 */
    private data class ResolvedEnv(val id: Long, val record: TEnvRecord?)

    /** 节点记录转换为环境节点列表项，Agent 信息与运行规格只按当前页节点查询。 */
    private fun toEnvNodeBaseInfos(
        projectId: String,
        nodeList: List<TNodeRecord>,
        nodeIdMaps: Map<Long, Boolean>,
        includeRuntime: Boolean = false
    ): List<NodeBaseInfo> {
        if (nodeList.isEmpty()) {
            return emptyList()
        }
        val thirdPartyAgentMap = thirdPartyAgentDao.loadLatestAgentsByNode(
            dslContext, projectId, nodeList.map { it.nodeId }
        )
        val runtimeMap = if (includeRuntime && nodeAgentRuntimeService != null) {
            nodeAgentRuntimeService.load(
                projectId = projectId,
                nodeRecords = nodeList,
                preloadedAgents = thirdPartyAgentMap
            )
        } else {
            emptyMap()
        }
        return nodeList.map {
            val thirdPartyAgent = thirdPartyAgentMap[it.nodeId]
            val gatewayShowName = thirdPartyAgent?.gateway?.let { gw ->
                slaveGatewayService.getShowName(gw)
            } ?: ""
            val nodeType = I18nUtil.getCodeLanMessage("ENV_NODE_TYPE_${it.nodeType}")
            val nodeStringId = NodeStringIdUtils.getNodeStringId(it)
            val baseInfo = NodeBaseInfo(
                nodeHashId = HashUtil.encodeLongId(it.nodeId),
                nodeId = nodeStringId,
                name = it.nodeName,
                ip = it.nodeIp,
                nodeStatus = it.nodeStatus,
                agentStatus = getAgentStatus(it),
                nodeType = nodeType,
                osName = it.osName,
                createdUser = it.createdUser,
                operator = it.operator,
                bakOperator = it.bakOperator,
                gateway = gatewayShowName,
                displayName = NodeStringIdUtils.getRefineDisplayName(nodeStringId, it.displayName),
                envEnableNode = nodeIdMaps[it.nodeId] ?: true,
                size = it.size,
                agentHashId = thirdPartyAgent?.let { agent -> HashUtil.encodeLongId(agent.id) },
                agentId = thirdPartyAgent?.id,
                lastModifyTime = it.lastModifyTime?.timestamp(),
                createWorkspaceId = thirdPartyAgent?.createWorkspaceName,
                agentVersion = it.agentVersion
            )
            val runtime = runtimeMap[it.nodeId]
            if (runtime != null && nodeAgentRuntimeService != null) {
                nodeAgentRuntimeService.fillRuntime(baseInfo, runtime)
            } else {
                baseInfo
            }
        }
    }

    /**
     * 取环境下可执行构建的一台构建机，供「只需要一台」的场景使用。
     *
     * 判定口径与 [listAllEnvNodesNew] 的全量结果一致：同一套查看权限校验、同一份 [fetchEnvNodes] 节点，
     * 只认节点表里还在的记录，按 NODE_ID 倒序取第一台装了构建机的节点。
     * 按这个顺序逐页找，找到即返回。创作流环境的节点本身就有构建机，第一页就能命中，
     * 不会把环境下的全部构建机再查出来。
     */
    override fun fetchEnvFirstAgentHashId(userId: String, projectId: String, envHashId: String): String? {
        val envId = AllCreateNodeEnv.hashIdToId(envHashId.trim())
            ?: throw ErrorCodeException(errorCode = ERROR_ENV_NOT_EXISTS, params = arrayOf(envHashId))
        val envIds = listOf(envId)
        checkEnvNodesViewPermission(userId, projectId, envIds)
        val nodeIds = fetchEnvNodes(projectId, envIds, userId).map { it.nodeId }.distinct()
        if (nodeIds.isEmpty()) {
            return null
        }
        var offset = 0
        while (true) {
            val nodes = nodeDao.listNodesByIdListWithPageLimit(
                dslContext = dslContext,
                projectId = projectId,
                nodeIp = null,
                displayName = null,
                createdUser = null,
                nodeStatus = null,
                limit = FIRST_AGENT_SCAN_PAGE_SIZE,
                offset = offset,
                nodeIds = nodeIds
            )
            if (nodes.isEmpty()) {
                return null
            }
            val agentByNode = thirdPartyAgentDao.getAgentsByNodeIds(
                dslContext, nodes.map { it.nodeId }, projectId
            ).associateBy { it.nodeId }
            nodes.firstNotNullOfOrNull { agentByNode[it.nodeId] }?.let {
                return HashUtil.encodeLongId(it.id)
            }
            if (nodes.size < FIRST_AGENT_SCAN_PAGE_SIZE) {
                return null
            }
            offset += nodes.size
        }
    }

    /** 环境节点查询的统一准入：环境要存在、要有查看权限，预置「全部创作节点」环境还要求项目管理员。 */
    private fun checkEnvNodesViewPermission(userId: String, projectId: String, envIds: List<Long>) {
        // 先校验环境是否存在
        val existEnvIds = envDao.list(
            dslContext = dslContext,
            projectId = projectId,
            envName = null,
            envTypeList = null,
            noEnvTypeList = null,
            envIds = envIds.filter { !AllCreateNodeEnv.hasId(it) }
        ).map { it.envId }
        val notExistEnvs = envIds.filterNot { existEnvIds.contains(it) }.toMutableList()
        notExistEnvs.removeAll(AllCreateNodeEnv.idList())
        if (notExistEnvs.isNotEmpty()) {
            throw ErrorCodeException(
                errorCode = ERROR_ENV_NOT_EXISTS,
                params = arrayOf(notExistEnvs.joinToString(","))
            )
        }
        val canViewEnvIdList = environmentPermissionService.listEnvByViewPermission(userId, projectId)
        val invalidEnvIds = envIds.filterNot { canViewEnvIdList.contains(it) }.toMutableList()
        // 去掉内置环境
        invalidEnvIds.removeAll(AllCreateNodeEnv.idList())
        if (invalidEnvIds.isNotEmpty()) {
            throw ErrorCodeException(
                errorCode = ERROR_ENV_NO_VIEW_PERMISSSION,
                params = arrayOf(invalidEnvIds.joinToString(","))
            )
        }
        // 校验全部创作节点环境
        val builtinEnvIds = envIds.filter { AllCreateNodeEnv.hasId(it) }
        if (builtinEnvIds.isNotEmpty() && !authProjectApi.checkProjectManager(
                userId,
                pipelineAuthServiceCode,
                projectId
            )
        ) {
            throw ErrorCodeException(
                errorCode = ERROR_ENV_NO_VIEW_PERMISSSION,
                params = arrayOf(builtinEnvIds.joinToString(","))
            )
        }
    }

    @ActionAuditRecord(
        actionId = ActionId.ENVIRONMENT_EDIT,
        instance = AuditInstanceRecord(
            resourceType = ResourceTypeId.ENVIRONMENT
        ),
        attributes = [AuditAttribute(name = ActionAuditContent.PROJECT_CODE_TEMPLATE, value = "#projectId")],
        scopeId = "#projectId",
        content = ActionAuditContent.ENVIRONMENT_EDIT_ADD_NODES_CONTENT
    )
    override fun addEnvNodes(
        userId: String,
        projectId: String,
        envHashId: String,
        nodeHashIds: List<String>,
        envOperateOrigin: EnvOperateOrigin
    ) {
        val envId = HashUtil.decodeIdToLong(envHashId)
        if (!environmentPermissionService.checkEnvPermission(userId, projectId, envId, AuthPermission.EDIT)) {
            throw PermissionForbiddenException(
                message = I18nUtil.getCodeLanMessage(ERROR_ENV_NO_EDIT_PERMISSSION)
            )
        }

        val nodeLongIds = nodeHashIds.map { HashUtil.decodeIdToLong(it) }
        // 检查 node 权限
        val canUseNodeIds = environmentPermissionService.listNodeByPermission(userId, projectId, AuthPermission.USE)
        val unauthorizedNodeIds = nodeLongIds.filterNot { canUseNodeIds.contains(it) }
        if (unauthorizedNodeIds.isNotEmpty()) {
            throw ErrorCodeException(
                errorCode = ERROR_NODE_NO_USE_PERMISSSION,
                params = arrayOf(unauthorizedNodeIds.joinToString(",") { HashUtil.encodeLongId(it) })
            )
        }

        val env = envDao.get(dslContext, projectId, envId)
        // 这里老接口要加个校验，静态节点修改不能改动动态环境
        if (env.envNodeType != EnvNodeType.NODE.name) {
            throw InvalidParamException("cant update tag env")
        }
        ActionAuditContext.current()
            .setInstanceId(envId.toString())
            .setInstanceName(env.envName)
            .addExtendData("addNodeIds", nodeLongIds.toString())

        // 检查 node 是否存在
        val existNodes = nodeDao.listByIds(dslContext, projectId, nodeLongIds)
        val existNodeIds = existNodes.map { it.nodeId }.toSet()
        val notExistNodeIds = nodeLongIds.filterNot { existNodeIds.contains(it) }
        if (notExistNodeIds.isNotEmpty()) {
            throw ErrorCodeException(
                errorCode = ERROR_NODE_NOT_EXISTS,
                params = arrayOf(notExistNodeIds.joinToString(",") { HashUtil.encodeLongId(it) })
            )
        }

        // 过滤已在环境中的节点
        val existEnvNodeIds = envNodeDao.list(dslContext, projectId, listOf(envId)).map { it.nodeId }
        val toAddNodeIds = nodeLongIds.subtract(existEnvNodeIds)

        // 验证节点类型
        val existNodesMap = existNodes.associateBy { it.nodeId }
        val serverNodeTypes = listOf(NodeType.CMDB.name)
        val buildNodeType = listOf(NodeType.DEVCLOUD.name, NodeType.THIRDPARTY.name)

        toAddNodeIds.forEach {
            if (env.envType == EnvType.BUILD.name && existNodesMap[it]?.nodeType in serverNodeTypes) {
                throw ErrorCodeException(
                    errorCode = ERROR_ENV_BUILD_CAN_NOT_ADD_SVR,
                    params = arrayOf(HashUtil.encodeLongId(it))
                )
            }
            if (env.envType != EnvType.BUILD.name && existNodesMap[it]?.nodeType in buildNodeType) {
                throw ErrorCodeException(
                    errorCode = ERROR_ENV_DEPLOY_CAN_NOT_ADD_AGENT,
                    params = arrayOf(HashUtil.encodeLongId(it))
                )
            }
        }

        envNodeDao.batchStoreEnvNode(dslContext, toAddNodeIds.toList(), envId, projectId, env.nodeSource)
    }

    @ActionAuditRecord(
        actionId = ActionId.ENVIRONMENT_EDIT,
        instance = AuditInstanceRecord(
            resourceType = ResourceTypeId.ENVIRONMENT
        ),
        attributes = [AuditAttribute(name = ActionAuditContent.PROJECT_CODE_TEMPLATE, value = "#projectId")],
        scopeId = "#projectId",
        content = ActionAuditContent.ENVIRONMENT_EDIT_ADD_NODES_CONTENT
    )
    fun addEnvNodesNew(
        userId: String,
        projectId: String,
        envHashId: String,
        data: EnvAddNodesData,
        envOperateOrigin: EnvOperateOrigin
    ) {
        val envId = HashUtil.decodeIdToLong(envHashId)
        if (!environmentPermissionService.checkEnvPermission(userId, projectId, envId, AuthPermission.EDIT)) {
            throw PermissionForbiddenException(
                message = I18nUtil.getCodeLanMessage(ERROR_ENV_NO_EDIT_PERMISSSION)
            )
        }

        val envRecord = envDao.get(dslContext, projectId, envId)

        // 添加标签
        val tags = data.tags
        if (tags != null) {
            envTagService.updateEnvTags(
                userId = userId,
                projectId = projectId,
                envHashId = envHashId,
                envRecord = envRecord,
                tags = tags,
                envOperateOrigin = envOperateOrigin
            )
            return
        }

        val nodeHashIds = data.nodeHashIds ?: return
        ActionAuditContext.current()
            .setInstanceId(envId.toString())
            .setInstanceName(envRecord.envName)
            .addExtendData("addNodeIds", nodeHashIds.toString())
        // 清空
        if (nodeHashIds.isEmpty()) {
            dslContext.transaction { config ->
                val ctx = DSL.using(config)
                // 类型转换需要清空之前类型的记录
                if (envRecord.envNodeType == EnvNodeType.TAG.name) {
                    envTagDao.deleteByEnvId(ctx, envId)
                    envDao.updateEnvNodeType(ctx, envId, EnvNodeType.NODE)
                    // 清空关联节点记录
                    envTagNodeEnableDao.delete(ctx, projectId, envId)
                }
                envNodeDao.deleteByEnvId(ctx, envId)
            }
            return
        }

        val nodeLongIds = nodeHashIds.map { HashUtil.decodeIdToLong(it) }
        // 检查 node 是否存在
        val existNodes = nodeDao.listByIds(dslContext, projectId, nodeLongIds)
        val existNodeIds = existNodes.map { it.nodeId }.toSet()
        val notExistNodeIds = nodeLongIds.filterNot { existNodeIds.contains(it) }
        if (notExistNodeIds.isNotEmpty()) {
            throw ErrorCodeException(
                errorCode = ERROR_NODE_NOT_EXISTS,
                params = arrayOf(notExistNodeIds.joinToString(",") { HashUtil.encodeLongId(it) })
            )
        }

        // 检查 node 权限：创作流节点校验查看权限，普通节点校验使用权限
        val isCreateEnv = envRecord.envType == EnvType.CREATE.name
        if (isCreateEnv) {
            val canViewNodeIds = environmentPermissionService.listNodeByPermission(
                userId = userId,
                projectId = projectId,
                permission = AuthPermission.VIEW,
                resourceType = AuthResourceType.CREATIVE_STREAM_NODE
            )
            val unauthorizedNodeIds = nodeLongIds.filterNot { canViewNodeIds.contains(it) }
            if (unauthorizedNodeIds.isNotEmpty()) {
                throw ErrorCodeException(
                    errorCode = ERROR_NODE_NO_VIEW_PERMISSSION,
                    params = arrayOf(unauthorizedNodeIds.joinToString(",") { HashUtil.encodeLongId(it) })
                )
            }
        } else {
            val canUseNodeIds = environmentPermissionService.listNodeByPermission(
                userId = userId,
                projectId = projectId,
                permission = AuthPermission.USE
            )
            val unauthorizedNodeIds = nodeLongIds.filterNot { canUseNodeIds.contains(it) }
            if (unauthorizedNodeIds.isNotEmpty()) {
                throw ErrorCodeException(
                    errorCode = ERROR_NODE_NO_USE_PERMISSSION,
                    params = arrayOf(unauthorizedNodeIds.joinToString(",") { HashUtil.encodeLongId(it) })
                )
            }
        }

        // 验证节点类型
        val existEnvNodeIds = envNodeDao.list(dslContext, projectId, listOf(envId)).map { it.nodeId }
        val toAddNodeIds = nodeLongIds.subtract(existEnvNodeIds.toSet())
        val existNodesMap = existNodes.associateBy { it.nodeId }
        val serverNodeTypes = listOf(NodeType.CMDB.name)
        val buildNodeType = listOf(NodeType.DEVCLOUD.name, NodeType.THIRDPARTY.name)
        toAddNodeIds.forEach {
            if (envRecord.envType == EnvType.BUILD.name && existNodesMap[it]?.nodeType in serverNodeTypes) {
                throw ErrorCodeException(
                    errorCode = ERROR_ENV_BUILD_CAN_NOT_ADD_SVR,
                    params = arrayOf(HashUtil.encodeLongId(it))
                )
            }
            if (envRecord.envType != EnvType.BUILD.name && existNodesMap[it]?.nodeType in buildNodeType) {
                throw ErrorCodeException(
                    errorCode = ERROR_ENV_DEPLOY_CAN_NOT_ADD_AGENT,
                    params = arrayOf(HashUtil.encodeLongId(it))
                )
            }
        }
        // 验证环境系统
        if (envRecord.envType == EnvType.CREATE.name && envRecord.os != null && toAddNodeIds.isNotEmpty()) {
            val createNodes = thirdPartyAgentDao.getAgentsByNodeIds(dslContext, toAddNodeIds, projectId)
            val mismatchedNodes = createNodes.filter { it.os != envRecord.os }
            if (mismatchedNodes.isNotEmpty()) {
                throw ErrorCodeException(
                    errorCode = ERROR_ENV_ADD_NODE_OS_ERROR,
                    params = arrayOf(envRecord.envName, envRecord.os, mismatchedNodes.joinToString(",") { it.ip })
                )
            }
        }

        dslContext.transaction { config ->
            val ctx = DSL.using(config)
            // 类型转换需要清空之前类型的记录
            if (envRecord.envNodeType == EnvNodeType.TAG.name) {
                envTagDao.deleteByEnvId(ctx, envId)
                envDao.updateEnvNodeType(ctx, envId, EnvNodeType.NODE)
                // 清空关联节点记录
                envTagNodeEnableDao.delete(ctx, projectId, envId)
            }
            // 删除前拿一下启停数据
            val existRecord = envNodeDao.list(ctx, projectId, listOf(envId)).associate { it.nodeId to it.enableNode }
            val nodeEnableMap = existNodeIds.associateWith { (existRecord[it] ?: true) }
            envNodeDao.deleteByEnvId(ctx, envId)
            envNodeDao.batchStoreEnvNode(ctx, nodeEnableMap, envId, projectId, envRecord.nodeSource)
        }

        envOperateLogService.addOperateLog(
            projectId = projectId,
            envId = envId,
            operateOrigin = envOperateOrigin,
            operateName = EnvOperateName.ADD_NODE,
            operateContent = EnvOperateContent(
                content = null,
                resourceCount = toAddNodeIds.size
            ),
            operator = userId
        )
    }

    @ActionAuditRecord(
        actionId = ActionId.ENVIRONMENT_EDIT,
        instance = AuditInstanceRecord(
            resourceType = ResourceTypeId.ENVIRONMENT
        ),
        attributes = [AuditAttribute(name = ActionAuditContent.PROJECT_CODE_TEMPLATE, value = "#projectId")],
        scopeId = "#projectId",
        content = ActionAuditContent.ENVIRONMENT_EDIT_DELETE_NODES_CONTENT
    )
    override fun deleteEnvNodes(
        userId: String,
        projectId: String,
        envHashId: String,
        nodeHashIds: List<String>,
        envOperateOrigin: EnvOperateOrigin
    ) {
        val envId = HashUtil.decodeIdToLong(envHashId)
        if (!environmentPermissionService.checkEnvPermission(userId, projectId, envId, AuthPermission.EDIT)) {
            throw PermissionForbiddenException(
                message = I18nUtil.getCodeLanMessage(ERROR_ENV_NO_EDIT_PERMISSSION)
            )
        }
        val envInfo = envDao.getOrNull(dslContext, projectId, envId) ?: return
        val nodeLongIds = nodeHashIds.map { HashUtil.decodeIdToLong(it) }
        ActionAuditContext.current()
            .setInstanceId(envId.toString())
            .setInstanceName(envInfo.envName)
            .addExtendData("deleteNodeIds", nodeLongIds.toString())
        // 只为仍在本项目的成员记录名称，删除时仍清理已失效的关联。
        val removedNodes = envNodeDao.listNodesForRemoval(dslContext, projectId, envId, nodeLongIds)
        envNodeDao.batchDeleteEnvNode(
            dslContext = dslContext,
            projectId = projectId,
            envId = envId,
            nodeIds = nodeLongIds
        )
        if (removedNodes.isEmpty()) {
            return
        }
        envOperateLogService.batchAddOperateLog(
            projectId = projectId,
            envId = envId,
            operateOrigin = envOperateOrigin,
            operateName = EnvOperateName.REMOVE_NODE,
            operateContents = removedNodes.map {
                EnvOperateContent(content = null, resourceCount = 1, resourceName = nodeShowName(it))
            },
            operator = userId
        )
    }

    @ActionAuditRecord(
        actionId = ActionId.ENVIRONMENT_TRANSFER,
        instance = AuditInstanceRecord(
            resourceType = ResourceTypeId.ENVIRONMENT
        ),
        attributes = [AuditAttribute(name = ActionAuditContent.PROJECT_CODE_TEMPLATE, value = "#sourceProjectId")],
        scopeId = "#sourceProjectId",
        content = ActionAuditContent.ENVIRONMENT_TRANSFER_CONTENT
    )
    fun createEnvAndTransferNodes(
        userId: String,
        sourceProjectId: String,
        targetProjectId: String,
        sourceEnvHashId: String
    ): EnvironmentId {
        logger.info(
            "create env and transfer nodes start|userId=$userId|sourceProjectId=$sourceProjectId|" +
                    "targetProjectId=$targetProjectId|sourceEnvHashId=$sourceEnvHashId"
        )
        nodeService.checkProjectManager(userId, sourceProjectId)
        nodeService.checkProjectManager(userId, targetProjectId)

        val sourceEnvId = HashUtil.decodeIdToLong(sourceEnvHashId)
        val sourceEnv = envDao.get(dslContext, sourceProjectId, sourceEnvId)
        val targetEnvId = getOrCreateTargetEnv(
            userId = userId,
            targetProjectId = targetProjectId,
            sourceEnv = sourceEnv
        )
        logger.info(
            "create env success|userId=$userId|sourceProjectId=$sourceProjectId|" +
                    "targetProjectId=$targetProjectId|sourceEnvId=$sourceEnvId|targetEnvId=$targetEnvId"
        )

        val sourceEnvNodes = envNodeDao.list(dslContext, sourceProjectId, listOf(sourceEnvId))
        val sourceNodeIds = sourceEnvNodes.map { it.nodeId }
        val targetProjectNodeIds = if (sourceNodeIds.isEmpty()) {
            emptySet()
        } else {
            nodeDao.listByIds(dslContext, targetProjectId, sourceNodeIds).map { it.nodeId }.toSet()
        }
        sourceNodeIds.filterNot { it in targetProjectNodeIds }.forEach { nodeId ->
            nodeService.transferNode(
                userId = userId,
                sourceProjectId = sourceProjectId,
                targetProjectId = targetProjectId,
                nodeHashId = HashUtil.encodeLongId(nodeId),
                checkPermission = false
            )
        }

        val targetEnvNodeIds = envNodeDao.list(dslContext, targetProjectId, listOf(targetEnvId))
            .map { it.nodeId }
            .toSet()
        val needRelateNodeIds = sourceNodeIds.filterNot { it in targetEnvNodeIds }

        dslContext.transaction { configuration ->
            val context = DSL.using(configuration)
            // 创作环境的类型和来源已在 getOrCreateTargetEnv 中校验一致，普通环境沿用历史关联规则。
            envNodeDao.batchStoreEnvNode(
                context, needRelateNodeIds, targetEnvId, targetProjectId, sourceEnv.nodeSource
            )
            envNodeDao.batchDeleteEnvNode(context, sourceProjectId, sourceEnvId, sourceNodeIds)
        }

        ActionAuditContext.current()
            .setInstanceId(sourceEnvId.toString())
            .setInstanceName(sourceEnv.envName)
            .addExtendData("sourceProjectId", sourceProjectId)
            .addExtendData("targetProjectId", targetProjectId)
            .addExtendData("targetEnvId", targetEnvId.toString())
            .addExtendData("nodeIds", sourceNodeIds.joinToString(","))

        return EnvironmentId(HashUtil.encodeLongId(targetEnvId))
    }

    fun createEnvAndRelateSameNameNodes(
        userId: String,
        sourceProjectId: String,
        targetProjectId: String,
        sourceEnvHashId: String
    ): EnvironmentId {
        logger.info(
            "create env and relate same name nodes start|userId=$userId|sourceProjectId=$sourceProjectId|" +
                    "targetProjectId=$targetProjectId|sourceEnvHashId=$sourceEnvHashId"
        )
        nodeService.checkProjectManager(userId, sourceProjectId)
        nodeService.checkProjectManager(userId, targetProjectId)

        val sourceEnvId = HashUtil.decodeIdToLong(sourceEnvHashId)
        val sourceEnv = envDao.get(dslContext, sourceProjectId, sourceEnvId)
        val targetEnvId = getOrCreateTargetEnv(
            userId = userId,
            targetProjectId = targetProjectId,
            sourceEnv = sourceEnv
        )
        logger.info(
            "create env success|userId=$userId|sourceProjectId=$sourceProjectId|" +
                    "targetProjectId=$targetProjectId|sourceEnvId=$sourceEnvId|targetEnvId=$targetEnvId"
        )

        val sourceEnvNodes = envNodeDao.list(dslContext, sourceProjectId, listOf(sourceEnvId))
        val sourceNodeIds = sourceEnvNodes.map { it.nodeId }
        if (sourceNodeIds.isEmpty()) {
            return EnvironmentId(HashUtil.encodeLongId(targetEnvId))
        }

        val sourceNodeRecords = nodeDao.listByIds(dslContext, sourceProjectId, sourceNodeIds)
        val targetEnvNodeIds = envNodeDao.list(dslContext, targetProjectId, listOf(targetEnvId))
            .map { it.nodeId }
            .toSet()
        val needRelateNodeIds = mutableListOf<Long>()
        sourceNodeRecords.forEach { sourceNode ->
            val matchName = sourceNode.displayName?.takeIf { it.isNotBlank() } ?: sourceNode.nodeName
            val targetNode = nodeDao.getByDisplayName(
                dslContext = dslContext,
                projectId = targetProjectId,
                displayName = matchName,
                nodeType = null
            ).firstOrNull()
            if (targetNode == null) {
                logger.warn(
                    "skip node, target same name node not found|sourceProjectId=$sourceProjectId|" +
                            "targetProjectId=$targetProjectId|matchName=$matchName"
                )
                return@forEach
            }
            if (targetNode.nodeId !in targetEnvNodeIds) {
                needRelateNodeIds.add(targetNode.nodeId)
            }
        }

        if (needRelateNodeIds.isNotEmpty()) {
            dslContext.transaction { configuration ->
                val context = DSL.using(configuration)
                envNodeDao.batchStoreEnvNode(
                    context, needRelateNodeIds, targetEnvId, targetProjectId, sourceEnv.nodeSource
                )
            }
        }

        return EnvironmentId(HashUtil.encodeLongId(targetEnvId))
    }

    private fun getOrCreateTargetEnv(
        userId: String,
        targetProjectId: String,
        sourceEnv: TEnvRecord
    ): Long {
        envDao.getByEnvName(dslContext, targetProjectId, sourceEnv.envName)?.let {
            // 仅涉及创作环境时校验类型和来源，普通环境保留跨用途复用同名环境的历史行为。
            val involvesCreateEnv = sourceEnv.envType == EnvType.CREATE.name || it.envType == EnvType.CREATE.name
            if (involvesCreateEnv && (it.envType != sourceEnv.envType || it.nodeSource != sourceEnv.nodeSource)) {
                throw ErrorCodeException(errorCode = ERROR_ENV_COPY_TARGET_MISMATCH, params = arrayOf(it.envName))
            }
            return it.envId
        }
        var newEnvId = 0L
        dslContext.transaction { configuration ->
            val context = DSL.using(configuration)
            newEnvId = envDao.create(
                dslContext = context,
                userId = userId,
                projectId = targetProjectId,
                envName = sourceEnv.envName,
                envDesc = sourceEnv.envDesc,
                envType = sourceEnv.envType,
                envNodeType = EnvNodeType.valueOf(sourceEnv.envNodeType),
                envVars = sourceEnv.envVars,
                os = sourceEnv.os?.let { OS.parse(it) },
                nodeSource = CreateEnvType.parse(sourceEnv.nodeSource)
            )
            environmentPermissionService.createEnv(userId, targetProjectId, newEnvId, sourceEnv.envName)
        }
        return newEnvId
    }

    override fun listEnvironmentByLimit(projectId: String, offset: Int?, limit: Int?): Page<EnvWithPermission> {
        val envList = mutableListOf<EnvWithPermission>()
        val envRecords = envDao.listPage(dslContext, offset!!, limit!!, projectId)
        envRecords.map {
            envList.add(it.toEnvWithPermission())
        }
        val count = envDao.countByProject(dslContext, projectId)
        return Page(
            count = count.toLong(),
            records = envList,
            pageSize = offset,
            page = limit
        )
    }

    override fun searchByName(projectId: String, envName: String, limit: Int, offset: Int): Page<EnvWithPermission> {
        val envList = mutableListOf<EnvWithPermission>()
        val envRecords = envDao.searchByName(
            dslContext = dslContext,
            offset = offset,
            limit = limit,
            projectId = projectId,
            envName = envName
        )
        envRecords.map {
            envList.add(it.toEnvWithPermission(withOs = false))
        }
        val count = envDao.countByName(dslContext, projectId, envName)
        return Page(
            count = count.toLong(),
            records = envList,
            pageSize = offset,
            page = limit
        )
    }

    fun getByName(projectId: String, envName: String): EnvWithPermission? {
        return envDao.getByEnvName(dslContext, projectId, envName)?.toEnvWithPermission(withOs = false)
    }

    private fun format(records: List<TEnvRecord>): List<EnvWithPermission> {
        return records.map { it.toEnvWithPermission(withOs = false) }
    }

    @ActionAuditRecord(
        actionId = ActionId.ENVIRONMENT_EDIT,
        instance = AuditInstanceRecord(
            resourceType = ResourceTypeId.ENVIRONMENT
        ),
        attributes = [AuditAttribute(name = ActionAuditContent.PROJECT_CODE_TEMPLATE, value = "#projectId")],
        scopeId = "#projectId",
        content = ActionAuditContent.ENVIRONMENT_EDIT_SET_SHARE_ENV_CONTENT
    )
    fun setShareEnv(
        userId: String,
        projectId: String,
        envHashId: String,
        sharedProjects: List<AddSharedProjectInfo>,
        envOperateOrigin: EnvOperateOrigin
    ) {
        val envId = HashUtil.decodeIdToLong(envHashId)
        if (!environmentPermissionService.checkEnvPermission(userId, projectId, envId, AuthPermission.EDIT)) {
            throw PermissionForbiddenException(
                message = I18nUtil.getCodeLanMessage(ERROR_ENV_NO_EDIT_PERMISSSION)
            )
        }
        envShareProjectDao.count(dslContext = dslContext, projectId = projectId, envId = envId, name = null).let {
            if (it + sharedProjects.size > 500) {
                throw ErrorCodeException(errorCode = ERROR_QUOTA_LIMIT, params = arrayOf("500", it.toString()))
            }
        }

        val existEnv = envDao.get(dslContext, projectId, envId)
        if (existEnv.envType != EnvType.BUILD.name) {
            throw ErrorCodeException(errorCode = ERROR_NODE_SHARE_PROJECT_TYPE_ERROR)
        }
        ActionAuditContext.current()
            .setInstanceId(envId.toString())
            .setInstanceName(existEnv.envName)
        envShareProjectDao.batchSave(
            dslContext = dslContext,
            userId = userId,
            envId = envId,
            envName = existEnv.envName,
            mainProjectId = projectId,
            sharedProjects = sharedProjects
        )
        envOperateLogService.addOperateLog(
            projectId = projectId,
            envId = envId,
            operateOrigin = envOperateOrigin,
            operateName = EnvOperateName.UPDATE_SHARE_SETTING,
            operateContent = EnvOperateContent(
                content = JsonUtil.toJson(sharedProjects.map { it.projectId }, false),
                resourceCount = null
            ),
            operator = userId
        )
    }

    @ActionAuditRecord(
        actionId = ActionId.ENVIRONMENT_DELETE,
        instance = AuditInstanceRecord(
            resourceType = ResourceTypeId.ENVIRONMENT
        ),
        attributes = [AuditAttribute(name = ActionAuditContent.PROJECT_CODE_TEMPLATE, value = "#projectId")],
        scopeId = "#projectId",
        content = ActionAuditContent.ENVIRONMENT_OF_SHARE_DELETE_CONTENT
    )
    fun deleteShareEnv(userId: String, projectId: String, envHashId: String) {
        val envId = HashUtil.decodeIdToLong(envHashId)
        val envInfo = envDao.getOrNull(dslContext, projectId, envId) ?: return
        if (!environmentPermissionService.checkEnvPermission(userId, projectId, envId, AuthPermission.DELETE)) {
            throw PermissionForbiddenException(
                message = I18nUtil.getCodeLanMessage(ERROR_ENV_NO_DEL_PERMISSSION)
            )
        }
        ActionAuditContext.current()
            .setInstanceId(envId.toString())
            .setInstanceName(envInfo.envName)
        envShareProjectDao.deleteByEnvAndMainProj(dslContext, envId, projectId)
    }

    fun listUserShareEnv(
        userId: String,
        projectId: String,
        envHashId: String,
        search: String?,
        page: Int = 1,
        pageSize: Int = 20,
        tenantId: String?
    ): Page<SharedProjectInfo> {
        val limitTmp = if (pageSize >= 1000) {
            1000
        } else {
            pageSize
        }
        val projectList = client.get(ServiceProjectResource::class).list(
            userId = userId,
            tenantId = tenantId
        ).data
            ?.filter { it.englishName != projectId && (search.isNullOrBlank() || it.projectName.contains(search)) }
            ?.map {
                SharedProjectInfo(
                    projectId = it.englishName,
                    gitProjectId = null,
                    name = it.projectName,
                    creator = it.creator,
                    type = SharedEnvType.PROJECT,
                    createTime = SimpleDateFormat("YY-MM-DD").parse(it.createdAt).time,
                    updateTime = SimpleDateFormat("YY-MM-DD").parse(
                        if (it.updatedAt.isNullOrBlank()) it.createdAt else it.updatedAt
                    ).time
                )
            }?.sortedBy { it.name } ?: emptyList()
        val envId = HashUtil.decodeIdToLong(envHashId)
        val count = envShareProjectDao.count(
            dslContext = dslContext,
            projectId = projectId,
            envId = envId,
            name = null
        )
        val sharedProjects = envShareProjectDao.listPage(
            dslContext = dslContext,
            projectId = projectId,
            envId = envId,
            name = null,
            creator = null,
            offset = 0,
            limit = count + 1
        ).map { it.sharedProjectId }
        val records = projectList.filterNot { it.projectId in sharedProjects }
        val fromIndex = if ((page - 1) * limitTmp > records.size) records.size else (page - 1) * limitTmp
        val toIndex = if (page * limitTmp > records.size) records.size else page * limitTmp
        return Page(
            count = records.size.toLong(),
            records = records.subList(fromIndex, toIndex),
            pageSize = limitTmp,
            page = page
        )
    }

    fun listShareEnv(
        userId: String,
        projectId: String,
        envHashId: String,
        name: String?,
        creator: String?,
        page: Int = 1,
        pageSize: Int = 20
    ): Page<SharedProjectInfo> {
        val envId = HashUtil.decodeIdToLong(envHashId)
        val limitTmp = if (pageSize >= 1000) {
            1000
        } else {
            pageSize
        }
        val offset = limitTmp * (page - 1)
        val sharedProjectInfos = mutableListOf<SharedProjectInfo>()
        val records = envShareProjectDao.listPage(
            dslContext = dslContext,
            projectId = projectId,
            envId = envId,
            name = name,
            creator = creator,
            offset = offset,
            limit = limitTmp + 1
        )
        records.map {
            sharedProjectInfos.add(
                SharedProjectInfo(
                    projectId = it.mainProjectId,
                    gitProjectId = it.sharedProjectId,
                    name = it.sharedProjectName,
                    type = if (it.type == SharedEnvType.PROJECT.name) {
                        SharedEnvType.PROJECT
                    } else {
                        SharedEnvType.GROUP
                    },
                    creator = it.creator,
                    createTime = it.createTime.timestamp(),
                    updateTime = it.updateTime.timestamp()
                )
            )
        }
        val count = envShareProjectDao.count(dslContext, projectId, envId, name)
        return Page(
            count = count.toLong(),
            records = sharedProjectInfos,
            pageSize = limitTmp,
            page = page
        )
    }

    @ActionAuditRecord(
        actionId = ActionId.ENVIRONMENT_DELETE,
        instance = AuditInstanceRecord(
            resourceType = ResourceTypeId.ENVIRONMENT
        ),
        attributes = [AuditAttribute(name = ActionAuditContent.PROJECT_CODE_TEMPLATE, value = "#projectId")],
        scopeId = "#projectId",
        content = ActionAuditContent.ENVIRONMENT_OF_SHARE_DELETE_CONTENT
    )
    fun deleteShareEnvBySharedProj(
        userId: String,
        projectId: String,
        envHashId: String,
        sharedProjectId: String,
        operateOrigin: EnvOperateOrigin
    ) {
        val envId = HashUtil.decodeIdToLong(envHashId)
        val envInfo = envDao.getOrNull(dslContext, projectId, envId) ?: return
        if (!environmentPermissionService.checkEnvPermission(userId, projectId, envId, AuthPermission.DELETE)) {
            throw PermissionForbiddenException(
                message = I18nUtil.getCodeLanMessage(ERROR_ENV_NO_DEL_PERMISSSION)
            )
        }
        ActionAuditContext.current()
            .setInstanceId(envId.toString())
            .setInstanceName(envInfo.envName)
        envShareProjectDao.deleteBySharedProj(dslContext, envId, projectId, sharedProjectId)
        envOperateLogService.addOperateLog(
            projectId = projectId,
            envId = envId,
            operateOrigin = operateOrigin,
            operateName = EnvOperateName.DELETE_SHARE_SETTING,
            operateContent = EnvOperateContent(content = null, resourceCount = 1),
            operator = userId
        )
    }

    @ActionAuditRecord(
        actionId = ActionId.ENVIRONMENT_EDIT,
        instance = AuditInstanceRecord(
            resourceType = ResourceTypeId.ENVIRONMENT
        ),
        attributes = [AuditAttribute(name = ActionAuditContent.PROJECT_CODE_TEMPLATE, value = "#projectId")],
        scopeId = "#projectId",
        content = ActionAuditContent.ENVIRONMENT_ENABLE_OR_DISABLE_NODE
    )
    fun enableNodeEnv(
        projectId: String,
        userId: String,
        envHashId: String?,
        nodeHashId: String?,
        envName: String?,
        nodeName: String?,
        enableNode: Boolean,
        data: EnableNodeEnvData?,
        operateOrigin: EnvOperateOrigin
    ): Result<Boolean> {
        // 请求体带了节点列表即为批量模式，否则保持原单节点逻辑不变
        if (data != null && isBatchEnableRequest(data)) {
            return batchEnableNodeEnv(
                projectId = projectId,
                userId = userId,
                envHashId = envHashId,
                envName = envName,
                nodeHashId = nodeHashId,
                nodeName = nodeName,
                enableNode = enableNode,
                data = data,
                operateOrigin = operateOrigin
            )
        }
        val env = getEnvForEnableNode(projectId, envHashId, envName)
        val envId = env.envId
        checkEnvEditPermission(userId, projectId, envId)

        val node = if (nodeHashId != null) {
            nodeDao.get(dslContext, projectId, nodeId = HashUtil.decodeIdToLong(nodeHashId))
        } else if (nodeName != null) {
            nodeDao.getByDisplayName(
                dslContext = dslContext,
                projectId = projectId,
                displayName = nodeName,
                nodeType = listOf(NodeType.THIRDPARTY.name)
            ).firstOrNull()
        } else {
            throw NotFoundException(
                I18nUtil.getCodeLanMessage(
                    messageCode = CommonMessageCode.ERROR_NEED_PARAM_, params = arrayOf("nodeHashId/nodeName")
                )
            )
        }
        if (node == null) {
            throw NotFoundException(
                I18nUtil.getCodeLanMessage(
                    messageCode = ERROR_NODE_NOT_EXISTS, params = arrayOf(nodeHashId ?: nodeName!!)
                )
            )
        }

        val nodeId = node.nodeId
        ActionAuditContext.current().setInstanceId(nodeId.toString()).setInstanceName(envId.toString())
        if (enableNode) {
            ActionAuditContext.current().addAttribute(PROJECT_ENABLE_OR_DISABLE_TEMPLATE, "enable")
        } else {
            ActionAuditContext.current().addAttribute(PROJECT_ENABLE_OR_DISABLE_TEMPLATE, "disable")
        }
        // 动态/静态环境统一走批量核心逻辑：已是目标状态的不更新、不记日志
        val outcome = doEnableNodes(
            projectId = projectId,
            userId = userId,
            env = env,
            nodes = listOf(node),
            enableNode = enableNode,
            reason = data?.reason ?: "",
            operateOrigin = operateOrigin
        )
        if (outcome.notInEnv.isNotEmpty()) {
            // 兼容老逻辑：节点不在环境中时返回 400
            return Result(
                data = false,
                status = 400,
                message = I18nUtil.getCodeLanMessage(
                    messageCode = ERROR_NODE_NOT_EXISTS,
                    params = arrayOf(node.displayName)
                )
            )
        }
        if (outcome.failed.isNotEmpty()) {
            throw ErrorCodeException(
                errorCode = ERROR_ENV_ENABLE_NODE_UPDATE_FAILED,
                params = arrayOf(nodeShowName(node))
            )
        }
        return Result(true)
    }

    private fun isBatchEnableRequest(data: EnableNodeEnvData): Boolean {
        return !data.nodeHashIds.isNullOrEmpty() || !data.nodeNames.isNullOrEmpty()
    }

    /**
     * 批量启用/停用环境节点（仅构建环境），由 enableNodeEnv 在请求体带节点列表时进入
     * 1. 已经是目标状态的节点保持不变，不记操作日志
     * 2. 部分失败时，已经成功的不回滚
     * 3. 每台真正发生变更的节点各记一条操作日志
     * 4. 返回 data 为是否全部成功，message 为按当前语言渲染的结果提示
     */
    private fun batchEnableNodeEnv(
        projectId: String,
        userId: String,
        envHashId: String?,
        envName: String?,
        nodeHashId: String?,
        nodeName: String?,
        enableNode: Boolean,
        data: EnableNodeEnvData,
        operateOrigin: EnvOperateOrigin
    ): Result<Boolean> {
        val reason = data.reason.trim()
        if (reason.isEmpty() || reason.length > EnableNodeEnvData.MAX_REASON_LENGTH) {
            throw ErrorCodeException(
                errorCode = ERROR_ENV_ENABLE_NODE_REASON_INVALID,
                params = arrayOf(EnableNodeEnvData.MAX_REASON_LENGTH.toString())
            )
        }
        // 路径/查询参数中的节点与请求体中的节点合并去重。
        // 与单节点模式（hashId 优先、忽略 nodeName）不同，批量模式会把 hashId 和 nodeName 都解析，
        // 同时传入时同一节点会被匹配两次，最终只会多一次去重动作，不会重复操作节点，属可接受的冗余。
        val nodeHashIds = (listOfNotNull(nodeHashId) + data.nodeHashIds.orEmpty())
            .map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        val nodeNames = (listOfNotNull(nodeName) + data.nodeNames.orEmpty())
            .map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }
        if (nodeHashIds.isEmpty() && nodeNames.isEmpty()) {
            throw ErrorCodeException(errorCode = ERROR_ENV_BATCH_ENABLE_NODE_EMPTY)
        }
        if (nodeHashIds.size + nodeNames.size > EnableNodeEnvData.MAX_NODE_COUNT) {
            throw ErrorCodeException(
                errorCode = ERROR_ENV_BATCH_ENABLE_NODE_EXCEEDED,
                params = arrayOf(EnableNodeEnvData.MAX_NODE_COUNT.toString())
            )
        }

        val env = getEnvForEnableNode(projectId, envHashId, envName)
        val envId = env.envId
        if (env.envType != EnvType.BUILD.name) {
            throw ErrorCodeException(errorCode = ERROR_ENV_BATCH_ENABLE_ONLY_BUILD)
        }
        checkEnvEditPermission(userId, projectId, envId)

        // 批量解析节点，找不到的直接记为失败（只需展示名用于结果提示）
        val failedNames = mutableListOf<String>()
        val nodes = LinkedHashMap<Long, TNodeRecord>()
        if (nodeHashIds.isNotEmpty()) {
            val hashToId = nodeHashIds.associateWith { runCatching { HashUtil.decodeIdToLong(it) }.getOrNull() }
            val found = nodeDao.listAllByIds(dslContext, projectId, hashToId.values.filterNotNull().toSet())
                .associateBy { it.nodeId }
            nodeHashIds.forEach { hashId ->
                val record = hashToId[hashId]?.let { found[it] }
                if (record == null) {
                    failedNames.add(hashId)
                } else {
                    nodes.putIfAbsent(record.nodeId, record)
                }
            }
        }
        if (nodeNames.isNotEmpty()) {
            val found = nodeDao.listByDisplayNames(
                dslContext = dslContext,
                projectId = projectId,
                displayNames = nodeNames,
                nodeType = listOf(NodeType.THIRDPARTY.name)
            ).groupBy { it.displayName?.lowercase() }
            nodeNames.forEach { name ->
                val record = found[name.lowercase()]?.firstOrNull()
                if (record == null) {
                    failedNames.add(name)
                } else {
                    nodes.putIfAbsent(record.nodeId, record)
                }
            }
        }

        ActionAuditContext.current()
            .setInstanceId(nodes.keys.joinToString(","))
            .setInstanceName(envId.toString())
            .addAttribute(PROJECT_ENABLE_OR_DISABLE_TEMPLATE, if (enableNode) "enable" else "disable")

        val outcome = doEnableNodes(
            projectId = projectId,
            userId = userId,
            env = env,
            nodes = nodes.values.toList(),
            enableNode = enableNode,
            reason = reason,
            operateOrigin = operateOrigin
        )
        outcome.notInEnv.forEach { failedNames.add(nodeShowName(it)) }
        outcome.failed.forEach { (record, _) -> failedNames.add(nodeShowName(record)) }

        // 已知偏差，本次不改：successCount 包含本身已是目标状态（未做任何变更）的节点，
        // 与需求里"已是目标状态的不做处理"的表述略有出入，提示语里的数量会包含这部分节点。
        val successCount = outcome.changed.size + outcome.unchanged.size
        val joinedFailedNames = failedNames.joinToString(
            separator = I18nUtil.getCodeLanMessage(messageCode = BK_ENV_NODE_NAME_SEPARATOR, defaultMessage = "、")
        )
        val message = when {
            failedNames.isEmpty() -> I18nUtil.getCodeLanMessage(
                messageCode = if (enableNode) {
                    BK_ENV_BATCH_ENABLE_NODE_ALL_SUCCESS
                } else {
                    BK_ENV_BATCH_DISABLE_NODE_ALL_SUCCESS
                },
                params = arrayOf(successCount.toString())
            )

            successCount == 0 -> I18nUtil.getCodeLanMessage(
                messageCode = if (enableNode) {
                    BK_ENV_BATCH_ENABLE_NODE_ALL_FAILED
                } else {
                    BK_ENV_BATCH_DISABLE_NODE_ALL_FAILED
                },
                params = arrayOf(joinedFailedNames)
            )

            else -> I18nUtil.getCodeLanMessage(
                messageCode = if (enableNode) BK_ENV_BATCH_ENABLE_NODE_PARTIAL else BK_ENV_BATCH_DISABLE_NODE_PARTIAL,
                params = arrayOf(successCount.toString(), joinedFailedNames)
            )
        }
        return Result(status = 0, message = message, data = failedNames.isEmpty())
    }

    private data class EnableNodesOutcome(
        val changed: List<TNodeRecord>,
        val unchanged: List<TNodeRecord>,
        val notInEnv: List<TNodeRecord>,
        val failed: List<Pair<TNodeRecord, String>>
    )

    /**
     * 启停核心逻辑（批量），单个启停与批量启停共用
     * 1. 一次查出节点在环境中的成员关系与当前启停状态
     * 2. 过滤掉已是目标状态的节点
     * 3. 分块批量更新，单块失败不影响其他块，已成功的不回滚
     * 4. 对真正变更的节点逐台批量写入操作日志
     */
    private fun doEnableNodes(
        projectId: String,
        userId: String,
        env: TEnvRecord,
        nodes: List<TNodeRecord>,
        enableNode: Boolean,
        reason: String,
        operateOrigin: EnvOperateOrigin
    ): EnableNodesOutcome {
        if (nodes.isEmpty()) {
            return EnableNodesOutcome(emptyList(), emptyList(), emptyList(), emptyList())
        }
        val envId = env.envId
        val isTagEnv = env.envNodeType == EnvNodeType.TAG.name
        val nodeIds = nodes.map { it.nodeId }.toSet()
        // <nodeId, 当前是否启用>，key 集合即为节点在环境中的成员
        val currentEnable: Map<Long, Boolean> = if (isTagEnv) {
            val members = envTagService.batchEnvTagNode(projectId, setOf(envId), nodeIds)[envId] ?: emptySet()
            val enableRecords = envTagNodeEnableDao.listEnvNodeEnableByNodeIds(dslContext, projectId, envId, members)
            // 动态环境没有记录时默认为启用
            members.associateWith { enableRecords[it] ?: true }
        } else {
            envNodeDao.listByEnvAndNodeIds(dslContext, projectId, envId, nodeIds)
                .associate { it.nodeId to (it.enableNode != false) }
        }

        val notInEnv = mutableListOf<TNodeRecord>()
        val unchanged = mutableListOf<TNodeRecord>()
        val toChange = mutableListOf<TNodeRecord>()
        nodes.forEach { node ->
            when (currentEnable[node.nodeId]) {
                null -> notInEnv.add(node)
                enableNode -> unchanged.add(node)
                else -> toChange.add(node)
            }
        }

        val changed = mutableListOf<TNodeRecord>()
        val failed = mutableListOf<Pair<TNodeRecord, String>>()
        toChange.sortedBy { it.nodeId }.chunked(ENABLE_NODE_UPDATE_CHUNK_SIZE).forEach { chunk ->
            val chunkIds = chunk.map { it.nodeId }
            try {
                if (isTagEnv) {
                    envTagNodeEnableDao.batchDisableOrEnableNode(dslContext, projectId, envId, chunkIds, enableNode)
                } else {
                    envNodeDao.batchDisableOrEnableNode(dslContext, projectId, envId, chunkIds, enableNode)
                }
                // 按预查时的成员统计；若静态环境节点在更新前被移出，仍会计入成功并记录启停日志。
                changed.addAll(chunk)
            } catch (ignore: Exception) {
                logger.warn("$projectId|$envId|$chunkIds|enable=$enableNode|update node enable failed", ignore)
                chunk.forEach {
                    failed.add(
                        it to I18nUtil.getCodeLanMessage(
                            messageCode = ERROR_ENV_ENABLE_NODE_UPDATE_FAILED,
                            params = arrayOf(nodeShowName(it))
                        )
                    )
                }
            }
        }

        if (changed.isNotEmpty()) {
            try {
                envOperateLogService.batchAddOperateLog(
                    projectId = projectId,
                    envId = envId,
                    operateOrigin = operateOrigin,
                    operateName = if (enableNode) EnvOperateName.ENABLE_NODE else EnvOperateName.DISABLE_NODE,
                    operateContents = changed.map {
                        EnvOperateContent(content = reason, resourceCount = 1, resourceName = nodeShowName(it))
                    },
                    operator = userId
                )
            } catch (ignore: Exception) {
                // 操作日志写入失败不影响启停结果
                logger.warn("$projectId|$envId|add enable node operate log failed", ignore)
            }
        }
        return EnableNodesOutcome(changed = changed, unchanged = unchanged, notInEnv = notInEnv, failed = failed)
    }

    private fun getEnvForEnableNode(projectId: String, envHashId: String?, envName: String?): TEnvRecord {
        val env = if (!envHashId.isNullOrBlank()) {
            envDao.get(dslContext, projectId, envId = HashUtil.decodeIdToLong(envHashId))
        } else if (!envName.isNullOrBlank()) {
            envDao.getByEnvName(dslContext, projectId, envName)
        } else {
            throw NotFoundException(
                I18nUtil.getCodeLanMessage(
                    messageCode = CommonMessageCode.ERROR_NEED_PARAM_, params = arrayOf("envHashId/envName")
                )
            )
        }
        return env ?: throw NotFoundException(
            I18nUtil.getCodeLanMessage(
                messageCode = ERROR_ENV_NOT_EXISTS, params = arrayOf(envHashId ?: envName!!)
            )
        )
    }

    private fun checkEnvEditPermission(userId: String, projectId: String, envId: Long) {
        if (!environmentPermissionService.checkEnvPermission(
                userId = userId,
                projectId = projectId,
                envId = envId,
                permission = AuthPermission.EDIT
            )
        ) {
            throw PermissionForbiddenException(
                message = I18nUtil.getCodeLanMessage(ERROR_ENV_NO_EDIT_PERMISSSION)
            )
        }
    }

    /**
     * 操作日志/提示中展示的节点名：优先别名，没有别名时用 IP
     */
    private fun nodeShowName(node: TNodeRecord): String {
        return node.displayName?.takeIf { it.isNotBlank() } ?: node.nodeIp ?: ""
    }

    /**
     * 单独查询
     * 统一获取环境所拥有的节点的接口，动态环境和静态环境都从这里拿
     * @param nodePermission 创作流节点按该权限过滤，展示用 VIEW，使用用 USE（默认）
     * @return <nodeId, enableNode>
     */
    fun fetchEnvNodes(
        projectId: String,
        envId: Long,
        userId: String?,
        nodePermission: AuthPermission = AuthPermission.USE
    ): List<EnvNode> {
        return fetchEnvNodes(
            projectId = projectId,
            envIds = listOf(envId),
            userId = userId,
            nodePermission = nodePermission
        )
    }

    /**
     * 批量查询
     * 统一获取环境所拥有的节点的接口，动态环境和静态环境都从这里拿
     * @param nodePermission 创作流节点按该权限过滤，展示用 VIEW，使用用 USE（默认）
     * @return <nodeId, enableNode>
     */
    fun fetchEnvNodes(
        projectId: String,
        envIds: List<Long>,
        userId: String?,
        nodePermission: AuthPermission = AuthPermission.USE
    ): List<EnvNode> {
        val realEnvIds = envIds.distinct().toMutableList()
        if (realEnvIds.isEmpty()) {
            return emptyList()
        }

        val result = mutableListOf<EnvNode>()
        result.addAll(
            fetchAllCreateEnvNodes(
                userId = userId,
                projectId = projectId,
                envIds = realEnvIds,
                nodePermission = nodePermission
            )
        )
        if (realEnvIds.isEmpty()) {
            return result
        }

        val envs = envDao.list(dslContext, projectId, envIds = realEnvIds)
        result.addAll(
            fetchNormalEnvNodes(userId = userId, projectId = projectId, envs = envs, nodePermission = nodePermission)
        )
        return result
    }

    /**
     * 列出环境下全部构建机的 agentHashId，不按节点使用权限过滤。
     *
     * 用于判断某台机器是不是还属于这个环境：归属是客观事实，与查询人有没有这台机器的使用权无关。
     * 带权限过滤的 [listAllEnvNodesNew] 会把无权限的节点一并滤掉，用它反推归属会把「没权限」误判成「已被移出环境」。
     * 环境不存在时抛 [ERROR_ENV_NOT_EXISTS]，由调用方区分「环境没了」和「这次没问到」。
     */
    fun listRawEnvAgentHashIds(projectId: String, envHashId: String): List<String> {
        // 内置「全部创作节点」环境的 hashId 以 "-" 开头，不能直接 decodeIdToLong，否则会解成 0，
        // 被当成环境不存在，把绑了这个环境的创作流全部拦成「节点已不在环境内」
        val envId = AllCreateNodeEnv.hashIdToId(envHashId)
            ?: throw ErrorCodeException(errorCode = ERROR_ENV_NOT_EXISTS, params = arrayOf(envHashId))
        if (AllCreateNodeEnv.hasId(envId)) {
            val os = OS.entries.find { AllCreateNodeEnv.hashId(it) == envHashId }
                ?: throw ErrorCodeException(errorCode = ERROR_ENV_NOT_EXISTS, params = arrayOf(envHashId))
            // 预置环境只接纳数字分身，口径与 fetchCreateAgent 一致，不看节点权限
            return thirdPartyAgentDao.fetchCreateAgent(
                dslContext = dslContext,
                projectId = projectId,
                os = os,
                sources = CreateEnvType.IEG_IMATE.toAgentSources()
            ).filter { it.nodeId != null }.map { HashUtil.encodeLongId(it.id) }
        }
        val envs = envDao.list(dslContext, projectId, envIds = listOf(envId))
        if (envs.isEmpty()) {
            throw ErrorCodeException(errorCode = ERROR_ENV_NOT_EXISTS, params = arrayOf(envHashId))
        }
        val nodeIds = fetchNormalEnvNodes(
            userId = null,
            projectId = projectId,
            envs = envs,
            nodePermission = AuthPermission.USE,
            checkNodePermission = false
        ).map { it.nodeId }.toSet()
        if (nodeIds.isEmpty()) {
            return emptyList()
        }
        return thirdPartyAgentDao.getAgentsByNodeIds(dslContext, nodeIds, projectId)
            .map { HashUtil.encodeLongId(it.id) }
    }

    /**
     * 判断某台构建机是否仍属于这个环境，口径与 [listRawEnvAgentHashIds] 一致：不按节点使用权限过滤。
     *
     * 只判断一台机器的归属，不拉取环境下的全部节点。定时触发会按勾选的节点逐台启动，
     * 每台都拉一遍全量列表的话，环境规模一大就会给环境服务带来明显压力；
     * 这里由 agent 反查它所属的环境，代价与环境规模无关。
     * 环境不存在时抛 [ERROR_ENV_NOT_EXISTS]，由调用方区分「环境没了」和「这次没问到」。
     */
    fun checkEnvAgentExists(projectId: String, envHashId: String, agentHashId: String): Boolean {
        val envId = AllCreateNodeEnv.hashIdToId(envHashId)
            ?: throw ErrorCodeException(errorCode = ERROR_ENV_NOT_EXISTS, params = arrayOf(envHashId))
        val builtinEnvOs = OS.entries.find { AllCreateNodeEnv.hashId(it) == envHashId }
        val agent = thirdPartyAgentDao.getAgentByProject(
            dslContext = dslContext,
            id = HashUtil.decodeIdToLong(agentHashId),
            projectId = projectId
        ) ?: return false
        // 内置「全部创作节点」环境不维护节点关联。预置环境只接纳数字分身，
        // 判定条件与 fetchCreateAgent 一致，云桌面节点不算在内
        if (builtinEnvOs != null) {
            return agent.agentType == AgentType.CREATE.name &&
                agent.os == builtinEnvOs.name &&
                agent.status in CREATE_ENV_AGENT_STATUS &&
                CreateEnvType.IEG_IMATE.matches(AgentProps.getSourceFromRecord(agent.agentProps))
        }
        if (envDao.list(dslContext, projectId, envIds = listOf(envId)).isEmpty()) {
            throw ErrorCodeException(errorCode = ERROR_ENV_NOT_EXISTS, params = arrayOf(envHashId))
        }
        val nodeId = agent.nodeId ?: return false
        val node = nodeDao.listByIds(dslContext, projectId, setOf(nodeId)).firstOrNull() ?: return false
        val nodeType = NodeType.values().firstOrNull { it.name == node.nodeType } ?: return false
        // 与节点详情的环境归属同一条 SQL：静态、动态、系统、节点来源都在这里，不看节点权限
        return envDao.fetchEnvMembershipsByNode(
            dslContext = dslContext,
            projectId = projectId,
            nodeId = nodeId,
            nodeType = nodeType,
            os = agent.os,
            nodeSource = AgentProps.getSourceFromRecord(agent.agentProps)
        ).contains(envId)
    }

    private fun fetchAllCreateEnvNodes(
        userId: String?,
        projectId: String,
        envIds: MutableList<Long>,
        nodePermission: AuthPermission
    ): List<EnvNode> {
        val createEnvs = AllCreateNodeEnv.list().filter { it.id in envIds }
        if (createEnvs.isEmpty()) {
            return emptyList()
        }
        envIds.removeAll(createEnvs.map { it.id }.toSet())
        // 与普通创作环境一致：未传用户时不返回任何节点，宁可不可用也不能越权；预置环境还需项目管理员
        if (userId == null || !isProjectManagerQuietly(userId, projectId)) {
            return emptyList()
        }
        return fetchAuthorizedCreateEnvNodes(userId, projectId, createEnvs, nodePermission)
    }

    /** 仅供已通过项目管理员校验的私有调用路径复用，节点权限仍按本次请求过滤。 */
    private fun fetchAuthorizedCreateEnvNodes(
        userId: String,
        projectId: String,
        createEnvs: List<AllCreateNodeEnvInfo>,
        nodePermission: AuthPermission
    ): List<EnvNode> {
        val permissionNodes = listCreateNodeByPermission(userId, projectId, nodePermission)
        if (permissionNodes.isEmpty()) {
            return emptyList()
        }
        // 只查一个系统时直接按系统过滤，数字分身来源在 SQL 中过滤
        val createNodes = thirdPartyAgentDao.fetchCreateAgent(
            dslContext = dslContext,
            projectId = projectId,
            os = createEnvs.singleOrNull()?.os,
            sources = CreateEnvType.IEG_IMATE.toAgentSources()
        ).filter { it.nodeId in permissionNodes }
        return createEnvs.flatMap { createEnv ->
            createNodes.filter { it.os == createEnv.os.name }.map {
                EnvNode(createEnv.id, it.nodeId, true)
            }
        }
    }

    private fun isProjectManagerQuietly(userId: String, projectId: String): Boolean {
        return try {
            authProjectApi.checkProjectManager(userId, pipelineAuthServiceCode, projectId)
        } catch (ignored: Exception) {
            logger.warn("check project manager failed|$projectId|$userId", ignored)
            false
        }
    }

    /** 预置环境只接纳数字分身，计数、成员和反向归属查询统一沿用历史来源解析规则。 */
    private fun isDigitalTwinAgent(agent: TEnvironmentThirdpartyAgentRecord): Boolean {
        return agent.agentType == AgentType.CREATE.name && CreateEnvType.IEG_IMATE.matches(
            AgentProps.getSourceFromRecord(agent.agentProps)
        )
    }

    /** 查询用户在创作流节点上的指定权限，数字分身与云桌面节点由创作流节点权限统一分流处理。 */
    private fun listCreateNodeByPermission(userId: String, projectId: String, permission: AuthPermission): Set<Long> {
        return environmentPermissionService.listNodeByPermission(
            userId = userId,
            projectId = projectId,
            permission = permission,
            resourceType = AuthResourceType.CREATIVE_STREAM_NODE
        )
    }

    private fun fetchNormalEnvNodes(
        userId: String?,
        projectId: String,
        envs: List<TEnvRecord>,
        nodePermission: AuthPermission,
        // 归属判断不看节点权限：查询人没有使用权，不代表这台机器已经离开环境
        checkNodePermission: Boolean = true
    ): List<EnvNode> {
        if (envs.isEmpty()) {
            return emptyList()
        }

        // 标签环境需动态匹配，创作流还需校验权限、系统和来源。
        if (envs.all { it.envNodeType == EnvNodeType.NODE.name && it.envType != EnvType.CREATE.name }) {
            val nodeTypesByEnv = envs.mapNotNull { env ->
                EnvType.toNodeType(env.envType)?.let { env.envId to it }
            }.toMap()
            return envNodeDao.listStaticMembers(dslContext, projectId, nodeTypesByEnv)
        }

        val envMap = envs.associateBy { it.envId }
        val candidates = mutableListOf<EnvNodeCandidate>()
        // 动态
        val tagEnvIds = envs.filter { it.envNodeType == EnvNodeType.TAG.name }.map { it.envId }.toSet()
        val enableTagNodes = if (tagEnvIds.isEmpty()) {
            emptyMap()
        } else {
            envTagNodeEnableDao.listEnvNodeEnable(dslContext, projectId, tagEnvIds)
                .groupBy { it.envId }.mapValues { (_, items) -> items.associate { it.nodeId to it.enableNode } }
        }
        envTagService.batchEnvTagNode(
            projectId = projectId,
            envIds = tagEnvIds
        ).forEach { (envId, nodeIds) ->
            val nodeType = EnvType.toNodeType(envMap[envId]?.envType)
            nodeIds.forEach { nodeId ->
                candidates.add(
                    EnvNodeCandidate(
                        envId = envId,
                        nodeId = nodeId,
                        enableNode = enableTagNodes[envId]?.get(nodeId) ?: true,
                        nodeType = nodeType,
                        os = envMap[envId]?.os,
                        nodeSource = envMap[envId]?.nodeSource,
                        envType = envMap[envId]?.envType
                    )
                )
            }
        }
        // 静态
        val nodeEnvIds = envs.filter { it.envNodeType == EnvNodeType.NODE.name }.map { it.envId }
        envNodeDao.list(
            dslContext = dslContext,
            projectId = projectId,
            envIds = nodeEnvIds
        ).forEach {
            candidates.add(
                EnvNodeCandidate(
                    envId = it.envId,
                    nodeId = it.nodeId,
                    enableNode = it.enableNode,
                    nodeType = EnvType.toNodeType(envMap[it.envId]?.envType),
                    os = envMap[it.envId]?.os,
                    nodeSource = envMap[it.envId]?.nodeSource,
                    envType = envMap[it.envId]?.envType
                )
            )
        }

        return filterExistingEnvNodes(
            userId = userId,
            projectId = projectId,
            candidates = candidates,
            nodePermission = nodePermission,
            checkNodePermission = checkNodePermission
        )
    }

    private fun filterExistingEnvNodes(
        userId: String?,
        projectId: String,
        candidates: List<EnvNodeCandidate>,
        nodePermission: AuthPermission,
        checkNodePermission: Boolean = true
    ): List<EnvNode> {
        val uniqueCandidates = candidates.distinctBy { it.envId to it.nodeId }
        if (uniqueCandidates.isEmpty()) {
            return emptyList()
        }

        // 创作流目前要按环境系统过滤，创作流也要按权限过滤
        var createCandidates = uniqueCandidates.filter {
            it.envType == EnvType.CREATE.name
        }
        val createNodeMap = if (createCandidates.isEmpty()) {
            emptyMap()
        } else {
            if (checkNodePermission) {
                val permissionNodes = userId?.let {
                    listCreateNodeByPermission(it, projectId, nodePermission)
                } ?: emptySet()
                createCandidates = createCandidates.filter { it.nodeId in permissionNodes }
            }
            thirdPartyAgentDao.getAgentsByNodeIdsOrEmpty(
                dslContext = dslContext,
                nodeIds = createCandidates.map { it.nodeId },
                projectId = projectId
            ).associateBy { it.nodeId }
        }

        val nodeMap = nodeDao.listByIds(
            dslContext = dslContext,
            projectId = projectId,
            nodeIds = uniqueCandidates.map { it.nodeId }.toSet()
        ).associateBy { it.nodeId }

        return uniqueCandidates.filter {
            val node = nodeMap[it.nodeId] ?: return@filter false
            node.nodeType == it.nodeType?.name && if (it.envType == EnvType.CREATE.name) {
                val agent = createNodeMap[it.nodeId] ?: return@filter false
                // 创作流按环境系统过滤（未设置系统的环境不匹配任何节点）；环境限定了节点类型时，节点归类也要一致
                agent.os == it.os && CreateEnvType.accepts(
                    it.nodeSource,
                    AgentProps.getSourceFromRecord(agent.agentProps)
                )
            } else {
                true
            }
        }.map {
            EnvNode(envId = it.envId, nodeId = it.nodeId, enableNode = it.enableNode)
        }
    }

    private data class EnvNodeCandidate(
        val envId: Long,
        val nodeId: Long,
        val enableNode: Boolean,
        val nodeType: NodeType?,
        val os: String?,
        val envType: String?,
        // 创作流环境限定的节点类型，为空表示不限制
        val nodeSource: String?
    )

    fun fetchAllNodeEnvList(
        userId: String,
        projectId: String?,
        workspaceName: String,
        noCheckPerm: Boolean
    ): List<EnvData> {
        val agent = thirdPartyAgentDao.getAgentByWorkspaceName(
            dslContext = dslContext,
            projectId = projectId,
            workspaceNames = listOf(workspaceName)
        ).firstOrNull()
        if (agent == null) {
            return emptyList()
        }
        if (agent.nodeId == null) {
            return emptyList()
        }
        val realProjectId = projectId ?: agent.projectId
        val agentHashId = HashUtil.encodeLongId(agent.id)
        // 与节点详情的环境归属同一规则：静态和动态环境都按系统、节点类型匹配，动态环境同键 OR、不同键 AND
        val memberEnvIds = envDao.fetchEnvMembershipsByNode(
            dslContext = dslContext,
            projectId = realProjectId,
            nodeId = agent.nodeId,
            nodeType = NodeType.CREATE,
            os = agent.os,
            nodeSource = AgentProps.getSourceFromRecord(agent.agentProps)
        )
        val result = mutableListOf<EnvData>()
        // 仅数字分身节点归属该系统的预置环境，管理员权限校验保持不变。
        if (isDigitalTwinAgent(agent) &&
            authProjectApi.checkProjectManager(userId, pipelineAuthServiceCode, realProjectId)
        ) {
            val os = OS.parse(agent.os)
            if (os != null) {
                result.add(
                    EnvData(
                        hashId = AllCreateNodeEnv.hashId(os),
                        name = AllCreateNodeEnv.name(os),
                        agentHashId = agentHashId,
                        projectId = agent.projectId
                    )
                )
            }
        }
        if (memberEnvIds.isEmpty()) {
            return result
        }
        var permissionEnvList: List<Long>? = null
        if (!noCheckPerm) {
            permissionEnvList = environmentPermissionService.listEnvByPermissions(
                userId,
                realProjectId,
                setOf(AuthPermission.USE)
            )[AuthPermission.USE]?.map { HashUtil.decodeIdToLong(it) }
            if (permissionEnvList.isNullOrEmpty()) {
                logger.info("fetchAllNodeEnvList $realProjectId|$workspaceName no permission use env")
                return result
            }
        }
        val envIds = if (noCheckPerm) memberEnvIds else memberEnvIds.filter { it in permissionEnvList!! }
        logger.debug("fetchAllNodeEnvList $realProjectId|$workspaceName can use $envIds")
        result.addAll(
            envDao.list(
                dslContext = dslContext,
                projectId = realProjectId,
                envName = null,
                envTypeList = listOf(EnvType.CREATE.name),
                envIds = envIds
            ).map {
                EnvData(
                    hashId = HashUtil.encodeLongId(it.envId),
                    name = it.envName,
                    agentHashId = agentHashId,
                    projectId = it.projectId
                )
            })
        return result
    }

    // 查询节点所属的环境
    fun fetchNodeEnvs(projectId: String, nodeId: Long, tagValueIds: List<Long>?): List<NodeTagAndEnvItem> {
        // 静态环境
        val envIdMaps = envNodeDao.listNodeIds(
            dslContext = dslContext,
            projectId = projectId,
            nodeIds = listOf(nodeId)
        ).associate { it.envId to EnvNodeType.NODE }.toMutableMap()
        // 动态环境
        if (!tagValueIds.isNullOrEmpty()) {
            envIdMaps.putAll(
                envTagDao.fetchTagEnvByTagValueIds(dslContext, projectId, tagValueIds).associateWith { EnvNodeType.TAG }
            )
        }
        if (envIdMaps.isEmpty()) {
            return emptyList()
        }
        return envDao.list(dslContext, projectId, envIds = envIdMaps.keys).map {
            NodeTagAndEnvItem(it.envName, envIdMaps[it.envId] ?: EnvNodeType.NODE)
        }
    }

    /**
     * 获取项目下环境数量。
     * 创作模式下 CREATE 为创作环境总数（保持兼容），另按 [CreateEnvType] 返回数字分身、云桌面环境数量，
     * 子类口径与环境列表按 nodeSource 筛选一致；NODE_SOURCE 为空的存量环境只计入 CREATE 总数。
     */
    fun getEnvCount(projectId: String, createEnv: Boolean?): Map<String, Int> {
        if (createEnv != true) {
            return envDao.fetchEnvTypeCount(dslContext, projectId, false).filterKeys { it != EnvType.CREATE.name }
        }
        val sourceCount = envDao.fetchCreateEnvSourceCount(dslContext, projectId)
        val result = LinkedHashMap<String, Int>()
        val total = sourceCount.values.sum()
        // 与原逻辑一致：没有创作环境时不返回 CREATE 键
        if (total > 0) {
            result[EnvType.CREATE.name] = total
        }
        // 子类数量始终返回，便于前端直接展示 0
        CreateEnvType.values().forEach { result[it.name] = sourceCount[it.name] ?: 0 }
        return result
    }

    fun checkEnvPermission(
        userId: String,
        projectId: String,
        envId: Long,
        permission: AuthPermission
    ): Boolean {
        return environmentPermissionService.checkEnvPermission(userId, projectId, envId, permission)
    }

    /**
     * 环境记录转换为 EnvWithPermission，统一处理 TEST 类型兼容和节点类型解析。
     * @param withOs 按名称搜索、按名称查询和 format 系列接口历史上不返回系统，传 false 保持原有返回
     */
    private fun TEnvRecord.toEnvWithPermission(
        withOs: Boolean = true,
        nodeCount: Int? = null,
        tags: List<NodeTag>? = null,
        canEdit: Boolean? = null,
        canDelete: Boolean? = null,
        canUse: Boolean? = null,
        projectName: String? = null
    ) = EnvWithPermission(
        envHashId = HashUtil.encodeLongId(envId),
        name = envName,
        desc = envDesc,
        envType = if (envType == EnvType.TEST.name) EnvType.DEV.name else envType, // 兼容性代码
        nodeSource = CreateEnvType.parse(nodeSource),
        envNodeType = envNodeType,
        os = if (withOs) OS.parse(os) else null,
        nodeCount = nodeCount,
        tags = tags,
        envVars = jacksonObjectMapper().readValue(envVars),
        createdUser = createdUser,
        createdTime = createdTime.timestamp(),
        updatedUser = updatedUser,
        updatedTime = updatedTime.timestamp(),
        canEdit = canEdit,
        canDelete = canDelete,
        canUse = canUse,
        projectName = projectName
    )

    companion object {
        private val logger = LoggerFactory.getLogger(EnvService::class.java)
        private const val ENABLE_NODE_UPDATE_CHUNK_SIZE = 200

        /** 创作节点可被环境选用的 Agent 状态，与 ThirdPartyAgentDao.fetchCreateAgent 的筛选保持一致 */
        private val CREATE_ENV_AGENT_STATUS =
            setOf(AgentStatus.IMPORT_OK.status, AgentStatus.IMPORT_EXCEPTION.status)

        /** [fetchEnvFirstAgentHashId] 顺着节点表往下找第一台构建机时，每页扫描的节点数 */
        private const val FIRST_AGENT_SCAN_PAGE_SIZE = 20
    }
}
