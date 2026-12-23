/*
 * Tencent is pleased to support the open source community by making BK-CI 蓝鲸持续集成平台 available.
 *
 * Copyright (C) 2019 Tencent.  All rights reserved.
 *
 * BK-CI 蓝鲸持续集成平台 is licensed under the MIT license.
 */

package com.tencent.devops.log.resources

import com.tencent.devops.common.api.pojo.Result
import com.tencent.devops.common.log.pojo.QueryLogPanel
import com.tencent.devops.common.log.pojo.QueryLogPanelIssues
import com.tencent.devops.common.log.pojo.QueryLogPanelSearch
import com.tencent.devops.common.web.RestResource
import com.tencent.devops.log.api.UserLogPanelResource
import com.tencent.devops.log.service.LogPanelQueryService
import jakarta.ws.rs.core.Response

@RestResource
class UserLogPanelResourceImpl(
    private val logPanelQueryService: LogPanelQueryService
) : UserLogPanelResource {

    override fun getLatestPage(
        userId: String,
        projectId: String,
        pipelineId: String,
        buildId: String,
        tag: String?,
        subTag: String?,
        jobId: String?,
        executeCount: Int?,
        levels: String?,
        pageSize: Int?,
        archiveFlag: Boolean?
    ): Result<QueryLogPanel> = logPanelQueryService.latest(
        userId = userId,
        projectId = projectId,
        pipelineId = pipelineId,
        buildId = buildId,
        tag = tag,
        subTag = subTag,
        jobId = jobId,
        executeCount = executeCount,
        levels = levels,
        pageSize = pageSize,
        archiveFlag = archiveFlag
    )

    override fun getBeforePage(
        userId: String,
        projectId: String,
        pipelineId: String,
        buildId: String,
        endLineNo: Long,
        tag: String?,
        subTag: String?,
        jobId: String?,
        executeCount: Int?,
        levels: String?,
        pageSize: Int?,
        archiveFlag: Boolean?
    ): Result<QueryLogPanel> = logPanelQueryService.before(
        userId = userId,
        projectId = projectId,
        pipelineId = pipelineId,
        buildId = buildId,
        endLineNo = endLineNo,
        tag = tag,
        subTag = subTag,
        jobId = jobId,
        executeCount = executeCount,
        levels = levels,
        pageSize = pageSize,
        archiveFlag = archiveFlag
    )

    override fun getAfterPage(
        userId: String,
        projectId: String,
        pipelineId: String,
        buildId: String,
        startLineNo: Long,
        tag: String?,
        subTag: String?,
        jobId: String?,
        executeCount: Int?,
        levels: String?,
        pageSize: Int?,
        archiveFlag: Boolean?,
        sinceTimestamp: Long?,
        lookbackMs: Long?
    ): Result<QueryLogPanel> = logPanelQueryService.after(
        userId = userId,
        projectId = projectId,
        pipelineId = pipelineId,
        buildId = buildId,
        startLineNo = startLineNo,
        tag = tag,
        subTag = subTag,
        jobId = jobId,
        executeCount = executeCount,
        levels = levels,
        pageSize = pageSize,
        archiveFlag = archiveFlag,
        sinceTimestamp = sinceTimestamp,
        lookbackMs = lookbackMs
    )

    override fun getMiddlePage(
        userId: String,
        projectId: String,
        pipelineId: String,
        buildId: String,
        lineNo: Long?,
        before: Int?,
        after: Int?,
        startLineNo: Long?,
        endLineNo: Long?,
        tag: String?,
        subTag: String?,
        jobId: String?,
        executeCount: Int?,
        levels: String?,
        archiveFlag: Boolean?
    ): Result<QueryLogPanel> = logPanelQueryService.middle(
        userId = userId,
        projectId = projectId,
        pipelineId = pipelineId,
        buildId = buildId,
        lineNo = lineNo,
        before = before,
        after = after,
        startLineNo = startLineNo,
        endLineNo = endLineNo,
        tag = tag,
        subTag = subTag,
        jobId = jobId,
        executeCount = executeCount,
        levels = levels,
        archiveFlag = archiveFlag
    )

    override fun getIssues(
        userId: String,
        projectId: String,
        pipelineId: String,
        buildId: String,
        tag: String?,
        subTag: String?,
        jobId: String?,
        executeCount: Int?,
        levels: String?,
        limit: Int?,
        archiveFlag: Boolean?
    ): Result<QueryLogPanelIssues> = logPanelQueryService.issues(
        userId = userId,
        projectId = projectId,
        pipelineId = pipelineId,
        buildId = buildId,
        tag = tag,
        subTag = subTag,
        jobId = jobId,
        executeCount = executeCount,
        levels = levels,
        limit = limit,
        archiveFlag = archiveFlag
    )

    override fun searchLogs(
        userId: String,
        projectId: String,
        pipelineId: String,
        buildId: String,
        keyword: String,
        ignoreCase: Boolean?,
        regex: Boolean?,
        cursorLineNo: Long?,
        maxMatches: Int?,
        tag: String?,
        subTag: String?,
        jobId: String?,
        executeCount: Int?,
        levels: String?,
        archiveFlag: Boolean?
    ): Result<QueryLogPanelSearch> = logPanelQueryService.search(
        userId = userId,
        projectId = projectId,
        pipelineId = pipelineId,
        buildId = buildId,
        keyword = keyword,
        ignoreCase = ignoreCase ?: true,
        regex = regex ?: false,
        cursorLineNo = cursorLineNo,
        maxMatches = maxMatches,
        tag = tag,
        subTag = subTag,
        jobId = jobId,
        executeCount = executeCount,
        levels = levels,
        archiveFlag = archiveFlag
    )

    override fun streamLogs(
        userId: String,
        acceptEncoding: String?,
        projectId: String,
        pipelineId: String,
        buildId: String,
        tag: String?,
        subTag: String?,
        jobId: String?,
        executeCount: Int?,
        levels: String?,
        maxLines: Long?,
        archiveFlag: Boolean?
    ): Response = logPanelQueryService.stream(
        userId = userId,
        acceptEncoding = acceptEncoding,
        projectId = projectId,
        pipelineId = pipelineId,
        buildId = buildId,
        tag = tag,
        subTag = subTag,
        jobId = jobId,
        executeCount = executeCount,
        levels = levels,
        maxLines = maxLines,
        archiveFlag = archiveFlag
    )
}
