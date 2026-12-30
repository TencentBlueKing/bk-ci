USE devops_ci_ai;
SET NAMES utf8mb4;

DROP PROCEDURE IF EXISTS ci_ai_schema_update;

DELIMITER <CI_UBF>

CREATE PROCEDURE ci_ai_schema_update()
BEGIN

    DECLARE db VARCHAR(100);
    SET AUTOCOMMIT = 0;
    SELECT DATABASE() INTO db;

    IF NOT EXISTS(SELECT 1
                  FROM information_schema.COLUMNS
                  WHERE TABLE_SCHEMA = db
                    AND TABLE_NAME = 'T_AI_SESSION'
                    AND COLUMN_NAME = 'PIPELINE_ID') THEN
        ALTER TABLE `T_AI_SESSION`
            ADD COLUMN `PIPELINE_ID` varchar(64) DEFAULT NULL
                COMMENT '流水线ID，空=项目级或公共会话' AFTER `PROJECT_ID`;
    END IF;

    IF NOT EXISTS(SELECT 1
                  FROM information_schema.STATISTICS
                  WHERE TABLE_SCHEMA = db
                    AND TABLE_NAME = 'T_AI_SESSION'
                    AND INDEX_NAME = 'IDX_USER_SCOPE') THEN
        ALTER TABLE `T_AI_SESSION`
            ADD INDEX `IDX_USER_SCOPE` (`USER_ID`, `PROJECT_ID`, `PIPELINE_ID`);
    END IF;

    IF NOT EXISTS(SELECT 1
                  FROM information_schema.COLUMNS
                  WHERE TABLE_SCHEMA = db
                    AND TABLE_NAME = 'T_AI_USER_LLM_CONFIG'
                    AND COLUMN_NAME = 'AES_KEY_SHA') THEN
    ALTER TABLE `T_AI_USER_LLM_CONFIG`
        ADD COLUMN `AES_KEY_SHA` varchar(64) DEFAULT NULL COMMENT '加密密钥SHA指纹';
    END IF;

    CREATE TABLE IF NOT EXISTS `T_AI_INTERACT_SESSION` (
      `SESSION_ID` varchar(64) NOT NULL COMMENT '交互会话ID',
      `PROJECT_ID` varchar(64) NOT NULL COMMENT '蓝盾项目ID',
      `PIPELINE_ID` varchar(64) NOT NULL DEFAULT '' COMMENT '流水线ID',
      `BUILD_ID` varchar(64) NOT NULL COMMENT '构建ID',
      `VM_SEQ_ID` varchar(32) NOT NULL DEFAULT '' COMMENT '构建容器序号',
      `TASK_ID` varchar(64) NOT NULL COMMENT '插件任务ID',
      `TASK_NAME` varchar(255) NOT NULL DEFAULT '' COMMENT '插件步骤名称',
      `EXECUTE_COUNT` int(11) NOT NULL DEFAULT 1 COMMENT '步骤执行次数，用于重试隔离',
      `AGENT_MODE` varchar(16) NOT NULL DEFAULT 'LOCAL' COMMENT '接入模式：LOCAL',
      `PRESENTATION_MODE` varchar(16) NOT NULL DEFAULT 'FORM' COMMENT '展示形态：FORM/CHAT',
      `STATUS` varchar(32) NOT NULL DEFAULT 'RUNNING'
        COMMENT '状态：RUNNING/WAITING/SUCCEEDED/FAILED/CANCELED/LEASE_EXPIRED',
      `CURRENT_ROUND` int(11) NOT NULL DEFAULT 0 COMMENT '已完成决策轮次',
      `MAX_ROUNDS` int(11) NOT NULL DEFAULT 10 COMMENT '允许最大决策轮次',
      `WAIT_TIMEOUT_SEC` int(11) NOT NULL DEFAULT 3600 COMMENT '单轮等待超时秒数（上限14400）',
      `LEASE_SEC` int(11) NOT NULL DEFAULT 90 COMMENT '心跳租约秒数',
      `LEASE_EXPIRES_AT` datetime(3) NOT NULL COMMENT '租约过期时间',
      `APPROVERS_JSON` text DEFAULT NULL COMMENT '允许审批人列表JSON数组，空表示项目成员',
      `NOTIFY_CHANNELS` varchar(128) NOT NULL DEFAULT 'WEWORK' COMMENT '提醒渠道，逗号分隔',
      `SUMMARY` text DEFAULT NULL COMMENT '会话终态摘要',
      `CREATOR` varchar(64) NOT NULL DEFAULT 'system' COMMENT '创建人或构建触发人',
      `CREATED_TIME` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
      `UPDATED_TIME` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
        ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
      PRIMARY KEY (`SESSION_ID`),
      UNIQUE KEY `UK_BUILD_TASK_EXEC` (`BUILD_ID`, `TASK_ID`, `EXECUTE_COUNT`),
      INDEX `IDX_BUILD_STATUS` (`BUILD_ID`, `STATUS`),
      INDEX `IDX_STATUS_LEASE` (`STATUS`, `LEASE_EXPIRES_AT`),
      INDEX `IDX_PROJECT_PIPELINE` (`PROJECT_ID`, `PIPELINE_ID`)
    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='交互式AI插件会话表';

    CREATE TABLE IF NOT EXISTS `T_AI_INTERACT_CARD` (
      `ID` varchar(64) NOT NULL COMMENT '全局唯一卡片主键ID',
      `SESSION_ID` varchar(64) NOT NULL COMMENT '所属交互会话ID',
      `CARD_KEY` varchar(64) NOT NULL COMMENT 'Agent侧卡片标识（会话内唯一）',
      `ROUND_NO` int(11) NOT NULL COMMENT '所属决策轮次号',
      `CARD_TYPE` varchar(32) NOT NULL COMMENT '卡片类型：SINGLE_CHOICE/CONFIRM/FREE_TEXT/PLAN_REVIEW',
      `DECISION_MODE` varchar(16) DEFAULT NULL COMMENT '决策类型标签：RUNTIME(运行中决策)/GATE(阀门决策)',
      `RISK_LEVEL` varchar(16) NOT NULL DEFAULT 'LOW' COMMENT '风险等级：NONE/LOW/MEDIUM/HIGH',
      `TITLE` varchar(255) NOT NULL COMMENT '卡片标题',
      `DESCRIPTION` text DEFAULT NULL COMMENT '卡片上下文描述（纯文本Markdown子集）',
      `REASONING` text DEFAULT NULL COMMENT 'AI推理过程说明（折叠展示，纯文本Markdown子集）',
      `SCHEMA_JSON` longtext NOT NULL COMMENT '卡片Schema JSON',
      `STATUS` varchar(16) NOT NULL DEFAULT 'PENDING' COMMENT '卡片状态：PENDING/RESOLVED/EXPIRED/CANCELED',
      `OPERATOR` varchar(64) DEFAULT NULL COMMENT '审批提交人',
      `ANSWER_JSON` longtext DEFAULT NULL COMMENT '审批人结构化答复JSON',
      `EXPIRE_AT` datetime(3) NOT NULL COMMENT '单轮等待截止时间',
      `NOTIFY_STAGE` int(11) NOT NULL DEFAULT 0 COMMENT '通知阶段：0未发/1进入等待/2剩30%/3剩10%/4已超时',
      `RESOLVED_TIME` datetime(3) DEFAULT NULL COMMENT '提交决策时间',
      `CREATED_TIME` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
      `UPDATED_TIME` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
        ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
      PRIMARY KEY (`ID`),
      UNIQUE KEY `UK_SESSION_CARD_KEY` (`SESSION_ID`, `CARD_KEY`),
      INDEX `IDX_SESSION_ROUND_STATUS` (`SESSION_ID`, `ROUND_NO`, `STATUS`),
      INDEX `IDX_STATUS_EXPIRE` (`STATUS`, `EXPIRE_AT`)
    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='交互式AI插件决策卡片表';

    CREATE TABLE IF NOT EXISTS `T_AI_INTERACT_EVENT` (
      `ID` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '自增主键',
      `SESSION_ID` varchar(64) NOT NULL COMMENT '所属交互会话ID',
      `SEQ` bigint(20) NOT NULL COMMENT '会话内严格递增事件序号',
      `DIRECTION` varchar(8) NOT NULL COMMENT '方向：UP(Agent上报)/DOWN(平台下发)',
      `EVENT_TYPE` varchar(32) NOT NULL
        COMMENT '事件类型：progress/tool/cards/done/round_completed/steer/stop/timeout等',
      `PAYLOAD_JSON` longtext NOT NULL COMMENT '事件载荷JSON',
      `OPERATOR` varchar(64) DEFAULT NULL COMMENT '操作人（用户侧事件填充）',
      `CREATED_TIME` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
      PRIMARY KEY (`ID`),
      UNIQUE KEY `UK_SESSION_SEQ` (`SESSION_ID`, `SEQ`),
      INDEX `IDX_SESSION_DIR_SEQ` (`SESSION_ID`, `DIRECTION`, `SEQ`)
    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='交互式AI插件事件流与下行指令日志表';

    IF NOT EXISTS(SELECT 1
                  FROM information_schema.COLUMNS
                  WHERE TABLE_SCHEMA = db
                    AND TABLE_NAME = 'T_AI_INTERACT_CARD'
                    AND COLUMN_NAME = 'DECISION_MODE') THEN
        ALTER TABLE `T_AI_INTERACT_CARD`
            ADD COLUMN `DECISION_MODE` varchar(16) DEFAULT NULL
                COMMENT '决策类型标签：RUNTIME(运行中决策)/GATE(阀门决策)' AFTER `CARD_TYPE`;
    END IF;

    IF NOT EXISTS(SELECT 1
                  FROM information_schema.COLUMNS
                  WHERE TABLE_SCHEMA = db
                    AND TABLE_NAME = 'T_AI_INTERACT_CARD'
                    AND COLUMN_NAME = 'REASONING') THEN
        ALTER TABLE `T_AI_INTERACT_CARD`
            ADD COLUMN `REASONING` text DEFAULT NULL
                COMMENT 'AI推理过程说明（折叠展示，纯文本Markdown子集）' AFTER `DESCRIPTION`;
    END IF;

    CREATE TABLE IF NOT EXISTS `T_AI_INTERACT_ATTACHMENT` (
      `ATTACHMENT_ID` varchar(64) NOT NULL COMMENT '全局唯一附件ID',
      `SESSION_ID` varchar(64) NOT NULL COMMENT '所属交互会话ID',
      `CARD_ID` varchar(64) DEFAULT NULL COMMENT '绑定卡片主键ID（NULL表示done终态产物）',
      `EVENT_SEQ` bigint(20) DEFAULT NULL COMMENT '绑定事件序号',
      `ROUND_NO` int(11) DEFAULT NULL COMMENT '所属决策轮次号',
      `OBJECT_KEY` varchar(512) NOT NULL DEFAULT '' COMMENT '私有仓对象路径（LINK为空）',
      `FILE_NAME` varchar(255) NOT NULL COMMENT '展示文件名或外链标题',
      `KIND` varchar(16) NOT NULL DEFAULT 'TEXT' COMMENT '附件类型：MARKDOWN/TEXT/CODE/DIFF/IMAGE/BINARY/LINK',
      `MIME_TYPE` varchar(128) NOT NULL DEFAULT 'application/octet-stream' COMMENT 'MIME类型',
      `FILE_SIZE` bigint(20) NOT NULL DEFAULT 0 COMMENT '文件字节数',
      `SHA256` varchar(64) NOT NULL DEFAULT '' COMMENT '文件内容SHA-256摘要',
      `EXTERNAL_URL` varchar(1024) DEFAULT NULL COMMENT '外部安全链接（仅KIND=LINK）',
      `IDEMPOTENCY_KEY` varchar(128) DEFAULT NULL COMMENT '上传幂等键',
      `STATUS` varchar(16) NOT NULL DEFAULT 'STAGED' COMMENT '状态：STAGED/BOUND/EXPIRED',
      `EXPIRE_AT` datetime(3) NOT NULL COMMENT '过期回收时间',
      `CREATED_TIME` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
      `UPDATED_TIME` datetime(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
        ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
      PRIMARY KEY (`ATTACHMENT_ID`),
      INDEX `IDX_SESSION_CARD` (`SESSION_ID`, `CARD_ID`),
      INDEX `IDX_SESSION_IDEM` (`SESSION_ID`, `IDEMPOTENCY_KEY`),
      INDEX `IDX_STATUS_EXPIRE` (`STATUS`, `EXPIRE_AT`)
    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='交互式AI插件附件与产物元数据表';

    COMMIT;
END <CI_UBF>
DELIMITER ;
COMMIT;
CALL ci_ai_schema_update();
