package com.tencent.devops.process.pojo.pipeline.enums

/**
 * yaml文件操作类型
 */
enum class YamlFileActionType {
    // 开启pac时同步
    SYNC,

    CREATE,

    // 更新
    UPDATE,

    // 删除
    DELETE,

    // 重命名
    RENAME,

    // 触发
    TRIGGER,

    // 文件无变更且不需要触发,检查当前内容是否已生成版本,没有则自动修复
    CHECK,

    // 关闭操作
    CLOSE
}
