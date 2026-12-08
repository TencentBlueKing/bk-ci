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

package com.tencent.devops.process.trigger.tapd

import com.tencent.devops.common.api.pojo.I18Variable
import com.tencent.devops.common.api.util.EnvUtils
import com.tencent.devops.common.pipeline.enums.TapdEventType
import com.tencent.devops.common.pipeline.pojo.element.trigger.TapdWebHookTriggerElement
import com.tencent.devops.common.pipeline.pojo.element.trigger.TapdWebHookTriggerInput
import com.tencent.devops.common.webhook.enums.WebhookI18nConstants.BK_TAPD_STATUS_IGNORED
import com.tencent.devops.common.webhook.enums.WebhookI18nConstants.BK_TAPD_STATUS_MAPPING_FAILED
import com.tencent.devops.common.webhook.enums.WebhookI18nConstants.BK_TAPD_STATUS_NOT_MATCH
import com.tencent.devops.common.webhook.service.code.filter.ContainsFilter
import com.tencent.devops.common.webhook.service.code.filter.ListContainsFilter
import com.tencent.devops.common.webhook.service.code.filter.NotContainsFilter
import com.tencent.devops.common.webhook.service.code.filter.UserFilter
import com.tencent.devops.common.webhook.service.code.filter.WebhookFilterResponse
import com.tencent.devops.common.webhook.util.WebhookUtils
import com.tencent.devops.process.constant.TapdWebhookConstant.TAPD_KEY_CURRENT_OWNER
import com.tencent.devops.process.constant.TapdWebhookConstant.TAPD_KEY_EVENT_FROM
import com.tencent.devops.process.constant.TapdWebhookConstant.TAPD_KEY_LABEL
import com.tencent.devops.process.constant.TapdWebhookConstant.TAPD_KEY_OWNER
import com.tencent.devops.process.constant.TapdWebhookConstant.TAPD_KEY_PRIORITY
import com.tencent.devops.process.constant.TapdWebhookConstant.TAPD_KEY_PRIORITY_LABEL
import com.tencent.devops.process.constant.TriggerMessageCode.BK_REPO_TRIGGER_LABEL_IGNORED_V2
import com.tencent.devops.process.constant.TriggerMessageCode.BK_REPO_TRIGGER_LABEL_NOT_MATCH_V2
import com.tencent.devops.process.constant.TriggerMessageCode.BK_REPO_TRIGGER_OWNER_IGNORED_V2
import com.tencent.devops.process.constant.TriggerMessageCode.BK_REPO_TRIGGER_OWNER_NOT_MATCH_V2
import com.tencent.devops.process.constant.TriggerMessageCode.BK_REPO_TRIGGER_USER_IGNORED_V2
import com.tencent.devops.process.constant.TriggerMessageCode.BK_REPO_TRIGGER_USER_NOT_MATCH_V2
import com.tencent.devops.process.constant.TriggerMessageCode.BK_TAPD_TRIGGER_ACTION_NOT_MATCH
import com.tencent.devops.process.constant.TriggerMessageCode.BK_TAPD_TRIGGER_EVENT_FROM_NOT_MATCH
import com.tencent.devops.process.constant.TriggerMessageCode.BK_TAPD_TRIGGER_PRIORITY_NOT_MATCH
import com.tencent.devops.process.trigger.enums.MatchStatus
import com.tencent.devops.process.trigger.event.TapdWebhookTriggerEvent
import com.tencent.devops.process.trigger.pojo.WebhookAtomResponse
import com.tencent.devops.process.trigger.tapd.TapdWebhookUtils.getCurrentStatus
import com.tencent.devops.process.trigger.tapd.TapdWebhookUtils.getCurrentStatusName
import com.tencent.devops.process.trigger.tapd.TapdWebhookUtils.getHookField
import com.tencent.devops.process.trigger.tapd.TapdWebhookUtils.isStatusMappingFailed
import org.springframework.stereotype.Service

/**
 * TAPD 触发器匹配器
 *
 * 匹配所需的过滤字段（label / priority / owner / eventFrom）从 body 中即时派生，
 * 因此不依赖 [TapdWebhookTriggerEvent] 承载这些冗余字段。
 */
