package com.tencent.devops.common.api.util

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/**
 * GZIP 压缩编解码, 压缩内容带 gz: 前缀便于兼容明文历史数据
 */
object GzipUtil {
    private const val GZIP_PREFIX = "gz:"

    fun encode(content: String): String {
        val output = ByteArrayOutputStream()
        GZIPOutputStream(output).use { it.write(content.toByteArray(Charsets.UTF_8)) }
        return GZIP_PREFIX + Base64.getEncoder().encodeToString(output.toByteArray())
    }

    /**
     * 有 gz: 前缀时解压, 否则按原文返回
     */
    fun decode(content: String): String {
        if (!content.startsWith(GZIP_PREFIX)) {
            return content
        }
        return decodeGzip(content.substring(GZIP_PREFIX.length))
    }

    /**
     * 始终按压缩内容解压, 有 gz: 前缀时去掉前缀
     */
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
