package com.tencent.devops.environment.pojo.envOperate

import io.swagger.v3.oas.annotations.media.Schema

@Schema(title = "启用/停用环境节点请求")
data class EnableNodeEnvData(
    @get:Schema(title = "原因；批量模式必填，最多 200 字", required = true)
    val reason: String,
    @get:Schema(
        title = "批量模式：节点 HashId 列表。与 nodeNames 任一非空即进入批量模式（仅构建环境），" +
            "会与路径/查询参数中的节点合并去重；不传则为原单节点模式",
        required = false
    )
    val nodeHashIds: List<String>? = null,
    @get:Schema(title = "批量模式：节点别名列表（OpenAPI 场景使用），与 nodeHashIds 合并处理", required = false)
    val nodeNames: List<String>? = null
) {
    companion object {
        const val MAX_REASON_LENGTH = 200
        const val MAX_NODE_COUNT = 1000
    }
}
