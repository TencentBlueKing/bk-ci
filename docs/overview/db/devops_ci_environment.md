# 数据库设计文档

**数据库名：** devops_ci_environment

**文档版本：** 1.0.30

**文档描述：** devops_ci_environment的数据库文档
| 表名                  | 说明       |
| :---: | :---: |
| T_AGENT_BATCH_INSTALL_TOKEN |  |
| T_AGENT_FAILURE_NOTIFY_USER |  |
| T_AGENT_INSTALL_SESSION | 第三方构建机安装会话表 |
| T_AGENT_INSTALL_SESSION_NODE | 第三方构建机安装会话节点结果表 |
| T_AGENT_INSTALL_SESSION_TAG | 第三方构建机安装会话标签快照表 |
| T_AGENT_PIPELINE_REF |  |
| T_AGENT_RESOURCE_SNAPSHOT | Agent最新调度监控，不保存历史 |
| T_AGENT_SHARE_PROJECT |  |
| T_ENV | 环境信息表 |
| T_ENVIRONMENT_AGENT_PIPELINE |  |
| T_ENVIRONMENT_SLAVE_GATEWAY |  |
| T_ENVIRONMENT_THIRDPARTY_AGENT | 第三方构建机agent信息表 |
| T_ENVIRONMENT_THIRDPARTY_AGENT_ACTION |  |
| T_ENVIRONMENT_THIRDPARTY_AGENT_OFFLINE_PERIOD | Agent离线时段统计表 |
| T_ENVIRONMENT_THIRDPARTY_ENABLE_PROJECTS |  |
| T_ENV_DISPATCH_STRATEGY | 环境调度策略表 |
| T_ENV_DOCKER_CONFIG | 按需创建的环境容器默认上限 |
| T_ENV_NODE | 环境-节点映射表 |
| T_ENV_OPERATE_LOG | 环境操作记录表 |
| T_ENV_SHARE_PROJECT |  |
| T_ENV_TAG | 环境-标签映射表 |
| T_ENV_TAG_NODE_ENABLE | 动态环境-节点开关映射表 |
| T_NODE | 节点信息表 |
| T_NODE_DOCKER_CONFIG | 按需创建的节点容器配置 |
| T_NODE_SPEC | 节点静态硬件规格与并发占用扩展表 |
| T_NODE_TAGS |  |
| T_NODE_TAG_INTERNAL_KEY | 内部标签，ID需要是负数和用户标签区分 |
| T_NODE_TAG_INTERNAL_VALUES | 内部标签，ID需要是负数和用户标签区分 |
| T_NODE_TAG_KEY |  |
| T_NODE_TAG_VALUES |  |
| T_PROJECT_CONFIG |  |

**表名：** <a>T_AGENT_BATCH_INSTALL_TOKEN</a>

**说明：** 

**数据列：**

| 序号 | 名称 | 数据类型 |  长度  | 小数位 | 允许空值 | 主键 | 默认值 | 说明 |
| :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: |
|  1   | PROJECT_ID |   varchar   | 64 |   0    |    N     |  Y   |       | 项目ID  |
|  2   | USER_ID |   varchar   | 64 |   0    |    N     |  Y   |       | token用户  |
|  3   | TOKEN |   varchar   | 64 |   0    |    N     |  N   |       | Base64编码后TOKEN  |
|  4   | CREATED_TIME |   datetime   | 19 |   0    |    N     |  N   |       | 创建时间  |
|  5   | EXPIRED_TIME |   datetime   | 19 |   0    |    N     |  N   |       | 过期时间  |

**表名：** <a>T_AGENT_FAILURE_NOTIFY_USER</a>

**说明：** 

**数据列：**

| 序号 | 名称 | 数据类型 |  长度  | 小数位 | 允许空值 | 主键 | 默认值 | 说明 |
| :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: |
|  1   | ID |   bigint   | 20 |   0    |    N     |  Y   |       | 主键ID  |
|  2   | USER_ID |   varchar   | 32 |   0    |    Y     |  N   |       | 用户ID  |
|  3   | NOTIFY_TYPES |   varchar   | 32 |   0    |    Y     |  N   |       | 通知类型  |

**表名：** <a>T_AGENT_INSTALL_SESSION</a>

**说明：** 第三方构建机安装会话表

**数据列：**

| 序号 | 名称 | 数据类型 |  长度  | 小数位 | 允许空值 | 主键 | 默认值 | 说明 |
| :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: |
|  1   | ID |   varchar   | 64 |   0    |    N     |  Y   |       | 安装会话ID  |
|  2   | PROJECT_ID |   varchar   | 64 |   0    |    N     |  N   |       | 项目ID  |
|  3   | MODE |   varchar   | 16 |   0    |    N     |  N   |       | 会话模式：FIRST_IMPORT/REINSTALL  |
|  4   | CREATED_BY |   varchar   | 64 |   0    |    N     |  N   |       | 创建人  |
|  5   | OS |   varchar   | 16 |   0    |    N     |  N   |       | 操作系统  |
|  6   | AGENT_CONFIG |   text   | 65535 |   0    |    N     |  N   |       | 构建机安装配置项Json  |
|  7   | TARGET_AGENT_ID |   bigint   | 20 |   0    |    Y     |  N   |       | 重装目标构建机ID  |
|  8   | TARGET_NODE_ID |   bigint   | 20 |   0    |    Y     |  N   |       | 重装目标节点ID  |
|  9   | CONFIG_FINGERPRINT |   varchar   | 64 |   0    |    N     |  N   |       | 安装配置指纹  |
|  10   | TOKEN_HASH |   varchar   | 64 |   0    |    N     |  N   |       | 会话令牌摘要  |
|  11   | TOKEN_CIPHER |   varchar   | 2048 |   0    |    N     |  N   |       | 加密后的会话令牌  |
|  12   | STATUS |   varchar   | 16 |   0    |    N     |  N   |       | 会话状态：ACTIVE/EXPIRED/REVOKED  |
|  13   | EXPIRED_TIME |   datetime   | 19 |   0    |    N     |  N   |       | 过期时间  |
|  14   | PREVIOUS_SESSION_ID |   varchar   | 64 |   0    |    Y     |  N   |       | 前序会话ID  |
|  15   | CREATED_TIME |   datetime   | 19 |   0    |    N     |  N   |       | 创建时间  |
|  16   | UPDATED_TIME |   datetime   | 19 |   0    |    N     |  N   |       | 更新时间  |

