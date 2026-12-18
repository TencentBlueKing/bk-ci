package com.tencent.devops.process.trigger.pac.listener

import com.tencent.devops.common.api.util.JsonUtil
import com.tencent.devops.process.constant.PacMessageCode
import com.tencent.devops.process.constant.PacMessageCode.BK_YAML_PIPELINE_CLOSE_FAILED
import com.tencent.devops.process.constant.PacMessageCode.BK_YAML_PIPELINE_CREATE_FAILED
import com.tencent.devops.process.constant.PacMessageCode.BK_YAML_PIPELINE_CREATE_SUCCESS
import com.tencent.devops.process.constant.PacMessageCode.BK_YAML_PIPELINE_DELETE_FAILED
import com.tencent.devops.process.constant.PacMessageCode.BK_YAML_PIPELINE_DELETE_SUCCESS
import com.tencent.devops.process.constant.PacMessageCode.BK_YAML_PIPELINE_DELETE_VERSION_FAILED
import com.tencent.devops.process.constant.PacMessageCode.BK_YAML_PIPELINE_DELETE_VERSION_SUCCESS
import com.tencent.devops.process.constant.PacMessageCode.BK_YAML_PIPELINE_DEPENDENCY_UPGRADE_FAILED
import com.tencent.devops.process.constant.PacMessageCode.BK_YAML_PIPELINE_RENAME_FAILED
import com.tencent.devops.process.constant.PacMessageCode.BK_YAML_PIPELINE_RENAME_SUCCESS
import com.tencent.devops.process.constant.PacMessageCode.BK_YAML_PIPELINE_RETRY_SUCCESS
import com.tencent.devops.process.constant.PacMessageCode.BK_YAML_PIPELINE_UPDATE_FAILED
import com.tencent.devops.process.constant.PacMessageCode.BK_YAML_PIPELINE_UPDATE_SUCCESS
import com.tencent.devops.process.pojo.pipeline.PipelineYamlVersionFailure
import com.tencent.devops.process.pojo.pipeline.enums.YamlFileType
import com.tencent.devops.process.pojo.trigger.PipelineTriggerDetail
import com.tencent.devops.process.pojo.trigger.PipelineTriggerDetailCombination
import com.tencent.devops.process.pojo.trigger.PipelineTriggerDetailMessageCode
import com.tencent.devops.process.pojo.trigger.PipelineTriggerFailedMsg
import com.tencent.devops.process.pojo.trigger.PipelineTriggerReason
import com.tencent.devops.process.pojo.trigger.PipelineTriggerReasonDetail
import com.tencent.devops.process.pojo.trigger.PipelineTriggerStatus
import com.tencent.devops.process.trigger.PipelineTriggerEventService
import com.tencent.devops.process.trigger.pac.common.YamlExceptionUtil
import com.tencent.devops.process.trigger.pac.pojo.YamlPipelineActionType
import org.springframework.stereotype.Service

/**
 * yaml流水线变更事件记录监听器
 */
