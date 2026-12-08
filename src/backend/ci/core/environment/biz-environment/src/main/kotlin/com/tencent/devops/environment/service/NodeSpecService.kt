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

package com.tencent.devops.environment.service

import com.github.benmanes.caffeine.cache.Cache
import com.github.benmanes.caffeine.cache.Caffeine
import com.tencent.devops.environment.dao.NodeSpecDao
import com.tencent.devops.environment.service.thirdpartyagent.AgentResourceParser.NodeHostSpec
import com.tencent.devops.model.environment.tables.records.TNodeSpecRecord
import org.jooq.DSLContext
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.stereotype.Service
import java.util.concurrent.TimeUnit

/**
 * 节点静态硬件规格（CPU 核数、总内存）与当前并发占用读写服务。
 * - 静态规格：本地 1 小时 Caffeine 缓存判重，稳态下几乎零写库；
 * - 并发占用：本地 5 分钟 Caffeine 缓存判重 + DAO 条件无变不写保护，值变更或节点恢复上线时立即写库，
 *   缓存过期或切到其他实例时若 DB 值未变化则 InnoDB 零行更新（不写 binlog、不改索引），兼顾零 Redis 读与极低写压力。
 */
@Service
class NodeSpecService @Autowired constructor(
    private val dslContext: DSLContext,
    private val nodeSpecDao: NodeSpecDao
) {
    private data class CachedSpec(
        val projectId: String,
        val agentId: Long?,
        val ncpus: Int?,
        val memTotalBytes: Long?
    )

    private data class CachedBusy(
        val projectId: String,
        val busyTaskSize: Int,
        val dockerBusyTaskSize: Int
    )

    private val writtenCache: Cache<Long, CachedSpec> = Caffeine.newBuilder()
        .maximumSize(CACHE_MAX_SIZE)
        .expireAfterWrite(CACHE_EXPIRE_HOURS, TimeUnit.HOURS)
        .build()

    private val busyWrittenCache: Cache<Long, CachedBusy> = Caffeine.newBuilder()
        .maximumSize(CACHE_MAX_SIZE)
        .expireAfterWrite(BUSY_CACHE_EXPIRE_MINUTES, TimeUnit.MINUTES)
        .build()

    /**
     * 仅当规格首次写入、缓存过期或值发生变化时才落库，避免监控高频上报产生写放大。
     * 缓存键按全局唯一的 nodeId 索引（与 T_NODE_SPEC 主键 1:1，便于节点转移/删除时按 nodeId 精准失效）；
     * 若缓存命中但 projectId 发生变化，则强制覆写 DB 且不沿用旧项目的缓存字段。
     */
    fun saveIfChanged(projectId: String, nodeId: Long, agentId: Long?, spec: NodeHostSpec) {
        val cached = writtenCache.getIfPresent(nodeId)
        val sameProjectCached = cached?.takeIf { it.projectId == projectId }
        val cpusUnchanged = spec.ncpus == null || sameProjectCached?.ncpus == spec.ncpus
        val memUnchanged = spec.memTotalBytes == null || sameProjectCached?.memTotalBytes == spec.memTotalBytes
        val agentUnchanged = agentId == null || sameProjectCached?.agentId == agentId
        if (sameProjectCached != null && cpusUnchanged && memUnchanged && agentUnchanged) {
            return
        }
        if (cached != null && cached.projectId != projectId) {
            logger.info("node spec projectId changed in cache|$nodeId|${cached.projectId}->$projectId")
        }
        try {
            nodeSpecDao.upsert(dslContext, projectId, nodeId, agentId, spec)
            writtenCache.put(
                nodeId,
                CachedSpec(
                    projectId = projectId,
                    agentId = agentId ?: sameProjectCached?.agentId,
                    ncpus = spec.ncpus ?: sameProjectCached?.ncpus,
                    memTotalBytes = spec.memTotalBytes ?: sameProjectCached?.memTotalBytes
                )
            )
        } catch (e: Exception) {
            logger.warn("save node spec failed|$projectId|$nodeId|$agentId", e)
        }
    }

    /**
     * 心跳同步当前并发占用（本地 5 分钟缓存判重 + DB 无变跳过写，零额外 Redis 读）。
     * - 值变化、首次上报或节点从异常恢复上线（forceRefresh=true）时立即落库；
     * - 值未变化时在 5 分钟内直接命中本地缓存跳过；缓存过期或切实例后 DAO 仍会对比原值，未变则不触发实际行写。
     * 任何异常仅记日志，不影响 Agent 主心跳链路。
     */
    fun saveBusyIfChanged(
        projectId: String,
        nodeId: Long,
        agentId: Long?,
        busyTaskSize: Int,
        dockerBusyTaskSize: Int,
        forceRefresh: Boolean = false
    ) {
        val cached = if (forceRefresh) null else busyWrittenCache.getIfPresent(nodeId)
        if (cached != null &&
            cached.projectId == projectId &&
            cached.busyTaskSize == busyTaskSize &&
            cached.dockerBusyTaskSize == dockerBusyTaskSize
        ) {
            return
        }
        try {
            nodeSpecDao.upsertBusyTaskCounts(
                dslContext = dslContext,
                projectId = projectId,
                nodeId = nodeId,
                agentId = agentId,
                busyTaskSize = busyTaskSize,
                dockerBusyTaskSize = dockerBusyTaskSize
            )
            busyWrittenCache.put(nodeId, CachedBusy(projectId, busyTaskSize, dockerBusyTaskSize))
        } catch (e: Exception) {
            logger.warn("save node busy task counts failed|$projectId|$nodeId|$agentId", e)
        }
    }

    fun listByNodeIds(projectId: String, nodeIds: Collection<Long>): Map<Long, TNodeSpecRecord> {
        return nodeSpecDao.listByNodeIds(dslContext, projectId, nodeIds)
    }

    fun transferNodeSpec(
        context: DSLContext,
        sourceProjectId: String,
        targetProjectId: String,
        nodeId: Long
    ) {
        nodeSpecDao.transferNodeSpec(context, sourceProjectId, targetProjectId, nodeId)
        invalidateCache(nodeId)
    }

    fun invalidateCache(nodeId: Long) {
        writtenCache.invalidate(nodeId)
        busyWrittenCache.invalidate(nodeId)
    }

    fun deleteByNodeIds(context: DSLContext, projectId: String, nodeIds: Collection<Long>) {
        if (nodeIds.isEmpty()) {
            return
        }
        nodeSpecDao.deleteByNodeIds(context, projectId, nodeIds)
        writtenCache.invalidateAll(nodeIds)
        busyWrittenCache.invalidateAll(nodeIds)
    }

    companion object {
        private val logger = LoggerFactory.getLogger(NodeSpecService::class.java)
        private const val CACHE_MAX_SIZE = 100_000L
        private const val CACHE_EXPIRE_HOURS = 1L
        private const val BUSY_CACHE_EXPIRE_MINUTES = 5L
    }
}
