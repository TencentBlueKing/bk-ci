/*
 * Tencent is pleased to support the open source community by making BK-CI 蓝鲸持续集成平台 available.
 *
 * Copyright (C) 2019 Tencent.  All rights reserved.
 *
 * BK-CI 蓝鲸持续集成平台 is licensed under the MIT license.
 */

package com.tencent.devops.log.util

import com.tencent.devops.log.configuration.LogESOptimizationProperties
import org.elasticsearch.common.Strings
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ESIndexOptimizationTest {

    @Test
    fun shouldUseRoutingHonorsDateBoundaryAndFormat() {
        assertFalse(IndexNameUtils.shouldUseRouting("log-2026-12-25", ""))
        assertFalse(IndexNameUtils.shouldUseRouting("log-2026-12-25", null))
        assertFalse(IndexNameUtils.shouldUseRouting("log-2026-12-24", "2026-12-25"))
        assertTrue(IndexNameUtils.shouldUseRouting("log-2026-12-25", "2026-12-25"))
        assertTrue(IndexNameUtils.shouldUseRouting("log-2026-12-26", "2026-12-25"))
        // 非标准日期或非标准索引名一律关闭，避免误判
        assertFalse(IndexNameUtils.shouldUseRouting("log-custom", "2026-12-25"))
        assertFalse(IndexNameUtils.shouldUseRouting("log-2026-12-25", "20261225"))
    }

    @Test
    fun optimizationPropertiesSupportsClusterCanaryOverride() {
        val props = LogESOptimizationProperties().apply {
            indexCodec = ""
            indexCodecByCluster["cluster2"] = "best_compression"
            routingStartDate = "2026-12-30"
            routingStartDateByCluster["cluster2"] = "2026-12-25"
        }

        assertNull(props.resolveIndexCodec("cluster1"))
        assertEquals("best_compression", props.resolveIndexCodec("cluster2"))

        assertFalse(props.shouldUseRouting("cluster1", "log-2026-12-26"))
        assertTrue(props.shouldUseRouting("cluster1", "log-2026-12-30"))
        assertTrue(props.shouldUseRouting("cluster2", "log-2026-12-25"))
        assertFalse(props.shouldUseRouting("cluster2", "log-2026-12-24"))
    }

    @Test
    fun indexSettingsSupportsOptionalCodecAndRefreshOverride() {
        val defaultSettings = ESIndexUtils.getIndexSettings(10, 1, 1).build()
        assertEquals("10", defaultSettings.get("index.number_of_shards"))
        assertEquals("1", defaultSettings.get("index.number_of_replicas"))
        assertEquals("3s", defaultSettings.get("index.refresh_interval"))
        assertEquals("false", defaultSettings.get("index.queries.cache.enabled"))
        assertNull(defaultSettings.get("index.codec"))

        val tuned = ESIndexUtils.getIndexSettings(
            shards = 20,
            replicas = 1,
            shardsPerNode = 2,
            refreshInterval = null,
            queriesCacheEnabled = null,
            codec = "best_compression"
        ).build()
        assertEquals("20", tuned.get("index.number_of_shards"))
        assertEquals("2", tuned.get("index.routing.allocation.total_shards_per_node"))
        assertNull(tuned.get("index.refresh_interval"))
        assertNull(tuned.get("index.queries.cache.enabled"))
        assertEquals("best_compression", tuned.get("index.codec"))
    }

    @Test
    fun typeMappingsDisablesKeywordDocValuesOnlyWhenEnabled() {
        val defaultJson = Strings.toString(ESIndexUtils.getTypeMappings())
        assertFalse(defaultJson.contains("\"doc_values\":false"))

        val optimizedJson = Strings.toString(
            ESIndexUtils.getTypeMappings(disableKeywordDocValues = true)
        )
        assertTrue(optimizedJson.contains("\"buildId\":{\"type\":\"keyword\",\"doc_values\":false}"))
        assertTrue(optimizedJson.contains("\"tag\":{\"type\":\"keyword\",\"doc_values\":false}"))
        assertTrue(optimizedJson.contains("\"executeCount\":{\"type\":\"keyword\",\"doc_values\":false}"))
        // lineNo / timestamp / logType 必须保留 doc_values
        assertTrue(optimizedJson.contains("\"lineNo\":{\"type\":\"long\"}"))
        assertTrue(optimizedJson.contains("\"timestamp\":{\"type\":\"long\"}"))
        assertTrue(optimizedJson.contains("\"logType\":{\"type\":\"keyword\"}"))
    }
}