**表名：** <a>T_AGENT_INSTALL_SESSION_NODE</a>

**说明：** 第三方构建机安装会话节点结果表

**数据列：**

| 序号 | 名称 | 数据类型 |  长度  | 小数位 | 允许空值 | 主键 | 默认值 | 说明 |
| :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: |
|  1   | ID |   bigint   | 20 |   0    |    N     |  Y   |       | 主键ID  |
|  2   | SESSION_ID |   varchar   | 64 |   0    |    N     |  N   |       | 安装会话ID  |
|  3   | AGENT_ID |   bigint   | 20 |   0    |    N     |  N   |       | 构建机ID  |
|  4   | NODE_ID |   bigint   | 20 |   0    |    Y     |  N   |       | 节点ID  |
|  5   | STATUS |   varchar   | 16 |   0    |    N     |  N   |       | 节点安装状态  |
|  6   | HOSTNAME |   varchar   | 128 |   0    |    Y     |  N   |       | 主机名  |
|  7   | IP |   varchar   | 64 |   0    |    Y     |  N   |       | IP地址  |
|  8   | ERROR_MESSAGE |   text   | 65535 |   0    |    Y     |  N   |       | 失败原因  |
|  9   | STARTED_TIME |   datetime   | 19 |   0    |    Y     |  N   |       | 开始安装时间  |
|  10   | FINISHED_TIME |   datetime   | 19 |   0    |    Y     |  N   |       | 安装完成时间  |
|  11   | AGENT_VERSION |   varchar   | 128 |   0    |    Y     |  N   |       | 构建机版本  |
|  12   | CREATED_TIME |   datetime   | 19 |   0    |    N     |  N   |       | 创建时间  |
|  13   | UPDATED_TIME |   datetime   | 19 |   0    |    N     |  N   |       | 更新时间  |

**表名：** <a>T_AGENT_INSTALL_SESSION_TAG</a>

**说明：** 第三方构建机安装会话标签快照表

**数据列：**

| 序号 | 名称 | 数据类型 |  长度  | 小数位 | 允许空值 | 主键 | 默认值 | 说明 |
| :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: |
|  1   | SESSION_ID |   varchar   | 64 |   0    |    N     |  Y   |       | 安装会话ID  |
|  2   | TAG_KEY_ID |   bigint   | 20 |   0    |    N     |  Y   |       | 标签键ID  |
|  3   | TAG_VALUE_ID |   bigint   | 20 |   0    |    N     |  Y   |       | 标签值ID  |
|  4   | TAG_KEY_NAME |   varchar   | 64 |   0    |    N     |  N   |       | 标签键名称快照  |
|  5   | TAG_VALUE_NAME |   varchar   | 64 |   0    |    N     |  N   |       | 标签值名称快照  |

**表名：** <a>T_AGENT_PIPELINE_REF</a>

**说明：** 

**数据列：**

| 序号 | 名称 | 数据类型 |  长度  | 小数位 | 允许空值 | 主键 | 默认值 | 说明 |
| :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: |
|  1   | ID |   bigint   | 20 |   0    |    N     |  Y   |       | 主键ID  |
|  2   | NODE_ID |   bigint   | 20 |   0    |    N     |  N   |       | 节点ID  |
|  3   | AGENT_ID |   bigint   | 20 |   0    |    N     |  N   |       | 构建机ID  |
|  4   | PROJECT_ID |   varchar   | 64 |   0    |    N     |  N   |       | 项目ID  |
|  5   | PIPELINE_ID |   varchar   | 34 |   0    |    N     |  N   |       | 流水线ID  |
|  6   | PIEPLINE_NAME |   varchar   | 255 |   0    |    N     |  N   |       | 流水线名称  |
|  7   | VM_SEQ_ID |   varchar   | 34 |   0    |    Y     |  N   |       | 构建序列号  |
|  8   | JOB_ID |   varchar   | 34 |   0    |    Y     |  N   |       | JOBID  |
|  9   | JOB_NAME |   varchar   | 255 |   0    |    N     |  N   |       | JOBNAME  |
|  10   | LAST_BUILD_TIME |   datetime   | 19 |   0    |    Y     |  N   |       | 最近构建时间  |

**表名：** <a>T_AGENT_RESOURCE_SNAPSHOT</a>

**说明：** Agent最新调度监控，不保存历史

**数据列：**

