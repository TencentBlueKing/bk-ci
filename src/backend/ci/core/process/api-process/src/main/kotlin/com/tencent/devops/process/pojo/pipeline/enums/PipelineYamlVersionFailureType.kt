package com.tencent.devops.process.pojo.pipeline.enums

/**
 * yaml资源版本失败类型
 *
 * @param retryable 文件内容不变时,再次触发是否重新生成版本
 */
enum class PipelineYamlVersionFailureType(val retryable: Boolean) {
    // yaml格式或内容不合法,必须修改yaml
    YAML_INVALID(false),

    // 流水线或模版创建、更新失败,如插件不存在、构建机不存在、无权限、远程调用失败等
    RESOURCE_DEPLOY_FAILED(true);

    companion object {
        fun parse(name: String?): PipelineYamlVersionFailureType {
            return entries.find { it.name == name } ?: RESOURCE_DEPLOY_FAILED
        }
    }
}
