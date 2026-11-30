package com.tencent.devops.process.trigger.pac.common

import com.tencent.bkrepo.common.api.exception.NotFoundException
import com.tencent.devops.common.api.constant.CommonMessageCode.YAML_NOT_VALID
import com.tencent.devops.common.api.exception.ErrorCodeException
import com.tencent.devops.common.api.exception.PermissionForbiddenException
import com.tencent.devops.common.api.exception.RemoteServiceException
import com.tencent.devops.process.pojo.pipeline.enums.PipelineYamlVersionFailureType
import com.tencent.devops.process.pojo.trigger.PipelineTransferFailed
import com.tencent.devops.process.pojo.trigger.PipelineTriggerFailedErrorCode
import com.tencent.devops.process.pojo.trigger.PipelineTriggerFailedMsg
import com.tencent.devops.process.pojo.trigger.PipelineTriggerReason
import com.tencent.devops.process.pojo.trigger.PipelineTriggerReasonDetail
import com.tencent.devops.process.pojo.trigger.PipelineTriggerValidateDetail
import com.tencent.devops.process.yaml.transfer.PipelineTransferException
import com.tencent.devops.process.yaml.v3.exception.YamlFormatException

object YamlExceptionUtil {
    fun getReasonDetail(exception: Exception): Pair<String, PipelineTriggerReasonDetail> {
        return when (exception) {
            is ErrorCodeException -> Pair(
                PipelineTriggerReason.TRIGGER_FAILED.name,
                PipelineTriggerFailedErrorCode(errorCode = exception.errorCode, params = exception.params?.toList())
            )
            is NotFoundException -> Pair(
                PipelineTriggerReason.TRIGGER_FAILED.name,
                PipelineTriggerFailedMsg(exception.message ?: PipelineTriggerReason.UNKNOWN_ERROR.detail)
            )
            else -> Pair(
                PipelineTriggerReason.TRIGGER_FAILED.name,
                PipelineTriggerFailedMsg(exception.message ?: PipelineTriggerReason.UNKNOWN_ERROR.detail)
            )
        }
    }

    /**
     * yaml流水线变更失败的异常原因
     */
    fun getChangeFailedReasonDetail(exception: Exception): PipelineTriggerReasonDetail {
        return when {
            exception is PipelineTransferException && !exception.validateDetails.isNullOrEmpty() ->
                PipelineTransferFailed(
                    errorCode = exception.errorCode,
                    // 明细已由 validateDetails 独立承载并按语言渲染，
                    // 此处 params 传空占位符以避免落库时重复保存明细文本
                    params = listOf(""),
                    details = exception.validateDetails!!.map { detail ->
                        PipelineTriggerValidateDetail(
                            messageCode = detail.messageCode,
                            params = detail.params
                        )
                    }
                )
            // 无权限异常的完整信息在 defaultMessage 中，直接存储，避免错误码模板{0}无值渲染
            exception is PermissionForbiddenException ->
                PipelineTriggerFailedMsg(exception.defaultMessage ?: exception.message ?: "unknown error")
            exception is ErrorCodeException -> PipelineTriggerFailedErrorCode(
                errorCode = exception.errorCode,
                params = exception.params?.toList()
            )
            else -> PipelineTriggerFailedMsg(exception.message ?: "unknown error")
        }
    }

    /**
     * yaml资源版本失败类型
     *
     * 流水线和模版由process服务生成,远程调用时异常会被转换成RemoteServiceException,只保留错误码
     */
    fun getVersionFailureType(exception: Exception): PipelineYamlVersionFailureType {
        val yamlInvalid = when (exception) {
            is ErrorCodeException -> exception.errorCode == YAML_NOT_VALID
            is RemoteServiceException -> exception.errorCode?.toString() == YAML_NOT_VALID
            is YamlFormatException -> true
            else -> false
        }
        return if (yamlInvalid) {
            PipelineYamlVersionFailureType.YAML_INVALID
        } else {
            PipelineYamlVersionFailureType.RESOURCE_DEPLOY_FAILED
        }
    }
}
