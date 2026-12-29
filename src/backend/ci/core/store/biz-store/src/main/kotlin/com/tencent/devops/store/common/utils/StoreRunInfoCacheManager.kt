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

package com.tencent.devops.store.common.utils

import com.github.benmanes.caffeine.cache.Cache
import com.github.benmanes.caffeine.cache.Caffeine
import com.tencent.devops.common.api.util.JsonUtil
import com.tencent.devops.common.redis.RedisOperation
import com.tencent.devops.store.pojo.atom.AtomRunInfo
import com.tencent.devops.store.pojo.common.ATOM_POST_VERSION_TEST_FLAG_KEY_PREFIX
import com.tencent.devops.store.pojo.common.enums.StoreTypeEnum
import jakarta.annotation.PostConstruct
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component
import java.util.concurrent.TimeUnit

/**
 * 组件运行时信息两级缓存（本地 Caffeine + Redis）。
 *
 * ## 职责边界
 * - 管运行时信息（AtomRunInfo）和大版本测试标识（VersionTestFlag）的读写删
 * - 不负责「是否调试项目」判断、legacy 结构判定、回源 DB；这些仍由业务层完成
 *
 * ## 读路径
 * 本地缓存(L1) → Redis(L2) → 未命中返回 null，由调用方回源 DB 后通过 [setAtomRunInfo] 回写
 *
 * ## 写/删路径
 * 本机同步刷新 L1 与 Redis，保证本实例立即生效。
 * 跨实例没有广播失效，依赖 L1 TTL 到期后重读 Redis 达到最终一致。
 *
 * ## TTL 说明
 * - Redis TTL 默认 300s（[cacheExpireSeconds]）
 * - 本地运行时 TTL 默认 60s（[localCacheExpireSeconds]），决定跨实例脏读窗口上限
 * - 本地 TTL 与 Redis TTL 无硬绑定；建议本地更短，使过期后优先从 Redis 回填，而不是频繁访问 DB
 *
 * ## 降级
 * [localCacheEnabled]=false 时读路径只走 Redis，写/删仍更新 Redis。
 *
 */
