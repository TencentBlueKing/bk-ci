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

package com.tencent.devops.process.trigger.dao

import com.fasterxml.jackson.core.type.TypeReference
import com.tencent.devops.common.api.pojo.I18Variable
import com.tencent.devops.common.api.util.JsonUtil
import com.tencent.devops.common.api.util.timestamp
import com.tencent.devops.common.api.util.timestampmilli
import com.tencent.devops.common.web.utils.I18nUtil.getCodeLanMessage
import com.tencent.devops.model.process.tables.TPipelineTriggerDetail
import com.tencent.devops.model.process.tables.TPipelineTriggerDetail.T_PIPELINE_TRIGGER_DETAIL
import com.tencent.devops.model.process.tables.TPipelineTriggerEvent
import com.tencent.devops.model.process.tables.TPipelineTriggerEvent.T_PIPELINE_TRIGGER_EVENT
import com.tencent.devops.model.process.tables.records.TPipelineTriggerDetailRecord
import com.tencent.devops.model.process.tables.records.TPipelineTriggerEventRecord
import com.tencent.devops.process.pojo.trigger.PipelineTriggerDetail
import com.tencent.devops.process.pojo.trigger.PipelineTriggerEvent
import com.tencent.devops.process.pojo.trigger.PipelineTriggerEventVo
import com.tencent.devops.process.pojo.trigger.PipelineTriggerEventWithoutBody
import com.tencent.devops.process.pojo.trigger.PipelineTriggerFailedFix
import com.tencent.devops.process.pojo.trigger.PipelineTriggerReason
import com.tencent.devops.process.pojo.trigger.PipelineTriggerReasonDetail
import com.tencent.devops.process.pojo.trigger.PipelineTriggerReasonStatistics
import com.tencent.devops.process.pojo.trigger.PipelineTriggerStatus
import com.tencent.devops.process.pojo.trigger.RepoTriggerEventDetail
import com.tencent.devops.process.pojo.trigger.ScmWebhookEventBody
import com.tencent.devops.process.pojo.trigger.TriggerEventBody
import com.tencent.devops.process.pojo.trigger.TriggerEventDelta
import com.tencent.devops.process.trigger.EventSubjectUtils
import com.tencent.devops.scm.api.pojo.webhook.Webhook
import org.jooq.Condition
import org.jooq.DSLContext
import org.jooq.Field
import org.jooq.Record
import org.jooq.impl.DSL.count
import org.jooq.impl.DSL.countDistinct
import org.jooq.impl.DSL.exists
import org.jooq.impl.DSL.`when`
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Repository
import java.sql.Timestamp
import java.time.LocalDateTime

@Suppress("ALL")
@Repository
class PipelineTriggerEventDao {

    /**
     * EVENT_BODY 写入时是否压缩, 读取时兼容压缩和未压缩的历史数据
     *
     * REQUEST_BODY、EVENT_DELTA 是新字段, 始终压缩, 不兼容明文。
     * 开启后回滚到不支持解压的版本会读不到 EVENT_BODY, 需要确认不再回滚后再开启
     */
    @Value("\${trigger.event.compress.enabled:false}")
    private var compressEnabled: Boolean = false

    fun save(
        dslContext: DSLContext,
        triggerEvent: PipelineTriggerEvent
    ) {
        with(T_PIPELINE_TRIGGER_EVENT) {
            val eventBody = triggerEvent.eventBody?.let { encodeEventBody(it) }
            val requestBody = triggerEvent.requestBody?.let { encodeCompressed(it) }
            val eventDelta = triggerEvent.eventDelta?.let { encodeEventDelta(it) }
            val insert = dslContext.insertInto(
                this,
                REQUEST_ID,
                PROJECT_ID,
                EVENT_ID,
                TRIGGER_TYPE,
                EVENT_SOURCE,
                EVENT_TYPE,
                TRIGGER_USER,
                EVENT_DESC,
                REPLAY_REQUEST_ID,
                REQUEST_PARAMS,
                CREATE_TIME,
                EVENT_BODY,
                EVENT_SUBJECT,
                REQUEST_BODY,
                EVENT_DELTA
            ).values(
                triggerEvent.requestId,
                triggerEvent.projectId,
                triggerEvent.eventId,
                triggerEvent.triggerType,
                triggerEvent.eventSource,
                triggerEvent.eventType,
                triggerEvent.triggerUser,
                JsonUtil.toJson(triggerEvent.eventDesc),
                triggerEvent.replayRequestId,
                triggerEvent.requestParams?.let { JsonUtil.toJson(it, false) },
                triggerEvent.createTime,
                eventBody,
                EventSubjectUtils.ofValue(triggerEvent.eventSubject),
                requestBody,
                eventDelta
            )
            if (eventBody != null) {
                val updateFields = mutableMapOf<Field<*>, Any>(EVENT_BODY to eventBody)
                requestBody?.let { updateFields[REQUEST_BODY] = it }
                eventDelta?.let { updateFields[EVENT_DELTA] = it }
                insert.onDuplicateKeyUpdate().set(updateFields)
            } else {
                insert.onDuplicateKeyIgnore()
            }
            insert.execute()
        }
    }

