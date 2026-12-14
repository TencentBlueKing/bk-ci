package com.tencent.devops.auth.pojo.vo

import io.swagger.v3.oas.annotations.media.Schema

@Schema(title = "项目创建审批回调重放结果")
data class ItsmCreateCallbackReplayVO(
    @get:Schema(title = "项目英文名", required = true)
    val projectCode: String,
    @get:Schema(title = "ITSM 审批单号", required = true)
    val sn: String,
    @get:Schema(title = "是否已实际执行（false 表示仅预演）", required = true)
    val executed: Boolean,
    @get:Schema(title = "执行前检测到的分级管理员 ID", required = false)
    val existingGradeManagerId: Int? = null,
    @get:Schema(title = "执行前本地是否存在项目资源绑定", required = true)
    val hasLocalResourceBinding: Boolean,
    @get:Schema(title = "是否清理了脏数据", required = true)
    val cleanedDirtyData: Boolean,
    @get:Schema(title = "最终生效的分级管理员 ID", required = false)
    val finalGradeManagerId: Int? = null
)
