package com.tencent.devops.process.constant

/**
 * PAC：YAML 转换、代码库交互
 *
 * 本领域号段：2150400~2150499，用完后按 ProcessMessageCode 中的号段表追加
 * 2101xxx 为从 ProcessMessageCode 迁移过来的历史错误码，值保持不变
 * 错误码按值升序在前，文案 key 在后
 * 对应文案：support-files/i18n/process/pac/message_xx.properties
 */
object PacMessageCode {
    const val ERROR_PIPELINE_YAML_FILENAME = "2101188" // 流水线YAML文件后缀{0}不正确
    const val YAML_VIEW_CANNOT_DELETE = "2101206" // 由开启 PAC 模式自动创建，不支持手动修改和删除
    const val YAML_VIEW_CANNOT_UPDATE = "2101207" // 由开启 PAC 模式自动创建，不支持手动添加/移除流水线
    const val YAML_VIEW_CANNOT_BULK_REMOVE = "2101208" // 由开启 PAC 模式自动创建，删除流水线请前往代码库操作
    const val ERROR_DELETE_YAML_PIPELINE_IN_DEFAULT_BRANCH = "2101210" // 已开启PAC模式,不能删除默认分支yaml关联的流水线
    const val ERROR_YAML_CONTENT_IS_EMPTY = "2101211" // yaml文件内容不能为空
    const val ERROR_YAML_FILE_NAME_FORMAT = "2101212" // yaml文件名格式错误,仅支持yaml、yml后缀和一级子目录
    const val ERROR_PIPELINE_BOUND_YAML = "2101213" // 流水线已绑定文件{0},不能修改
    const val ERROR_PIPELINE_BOUND_REPO = "2101214" // 流水线已绑定代码库{0},不能修改
    const val ERROR_YAML_BOUND_PIPELINE = "2101215" // 文件{0}已绑定流水线{1}
    const val ERROR_YAML_PUSH_NO_REPO_PERMISSION = "2101216" // 发布必须仓库developer以上权限
    const val ERROR_REPO_NO_INIT = "2101217" // 默认分支不存在,请先初始化代码库
    const val ERROR_YAML_PUSH_CREATE_BRANCH = "2101235" // 创建分支失败: {0}
    const val ERROR_YAML_PUSH_CREATE_BRANCH_NO_PERMISSION = "2101236" // 用户{0}没有代码库{1}的创建分支权限
    const val ERROR_YAML_PUSH_CREATE_FILE = "2101237" // 创建文件失败: {0}
    const val ERROR_YAML_PUSH_CREATE_FILE_NO_PERMISSION = "2101238" // 用户{0}没有工蜂仓库{1}的创建文件权限
    const val ERROR_YAML_PUSH_CREATE_MERGE_REQUEST = "2101239" // 创建mr失败: {0}
    const val ERROR_YAML_PUSH_CREATE_MERGE_REQUEST_NO_PERMISSION = "2101240" // 用户{0}没有工蜂仓库{1}的创建mr权限
    const val ERROR_REPO_HASH_ID_IS_NOT_EMPTY = "2101267" // 代码库信息不能为空
    const val ERROR_PAC_DEFAULT_BRANCH_FILE_DELETED = "2101269" // 默认分支yaml文件已删除
    const val ERROR_NOT_SUPPORT_REPOSITORY_TYPE_ENABLE_PAC = "2101270" // 仅支持git类型代码库开启PAC
    const val ERROR_NOT_REPOSITORY_PUSH_PERMISSION = "2101271" // 用户 [{0}] 没有仓库 [{1}] PUSH权限
    const val ERROR_USER_NO_PUSH_PERMISSION = "2101280" // 用户[{0}]没有仓库[{1}]的推送权限, 请联系仓库管理员添加权限
    const val ERROR_DELETE_YAML_TEMPLATE_IN_DEFAULT_BRANCH = "2101334" // 已开启PAC模式,不能删除默认分支yaml关联的模版

    // 历史原因导致当前约束流水线无法确定对应的模版版本,不能直接开启PAC,请到模版实例列表界面升级流水线,明确引用的模版版本后再开启PAC。
    const val ERROR_PIPELINE_LEGACY_INSTANCE_CANNOT_ENABLE_PAC = "2101343"

    // YAML文件[{0}]已绑定其他流水线[{1}]，不能重命名
    const val ERROR_PAC_YAML_FILE_BINDTO_OTHER_PIPELINE = "2101365"
    const val ERROR_PIPELINE_IS_NOT_PAC = "2101373" // [{0}]不是PAC流水线

    // 获取Fork仓库YAML失败：PR触发人[{0}]尚未完成OAUTH授权或没有仓库[{1}]读取权限
    const val ERROR_PAC_FORK_YAML_OAUTH = "2101375"

    // 分支版本[{0}]不存在, 目标分支不存在或流水线引用的Yaml文件[{1}]在分支[{0}]不存在或已被删除
    // 注意: 前端执行预览页(preview.vue)依赖该错误码值展示错误页, 不要修改
    const val ERROR_PIPELINE_REF_YAML_FILE_NOT_FOUND = "2101378"

    // 分支版本[{0}]不存在, 请检查分支版本是否被成功创建
    // 注意: 前端执行预览页(preview.vue)依赖该错误码值展示错误页, 不要修改
    const val ERROR_NOT_FOUND_PIPELINE_VERSION_EXISTS_BY_BRANCH = "2101379"