@Service
class TapdEventTriggerMatcher {

    fun matches(
        element: TapdWebHookTriggerElement,
        event: TapdWebhookTriggerEvent,
        body: Map<String, String>,
        variables: Map<String, String>
    ): WebhookAtomResponse {
        val input = element.data.input
        val taskId = element.id ?: ""
        // 1. 项目过滤
        if (input.workspaceId!!.isBlank() || input.workspaceId != event.workspaceId) {
            return WebhookAtomResponse(MatchStatus.SKIP)
        }
        // 2. 事件类型过滤
        if (input.eventType != event.eventType) {
            return WebhookAtomResponse(matchStatus = MatchStatus.SKIP)
        }
        // 3. 状态中英文映射失败：记录触发失败事件，判定不触发
        if (body.isStatusMappingFailed()) {
            return WebhookAtomResponse(
                matchStatus = MatchStatus.CONDITION_NOT_MATCH,
                failedReason = I18Variable(
                    code = BK_TAPD_STATUS_MAPPING_FAILED,
                    params = listOf(body.getCurrentStatus())
                ).toJsonStr()
            )
        }
        // 4. 其他过滤条件
        getEventFilters(
            input = input,
            taskId = taskId,
            event = event,
            body = body,
            variables = variables
        ).forEach {
            val filterResponse = WebhookFilterResponse()
            if (!it.doFilter(filterResponse)) {
                return WebhookAtomResponse(
                    matchStatus = MatchStatus.CONDITION_NOT_MATCH,
                    failedReason = filterResponse.failedReason
                )
            }
        }
        return WebhookAtomResponse(matchStatus = MatchStatus.SUCCESS)
    }

