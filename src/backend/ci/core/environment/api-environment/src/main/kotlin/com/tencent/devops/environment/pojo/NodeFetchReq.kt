package com.tencent.devops.environment.pojo

import io.swagger.v3.oas.annotations.media.Schema

// 节点列表查询信息
@Schema(title = "节点列表查询信息")
data class NodeFetchReq(
    @get:Schema(title = "查询标签列表")
    val tags: List<NodeTagFetchReq>?,
    @get:Schema(title = "大IP查询 （空格、中英文逗号/分号、换行、| 分隔）时，支持解析出 IP 列表")
    val ipListSearch: String? = null,
    @get:Schema(
        title = "构建并发上限：整数只命中明确配置的值（0 为不限）；DEFAULT 只命中未配置（按默认 4 执行）的节点"
    )
    val parallelTaskCount: String? = null,
    @get:Schema(
        title = "Docker 构建并发上限：整数只命中明确配置的值（0 为不限）；DEFAULT 只命中未配置（按默认 4 执行）的节点"
    )
    val dockerParallelTaskCount: String? = null,
    @get:Schema(title = "构建并发当前占用，精确匹配；只命中状态正常且能取到心跳的节点")
    val busyTaskSize: Int? = null,
    @get:Schema(title = "Docker 构建并发当前占用，精确匹配；只命中状态正常且能取到心跳的节点")
    val dockerBusyTaskSize: Int? = null,
    @get:Schema(title = "CPU 核数，精确匹配")
    val ncpus: Int? = null,
    @get:Schema(title = "内存，按展示的数字精确匹配，单位不参与。如 16 命中 16.0 GB，不命中 16.5 GB")
    val memTotal: String? = null
) {
    companion object {
        /** 并发上限搜索项：未配置 */
        const val PARALLEL_TASK_COUNT_DEFAULT = "DEFAULT"
    }
}
