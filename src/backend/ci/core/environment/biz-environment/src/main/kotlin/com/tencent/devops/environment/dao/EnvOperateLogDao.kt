package com.tencent.devops.environment.dao

import com.fasterxml.jackson.core.type.TypeReference
import com.tencent.devops.common.api.util.JsonUtil
import com.tencent.devops.environment.pojo.envOperate.EnvOperateContent
import com.tencent.devops.environment.pojo.envOperate.EnvOperateLog
import com.tencent.devops.environment.pojo.envOperate.EnvOperateName
import com.tencent.devops.environment.pojo.envOperate.EnvOperateOrigin
import com.tencent.devops.model.environment.tables.TEnvOperateLog
import com.tencent.devops.model.environment.tables.records.TEnvOperateLogRecord
import org.jooq.Condition
import org.jooq.DSLContext
import org.jooq.JSON
import org.jooq.RecordMapper
import org.jooq.impl.DSL
import org.springframework.stereotype.Repository
import java.time.LocalDateTime

@Repository
class EnvOperateLogDao {
    fun addOperateLog(
        dslContext: DSLContext,
        projectId: String,
        envId: Long,
        operateOrigin: EnvOperateOrigin,
        operateName: EnvOperateName,
        operateContent: EnvOperateContent?,
        operator: String
    ) {
        with(TEnvOperateLog.T_ENV_OPERATE_LOG) {
            dslContext.insertInto(
                this,
                PROJECT_ID,
                ENV_ID,
                OPERATE_ORIGIN,
                OPERATE_NAME,
                OPERATE_CONTENT,
                CREATED_USER
            ).values(
                projectId,
                envId,
                operateOrigin.name,
                operateName.name,
                operateContent?.let {
                    JSON.json(JsonUtil.toJson(operateContent, false))
                },
                operator
            ).execute()
        }
    }

    /**
     * 批量写入同一环境下的多条操作日志（一条 SQL）
     */
    fun batchAddOperateLog(
        dslContext: DSLContext,
        projectId: String,
        envId: Long,
        operateOrigin: EnvOperateOrigin,
        operateName: EnvOperateName,
        operateContents: List<EnvOperateContent>,
        operator: String
    ) {
        if (operateContents.isEmpty()) return
        with(TEnvOperateLog.T_ENV_OPERATE_LOG) {
            val step = dslContext.insertInto(
                this,
                PROJECT_ID,
                ENV_ID,
                OPERATE_ORIGIN,
                OPERATE_NAME,
                OPERATE_CONTENT,
                CREATED_USER
            )
            operateContents.forEach { content ->
                step.values(
                    projectId,
                    envId,
                    operateOrigin.name,
                    operateName.name,
                    JSON.json(JsonUtil.toJson(content, false)),
                    operator
                )
            }
            step.execute()
        }
    }

    fun deleteExpiredLogs(dslContext: DSLContext, beforeDate: LocalDateTime) {
        deleteInBatches(dslContext, TEnvOperateLog.T_ENV_OPERATE_LOG.CREATE_TIME.lt(beforeDate))
    }

    fun listOverLimitEnvs(dslContext: DSLContext, keepCount: Int): List<Pair<String, Long>> {
        with(TEnvOperateLog.T_ENV_OPERATE_LOG) {
            return dslContext.select(PROJECT_ID, ENV_ID).from(this)
                .groupBy(PROJECT_ID, ENV_ID)
                .having(DSL.count().gt(keepCount))
                .fetch { it.value1() to it.value2() }
        }
    }

    fun deleteExcessLogs(
        dslContext: DSLContext,
        projectId: String,
        envId: Long,
        keepCount: Int
    ) {
        require(keepCount > 0)
        with(TEnvOperateLog.T_ENV_OPERATE_LOG) {
            val scope = PROJECT_ID.eq(projectId).and(ENV_ID.eq(envId))
            // 只排序一次找出要保留的最旧记录。同一秒批量写入的日志按 ID 区分先后。
            val boundary = dslContext.select(CREATE_TIME, ID).from(this)
                .where(scope)
                .orderBy(CREATE_TIME.desc(), ID.desc())
                .limit(1).offset(keepCount - 1)
                .fetchOne() ?: return
            val older = CREATE_TIME.lt(boundary.value1())
                .or(CREATE_TIME.eq(boundary.value1()).and(ID.lt(boundary.value2())))
            deleteInBatches(dslContext, scope.and(older))
        }
    }

    private fun deleteInBatches(dslContext: DSLContext, condition: Condition) {
        with(TEnvOperateLog.T_ENV_OPERATE_LOG) {
            var lastId: Long? = null
            while (true) {
                val ids = dslContext.select(ID).from(this)
                    .where(condition)
                    .and(lastId?.let { ID.gt(it) } ?: DSL.noCondition())
                    .orderBy(ID.asc())
                    .limit(DELETE_BATCH_SIZE)
                    .fetch(ID)
                if (ids.isEmpty()) return
                dslContext.deleteFrom(this).where(ID.`in`(ids)).execute()
                if (ids.size < DELETE_BATCH_SIZE) return
                lastId = ids.last()
            }
        }
    }

    fun countOperateLog(
        dslContext: DSLContext,
        projectId: String,
        envId: Long,
        operator: String?
    ): Long {
        with(TEnvOperateLog.T_ENV_OPERATE_LOG) {
            val dsl = dslContext.selectCount().from(this).where(PROJECT_ID.eq(projectId)).and(ENV_ID.eq(envId))
            operator?.let { dsl.and(CREATED_USER.eq(operator)) }
            return dsl.fetchAny(0, Long::class.java) ?: 0L
        }
    }

    fun fetchOperateLog(
        dslContext: DSLContext,
        projectId: String,
        envId: Long,
        operator: String?,
        limit: Int,
        offset: Int
    ): List<EnvOperateLog> {
        with(TEnvOperateLog.T_ENV_OPERATE_LOG) {
            val dsl = dslContext.selectFrom(this).where(PROJECT_ID.eq(projectId)).and(ENV_ID.eq(envId))
            operator?.let { dsl.and(CREATED_USER.eq(operator)) }
            return dsl.orderBy(ID.desc()).limit(limit).offset(offset).fetch(mapper)
        }
    }

    companion object {
        private const val DELETE_BATCH_SIZE = 500
        private val mapper = EnvOperateLogRecordMapper()
    }
}

class EnvOperateLogRecordMapper :
    RecordMapper<TEnvOperateLogRecord, EnvOperateLog> {
    override fun map(record: TEnvOperateLogRecord?): EnvOperateLog? {
        return record?.let {
            EnvOperateLog(
                id = it.id,
                projectId = it.projectId,
                envId = it.envId,
                operateOrigin = EnvOperateOrigin.valueOf(it.operateOrigin),
                operateName = EnvOperateName.valueOf(it.operateName),
                operateContent = it.operateContent?.let { c ->
                    JsonUtil.to(
                        c.data(),
                        object : TypeReference<EnvOperateContent>() {}
                    )
                },
                operator = it.createdUser,
                createTime = it.createTime
            )
        }
    }
}
