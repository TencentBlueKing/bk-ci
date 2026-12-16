package com.tencent.devops.environment.pojo

import com.fasterxml.jackson.core.JsonParser
import com.fasterxml.jackson.core.JsonToken
import com.fasterxml.jackson.databind.DeserializationContext
import com.fasterxml.jackson.databind.JsonDeserializer
import com.fasterxml.jackson.databind.annotation.JsonDeserialize
import com.tencent.devops.common.api.exception.InvalidParamException
import com.tencent.devops.environment.constant.EnvironmentMessageCode.ERROR_ENV_RESOURCE_REMAINING_EMPTY
import com.tencent.devops.environment.constant.EnvironmentMessageCode.ERROR_ENV_RESOURCE_REMAINING_INVALID

data class ResourceRemaining(
    @field:JsonDeserialize(using = StrictPercentageDeserializer::class)
    val cpu: Int? = null,
    @field:JsonDeserialize(using = StrictPercentageDeserializer::class)
    val memory: Int? = null,
    @field:JsonDeserialize(using = StrictPercentageDeserializer::class)
    val disk: Int? = null
) {
    fun validate() {
        val values = listOfNotNull(cpu, memory, disk)
        if (values.isEmpty()) {
            throw InvalidParamException(
                message = "Fill in at least one resource remaining threshold",
                errorCode = ERROR_ENV_RESOURCE_REMAINING_EMPTY,
                params = null
            )
        }
        if (values.any { it !in 1..99 }) {
            throw invalidPercentage()
        }
    }

    companion object {
        fun invalidPercentage() = InvalidParamException(
            message = "Please enter an integer from 1 to 99",
            errorCode = ERROR_ENV_RESOURCE_REMAINING_INVALID,
            params = null
        )
    }
}

class StrictPercentageDeserializer : JsonDeserializer<Int>() {
    override fun deserialize(parser: JsonParser, context: DeserializationContext): Int {
        if (parser.currentToken != JsonToken.VALUE_NUMBER_INT) {
            throw ResourceRemaining.invalidPercentage()
        }
        return parser.intValue
    }
}

data class AgentResourceSnapshot(
    val cpu: Double? = null,
    val cpuTime: Long? = null,
    val memory: Double? = null,
    val memoryTime: Long? = null,
    val disk: Double? = null,
    val diskTime: Long? = null
) {
    companion object {
        const val MAX_AGE_MILLIS = 180_000L
        const val MAX_FUTURE_SKEW_MILLIS = 30_000L
        fun fresh(value: Double?, time: Long?, now: Long): Double? = value?.takeIf {
            it.isFinite() && it in 0.0..100.0 && time != null &&
                time <= now + MAX_FUTURE_SKEW_MILLIS && now - time <= MAX_AGE_MILLIS
        }
    }
}
