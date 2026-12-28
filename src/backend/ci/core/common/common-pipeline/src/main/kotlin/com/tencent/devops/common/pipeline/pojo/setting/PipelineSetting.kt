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

package com.tencent.devops.common.pipeline.pojo.setting

import com.tencent.devops.common.api.pojo.PipelineAsCodeSettings
import com.tencent.devops.common.pipeline.utils.ConcurrencySubGroupPolicy
import com.tencent.devops.common.pipeline.utils.PIPELINE_RES_NUM_MIN
import com.tencent.devops.common.pipeline.utils.PIPELINE_SETTING_CONCURRENCY_GROUP_DEFAULT
import com.tencent.devops.common.pipeline.utils.PIPELINE_SETTING_MAX_CON_QUEUE_SIZE_DEFAULT
import com.tencent.devops.common.pipeline.utils.PIPELINE_SETTING_MAX_CON_QUEUE_SIZE_MAX
import com.tencent.devops.common.pipeline.utils.PIPELINE_SETTING_MAX_QUEUE_SIZE_DEFAULT
import com.tencent.devops.common.pipeline.utils.PIPELINE_SETTING_WAIT_QUEUE_TIME_MINUTE_DEFAULT
import com.tencent.devops.common.web.annotation.BkField
import com.tencent.devops.common.web.constant.BkStyleEnum
import io.swagger.v3.oas.annotations.media.Schema

