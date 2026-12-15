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

package com.tencent.devops.common.api.util

import com.fasterxml.jackson.databind.DeserializationFeature
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.ObjectReader
import com.github.fge.jackson.JsonLoader
import com.github.fge.jsonschema.main.JsonSchemaFactory
import org.json.JSONArray
import org.json.JSONObject

object JsonSchemaUtil {
    fun validate(schema: String, json: String): Boolean {
        val schemaNode = jsonNodeFromString(schema)
        val jsonNode = jsonNodeFromString(json)
        val report = JsonSchemaFactory.byDefault().validator.validate(schemaNode, jsonNode)
        return report.isSuccess
    }

    fun jsonNodeFromString(json: String): JsonNode = JsonLoader.fromString(json)

    fun validateSchema(schema: String): Boolean = validateJson(schema)

    /**
     * 构建机打包时排除了 Guava，fge 会抛 [LinkageError]（NoClassDefFoundError）；若被吞成 false，
     * [ObjectReplaceEnvVarUtil] 会把 JSON 文本参数退化成文本拼接，变量值里的 `\` `"` 不再被转义。
     * 此时改用与 fge 同一严格口径的 Jackson 解析（不放开裸控制字符、注释、单引号，不允许尾随内容）。
     */
    fun validateJson(json: String): Boolean {
        return try {
            jsonNodeFromString(json)
            true
        } catch (ignore: LinkageError) {
            strictValidateJson(json)
        } catch (ignore: Throwable) {
            false
        }
    }

    internal fun strictValidateJson(json: String): Boolean {
        return try {
            strictJsonReader.readTree(json)?.isMissingNode == false
        } catch (ignore: Throwable) {
            false
        }
    }

    private val strictJsonReader: ObjectReader = ObjectMapper().reader()
        .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)

    fun isJsonArray(json: String): Boolean {
        return try {
            JSONArray(json)
            true
        } catch (ignore: Throwable) {
            false
        }
    }

    fun isJsonObject(json: String): Boolean {
        return try {
            JSONObject(json)
            true
        } catch (ignore: Throwable) {
            false
        }
    }
}
