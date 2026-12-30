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

package com.tencent.devops.store.atom.service.impl

import com.tencent.devops.common.api.constant.CommonMessageCode
import com.tencent.devops.common.api.pojo.Result
import com.tencent.devops.common.pipeline.enums.BuildStatus
import com.tencent.devops.common.redis.RedisLock
import com.tencent.devops.common.redis.RedisOperation
import com.tencent.devops.common.web.utils.I18nUtil
import com.tencent.devops.store.atom.dao.MarketAtomDao
import com.tencent.devops.store.atom.service.AtomReleaseService
import com.tencent.devops.store.atom.service.MarketAtomService
import com.tencent.devops.store.common.service.AbstractStoreHandleBuildResultService
import com.tencent.devops.store.common.utils.StoreRunInfoCacheManager
import com.tencent.devops.store.utils.VersionUtils
import com.tencent.devops.store.pojo.atom.enums.AtomStatusEnum
import com.tencent.devops.store.pojo.common.STORE_LATEST_TEST_FLAG_KEY_PREFIX
import com.tencent.devops.store.pojo.common.publication.StoreBuildResultRequest
import org.jooq.DSLContext
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.stereotype.Service

@Suppress("ALL")
@Service("ATOM_HANDLE_BUILD_RESULT")
class AtomHandleBuildResultServiceImpl @Autowired constructor(
    private val dslContext: DSLContext,
    private val redisOperation: RedisOperation,
    private val marketAtomDao: MarketAtomDao,
    private val marketAtomService: MarketAtomService,
    private val atomReleaseService: AtomReleaseService,
    private val storeRunInfoCacheManager: StoreRunInfoCacheManager
) : AbstractStoreHandleBuildResultService() {

    private val logger = LoggerFactory.getLogger(AtomHandleBuildResultServiceImpl::class.java)

    override fun handleStoreBuildResult(
        pipelineId: String,
        buildId: String,
        storeBuildResultRequest: StoreBuildResultRequest
    ): Result<Boolean> {
        return handleStoreBuildResult(
            pipelineId = pipelineId,
            buildId = buildId,
            storeBuildResultRequest = storeBuildResultRequest,
            tenantId = null
        )
    }

    override fun handleStoreBuildResult(
        pipelineId: String,
        buildId: String,
        storeBuildResultRequest: StoreBuildResultRequest,
        tenantId: String?
    ): Result<Boolean> {
        logger.info("handleStoreBuildResult storeBuildResultRequest is:$storeBuildResultRequest")
        val atomId = storeBuildResultRequest.storeId
        val atomRecord = marketAtomDao.getAtomRecordById(dslContext, atomId, tenantId)
            ?: return I18nUtil.generateResponseDataObject(
                messageCode = CommonMessageCode.PARAMETER_IS_INVALID,
                params = arrayOf(atomId),
                language = I18nUtil.getLanguage(storeBuildResultRequest.userId)
            )
        // 防止重复的mq消息造成的状态异常
        if (atomRecord.atomStatus != AtomStatusEnum.BUILDING.status.toByte()) {
            return Result(true)
        }
        var atomStatus = AtomStatusEnum.TESTING // 构建成功将插件状态置位测试状态
        if (BuildStatus.SUCCEED != storeBuildResultRequest.buildStatus) {
            atomStatus = AtomStatusEnum.BUILD_FAIL // 构建失败
        }
        val atomCode = atomRecord.atomCode
        val version = atomRecord.version
        marketAtomService.setAtomBuildStatusByAtomCode(
            atomCode = atomCode,
            version = version,
            userId = atomRecord.modifier,
            atomStatus = atomStatus,
            msg = null,
            tenantId = tenantId
        )
        if (atomStatus == AtomStatusEnum.TESTING) {

            RedisLock(
                redisOperation,
                "$STORE_LATEST_TEST_FLAG_KEY_PREFIX:$atomCode",
                60L
            ).use { redisLock ->
                redisLock.lock()
                atomReleaseService.updateAtomLatestTestFlag(atomRecord.modifier, atomCode, atomId)
            }
            // 插件errorCodes.json文件数据入库
            atomReleaseService.syncAtomErrorCodeConfig(
                atomCode = atomCode,
                atomVersion = version,
                userId = atomRecord.modifier,
                repositoryHashId = atomRecord.repositoryHashId,
                branch = atomRecord.branch
            )
            // 分支测试版本不参与大版本测试标记缓存
            if (atomRecord.branchTestFlag != true) {
                // 插件大版本内有测试版本则写入缓存
                storeRunInfoCacheManager.setAtomVersionTestFlag(
                    atomCode = atomCode,
                    latestVersion = VersionUtils.convertLatestVersion(version),
                    values = "true"
                )
            }
        }
        return Result(true)
    }
}
