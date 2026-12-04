package com.tencent.devops.environment.dao.thirdpartyagent

import com.tencent.devops.environment.pojo.AgentResourceSnapshot
import com.tencent.devops.model.environment.tables.TAgentResourceSnapshot.T_AGENT_RESOURCE_SNAPSHOT
import org.jooq.DSLContext
import org.springframework.stereotype.Repository

@Repository
class AgentResourceSnapshotDao {

    /**
     * 单个 Agent 的采集循环逐批同步上报，按各指标的采样时间合并，串行处理乱序或重复样本时保留较新值。
     * 读取旧快照和写回分两步执行；如果同一 Agent 的请求在服务端重叠，后写入的快照可能覆盖另一批的更新。
     * 快照有效期由读取时的 [AgentResourceSnapshot.MAX_AGE_MILLIS] 判定，Agent 非正常状态时由调用方过滤。
     */
    fun save(context: DSLContext, projectId: String, agentId: Long, value: AgentResourceSnapshot) {
        with(T_AGENT_RESOURCE_SNAPSHOT) {
            val old = context.selectFrom(this).where(AGENT_ID.eq(agentId)).fetchOne()
            fun newer(time: Long?, previous: Long?) = time != null && time > (previous ?: 0L)
            val cpuNew = newer(value.cpuTime, old?.cpuTime)
            val memoryNew = newer(value.memoryTime, old?.memoryTime)
            val diskNew = newer(value.diskTime, old?.diskTime)
            if (!cpuNew && !memoryNew && !diskNew) return
            val row = context.newRecord(this)
            row.agentId = agentId
            row.projectId = projectId
            row.cpuIdle = if (cpuNew) value.cpu else old?.cpuIdle
            row.cpuTime = if (cpuNew) value.cpuTime else old?.cpuTime
            row.memoryAvailable = if (memoryNew) value.memory else old?.memoryAvailable
            row.memoryTime = if (memoryNew) value.memoryTime else old?.memoryTime
            row.diskFree = if (diskNew) value.disk else old?.diskFree
            row.diskTime = if (diskNew) value.diskTime else old?.diskTime
            row.updatedTime = System.currentTimeMillis()
            context.insertInto(this).set(row).onDuplicateKeyUpdate().set(row).execute()
        }
    }

    fun list(context: DSLContext, agentIds: Collection<Long>): Map<Long, AgentResourceSnapshot> {
        if (agentIds.isEmpty()) return emptyMap()
        return agentIds.chunked(CHUNK_SIZE).flatMap { ids ->
            with(T_AGENT_RESOURCE_SNAPSHOT) {
                context.selectFrom(this).where(AGENT_ID.`in`(ids))
                    .and(UPDATED_TIME.ge(System.currentTimeMillis() - AgentResourceSnapshot.MAX_AGE_MILLIS)).fetch()
            }
        }.associate { row ->
            row.agentId to AgentResourceSnapshot(
                row.cpuIdle, row.cpuTime, row.memoryAvailable, row.memoryTime, row.diskFree, row.diskTime
            )
        }
    }

    /** 删除过期快照（包括已删除 Agent 遗留的快照），单次最多 [limit] 条 */
    fun cleanExpired(context: DSLContext, expiredBefore: Long, limit: Int): Int {
        with(T_AGENT_RESOURCE_SNAPSHOT) {
            return context.deleteFrom(this).where(UPDATED_TIME.lt(expiredBefore)).limit(limit).execute()
        }
    }

    companion object {
        private const val CHUNK_SIZE = 500
    }
}
