package com.tencent.devops.process.trigger

import com.tencent.devops.common.api.constant.CommonMessageCode
import com.tencent.devops.common.api.exception.ErrorCodeException

/**
 * 触发事件主体(EVENT_SUBJECT)的写入与查询规则
 */
object EventSubjectUtils {
    // 与T_PIPELINE_TRIGGER_EVENT.EVENT_SUBJECT字段长度一致
    const val MAX_LENGTH = 255

    private val SHORT_COMMIT_ID_REGEX = Regex("[0-9a-fA-F]{7,39}")

    /**
     * 写入时使用,超长的值不落库,避免插入失败影响事件记录
     */
    fun ofValue(eventSubject: String?): String? {
        return eventSubject?.trim()?.takeIf { it.isNotEmpty() && it.length <= MAX_LENGTH }
    }

    /**
     * 查询时使用
     */
    fun normalize(eventSubject: String?): String? {
        val value = eventSubject?.trim()
        if (value.isNullOrEmpty()) {
            return null
        }
        if (value.length > MAX_LENGTH) {
            throw ErrorCodeException(
                errorCode = CommonMessageCode.PARAMETER_LENGTH_TOO_LONG,
                params = arrayOf(MAX_LENGTH.toString())
            )
        }
        return value
    }

    /**
     * 查询时使用,短commitId按前缀匹配,其他精确匹配
     */
    fun isPrefixMatch(eventSubject: String): Boolean {
        return SHORT_COMMIT_ID_REGEX.matches(eventSubject)
    }
}