    /**
     * 更新事件体, 原始请求体和事件增量数据为空时不更新
     */
    fun updateEventBody(
        dslContext: DSLContext,
        projectId: String,
        eventId: Long,
        eventBody: TriggerEventBody,
        requestBody: String? = null,
        eventDelta: TriggerEventDelta? = null
    ) {
        with(T_PIPELINE_TRIGGER_EVENT) {
            val updateFields = mutableMapOf<Field<*>, Any>(EVENT_BODY to encodeEventBody(eventBody))
            requestBody?.let { updateFields[REQUEST_BODY] = encodeCompressed(it) }
            eventDelta?.let { updateFields[EVENT_DELTA] = encodeEventDelta(it) }
            dslContext.update(this)
                .set(updateFields)
                .where(PROJECT_ID.eq(projectId))
                .and(EVENT_ID.eq(eventId))
                .execute()
        }
    }

    fun updateEventDelta(
        dslContext: DSLContext,
        projectId: String,
        eventId: Long,
        eventDelta: TriggerEventDelta
    ) {
        with(T_PIPELINE_TRIGGER_EVENT) {
            dslContext.update(this)
                .set(EVENT_DELTA, encodeEventDelta(eventDelta))
                .where(PROJECT_ID.eq(projectId))
                .and(EVENT_ID.eq(eventId))
                .execute()
        }
    }

    fun getRequestBody(
        dslContext: DSLContext,
        projectId: String,
        eventId: Long
    ): String? {
        return with(T_PIPELINE_TRIGGER_EVENT) {
            dslContext.select(REQUEST_BODY)
                .from(this)
                .where(PROJECT_ID.eq(projectId))
                .and(EVENT_ID.eq(eventId))
                .fetchAny()
                ?.value1()
                ?.let { TriggerEventBodyCodec.decodeCompressed(it) }
        }
    }

    fun saveDetail(
        dslContext: DSLContext,
        triggerDetail: PipelineTriggerDetail
    ) {
        with(T_PIPELINE_TRIGGER_DETAIL) {
            dslContext.insertInto(
                this,
                DETAIL_ID,
                PROJECT_ID,
                EVENT_ID,
                STATUS,
                PIPELINE_ID,
                PIPELINE_NAME,
                BUILD_ID,
                BUILD_NUM,
                REASON,
                REASON_DETAIL,
                CREATE_TIME,
                EVENT_SUBJECT
            ).values(
                triggerDetail.detailId!!,
                triggerDetail.projectId,
                triggerDetail.eventId,
                triggerDetail.status,
                triggerDetail.pipelineId,
                triggerDetail.pipelineName,
                triggerDetail.buildId,
                triggerDetail.buildNum,
                triggerDetail.reason,
                triggerDetail.reasonDetail?.let { JsonUtil.toJson(it, false) },
                LocalDateTime.now(),
                EventSubjectUtils.ofValue(triggerDetail.eventSubject)
            ).onDuplicateKeyIgnore().execute()
        }
    }

    fun listTriggerEventVo(
        dslContext: DSLContext,
        projectId: String,
        eventId: Long? = null,
        eventType: String? = null,
        triggerType: String? = null,
        triggerUser: String? = null,
        pipelineId: String? = null,
        reason: String?,
        startTime: Long? = null,
        endTime: Long? = null,
        eventSubject: String? = null,
        limit: Int,
        offset: Int
    ): List<PipelineTriggerEventVo> {
        val t1 = T_PIPELINE_TRIGGER_EVENT.`as`("t1")
        val t2 = T_PIPELINE_TRIGGER_DETAIL.`as`("t2")
        val conditions = buildTriggerEventVoConditions(
            t1 = t1,
            t2 = t2,
            projectId = projectId,
            eventId = eventId,
            eventType = eventType,
            triggerType = triggerType,
            triggerUser = triggerUser,
            pipelineId = pipelineId,
            reason = reason,
            startTime = startTime,
            endTime = endTime,
            eventSubject = eventSubject
        )
        return dslContext.select(
            t2.DETAIL_ID,
            t1.PROJECT_ID,
            t1.EVENT_ID,
            t1.TRIGGER_TYPE,
            t1.EVENT_SOURCE,
            t1.EVENT_TYPE,
            t1.TRIGGER_USER,
            t1.EVENT_DESC,
            t1.CREATE_TIME,
            t2.STATUS,
            t2.PIPELINE_ID,
            t2.PIPELINE_NAME,
            t2.BUILD_ID,
            t2.BUILD_NUM,
            t2.REASON,
            t2.REASON_DETAIL,
            t1.EVENT_SUBJECT
        ).from(t2).leftJoin(t1)
            .on(t1.EVENT_ID.eq(t2.EVENT_ID)).and(t1.PROJECT_ID.eq(t2.PROJECT_ID))
            .where(conditions)
            .orderBy(t2.CREATE_TIME.desc()).limit(limit)
            .offset(offset)
            .fetch().map {
                PipelineTriggerEventVo(
                    detailId = it.value1(),
                    projectId = it.value2(),
                    eventId = it.value3(),
                    triggerType = it.value4(),
                    eventSource = it.value5(),
                    eventType = it.value6(),
                    triggerUser = it.value7(),
                    eventDesc = I18Variable(code = "", defaultMessage = it.value8()),
                    eventTime = it.value9().timestampmilli(),
                    status = it.value10(),
                    pipelineId = it.value11(),
                    pipelineName = it.value12(),
                    buildId = it.value13(),
                    buildNum = it.value14(),
                    reason = it.value15(),
                    reasonDetailList = it.value16()?.let { r -> convertReasonDetail(r) }?.getReasonDetailList(),
                    eventSubject = it.value17()
                )
            }
    }