| 序号 | 名称 | 数据类型 |  长度  | 小数位 | 允许空值 | 主键 | 默认值 | 说明 |
| :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: |
|  1   | AGENT_ID |   bigint   | 20 |   0    |    N     |  Y   |       | AgentID  |
|  2   | PROJECT_ID |   varchar   | 64 |   0    |    N     |  N   |       | Agent所属项目  |
|  3   | CPU_IDLE |   double   | 23 |   0    |    Y     |  N   |       | 整机CPU剩余百分比  |
|  4   | CPU_TIME |   bigint   | 20 |   0    |    Y     |  N   |       | CPU采样毫秒时间戳  |
|  5   | MEMORY_AVAILABLE |   double   | 23 |   0    |    Y     |  N   |       | 可用内存百分比，含可回收缓存  |
|  6   | MEMORY_TIME |   bigint   | 20 |   0    |    Y     |  N   |       | 内存采样毫秒时间戳  |
|  7   | DISK_FREE |   double   | 23 |   0    |    Y     |  N   |       | Agent工作目录所在盘剩余百分比  |
|  8   | DISK_TIME |   bigint   | 20 |   0    |    Y     |  N   |       | 磁盘采样毫秒时间戳  |
|  9   | UPDATED_TIME |   bigint   | 20 |   0    |    N     |  N   |   0    | 最后更新毫秒时间戳  |

**表名：** <a>T_AGENT_SHARE_PROJECT</a>

**说明：** 

**数据列：**

| 序号 | 名称 | 数据类型 |  长度  | 小数位 | 允许空值 | 主键 | 默认值 | 说明 |
| :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: |
|  1   | AGENT_ID |   bigint   | 20 |   0    |    N     |  Y   |       | AgentID  |
|  2   | MAIN_PROJECT_ID |   varchar   | 64 |   0    |    N     |  Y   |       | 主项目ID  |
|  3   | SHARED_PROJECT_ID |   varchar   | 64 |   0    |    N     |  Y   |       | 共享的目标项目ID  |
|  4   | CREATOR |   varchar   | 64 |   0    |    N     |  N   |       | 创建者  |
|  5   | CREATE_TIME |   timestamp   | 19 |   0    |    Y     |  N   |       | 创建时间  |
|  6   | UPDATE_TIME |   timestamp   | 19 |   0    |    Y     |  N   |       | 更新时间  |

**表名：** <a>T_ENV</a>

**说明：** 环境信息表

**数据列：**

| 序号 | 名称 | 数据类型 |  长度  | 小数位 | 允许空值 | 主键 | 默认值 | 说明 |
| :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: |
|  1   | ENV_ID |   bigint   | 20 |   0    |    N     |  Y   |       | 主键ID  |
|  2   | PROJECT_ID |   varchar   | 64 |   0    |    N     |  N   |       | 项目ID  |
|  3   | ENV_NAME |   varchar   | 128 |   0    |    N     |  N   |       | 环境名称  |
|  4   | ENV_DESC |   varchar   | 128 |   0    |    N     |  N   |       | 环境描述  |
|  5   | ENV_TYPE |   varchar   | 128 |   0    |    N     |  N   |       | 环境类型（开发环境{DEV}|测试环境{TEST}|构建环境{BUILD}）  |
|  6   | ENV_VARS |   text   | 65535 |   0    |    N     |  N   |       | 环境变量  |
|  7   | CREATED_USER |   varchar   | 64 |   0    |    N     |  N   |       | 创建人  |
|  8   | UPDATED_USER |   varchar   | 64 |   0    |    N     |  N   |       | 修改人  |
|  9   | CREATED_TIME |   timestamp   | 19 |   0    |    Y     |  N   |       | 创建时间  |
|  10   | UPDATED_TIME |   timestamp   | 19 |   0    |    Y     |  N   |       | 修改时间  |
|  11   | ENV_HASH_ID |   varchar   | 64 |   0    |    Y     |  N   |       | 环境哈希ID  |
|  12   | IS_DELETED |   bit   | 1 |   0    |    N     |  N   |       | 是否删除  |
|  13   | ENV_NODE_TYPE |   varchar   | 32 |   0    |    N     |  N   |   NODE    | 环境节点类型（节点静态环境{NODE}|标签动态环境{TAG}  |
|  14   | OS |   varchar   | 16 |   0    |    Y     |  N   |       | 环境节点系统类型  |
|  15   | NODE_SOURCE |   varchar   | 32 |   0    |    Y     |  N   |       | 创作流环境节点类型：IEG_IMATE数字分身/CLOUD_DESKTOP_NODE云桌面，为空表示存量环境不限制  |

**表名：** <a>T_ENVIRONMENT_AGENT_PIPELINE</a>

**说明：** 

**数据列：**

| 序号 | 名称 | 数据类型 |  长度  | 小数位 | 允许空值 | 主键 | 默认值 | 说明 |
| :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: |
|  1   | ID |   bigint   | 20 |   0    |    N     |  Y   |       | 主键ID  |
|  2   | AGENT_ID |   bigint   | 20 |   0    |    N     |  N   |       | 构建机ID  |
|  3   | PROJECT_ID |   varchar   | 32 |   0    |    N     |  N   |       | 项目ID  |
|  4   | USER_ID |   varchar   | 32 |   0    |    N     |  N   |       | 用户ID  |
|  5   | CREATED_TIME |   datetime   | 19 |   0    |    N     |  N   |       | 创建时间  |
|  6   | UPDATED_TIME |   datetime   | 19 |   0    |    N     |  N   |       | 更新时间  |
|  7   | STATUS |   int   | 10 |   0    |    N     |  N   |       | 状态  |
|  8   | PIPELINE |   varchar   | 1024 |   0    |    N     |  N   |       | PipelineType  |
|  9   | RESPONSE |   text   | 65535 |   0    |    Y     |  N   |       |   |

**表名：** <a>T_ENVIRONMENT_SLAVE_GATEWAY</a>

