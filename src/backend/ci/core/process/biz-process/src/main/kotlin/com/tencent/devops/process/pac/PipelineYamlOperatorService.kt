package com.tencent.devops.process.pac

import com.tencent.devops.auth.api.service.ServiceResourceMemberResource
import com.tencent.devops.common.api.exception.ErrorCodeException
import com.tencent.devops.common.auth.api.AuthPermission
import com.tencent.devops.common.auth.api.AuthResourceType
import com.tencent.devops.common.auth.api.pojo.BkAuthGroup
import com.tencent.devops.common.client.Client
import com.tencent.devops.common.client.ClientTokenService
import com.tencent.devops.common.pipeline.pojo.pac.PipelineYamlPermissionMode
import com.tencent.devops.process.constant.PacMessageCode
import com.tencent.devops.process.permission.PipelinePermissionService
import com.tencent.devops.process.permission.template.PipelineTemplatePermissionService
import com.tencent.devops.process.pojo.pipeline.PipelineYamlDeployReq
import com.tencent.devops.process.trigger.pac.PipelineYamlConfigService
import com.tencent.devops.project.pojo.ProjectCreateUserInfo
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.stereotype.Service

/**
 * PAC流水线和模板的操作身份,按代码库配置文件的permission.mode决定创建、更新时用YAML提交人还是代码库授权人
 *
 * - fallback: 提交人有权限时用提交人,否则退回授权人,不放权
 * - committer: 用提交人,权限不足时补齐单条资源的权限:更新时加入编辑者组,创建时由授权人创建后再加入拥有者组
 * - authorizer: 始终用授权人
 *
 * 退回授权人而授权人也无权限,或committer模式下没有提交人、权限补齐失败时,本次同步失败
 */
