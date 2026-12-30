package com.tencent.devops.process.yaml.transfer

import com.github.benmanes.caffeine.cache.Caffeine
import com.tencent.devops.auth.api.service.ServiceProjectAuthResource
import com.tencent.devops.common.api.enums.RepositoryConfig
import com.tencent.devops.common.api.enums.RepositoryType
import com.tencent.devops.common.auth.api.pojo.BkAuthGroupAndUserList
import com.tencent.devops.common.client.Client
import com.tencent.devops.common.client.ClientTokenService
import com.tencent.devops.common.pipeline.enums.ChannelCode
import com.tencent.devops.common.pipeline.pojo.setting.RuntimeResource
import com.tencent.devops.common.pipeline.type.BuildType
import com.tencent.devops.dispatch.docker.api.service.ServiceDockerResourceConfigResource
import com.tencent.devops.dispatch.docker.pojo.resource.UserDockerResourceOptionsVO
import com.tencent.devops.environment.api.ServiceEnvironmentResource
import com.tencent.devops.environment.api.thirdpartyagent.ServiceThirdPartyAgentResource
import com.tencent.devops.environment.pojo.EnvWithPermission
import com.tencent.devops.environment.pojo.enums.CreateEnvType
import com.tencent.devops.process.api.service.ServicePipelineGroupResource
import com.tencent.devops.process.api.service.ServicePipelineResource
import com.tencent.devops.process.api.service.ServicePipelineSettingResource
import com.tencent.devops.process.pojo.classify.PipelineGroup
import com.tencent.devops.process.pojo.classify.PipelineLabel
import com.tencent.devops.process.yaml.v3.models.job.JobRunsOnPoolType
import com.tencent.devops.repository.api.ServiceRepositoryResource
import com.tencent.devops.repository.pojo.Repository
import com.tencent.devops.store.api.atom.ServiceMarketAtomResource
import com.tencent.devops.store.api.image.ServiceStoreImageResource
import com.tencent.devops.store.pojo.atom.ElementThirdPartySearchParam
import com.tencent.devops.store.pojo.atom.GetAtomInputPropsRequest
import com.tencent.devops.store.pojo.image.response.ImageDetail
import org.apache.commons.lang3.StringUtils
import org.json.JSONObject
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.stereotype.Service
import java.util.concurrent.TimeUnit