@Component
class StoreRunInfoCacheManager @Autowired constructor(
    private val redisOperation: RedisOperation
) {

    /** Redis 缓存过期时间（秒）。写入/续期时使用；<=0 表示不主动设置过期。 */
    @Value("\${store.atom.runInfo.cacheExpireSeconds:300}")
    private val cacheExpireSeconds: Long = DEFAULT_REDIS_EXPIRE_SECONDS

    /**
     * 本地缓存总开关。
     * false：读路径跳过 L1，只访问 Redis；写/删仍正常更新 Redis，便于紧急降级。
     */
    @Value("\${store.atom.runInfo.localCacheEnabled:true}")
    private val localCacheEnabled: Boolean = true

    /**
     * 本地运行时信息缓存过期时间（秒）。
     * 跨实例无主动失效时，其他实例最多延迟这么久才看到 Redis 新值。
     * 建议短于 Redis TTL，使本地过期后仍能从 Redis 回填。
     */
    @Value("\${store.atom.runInfo.localCacheExpireSeconds:60}")
    private val localCacheExpireSeconds: Long = DEFAULT_LOCAL_EXPIRE_SECONDS

    /** 本地运行时信息缓存最大条目数，key 形如 atomCode:version。 */
    @Value("\${store.atom.runInfo.localCacheMaxSize:10000}")
    private val localCacheMaxSize: Long = DEFAULT_LOCAL_MAX_SIZE

    /**
     * 大版本测试标识本地缓存过期时间（秒）。
     * 该标识主要服务调试项目；普通项目业务层会跳过读取，因此本地缓存收益有限但可降低调试流量 Redis 压力。
     */
    @Value("\${store.atom.runInfo.versionTestFlagLocalCacheExpireSeconds:30}")
    private val versionTestFlagLocalExpireSeconds: Long = DEFAULT_VERSION_TEST_FLAG_LOCAL_EXPIRE_SECONDS

    /** 大版本测试标识本地缓存最大条目数。 */
    @Value("\${store.atom.runInfo.versionTestFlagLocalCacheMaxSize:5000}")
    private val versionTestFlagLocalMaxSize: Long = DEFAULT_VERSION_TEST_FLAG_LOCAL_MAX_SIZE

    /** L1：插件运行时信息。key=[localCacheKey]。 */
    private lateinit var atomRunInfoLocalCache: Cache<String, AtomRunInfo>

    /**
     * L1：大版本内是否存在测试中版本。
     * 用包装类型缓存 Redis 中可能为 null 的值，避免 Caffeine 对 null 不落盘。
     */
    private lateinit var versionTestFlagLocalCache: Cache<String, VersionTestFlagHolder>

    @PostConstruct
    fun init() {
        atomRunInfoLocalCache = Caffeine.newBuilder()
            .maximumSize(localCacheMaxSize.coerceAtLeast(1))
            .expireAfterWrite(localCacheExpireSeconds.coerceAtLeast(1), TimeUnit.SECONDS)
            .build()
        versionTestFlagLocalCache = Caffeine.newBuilder()
            .maximumSize(versionTestFlagLocalMaxSize.coerceAtLeast(1))
            .expireAfterWrite(versionTestFlagLocalExpireSeconds.coerceAtLeast(1), TimeUnit.SECONDS)
            .build()
        logger.info(
            "StoreRunInfoCacheManager local cache ready, enabled=$localCacheEnabled, " +
                "runInfoExpire=${localCacheExpireSeconds}s, runInfoMaxSize=$localCacheMaxSize, " +
                "versionTestFlagExpire=${versionTestFlagLocalExpireSeconds}s, " +
                "versionTestFlagMaxSize=$versionTestFlagLocalMaxSize, redisExpire=${cacheExpireSeconds}s"
        )
    }

    /**
     * 获取单个插件运行时信息：L1 → Redis → 反序列化后回填 L1。
     *
     * @return 命中时返回对象副本；未命中或解析失败返回 null，由调用方决定是否回源 DB
     */
    fun getAtomRunInfo(atomCode: String, version: String): AtomRunInfo? {
        if (atomCode.isBlank() || version.isBlank()) {
            return null
        }
        val localKey = localCacheKey(atomCode, version)
        if (localCacheEnabled) {
            // AtomRunInfo 含 var 字段，返回副本避免调用方改写污染 L1 共享对象
            atomRunInfoLocalCache.getIfPresent(localKey)?.let { return it.copy() }
        }

        val json = try {
            redisOperation.hget(StoreUtils.getStoreRunInfoKey(StoreTypeEnum.ATOM.name, atomCode), version)
        } catch (ignored: Throwable) {
            logger.warn("get atom run info from redis failed|$atomCode@$version", ignored)
            null
        }
        if (json.isNullOrBlank()) {
            return null
        }
        return parseAndCache(localKey, atomCode, version, json)?.copy()
    }

    /**
     * 批量获取插件运行时信息。
     *
     * 1. 优先吃满本地缓存；
     * 2. 未命中按 atomCode 分组，用 hmGet 一次拉取该插件多个版本，减少 Redis RTT；
     * 3. 命中后回填本地缓存。
     *
     * 返回值仅包含命中项；调用方对缺失项自行回源 DB。
     *
     * @return key 为 [localCacheKey]（atomCode:version），value 为对象副本
     */
    fun batchGetAtomRunInfos(atomCodeVersions: Collection<Pair<String, String>>): Map<String, AtomRunInfo> {
        if (atomCodeVersions.isEmpty()) {
            return emptyMap()
        }
        val result = LinkedHashMap<String, AtomRunInfo>(atomCodeVersions.size)
        val redisMisses = mutableListOf<Pair<String, String>>()

        atomCodeVersions.forEach { (atomCode, version) ->
            if (atomCode.isBlank() || version.isBlank()) {
                return@forEach
            }
            val localKey = localCacheKey(atomCode, version)
            val localHit = if (localCacheEnabled) {
                atomRunInfoLocalCache.getIfPresent(localKey)
            } else {
                null
            }
            if (localHit != null) {
                result[localKey] = localHit.copy()
            } else {
                redisMisses.add(atomCode to version)
            }
        }
        if (redisMisses.isEmpty()) {
            return result
        }

        // 同一插件多个版本合并为一次 hmGet，避免 N 次 hget
        redisMisses.groupBy({ it.first }, { it.second }).forEach { (atomCode, versions) ->
            val distinctVersions = versions.distinct()
            val values = try {
                redisOperation.hmGet(
                    StoreUtils.getStoreRunInfoKey(StoreTypeEnum.ATOM.name, atomCode),
                    distinctVersions
                )
            } catch (ignored: Throwable) {
                logger.warn("batch get atom run info from redis failed|$atomCode", ignored)
                null
            } ?: return@forEach

            distinctVersions.forEachIndexed { index, version ->
                val json = values.getOrNull(index)
                if (json.isNullOrBlank()) {
                    return@forEachIndexed
                }
                val localKey = localCacheKey(atomCode, version)
                parseAndCache(localKey, atomCode, version, json)?.let { result[localKey] = it.copy() }
            }
        }
        return result
    }

    /**
     * 获取「大版本内是否有测试中版本」标识：L1 → Redis。
     *
     * 返回值语义与 Redis hget 一致（可为 null）。
     * 注意：业务层对 null 与 "true" 都会按「需要走测试版本/DB」处理；
     * Redis 异常时本方法也会返回 null，并可能短暂写入 L1（TTL 见 [versionTestFlagLocalExpireSeconds]），
     * 主要影响调试项目路径。
     */
    fun getAtomVersionTestFlag(atomCode: String, latestVersion: String): String? {
        if (atomCode.isBlank() || latestVersion.isBlank()) {
            return null
        }
        val localKey = localCacheKey(atomCode, latestVersion)
        if (localCacheEnabled) {
            versionTestFlagLocalCache.getIfPresent(localKey)?.let { return it.value }
        }

        val redisValue = try {
            redisOperation.hget("$ATOM_POST_VERSION_TEST_FLAG_KEY_PREFIX:$atomCode", latestVersion)
        } catch (ignored: Throwable) {
            logger.warn("get atom version test flag from redis failed|$atomCode@$latestVersion", ignored)
            null
        }
        if (localCacheEnabled) {
            // 含 null：与 Redis miss/异常语义对齐；Caffeine 不能直接 put null，故用 Holder 包装
            versionTestFlagLocalCache.put(localKey, VersionTestFlagHolder(redisValue))
        }
        return redisValue
    }

    /**
     * 写入「大版本内是否有测试中版本」标识，同步刷新本机 L1。
     * 其他实例依赖测试标识本地 TTL 最终一致。
     */
    fun setAtomVersionTestFlag(atomCode: String, latestVersion: String, values: String) {
        if (atomCode.isBlank() || latestVersion.isBlank()) {
            return
        }
        redisOperation.hset(
            key = "$ATOM_POST_VERSION_TEST_FLAG_KEY_PREFIX:$atomCode",
            hashKey = latestVersion,
            values = values
        )
        if (localCacheEnabled) {
            versionTestFlagLocalCache.put(localCacheKey(atomCode, latestVersion), VersionTestFlagHolder(values))
        }
    }

    /**
     * 写入插件运行时缓存：先写 Redis 并刷新过期，再解析回填本机 L1。
     * 解析失败时 Redis 已写入，但不会污染 L1（[parseAndCache] 失败直接返回 null）。
     */
    fun setAtomRunInfo(atomCode: String, version: String, values: String) {
        val key = StoreUtils.getStoreRunInfoKey(StoreTypeEnum.ATOM.name, atomCode)
        redisOperation.hset(key, version, values)
        expire(key)
        parseAndCache(localCacheKey(atomCode, version), atomCode, version, values)
    }

    /**
     * 按插件编码精确删除运行时缓存（Redis + 本机 L1），不扫描 Redis。
     * 同时清理该插件相关的 VersionTestFlag 本地缓存。
     * 注意：只保证本机 L1 立即失效，其他实例仍依赖各自 L1 TTL。
     *
     * @return 删除的 Redis key 数量
     */
    fun deleteAtomRunInfoCache(atomCodes: Collection<String>): Int {
        val codes = atomCodes.filter { it.isNotBlank() }.distinct()
        if (codes.isEmpty()) {
            return 0
        }
        val keys = codes.map { StoreUtils.getStoreRunInfoKey(StoreTypeEnum.ATOM.name, it) }
        deleteKeys(keys)
        invalidateLocalCache(codes)
        logger.info("delete atom run info cache, size=${keys.size}")
        return keys.size
    }

    /**
     * 仅失效本机本地缓存（运行时信息 + 测试标识）。
     * 不删除 Redis；用于运维排查，或后续扩展跨实例失效通道时复用。
     */
    fun invalidateLocalCache(atomCodes: Collection<String>) {
        val codes = atomCodes.filter { it.isNotBlank() }.distinct().toSet()
        if (codes.isEmpty()) {
            return
        }
        // key 形如 atomCode:version，按 atomCode 前缀批量剔除该插件全部版本
        atomRunInfoLocalCache.asMap().keys.removeIf { key ->
            val atomCode = key.substringBefore(':', missingDelimiterValue = "")
            atomCode in codes
        }
        versionTestFlagLocalCache.asMap().keys.removeIf { key ->
            val atomCode = key.substringBefore(':', missingDelimiterValue = "")
            atomCode in codes
        }
    }

    /** 本地/批量结果统一 key：atomCode:version。 */
    fun localCacheKey(atomCode: String, version: String): String = "$atomCode:$version"

    /**
     * 反序列化 JSON 并在开关开启时写入 L1。
     * @return 解析成功返回对象；失败打日志并返回 null，不写入 L1
     */
    private fun parseAndCache(
        localKey: String,
        atomCode: String,
        version: String,
        json: String
    ): AtomRunInfo? {
        return try {
            val atomRunInfo = JsonUtil.to(json, AtomRunInfo::class.java)
            if (localCacheEnabled) {
                atomRunInfoLocalCache.put(localKey, atomRunInfo)
            }
            atomRunInfo
        } catch (ignored: Throwable) {
            logger.warn("parse atom run info failed|$atomCode@$version", ignored)
            null
        }
    }

    private fun deleteKeys(keys: Collection<String>) {
        if (keys.isEmpty()) {
            return
        }
        keys.chunked(DELETE_BATCH_SIZE).forEach { batch ->
            redisOperation.delete(batch)
        }
    }

    private fun expire(key: String) {
        if (cacheExpireSeconds > 0) {
            redisOperation.expire(key, cacheExpireSeconds)
        }
    }

    /** 包装 VersionTestFlag，允许缓存 Redis 的 null miss 语义。 */
    private data class VersionTestFlagHolder(val value: String?)

    companion object {
        private val logger = LoggerFactory.getLogger(StoreRunInfoCacheManager::class.java)
        private const val DEFAULT_REDIS_EXPIRE_SECONDS = 300L
        private const val DEFAULT_LOCAL_EXPIRE_SECONDS = 60L
        private const val DEFAULT_LOCAL_MAX_SIZE = 10000L
        private const val DEFAULT_VERSION_TEST_FLAG_LOCAL_EXPIRE_SECONDS = 30L
        private const val DEFAULT_VERSION_TEST_FLAG_LOCAL_MAX_SIZE = 5000L
        private const val DELETE_BATCH_SIZE = 200
    }
}
