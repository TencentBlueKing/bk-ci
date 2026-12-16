package com.tencent.devops.process.trigger.dao

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/**
 * 触发事件大字段压缩存储, 历史数据没有前缀, 按原文读取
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
        val bytes = Base64.getDecoder().decode(content.substring(GZIP_PREFIX.length))
        return GZIPInputStream(ByteArrayInputStream(bytes)).use {
            String(it.readBytes(), Charsets.UTF_8)
        }
    }
}