**说明：** 

**数据列：**

| 序号 | 名称 | 数据类型 |  长度  | 小数位 | 允许空值 | 主键 | 默认值 | 说明 |
| :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: |
|  1   | ID |   bigint   | 20 |   0    |    N     |  Y   |       | 主键ID  |
|  2   | NAME |   varchar   | 32 |   0    |    N     |  N   |       | 名称  |
|  3   | SHOW_NAME |   varchar   | 32 |   0    |    N     |  N   |       | 展示名称  |
|  4   | GATEWAY |   varchar   | 127 |   0    |    Y     |  N   |       | 网关地址  |
|  5   | FILE_GATEWAY |   varchar   | 127 |   0    |    Y     |  N   |       | 文件网关地址  |
|  6   | VISIBILITY |   bit   | 1 |   0    |    Y     |  N   |   b'0'    | 是否在界面可见  |

**表名：** <a>T_ENVIRONMENT_THIRDPARTY_AGENT</a>

**说明：** 第三方构建机agent信息表

**数据列：**

| 序号 | 名称 | 数据类型 |  长度  | 小数位 | 允许空值 | 主键 | 默认值 | 说明 |
| :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: |
|  1   | ID |   bigint   | 20 |   0    |    N     |  Y   |       | 主键ID  |
|  2   | NODE_ID |   bigint   | 20 |   0    |    Y     |  N   |       | 节点ID  |
|  3   | PROJECT_ID |   varchar   | 64 |   0    |    N     |  N   |       | 项目ID  |
|  4   | HOSTNAME |   varchar   | 128 |   0    |    Y     |  N   |       | 主机名称  |
|  5   | IP |   varchar   | 64 |   0    |    Y     |  N   |       | ip地址  |
|  6   | OS |   varchar   | 16 |   0    |    N     |  N   |       | 操作系统  |
|  7   | DETECT_OS |   varchar   | 128 |   0    |    Y     |  N   |       | 检测操作系统  |
|  8   | STATUS |   int   | 10 |   0    |    N     |  N   |       | 状态  |
|  9   | SECRET_KEY |   varchar   | 256 |   0    |    N     |  N   |       | 密钥  |
|  10   | CREATED_USER |   varchar   | 64 |   0    |    N     |  N   |       | 创建者  |
|  11   | CREATED_TIME |   datetime   | 19 |   0    |    N     |  N   |       | 创建时间  |
|  12   | START_REMOTE_IP |   varchar   | 64 |   0    |    Y     |  N   |       | 主机IP  |
|  13   | GATEWAY |   varchar   | 256 |   0    |    Y     |  N   |       | 目标服务网关  |
|  14   | VERSION |   varchar   | 128 |   0    |    Y     |  N   |       | 版本号  |
|  15   | MASTER_VERSION |   varchar   | 128 |   0    |    Y     |  N   |       | 主版本  |
|  16   | PARALLEL_TASK_COUNT |   int   | 10 |   0    |    Y     |  N   |       | 并行任务计数  |
|  17   | AGENT_INSTALL_PATH |   varchar   | 512 |   0    |    Y     |  N   |       | 构建机安装路径  |
|  18   | STARTED_USER |   varchar   | 64 |   0    |    Y     |  N   |       | 启动者  |
|  19   | AGENT_ENVS |   text   | 65535 |   0    |    Y     |  N   |       | 环境变量  |
|  20   | FILE_GATEWAY |   varchar   | 256 |   0    |    Y     |  N   |       | 文件网关路径  |
|  21   | AGENT_PROPS |   text   | 65535 |   0    |    Y     |  N   |       | agentconfig配置项Json  |
|  22   | DOCKER_PARALLEL_TASK_COUNT |   int   | 10 |   0    |    Y     |  N   |       | Docker构建机并行任务计数  |
|  23   | AGENT_TYPE |   varchar   | 36 |   0    |    Y     |  N   |   BUILD    | 第三方构建机类型  |
|  24   | CREATE_WORKSPACE_NAME |   varchar   | 128 |   0    |    Y     |  N   |       | 云桌面工作空间名称  |

**表名：** <a>T_ENVIRONMENT_THIRDPARTY_AGENT_ACTION</a>

**说明：** 

**数据列：**

| 序号 | 名称 | 数据类型 |  长度  | 小数位 | 允许空值 | 主键 | 默认值 | 说明 |
| :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: |
|  1   | ID |   bigint   | 20 |   0    |    N     |  Y   |       | 主键ID  |
|  2   | AGENT_ID |   bigint   | 20 |   0    |    N     |  N   |       | 构建机ID  |
|  3   | PROJECT_ID |   varchar   | 64 |   0    |    N     |  N   |       | 项目ID  |
|  4   | ACTION |   varchar   | 64 |   0    |    N     |  N   |       | 操作  |
|  5   | ACTION_TIME |   datetime   | 19 |   0    |    N     |  N   |       | 操作时间  |

**表名：** <a>T_ENVIRONMENT_THIRDPARTY_AGENT_OFFLINE_PERIOD</a>

**说明：** Agent离线时段统计表

**数据列：**

