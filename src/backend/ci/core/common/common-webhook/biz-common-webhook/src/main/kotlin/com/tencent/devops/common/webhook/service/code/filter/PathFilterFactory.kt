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

package com.tencent.devops.common.webhook.service.code.filter

import com.tencent.devops.common.api.pojo.I18Variable
import com.tencent.devops.common.pipeline.pojo.element.trigger.enums.PathFilterType
import com.tencent.devops.common.webhook.pojo.code.PathFilterConfig
import com.tencent.devops.common.webhook.pojo.code.WebHookParams
import com.tencent.devops.common.webhook.util.WebhookUtils.convert
import com.tencent.devops.process.constant.TriggerMessageCode

object PathFilterFactory {

    fun newPathFilter(pipelineId: String, params: WebHookParams, paths: Set<String>): WebhookFilter {
        return newPathFilter(
            config = PathFilterConfig(
                pathFilterType = params.pathFilterType,
                pipelineId = pipelineId,
                triggerOnPath = paths.toList(),
                includedPaths = convert(params.includePaths),
                excludedPaths = convert(params.excludePaths),
                includedFailedReason = I18Variable(TriggerMessageCode.BK_REPO_TRIGGER_PATH_NOT_MATCH_V2).toJsonStr(),
                excludedFailedReason = I18Variable(TriggerMessageCode.BK_REPO_TRIGGER_PATH_IGNORED_V2).toJsonStr()
            )
        )
    }

    fun newPathFilter(config: PathFilterConfig): WebhookFilter {
        with(config) {
            return when (config.pathFilterType) {
                PathFilterType.RegexBasedFilter ->
                    PathRegexFilter(
                        pipelineId = pipelineId,
                        triggerOnPath = triggerOnPath,
                        includedPaths = includedPaths,
                        excludedPaths = excludedPaths,
                        includedFailedReason = includedFailedReason,
                        excludedFailedReason = excludedFailedReason,
                        caseSensitive = caseSensitive
                    )
                else ->
                    PathPrefixFilter(
                        pipelineId = pipelineId,
                        triggerOnPath = triggerOnPath,
                        includedPaths = includedPaths,
                        excludedPaths = excludedPaths,
                        includedFailedReason = includedFailedReason,
                        excludedFailedReason = excludedFailedReason
                    )
            }
        }
    }
}
