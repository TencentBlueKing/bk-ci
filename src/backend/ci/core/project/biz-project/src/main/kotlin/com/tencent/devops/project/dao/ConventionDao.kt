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
 * The above copyright notice and this permission notice shall be included in the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT
 * LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN
 * NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY,
 * WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE
 * SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
 */

package com.tencent.devops.project.dao

import com.tencent.devops.model.project.tables.TConventionAgreement
import com.tencent.devops.model.project.tables.TConventionBody
import com.tencent.devops.project.pojo.convention.ConventionAgreementItem
import com.tencent.devops.project.service.ConventionSupport
import org.jooq.Condition
import org.jooq.DSLContext
import org.springframework.stereotype.Repository
import java.time.LocalDateTime

@Repository
class ConventionDao {

    fun getBody(dslContext: DSLContext, lang: String): String? {
        with(TConventionBody.T_CONVENTION_BODY) {
            return dslContext.select(CONTENT)
                .from(this)
                .where(LANG.eq(lang))
                .limit(1)
                .fetchOne(CONTENT)
        }
    }

    fun saveBody(dslContext: DSLContext, lang: String, content: String, updater: String) {
        val now = LocalDateTime.now()
        with(TConventionBody.T_CONVENTION_BODY) {
            dslContext.insertInto(
                this,
                LANG,
                CONTENT,
                UPDATER,
                UPDATE_TIME
            ).values(
                lang,
                content,
                updater,
                now
            ).onDuplicateKeyUpdate()
                .set(CONTENT, content)
                .set(UPDATER, updater)
                .set(UPDATE_TIME, now)
                .execute()
        }
    }

    fun existsAgreement(dslContext: DSLContext, userId: String): Boolean {
        with(TConventionAgreement.T_CONVENTION_AGREEMENT) {
            return dslContext.select(ID)
                .from(this)
                .where(USER_ID.eq(userId))
                .limit(1)
                .fetchOne() != null
        }
    }

    fun insertAgreement(dslContext: DSLContext, userId: String, agreeTime: LocalDateTime) {
        with(TConventionAgreement.T_CONVENTION_AGREEMENT) {
            dslContext.insertInto(
                this,
                USER_ID,
                AGREE_TIME
            ).values(
                userId,
                agreeTime
            ).execute()
        }
    }

    fun countAgreements(dslContext: DSLContext, userKeyword: String?): Long {
        with(TConventionAgreement.T_CONVENTION_AGREEMENT) {
            return dslContext.selectCount()
                .from(this)
                .where(agreementCondition(this, userKeyword))
                .fetchOne(0, Long::class.java) ?: 0L
        }
    }

    fun listAgreements(
        dslContext: DSLContext,
        userKeyword: String?,
        offset: Int,
        limit: Int
    ): List<ConventionAgreementItem> {
        with(TConventionAgreement.T_CONVENTION_AGREEMENT) {
            return dslContext.select(USER_ID, AGREE_TIME)
                .from(this)
                .where(agreementCondition(this, userKeyword))
                .orderBy(AGREE_TIME.desc(), ID.desc())
                .limit(limit)
                .offset(offset)
                .fetch {
                    ConventionAgreementItem(
                        userId = it.get(USER_ID),
                        agreeTime = ConventionSupport.formatMinute(it.get(AGREE_TIME)).orEmpty()
                    )
                }
        }
    }

    private fun agreementCondition(
        table: TConventionAgreement,
        userKeyword: String?
    ): MutableList<Condition> {
        val conditions = mutableListOf<Condition>()
        if (!userKeyword.isNullOrBlank()) {
            conditions.add(table.USER_ID.contains(userKeyword))
        }
        return conditions
    }
}
