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

package com.tencent.devops.misc.dao.dispatch

import com.tencent.devops.model.dispatch.tables.TDispatchPipelineBuild
import com.tencent.devops.model.dispatch.tables.TDispatchPipelineDockerBuild
import com.tencent.devops.model.dispatch.tables.TDispatchThirdpartyAgentBuild
import com.tencent.devops.model.dispatch.tables.records.TDispatchThirdpartyAgentBuildRecord
import org.jooq.DSLContext
import org.springframework.stereotype.Repository

@Repository
class DispatchDataClearDao {

    fun deletePipelineBuildByBuildId(dslContext: DSLContext, buildId: String) {
        with(TDispatchPipelineBuild.T_DISPATCH_PIPELINE_BUILD) {
            dslContext.deleteFrom(this)
                    .where(BUILD_ID.eq(buildId))
                    .execute()
        }
    }

    fun deletePipelineDockerBuildByBuildId(dslContext: DSLContext, buildId: String) {
        with(TDispatchPipelineDockerBuild.T_DISPATCH_PIPELINE_DOCKER_BUILD) {
            dslContext.deleteFrom(this)
                .where(BUILD_ID.eq(buildId))
                .execute()
        }
    }

    fun deleteThirdpartyAgentBuildByBuildId(dslContext: DSLContext, buildId: String) {
        with(TDispatchThirdpartyAgentBuild.T_DISPATCH_THIRDPARTY_AGENT_BUILD) {
            dslContext.deleteFrom(this)
                .where(BUILD_ID.eq(buildId))
                .execute()
        }
    }

    /**
     * 下一台有构建记录的构建机：沿 idx_agent_id 定位到第一个大于 [afterAgentId] 的条目，每次只读一条索引，
     * 遍历的代价只与构建机数量有关，不依赖优化器能否用上松散索引扫描
     */
    fun getNextAgentId(dslContext: DSLContext, afterAgentId: String): String? {
        with(TDispatchThirdpartyAgentBuild.T_DISPATCH_THIRDPARTY_AGENT_BUILD) {
            return dslContext.select(AGENT_ID).from(this.forceIndex("idx_agent_id"))
                .where(AGENT_ID.gt(afterAgentId))
                .orderBy(AGENT_ID.asc())
                .limit(1)
                .fetchOne(AGENT_ID)
        }
    }

    /**
     * 构建机按 ID 倒序第 [keepNum] + 1 条记录的 ID，不大于它的记录需要清理；记录不超过 [keepNum] 条时为空。
     * 只读 idx_agent_id(AGENT_ID, 隐含主键 ID)，不回表。
     */
    fun getClearBoundaryId(dslContext: DSLContext, agentId: String, keepNum: Int): Long? {
        with(TDispatchThirdpartyAgentBuild.T_DISPATCH_THIRDPARTY_AGENT_BUILD) {
            return dslContext.select(ID).from(this.forceIndex("idx_agent_id"))
                .where(AGENT_ID.eq(agentId))
                .orderBy(ID.desc())
                .limit(keepNum, 1)
                .fetchOne(ID)
        }
    }

    /**
     * 构建机 ID 在 ([afterId], [maxId]] 内的记录，按 ID 正序，只取清理需要判断的 ID、状态和创建时间。
     * 不在 SQL 中按状态和时间过滤：由调用方遇到整批都是新记录时停止，避免取不满一批时扫完整个范围。
     */
    fun listClearCandidates(
        dslContext: DSLContext,
        agentId: String,
        afterId: Long,
        maxId: Long,
        limit: Int
    ): List<TDispatchThirdpartyAgentBuildRecord> {
        with(TDispatchThirdpartyAgentBuild.T_DISPATCH_THIRDPARTY_AGENT_BUILD) {
            return dslContext.select(ID, STATUS, CREATED_TIME).from(this.forceIndex("idx_agent_id"))
                .where(AGENT_ID.eq(agentId))
                .and(ID.gt(afterId))
                .and(ID.le(maxId))
                .orderBy(ID.asc())
                .limit(limit)
                .fetchInto(this)
        }
    }

    fun deleteAgentBuildsByIds(dslContext: DSLContext, ids: Collection<Long>): Int {
        if (ids.isEmpty()) return 0
        with(TDispatchThirdpartyAgentBuild.T_DISPATCH_THIRDPARTY_AGENT_BUILD) {
            return dslContext.deleteFrom(this).where(ID.`in`(ids)).execute()
        }
    }
}
