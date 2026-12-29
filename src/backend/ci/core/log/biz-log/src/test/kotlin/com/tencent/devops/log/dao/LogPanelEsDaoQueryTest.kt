/*
 * Tencent is pleased to support the open source community by making BK-CI 蓝鲸持续集成平台 available.
 *
 * Copyright (C) 2019 Tencent.  All rights reserved.
 *
 * BK-CI 蓝鲸持续集成平台 is licensed under the MIT license.
 */

package com.tencent.devops.log.dao

import com.tencent.devops.common.log.pojo.enums.LogPanelLevel
import com.tencent.devops.log.configuration.LogESOptimizationProperties
import org.elasticsearch.index.query.QueryBuilders
import org.elasticsearch.index.query.TermQueryBuilder
import org.elasticsearch.index.query.TermsQueryBuilder
import org.elasticsearch.search.sort.FieldSortBuilder
import org.elasticsearch.search.sort.SortOrder
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class LogPanelEsDaoQueryTest {

    @Test
    fun sortKeyUsesLineNoOnlyMatchingCursor() {
        val descSource = LogPanelEsDao.buildSearchSource(
            query = QueryBuilders.boolQuery(),
            pageSize = 500,
            desc = true,
            totalHitsMode = LogPanelEsDao.TotalHitsMode.UP_TO_PLUS_ONE
        )
        assertEquals(1, descSource.sorts().size)
        val sort = descSource.sorts()[0] as FieldSortBuilder
        assertEquals("lineNo", sort.fieldName)
        assertEquals(SortOrder.DESC, sort.order())
    }

    @Test
    fun trackTotalHitsMatchesDirectionNeeds() {
        val exact = LogPanelEsDao.buildSearchSource(
            query = QueryBuilders.boolQuery(),
            pageSize = 200,
            desc = true,
            totalHitsMode = LogPanelEsDao.TotalHitsMode.EXACT
        )
        assertEquals(Integer.MAX_VALUE, exact.trackTotalHitsUpTo())

        val upTo = LogPanelEsDao.buildSearchSource(
            query = QueryBuilders.boolQuery(),
            pageSize = 200,
            desc = false,
            totalHitsMode = LogPanelEsDao.TotalHitsMode.UP_TO_PLUS_ONE
        )
        assertEquals(201, upTo.trackTotalHitsUpTo())

        val none = LogPanelEsDao.buildSearchSource(
            query = QueryBuilders.boolQuery(),
            pageSize = 1000,
            desc = true,
            totalHitsMode = LogPanelEsDao.TotalHitsMode.NONE
        )
        assertEquals(-1, none.trackTotalHitsUpTo())
    }

    @Test
    fun baseFilterUsesTermFilterWithoutScoringMust() {
        val boolQuery = LogPanelEsDao.buildBaseFilter(
            buildId = "b-1",
            tag = "e-1",
            subTag = "s-1",
            containerHashId = "c-1",
            executeCount = 2,
            levels = listOf(LogPanelLevel.ERROR, LogPanelLevel.WARN)
        )
        assertTrue(boolQuery.must().isEmpty())
        assertEquals(6, boolQuery.filter().size)
        assertTrue(boolQuery.filter().any { it is TermQueryBuilder && it.fieldName() == "buildId" })
        assertTrue(boolQuery.filter().any { it is TermQueryBuilder && it.fieldName() == "tag" })
        assertTrue(boolQuery.filter().any { it is TermsQueryBuilder && it.fieldName() == "logType" })
    }

    @Test
    fun searchAfterSourceAppliesLineNoCursor() {
        val source = LogPanelEsDao.buildSearchAfterSource(
            query = QueryBuilders.boolQuery(),
            batchSize = 2000,
            cursorLineNo = 12345L
        )
        assertEquals(2000, source.size())
        assertEquals(-1, source.trackTotalHitsUpTo())
        assertEquals(12345L, source.searchAfter()[0])
        val sort = source.sorts()[0] as FieldSortBuilder
        assertEquals("lineNo", sort.fieldName)
        assertEquals(SortOrder.ASC, sort.order())
    }

    @Test
    fun searchRequestAttachesRoutingOnlyAfterStartDate() {
        val props = LogESOptimizationProperties().apply {
            routingStartDateByCluster["es2"] = "2026-12-25"
        }
        val source = LogPanelEsDao.buildSearchSource(
            query = QueryBuilders.boolQuery(),
            pageSize = 100,
            desc = false,
            totalHitsMode = LogPanelEsDao.TotalHitsMode.NONE
        )

        val oldReq = LogPanelEsDao.buildSearchRequest(
            "log-2026-12-24", "b-123", "es2", source, props
        )
        assertNull(oldReq.routing())

        val newReq = LogPanelEsDao.buildSearchRequest(
            "log-2026-12-25", "b-123", "es2", source, props
        )
        assertEquals("b-123", newReq.routing())

        val otherClusterReq = LogPanelEsDao.buildSearchRequest(
            "log-2026-12-25", "b-123", "es1", source, props
        )
        assertNull(otherClusterReq.routing())
    }
}
