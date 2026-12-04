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
 * documentation files (the "Software"), to deal in the Software without restriction, including without limitation
 * the rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the Software, and to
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

package com.tencent.devops.repository.sdk.tapd.service

import com.github.benmanes.caffeine.cache.Cache
import com.github.benmanes.caffeine.cache.Caffeine
import com.tencent.devops.common.api.exception.InvalidParamException
import com.tencent.devops.scm.pojo.tapd.TapdAuthorizedWorkspaces
import com.tencent.devops.scm.pojo.tapd.TapdStatusOption
import com.tencent.devops.scm.pojo.tapd.TapdWorkspaceOption
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.stereotype.Service
import java.util.concurrent.TimeUnit

/**
 * TAPD 触发器下拉选项与状态映射服务
 *
     * 项目自定义工作流的状态很少变动，状态映射按「项目 ID + 事件类型」缓存在本地，
     * 避免下拉请求和 Webhook 事件反复调用 TAPD OpenAPI。授权校验仍在每次调用时实时执行，
     * 项目授权被回收后立即不再返回状态数据；查询失败或空结果不写缓存，避免瞬时故障被长期记忆。
     * 工作流新增状态导致缓存中缺少状态 key 时，调用方可通过 refresh 绕过缓存重新拉取并覆盖。
 */
