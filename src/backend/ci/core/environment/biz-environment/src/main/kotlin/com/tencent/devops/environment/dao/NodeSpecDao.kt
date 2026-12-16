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

package com.tencent.devops.environment.dao

import com.tencent.devops.environment.service.thirdpartyagent.AgentResourceParser.NodeHostSpec
import com.tencent.devops.model.environment.tables.TNodeSpec
import com.tencent.devops.model.environment.tables.records.TNodeSpecRecord
import org.jooq.DSLContext
import org.jooq.impl.DSL
import org.springframework.stereotype.Repository
import java.time.LocalDateTime

@Repository
class NodeSpecDao {

    /**
     * 原子 upsert 节点静态硬件规格。
     * - 主键为 (PROJECT_ID, NODE_ID)（与 T_NODE_DOCKER_CONFIG 一致，且与 T_NODE.NODE_ID 1:1 对应），
     *   同一项目内按主键覆盖更新，不会跨项目静默覆写。
     * - 预期行为：局部指标上报（仅含 CPU 或仅含内存）时通过 COALESCE 保留另一侧已有值，
     *   因此单次缺失某项指标不会清空已有规格；如需清空/删除请走显式删除接口。
     */
    fun upsert(
        dslContext: DSLContext,
        projectId: String,
        nodeId: Long,
        agentId: Long?,
        spec: NodeHostSpec
    ) {
        val now = LocalDateTime.now()
        with(TNodeSpec.T_NODE_SPEC) {
            dslContext.insertInto(
                this,
                PROJECT_ID,
                NODE_ID,
                AGENT_ID,
                NCPUS,
                MEM_TOTAL_BYTES,
                MEM_TOTAL_NUM,
                MEM_TOTAL_DISPLAY,
                UPDATED_TIME
            ).values(
                projectId,
                nodeId,
                agentId,
                spec.ncpus,
                spec.memTotalBytes,
                spec.memTotalNum,
                spec.memTotalDisplay,
                now
            ).onDuplicateKeyUpdate()
                .set(AGENT_ID, DSL.coalesce(DSL.`val`(agentId, AGENT_ID), AGENT_ID))
                .set(NCPUS, DSL.coalesce(DSL.`val`(spec.ncpus, NCPUS), NCPUS))
                .set(MEM_TOTAL_BYTES, DSL.coalesce(DSL.`val`(spec.memTotalBytes, MEM_TOTAL_BYTES), MEM_TOTAL_BYTES))
                .set(MEM_TOTAL_NUM, DSL.coalesce(DSL.`val`(spec.memTotalNum, MEM_TOTAL_NUM), MEM_TOTAL_NUM))
                .set(
                    MEM_TOTAL_DISPLAY,
                    DSL.coalesce(DSL.`val`(spec.memTotalDisplay, MEM_TOTAL_DISPLAY), MEM_TOTAL_DISPLAY)
                )
                .set(UPDATED_TIME, now)
                .execute()
        }
    }

    /**
     * 原子 upsert 节点当前并发占用（心跳同步）；仅在占用值实际变化时更新占用字段与 UPDATED_TIME，保留静态硬件规格字段不动。
     * - 值未变化时所有列求值均与原行一致，InnoDB 跳过实际行写、二级索引维护与 binlog（返回 0），避免空闲心跳写放大；
     * - 若节点先收到心跳、尚未收到首次监控上报（或关闭了监控上报），本方法会先插入一行仅含占用字段、NCPUS/MEM_TOTAL_* 为 NULL
     *   的未完成记录，属于预期行为，读取与排序逻辑均已按字段级 NULL 兼容处理。
     */
    fun upsertBusyTaskCounts(
        dslContext: DSLContext,
        projectId: String,
        nodeId: Long,
        agentId: Long?,
        busyTaskSize: Int,
        dockerBusyTaskSize: Int
    ): Int {
        val now = LocalDateTime.now()
        with(TNodeSpec.T_NODE_SPEC) {
            val unchanged = BUSY_TASK_SIZE.isNotDistinctFrom(busyTaskSize)
                .and(DOCKER_BUSY_TASK_SIZE.isNotDistinctFrom(dockerBusyTaskSize))
            // 注意：MySQL ON DUPLICATE KEY UPDATE 按从左到右顺序求值，AGENT_ID/UPDATED_TIME 必须在
            // BUSY_TASK_SIZE/DOCKER_BUSY_TASK_SIZE 之前求值，才能拿旧值判断是否变化。
            return dslContext.insertInto(
                this,
                PROJECT_ID,
                NODE_ID,
                AGENT_ID,
                BUSY_TASK_SIZE,
                DOCKER_BUSY_TASK_SIZE,
                UPDATED_TIME
            ).values(
                projectId,
                nodeId,
                agentId,
                busyTaskSize,
                dockerBusyTaskSize,
                now
            ).onDuplicateKeyUpdate()
                .set(
                    AGENT_ID,
                    DSL.`when`(unchanged, AGENT_ID).otherwise(DSL.coalesce(DSL.`val`(agentId, AGENT_ID), AGENT_ID))
                )
                .set(UPDATED_TIME, DSL.`when`(unchanged, UPDATED_TIME).otherwise(now))
                .set(BUSY_TASK_SIZE, busyTaskSize)
                .set(DOCKER_BUSY_TASK_SIZE, dockerBusyTaskSize)
                .execute()
        }
    }

    fun listByNodeIds(
        dslContext: DSLContext,
        projectId: String,
        nodeIds: Collection<Long>
    ): Map<Long, TNodeSpecRecord> {
        if (nodeIds.isEmpty()) {
            return emptyMap()
        }
        val result = mutableMapOf<Long, TNodeSpecRecord>()
        with(TNodeSpec.T_NODE_SPEC) {
            nodeIds.distinct().chunked(QUERY_CHUNK_SIZE).forEach { chunk ->
                dslContext.selectFrom(this)
                    .where(PROJECT_ID.eq(projectId))
                    .and(NODE_ID.`in`(chunk))
                    .fetch()
                    .forEach { record ->
                        result[record.nodeId] = record
                    }
            }
        }
        return result
    }

    fun transferNodeSpec(
        dslContext: DSLContext,
        sourceProjectId: String,
        targetProjectId: String,
        nodeId: Long
    ): Int {
        return with(TNodeSpec.T_NODE_SPEC) {
            dslContext.update(this)
                .set(PROJECT_ID, targetProjectId)
                .where(PROJECT_ID.eq(sourceProjectId))
                .and(NODE_ID.eq(nodeId))
                .execute()
        }
    }

    fun deleteByNodeIds(dslContext: DSLContext, projectId: String, nodeIds: Collection<Long>) {
        if (nodeIds.isEmpty()) {
            return
        }
        with(TNodeSpec.T_NODE_SPEC) {
            nodeIds.distinct().chunked(QUERY_CHUNK_SIZE).forEach { chunk ->
                dslContext.deleteFrom(this)
                    .where(PROJECT_ID.eq(projectId))
                    .and(NODE_ID.`in`(chunk))
                    .execute()
            }
        }
    }

    companion object {
        private const val QUERY_CHUNK_SIZE = 500
    }
}
