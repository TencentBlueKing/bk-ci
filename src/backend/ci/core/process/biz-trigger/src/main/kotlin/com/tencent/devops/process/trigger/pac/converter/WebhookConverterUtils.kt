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

package com.tencent.devops.process.trigger.pac.converter

import com.tencent.devops.process.pojo.trigger.WebhookChangeFiles
import com.tencent.devops.process.pojo.pipeline.enums.YamlFileActionType
import com.tencent.devops.process.trigger.pac.common.Constansts
import com.tencent.devops.process.trigger.pac.common.YamlFileUtils
import com.tencent.devops.scm.api.pojo.Change

object WebhookConverterUtils {

    @SuppressWarnings("NestedBlockDepth")
    fun getChangeFiles(changes: List<Change>): WebhookChangeFiles {
        val allFiles = mutableSetOf<String>()
        val addedFiles = mutableSetOf<String>()
        val updatedFiles = mutableSetOf<String>()
        val deletedFiles = mutableSetOf<String>()
        val renamedFiles = mutableMapOf<String, String>()
        val renamedOldFiles = mutableMapOf<String, String>()
        changes.forEach {
            with(it) {
                when {
                    added -> {
                        allFiles.add(path)
                        addedFiles.add(path)
                    }
                    deleted -> {
                        oldPath?.let { filePath ->
                            allFiles.add(filePath)
                            deletedFiles.add(filePath)
                        }
                    }
                    renamed -> {
                        oldPath?.let { filePath ->
                            allFiles.add(filePath)
                            renamedFiles[path] = filePath
                            renamedOldFiles[filePath] = path
                        }
                        allFiles.add(path)
                    }
                    else ->
                        updatedFiles.add(path)
                }
            }
        }
        // 文件移出.ci目录也算删除
        deletedFiles.addAll(getRemovedCiFiles(renamedOldFiles))
        return WebhookChangeFiles(
            allFiles = allFiles,
            addedFiles = addedFiles,
            updatedFiles = updatedFiles,
            deletedFiles = deletedFiles,
            renamedFiles = renamedFiles,
            renamedOldFiles = renamedOldFiles
        )
    }

    /**
     * 获取yaml文件操作类型,文件没有变更时,模版不需要触发,只检查版本是否已生成
     */
    fun getYamlActionType(filePath: String, changeFiles: WebhookChangeFiles): YamlFileActionType {
        return with(changeFiles) {
            when {
                addedFiles.contains(filePath) -> YamlFileActionType.CREATE
                updatedFiles.contains(filePath) -> YamlFileActionType.UPDATE
                deletedFiles.contains(filePath) -> YamlFileActionType.DELETE
                renamedFiles.contains(filePath) -> YamlFileActionType.RENAME
                YamlFileUtils.isTemplateFile(filePath) -> YamlFileActionType.CHECK
                else -> YamlFileActionType.TRIGGER
            }
        }
    }

    /**
     * 配置文件的变更类型,未变更为null
     *
     * - 新增为CREATE
     * - 修改或其他文件重命名为配置文件为UPDATE
     * - 删除或配置文件重命名为其他文件为DELETE
     */
    fun getConfigActionType(changeFiles: WebhookChangeFiles): YamlFileActionType? {
        val configPath = Constansts.ciConfigFilePath
        return with(changeFiles) {
            when {
                deletedFiles.contains(configPath) || renamedOldFiles.containsKey(configPath) ->
                    YamlFileActionType.DELETE

                addedFiles.contains(configPath) -> YamlFileActionType.CREATE

                updatedFiles.contains(configPath) || renamedFiles.containsKey(configPath) ->
                    YamlFileActionType.UPDATE

                else -> null
            }
        }
    }

    /**
     * 获取[重命名]场景下移出.ci目录的yaml文件
     */
    private fun getRemovedCiFiles(renamedOldFiles: Map<String, String>): List<String> {
        return renamedOldFiles.filter { (oldFile, newFile) ->
            YamlFileUtils.isCiFile(oldFile) &&
                    !YamlFileUtils.isCiFile(newFile)
        }.map { it.key }
    }
}
