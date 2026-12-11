package com.tencent.devops.process.trigger.dao

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/**
 * 触发事件大字段压缩存储
 *
 * EVENT_BODY 有历史明文, 没有前缀时按原文读取。
 * REQUEST_BODY 和 EVENT_DELTA 是新字段, 只按压缩内容读取。
 */
object TriggerEventBodyCodec {
    private const val GZIP_PREFIX = "gz:"

    fun encode(content: String): String {
        val output = ByteArrayOutputStream()
        GZIPOutputStream(output).use { it.write(content.toByteArray(Charsets.UTF_8)) }
        return GZIP_PREFIX + Base64.getEncoder().encodeToString(output.toByteArray())
    }

    fun decode(content: String): String {
        if (!content.startsWith(GZIP_PREFIX)) {
            return content
        }
        return decodeGzip(content.substring(GZIP_PREFIX.length))
    }

    fun decodeCompressed(content: String): String {
        val payload = if (content.startsWith(GZIP_PREFIX)) {
            content.substring(GZIP_PREFIX.length)
        } else {
            content
        }
        return decodeGzip(payload)
    }

    private fun decodeGzip(payload: String): String {
        val bytes = Base64.getDecoder().decode(payload)
        return GZIPInputStream(ByteArrayInputStream(bytes)).use {
            String(it.readBytes(), Charsets.UTF_8)
        }
    }
}