    fun countTriggerEventVo(
        dslContext: DSLContext,
        projectId: String,
        eventId: Long? = null,
        eventType: String? = null,
        triggerType: String? = null,
        triggerUser: String? = null,
        pipelineId: String? = null,
        reason: String?,
        startTime: Long? = null,
        endTime: Long? = null,
        eventSubject: String? = null
    ): Long {
        val t1 = T_PIPELINE_TRIGGER_EVENT.`as`("t1")
        val t2 = T_PIPELINE_TRIGGER_DETAIL.`as`("t2")
        val conditions = buildTriggerEventVoConditions(
            t1 = t1,
            t2 = t2,
            projectId = projectId,
            eventId = eventId,
            eventType = eventType,
            triggerType = triggerType,
            triggerUser = triggerUser,
            pipelineId = pipelineId,
            reason = reason,
            startTime = startTime,
            endTime = endTime,
            eventSubject = eventSubject
        )
        return dslContext.selectCount().from(t2).leftJoin(t1)
            .on(t1.EVENT_ID.eq(t2.EVENT_ID)).and(t1.PROJECT_ID.eq(t2.PROJECT_ID))
            .where(conditions)
            .fetchOne(0, Long::class.java)!!
    }

    /**
     * 仅查询明细表
     */
    fun listTriggerDetail(
        dslContext: DSLContext,
        projectId: String,
        eventId: Long? = null,
        pipelineId: String? = null,
        reason: String? = null,
        startTime: Long? = null,
        endTime: Long? = null,
        eventSubject: String? = null,
        limit: Int,
        offset: Int
    ): List<PipelineTriggerDetail> {
        return with(T_PIPELINE_TRIGGER_DETAIL) {
            dslContext.selectFrom(this)
                .where(
                    buildDetailCondition(
                        t2 = this,
                        eventId = eventId,
                        projectId = projectId,
                        pipelineId = pipelineId,
                        reason = reason,
                        startTime = startTime,
                        endTime = endTime,
                        eventSubject = eventSubject
                    )
                )
                .orderBy(CREATE_TIME.desc())
                .limit(limit)
                .offset(offset)
                .fetch()
                .map { convertDetail(it) }
        }
    }

    /**
     * 仅统计明细表
     */
    fun countTriggerDetail(
        dslContext: DSLContext,
        projectId: String,
        eventId: Long? = null,
        pipelineId: String? = null,
        reason: String? = null,
        startTime: Long? = null,
        endTime: Long? = null,
        eventSubject: String? = null
    ): Long {
        return with(T_PIPELINE_TRIGGER_DETAIL) {
            dslContext.selectCount()
                .from(this)
                .where(
                    buildDetailCondition(
                        t2 = this,
                        eventId = eventId,
                        projectId = projectId,
                        pipelineId = pipelineId,
                        reason = reason,
                        startTime = startTime,
                        endTime = endTime,
                        eventSubject = eventSubject
                    )
                )
                .fetchOne(0, Long::class.java)!!
        }
    }

    /**
     * 触发事件与明细join查询的条件,事件表和明细表使用相同的时间范围,用于分区裁剪
     */
    private fun buildTriggerEventVoConditions(
        t1: TPipelineTriggerEvent,
        t2: TPipelineTriggerDetail,
        projectId: String,
        eventId: Long?,
        eventType: String?,
        triggerType: String?,
        triggerUser: String?,
        pipelineId: String?,
        reason: String?,
        startTime: Long?,
        endTime: Long?,
        eventSubject: String?
    ): List<Condition> {
        return buildEventCondition(
            t1 = t1,
            projectId = projectId,
            eventType = eventType,
            triggerType = triggerType,
            triggerUser = triggerUser,
            startTime = startTime,
            endTime = endTime
        ) + buildDetailCondition(
            t2 = t2,
            eventId = eventId,
            projectId = projectId,
            pipelineId = pipelineId,
            reason = reason,
            startTime = startTime,
            endTime = endTime,
            eventSubject = eventSubject
        )
    }