    @Suppress("LongParameterList", "LongMethod")
    private fun getEventFilters(
        input: TapdWebHookTriggerInput,
        taskId: String,
        event: TapdWebhookTriggerEvent,
        body: Map<String, String>,
        variables: Map<String, String>
    ) = with(event) {
        // 从 body 中派生过滤所需的字段（原先由 TapdWebhookTriggerEvent 承载）
        val triggerEventFrom = body.getHookField(TAPD_KEY_EVENT_FROM)
        val triggerLabels = body.getHookField(TAPD_KEY_LABEL)
        val triggerPriority = body.getHookField(TAPD_KEY_PRIORITY_LABEL).ifBlank {
            body.getHookField(TAPD_KEY_PRIORITY)
        }
        val triggerOwner = body.getHookField(TAPD_KEY_OWNER).ifBlank {
            body.getHookField(TAPD_KEY_CURRENT_OWNER)
        }

        val eventFromFilter = ContainsFilter(
            pipelineId = taskId,
            filterName = "tapdEventForm",
            triggerOn = triggerEventFrom.ifBlank { "web" },
            included = input.includeEventFrom ?: emptyList(),
            failedReason = I18Variable(
                code = BK_TAPD_TRIGGER_EVENT_FROM_NOT_MATCH,
                params = listOf()
            ).toJsonStr()
        )
        val actionFilter = ContainsFilter(
            pipelineId = taskId,
            filterName = "tapdAction",
            triggerOn = eventAction.value,
            included = when (input.eventType) {
                TapdEventType.STORY -> input.includeStoryAction
                TapdEventType.BUG -> input.includeBugAction
                else -> listOf()
            }?.filter { it.isNotBlank() } ?: emptyList(),
            failedReason = I18Variable(
                code = BK_TAPD_TRIGGER_ACTION_NOT_MATCH,
                params = listOf()
            ).toJsonStr()
        )
        // 操作人过滤
        val userFilter = UserFilter(
            pipelineId = taskId,
            triggerOnUser = triggerUser,
            includedUsers = input.includeUsers?.parseEnv(variables) ?: listOf(),
            excludedUsers = input.excludeUsers?.parseEnv(variables) ?: listOf(),
            includedFailedReason = I18Variable(
                code = BK_REPO_TRIGGER_USER_NOT_MATCH_V2,
                params = listOf(triggerUser)
            ).toJsonStr(),
            excludedFailedReason = I18Variable(
                code = BK_REPO_TRIGGER_USER_IGNORED_V2,
                params = listOf(triggerUser)
            ).toJsonStr()
        )
        // 标签过滤
        val labelFilter = ListContainsFilter(
            pipelineId = taskId,
            filterName = "tapdLabel",
            triggerOn = triggerLabels.split("|").filter { it.isNotBlank() }.toSet(),
            included = WebhookUtils.convert(input.includeLabels).parseEnv(variables),
            excluded = WebhookUtils.convert(input.excludeLabels).parseEnv(variables),
            includeFailedReason = { item ->
                I18Variable(
                    BK_REPO_TRIGGER_LABEL_NOT_MATCH_V2,
                    params = listOf(item)
                ).toJsonStr()
            },
            excludedFailedReason = { item ->
                I18Variable(
                    BK_REPO_TRIGGER_LABEL_IGNORED_V2,
                    params = listOf(item)
                ).toJsonStr()
            }
        )
        // 优先级过滤
        val priorityFilter = ContainsFilter(
            pipelineId = taskId,
            filterName = "tapdPriorityFilter",
            triggerOn = triggerPriority,
            included = WebhookUtils.convert(input.includePriority).parseEnv(variables),
            failedReason = I18Variable(
                code = BK_TAPD_TRIGGER_PRIORITY_NOT_MATCH,
                params = listOf()
            ).toJsonStr()
        )
        // 状态过滤：排除优先，空监听等价监听全部状态；triggerOn 与配置值均为中文状态名
        val currentStatus = body.getCurrentStatusName()
        // 表单中状态为中文名，多个用英文逗号分隔；先拆分再去空白并解析流水线变量
        val includedStatuses = WebhookUtils.convert(input.includeStatuses).parseEnv(variables)
        val excludedStatuses = WebhookUtils.convert(input.excludeStatuses).parseEnv(variables)
        // 先执行排除过滤，命中排除状态后由过滤器链短路，保证排除优先且失败原因不被覆盖
        val statusExcludeFilter = NotContainsFilter(
            pipelineId = taskId,
            filterName = "tapdStatusExclude",
            triggerOn = currentStatus,
            excluded = excludedStatuses,
            failedReason = I18Variable(
                code = BK_TAPD_STATUS_IGNORED,
                params = listOf(currentStatus)
            ).toJsonStr()
        )
        val statusIncludeFilter = ContainsFilter(
            pipelineId = taskId,
            filterName = "tapdStatusInclude",
            triggerOn = currentStatus,
            included = includedStatuses,
            failedReason = I18Variable(
                code = BK_TAPD_STATUS_NOT_MATCH,
                params = listOf(currentStatus)
            ).toJsonStr()
        )
        // 当前处理人过滤
        val finalTriggerOwner = triggerOwner.split(";").firstOrNull() ?: ""
        val ownerFilter = UserFilter(
            filterName = "tapdOwner",
            pipelineId = taskId,
            triggerOnUser = finalTriggerOwner,
            includedUsers = input.includeOwner?.parseEnv(variables) ?: listOf(),
            excludedUsers = input.excludeOwner?.parseEnv(variables) ?: listOf(),
            includedFailedReason = I18Variable(
                code = BK_REPO_TRIGGER_OWNER_NOT_MATCH_V2,
                params = listOf(finalTriggerOwner)
            ).toJsonStr(),
            excludedFailedReason = I18Variable(
                code = BK_REPO_TRIGGER_OWNER_IGNORED_V2,
                params = listOf(finalTriggerOwner)
            ).toJsonStr()
        )
        listOf(
            eventFromFilter, actionFilter, userFilter,
            labelFilter, priorityFilter,
            statusExcludeFilter, statusIncludeFilter,
            ownerFilter
        )
    }

    private fun List<String>.parseEnv(variables: Map<String, String>): List<String> {
        return this.map { EnvUtils.parseEnv(it, variables) }.filter { it.isNotBlank() }
    }
}