@Service
class TransferCacheService @Autowired constructor(
    private val client: Client,
    private val tokenService: ClientTokenService,
    private val workspaceAgentTransferService: WorkspaceAgentTransferService
) {
    companion object {
        private val logger = LoggerFactory.getLogger(TransferCacheService::class.java)
    }

    private val atomDefaultValueCache = Caffeine.newBuilder()
        .maximumSize(1000)
        .expireAfterWrite(10, TimeUnit.MINUTES)
        .build<String, JSONObject> { key ->
            kotlin.runCatching {
                val (atomCode, version) = key.split("@")
                val res = client.get(ServiceMarketAtomResource::class)
                    .getAtomsDefaultValue(ElementThirdPartySearchParam(atomCode, version)).data ?: emptyMap()
                JSONObject(res)
            }.onFailure { logger.warn("get $key default value error.", it) }.getOrNull() ?: JSONObject()
        }
    private val storeImageInfoCache = Caffeine.newBuilder()
        .maximumSize(1000)
        .expireAfterWrite(10, TimeUnit.MINUTES)
        .build<String, ImageDetail?> { key ->
            kotlin.runCatching {
                val (userId, imageCode, imageVersion, tenantId) = key.split("@@")
                client.get(ServiceStoreImageResource::class)
                    .getImagesByCodeAndVersion(
                        userId = userId,
                        tenantId = if (StringUtils.isBlank(tenantId)) null else tenantId,
                        imageCode = imageCode,
                        version = imageVersion
                    ).data
            }.onFailure { logger.warn("get $key ImageInfoByCodeAndVersion value error.", it) }.getOrNull()
        }
    private val projectGroupAndUsersCache = Caffeine.newBuilder()
        .maximumSize(1000)
        .expireAfterWrite(10, TimeUnit.MINUTES)
        .build<String, List<BkAuthGroupAndUserList>?> { key ->
            kotlin.runCatching {
                client.get(ServiceProjectAuthResource::class)
                    .getProjectGroupAndUserList(
                        token = tokenService.getSystemToken(),
                        projectCode = key
                    ).data
            }.onFailure { logger.warn("get $key ProjectGroupAndUserList error.", it) }.getOrNull()
        }
    private val pipelineLabel = Caffeine.newBuilder()
        .maximumSize(1000)
        .expireAfterWrite(10, TimeUnit.MINUTES)
        .build<String, List<PipelineGroup>?> { key ->
            kotlin.runCatching {
                val (userId, projectId) = key.split("@@")
                client.get(ServicePipelineGroupResource::class)
                    .getGroups(userId, projectId)
                    .data
            }.onFailure { logger.warn("get $key pipeline label value error.", it) }.getOrNull()
        }
    private val pipelineLabelIdCache = Caffeine.newBuilder()
        .maximumSize(1000)
        .expireAfterWrite(10, TimeUnit.MINUTES)
        .build<String, PipelineLabel?> { key ->
            runCatching {
                val (projectId, labelId) = key.split("@@")
                client.get(ServicePipelineGroupResource::class)
                    .getLabel(projectId, labelId)
                    .data
            }.onFailure { logger.warn("get $key pipeline label id value error.", it) }.getOrNull()
        }
    private val gitRepository = Caffeine.newBuilder()
        .maximumSize(1000)
        .expireAfterWrite(10, TimeUnit.MINUTES)
        .build<String, Repository?> { key ->
            kotlin.runCatching {
                val (projectId, type, value) = key.split("@@")
                val repositoryType = RepositoryType.valueOf(type)
                val config = RepositoryConfig(
                    if (repositoryType == RepositoryType.ID) value else null,
                    if (repositoryType == RepositoryType.NAME) value else null,
                    RepositoryType.valueOf(type)
                )
                client.get(ServiceRepositoryResource::class)
                    .get(projectId, config.getURLEncodeRepositoryId(), config.repositoryType)
                    .data
            }.onFailure { logger.warn("get $key git repository error.") }.getOrNull()
        }
    private val pipelineRemoteToken = Caffeine.newBuilder()
        .maximumSize(1000)
        .expireAfterWrite(10, TimeUnit.MINUTES)
        .build<String, String?> { key ->
            kotlin.runCatching {
                val (userId, projectId, pipelineId) = key.split("@@")
                client.get(ServicePipelineResource::class)
                    .generateRemoteToken(userId, projectId, pipelineId)
                    .data?.token
            }.onFailure { logger.warn("get $key remote token value error.", it) }.getOrNull()
        }
    private val thirdPartyAgent = Caffeine.newBuilder()
        .maximumSize(1000)
        .expireAfterWrite(1, TimeUnit.MINUTES)
        .build<String, String?> { key ->
            kotlin.runCatching {
                val (poolType, userId, projectId, value) = key.split("@@")
                when (poolType) {
                    JobRunsOnPoolType.ENV_ID.name -> {
                        client.get(ServiceEnvironmentResource::class)
                            .get(userId, projectId, value)
                            .data?.name
                    }

                    JobRunsOnPoolType.AGENT_ID.name -> {
                        client.get(ServiceThirdPartyAgentResource::class)
                            .getAgentDetail(userId, projectId, value)
                            .data?.displayName
                    }

                    else -> null
                }
            }.onFailure { logger.warn("get $key thirdPartyAgent value error.", it) }.getOrNull()
        }

    private val dockerResource = Caffeine.newBuilder()
        .maximumSize(1000)
        .expireAfterWrite(1, TimeUnit.MINUTES)
        .build<String, UserDockerResourceOptionsVO?> { key ->
            kotlin.runCatching {
                val (userId, projectId, buildType) = key.split("@@")
                client.get(ServiceDockerResourceConfigResource::class)
                    .getDockerResourceConfigList(userId, projectId, buildType)
                    .data
            }.onFailure { logger.warn("get $key dockerResource value error.", it) }.getOrNull()
        }

    private val agentToWorkspace = Caffeine.newBuilder()
        .maximumSize(1000)
        .expireAfterWrite(1, TimeUnit.MINUTES)
        .build<String, String?> { key ->
            kotlin.runCatching {
                val (userId, projectId, agentHashId) = key.split("@@")
                workspaceAgentTransferService.getWorkspaceNameByAgent(userId, projectId, agentHashId)
            }.onFailure { logger.warn("get $key workspaceName by agent error.", it) }.getOrNull()
        }

    private val workspaceToAgent = Caffeine.newBuilder()
        .maximumSize(1000)
        .expireAfterWrite(1, TimeUnit.MINUTES)
        .build<String, String?> { key ->
            kotlin.runCatching {
                val (userId, projectId, workspaceName) = key.split("@@")
                workspaceAgentTransferService.getAgentByWorkspaceName(userId, projectId, workspaceName)
            }.onFailure { logger.warn("get $key agentHashId by workspace error.", it) }.getOrNull()
        }

    fun getAtomDefaultValue(key: String) = atomDefaultValueCache.get(key) ?: JSONObject()

    /**
     * 一次性批量获取插件参数定义（task.json 的 input 部分）。
     *
     * process 侧不缓存插件数据，每次需要时发一次批量请求由 store 侧返回（store 侧有 Redis 缓存）。
     *
     * @param params 本次需要的插件（插件标识 + 版本）。
     * @return key 为「插件标识@版本」，value 中 key 为参数名，value 为该参数的完整定义。
     */
    fun getAtomInputProps(params: List<ElementThirdPartySearchParam>): Map<String, Map<String, Any>> {
        if (params.isEmpty()) return emptyMap()

        return kotlin.runCatching {
            client.get(ServiceMarketAtomResource::class).getAtomInputProps(GetAtomInputPropsRequest(params)).data
        }.onFailure {
            logger.error("get atom input props error, size:${params.size}", it)
        }.getOrNull() ?: emptyMap()
    }

    fun getStoreImageDetail(userId: String, imageCode: String, imageVersion: String?, tenantId: String? = null) =
        storeImageInfoCache.get("$userId@@$imageCode@@${imageVersion ?: ""}@@${tenantId ?: ""}")

    fun getProjectGroupAndUsers(projectId: String) = projectGroupAndUsersCache.get(projectId)

    fun getPipelineLabel(userId: String, projectId: String) = pipelineLabel.get("$userId@@$projectId")

    fun getPipelineLabelById(projectId: String, labelId: String): PipelineLabel? =
        pipelineLabelIdCache.get("$projectId@@$labelId")

    fun getGitRepository(projectId: String, repositoryType: RepositoryType, value: String) =
        gitRepository.get("$projectId@@${repositoryType.name}@@$value")

    fun getPipelineRemoteToken(userId: String, projectId: String, pipelineId: String) =
        pipelineRemoteToken.get("$userId@@$projectId@@$pipelineId")

    fun getThirdPartyAgent(poolType: JobRunsOnPoolType, userId: String, projectId: String, value: String?): String? {
        if (value == null) return null
        return thirdPartyAgent.get("${poolType.name}@@$userId@@$projectId@@$value")
    }

    fun getDockerResource(userId: String, projectId: String, buildType: BuildType) =
        dockerResource.get("$userId@@$projectId@@${buildType.name}")

    fun getWorkspaceByAgentHashId(userId: String, projectId: String, agentHashId: String): String? =
        agentToWorkspace.get("$userId@@$projectId@@$agentHashId")

    fun getAgentHashIdByWorkspace(userId: String, projectId: String, workspaceName: String): String? =
        workspaceToAgent.get("$userId@@$projectId@@$workspaceName")

    /**
     * 按环境 hashId 取环境。保存时调用，不缓存。
     * 查不到或环境服务暂时失败时返回 null，调用方保留 YAML 里已写的 id，不中断保存。
     */
    fun findEnvByHashId(userId: String, projectId: String, envHashId: String): RuntimeEnvRef? {
        if (projectId.isBlank() || envHashId.isBlank()) return null
        return runCatching {
            client.get(ServiceEnvironmentResource::class).get(
                userId = userId,
                projectId = projectId,
                envHashId = envHashId,
                checkPermission = false
            ).data?.toRuntimeEnvRef()
        }.onFailure { logger.warn("get env by hashId failed. projectId=$projectId, envHashId=$envHashId", it) }
            .getOrNull()
    }

    /**
     * 按环境名取环境。保存时调用，不缓存：环境改名后必须立刻对上新的 id。
     * 查不到或环境服务暂时失败时返回 null；仅 pool-name 路径下调用方会拒绝保存，避免沿用旧 id。
     */
    fun findEnvByName(userId: String, projectId: String, envName: String): RuntimeEnvRef? {
        if (projectId.isBlank() || envName.isBlank()) return null
        return runCatching {
            client.get(ServiceEnvironmentResource::class).getByName(
                userId = userId,
                projectId = projectId,
                envName = envName,
                checkPermission = false
            ).data?.toRuntimeEnvRef()
        }.onFailure { logger.warn("get env by name failed. projectId=$projectId, envName=$envName", it) }
            .getOrNull()
    }

    /**
     * 取流水线当前已保存的运行资源。保存时调用，不缓存。
     * 供 YAML 侧沿用用户在 UI 上选过的运行资源类型，`pool-id` / `pool-name` 本身不带类型。
     */
    fun findSavedRuntimeResource(
        projectId: String,
        pipelineId: String,
        channelCode: ChannelCode
    ): RuntimeResource? {
        if (projectId.isBlank() || pipelineId.isBlank()) return null
        return runCatching {
            client.get(ServicePipelineSettingResource::class).getPipelineSetting(
                projectId = projectId,
                pipelineId = pipelineId,
                channelCode = channelCode
            ).data?.runtimeResource()
        }.onFailure {
            logger.warn("get saved runtime resource failed. projectId=$projectId, pipelineId=$pipelineId", it)
        }.getOrNull()
    }
}

/** 保存运行资源时反查到的环境，只保留回写设置需要的字段 */
data class RuntimeEnvRef(
    val envHashId: String,
    val name: String,
    /** 环境限定的节点类型，存量环境未限定时为空 */
    val nodeSource: CreateEnvType?
)

private fun EnvWithPermission.toRuntimeEnvRef(): RuntimeEnvRef? {
    val hashId = envHashId.takeIf { it.isNotBlank() } ?: return null
    return RuntimeEnvRef(envHashId = hashId, name = name, nodeSource = nodeSource)
}