    fun getEventIdsByEvent(
        dslContext: DSLContext,
        eventId: Long? = null,
        eventSource: String? = null,
        projectId: String,
        eventType: String? = null,
        triggerType: String? = null,
        triggerUser: String? = null,
        startTime: Long? = null,
        endTime: Long? = null,
        eventSubject: String? = null,
        limit: Int? = null,
        offset: Int? = null
    ): Set<Long> {
        return with(T_PIPELINE_TRIGGER_EVENT) {
            val step = dslContext
                .select(EVENT_ID)
                .from(this)
                .where(
                    buildEventCondition(
                        this,
                        projectId = projectId,
                        eventSource = eventSource,
                        eventId = eventId,
                        eventType = eventType,
                        triggerUser = triggerUser,
                        triggerType = triggerType,
                        startTime = startTime,
                        endTime = endTime,
                        eventSubject = eventSubject
                    )
                )
                .orderBy(CREATE_TIME.desc())
            if (limit != null) {
                step.limit(limit)
            }
            if (offset != null) {
                step.offset(offset)
            }
            step.fetch(EVENT_ID).toSet()
        }
    }

    fun getCountByEvent(
        dslContext: DSLContext,
        eventId: Long? = null,
        eventSource: String? = null,
        projectId: String,
        eventType: String? = null,
        triggerType: String? = null,
        triggerUser: String? = null,
        startTime: Long? = null,
        endTime: Long? = null,
        eventSubject: String? = null
    ): Long {
        return with(T_PIPELINE_TRIGGER_EVENT) {
            dslContext.selectCount()
                .from(this)
                .where(
                    buildEventCondition(
                        this,
                        projectId = projectId,
                        eventSource = eventSource,
                        eventId = eventId,
                        eventType = eventType,
                        triggerUser = triggerUser,
                        triggerType = triggerType,
                        startTime = startTime,
                        endTime = endTime,
                        eventSubject = eventSubject
                    )
                ).fetchOne(0, Long::class.java)!!
        }
    }

    fun getCountByDetail(
        dslContext: DSLContext,
        pipelineId: String?,
        eventId: Long? = null,
        eventSource: String? = null,
        projectId: String,
        eventType: String? = null,
        reason: String? = null,
        triggerType: String? = null,
        triggerUser: String? = null,
        startTime: Long? = null,
        endTime: Long? = null,
        eventSubject: String? = null
    ): Long {
        val t1 = T_PIPELINE_TRIGGER_EVENT.`as`("t1")
        val t2 = T_PIPELINE_TRIGGER_DETAIL.`as`("t2")
        val conditions = buildConditions(
            t1 = t1,
            t2 = t2,
            projectId = projectId,
            eventSource = eventSource,
            eventId = eventId,
            eventType = eventType,
            reason = reason,
            triggerUser = triggerUser,
            triggerType = triggerType,
            pipelineId = pipelineId,
            startTime = startTime,
            endTime = endTime,
            eventSubject = eventSubject
        )
        return dslContext.select(countDistinct(t2.EVENT_ID))
            .from(t2).join(t1)
            .on(t1.EVENT_ID.eq(t2.EVENT_ID)).and(t1.PROJECT_ID.eq(t2.PROJECT_ID))
            .where(conditions)
            .fetchOne(0, Long::class.java)!!
    }

    fun getDetailEventIds(
        dslContext: DSLContext,
        pipelineId: String?,
        eventId: Long? = null,
        eventSource: String? = null,
        projectId: String,
        eventType: String? = null,
        reason: String? = null,
        triggerType: String? = null,
        triggerUser: String? = null,
        startTime: Long? = null,
        endTime: Long? = null,
        eventSubject: String? = null,
        limit: Int,
        offset: Int
    ): Set<Long> {
        val t1 = T_PIPELINE_TRIGGER_EVENT.`as`("t1")
        val t2 = T_PIPELINE_TRIGGER_DETAIL.`as`("t2")
        val conditions = buildConditions(
            t1 = t1,
            t2 = t2,
            projectId = projectId,
            eventSource = eventSource,
            eventId = eventId,
            eventType = eventType,
            reason = reason,
            triggerUser = triggerUser,
            triggerType = triggerType,
            pipelineId = pipelineId,
            startTime = startTime,
            endTime = endTime,
            eventSubject = eventSubject
        )
        return dslContext.select(t2.EVENT_ID)
            .from(t2).join(t1)
            .on(t1.EVENT_ID.eq(t2.EVENT_ID)).and(t1.PROJECT_ID.eq(t2.PROJECT_ID))
            .where(conditions)
            .orderBy(t2.CREATE_TIME.desc())
            .limit(limit)
            .offset(offset)
            .fetch().distinct().map { it.value1() }.toSet()
    }