@Service
class TapdDropdownService @Autowired constructor(
    private val tapdItemService: ITapdItemService
) {

    /**
     * TAPD 状态中英文映射本地缓存
     */
    private val statusMapCache: Cache<String, Map<String, String>> = Caffeine.newBuilder()
        .maximumSize(STATUS_MAP_CACHE_MAX_SIZE)
        .expireAfterWrite(STATUS_MAP_CACHE_EXPIRE_HOURS, TimeUnit.HOURS)
        .build()

    /**
     * 当前用户可见且应用已授权或已安装的 TAPD 项目下拉选项
     *
     * 未授权项目不展示；授权集合未知时返回空列表。授权集合每次实时拉取。
     */
    fun workspaceOptions(userId: String): List<TapdWorkspaceOption> {
        if (userId.isBlank()) {
            logger.warn("invalid tapd workspace options query")
            return emptyList()
        }
        return try {
            val authorized = authorizedWorkspaces()
            if (!authorized.known) {
                logger.warn("tapd authorized workspaces unknown, return empty workspace options")
                return emptyList()
            }
            val workspaces = tapdItemService.listParticipantWorkspaces(nick = userId)
            if (workspaces.isEmpty()) {
                logger.warn("tapd participant workspaces is empty")
                return emptyList()
            }
            workspaces.mapNotNull { it.workspace }
                .filter { it.id.isNotBlank() && authorized.workspaceIds.contains(it.id) }
                .distinctBy { it.id }
                .map { workspace ->
                    TapdWorkspaceOption(
                        id = workspace.id,
                        name = workspace.name,
                        status = workspace.status,
                        disabled = false
                    )
                }
        } catch (ignored: Exception) {
            logger.error("fail to build tapd workspace options", ignored)
            emptyList()
        }
    }

    /**
     * 按项目 ID 与事件类型返回中文状态名下拉选项
     *
     * id 与 name 均为中文状态名，前端和 PAC/模型保存值均为中文。
     * 状态映射优先读本地缓存，缓存未命中时才请求 TAPD OpenAPI。
     */
    fun statusOptions(workspaceId: String, eventType: String): List<TapdStatusOption> {
        val normalizedEventType = normalizeEventType(workspaceId, eventType)
        return try {
            val authorized = authorizedWorkspaces()
            if (!authorized.known || !authorized.workspaceIds.contains(workspaceId)) {
                logger.warn(
                    "tapd status options skipped for unknown or unauthorized workspace|" +
                        "workspaceId=$workspaceId|eventType=$normalizedEventType|authorizedKnown=${authorized.known}"
                )
                return emptyList()
            }
            loadStatusMap(workspaceId, normalizedEventType)
                .map { (_, chineseName) -> TapdStatusOption(id = chineseName, name = chineseName) }
                .sortedBy { it.id }
        } catch (ignored: Exception) {
            logger.error(
                "fail to build tapd status options|workspaceId=$workspaceId|eventType=$normalizedEventType",
                ignored
            )
            emptyList()
        }
    }

    /**
     * 查询 TAPD 状态映射（带本地缓存）
     *
     * 返回 Map<英文状态 key, 中文状态名>。按「项目 ID + 事件类型」缓存；
     * refresh 为 true 时绕过缓存重新拉取并在成功后覆盖缓存，用于工作流新增状态等场景。
     */
    fun statusMap(workspaceId: String, eventType: String, refresh: Boolean = false): Map<String, String> {
        val normalizedEventType = normalizeEventType(workspaceId, eventType)
        val authorized = authorizedWorkspaces()
        if (!authorized.known || !authorized.workspaceIds.contains(workspaceId)) {
            throw IllegalStateException(
                "tapd status map unavailable: unknown or unauthorized workspace|" +
                    "workspaceId=$workspaceId|eventType=$normalizedEventType|authorizedKnown=${authorized.known}"
            )
        }
        return loadStatusMap(workspaceId, normalizedEventType, refresh)
    }

    /**
     * 实时聚合已授权与已安装项目；任一数据源失败时返回 unknown。
     */
    fun authorizedWorkspaces(): TapdAuthorizedWorkspaces {
        return try {
            val granted = tapdItemService.listGrantedWorkspaceIds()
            val installed = tapdItemService.listInstalledWorkspaceIds()
            if (granted == null || installed == null) {
                logger.error(
                    "tapd authorized workspaces unknown|grantedKnown=${granted != null}|" +
                        "installedKnown=${installed != null}"
                )
                return TapdAuthorizedWorkspaces(known = false)
            }
            TapdAuthorizedWorkspaces(
                known = true,
                workspaceIds = (granted + installed).toSet()
            )
        } catch (ignored: Exception) {
            logger.error("fail to load tapd authorized workspaces", ignored)
            TapdAuthorizedWorkspaces(known = false)
        }
    }

    private fun normalizeEventType(workspaceId: String, eventType: String): String {
        if (workspaceId.isBlank()) {
            throw InvalidParamException(message = "workspaceId is blank", params = arrayOf("workspaceId"))
        }
        return when {
            eventType.equals(EVENT_TYPE_STORY, ignoreCase = true) -> EVENT_TYPE_STORY
            eventType.equals(EVENT_TYPE_BUG, ignoreCase = true) -> EVENT_TYPE_BUG
            else -> throw InvalidParamException(
                message = "unsupported tapd eventType",
                params = arrayOf("eventType")
            )
        }
    }

    private fun loadStatusMap(
        workspaceId: String,
        normalizedEventType: String,
        refresh: Boolean = false
    ): Map<String, String> {
        val cacheKey = "$workspaceId|$normalizedEventType"
        // 强制刷新时只绕过读缓存，不提前清除旧值：重新拉取失败时旧映射仍可作为兜底
        if (!refresh) {
            statusMapCache.getIfPresent(cacheKey)?.let { return it }
        }
        val options = when (normalizedEventType) {
            EVENT_TYPE_STORY -> tapdItemService.getStoryFieldConfig(workspaceId)?.status?.options
            else -> tapdItemService.getBugFieldConfig(workspaceId, true)?.status?.options
        }
        if (options == null) {
            throw IllegalStateException(
                "tapd status options unavailable|workspaceId=$workspaceId|eventType=$normalizedEventType"
            )
        }
        val duplicateNames = options.entries.groupBy({ it.value }, { it.key }).filter { it.value.size > 1 }
        if (duplicateNames.isNotEmpty()) {
            logger.error(
                "duplicate tapd status names|workspaceId=$workspaceId|eventType=$normalizedEventType|" +
                    "duplicates=$duplicateNames"
            )
        }
        // 查询失败或空结果不写缓存，避免瞬时故障期间的事件长期映射失败
        if (options.isNotEmpty()) {
            statusMapCache.put(cacheKey, options)
        }
        return options
    }

    companion object {
        private val logger = LoggerFactory.getLogger(TapdDropdownService::class.java)
        private const val EVENT_TYPE_STORY = "STORY"
        private const val EVENT_TYPE_BUG = "BUG"
        private const val STATUS_MAP_CACHE_MAX_SIZE = 2000L
        private const val STATUS_MAP_CACHE_EXPIRE_HOURS = 1L
    }
}