@Service
class PipelineYamlOperatorService @Autowired constructor(
    private val pipelineYamlConfigService: PipelineYamlConfigService,
    private val pipelinePermissionService: PipelinePermissionService,
    private val pipelineTemplatePermissionService: PipelineTemplatePermissionService,
    private val client: Client,
    private val clientTokenService: ClientTokenService
) {

    /**
     * 创建流水线或模板时的操作身份
     *
     * @return first为创建人;second为创建后需要加入拥有者组的YAML提交人,不需要时为null
     */
    fun getCreator(
        authUser: String,
        projectId: String,
        isTemplate: Boolean,
        request: PipelineYamlDeployReq
    ): Pair<String, String?> {
        val mode = pipelineYamlConfigService.getPermissionMode(projectId = projectId, repoHashId = request.repoHashId)
        val author = request.author?.takeIf { it.isNotBlank() }
        val authorHasPermission = { userId: String ->
            hasPermission(
                userId = userId,
                projectId = projectId,
                resourceId = null,
                isTemplate = isTemplate,
                permission = AuthPermission.CREATE
            )
        }
        val checkAuthorizer = {
            checkAuthorizerPermission(
                authUser = authUser,
                projectId = projectId,
                resourceId = null,
                isTemplate = isTemplate,
                permission = AuthPermission.CREATE
            )
        }
        return when (mode) {
            PipelineYamlPermissionMode.AUTHORIZER -> {
                checkAuthorizer()
                Pair(authUser, null)
            }

            PipelineYamlPermissionMode.FALLBACK -> {
                if (author != null && authorHasPermission(author)) {
                    Pair(author, null)
                } else {
                    checkAuthorizer()
                    Pair(authUser, null)
                }
            }

            PipelineYamlPermissionMode.COMMITTER -> {
                val committer = author ?: throw grantPermissionFailed(null)
                if (authorHasPermission(committer)) {
                    Pair(committer, null)
                } else {
                    // 提交人无创建权限,由授权人创建后再把提交人加入拥有者组
                    checkAuthorizer()
                    Pair(authUser, committer.takeIf { it != authUser })
                }
            }
        }
    }

    /**
     * 更新流水线或模板时的操作身份
     *
     * @return 更新人
     */
    fun getUpdater(
        authUser: String,
        projectId: String,
        pipelineId: String,
        isTemplate: Boolean,
        request: PipelineYamlDeployReq
    ): String {
        val mode = pipelineYamlConfigService.getPermissionMode(projectId = projectId, repoHashId = request.repoHashId)
        val author = request.author?.takeIf { it.isNotBlank() }
        val authorHasPermission = { userId: String ->
            hasPermission(
                userId = userId,
                projectId = projectId,
                resourceId = pipelineId,
                isTemplate = isTemplate,
                permission = AuthPermission.EDIT
            )
        }
        val checkAuthorizer = {
            checkAuthorizerPermission(
                authUser = authUser,
                projectId = projectId,
                resourceId = pipelineId,
                isTemplate = isTemplate,
                permission = AuthPermission.EDIT
            )
        }
        return when (mode) {
            PipelineYamlPermissionMode.AUTHORIZER -> {
                checkAuthorizer()
                authUser
            }

            PipelineYamlPermissionMode.FALLBACK -> {
                if (author != null && authorHasPermission(author)) {
                    author
                } else {
                    checkAuthorizer()
                    authUser
                }
            }

            PipelineYamlPermissionMode.COMMITTER -> {
                val committer = author ?: throw grantPermissionFailed(null)
                if (!authorHasPermission(committer) && !grant(
                        userId = committer,
                        projectId = projectId,
                        resourceId = pipelineId,
                        isTemplate = isTemplate,
                        group = BkAuthGroup.EDITOR
                    )
                ) {
                    throw grantPermissionFailed(committer)
                }
                committer
            }
        }
    }

    /**
     * 授权人创建后,把YAML提交人加入拥有者组,失败不影响已创建的流水线或模板
     */
    fun grantManager(userId: String, projectId: String, pipelineId: String, isTemplate: Boolean) {
        grant(
            userId = userId,
            projectId = projectId,
            resourceId = pipelineId,
            isTemplate = isTemplate,
            group = BkAuthGroup.RESOURCE_MANAGER
        )
    }

    /**
     * @param resourceId 流水线ID或模板ID,为null时校验项目级权限
     */
    private fun hasPermission(
        userId: String,
        projectId: String,
        resourceId: String?,
        isTemplate: Boolean,
        permission: AuthPermission
    ): Boolean {
        return when {
            isTemplate -> pipelineTemplatePermissionService.checkPipelineTemplatePermission(
                userId = userId,
                projectId = projectId,
                permission = permission,
                templateId = resourceId
            )

            resourceId == null -> pipelinePermissionService.checkPipelinePermission(
                userId = userId,
                projectId = projectId,
                permission = permission
            )

            else -> pipelinePermissionService.checkPipelinePermission(
                userId = userId,
                projectId = projectId,
                pipelineId = resourceId,
                permission = permission
            )
        }
    }

    private fun checkAuthorizerPermission(
        authUser: String,
        projectId: String,
        resourceId: String?,
        isTemplate: Boolean,
        permission: AuthPermission
    ) {
        val hasPermission = hasPermission(
            userId = authUser,
            projectId = projectId,
            resourceId = resourceId,
            isTemplate = isTemplate,
            permission = permission
        )
        if (!hasPermission) {
            throw ErrorCodeException(
                errorCode = PacMessageCode.ERROR_YAML_SYNC_AUTHORIZER_NO_PERMISSION,
                params = arrayOf(authUser)
            )
        }
    }

    /**
     * 把用户加入单条流水线或模板的用户组,不授予项目级权限
     */
    private fun grant(
        userId: String,
        projectId: String,
        resourceId: String,
        isTemplate: Boolean,
        group: BkAuthGroup
    ): Boolean {
        val resourceType = if (isTemplate) {
            AuthResourceType.PIPELINE_TEMPLATE
        } else {
            AuthResourceType.PIPELINE_DEFAULT
        }
        return try {
            client.get(ServiceResourceMemberResource::class).batchAddResourceGroupMembers(
                token = clientTokenService.getSystemToken(),
                projectCode = projectId,
                projectCreateUserInfo = ProjectCreateUserInfo(
                    createUserId = userId,
                    roleName = group.value,
                    roleId = null,
                    groupId = null,
                    userIds = listOf(userId),
                    resourceType = resourceType.value,
                    resourceCode = resourceId
                )
            ).data == true
        } catch (ignored: Exception) {
            logger.warn("Failed to grant yaml author permission|$projectId|$resourceId|$userId|$group", ignored)
            false
        }
    }

    private fun grantPermissionFailed(author: String?) = ErrorCodeException(
        errorCode = PacMessageCode.ERROR_YAML_SYNC_GRANT_PERMISSION_FAILED,
        params = arrayOf(author ?: "")
    )

    companion object {
        private val logger = LoggerFactory.getLogger(PipelineYamlOperatorService::class.java)
    }
}