    /**
     * 按事件时间倒序查询事件,过滤出存在满足条件明细的事件
     */
    fun getEventIdsByDetailExists(
        dslContext: DSLContext,
        projectId: String,
        eventSource: String,
        eventId: Long? = null,
        eventType: String? = null,
        triggerType: String? = null,
        triggerUser: String? = null,
        reason: String? = null,
        startTime: Long? = null,
        endTime: Long? = null,
        eventSubject: String? = null,
        limit: Int,
        offset: Int
    ): Set<Long> {
        val t1 = T_PIPELINE_TRIGGER_EVENT.`as`("t1")
        return dslContext.select(t1.EVENT_ID)
            .from(t1)
            .where(
                buildEventCondition(
                    t1 = t1,
                    eventId = eventId,
                    eventSource = eventSource,
                    projectId = projectId,
                    eventType = eventType,
                    triggerUser = triggerUser,
                    triggerType = triggerType,
                    startTime = startTime,
                    endTime = endTime,
                    eventSubject = eventSubject
                )
            )
            .and(
                buildDetailExistsCondition(
                    dslContext = dslContext,
                    t1 = t1,
                    projectId = projectId,
                    reason = reason,
                    startTime = startTime,
                    endTime = endTime
                )
            )
            .orderBy(t1.CREATE_TIME.desc())
            .limit(limit)
            .offset(offset)
            .fetch(t1.EVENT_ID)
            .toSet()
    }

    fun getCountByDetailExists(
        dslContext: DSLContext,
        projectId: String,
        eventSource: String,
        eventId: Long? = null,
        eventType: String? = null,
        triggerType: String? = null,
        triggerUser: String? = null,
        reason: String? = null,
        startTime: Long? = null,
        endTime: Long? = null,
        eventSubject: String? = null
    ): Long {
        val t1 = T_PIPELINE_TRIGGER_EVENT.`as`("t1")
        return dslContext.selectCount()
            .from(t1)
            .where(
                buildEventCondition(
                    t1 = t1,
                    eventId = eventId,
                    eventSource = eventSource,
                    projectId = projectId,
                    eventType = eventType,
                    triggerUser = triggerUser,
                    triggerType = triggerType,
                    startTime = startTime,
                    endTime = endTime,
                    eventSubject = eventSubject
                )
            )
            .and(
                buildDetailExistsCondition(
                    dslContext = dslContext,
                    t1 = t1,
                    projectId = projectId,
                    reason = reason,
                    startTime = startTime,
                    endTime = endTime
                )
            )
            .fetchOne(0, Long::class.java)!!
    }

    private fun buildDetailExistsCondition(
        dslContext: DSLContext,
        t1: TPipelineTriggerEvent,
        projectId: String,
        reason: String?,
        startTime: Long?,
        endTime: Long?
    ): Condition {
        val t2 = T_PIPELINE_TRIGGER_DETAIL.`as`("t2")
        val conditions = buildDetailCondition(
            t2 = t2,
            projectId = projectId,
            reason = reason,
            startTime = startTime,
            endTime = endTime
        ) + t2.EVENT_ID.eq(t1.EVENT_ID)
        return exists(dslContext.selectOne().from(t2).where(conditions))
    }

    fun listRepoTriggerEventWithoutBody(
        dslContext: DSLContext,
        projectId: String,
        eventIds: Set<Long>,
        startTime: Long? = null,
        endTime: Long? = null
    ): List<PipelineTriggerEventWithoutBody> {
        return with(T_PIPELINE_TRIGGER_EVENT) {
            val conditions = mutableListOf(
                EVENT_ID.`in`(eventIds),
                PROJECT_ID.eq(projectId)
            )
            if (startTime != null) {
                conditions.add(CREATE_TIME.ge(Timestamp(startTime).toLocalDateTime()))
            }
            if (endTime != null) {
                conditions.add(CREATE_TIME.le(Timestamp(endTime).toLocalDateTime()))
            }
            dslContext.select(eventWithoutBodyFields())
                .from(this)
                .where(conditions)
                .orderBy(CREATE_TIME.desc())
                .fetch().map { convertEventWithoutBody(it) }
        }
    }

    fun getTriggerEventWithoutBody(
        dslContext: DSLContext,
        projectId: String,
        eventId: Long
    ): PipelineTriggerEventWithoutBody? {
        return with(T_PIPELINE_TRIGGER_EVENT) {
            dslContext.select(eventWithoutBodyFields())
                .from(this)
                .where(EVENT_ID.eq(eventId))
                .and(PROJECT_ID.eq(projectId))
                .fetchAny()
                ?.let { convertEventWithoutBody(it) }
        }
    }

