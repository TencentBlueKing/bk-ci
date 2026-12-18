package com.tencent.devops.process.trigger.pac

import com.tencent.devops.common.api.constant.CommonMessageCode
import com.tencent.devops.common.api.exception.ErrorCodeException
import com.tencent.devops.common.redis.RedisOperation
import com.tencent.devops.process.constant.PacMessageCode
import com.tencent.devops.process.trigger.event.PipelineYamlFileEvent
import com.tencent.devops.process.trigger.pac.listener.PipelineYamlChangeContext
import com.tencent.devops.process.trigger.pac.listener.PipelineYamlChangeManager
import com.tencent.devops.process.trigger.pac.pojo.PipelineYamlTriggerLock
import com.tencent.devops.process.trigger.pac.pojo.YamlPipelineActionType
import com.tencent.devops.process.trigger.pac.resource.PipelineYamlViewResourceClient
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service

/**
 * PAC代码库配置文件(.ci/.bkci-pac.yml)生命周期管理
 *
 * 配置文件只在默认分支生效,需在同步YAML文件之前同步执行,保证新配置对本次同步生效
 */
@Service
class PipelineYamlConfigManager(
    private val redisOperation: RedisOperation,
    private val pipelineYamlConfigService: PipelineYamlConfigService,
    private val pipelineYamlFileService: PipelineYamlFileService,
    private val pipelineYamlChangeManager: PipelineYamlChangeManager,
    private val pipelineYamlViewResourceClient: PipelineYamlViewResourceClient
) {
    companion object {
        private val logger = LoggerFactory.getLogger(PipelineYamlConfigManager::class.java)
    }

    /**
     * 创建或更新配置,已有配置记录为更新,否则为创建
     *
     * 解析失败时沿用上一次解析成功的配置,记录失败原因
     */
    fun createOrUpdateConfig(event: PipelineYamlFileEvent): Boolean {
        with(event) {
            logger.info(
                "[PAC_PIPELINE]|create or update pac config|$eventId|$projectId|$repoHashId|$ref|${commit?.commitId}"
            )
            val lock = PipelineYamlTriggerLock(
                redisOperation = redisOperation,
                projectId = projectId,
                repoHashId = repoHashId,
                filePath = filePath
            )
            val context = PipelineYamlChangeContext(
                projectId = projectId,
                filePath = filePath,
                eventId = eventId,
                actionType = YamlPipelineActionType.CONFIG_CREATE
            )
            return try {
                lock.lock()
                checkParam()
                if (pipelineYamlConfigService.get(projectId = projectId, repoHashId = repoHashId) != null) {
                    context.actionType = YamlPipelineActionType.CONFIG_UPDATE
                }
                val content = pipelineYamlFileService.getFileContent(
                    projectId = projectId,
                    path = filePath,
                    ref = commit!!.commitId,
                    authRepository = authRepository!!
                ) ?: throw ErrorCodeException(
                    errorCode = PacMessageCode.ERROR_PAC_CONFIG_FILE_NOT_FOUND,
                    params = arrayOf(filePath, commit!!.commitId)
                )
                pipelineYamlConfigService.save(
                    projectId = projectId,
                    repoHashId = repoHashId,
                    content = content.content
                )
                updateYamlView()
                pipelineYamlChangeManager.fireChangeSuccess(context = context)
                true
            } catch (ignored: Exception) {
                logger.warn(
                    "[PAC_PIPELINE]|Failed to create or update pac config|$eventId|$projectId|$repoHashId|$ref",
                    ignored
                )
                pipelineYamlChangeManager.fireChangeError(context = context, exception = ignored)
                false
            } finally {
                lock.unlock()
            }
        }
    }

    /**
     * 删除配置,恢复默认配置;原来没有配置时生效配置不变,不记录触发详情
     */
    fun deleteConfig(event: PipelineYamlFileEvent): Boolean {
        with(event) {
            logger.info("[PAC_PIPELINE]|delete pac config|$eventId|$projectId|$repoHashId|$ref")
            val lock = PipelineYamlTriggerLock(
                redisOperation = redisOperation,
                projectId = projectId,
                repoHashId = repoHashId,
                filePath = filePath
            )
            val context = PipelineYamlChangeContext(
                projectId = projectId,
                filePath = filePath,
                eventId = eventId,
                actionType = YamlPipelineActionType.CONFIG_DELETE
            )
            return try {
                lock.lock()
                if (pipelineYamlConfigService.delete(projectId = projectId, repoHashId = repoHashId)) {
                    updateYamlView()
                    pipelineYamlChangeManager.fireChangeSuccess(context = context)
                }
                true
            } catch (ignored: Exception) {
                logger.warn("[PAC_PIPELINE]|Failed to delete pac config|$eventId|$projectId|$repoHashId|$ref", ignored)
                pipelineYamlChangeManager.fireChangeError(context = context, exception = ignored)
                false
            } finally {
                lock.unlock()
            }
        }
    }

    private fun PipelineYamlFileEvent.checkParam() {
        val missingParam = when {
            commit == null -> "commit"
            authRepository == null -> "authRepository"
            else -> return
        }
        logger.error("[PAC_PIPELINE]|$missingParam cannot be empty|$eventId|$projectId|$repoHashId|$filePath|$ref")
        throw ErrorCodeException(
            errorCode = CommonMessageCode.PARAMETER_IS_NULL,
            params = arrayOf(missingParam)
        )
    }

    /**
     * 按生效配置刷新流水线组展示名
     *
     * 配置已入库且无法回滚,刷新失败时记录失败,下次配置变更会重新计算展示名
     */
    private fun PipelineYamlFileEvent.updateYamlView() {
        try {
            pipelineYamlViewResourceClient.updateYamlView(
                userId = authUser,
                projectId = projectId,
                repoHashId = repoHashId,
                aliasName = repository.aliasName
            )
        } catch (ignored: Exception) {
            logger.warn("[PAC_PIPELINE]|Failed to update yaml view|$eventId|$projectId|$repoHashId", ignored)
            throw ErrorCodeException(errorCode = PacMessageCode.ERROR_PAC_CONFIG_VIEW_UPDATE_FAILED)
        }
    }
}