| 序号 | 名称 | 数据类型 |  长度  | 小数位 | 允许空值 | 主键 | 默认值 | 说明 |
| :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: |
|  1   | ID |   bigint   | 20 |   0    |    N     |  Y   |       | 主键ID  |
|  2   | AGENT_ID |   bigint   | 20 |   0    |    N     |  N   |       | 构建机ID  |
|  3   | PROJECT_ID |   varchar   | 64 |   0    |    N     |  N   |       | 项目ID  |
|  4   | OFFLINE_TIME |   datetime   | 19 |   0    |    N     |  N   |       | 下线时间  |
|  5   | ONLINE_TIME |   datetime   | 19 |   0    |    Y     |  N   |       | 上线时间（NULL表示还未上线）  |
|  6   | DURATION_SECONDS |   bigint   | 20 |   0    |    Y     |  N   |       | 离线时长（秒）  |
|  7   | CREATED_TIME |   datetime   | 19 |   0    |    N     |  N   |   CURRENT_TIMESTAMP    | 创建时间  |
|  8   | UPDATED_TIME |   datetime   | 19 |   0    |    N     |  N   |   CURRENT_TIMESTAMP    | 更新时间  |

**表名：** <a>T_ENVIRONMENT_THIRDPARTY_ENABLE_PROJECTS</a>

**说明：** 

**数据列：**

| 序号 | 名称 | 数据类型 |  长度  | 小数位 | 允许空值 | 主键 | 默认值 | 说明 |
| :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: |
|  1   | PROJECT_ID |   varchar   | 64 |   0    |    N     |  Y   |       | 项目ID  |
|  2   | ENALBE |   bit   | 1 |   0    |    Y     |  N   |       | 是否启用  |
|  3   | CREATED_TIME |   datetime   | 19 |   0    |    N     |  N   |       | 创建时间  |
|  4   | UPDATED_TIME |   datetime   | 19 |   0    |    N     |  N   |       | 更新时间  |

**表名：** <a>T_ENV_DISPATCH_STRATEGY</a>

**说明：** 环境调度策略表

**数据列：**

| 序号 | 名称 | 数据类型 |  长度  | 小数位 | 允许空值 | 主键 | 默认值 | 说明 |
| :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: |
|  1   | ID |   bigint   | 20 |   0    |    N     |  Y   |       | 主键ID  |
|  2   | PROJECT_ID |   varchar   | 64 |   0    |    N     |  N   |       | 项目ID  |
|  3   | ENV_ID |   bigint   | 20 |   0    |    N     |  N   |       | 环境ID  |
|  4   | STRATEGY_TYPE |   varchar   | 32 |   0    |    N     |  N   |       | 策略类型：DEFAULT-默认策略,CUSTOM-自定义策略  |
|  5   | DEFAULT_STRATEGY_CODE |   varchar   | 64 |   0    |    Y     |  N   |       | 默认策略标识，自定义策略为NULL  |
|  6   | STRATEGY_NAME |   varchar   | 128 |   0    |    Y     |  N   |       | 策略名称  |
|  7   | SCOPE |   varchar   | 32 |   0    |    N     |  N   |       | Agent范围：PRE_BUILD-最近使用,ALL-全部节点  |
|  8   | NODE_RULE |   varchar   | 32 |   0    |    Y     |  N   |       | 节点规则：IDLE-空闲节点,AVAILABLE-可用节点  |
|  9   | LABEL_SELECTOR |   text   | 65535 |   0    |    Y     |  N   |       | 标签选择器JSON  |
|  10   | RESOURCE_REMAINING |   text   | 65535 |   0    |    Y     |  N   |       | 资源剩余阈值JSON  |
|  11   | NODE_SELECT_STRATEGY |   varchar   | 32 |   0    |    N     |  N   |   DEFAULT    | 多节点满足条件时的挑选方式：DEFAULT-默认,RANDOM-随机  |
|  12   | ENABLED |   bit   | 1 |   0    |    N     |  N   |   b'1'    | 是否启用  |
|  13   | PRIORITY |   int   | 10 |   0    |    N     |  N   |   0    | 优先级，数字越小越优先  |
|  14   | CREATED_USER |   varchar   | 64 |   0    |    N     |  N   |       | 创建者  |
|  15   | UPDATED_USER |   varchar   | 64 |   0    |    N     |  N   |       | 修改者  |
|  16   | CREATED_TIME |   datetime   | 19 |   0    |    N     |  N   |   CURRENT_TIMESTAMP    | 创建时间  |
|  17   | UPDATED_TIME |   datetime   | 19 |   0    |    N     |  N   |   CURRENT_TIMESTAMP    | 更新时间  |

**表名：** <a>T_ENV_DOCKER_CONFIG</a>

**说明：** 按需创建的环境容器默认上限

**数据列：**

| 序号 | 名称 | 数据类型 |  长度  | 小数位 | 允许空值 | 主键 | 默认值 | 说明 |
| :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: |
|  1   | PROJECT_ID |   varchar   | 64 |   0    |    N     |  Y   |       | 项目ID  |
|  2   | RESOURCE_ID |   bigint   | 20 |   0    |    N     |  Y   |       | 环境ID  |
|  3   | CPUS |   varchar   | 64 |   0    |    Y     |  N   |       | 容器CPU上限，NULL为不限  |
|  4   | MEMORY |   varchar   | 64 |   0    |    Y     |  N   |       | 容器内存上限，如512m、4g，NULL为不限  |
|  5   | UPDATED_USER |   varchar   | 64 |   0    |    N     |  N   |       | 修改人  |
|  6   | UPDATED_TIME |   datetime   | 19 |   0    |    N     |  N   |       | 修改时间  |

**表名：** <a>T_ENV_NODE</a>

**说明：** 环境-节点映射表

**数据列：**

