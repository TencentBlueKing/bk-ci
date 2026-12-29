/*
 * Tencent is pleased to support the open source community by making BK-CI 蓝鲸持续集成平台 available.
 *
 * Copyright (C) 2019 Tencent.  All rights reserved.
 *
 * BK-CI 蓝鲸持续集成平台 is licensed under the MIT license.
 */

package com.tencent.devops.log.api

import com.tencent.devops.common.api.auth.AUTH_HEADER_USER_ID
import com.tencent.devops.common.api.auth.AUTH_HEADER_USER_ID_DEFAULT_VALUE
import com.tencent.devops.common.api.pojo.Result
import com.tencent.devops.common.log.pojo.QueryLogPanel
import com.tencent.devops.common.log.pojo.QueryLogPanelIssues
import com.tencent.devops.common.log.pojo.QueryLogPanelSearch
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.ws.rs.Consumes
import jakarta.ws.rs.GET
import jakarta.ws.rs.HeaderParam
import jakarta.ws.rs.Path
import jakarta.ws.rs.PathParam
import jakarta.ws.rs.Produces
import jakarta.ws.rs.QueryParam
import jakarta.ws.rs.core.MediaType
import jakarta.ws.rs.core.Response

/**
 * 执行详情日志 Tab 专用读接口。路径与 /user/logs 隔离，不改存量 init/after/download。
 */
@Tag(name = "USER_LOG_PANEL", description = "用户-日志面板")
@Path("/user/log/panels")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
interface UserLogPanelResource {

    @Operation(summary = "打开日志 Tab：默认落在最新一页")
    @GET
    @Path("/{projectId}/{pipelineId}/{buildId}/latest")
    fun getLatestPage(
        @Parameter(description = "用户ID", required = true, example = AUTH_HEADER_USER_ID_DEFAULT_VALUE)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @PathParam("projectId") projectId: String,
        @PathParam("pipelineId") pipelineId: String,
        @PathParam("buildId") buildId: String,
        @Parameter(description = "插件 elementId") @QueryParam("tag") tag: String?,
        @Parameter(description = "插件内 subTag") @QueryParam("subTag") subTag: String?,
        @Parameter(description = "容器 hash，现网 User API 的 jobId") @QueryParam("jobId") jobId: String?,
        @Parameter(description = "执行次数") @QueryParam("executeCount") executeCount: Int?,
        @Parameter(description = "级别，逗号分隔，默认 INFO,WARN,ERROR") @QueryParam("levels") levels: String?,
        @Parameter(description = "每页行数，默认 1000，最大 1000") @QueryParam("pageSize") pageSize: Int?,
        @Parameter(description = "是否查询归档数据") @QueryParam("archiveFlag") archiveFlag: Boolean? = false
    ): Result<QueryLogPanel>

    @Operation(summary = "向上滚动：加载比 endLineNo 更早的一页")
    @GET
    @Path("/{projectId}/{pipelineId}/{buildId}/before")
    fun getBeforePage(
        @Parameter(description = "用户ID", required = true, example = AUTH_HEADER_USER_ID_DEFAULT_VALUE)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @PathParam("projectId") projectId: String,
        @PathParam("pipelineId") pipelineId: String,
        @PathParam("buildId") buildId: String,
        @Parameter(description = "当前页首行号（不含）", required = true) @QueryParam("endLineNo") endLineNo: Long,
        @QueryParam("tag") tag: String?,
        @QueryParam("subTag") subTag: String?,
        @QueryParam("jobId") jobId: String?,
        @QueryParam("executeCount") executeCount: Int?,
        @QueryParam("levels") levels: String?,
        @QueryParam("pageSize") pageSize: Int?,
        @QueryParam("archiveFlag") archiveFlag: Boolean? = false
    ): Result<QueryLogPanel>

    @Operation(summary = "停留底部时跟随：加载比 startLineNo 更新的日志；运行中需带 sinceTimestamp，服务端会按时间窗回填 ES 尚未及时可见的行")
    @GET
    @Path("/{projectId}/{pipelineId}/{buildId}/after")
    fun getAfterPage(
        @Parameter(description = "用户ID", required = true, example = AUTH_HEADER_USER_ID_DEFAULT_VALUE)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @PathParam("projectId") projectId: String,
        @PathParam("pipelineId") pipelineId: String,
        @PathParam("buildId") buildId: String,
        @Parameter(description = "当前已展示的最大存储行号（不含）", required = true) @QueryParam("startLineNo") startLineNo: Long,
        @QueryParam("tag") tag: String?,
        @QueryParam("subTag") subTag: String?,
        @QueryParam("jobId") jobId: String?,
        @QueryParam("executeCount") executeCount: Int?,
        @QueryParam("levels") levels: String?,
        @QueryParam("pageSize") pageSize: Int?,
        @QueryParam("archiveFlag") archiveFlag: Boolean? = false,
        @Parameter(description = "当前末行 timestamp，运行中必传；用于回填 ES 延迟可见的更早 lineNo")
        @QueryParam("sinceTimestamp")
        sinceTimestamp: Long? = null,
        @Parameter(description = "回看窗口毫秒，默认 15000，最大 60000")
        @QueryParam("lookbackMs")
        lookbackMs: Long? = null
    ): Result<QueryLogPanel>

