package com.tencent.devops.process.trigger.pac

import com.tencent.devops.common.api.constant.coerceAtMaxLength
import com.tencent.devops.common.api.enums.RepositoryType
import com.tencent.devops.common.client.Client
import com.tencent.devops.common.pipeline.pojo.pac.PipelineYamlConfig
import com.tencent.devops.common.pipeline.pojo.pac.PipelineYamlGroupNaming
import com.tencent.devops.common.pipeline.pojo.pac.PipelineYamlNotice
import com.tencent.devops.common.pipeline.pojo.pac.PipelineYamlNoticeIf
import com.tencent.devops.common.pipeline.pojo.pac.PipelineYamlNoticeType
import com.tencent.devops.common.pipeline.pojo.pac.PipelineYamlPermissionMode
import com.tencent.devops.common.web.utils.I18nUtil
import com.tencent.devops.process.constant.PacMessageCode
import com.tencent.devops.process.dao.yaml.PipelineYamlConfigDao
import com.tencent.devops.process.pac.PipelineYamlCommonService
import com.tencent.devops.process.pojo.pac.PipelineYamlConfigInfo
import com.tencent.devops.process.pojo.pac.PipelineYamlConfigItem
import com.tencent.devops.process.pojo.pac.PipelineYamlConfigStatus
import com.tencent.devops.process.pojo.pac.PipelineYamlConfigVo
import com.tencent.devops.process.pojo.pac.PipelineYamlGroupVo
import com.tencent.devops.process.pojo.pac.PipelineYamlNoticeVo
import com.tencent.devops.process.pojo.trigger.PipelineTransferFailed
import com.tencent.devops.process.pojo.trigger.PipelineTriggerValidateDetail
import com.tencent.devops.process.trigger.pac.common.Constansts
import com.tencent.devops.process.yaml.pac.PipelineYamlConfigParser
import com.tencent.devops.process.yaml.transfer.PipelineTransferException
import com.tencent.devops.process.yaml.transfer.PipelineTransferValidateDetail
import com.tencent.devops.repository.api.ServiceRepositoryResource
import com.tencent.devops.repository.pojo.Repository
import com.tencent.devops.scm.api.pojo.repository.git.GitScmServerRepository
import com.tencent.devops.scm.utils.code.git.GitUtils
import org.jooq.DSLContext
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service

/**
 * PAC代码库配置,对应默认分支上的.ci/.bkci-pac.yml
 */
