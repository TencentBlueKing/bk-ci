package com.tencent.devops.environment.pojo.envOperate

import io.swagger.v3.oas.annotations.media.Schema
import java.time.LocalDateTime

data class EnvOperateLog(
    val id: Long,
    val projectId: String,
    val envId: Long,
    val operateOrigin: EnvOperateOrigin,
    val operateName: EnvOperateName,
    val operateContent: EnvOperateContent?,
    val operator: String,
    val createTime: LocalDateTime,
    @get:Schema(
        title = "完整操作内容（已按当前语言渲染），如：启用了节点 xxx，原因：yyy；" +
            "老数据或无对应文案时为空，前端回退为 operateName + operateContent 拼接展示"
    )
    val operateMessage: String? = null
)