| 序号 | 名称 | 数据类型 |  长度  | 小数位 | 允许空值 | 主键 | 默认值 | 说明 |
| :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: |
|  1   | ENV_ID |   bigint   | 20 |   0    |    N     |  Y   |       | 环境ID  |
|  2   | NODE_ID |   bigint   | 20 |   0    |    N     |  Y   |       | 节点ID  |
|  3   | PROJECT_ID |   varchar   | 64 |   0    |    N     |  N   |       | 项目ID  |
|  4   | ENABLE_NODE |   bit   | 1 |   0    |    N     |  N   |   b'1'    | 是否启用节点  |

**表名：** <a>T_ENV_OPERATE_LOG</a>

**说明：** 环境操作记录表

**数据列：**

| 序号 | 名称 | 数据类型 |  长度  | 小数位 | 允许空值 | 主键 | 默认值 | 说明 |
| :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: |
|  1   | ID |   bigint   | 20 |   0    |    N     |  Y   |       | 主键ID  |
|  2   | PROJECT_ID |   varchar   | 64 |   0    |    N     |  N   |       | 项目ID  |
|  3   | ENV_ID |   bigint   | 20 |   0    |    N     |  N   |       | 环境ID  |
|  4   | OPERATE_ORIGIN |   varchar   | 32 |   0    |    N     |  N   |       | 操作来源  |
|  5   | OPERATE_NAME |   varchar   | 64 |   0    |    N     |  N   |       | 操作名称  |
|  6   | OPERATE_CONTENT |   json   | 1073741824 |   0    |    Y     |  N   |       | 操作内容  |
|  7   | CREATED_USER |   varchar   | 64 |   0    |    N     |  N   |       | 操作人  |
|  8   | CREATE_TIME |   datetime   | 19 |   0    |    N     |  N   |   CURRENT_TIMESTAMP    |   |

**表名：** <a>T_ENV_SHARE_PROJECT</a>

**说明：** 

**数据列：**

| 序号 | 名称 | 数据类型 |  长度  | 小数位 | 允许空值 | 主键 | 默认值 | 说明 |
| :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: |
|  1   | ENV_ID |   bigint   | 20 |   0    |    N     |  Y   |       | 环境ID  |
|  2   | ENV_NAME |   varchar   | 128 |   0    |    N     |  N   |       | 环境名称  |
|  3   | MAIN_PROJECT_ID |   varchar   | 64 |   0    |    N     |  Y   |       | 主项目ID  |
|  4   | SHARED_PROJECT_ID |   varchar   | 64 |   0    |    N     |  Y   |       | 共享的目标项目ID  |
|  5   | SHARED_PROJECT_NAME |   varchar   | 1024 |   0    |    Y     |  N   |       | 目标项目名称  |
|  6   | TYPE |   varchar   | 64 |   0    |    N     |  N   |       | 类型  |
|  7   | CREATOR |   varchar   | 64 |   0    |    N     |  N   |       | 创建者  |
|  8   | CREATE_TIME |   timestamp   | 19 |   0    |    Y     |  N   |       | 创建时间  |
|  9   | UPDATE_TIME |   timestamp   | 19 |   0    |    Y     |  N   |       | 更新时间  |

**表名：** <a>T_ENV_TAG</a>

**说明：** 环境-标签映射表

**数据列：**

| 序号 | 名称 | 数据类型 |  长度  | 小数位 | 允许空值 | 主键 | 默认值 | 说明 |
| :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: |
|  1   | PROJECT_ID |   varchar   | 64 |   0    |    N     |  Y   |       | 项目ID  |
|  2   | ENV_ID |   bigint   | 20 |   0    |    N     |  Y   |       | 环境ID  |
|  3   | TAG_KEY_ID |   bigint   | 20 |   0    |    N     |  N   |       | 标签名ID  |
|  4   | TAG_VALUE_ID |   bigint   | 20 |   0    |    N     |  Y   |       | 标签值ID  |

**表名：** <a>T_ENV_TAG_NODE_ENABLE</a>

**说明：** 动态环境-节点开关映射表

**数据列：**

| 序号 | 名称 | 数据类型 |  长度  | 小数位 | 允许空值 | 主键 | 默认值 | 说明 |
| :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: |
|  1   | ENV_ID |   bigint   | 20 |   0    |    N     |  Y   |       | 环境ID  |
|  2   | NODE_ID |   bigint   | 20 |   0    |    N     |  Y   |       | 节点ID  |
|  3   | PROJECT_ID |   varchar   | 64 |   0    |    N     |  N   |       | 项目ID  |
|  4   | ENABLE_NODE |   bit   | 1 |   0    |    N     |  N   |   b'1'    | 是否启用节点  |

**表名：** <a>T_NODE</a>

**说明：** 节点信息表

**数据列：**

