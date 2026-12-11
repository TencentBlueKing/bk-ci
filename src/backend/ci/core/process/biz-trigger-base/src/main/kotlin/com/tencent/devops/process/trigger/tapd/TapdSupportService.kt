/*
 * Tencent is pleased to support the open source community by making BK-CI 蓝鲸持续集成平台 available.
 *
 * Copyright (C) 2019 Tencent.  All rights reserved.
 *
 * BK-CI 蓝鲸持续集成平台 is licensed under the MIT license.
 *
 * A copy of the MIT License is included in this file.
 */

package com.tencent.devops.process.trigger.tapd

import com.github.benmanes.caffeine.cache.Cache
import com.github.benmanes.caffeine.cache.Caffeine
import com.tencent.devops.common.client.Client
import com.tencent.devops.repository.api.tapd.ServiceTapdResource
import com.tencent.devops.scm.pojo.tapd.TapdBug
import com.tencent.devops.scm.pojo.tapd.TapdBugFieldConfig
import com.tencent.devops.scm.pojo.tapd.TapdStory
import com.tencent.devops.scm.pojo.tapd.TapdWorkspace
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.util.concurrent.TimeUnit

/**
 * TAPD 支持服务
 */
@Service
class TapdSupportService(private val client: Client) {

    /**
     * TAPD 项目信息本地缓存
     *
     * 项目名基本不会变化，缓存 1 小时可显著减少远端调用；
     * 查询失败或返回空时不缓存，避免瞬时故障被长期记忆。
     */
    private val workspaceCache: Cache<String, TapdWorkspace> = Caffeine.newBuilder()
        .maximumSize(WORKSPACE_CACHE_MAX_SIZE)
        .expireAfterWrite(WORKSPACE_CACHE_EXPIRE_HOURS, TimeUnit.HOURS)
        .build()

    /**
     * TAPD 状态中英文映射本地缓存
     *
     * 项目自定义工作流的状态很少变动，按「项目 ID + 事件类型」缓存可避免每个 Webhook 事件
     * 都发起一次 repository 服务调用；查询失败或返回空时不缓存，避免瞬时故障被长期记忆。
     * 这是 repository 服务缓存之上的第二级缓存，过期时间更短。
     */
    private val statusMapCache: Cache<String, Map<String, String>> = Caffeine.newBuilder()
        .maximumSize(STATUS_MAP_CACHE_MAX_SIZE)
        .expireAfterWrite(STATUS_MAP_CACHE_EXPIRE_MINUTES, TimeUnit.MINUTES)
        .build()

    /**
     * 查询 TAPD 需求详情
     */
    fun getStoryInfo(workspaceId: String, storyId: String): TapdStory? {
        if (workspaceId.isBlank() || storyId.isBlank()) {
            logger.warn("invalid tapd story query|workspaceId=$workspaceId|storyId=$storyId")
            return null
        }
        return try {
            client.get(ServiceTapdResource::class).getStoryInfo(
                workspaceId = workspaceId,
                storyId = storyId
            ).data
        } catch (ignored: Exception) {
            logger.warn("fail to query tapd story|workspaceId=$workspaceId|storyId=$storyId", ignored)
            null
        }
    }

    /**
     * 查询 TAPD 缺陷详情
     */
    fun getBugInfo(workspaceId: String, bugId: String): TapdBug? {
        if (workspaceId.isBlank() || bugId.isBlank()) {
            logger.warn("invalid tapd bug query|workspaceId=$workspaceId|bugId=$bugId")
            return null
        }
        return try {
            client.get(ServiceTapdResource::class).getBugInfo(
                workspaceId = workspaceId,
                bugId = bugId
            ).data
        } catch (ignored: Exception) {
            logger.warn("fail to query tapd bug|workspaceId=$workspaceId|bugId=$bugId", ignored)
            null
        }
    }

    /**
     * 查询 TAPD 缺陷详情
     */
    fun getBugFieldsInfo(workspaceId: String): TapdBugFieldConfig? {
        if (workspaceId.isBlank()) {
            logger.warn("invalid tapd bug fields query|workspaceId=$workspaceId")
            return null
        }
        return try {
            client.get(ServiceTapdResource::class).getBugFieldsInfo(
                workspaceId = workspaceId
            ).data
        } catch (ignored: Exception) {
            logger.warn("fail to query tapd bug|workspaceId=$workspaceId", ignored)
            null
        }
    }

    /**
     * 查询 TAPD 状态英文 key 到中文状态名映射（带本地缓存）
     *
     * 按「项目 ID + 事件类型（忽略大小写）」缓存；refresh 为 true 时绕过本地缓存，
     * 并透传给 repository 服务强制重新拉取 TAPD 配置，成功后覆盖缓存，保证工作流新增状态后立即生效。
     * 重新拉取失败时保留旧缓存作为兜底；失败时返回 null，
     * 由调用方写入映射失败标记并记录触发失败事件。
     */
    fun getStatusMap(
        workspaceId: String,
        eventType: String,
        refresh: Boolean = false
    ): Map<String, String>? {
        if (workspaceId.isBlank() || eventType.isBlank()) {
            logger.error("invalid tapd status map query|workspaceId=$workspaceId|eventType=$eventType")
            return null
        }
        val normalizedEventType = eventType.uppercase()
        val cacheKey = "$workspaceId|$normalizedEventType"
        // 强制刷新时只绕过读缓存，不提前清除旧值：重新拉取失败时旧映射仍可作为兜底
        if (!refresh) {
            statusMapCache.getIfPresent(cacheKey)?.let { return it }
        }
        return try {
            val result = client.get(ServiceTapdResource::class).statusMap(
                workspaceId = workspaceId,
                eventType = normalizedEventType,
                refresh = refresh
            ).data
            if (result.isNullOrEmpty()) {
                logger.error("empty tapd status map|workspaceId=$workspaceId|eventType=$normalizedEventType")
                null
            } else {
                statusMapCache.put(cacheKey, result)
                result
            }
        } catch (ignored: Exception) {
            logger.error(
                "fail to query tapd status map|workspaceId=$workspaceId|eventType=$normalizedEventType",
                ignored
            )
            null
        }
    }

    /**
     * 查询 TAPD 项目信息（带本地缓存）
     */
    fun getWorkspaceInfo(workspaceId: String): TapdWorkspace? {
        if (workspaceId.isBlank()) {
            logger.warn("invalid tapd workspace query|workspaceId=$workspaceId")
            return null
        }
        workspaceCache.getIfPresent(workspaceId)?.let { return it }
        return try {
            val info = client.get(ServiceTapdResource::class).getWorkspaceInfo(
                workspaceId = workspaceId
            ).data
            info?.also { workspaceCache.put(workspaceId, it) }
        } catch (ignored: Exception) {
            logger.warn("fail to query tapd workspace|workspaceId=$workspaceId", ignored)
            null
        }
    }

    companion object {
        private val logger = LoggerFactory.getLogger(TapdSupportService::class.java)
        private const val WORKSPACE_CACHE_MAX_SIZE = 1000L
        private const val WORKSPACE_CACHE_EXPIRE_HOURS = 1L
        private const val STATUS_MAP_CACHE_MAX_SIZE = 2000L
        private const val STATUS_MAP_CACHE_EXPIRE_MINUTES = 10L
    }
}
