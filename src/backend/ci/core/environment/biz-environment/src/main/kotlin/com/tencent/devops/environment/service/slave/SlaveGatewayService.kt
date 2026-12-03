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

package com.tencent.devops.environment.service.slave

import com.github.benmanes.caffeine.cache.Caffeine
import com.github.benmanes.caffeine.cache.LoadingCache
import com.tencent.devops.common.api.pojo.Zone
import com.tencent.devops.common.service.config.CommonConfig
import com.tencent.devops.common.web.utils.I18nUtil
import com.tencent.devops.environment.dao.slave.SlaveGatewayDao
import com.tencent.devops.environment.pojo.slave.SlaveGateway
import com.tencent.devops.environment.service.AgentUrlService
import com.tencent.devops.environment.service.thirdpartyagent.upgrade.AgentPropsScope
import java.util.concurrent.TimeUnit
import org.jooq.DSLContext
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.stereotype.Service

@Service
class SlaveGatewayService @Autowired constructor(
    private val dslContext: DSLContext,
    private val slaveGatewayDao: SlaveGatewayDao,
    private val commonConfig: CommonConfig,
    private val agentPropsScope: AgentPropsScope,
    private val agentUrlService: AgentUrlService
) {

    // 单 key 缓存整张网关表：读到的始终是不可变快照；过期后后台异步刷新，刷新期间继续返回旧值。
    private val cache: LoadingCache<String, List<SlaveGateway>> = Caffeine.newBuilder()
        .maximumSize(1)
        .refreshAfterWrite(1, TimeUnit.MINUTES)
        .build { loadGateways() }

    fun getShowName(gateway: String): String {
        getGateway().forEach {
            if (it.gateway == gateway) {
                return it.showName
            }
        }
        return Zone.SHENZHEN.getI18n(I18nUtil.getLanguage(I18nUtil.getRequestUserId()))
    }

    fun getZoneName(gateway: String): String {
        return findByGateway(gateway)?.zoneName
            ?: Zone.SHENZHEN.getI18n(I18nUtil.getLanguage(I18nUtil.getRequestUserId()))
    }

    /** 随心跳原样下发网关缓存中的清单地址。已安装的采集器在 Agent 下次启动时检查更新，缺失时可用该地址首次补装。 */
    fun getCollectorManifestUrl(gateway: String?): String? {
        if (gateway.isNullOrBlank()) return null
        return findByGateway(gateway)?.collectorManifestUrl
    }

    private fun findByGateway(gateway: String): SlaveGateway? {
        val gatewayList = getGateway()
        // 先完整匹配
        gatewayList.forEach {
            if (it.gateway.trim() == gateway.trim()) {
                return it
            }
        }
        // 再去掉头匹配，因为最后都会修正到默认头，所以这里理论上没有完整匹配，去掉头匹配也是等价的
        gatewayList.forEach {
            if (it.gateway.trim().removePrefix("http://").removePrefix("https://") ==
                gateway.trim().removePrefix("http://").removePrefix("https://")
            ) {
                return it
            }
        }
        return null
    }

    fun getFileGateway(zoneName: String?): String? {
        if (agentPropsScope.useDefaultFileGateway()) {
            val defaultFileGateway = agentPropsScope.getDefaultFileGateway()
            if (defaultFileGateway.isNotBlank()) return defaultFileGateway
        }
        val (gateway, fileGateWay) = getConfigGateway(zoneName)
        return fileGateWay ?: gateway
    }

    fun getGateway(zoneName: String?): String? {
        if (agentPropsScope.useDefaultGateway()) {
            val defaultGateway = agentPropsScope.getDefaultGateway()
            if (defaultGateway.isNotBlank()) return defaultGateway
        }
        val (gateway, _) = getConfigGateway(zoneName)
        return gateway
    }

    // @return gateway,filegateway
    private fun getConfigGateway(zoneName: String?): Pair<String, String?> {
        if (zoneName.isNullOrBlank()) {
            return Pair(
                agentUrlService.fixGateway(commonConfig.devopsBuildGateway!!),
                agentUrlService.fixGateway(commonConfig.fileDevnetGateway!!)
            )
        }
        val gateways = getGateway()
        gateways.forEach {
            if (it.zoneName == zoneName) {
                return Pair(
                    agentUrlService.fixGateway(it.gateway),
                    agentUrlService.fixGateway(it.fileGateway ?: it.gateway)
                )
            }
        }
        return Pair(
            agentUrlService.fixGateway(commonConfig.devopsBuildGateway!!),
            agentUrlService.fixGateway(commonConfig.fileDevnetGateway!!)
        )
    }

    fun getGateway(): List<SlaveGateway> = cache.get(CACHE_KEY)

    // 不走缓存的接口，给op接口使用
    fun getGatewayNoCache(): List<SlaveGateway> = loadGateways()

    private fun loadGateways(): List<SlaveGateway> {
        logger.debug("Refresh the gateway")
        return slaveGatewayDao.list(dslContext).map {
            SlaveGateway(
                zoneName = it.name,
                showName = it.showName,
                gateway = it.gateway,
                fileGateway = it.fileGateway,
                visibility = it.visibility ?: false,
                collectorManifestUrl = it.collectorManifestUrl
            )
        }
    }

    fun addGateway(gateway: SlaveGateway): Boolean {
        return slaveGatewayDao.add(dslContext, gateway).also { cache.invalidateAll() }
    }

    fun updateGateway(gateway: SlaveGateway): Boolean {
        return slaveGatewayDao.update(dslContext, gateway).also { cache.invalidateAll() }
    }

    fun deleteGateway(zoneName: String): Boolean {
        return slaveGatewayDao.delete(dslContext, zoneName).also { cache.invalidateAll() }
    }

    companion object {
        private val logger = LoggerFactory.getLogger(SlaveGatewayService::class.java)
        private const val CACHE_KEY = "all"
    }
}