| 序号 | 名称 | 数据类型 |  长度  | 小数位 | 允许空值 | 主键 | 默认值 | 说明 |
| :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: |
|  1   | NODE_ID |   bigint   | 20 |   0    |    N     |  Y   |       | 节点ID主键ID  |
|  2   | NODE_STRING_ID |   varchar   | 255 |   0    |    Y     |  N   |       | 节点ID字符串  |
|  3   | PROJECT_ID |   varchar   | 64 |   0    |    N     |  N   |       | 项目ID  |
|  4   | NODE_IP |   varchar   | 64 |   0    |    N     |  N   |       | 节点IP  |
|  5   | NODE_NAME |   varchar   | 64 |   0    |    N     |  N   |       | 节点名称  |
|  6   | NODE_STATUS |   varchar   | 64 |   0    |    N     |  N   |       | 节点状态  |
|  7   | NODE_TYPE |   varchar   | 64 |   0    |    N     |  N   |       | 节点类型  |
|  8   | NODE_CLUSTER_ID |   varchar   | 128 |   0    |    Y     |  N   |       | 集群ID  |
|  9   | NODE_NAMESPACE |   varchar   | 128 |   0    |    Y     |  N   |       | 节点命名空间  |
|  10   | CREATED_USER |   varchar   | 64 |   0    |    N     |  N   |       | 创建者  |
|  11   | CREATED_TIME |   timestamp   | 19 |   0    |    Y     |  N   |       | 创建时间  |
|  12   | EXPIRE_TIME |   timestamp   | 19 |   0    |    Y     |  N   |       | 过期时间  |
|  13   | OS_NAME |   varchar   | 128 |   0    |    Y     |  N   |       | 操作系统名称  |
|  14   | OPERATOR |   varchar   | 256 |   0    |    Y     |  N   |       | 操作者  |
|  15   | BAK_OPERATOR |   varchar   | 256 |   0    |    Y     |  N   |       | 备份责任人  |
|  16   | OPERATOR_STATUS |   tinyint   | 4 |   0    |    Y     |  N   |       | 操作人状态  |
|  17   | AGENT_STATUS |   bit   | 1 |   0    |    Y     |  N   |       | 构建机状态  |
|  18   | DISPLAY_NAME |   varchar   | 128 |   0    |    N     |  N   |       | 别名  |
|  19   | IMAGE |   varchar   | 512 |   0    |    Y     |  N   |       | 镜像  |
|  20   | TASK_ID |   bigint   | 20 |   0    |    Y     |  N   |       | 任务id  |
|  21   | LAST_MODIFY_TIME |   timestamp   | 19 |   0    |    Y     |  N   |       | 最近修改时间  |
|  22   | LAST_MODIFY_USER |   varchar   | 512 |   0    |    Y     |  N   |       | 最近修改者  |
|  23   | BIZ_ID |   bigint   | 20 |   0    |    Y     |  N   |       | 所属业务  |
|  24   | NODE_HASH_ID |   varchar   | 64 |   0    |    Y     |  N   |       | 节点哈希ID  |
|  25   | PIPELINE_REF_COUNT |   int   | 10 |   0    |    N     |  N   |   0    | 流水线Job引用数  |
|  26   | LAST_BUILD_TIME |   datetime   | 19 |   0    |    Y     |  N   |       | 最近构建时间  |
|  27   | LAST_BUILD_PIPELINE_ID |   varchar   | 64 |   0    |    Y     |  N   |       | 最近构建流水线ID  |
|  28   | HOST_ID |   bigint   | 20 |   0    |    Y     |  N   |       | CC的host_id  |
|  29   | CLOUD_AREA_ID |   bigint   | 20 |   0    |    Y     |  N   |       | 云区域id，公司内为0  |
|  30   | AGENT_VERSION |   varchar   | 64 |   0    |    Y     |  N   |       | agent版本  |
|  31   | OS_TYPE |   varchar   | 64 |   0    |    Y     |  N   |       | 从CC中查到的os类型  |
|  32   | SERVER_ID |   bigint   | 20 |   0    |    Y     |  N   |       | 服务器id  |
|  33   | SYSTEM_UPDATE_TIME |   timestamp   | 19 |   0    |    Y     |  N   |       | 系统任务更新数据时间  |
|  34   | SIZE |   varchar   | 32 |   0    |    Y     |  N   |       | 机型  |

**表名：** <a>T_NODE_DOCKER_CONFIG</a>

**说明：** 按需创建的节点容器配置

**数据列：**

| 序号 | 名称 | 数据类型 |  长度  | 小数位 | 允许空值 | 主键 | 默认值 | 说明 |
| :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: |
|  1   | PROJECT_ID |   varchar   | 64 |   0    |    N     |  Y   |       | 项目ID  |
|  2   | RESOURCE_ID |   bigint   | 20 |   0    |    N     |  Y   |       | 节点ID  |
|  3   | CPUS |   varchar   | 64 |   0    |    Y     |  N   |       | 容器CPU上限，NULL为不限  |
|  4   | MEMORY |   varchar   | 64 |   0    |    Y     |  N   |       | 容器内存上限，如512m、4g，NULL为不限  |
|  5   | CONTAINER_RUNTIME |   varchar   | 16 |   0    |    Y     |  N   |       | docker或podman，NULL为docker  |
|  6   | UPDATED_USER |   varchar   | 64 |   0    |    N     |  N   |       | 修改人  |
|  7   | UPDATED_TIME |   datetime   | 19 |   0    |    N     |  N   |       | 修改时间  |

**表名：** <a>T_NODE_SPEC</a>

**说明：** 节点静态硬件规格与并发占用扩展表

**数据列：**

| 序号 | 名称 | 数据类型 |  长度  | 小数位 | 允许空值 | 主键 | 默认值 | 说明 |
| :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: |
|  1   | PROJECT_ID |   varchar   | 64 |   0    |    N     |  Y   |       | 项目ID  |
|  2   | NODE_ID |   bigint   | 20 |   0    |    N     |  Y   |       | 节点ID（与T_NODE.NODE_ID严格1:1）  |
|  3   | AGENT_ID |   bigint   | 20 |   0    |    Y     |  N   |       | 最近上报该规格的AgentID  |
|  4   | NCPUS |   int   | 10 |   0    |    Y     |  N   |       | CPU核数  |
|  5   | MEM_TOTAL_BYTES |   bigint   | 20 |   0    |    Y     |  N   |       | 内存总量（字节，用于精确排序）  |
|  6   | MEM_TOTAL_NUM |   decimal   | 11 |   1    |    Y     |  N   |       | 内存展示数值（如16.0，单位不参与，用于精确搜索）  |
|  7   | MEM_TOTAL_DISPLAY |   varchar   | 32 |   0    |    Y     |  N   |       | 内存展示文案（如16.0GB）  |
|  8   | BUSY_TASK_SIZE |   int   | 10 |   0    |    Y     |  N   |       | 构建并发当前占用数（心跳同步）  |
|  9   | DOCKER_BUSY_TASK_SIZE |   int   | 10 |   0    |    Y     |  N   |       | Docker构建并发当前占用数（心跳同步）  |
|  10   | UPDATED_TIME |   datetime   | 19 |   0    |    N     |  N   |       | 最后更新时间  |