    // 分支[{0}]下的模版文件[{1}]在提交[{2}]生成模版版本失败：{3}
    const val ERROR_TEMPLATE_YAML_VERSION_GENERATE_FAILED = "2150400"

    // PAC配置文件解析失败
    const val ERROR_PAC_CONFIG_PARSE_FAILED = "2150401"

    // 无法为YAML提交人[{0}]开通流水线权限
    const val ERROR_YAML_SYNC_GRANT_PERMISSION_FAILED = "2150402"

    // 代码库授权人[{0}]无流水线编辑或创建权限
    const val ERROR_YAML_SYNC_AUTHORIZER_NO_PERMISSION = "2150403"

    // PAC配置文件[{0}]在提交[{1}]中不存在
    const val ERROR_PAC_CONFIG_FILE_NOT_FOUND = "2150404"

    // PAC配置已生效,流水线组名称刷新失败
    const val ERROR_PAC_CONFIG_VIEW_UPDATE_FAILED = "2150405"

    const val BK_MERGE_PIPELINE_YAML_CREATE_TITLE = "bkMergePipelineYamlCreateTitle" // 新增流水线发布mr标题
    const val BK_MERGE_PIPELINE_YAML_UPDATE_TITLE = "bkMergePipelineYamlUpdateTitle" // 修改流水线发布mr标题
    const val BK_MERGE_TEMPLATE_YAML_CREATE_TITLE = "bkMergeTemplateYamlCreateTitle" // 新增模版发布mr标题
    const val BK_MERGE_TEMPLATE_YAML_UPDATE_TITLE = "bkMergeTemplateYamlUpdateTitle" // 修改模版发布mr标题
    const val BK_MERGE_TEMPLATE_INSTANCE_YAML_TITLE = "bkMergeTemplateInstanceYamlTitle" // 模版实例化标题

    // [<a href={0}>{1}</a>]创建成功,版本:{2}
    const val BK_YAML_PIPELINE_CREATE_SUCCESS = "bkYamlPipelineCreateSuccess"

    // [<a href={0}>{1}</a>]更新成功,版本:{2}
    const val BK_YAML_PIPELINE_UPDATE_SUCCESS = "bkYamlPipelineUpdateSuccess"

    // [<a href={0}>{1}</a>|{2}]重命名成功,{3} → {4}
    const val BK_YAML_PIPELINE_RENAME_SUCCESS = "bkYamlPipelineRenameSuccess"

    // [<a href={0}>{1}</a>]删除版本成功,版本:{2}
    const val BK_YAML_PIPELINE_DELETE_VERSION_SUCCESS = "bkYamlPipelineDeleteVersionSuccess"

    // [{0}]删除成功,流水线ID:{1}
    const val BK_YAML_PIPELINE_DELETE_SUCCESS = "bkYamlPipelineDeleteSuccess"

    // 创建流水线失败
    const val BK_YAML_PIPELINE_CREATE_FAILED = "bkYamlPipelineCreateFailed"

    // [<a href={0}>{1}</a>]更新失败
    const val BK_YAML_PIPELINE_UPDATE_FAILED = "bkYamlPipelineUpdateFailed"

    // [<a href={0}>{1}</a>]重命名失败,{2} → {3}
    const val BK_YAML_PIPELINE_RENAME_FAILED = "bkYamlPipelineRenameFailed"

    // [<a href={0}>{1}</a>]更新失败
    const val BK_YAML_PIPELINE_DEPENDENCY_UPGRADE_FAILED = "bkYamlPipelineDependencyUpgradeFailed"

    // [<a href={0}>{1}</a>]删除版本失败,版本:{2}
    const val BK_YAML_PIPELINE_DELETE_VERSION_FAILED = "bkYamlPipelineDeleteVersionFailed"

    // [<a href={0}>{1}</a>]删除失败
    const val BK_YAML_PIPELINE_DELETE_FAILED = "bkYamlPipelineDeleteFailed"

    // [<a href={0}>{1}</a>]实例化状态更新失败
    const val BK_YAML_PIPELINE_CLOSE_FAILED = "bkYamlPipelineCloseFailed"

    // MR [<a href={0}>{1}</a>]已关闭，变更未发布到默认分支
    const val BK_YAML_INSTANCE_PULL_REQUEST_CLOSED = "bkYamlInstancePullRequestClosed"

    // 流水线[<a href={0}>{1}</a>|{2}]已补写此前未能写入的版本
    const val BK_YAML_PIPELINE_RETRY_SUCCESS = "bkYamlPipelineRetrySuccess"

    // PAC配置文件[{0}]创建成功
    const val BK_PAC_CONFIG_CREATE_SUCCESS = "bkPacConfigCreateSuccess"

    // PAC配置文件[{0}]更新成功
    const val BK_PAC_CONFIG_UPDATE_SUCCESS = "bkPacConfigUpdateSuccess"

    // PAC配置文件[{0}]已删除,恢复默认配置
    const val BK_PAC_CONFIG_DELETE_SUCCESS = "bkPacConfigDeleteSuccess"

    // PAC配置文件[{0}]创建失败
    const val BK_PAC_CONFIG_CREATE_FAILED = "bkPacConfigCreateFailed"

    // PAC配置文件[{0}]更新失败
    const val BK_PAC_CONFIG_UPDATE_FAILED = "bkPacConfigUpdateFailed"

    // PAC配置文件[{0}]删除失败
    const val BK_PAC_CONFIG_DELETE_FAILED = "bkPacConfigDeleteFailed"
}