    private fun eventWithoutBodyFields() = with(T_PIPELINE_TRIGGER_EVENT) {
        listOf(
            REQUEST_ID,
            PROJECT_ID,
            EVENT_ID,
            TRIGGER_TYPE,
            EVENT_SOURCE,
            EVENT_TYPE,
            TRIGGER_USER,
            EVENT_DESC,
            REPLAY_REQUEST_ID,
            REQUEST_PARAMS,
            CREATE_TIME,
            EVENT_SUBJECT
        )
    }

    private fun convertEventWithoutBody(record: Record): PipelineTriggerEventWithoutBody {
        return with(T_PIPELINE_TRIGGER_EVENT) {
            PipelineTriggerEventWithoutBody(
                requestId = record.get(REQUEST_ID),
                projectId = record.get(PROJECT_ID),
                eventId = record.get(EVENT_ID),
                triggerType = record.get(TRIGGER_TYPE),
                eventSource = record.get(EVENT_SOURCE),
                eventType = record.get(EVENT_TYPE),
                triggerUser = record.get(TRIGGER_USER),
                eventDesc = record.get(EVENT_DESC),
                replayRequestId = record.get(REPLAY_REQUEST_ID),
                requestParams = record.get(REQUEST_PARAMS)?.let { param ->
                    JsonUtil.to(param, object : TypeReference<Map<String, String>>() {})
                },
                createTime = record.get(CREATE_TIME),
                eventSubject = record.get(EVENT_SUBJECT)
            )
        }
    }

    fun listRepoTriggerDetail(
        dslContext: DSLContext,
        projectId: String,
        eventIds: Set<Long>,
        pipelineId: String?,
        startTime: Long? = null,
        endTime: Long? = null
    ): List<RepoTriggerEventDetail> {
        return with(T_PIPELINE_TRIGGER_DETAIL) {
            val conditions = mutableListOf(
                EVENT_ID.`in`(eventIds),
                PROJECT_ID.eq(projectId)
            )
            if (startTime != null) {
                conditions.add(CREATE_TIME.ge(Timestamp(startTime).toLocalDateTime()))
            }
            if (endTime != null) {
                conditions.add(CREATE_TIME.le(Timestamp(endTime).toLocalDateTime()))
            }
            if (!pipelineId.isNullOrBlank()) {
                conditions.add(PIPELINE_ID.eq(pipelineId))
            }
            dslContext.select(
                PROJECT_ID,
                EVENT_ID,
                count().`as`("total"),
                count(`when`(STATUS.eq(PipelineTriggerStatus.SUCCEED.name), 1)).`as`("success")
            )
                .from(this)
                .where(conditions)
                .groupBy(PROJECT_ID, EVENT_ID)
                .fetch().map {
                    RepoTriggerEventDetail(
                        projectId = it.value1(),
                        eventId = it.value2(),
                        total = it.value3(),
                        success = it.value4()
                    )
                }
        }
    }

    fun getTriggerEvent(
        dslContext: DSLContext,
        projectId: String,
        eventId: Long
    ): PipelineTriggerEvent? {
        val record = with(T_PIPELINE_TRIGGER_EVENT) {
            dslContext.selectFrom(this)
                .where(EVENT_ID.eq(eventId))
                .and(PROJECT_ID.eq(projectId))
                .fetchAny()
        }
        return record?.let { convertEvent(it) }
    }

    fun getTriggerEventWithoutRequestBody(
        dslContext: DSLContext,
        projectId: String,
        eventId: Long
    ): PipelineTriggerEvent? {
        val record = with(T_PIPELINE_TRIGGER_EVENT) {
            dslContext.select(eventFieldsWithout(REQUEST_BODY))
                .from(this)
                .where(EVENT_ID.eq(eventId))
                .and(PROJECT_ID.eq(projectId))
                .fetchAny()
                ?.into(this)
        }
        return record?.let { convertEvent(it) }
    }

    fun getEventByRequestId(
        dslContext: DSLContext,
        projectId: String,
        requestId: String,
        eventSource: String
    ): PipelineTriggerEvent? {
        val record = with(T_PIPELINE_TRIGGER_EVENT) {
            dslContext.select(eventFieldsWithout(REQUEST_BODY, EVENT_DELTA))
                .from(this)
                .where(PROJECT_ID.eq(projectId))
                .and(REQUEST_ID.eq(requestId))
                .and(EVENT_SOURCE.eq(eventSource))
                .fetchAny()
                ?.into(this)
        }
        return record?.let { convertEvent(it) }
    }

    private fun eventFieldsWithout(vararg excludeFields: Field<*>): List<Field<*>> {
        val excludeNames = excludeFields.map { it.name }.toSet()
        return T_PIPELINE_TRIGGER_EVENT.fields().filter { it.name !in excludeNames }
    }