**表名：** <a>T_NODE_TAGS</a>

**说明：** 

**数据列：**

| 序号 | 名称 | 数据类型 |  长度  | 小数位 | 允许空值 | 主键 | 默认值 | 说明 |
| :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: |
|  1   | PROJECT_ID |   varchar   | 64 |   0    |    N     |  Y   |       | 项目ID  |
|  2   | NODE_ID |   bigint   | 20 |   0    |    N     |  Y   |       | 节点ID  |
|  3   | TAG_VALUE_ID |   bigint   | 20 |   0    |    N     |  Y   |       | 标签值ID  |
|  4   | TAG_KEY_ID |   bigint   | 20 |   0    |    N     |  N   |       | 标签名ID  |

**表名：** <a>T_NODE_TAG_INTERNAL_KEY</a>

**说明：** 内部标签，ID需要是负数和用户标签区分

**数据列：**

| 序号 | 名称 | 数据类型 |  长度  | 小数位 | 允许空值 | 主键 | 默认值 | 说明 |
| :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: |
|  1   | ID |   bigint   | 20 |   0    |    N     |  Y   |       |   |
|  2   | KEY_NAME |   varchar   | 64 |   0    |    N     |  N   |       |   |
|  3   | ALLOW_MUL_VALUES |   bit   | 1 |   0    |    N     |  N   |   b'0'    | 是否允许一个节点可以有多个此key下的值  |

**表名：** <a>T_NODE_TAG_INTERNAL_VALUES</a>

**说明：** 内部标签，ID需要是负数和用户标签区分

**数据列：**

| 序号 | 名称 | 数据类型 |  长度  | 小数位 | 允许空值 | 主键 | 默认值 | 说明 |
| :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: |
|  1   | ID |   bigint   | 20 |   0    |    N     |  Y   |       |   |
|  2   | TAG_KEY_ID |   bigint   | 20 |   0    |    N     |  N   |       | 标签名ID  |
|  3   | VALUE_NAME |   varchar   | 64 |   0    |    N     |  N   |       | 标签值  |

**表名：** <a>T_NODE_TAG_KEY</a>

**说明：** 

**数据列：**

| 序号 | 名称 | 数据类型 |  长度  | 小数位 | 允许空值 | 主键 | 默认值 | 说明 |
| :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: |
|  1   | ID |   bigint   | 20 |   0    |    N     |  Y   |       |   |
|  2   | PROJECT_ID |   varchar   | 64 |   0    |    N     |  N   |       | 项目ID  |
|  3   | KEY_NAME |   varchar   | 64 |   0    |    N     |  N   |       |   |
|  4   | ALLOW_MUL_VALUES |   bit   | 1 |   0    |    N     |  N   |   b'0'    | 是否允许一个节点可以有多个此key下的值  |
|  5   | CREATE_TIME |   datetime   | 19 |   0    |    N     |  N   |   CURRENT_TIMESTAMP    |   |

**表名：** <a>T_NODE_TAG_VALUES</a>

**说明：** 

**数据列：**

| 序号 | 名称 | 数据类型 |  长度  | 小数位 | 允许空值 | 主键 | 默认值 | 说明 |
| :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: |
|  1   | ID |   bigint   | 20 |   0    |    N     |  Y   |       |   |
|  2   | PROJECT_ID |   varchar   | 64 |   0    |    N     |  N   |       | 项目ID  |
|  3   | TAG_KEY_ID |   bigint   | 20 |   0    |    N     |  N   |       | 标签名ID  |
|  4   | VALUE_NAME |   varchar   | 64 |   0    |    N     |  N   |       | 标签值  |
|  5   | CREATE_TIME |   datetime   | 19 |   0    |    N     |  N   |   CURRENT_TIMESTAMP    |   |

**表名：** <a>T_PROJECT_CONFIG</a>

**说明：** 

**数据列：**

| 序号 | 名称 | 数据类型 |  长度  | 小数位 | 允许空值 | 主键 | 默认值 | 说明 |
| :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: | :---: |
|  1   | PROJECT_ID |   varchar   | 64 |   0    |    N     |  Y   |       | 项目ID  |
|  2   | UPDATED_USER |   varchar   | 64 |   0    |    N     |  N   |       | 修改者  |
|  3   | UPDATED_TIME |   timestamp   | 19 |   0    |    Y     |  N   |       | 修改时间  |
|  4   | BCSVM_ENALBED |   bit   | 1 |   0    |    N     |  N   |   b'0'    |   |
|  5   | BCSVM_QUOTA |   int   | 10 |   0    |    N     |  N   |   0    |   |
|  6   | IMPORT_QUOTA |   int   | 10 |   0    |    N     |  N   |   30    |   |
|  7   | DEV_CLOUD_ENALBED |   bit   | 1 |   0    |    N     |  N   |   b'0'    |   |
|  8   | DEV_CLOUD_QUOTA |   int   | 10 |   0    |    N     |  N   |   0    |   |