@Service
class PipelineYamlConfigService(
    private val dslContext: DSLContext,
    private val pipelineYamlConfigDao: PipelineYamlConfigDao,
    private val pipelineYamlCommonService: PipelineYamlCommonService,
    private val client: Client
) {

    companion object {
        private val logger = LoggerFactory.getLogger(PipelineYamlConfigService::class.java)
        private const val DEFAULT_RECEIVER = "\${{pac.committer}}"
        private const val GROUP_NAME_MAX_LENGTH = 255

        /**
         * 流水线组展示名:配置文件中配置的组名,未配置时根目录为代码库别名,子目录为{别名}-{子目录名}
         */
        fun getGroupDisplayName(
            groupNaming: PipelineYamlGroupNaming?,
            aliasName: String,
            directory: String
        ): String {
            return groupNaming?.groups?.find { it.directory == directory }?.name
                ?: getDefaultGroupName(aliasName = aliasName, directory = directory)
        }

        fun getDefaultGroupName(aliasName: String, directory: String): String {
            return if (directory == Constansts.ciFileDirectoryName) {
                aliasName
            } else {
                "$aliasName-${directory.removePrefix("${Constansts.ciFileDirectoryName}/")}"
            }.coerceAtMaxLength(GROUP_NAME_MAX_LENGTH)
        }
    }

    /**
     * 解析并保存配置,解析失败时保留上一次解析成功的配置,记录失败原因后抛出[PipelineTransferException]
     */
    fun save(
        projectId: String,
        repoHashId: String,
        content: String
    ) {
        val result = PipelineYamlConfigParser.parse(content)
        val config = result.config ?: saveParseFailed(
            projectId = projectId,
            repoHashId = repoHashId,
            errors = result.errors
        )
        pipelineYamlConfigDao.saveParseSuccess(
            dslContext = dslContext,
            projectId = projectId,
            repoHashId = repoHashId,
            config = config
        )
    }

    /**
     * 记录解析失败原因,保留上一次解析成功的配置
     */
    private fun saveParseFailed(
        projectId: String,
        repoHashId: String,
        errors: List<PipelineTransferValidateDetail>
    ): Nothing {
        logger.info("pac config parse failed|$projectId|$repoHashId|$errors")
        pipelineYamlConfigDao.saveParseFailed(
            dslContext = dslContext,
            projectId = projectId,
            repoHashId = repoHashId,
            errors = PipelineTransferFailed(
                errorCode = PacMessageCode.ERROR_PAC_CONFIG_PARSE_FAILED,
                details = errors.map {
                    PipelineTriggerValidateDetail(messageCode = it.messageCode, params = it.params)
                }
            )
        )
        throw PipelineTransferException(
            errorCode = PacMessageCode.ERROR_PAC_CONFIG_PARSE_FAILED,
            validateDetails = errors
        )
    }

    /**
     * 删除配置,返回是否存在被删除的配置
     */
    fun delete(projectId: String, repoHashId: String): Boolean {
        return pipelineYamlConfigDao.delete(dslContext = dslContext, projectId = projectId, repoHashId = repoHashId) > 0
    }

    fun get(projectId: String, repoHashId: String): PipelineYamlConfigInfo? {
        return pipelineYamlConfigDao.get(dslContext = dslContext, projectId = projectId, repoHashId = repoHashId)
    }

    /**
     * 当前生效的配置,解析失败时为上一次解析成功的配置,未配置的字段为null
     */
    fun getConfig(projectId: String, repoHashId: String): PipelineYamlConfig {
        return get(projectId = projectId, repoHashId = repoHashId)?.config ?: PipelineYamlConfig()
    }

    fun getPermissionMode(projectId: String, repoHashId: String): PipelineYamlPermissionMode {
        return getConfig(projectId = projectId, repoHashId = repoHashId).permissionMode
            ?: PipelineYamlPermissionMode.DEFAULT
    }

    fun getYamlConfigVo(projectId: String, repoHashId: String): PipelineYamlConfigVo {
        val repository = client.get(ServiceRepositoryResource::class).get(
            projectId = projectId,
            repositoryId = repoHashId,
            repositoryType = RepositoryType.ID
        ).data!!
        val configInfo = get(projectId = projectId, repoHashId = repoHashId)
        val config = configInfo?.config ?: PipelineYamlConfig()
        val status = configInfo?.status ?: PipelineYamlConfigStatus.NOT_CONFIGURED
        val notices = config.notices ?: emptyList()
        return PipelineYamlConfigVo(
            status = status,
            useDefault = status == PipelineYamlConfigStatus.PARSE_FAILED &&
                config.notices == null && config.permissionMode == null && config.groupNaming == null,
            filePath = Constansts.ciConfigFilePath,
            fileUrl = getFileUrl(projectId = projectId, repository = repository),
            errors = configInfo?.errors?.details?.map {
                I18nUtil.getCodeLanMessage(messageCode = it.messageCode, params = it.params?.toTypedArray())
            } ?: emptyList(),
            permissionMode = config.permissionMode?.let { PipelineYamlConfigItem.ofConfigFile(it) }
                ?: PipelineYamlConfigItem.ofDefault(PipelineYamlPermissionMode.DEFAULT),
            failureNotices = notices.filter { it.ifField == PipelineYamlNoticeIf.FAILURE }
                .flatMap { it.toNoticeVos(failure = true) },
            successNotices = notices.filter { it.ifField == PipelineYamlNoticeIf.SUCCESS }
                .flatMap { it.toNoticeVos(failure = false) },
            groups = config.groupNaming?.groups?.map { PipelineYamlGroupVo(directory = it.directory, name = it.name) }
                ?: emptyList()
        )
    }

    private fun getFileUrl(projectId: String, repository: Repository): String? {
        return try {
            val serverRepository = pipelineYamlCommonService.getServiceRepository(
                projectId = projectId,
                repository = repository
            ) as? GitScmServerRepository ?: return null
            val defaultBranch = serverRepository.defaultBranch ?: return null
            "${serverRepository.httpUrl.removeSuffix(".git")}/blob/" +
                "${GitUtils.urlEncodePathSegment(defaultBranch)}/${GitUtils.urlEncodePath(Constansts.ciConfigFilePath)}"
        } catch (ignored: Exception) {
            logger.warn("fail to get pac config file url|$projectId|${repository.repoHashId}", ignored)
            null
        }
    }

    private fun PipelineYamlNotice.toNoticeVos(failure: Boolean): List<PipelineYamlNoticeVo> {
        return types.map { type ->
            PipelineYamlNoticeVo(
                type = type,
                receivers = if (type == PipelineYamlNoticeType.WEWORK_MESSAGE) {
                    receivers?.let { PipelineYamlConfigItem.ofConfigFile(it) }
                        ?: PipelineYamlConfigItem.ofDefault(listOf(DEFAULT_RECEIVER))
                } else {
                    null
                },
                chatIds = if (type == PipelineYamlNoticeType.WEWORK_CHAT) chatIds ?: emptyList() else null,
                content = content?.let { PipelineYamlConfigItem.ofConfigFile<String?>(it) }
                    ?: PipelineYamlConfigItem.ofDefault(null),
                includeFailureTypes = if (failure) {
                    includeFailureTypes?.ifEmpty { null }?.let { PipelineYamlConfigItem.ofConfigFile(it) }
                        ?: PipelineYamlConfigItem.ofDefault(emptyList())
                } else {
                    null
                }
            )
        }
    }
}