    @Operation(summary = "任意行号上下文定位 / 区间加载：复用 middle 语义支持搜索命中或报错刻度一键瞬移")
    @GET
    @Path("/{projectId}/{pipelineId}/{buildId}/middle")
    fun getMiddlePage(
        @Parameter(description = "用户ID", required = true, example = AUTH_HEADER_USER_ID_DEFAULT_VALUE)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @PathParam("projectId") projectId: String,
        @PathParam("pipelineId") pipelineId: String,
        @PathParam("buildId") buildId: String,
        @Parameter(description = "目标锚点行号；传入时返回前后上下文窗口") @QueryParam("lineNo") lineNo: Long?,
        @Parameter(description = "锚点之前加载行数，默认 500") @QueryParam("before") before: Int?,
        @Parameter(description = "锚点之后加载行数，默认 500") @QueryParam("after") after: Int?,
        @Parameter(description = "区间起始行号（未传 lineNo 时生效）") @QueryParam("startLineNo") startLineNo: Long?,
        @Parameter(description = "区间结束行号（未传 lineNo 时生效）") @QueryParam("endLineNo") endLineNo: Long?,
        @QueryParam("tag") tag: String?,
        @QueryParam("subTag") subTag: String?,
        @QueryParam("jobId") jobId: String?,
        @QueryParam("executeCount") executeCount: Int?,
        @QueryParam("levels") levels: String?,
        @QueryParam("archiveFlag") archiveFlag: Boolean? = false
    ): Result<QueryLogPanel>

    @Operation(summary = "全局关键行（ERROR/WARN）行号分布与摘要，支撑报错导航轨道")
    @GET
    @Path("/{projectId}/{pipelineId}/{buildId}/issues")
    fun getIssues(
        @Parameter(description = "用户ID", required = true, example = AUTH_HEADER_USER_ID_DEFAULT_VALUE)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @PathParam("projectId") projectId: String,
        @PathParam("pipelineId") pipelineId: String,
        @PathParam("buildId") buildId: String,
        @QueryParam("tag") tag: String?,
        @QueryParam("subTag") subTag: String?,
        @QueryParam("jobId") jobId: String?,
        @QueryParam("executeCount") executeCount: Int?,
        @Parameter(description = "关键行级别，默认 ERROR,WARN") @QueryParam("levels") levels: String?,
        @Parameter(description = "最大返回条数，默认 500，上限 2000") @QueryParam("limit") limit: Int?,
        @QueryParam("archiveFlag") archiveFlag: Boolean? = false
    ): Result<QueryLogPanelIssues>

    @Operation(summary = "关键字流式切片检索：基于 search_after 限流扫描，支持游标续扫")
    @GET
    @Path("/{projectId}/{pipelineId}/{buildId}/search")
    fun searchLogs(
        @Parameter(description = "用户ID", required = true, example = AUTH_HEADER_USER_ID_DEFAULT_VALUE)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @PathParam("projectId") projectId: String,
        @PathParam("pipelineId") pipelineId: String,
        @PathParam("buildId") buildId: String,
        @Parameter(description = "检索关键词", required = true) @QueryParam("keyword") keyword: String,
        @Parameter(description = "是否忽略大小写，默认 true") @QueryParam("ignoreCase") ignoreCase: Boolean? = true,
        @Parameter(description = "是否正则匹配，默认 false") @QueryParam("regex") regex: Boolean? = false,
        @Parameter(description = "续扫起始游标 lineNo（不含）") @QueryParam("cursorLineNo") cursorLineNo: Long?,
        @Parameter(description = "最大返回命中条数") @QueryParam("maxMatches") maxMatches: Int?,
        @QueryParam("tag") tag: String?,
        @QueryParam("subTag") subTag: String?,
        @QueryParam("jobId") jobId: String?,
        @QueryParam("executeCount") executeCount: Int?,
        @QueryParam("levels") levels: String?,
        @QueryParam("archiveFlag") archiveFlag: Boolean? = false
    ): Result<QueryLogPanelSearch>

    @Operation(summary = "中小日志紧凑文本流：支持 gzip 压缩，供前端 Web Worker 本地检索")
    @GET
    @Path("/{projectId}/{pipelineId}/{buildId}/stream")
    @Produces(MediaType.TEXT_PLAIN)
    fun streamLogs(
        @Parameter(description = "用户ID", required = true, example = AUTH_HEADER_USER_ID_DEFAULT_VALUE)
        @HeaderParam(AUTH_HEADER_USER_ID)
        userId: String,
        @HeaderParam("Accept-Encoding") acceptEncoding: String?,
        @PathParam("projectId") projectId: String,
        @PathParam("pipelineId") pipelineId: String,
        @PathParam("buildId") buildId: String,
        @QueryParam("tag") tag: String?,
        @QueryParam("subTag") subTag: String?,
        @QueryParam("jobId") jobId: String?,
        @QueryParam("executeCount") executeCount: Int?,
        @QueryParam("levels") levels: String?,
        @Parameter(description = "最大导出行数，受服务端上限保护") @QueryParam("maxLines") maxLines: Long?,
        @QueryParam("archiveFlag") archiveFlag: Boolean? = false
    ): Response
}
