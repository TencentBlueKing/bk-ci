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

package com.tencent.devops.process.engine.control

import com.tencent.devops.common.redis.RedisOperation
import com.tencent.devops.process.util.TaskUtils
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/**
 * 插件取消杀进程信号：压掉心跳上对杀进程队列的常态空 [redisOperation.rightPop]。
 *
 * 数据分两层，职责不要混：
 * 1. Redis ZSET [TaskUtils.CANCEL_SIGNAL_INDEX_KEY] 是跨实例正在取消的Job集合。成员是 `buildId:containerId`，
 *    只在杀进程队列已经 [redisOperation.leftPush] 之后写入；Job 结束或同 build 重试时由 [TaskUtils] 删掉。
 * 2. [localCancelJobs] 是本实例热路径缓存。心跳只看它：有该 Job 才读队列，没有则不访问 Redis。
 *    其它实例写入的索引，靠 [reconcileIfNeeded] 按 [reconcileIntervalMs] 拉回来。
 *
 * 对账失败时不能信本地缓存，热路径退回每次读队列，避免漏取消。
 */
@Component
class CancelTaskSignalService @Autowired constructor(
    private val redisOperation: RedisOperation
) {

    /**
     * 对账间隔，配置项 `pipeline.cancelTaskSignal.snapshotCacheMs`，默认 1s。
     * 调大：ZRANGE 更少，其它实例看见取消的最坏时延变长。
     * 调小：取消更快可见，索引读取按实例数线性增加。
     */
    @Value("\${pipeline.cancelTaskSignal.snapshotCacheMs:1000}")
    private val reconcileIntervalMs: Long = DEFAULT_RECONCILE_INTERVAL_MS

    /**
     * 本实例认为「杀进程队列里可能有数据」的 Job。
     * 元素格式与索引成员相同：`buildId:containerId`。
     * 集合为空是常态；有元素只表示该 Job 需要读队列，不表示队列一定非空。
     */
    private val localCancelJobs: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /**
     * 最近一次对账结束时间（成功或失败都更新）。
     * 间隔内不论成败都不再发 ZRANGE，避免 Redis 故障时每次心跳都重试放大压力。
     */
    private val lastReconcileTime = AtomicLong(0L)

    /**
     * 本实例是否正在执行对账（ZRANGE 尚未返回）。
     * true 时后来的心跳不再发起第二次对账，沿用当前本地集合，避免并发心跳把同一条命令打多遍。
     */
    private val reconciling = AtomicBoolean(false)

    /**
     * 最近一次对账是否成功。
     * true：可以信 [localCancelJobs]，miss 直接返回。
     * false（含进程刚启动、尚未对账成功）：热路径每次都读队列。
     */
    private val reconcileOk = AtomicReference(false)

    /** 上次按分数裁剪过期索引成员的时间，避免每次对账都 ZREMRANGEBYSCORE。 */
    @Volatile
    private var lastPruneTime = 0L

    /**
     * 杀进程队列已经入队之后调用。
     *
     * 先 ZADD 索引，其它实例下一轮对账才能看见；再写入 [localCancelJobs]，
     * 本实例下一次心跳不必等对账。索引写失败只打日志，本机仍加入本地集合，
     * 避免写端自己漏读；此时其它实例要等到索引后续写成功，或对账失败后退回每次读队列。
     */
    fun markCancelSignal(buildId: String, containerId: String) {
        val member = TaskUtils.getCancelSignalMember(buildId, containerId)
        try {
            redisOperation.zadd(
                TaskUtils.CANCEL_SIGNAL_INDEX_KEY, member, System.currentTimeMillis().toDouble()
            )
        } catch (ignored: Throwable) {
            LOG.warn("ENGINE|$buildId|CANCEL_SIGNAL|mark index failed|j($containerId)", ignored)
        }
        // 放在 ZADD 之后：对账若用更早的快照覆盖本地，下一轮仍能从索引补回
        localCancelJobs.add(member)
    }

    /**
     * 只删本机集合，不访问 Redis。
     * 调用方必须已经通过 [TaskUtils.clearJobCancelFlag] / [TaskUtils.clearBuildJobCancelFlags]
     * 删掉队列、取消集合和索引成员。其它实例本地残留靠下一轮对账去掉。
     */
    fun clearCancelSignal(buildId: String, containerId: String) {
        localCancelJobs.remove(TaskUtils.getCancelSignalMember(buildId, containerId))
    }

    fun clearCancelSignals(buildId: String, containerIds: Collection<String>) {
        containerIds.forEach { containerId ->
            clearCancelSignal(buildId, containerId)
        }
    }

    /**
     * 心跳取出待杀的插件 ID。无数据返回 null。
     *
     * 顺序不能颠倒：先对账，再决定是否读队列。
     * - 对账未成功：不看本地缓存，直接读队列（与优化前一致，保证不漏）。
     * - 对账成功且本地没有该 Job：返回 null，**不再访问 Redis**。这是压掉空读的关键，
     *   不能改成 miss 后再 GET/RPOP，否则未取消 Job 仍会按心跳打 Redis。
     * - 对账成功且本地有该 Job：把队列读干。读空只说明队列已消费完，索引由 Job 结束清理。
     */
    fun drainCancelTaskIds(buildId: String, vmSeqId: String): MutableSet<String>? {
        reconcileIfNeeded()
        val member = TaskUtils.getCancelSignalMember(buildId, vmSeqId)
        if (reconcileOk.get() != true) {
            return popCancelTaskIds(buildId, vmSeqId)
        }
        if (!localCancelJobs.contains(member)) {
            return null
        }
        return popCancelTaskIds(buildId, vmSeqId)
    }

    /**
     * 从右往左弹出，直到空或达到 [MAX_DRAIN_SIZE]。
     * 一次取消通常只有少量插件 ID，上限防止异常堆积把单次心跳拖死。
     */
    private fun popCancelTaskIds(buildId: String, vmSeqId: String): MutableSet<String>? {
        val key = TaskUtils.getCancelTaskIdRedisKey(buildId, vmSeqId)
        var cancelTaskIds: MutableSet<String>? = null
        var popped = 0
        while (popped++ < MAX_DRAIN_SIZE) {
            val cancelTaskId = redisOperation.rightPop(key) ?: break
            if (cancelTaskIds == null) {
                cancelTaskIds = mutableSetOf()
            }
            cancelTaskIds.add(cancelTaskId)
        }
        return cancelTaskIds
    }

    /**
     * 把 Redis 索引合并进 [localCancelJobs]。这是其它实例写入的取消能被本实例看见的唯一路径。
     *
     * 跳过条件：
     * - 距上次对账（成功或失败）未满 [reconcileIntervalMs]：不再发 ZRANGE。
     *   失败后间隔内仍走降级读队列，但不对索引狂重试。
     * - [reconciling] 已是 true：另一次心跳正在查 Redis，本次沿用当前本地集合。
     *
     * 拉取规则：按 score 升序（登记时间早的优先）取最多 [MAX_SNAPSHOT_SIZE] 条。
     * 索引爆满时先照顾「等取消更久」的 Job；更晚登记的等前面清索引后再进窗口。
     * 合并以本次 ZRANGE 结果为准：索引里没有的本地成员会删掉。
     * 与 [markCancelSignal] 并发时，本机刚 add、但还没进这次快照的成员可能被删掉，
     * 下一轮对账会从索引补回，最坏多等一个 [reconcileIntervalMs]。
     */
    private fun reconcileIfNeeded() {
        val now = System.currentTimeMillis()
        val last = lastReconcileTime.get()
        // 成功失败都限频：故障期只按间隔重试对账，降级 RPOP 由 reconcileOk=false 保证
        if (last != 0L && now - last < reconcileIntervalMs) {
            return
        }
        if (!reconciling.compareAndSet(false, true)) {
            return
        }
        try {
            // score = mark 时的毫秒时间；升序先取最早登记的
            val remote = redisOperation.zrange(
                TaskUtils.CANCEL_SIGNAL_INDEX_KEY, 0, MAX_SNAPSHOT_SIZE - 1
            ) ?: emptySet()
            pruneExpiredIfNeeded(now)
            if (remote.size >= MAX_SNAPSHOT_SIZE.toInt()) {
                // 快照可能不完整：不能 removeIf（会误删本机刚 mark 的新 Job），也不能信 miss→跳过 Redis。
                // 退回每次 RPOP，与优化前一致，保证不漏取消；索引降回上限以下后下一轮对账恢复。
                LOG.warn(
                    "ENGINE|CANCEL_SIGNAL|index size reached cap|${remote.size}, " +
                        "degrade to empty RPOP until index shrinks"
                )
                localCancelJobs.addAll(remote)
                reconcileOk.set(false)
                lastReconcileTime.set(now)
                return
            }
            localCancelJobs.removeIf { it !in remote }
            localCancelJobs.addAll(remote)
            reconcileOk.set(true)
            lastReconcileTime.set(now)
        } catch (ignored: Throwable) {
            // 降级为每次读队列；对账本身仍受间隔限制，避免故障时 ZRANGE/日志被心跳打满
            LOG.warn("ENGINE|CANCEL_SIGNAL|reconcile failed, degrade to empty RPOP", ignored)
            reconcileOk.set(false)
            lastReconcileTime.set(now)
        } finally {
            reconciling.set(false)
        }
    }

    /**
     * 按写入时间丢掉超过 [INDEX_ENTRY_TTL_MS] 的索引成员，防止 Job 异常未清理时索引无限涨。
     * 裁剪失败不影响本次对账结果。
     */
    private fun pruneExpiredIfNeeded(now: Long) {
        if (now - lastPruneTime < PRUNE_INTERVAL_MS) {
            return
        }
        lastPruneTime = now
        try {
            redisOperation.zremoveRangeByScore(
                TaskUtils.CANCEL_SIGNAL_INDEX_KEY, 0.0, (now - INDEX_ENTRY_TTL_MS).toDouble()
            )
        } catch (ignored: Throwable) {
            LOG.warn("ENGINE|CANCEL_SIGNAL|prune index failed", ignored)
        }
    }

    companion object {
        private val LOG = LoggerFactory.getLogger(CancelTaskSignalService::class.java)

        /** 未配置时的对账间隔。12 个实例约 12 QPS 的 ZRANGE，远小于按 Job 的空 RPOP。 */
        private const val DEFAULT_RECONCILE_INTERVAL_MS = 1000L

        /** 索引过期裁剪的最小间隔，避免每次对账都扫分数。 */
        private const val PRUNE_INTERVAL_MS = 60000L

        /** 单次心跳最多弹出的插件 ID 数。 */
        private const val MAX_DRAIN_SIZE = 1000

        /**
         * 单次对账最多拉取的索引成员（分数从低到高，最早登记优先）。
         * 达到该值时打告警：更新登记的成员本轮不会进本地，等前面 Job 清索引后再进窗口。
         */
        private const val MAX_SNAPSHOT_SIZE = 2000L

        /** 索引成员最长保留时间，兜住 Job 结束清理没走到的脏数据。 */
        private val INDEX_ENTRY_TTL_MS = TimeUnit.HOURS.toMillis(1)
    }
}
