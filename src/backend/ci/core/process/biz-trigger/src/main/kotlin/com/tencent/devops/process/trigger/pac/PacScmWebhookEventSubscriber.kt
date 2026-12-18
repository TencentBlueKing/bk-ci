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

package com.tencent.devops.process.trigger.pac

import com.tencent.devops.common.event.dispatcher.SampleEventDispatcher
import com.tencent.devops.process.engine.utils.PipelineUtils
import com.tencent.devops.process.pojo.pipeline.PipelineYamlDiff
import com.tencent.devops.process.pojo.pipeline.enums.YamlFileActionType.CREATE
import com.tencent.devops.process.pojo.pipeline.enums.YamlFileActionType.DELETE
import com.tencent.devops.process.pojo.pipeline.enums.YamlFileActionType.RENAME
import com.tencent.devops.process.pojo.pipeline.enums.YamlFileActionType.UPDATE
import com.tencent.devops.process.pojo.pipeline.enums.YamlFileType
import com.tencent.devops.process.trigger.event.PipelineYamlFileEvent
import com.tencent.devops.process.trigger.scm.ScmWebhookEventSubscriber
import com.tencent.devops.process.trigger.scm.listener.WebhookTriggerContext
import com.tencent.devops.process.trigger.scm.listener.WebhookTriggerManager
import com.tencent.devops.process.trigger.pac.common.Constansts
import com.tencent.devops.process.trigger.pac.common.YamlFileUtils
import com.tencent.devops.process.trigger.pac.converter.WebhookYamlDiffConverterManager
import com.tencent.devops.process.trigger.pac.resource.PipelineYamlViewResourceClient
import com.tencent.devops.repository.pojo.Repository
import com.tencent.devops.scm.api.pojo.webhook.Webhook
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.time.LocalDateTime

/**
 * PAC流水线webhook事件监听者
 */
@Service
class PacScmWebhookEventSubscriber(
    private val pipelineYamlViewResourceClient: PipelineYamlViewResourceClient,
    private val pipelineYamlService: PipelineYamlService,
    private val pipelineYamlConfigManager: PipelineYamlConfigManager,
    private val webhookTriggerManager: WebhookTriggerManager,
    private val webhookYamlDiffConverterManager: WebhookYamlDiffConverterManager,
    private val sampleEventDispatcher: SampleEventDispatcher,
) : ScmWebhookEventSubscriber {

    companion object {
        private val logger = LoggerFactory.getLogger(PacScmWebhookEventSubscriber::class.java)
    }

    override fun onEvent(
        eventId: Long,
        eventTime: LocalDateTime?,
        repository: Repository,
        webhook: Webhook,
        replayPipelineId: String?
    ) {
        if (repository.enablePac != true) return
        val projectId = repository.projectId!!
        val context = WebhookTriggerContext(
            projectId = projectId,
            pipelineId = Constansts.ciFileDirectoryName,
            eventId = eventId
        )
        try {
            val (configDiffs, yamlDiffs) = webhookYamlDiffConverterManager.convert(
                eventId = eventId,
                repository = repository,
                webhook = webhook
            ).partition { it.fileType == YamlFileType.CONFIG }
            // 配置文件需在同步YAML之前处理,保证新配置对本次同步生效
            if (replayPipelineId == null) {
                configDiffs.forEach {
                    handleConfig(
                        PipelineYamlFileEvent(repository = repository, yamlDiff = it, eventTime = eventTime)
                    )
                }
            }
            val finalYamlDiffs = filterReplayYamlFile(
                projectId = projectId,
                repository = repository,
                yamlDiffs = yamlDiffs,
                replayPipelineId = replayPipelineId
            )
            createPipelineView(
                userId = repository.userName,
                projectId = projectId,
                repository = repository,
                yamlDiffs = finalYamlDiffs
            )
            finalYamlDiffs.forEach {
                val yamlFileEvent = PipelineYamlFileEvent(
                    repository = repository,
                    yamlDiff = it,
                    eventTime = eventTime
                )
                sampleEventDispatcher.dispatch(yamlFileEvent)
            }
        } catch (ignored: Exception) {
            logger.error(
                "[PAC_PIPELINE]|Failed to dispatch yaml file event|$eventId|" +
                        "$projectId|${repository.repoHashId}|${webhook.eventType}",
                ignored
            )
            webhookTriggerManager.fireError(context = context, exception = ignored)
        }
    }

    private fun handleConfig(event: PipelineYamlFileEvent) {
        when (event.actionType) {
            CREATE, UPDATE -> pipelineYamlConfigManager.createOrUpdateConfig(event)
            DELETE -> pipelineYamlConfigManager.deleteConfig(event)
            else -> Unit
        }
    }

    /**
     * 过滤单条重试的流水线
     */
    private fun filterReplayYamlFile(
        projectId: String,
        repository: Repository,
        yamlDiffs: List<PipelineYamlDiff>,
        replayPipelineId: String?
    ): List<PipelineYamlDiff> {
        return if (replayPipelineId != null) {
            val pipelineYamlInfo = if (PipelineUtils.isPipelineId(replayPipelineId)) {
                pipelineYamlService.getPipelineYamlInfo(projectId = projectId, pipelineId = replayPipelineId)
            } else {
                pipelineYamlService.getPipelineYamlInfo(
                    projectId = projectId,
                    repoHashId = repository.repoHashId!!,
                    filePath = replayPipelineId
                )
            } ?: run {
                logger.warn("replay pipeline not enable pac|$projectId|$replayPipelineId")
                return emptyList()
            }
            yamlDiffs.filter { it.filePath == pipelineYamlInfo.filePath }
        } else {
            yamlDiffs
        }
    }

    private fun createPipelineView(
        projectId: String,
        userId: String,
        repository: Repository,
        yamlDiffs: List<PipelineYamlDiff>
    ) {
        val directories = yamlDiffs.filter {
            // 流水线创建、更新、重命名事件
            it.fileType == YamlFileType.PIPELINE && setOf(CREATE, UPDATE, RENAME).contains(it.actionType)
        }.map { YamlFileUtils.getCiDirectory(it.filePath) }.toSet()
        if (directories.isNotEmpty()) {
            // 创建yaml流水线组
            pipelineYamlViewResourceClient.createYamlViewIfAbsent(
                userId = userId,
                projectId = projectId,
                repoHashId = repository.repoHashId!!,
                aliasName = repository.aliasName,
                directoryList = directories
            )
        }
    }
}
