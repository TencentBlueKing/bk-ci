package com.tencent.devops.dispatch.dao

import com.tencent.devops.dispatch.pojo.DockerWorkerRequest
import com.tencent.devops.dispatch.pojo.ThirdPartyAgentDispatchData
import com.tencent.devops.model.dispatch.tables.TDispatchDockerStartup.T_DISPATCH_DOCKER_STARTUP as STARTUP
import com.tencent.devops.model.dispatch.tables.records.TDispatchDockerStartupRecord
import com.tencent.devops.model.dispatch.tables.records.TDispatchThirdpartyAgentBuildRecord
import java.time.LocalDateTime
import org.jooq.DSLContext
import org.jooq.JSON
import org.jooq.impl.DSL
import org.springframework.stereotype.Repository

@Repository
class DockerStartupDao {
    fun bind(
        tx: DSLContext,
        data: ThirdPartyAgentDispatchData,
        agentId: String,
        attempt: String,
        request: JSON?
    ): Boolean = with(STARTUP) {
        val count = requireNotNull(data.executeCount)
        if (request != null) {
            tx.insertInto(this)
                .columns(BUILD_ID, VM_SEQ_ID, EXECUTE_COUNT, PROJECT_ID, AGENT_ID, ATTEMPT_ID, PHASE, REQUEST)
                .values(data.buildId, data.vmSeqId, count, data.projectId, agentId, attempt, PENDING, request)
                .onDuplicateKeyIgnore().execute() == 1
        } else {
            // 换机消费只能接管自己发起的那次重排，旧消息重投不能覆盖新机器。
            tx.update(this).set(AGENT_ID, agentId).set(ATTEMPT_ID, attempt).set(PHASE, PENDING)
                .setNull(REQUEST).setNull(NEXT_TRY)
                .where(key(data.buildId, data.vmSeqId, count))
                .and(PROJECT_ID.eq(data.projectId)).and(AGENT_ID.ne(agentId))
                .and(ATTEMPT_ID.eq(data.id)).and(PHASE.eq(REASSIGNING))
                .execute() == 1
        }
    }

    fun confirm(dsl: DSLContext, worker: DockerWorkerRequest): Boolean = with(STARTUP) {
        val match = key(worker.buildId, worker.vmSeqId, worker.executeCount).and(ATTEMPT_ID.eq(worker.attemptId))
        val updated = dsl.update(this).set(PHASE, STARTED).setNull(REQUEST)
            .where(match).and(PHASE.eq(PENDING)).execute()
        // 只有重试或迟到报到才需要读库。首次报到只做一次条件更新。
        updated == 1 || dsl.fetchExists(this, match.and(PHASE.eq(STARTED)))
    }

    /** 同一任务的补发和重投共用数据库条件更新，不持有环境锁等消息。UPDATED_TIME 保留换机起点。 */
    fun takeRetry(tx: DSLContext, buildId: String, vmSeqId: String, count: Int, attempt: String):
        TDispatchDockerStartupRecord? = with(STARTUP) {
        // 使用同一数据库时钟。去重时间短于 MQ 的 5 秒延迟，避免正常重试被当成重复唤醒。
        val now = DSL.currentLocalDateTime()
        val next = DSL.field("TIMESTAMPADD(SECOND, 3, CURRENT_TIMESTAMP)", LocalDateTime::class.java)
        val match = key(buildId, vmSeqId, count).and(ATTEMPT_ID.eq(attempt)).and(PHASE.eq(REASSIGNING))
        val won = tx.update(this).set(NEXT_TRY, next).set(UPDATED_TIME, UPDATED_TIME)
            .where(match).and(NEXT_TRY.isNull.or(NEXT_TRY.le(now))).execute()
        if (won != 1) null else tx.selectFrom(this).where(match).fetchOne()
    }

    fun closeTimeout(dsl: DSLContext, data: ThirdPartyAgentDispatchData) = with(STARTUP) {
        dsl.update(this).set(PHASE, CLOSED).where(key(data.buildId, data.vmSeqId, requireNotNull(data.executeCount)))
            .and(ATTEMPT_ID.eq(data.id)).and(PHASE.eq(TIMED_OUT)).execute()
    }

    fun failReassignment(dsl: DSLContext, data: ThirdPartyAgentDispatchData): Boolean = with(STARTUP) {
        dsl.update(this).set(PHASE, TIMED_OUT).setNull(REQUEST).where(reassigning(data)).execute() == 1
    }

    fun cancelReassignment(dsl: DSLContext, data: ThirdPartyAgentDispatchData): Boolean = with(STARTUP) {
        dsl.update(this).set(PHASE, CLOSED).setNull(REQUEST).where(reassigning(data)).execute() == 1
    }

    private fun reassigning(data: ThirdPartyAgentDispatchData) = with(STARTUP) {
        key(data.buildId, data.vmSeqId, requireNotNull(data.executeCount))
            .and(ATTEMPT_ID.eq(data.id)).and(PHASE.eq(REASSIGNING))
    }

    fun deleteExpired(dsl: DSLContext): Int = with(STARTUP) {
        dsl.deleteFrom(this).where(UPDATED_TIME.lt(LocalDateTime.now().minusDays(7)))
            .and(PHASE.eq(CLOSED)).limit(CLEANUP_BATCH).execute()
    }

    fun lock(tx: DSLContext, record: TDispatchThirdpartyAgentBuildRecord): TDispatchDockerStartupRecord? =
        tx.selectFrom(STARTUP).where(key(record.buildId, record.vmSeqId, record.executeCount))
            .forUpdate().fetchOne()

    fun transition(tx: DSLContext, row: TDispatchDockerStartupRecord, phase: String) = with(STARTUP) {
        val update = tx.update(this).set(PHASE, phase)
        if (phase != REASSIGNING) update.setNull(REQUEST)
        update.set(UPDATED_TIME, LocalDateTime.now())
        update.where(key(row.buildId, row.vmSeqId, row.executeCount)).execute()
    }

    private fun key(buildId: String, vmSeqId: String, count: Int) = with(STARTUP) {
        BUILD_ID.eq(buildId).and(VM_SEQ_ID.eq(vmSeqId)).and(EXECUTE_COUNT.eq(count))
    }

    companion object {
        const val CLEANUP_BATCH = 1000
        const val PENDING = "PENDING"
        const val STARTED = "STARTED"
        const val REASSIGNING = "REASSIGNING"
        const val TIMED_OUT = "TIMED_OUT"
        const val CLOSED = "CLOSED"
    }
}