@Service
class PipelineYamlChangeEventListener(
    private val pipelineTriggerEventService: PipelineTriggerEventService
) : PipelineYamlChangeListener {

    override fun onChangeSuccess(context: PipelineYamlChangeContext) {
        val triggerDetail = with(context) {
            val reasonDetail = getChangeSuccessMsg() ?: return
            PipelineTriggerDetail(
                detailId = pipelineTriggerEventService.getDetailId(),
                projectId = projectId,
                eventId = eventId,
                status = PipelineTriggerStatus.SUCCEED.name,
                pipelineId = pipelineId ?: filePath,
                pipelineName = filePath,
                reason = PipelineTriggerReason.TRIGGER_SUCCESS.name,
                reasonDetail = reasonDetail
            )
        }
        pipelineTriggerEventService.saveTriggerDetail(triggerDetail)
    }

    override fun onChangeError(context: PipelineYamlChangeContext, exception: java.lang.Exception) {
        val exceptionReasonDetail = YamlExceptionUtil.getChangeFailedReasonDetail(exception)

        val triggerDetail = with(context) {
            // 自动修复时yaml文件没有修改,只展示失败原因
            val reasonDetail = if (retry) {
                exceptionReasonDetail
            } else {
                val msgReasonDetail = getChangeFailedMsg() ?: return
                PipelineTriggerDetailCombination(
                    details = listOf(
                        msgReasonDetail,
                        exceptionReasonDetail
                    )
                )
            }
            PipelineTriggerDetail(
                detailId = pipelineTriggerEventService.getDetailId(),
                projectId = projectId,
                eventId = eventId,
                status = PipelineTriggerStatus.FAILED.name,
                pipelineId = pipelineId ?: filePath,
                pipelineName = filePath,
                reason = PipelineTriggerReason.TRIGGER_FAILED.name,
                reasonDetail = reasonDetail
            )
        }
        pipelineTriggerEventService.saveTriggerDetail(triggerDetail)
    }

    override fun onVersionFailure(context: PipelineYamlChangeContext, failure: PipelineYamlVersionFailure) {
        val reasonDetail = failure.reasonDetail?.let {
            try {
                JsonUtil.to(it, PipelineTriggerReasonDetail::class.java)
            } catch (ignored: Exception) {
                PipelineTriggerFailedMsg(it)
            }
        } ?: return
        val triggerDetail = with(context) {
            PipelineTriggerDetail(
                detailId = pipelineTriggerEventService.getDetailId(),
                projectId = projectId,
                eventId = eventId,
                status = PipelineTriggerStatus.FAILED.name,
                pipelineId = pipelineId ?: filePath,
                pipelineName = filePath,
                reason = PipelineTriggerReason.TRIGGER_FAILED.name,
                reasonDetail = reasonDetail
            )
        }
        pipelineTriggerEventService.saveTriggerDetail(triggerDetail)
    }

    /**
     * 获取yaml流水线变更成功说明
     */
    private fun PipelineYamlChangeContext.getChangeSuccessMsg(): PipelineTriggerReasonDetail? {
        val fileType = YamlFileType.getFileType(filePath)
        val linkUrl = getPipelineUrl(fileType = fileType, projectId = projectId, pipelineId = pipelineId)
        if (retry && actionType in RETRY_SUCCESS_ACTION_TYPES) {
            return PipelineTriggerDetailMessageCode(
                messageCode = BK_YAML_PIPELINE_RETRY_SUCCESS,
                params = listOf(linkUrl, pipelineName ?: "", versionName ?: "")
            )
        }
        return when (actionType) {
            YamlPipelineActionType.CREATE -> {
                PipelineTriggerDetailMessageCode(
                    messageCode = BK_YAML_PIPELINE_CREATE_SUCCESS,
                    params = listOf(linkUrl, pipelineName ?: "", versionName ?: "")
                )
            }

            YamlPipelineActionType.UPDATE -> {
                PipelineTriggerDetailMessageCode(
                    messageCode = BK_YAML_PIPELINE_UPDATE_SUCCESS,
                    params = listOf(linkUrl, pipelineName ?: "", versionName ?: "")
                )
            }

            YamlPipelineActionType.RENAME -> {
                PipelineTriggerDetailMessageCode(
                    messageCode = BK_YAML_PIPELINE_RENAME_SUCCESS,
                    params = listOf(linkUrl, pipelineName ?: "", versionName ?: "", oldFilePath ?: "", filePath)
                )
            }

            YamlPipelineActionType.DELETE_VERSION -> {
                PipelineTriggerDetailMessageCode(
                    messageCode = BK_YAML_PIPELINE_DELETE_VERSION_SUCCESS,
                    params = listOf(linkUrl, pipelineName ?: "", versionName ?: "")
                )
            }

            YamlPipelineActionType.DELETE -> {
                PipelineTriggerDetailMessageCode(
                    messageCode = BK_YAML_PIPELINE_DELETE_SUCCESS,
                    params = listOf(pipelineName ?: "", pipelineId ?: "")
                )
            }

            YamlPipelineActionType.CONFIG_CREATE -> {
                PipelineTriggerDetailMessageCode(
                    messageCode = PacMessageCode.BK_PAC_CONFIG_CREATE_SUCCESS,
                    params = listOf(filePath)
                )
            }

            YamlPipelineActionType.CONFIG_UPDATE -> {
                PipelineTriggerDetailMessageCode(
                    messageCode = PacMessageCode.BK_PAC_CONFIG_UPDATE_SUCCESS,
                    params = listOf(filePath)
                )
            }

            YamlPipelineActionType.CONFIG_DELETE -> {
                PipelineTriggerDetailMessageCode(
                    messageCode = PacMessageCode.BK_PAC_CONFIG_DELETE_SUCCESS,
                    params = listOf(filePath)
                )
            }
            else -> null
        }
    }

    /**
     * 获取yaml流水线变更失败原因
     */
    @Suppress("CyclomaticComplexMethod")
    private fun PipelineYamlChangeContext.getChangeFailedMsg(): PipelineTriggerReasonDetail? {
        val fileType = YamlFileType.getFileType(filePath)
        val linkUrl = getPipelineUrl(fileType = fileType, projectId = projectId, pipelineId = pipelineId)
        return when (actionType) {
            YamlPipelineActionType.CREATE -> {
                PipelineTriggerDetailMessageCode(
                    messageCode = BK_YAML_PIPELINE_CREATE_FAILED
                )
            }

            YamlPipelineActionType.UPDATE -> {
                PipelineTriggerDetailMessageCode(
                    messageCode = BK_YAML_PIPELINE_UPDATE_FAILED,
                    listOf(linkUrl, pipelineName ?: pipelineId ?: "")
                )
            }

            YamlPipelineActionType.RENAME -> {
                PipelineTriggerDetailMessageCode(
                    messageCode = BK_YAML_PIPELINE_RENAME_FAILED,
                    params = listOf(linkUrl, pipelineName ?: pipelineId ?: "", oldFilePath ?: "", filePath)
                )
            }

            YamlPipelineActionType.DEPENDENCY_UPGRADE -> {
                PipelineTriggerDetailMessageCode(
                    messageCode = BK_YAML_PIPELINE_DEPENDENCY_UPGRADE_FAILED,
                    listOf(linkUrl, pipelineName ?: pipelineId ?: "")
                )
            }

            YamlPipelineActionType.DELETE_VERSION -> {
                PipelineTriggerDetailMessageCode(
                    messageCode = BK_YAML_PIPELINE_DELETE_VERSION_FAILED,
                    listOf(linkUrl, pipelineName ?: "", versionName ?: "")
                )
            }

            YamlPipelineActionType.DELETE -> {
                PipelineTriggerDetailMessageCode(
                    messageCode = BK_YAML_PIPELINE_DELETE_FAILED,
                    params = listOf(linkUrl, pipelineName ?: pipelineId ?: "")
                )
            }
            YamlPipelineActionType.CLOSE -> {
                PipelineTriggerDetailMessageCode(
                    messageCode = BK_YAML_PIPELINE_CLOSE_FAILED,
                    params = listOf(linkUrl, pipelineName ?: pipelineId ?: "")
                )
            }

            YamlPipelineActionType.CONFIG_CREATE -> {
                PipelineTriggerDetailMessageCode(
                    messageCode = PacMessageCode.BK_PAC_CONFIG_CREATE_FAILED,
                    params = listOf(filePath)
                )
            }

            YamlPipelineActionType.CONFIG_UPDATE -> {
                PipelineTriggerDetailMessageCode(
                    messageCode = PacMessageCode.BK_PAC_CONFIG_UPDATE_FAILED,
                    params = listOf(filePath)
                )
            }

            YamlPipelineActionType.CONFIG_DELETE -> {
                PipelineTriggerDetailMessageCode(
                    messageCode = PacMessageCode.BK_PAC_CONFIG_DELETE_FAILED,
                    params = listOf(filePath)
                )
            }
            else -> null
        }
    }

    private fun getPipelineUrl(
        fileType: YamlFileType,
        projectId: String?,
        pipelineId: String?,
    ): String {
        return if (projectId.isNullOrBlank() || pipelineId.isNullOrBlank()) {
            return ""
        } else {
            if (fileType == YamlFileType.TEMPLATE) {
                "/console/pipeline/$projectId/template/$pipelineId"
            } else {
                "/console/pipeline/$projectId/$pipelineId"
            }
        }
    }

    companion object {
        private val RETRY_SUCCESS_ACTION_TYPES = setOf(
            YamlPipelineActionType.CREATE,
            YamlPipelineActionType.UPDATE,
            YamlPipelineActionType.RENAME
        )
    }
}