    fun getTriggerDetail(
        dslContext: DSLContext,
        projectId: String,
        detailId: Long
    ): PipelineTriggerDetail? {
        val record = with(T_PIPELINE_TRIGGER_DETAIL) {
            dslContext.selectFrom(this)
                .where(DETAIL_ID.eq(detailId))
                .and(PROJECT_ID.eq(projectId))
                .fetchOne()
        }
        return record?.let { convertDetail(it) }
    }

    /**
     * 兼容没有 BK_CI_TRIGGER_DETAIL_ID 构建变量的历史构建
     * TODO 历史触发事件过期后删除
     */
    fun getTriggerDetail(
        dslContext: DSLContext,
        projectId: String,
        pipelineId: String,
        buildId: String
    ) = with(T_PIPELINE_TRIGGER_DETAIL) {
        dslContext.selectFrom(this)
                .where(PROJECT_ID.eq(projectId))
                .and(PIPELINE_ID.eq(pipelineId))
                .and(BUILD_ID.eq(buildId))
                .fetchOne()
                ?.let { convertDetail(it) }
    }

    private fun buildDetailCondition(
        t2: TPipelineTriggerDetail,
        eventId: Long? = null,
        projectId: String,
        pipelineId: String? = null,
        reason: String? = null,
        startTime: Long? = null,
        endTime: Long? = null,
        eventSubject: String? = null
    ): List<Condition> {
        val conditions = mutableListOf<Condition>()
        with(t2) {
            if (eventId != null) {
                conditions.add(EVENT_ID.eq(eventId))
            }
            if (projectId.isNotBlank()) {
                conditions.add(PROJECT_ID.eq(projectId))
            }
            if (!pipelineId.isNullOrBlank()) {
                conditions.add(PIPELINE_ID.eq(pipelineId))
            }
            if (!reason.isNullOrBlank()) {
                conditions.add(REASON.eq(reason))
            }
            if (!eventSubject.isNullOrBlank()) {
                conditions.add(eventSubjectCondition(EVENT_SUBJECT, eventSubject))
            }
            if (startTime != null) {
                conditions.add(CREATE_TIME.ge(Timestamp(startTime).toLocalDateTime()))
            }
            if (endTime != null) {
                conditions.add(CREATE_TIME.le(Timestamp(endTime).toLocalDateTime()))
            }
        }
        return conditions
    }

    private fun buildEventCondition(
        t1: TPipelineTriggerEvent,
        eventId: Long? = null,
        eventSource: String? = null,
        projectId: String,
        eventType: String?,
        triggerUser: String? = null,
        triggerType: String? = null,
        startTime: Long? = null,
        endTime: Long? = null,
        eventSubject: String? = null
    ): List<Condition> {
        val conditions = mutableListOf<Condition>()
        with(t1) {
            if (eventId != null) {
                conditions.add(EVENT_ID.eq(eventId))
            }
            if (!eventSource.isNullOrBlank()) {
                conditions.add(EVENT_SOURCE.eq(eventSource))
            }
            if (!eventSubject.isNullOrBlank()) {
                conditions.add(eventSubjectCondition(EVENT_SUBJECT, eventSubject))
            }
            if (projectId.isNotBlank()) {
                conditions.add(PROJECT_ID.eq(projectId))
            }
            if (!eventType.isNullOrBlank()) {
                conditions.add(EVENT_TYPE.eq(eventType))
            }
            if (!triggerUser.isNullOrBlank()) {
                conditions.add(TRIGGER_USER.eq(triggerUser))
            }
            if (!triggerType.isNullOrBlank()) {
                conditions.add(TRIGGER_TYPE.eq(triggerType))
            }
            if (startTime != null) {
                conditions.add(CREATE_TIME.ge(Timestamp(startTime).toLocalDateTime()))
            }
            if (endTime != null) {
                conditions.add(CREATE_TIME.le(Timestamp(endTime).toLocalDateTime()))
            }
        }
        return conditions
    }

    private fun eventSubjectCondition(field: Field<String>, eventSubject: String): Condition {
        return if (EventSubjectUtils.isPrefixMatch(eventSubject)) {
            field.like("$eventSubject%")
        } else {
            field.eq(eventSubject)
        }
    }

    private fun buildConditions(
        t1: TPipelineTriggerEvent,
        t2: TPipelineTriggerDetail,
        projectId: String,
        eventSource: String? = null,
        eventId: Long? = null,
        eventType: String? = null,
        reason: String? = null,
        triggerUser: String? = null,
        triggerType: String? = null,
        pipelineId: String? = null,
        startTime: Long? = null,
        endTime: Long? = null,
        eventSubject: String? = null
    ): List<Condition> {
        val conditions = mutableListOf<Condition>()
        conditions.addAll(
            buildEventCondition(
                t1,
                eventId = eventId,
                eventSource = eventSource,
                projectId = projectId,
                eventType = eventType,
                triggerType = triggerType,
                triggerUser = triggerUser,
                startTime = startTime,
                endTime = endTime
            )
        )
        conditions.addAll(
            buildDetailCondition(
                t2,
                eventId = eventId,
                projectId = projectId,
                pipelineId = pipelineId,
                reason = reason,
                startTime = startTime,
                endTime = endTime,
                eventSubject = eventSubject
            )
        )
        return conditions
    }

