package com.tencent.devops.environment.dao.thirdpartyagent

import com.tencent.devops.environment.pojo.AgentResourceSnapshot
import com.tencent.devops.model.environment.tables.TAgentResourceSnapshot.T_AGENT_RESOURCE_SNAPSHOT
import org.jooq.DSLContext
import org.jooq.Field
import org.jooq.impl.DSL
import org.springframework.stereotype.Repository

@Repository
class AgentResourceSnapshotDao {

    /** 按各自采样时间原子合并，不让乱序或并发到达的批次覆盖同一 Agent 的较新指标。 */
    fun save(context: DSLContext, projectId: String, agentId: Long, value: AgentResourceSnapshot) {
        val cpuTime = value.cpuTime?.takeIf { it > 0 }
        val memoryTime = value.memoryTime?.takeIf { it > 0 }
        val diskTime = value.diskTime?.takeIf { it > 0 }
        if (cpuTime == null && memoryTime == null && diskTime == null) return

        fun newer(field: Field<Long>, time: Long?) =
            if (time == null) DSL.falseCondition() else field.isNull.or(field.lt(time))

        with(T_AGENT_RESOURCE_SNAPSHOT) {
            val cpuNew = newer(CPU_TIME, cpuTime)
            val memoryNew = newer(MEMORY_TIME, memoryTime)
            val diskNew = newer(DISK_TIME, diskTime)
            val changed = cpuNew.or(memoryNew).or(diskNew)
            val now = System.currentTimeMillis()
            context.insertInto(
                this, AGENT_ID, PROJECT_ID, CPU_IDLE, CPU_TIME, MEMORY_AVAILABLE, MEMORY_TIME,
                DISK_FREE, DISK_TIME, UPDATED_TIME
            ).values(
                agentId, projectId, value.cpu.takeIf { cpuTime != null }, cpuTime,
                value.memory.takeIf { memoryTime != null }, memoryTime,
                value.disk.takeIf { diskTime != null }, diskTime, now
            ).onDuplicateKeyUpdate()
                // MySQL 从左到右赋值，先用原采样时间判断是否刷新，再依次更新指标值和时间。
                .set(PROJECT_ID, DSL.`when`(changed, projectId).otherwise(PROJECT_ID))
                .set(UPDATED_TIME, DSL.`when`(
                    /* condition = */ changed,
                    /* result = */ DSL.greatest(UPDATED_TIME, DSL.`val`(now))
                ).otherwise(UPDATED_TIME))
                .set(CPU_IDLE, DSL.`when`(cpuNew, value.cpu).otherwise(CPU_IDLE))
                .set(CPU_TIME, DSL.`when`(cpuNew, cpuTime).otherwise(CPU_TIME))
                .set(MEMORY_AVAILABLE, DSL.`when`(memoryNew, value.memory).otherwise(MEMORY_AVAILABLE))
                .set(MEMORY_TIME, DSL.`when`(memoryNew, memoryTime).otherwise(MEMORY_TIME))
                .set(DISK_FREE, DSL.`when`(diskNew, value.disk).otherwise(DISK_FREE))
                .set(DISK_TIME, DSL.`when`(diskNew, diskTime).otherwise(DISK_TIME))
                .execute()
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
