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

package com.tencent.devops.misc.service.process

import com.tencent.devops.common.api.enums.SystemModuleEnum
import com.tencent.devops.common.api.exception.ErrorCodeException
import com.tencent.devops.common.redis.RedisLock
import com.tencent.devops.common.web.utils.I18nUtil
import com.tencent.devops.misc.dao.process.ProcessDao
import com.tencent.devops.misc.dao.process.ProcessDataDeleteDao
import com.tencent.devops.misc.pojo.constant.MiscMessageCode
import com.tencent.devops.misc.pojo.process.DeleteDataParam
import com.tencent.devops.misc.pojo.project.ProjectDataMigrateHistoryQueryParam
import com.tencent.devops.misc.service.project.ProjectDataMigrateHistoryService
import com.tencent.devops.model.process.tables.TPipelineBuildHistory
import org.jooq.DSLContext
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.stereotype.Service

@Service
class ProcessDataDeleteService @Autowired constructor(
    private val processDao: ProcessDao,
    private val processDataDeleteDao: ProcessDataDeleteDao,
    private val projectDataMigrateHistoryService: ProjectDataMigrateHistoryService
) {

    companion object {
        private val logger = LoggerFactory.getLogger(ProcessDataDeleteService::class.java)
        private const val DEFAULT_PAGE_SIZE = 20
    }

    /**
     * 删除process数据库数据
     * @param deleteDataParam 删除迁移数据参数
     */
    fun deleteProcessData(
        deleteDataParam: DeleteDataParam
    ) {
        val lock = deleteDataParam.lock
        val projectId = deleteDataParam.projectId
        try {
            lock?.lock()
            val targetClusterName = deleteDataParam.targetClusterName
            val targetDataSourceName = deleteDataParam.targetDataSourceName
            checkMigrationDataDeleteCondition(targetClusterName, targetDataSourceName, projectId)
            deleteProcessRelData(deleteDataParam)
        } finally {
            lock?.unlock()
        }
    }

    private fun deleteProcessRelData(
        deleteDataParam: DeleteDataParam
    ) {
        val dslContext = deleteDataParam.dslContext
        val projectId = deleteDataParam.projectId
        val pipelineId = deleteDataParam.pipelineId
        val broadcastTableDeleteFlag = deleteDataParam.broadcastTableDeleteFlag
        if (!pipelineId.isNullOrBlank()) {
            // 如果流水线ID不为空，只需清理与流水线直接相关的数据
            deleteProjectPipelineRelData(
                dslContext = dslContext,
                projectId = projectId,
                pipelineIds = mutableListOf(pipelineId),
                broadcastTableDeleteFlag = broadcastTableDeleteFlag,
                archivePipelineFlag = deleteDataParam.archivePipelineFlag
            )
            return
        }
        var minPipelineInfoId = processDao.getMinPipelineInfoIdByProjectId(dslContext, projectId)
        do {
            val pipelineIds = processDao.getPipelineIdListByProjectId(
                dslContext = dslContext,
                projectId = projectId,
                minId = minPipelineInfoId,
                limit = DEFAULT_PAGE_SIZE.toLong()
            )?.map { it.getValue(0).toString() }
            if (pipelineIds?.isNotEmpty() == true) {
                // 重置minId的值
                minPipelineInfoId = (processDao.getPipelineInfoByPipelineId(
                    dslContext = dslContext,
                    projectId = projectId,
                    pipelineId = pipelineIds[pipelineIds.size - 1]
                )?.id ?: 0L) + 1
            }
            deleteProjectPipelineRelData(
                dslContext = dslContext,
                projectId = projectId,
                pipelineIds = pipelineIds,
                broadcastTableDeleteFlag = broadcastTableDeleteFlag,
                archivePipelineFlag = deleteDataParam.archivePipelineFlag
            )
        } while (pipelineIds?.size == DEFAULT_PAGE_SIZE)
        // 如果流水线ID为空，与项目直接相关的数据也需要清理
        deleteProjectDirectlyRelData(
            dslContext = dslContext,
            projectId = projectId,
            targetClusterName = deleteDataParam.targetClusterName,
            targetDataSourceName = deleteDataParam.targetDataSourceName
        )
    }

    /**
     * 删除项目下流水线相关的数据
     * @param dslContext jooq上下文
     * @param projectId 项目ID
     * @param pipelineIds 流水线ID集合
     * @param broadcastTableDeleteFlag 广播表删除标识
     * @param archivePipelineFlag 归档流水线标识
     */
    private fun deleteProjectPipelineRelData(
        dslContext: DSLContext,
        projectId: String,
        pipelineIds: MutableList<String>?,
        broadcastTableDeleteFlag: Boolean? = false,
        archivePipelineFlag: Boolean? = null
    ) {
        if (pipelineIds.isNullOrEmpty()) {
            logger.info("project[$projectId] deleteProjectPipelineRelData success with empty pipelineIds")
            return
        }
        // Step1: 按 buildId 维度分页清理每条流水线的构建关联数据
        pipelineIds.forEach { pipelineId ->
            listOf(false, true).forEach { isDebug ->
                processPipelineHistories(
                    dslContext = dslContext,
                    projectId = projectId,
                    pipelineId = pipelineId,
                    isDebug = isDebug,
                    archivePipelineFlag = archivePipelineFlag
                )
            }
        }
        // Step2: 按 pipelineId 维度统一清理流水线关联表（聚合在 DAO 层，新增表时只动 DAO）
        // 该聚合方法保证：所有引用 PIPELINE_ID 的关联表（含 BuildHistory 兜底）都在 deletePipelineInfo 之前删完。
        processDataDeleteDao.deletePipelineRelatedData(
            dslContext = dslContext,
            projectId = projectId,
            pipelineIds = pipelineIds,
            archiveFlag = archivePipelineFlag,
            broadcastTableDeleteFlag = broadcastTableDeleteFlag == true
        )
        logger.info("project[$projectId]|pipeline[$pipelineIds] deleteProjectPipelineRelData success!")
    }

    private fun processPipelineHistories(
        dslContext: DSLContext,
        projectId: String,
        pipelineId: String,
        isDebug: Boolean,
        archivePipelineFlag: Boolean?
    ) {
        val tPipelineBuildHistory = TPipelineBuildHistory.T_PIPELINE_BUILD_HISTORY
        var offset = 0
        do {
            val records = if (isDebug) {
                processDao.getHistoryDebugInfoList(
                    dslContext = dslContext,
                    projectId = projectId,
                    pipelineId = pipelineId,
                    offset = offset,
                    limit = DEFAULT_PAGE_SIZE
                )
            } else {
                processDao.getHistoryInfoList(
                    dslContext = dslContext,
                    projectId = projectId,
                    pipelineId = pipelineId,
                    offset = offset,
                    limit = DEFAULT_PAGE_SIZE
                )
            }
            val buildIds = records?.map { it[tPipelineBuildHistory.BUILD_ID] }
            // 按BuildID批量删除数据
            deletePipelineBuildDataByBuilds(
                buildIds = buildIds,
                archivePipelineFlag = archivePipelineFlag,
                dslContext = dslContext,
                projectId = projectId,
                pipelineId = pipelineId
            )
            offset += DEFAULT_PAGE_SIZE
        } while (records?.size == DEFAULT_PAGE_SIZE)
    }

    private fun deletePipelineBuildDataByBuilds(
        buildIds: MutableList<String>?,
        archivePipelineFlag: Boolean?,
        dslContext: DSLContext,
        projectId: String,
        pipelineId: String
    ) {
        if (buildIds.isNullOrEmpty()) return
        processDataDeleteDao.deleteBuildRelatedData(
            dslContext = dslContext,
            projectId = projectId,
            pipelineId = pipelineId,
            buildIds = buildIds,
            archiveFlag = archivePipelineFlag
        )
        if (archivePipelineFlag != true) {
            processDataDeleteDao.deletePipelineBuildVar(dslContext, projectId, buildIds)
            processDataDeleteDao.deletePipelineBuildTask(dslContext, projectId, buildIds)
        }
    }

    /**
     * 删除项目直接相关的数据
     * @param dslContext jooq上下文
     * @param projectId 项目ID
     * @param targetClusterName 迁移目标集群名称
     * @param targetDataSourceName 迁移目标数据源名称
     * @param lock 锁
     * @return 字段列表
     */
    fun deleteProjectDirectlyRelData(
        dslContext: DSLContext,
        projectId: String,
        targetClusterName: String? = null,
        targetDataSourceName: String? = null,
        lock: RedisLock? = null
    ) {
        try {
            lock?.lock()
            checkMigrationDataDeleteCondition(
                targetClusterName = targetClusterName,
                targetDataSourceName = targetDataSourceName,
                projectId = projectId
            )
            deleteProjectRelData(dslContext, projectId)
        } finally {
            lock?.unlock()
        }
    }

    private fun checkMigrationDataDeleteCondition(
        targetClusterName: String?,
        targetDataSourceName: String?,
        projectId: String
    ) {
        if (targetClusterName.isNullOrEmpty() || targetDataSourceName.isNullOrEmpty()) {
            return
        }
        val queryParam = ProjectDataMigrateHistoryQueryParam(
            projectId = projectId,
            moduleCode = SystemModuleEnum.PROCESS,
            targetClusterName = targetClusterName,
            targetDataSourceName = targetDataSourceName
        )
        // 判断是否能删除db中数据
        if (!projectDataMigrateHistoryService.isDataCanDelete(queryParam)) {
            throw ErrorCodeException(
                errorCode = MiscMessageCode.ERROR_PROJECT_DATA_REPEAT_MIGRATE,
                params = arrayOf(projectId),
                defaultMessage = I18nUtil.getCodeLanMessage(
                    messageCode = MiscMessageCode.ERROR_PROJECT_DATA_REPEAT_MIGRATE,
                    params = arrayOf(projectId)
                )
            )
        }
    }

    private fun deleteProjectRelData(dslContext: DSLContext, projectId: String) {
        processDataDeleteDao.deleteAuditResource(dslContext, projectId)
        processDataDeleteDao.deletePipelineSetting(dslContext, projectId)
        processDataDeleteDao.deletePipelineSettingVersion(dslContext, projectId)
        listOf(
            processDataDeleteDao::deletePipelineGroup,
            processDataDeleteDao::deletePipelineJobMutexGroup,
            processDataDeleteDao::deletePipelineLabel,
            processDataDeleteDao::deletePipelineView,
            processDataDeleteDao::deletePipelineViewUserLastView,
            processDataDeleteDao::deletePipelineViewUserSettings,
            processDataDeleteDao::deleteProjectPipelineCallback,
            processDataDeleteDao::deleteTemplate,
            processDataDeleteDao::deletePipelineViewTop,
            processDataDeleteDao::deletePipelineYamlSync,
            processDataDeleteDao::deletePipelineYamlVersionFailure,
            processDataDeleteDao::deletePipelineYamlBranchFile,
            processDataDeleteDao::deletePipelineYamlView,
            processDataDeleteDao::deletePipelineYamlConfig,
            processDataDeleteDao::deletePipelineTriggerEvent,
            processDataDeleteDao::deleteProjectPipelineCallbackHistory
        ).forEach { it(dslContext, projectId) }
        logger.info("project[$projectId] deleteProjectDirectlyRelData success!")
    }
}