    fun convertEvent(record: TPipelineTriggerEventRecord): PipelineTriggerEvent {
        return with(record) {
            PipelineTriggerEvent(
                requestId = requestId,
                projectId = projectId,
                eventId = eventId,
                eventSource = eventSource,
                triggerType = triggerType,
                triggerUser = triggerUser,
                eventType = eventType,
                eventDesc = JsonUtil.to(eventDesc, I18Variable::class.java).getCodeLanMessage(),
                replayRequestId = replayRequestId,
                requestParams = requestParams?.let {
                    JsonUtil.to(
                        it,
                        object : TypeReference<Map<String, String>>() {})
                },
                createTime = createTime,
                eventBody = eventBody?.let { convertEventBody(it) },
                eventSubject = eventSubject,
                requestBody = requestBody?.let { TriggerEventBodyCodec.decodeCompressed(it) },
                eventDelta = eventDelta?.let { convertEventDelta(it) }
            )
        }
    }

    private fun encodeEventBody(eventBody: TriggerEventBody): String {
        return encodeContent(JsonUtil.toJson(eventBody, false))
    }

    private fun encodeEventDelta(eventDelta: TriggerEventDelta): String {
        return encodeCompressed(JsonUtil.toJson(eventDelta, false))
    }

    private fun encodeContent(content: String): String {
        return if (compressEnabled) TriggerEventBodyCodec.encode(content) else content
    }

    private fun encodeCompressed(content: String): String {
        return TriggerEventBodyCodec.encode(content)
    }

    private fun convertEventDelta(content: String): TriggerEventDelta {
        return JsonUtil.to(TriggerEventBodyCodec.decodeCompressed(content), TriggerEventDelta::class.java)
    }

    private fun convertEventBody(content: String): TriggerEventBody {
        val eventBody = TriggerEventBodyCodec.decode(content)
        return try {
            JsonUtil.to(eventBody, TriggerEventBody::class.java)
        } catch (ignored: Exception) {
            logger.warn("convert event body failed, eventBody: $eventBody", ignored)
            ScmWebhookEventBody(
                webhook = JsonUtil.to(eventBody, Webhook::class.java)
            )
        }
    }

    fun convertDetail(record: TPipelineTriggerDetailRecord): PipelineTriggerDetail {
        return with(record) {
            PipelineTriggerDetail(
                detailId = detailId,
                projectId = projectId,
                eventId = eventId,
                status = status,
                pipelineId = pipelineId,
                pipelineName = pipelineName,
                buildId = buildId,
                buildNum = buildNum,
                reason = reason,
                reasonDetail = reasonDetail?.let { convertReasonDetail(it) },
                createTime = createTime.timestamp(),
                eventSubject = eventSubject
            )
        }
    }

    fun convertReasonDetail(reasonDetail: String): PipelineTriggerReasonDetail {
        val jsonNode = JsonUtil.getObjectMapper().readTree(reasonDetail)
        return if (jsonNode.isArray) {
            PipelineTriggerFailedFix(JsonUtil.to(reasonDetail, object : TypeReference<List<String>>() {}))
        } else {
            JsonUtil.to(reasonDetail, PipelineTriggerReasonDetail::class.java)
        }
    }

    fun triggerReasonStatistics(
        dslContext: DSLContext,
        projectId: String,
        eventId: Long,
        pipelineId: String? = null,
        pipelineName: String? = null
    ): PipelineTriggerReasonStatistics {
        return with(T_PIPELINE_TRIGGER_DETAIL) {
            val conditions = mutableListOf(
                EVENT_ID.eq(eventId),
                PROJECT_ID.eq(projectId)
            ).let {
                if (!pipelineId.isNullOrBlank()) {
                    it.add(PIPELINE_ID.eq(pipelineId))
                }
                if (!pipelineName.isNullOrBlank()) {
                    it.add(PIPELINE_NAME.eq(pipelineName))
                }
                it
            }
            dslContext.select(
                REASON,
                count()
            ).from(this)
                .where(conditions)
                .groupBy(REASON)
                .fetch()
                .associate {
                    it.value1() to it.value2()
                }.let {
                    PipelineTriggerReasonStatistics(
                        triggerSuccess = it[PipelineTriggerReason.TRIGGER_SUCCESS.name] ?: 0,
                        triggerFailed = it[PipelineTriggerReason.TRIGGER_FAILED.name] ?: 0,
                        triggerNotMatch = it[PipelineTriggerReason.TRIGGER_NOT_MATCH.name] ?: 0
                    )
                }
        }
    }

    companion object {
        private val logger = LoggerFactory.getLogger(PipelineTriggerEventDao::class.java)
    }
}