@Schema(title = "流水线配置")
data class PipelineSetting(
    @get:Schema(title = "项目id", required = false, readOnly = true)
    var projectId: String = "",
    @get:Schema(title = "流水线id", required = false, readOnly = true)
    var pipelineId: String = "",

    // 流水线基础配置
    @get:Schema(title = "流水线名称", required = false)
    var pipelineName: String = "",
    @get:Schema(title = "版本", required = false)
    var version: Int = 1,
    @get:Schema(title = "描述", required = false)
    var desc: String = "",
    @get:Schema(title = "标签ID列表", required = false)
    var labels: List<String> = emptyList(),
    @get:Schema(title = "标签名称列表（仅用于前端展示，不参与数据保存）", required = false)
    var labelNames: List<String> = emptyList(),
    @field:BkField(patternStyle = BkStyleEnum.BUILD_NUM_RULE_STYLE, required = false)
    @get:Schema(title = "构建号生成规则", required = false)
    var buildNumRule: String? = null, // 构建号生成规则

    // 通知订阅相关配置
    @Deprecated("被successSubscriptionList取代")
    @get:Schema(title = "订阅成功相关", required = false)
    var successSubscription: Subscription? = Subscription(),
    @Deprecated("被failSubscriptionList取代")
    @get:Schema(title = "订阅失败相关", required = false)
    var failSubscription: Subscription? = Subscription(),
    @get:Schema(title = "订阅成功通知组", required = false)
    var successSubscriptionList: List<Subscription>? = null,
    @get:Schema(title = "订阅失败通知组", required = false)
    var failSubscriptionList: List<Subscription>? = null,
    @get:Schema(title = "订阅取消通知组", required = false)
    var cancelSubscriptionList: List<Subscription>? = null,
    @get:Schema(title = "订阅发布新版本通知组", required = false)
    var publishSubscriptionList: List<Subscription>? = null,

    // 运行控制、流水线禁用相关配置
    @get:Schema(title = "Lock 类型", required = false)
    var runLockType: PipelineRunLockType = PipelineRunLockType.SINGLE_LOCK,
    @get:Schema(title = "最大排队时长", required = false)
    var waitQueueTimeMinute: Int = PIPELINE_SETTING_WAIT_QUEUE_TIME_MINUTE_DEFAULT,
    @get:Schema(title = "最大排队数量", required = false)
    var maxQueueSize: Int = PIPELINE_SETTING_MAX_QUEUE_SIZE_DEFAULT,
    @field:BkField(patternStyle = BkStyleEnum.PIPELINE_CONCURRENCY_GROUP_STYLE, required = false)
    @get:Schema(title = "并发时,设定的group", required = false)
    var concurrencyGroup: String? = PIPELINE_SETTING_CONCURRENCY_GROUP_DEFAULT,
    @get:Schema(title = "并发时,是否相同group取消正在执行的流水线", required = false)
    var concurrencyCancelInProgress: Boolean = false,
    @get:Schema(title = "同一批标识。null 表示请求未携带，保存时沿用已有值；空白表示清空", required = false)
    var concurrencySubGroup: String? = null,
    @get:Schema(title = "并发构建数量限制", required = false)
    var maxConRunningQueueSize: Int? = PIPELINE_SETTING_MAX_CON_QUEUE_SIZE_DEFAULT, // MULTIPLE类型时，并发构建数量限制
    @get:Schema(title = "是否配置流水线变量值超长时终止执行", required = false)
    var failIfVariableInvalid: Boolean? = false,
    @get:Schema(title = "构建取消权限策略", required = false)
    var buildCancelPolicy: BuildCancelPolicy = BuildCancelPolicy.EXECUTE_PERMISSION,

    // 平台系统控制相关配置 —— 不作为生成版本的配置
    @get:Schema(title = "保存流水线编排的最大个数", required = false)
    val maxPipelineResNum: Int? = PIPELINE_RES_NUM_MIN, // 保存流水线编排的最大个数
    @get:Schema(title = "重试时清理引擎变量表", required = false)
    val cleanVariablesWhenRetry: Boolean? = false,
    @get:Schema(title = "YAML流水线特殊配置", required = false)
    var pipelineAsCodeSettings: PipelineAsCodeSettings?,
    @get:Schema(title = "创建人", required = false)
    var creator: String? = null,
    @get:Schema(title = "更新人", required = false)
    var updater: String? = null,
    @get:Schema(title = "创建时间", required = false)
    val createdTime: Long? = null,
    @get:Schema(title = "更新时间", required = false)
    val updateTime: Long? = null,
    @get:Schema(title = "环境hashId", required = false)
    var envHashId: String? = null,
    @get:Schema(title = "环境名称", required = false)
    var envName: String? = null,
    @get:Schema(title = "运行资源类型", required = false)
    var runtimeResourceType: RuntimeResourceType? = null,
    @get:Schema(title = "单体运行资源标识(avatar-id/desktop-id)", required = false)
    var runtimeResourceId: String? = null,
    @get:Schema(title = "运行资源级工作空间", required = false)
    var runtimeResourceWorkspace: String? = null,
    @get:Schema(title = "YAML是否禁用。null 表示请求未携带，保存时沿用已有值", required = false)
    var yamlLocked: Boolean? = null
) {

    /**
     * 还原运行资源。环境类资源的标识仍沿用 [envHashId]/[envName]，
     * 单体资源的标识存放在 [runtimeResourceId]。
     */
    fun runtimeResource(): RuntimeResource? = RuntimeResource.of(
        runtimeResourceType = runtimeResourceType,
        runtimeResourceId = runtimeResourceId,
        envHashId = envHashId,
        envName = envName,
        workspace = runtimeResourceWorkspace
    )

    /** 按运行资源回写各存储字段，保证四选一互斥，不会残留上一次选择的标识 */
    fun applyRuntimeResource(resource: RuntimeResource) {
        runtimeResourceType = resource.type
        runtimeResourceId = resource.workspaceName
        envHashId = resource.envHashId
        envName = resource.resourceName?.takeIf { resource.group }
        runtimeResourceWorkspace = resource.workspace
    }

    /**
     * 复制/分享流水线到目标环境：沿用工作空间，同时清掉单体资源标识，
     * 避免「数字分身」等单体标识与环境标识同时残留。
     */
    fun applyTargetEnv(envHashId: String?) = applyRuntimeResource(
        RuntimeResource(
            // 源头是单体资源时无法推断目标环境属于分身还是云桌面，按只绑定环境的历史数据处理
            type = runtimeResourceType?.takeIf { it.group },
            resourceId = envHashId,
            workspace = runtimeResourceWorkspace
        )
    )

    companion object {

        fun defaultSetting(
            projectId: String,
            pipelineId: String,
            pipelineName: String,
            desc: String? = null,
            maxPipelineResNum: Int? = null,
            failSubscription: Subscription? = null,
            inheritedDialectSetting: Boolean? = null,
            pipelineDialectSetting: String? = null,
            creator: String? = null,
            updater: String? = null
        ): PipelineSetting {
            return PipelineSetting(
                projectId = projectId,
                pipelineId = pipelineId,
                pipelineName = pipelineName,
                version = 1,
                desc = desc ?: pipelineName,
                maxPipelineResNum = maxPipelineResNum ?: PIPELINE_RES_NUM_MIN,
                waitQueueTimeMinute = PIPELINE_SETTING_WAIT_QUEUE_TIME_MINUTE_DEFAULT,
                maxQueueSize = PIPELINE_SETTING_MAX_QUEUE_SIZE_DEFAULT,
                runLockType = PipelineRunLockType.MULTIPLE,
                successSubscription = null,
                failSubscription = null,
                successSubscriptionList = emptyList(),
                failSubscriptionList = failSubscription?.let { listOf(it) },
                cancelSubscriptionList = emptyList(),
                publishSubscriptionList = emptyList(),
                pipelineAsCodeSettings = PipelineAsCodeSettings.initDialect(
                    inheritedDialect = inheritedDialectSetting,
                    pipelineDialect = pipelineDialectSetting
                ),
                buildCancelPolicy = BuildCancelPolicy.RESTRICTED, // 新建流水线默认使用受限策略
                creator = creator,
                updater = creator
            )
        }
    }

    // 校验流水线的通知设置是否为空，即用户为配置或使用默认配置
    fun notifySettingIsNull(): Boolean {
        var res = true
        if (!this.successSubscriptionList.isNullOrEmpty() &&
            this.successSubscriptionList!!.any { it.types.isNotEmpty() }
        ) {
            res = false
        }
        if (!this.failSubscriptionList.isNullOrEmpty() &&
            this.failSubscriptionList!!.any { it.types.isNotEmpty() }
        ) {
            res = false
        }
        if (!this.cancelSubscriptionList.isNullOrEmpty() &&
            this.cancelSubscriptionList!!.any { it.types.isNotEmpty() }
        ) {
            res = false
        }
        if (!this.publishSubscriptionList.isNullOrEmpty() &&
            this.publishSubscriptionList!!.any { it.types.isNotEmpty() }
        ) {
            res = false
        }
        if (this.successSubscription?.types?.isNotEmpty() == true) {
            res = false
        }
        if (this.failSubscription?.types?.isNotEmpty() == true) {
            res = false
        }
        return res
    }

    // 校验流水线的并发设置是否为空，即用户未配置或使用默认配置
    fun concurrencySettingIsNull(): Boolean {
        return when (runLockType) {
            PipelineRunLockType.GROUP_LOCK -> false
            PipelineRunLockType.MULTIPLE -> {
                (maxConRunningQueueSize == null ||
                    maxConRunningQueueSize == PIPELINE_SETTING_MAX_CON_QUEUE_SIZE_DEFAULT) &&
                    waitQueueTimeMinute == PIPELINE_SETTING_WAIT_QUEUE_TIME_MINUTE_DEFAULT
            }
            else -> true
        }
    }

    fun fixSubscriptions() {
        // 只有旧数据向新数据的更新，取消旧数据的保存
        if (successSubscriptionList == null && this.successSubscription != null) {
            successSubscriptionList = listOf(this.successSubscription!!)
        }
        successSubscription = successSubscriptionList!!.firstOrNull()
        if (failSubscriptionList == null && this.failSubscription != null) {
            failSubscriptionList = listOf(this.failSubscription!!)
        }
        failSubscription = failSubscriptionList!!.firstOrNull()
    }

    fun copySubscriptionSettings(other: PipelineSetting) {
        successSubscription = other.successSubscription
        successSubscriptionList = other.successSubscriptionList
        failSubscription = other.failSubscription
        failSubscriptionList = other.failSubscriptionList
        cancelSubscriptionList = other.cancelSubscriptionList
        publishSubscriptionList = other.publishSubscriptionList
    }

    fun copyConcurrencyGroup(other: PipelineSetting) {
        runLockType = other.runLockType
        waitQueueTimeMinute = other.waitQueueTimeMinute
        maxQueueSize = other.maxQueueSize
        concurrencyGroup = other.concurrencyGroup
        concurrencyCancelInProgress = other.concurrencyCancelInProgress
        concurrencySubGroup = other.concurrencySubGroup
        maxConRunningQueueSize = other.maxConRunningQueueSize
        correctAndPadding()
    }

    /**
     * 填充不希望报错的数据并直接纠正.
     * 设置 [maxConRunningQueueSize] 为正数并且不超过 [PIPELINE_SETTING_MAX_CON_QUEUE_SIZE_MAX]
     */
    fun correctAndPadding() {
        if (maxConRunningQueueSize == null) {
            maxConRunningQueueSize = PIPELINE_SETTING_MAX_CON_QUEUE_SIZE_DEFAULT
        } else if (maxConRunningQueueSize!! !in 1..PIPELINE_SETTING_MAX_CON_QUEUE_SIZE_MAX) {
            maxConRunningQueueSize = PIPELINE_SETTING_MAX_CON_QUEUE_SIZE_MAX
        }
    }

    /**
     * 旧客户端不传同一批标识时沿用已保存的值，空白表示显式清空。
     */
    fun applyConcurrencySubGroup(existing: String?) {
        concurrencySubGroup = ConcurrencySubGroupPolicy.normalize(concurrencySubGroup, existing)
    }

    /**
     * disable-pipeline 只对开启 PAC 的流水线生效
     */
    fun fixYamlLocked(enablePac: Boolean) {
        if (!enablePac) {
            yamlLocked = false
        }
    }

    /**
     * YAML 是否禁用，存量数据通过 RUN_LOCK_TYPE = LOCK 表示 YAML 禁用
     */
    fun yamlDisabled(): Boolean {
        return yamlLocked == true || runLockType == PipelineRunLockType.LOCK
    }
}
