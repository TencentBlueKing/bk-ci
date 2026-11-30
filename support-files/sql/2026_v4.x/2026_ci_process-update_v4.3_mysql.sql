USE devops_ci_process;
SET NAMES utf8mb4;

DROP PROCEDURE IF EXISTS ci_process_schema_update;

DELIMITER <CI_UBF>

CREATE PROCEDURE ci_process_schema_update()
BEGIN

    DECLARE db VARCHAR(100);
    SET AUTOCOMMIT = 0;
    SELECT DATABASE() INTO db;

    IF NOT EXISTS(SELECT 1
                  FROM information_schema.COLUMNS
                  WHERE TABLE_SCHEMA = db
                    AND TABLE_NAME = 'T_PIPELINE_TIMER'
                    AND COLUMN_NAME = 'YAML_BRANCH') THEN
        ALTER TABLE T_PIPELINE_TIMER
            ADD COLUMN `YAML_BRANCH` varchar(255) DEFAULT NULL COMMENT 'PAC 非默认分支定时：到点按该分支 YAML 执行';
    END IF;

    IF NOT EXISTS(SELECT 1
                  FROM information_schema.STATISTICS
                  WHERE TABLE_SCHEMA = db
                    AND TABLE_NAME = 'T_PIPELINE_BUILD_STAGE'
                    AND INDEX_NAME = 'idx_proj_pipeline') THEN
        ALTER TABLE `T_PIPELINE_BUILD_STAGE`
            ADD INDEX `idx_proj_pipeline` (`PROJECT_ID`, `PIPELINE_ID`);
    END IF;

    IF NOT EXISTS(SELECT 1
                  FROM information_schema.statistics
                  WHERE TABLE_SCHEMA = db
                    AND TABLE_NAME = 'T_PIPELINE_TRIGGER_DETAIL'
                    AND INDEX_NAME = 'IDX_PROJECT_PIPELINE_CREATE_TIME') THEN
        ALTER TABLE T_PIPELINE_TRIGGER_DETAIL
            ADD INDEX `IDX_PROJECT_PIPELINE_CREATE_TIME` (`PROJECT_ID`, `PIPELINE_ID`, `CREATE_TIME`);
    END IF;

    IF EXISTS(SELECT 1
              FROM information_schema.statistics
              WHERE TABLE_SCHEMA = db
                AND TABLE_NAME = 'T_PIPELINE_TRIGGER_DETAIL'
                AND INDEX_NAME = 'IDX_PROJECT_PIPELINE_ID') THEN
        ALTER TABLE T_PIPELINE_TRIGGER_DETAIL DROP INDEX `IDX_PROJECT_PIPELINE_ID`;
    END IF;

    IF NOT EXISTS(SELECT 1
                  FROM information_schema.statistics
                  WHERE TABLE_SCHEMA = db
                    AND TABLE_NAME = 'T_PIPELINE_TRIGGER_DETAIL'
                    AND INDEX_NAME = 'IDX_PROJECT_EVENT_REASON') THEN
        ALTER TABLE T_PIPELINE_TRIGGER_DETAIL
            ADD INDEX `IDX_PROJECT_EVENT_REASON` (`PROJECT_ID`, `EVENT_ID`, `REASON`);
    END IF;

    IF EXISTS(SELECT 1
              FROM information_schema.statistics
              WHERE TABLE_SCHEMA = db
                AND TABLE_NAME = 'T_PIPELINE_TRIGGER_DETAIL'
                AND INDEX_NAME = 'IDX_PROJECT_ID_EVENT_ID') THEN
        ALTER TABLE T_PIPELINE_TRIGGER_DETAIL DROP INDEX `IDX_PROJECT_ID_EVENT_ID`;
    END IF;

    IF NOT EXISTS(SELECT 1
                  FROM information_schema.statistics
                  WHERE TABLE_SCHEMA = db
                    AND TABLE_NAME = 'T_PIPELINE_TRIGGER_EVENT'
                    AND INDEX_NAME = 'IDX_PROJECT_SOURCE_CREATE_TIME') THEN
        ALTER TABLE T_PIPELINE_TRIGGER_EVENT
            ADD INDEX `IDX_PROJECT_SOURCE_CREATE_TIME` (`PROJECT_ID`, `EVENT_SOURCE`, `CREATE_TIME`);
    END IF;

    IF EXISTS(SELECT 1
              FROM information_schema.statistics
              WHERE TABLE_SCHEMA = db
                AND TABLE_NAME = 'T_PIPELINE_TRIGGER_EVENT'
                AND INDEX_NAME = 'IDX_EVENT') THEN
        ALTER TABLE T_PIPELINE_TRIGGER_EVENT DROP INDEX `IDX_EVENT`;
    END IF;

    IF NOT EXISTS(SELECT 1
                  FROM information_schema.statistics
                  WHERE TABLE_SCHEMA = db
                    AND TABLE_NAME = 'T_PIPELINE_TRIGGER_EVENT'
                    AND INDEX_NAME = 'IDX_PROJECT_REQUEST') THEN
        ALTER TABLE T_PIPELINE_TRIGGER_EVENT
            ADD INDEX `IDX_PROJECT_REQUEST` (`PROJECT_ID`, `EVENT_SOURCE`, `REQUEST_ID`);
    END IF;

    IF EXISTS(SELECT 1
              FROM information_schema.statistics
              WHERE TABLE_SCHEMA = db
                AND TABLE_NAME = 'T_PIPELINE_TRIGGER_EVENT'
                AND INDEX_NAME = 'UNIQ_REQUEST') THEN
        ALTER TABLE T_PIPELINE_TRIGGER_EVENT DROP INDEX `UNIQ_REQUEST`;
    END IF;

    IF NOT EXISTS(SELECT 1
                  FROM information_schema.COLUMNS
                  WHERE TABLE_SCHEMA = db
                    AND TABLE_NAME = 'T_PIPELINE_TRIGGER_EVENT'
                    AND COLUMN_NAME = 'EVENT_SUBJECT') THEN
        ALTER TABLE T_PIPELINE_TRIGGER_EVENT
            ADD COLUMN `EVENT_SUBJECT` varchar(255) NULL
            COMMENT '事件主体,如commitId/MR iid/issue iid/评论ID/tag/TAPD需求ID';
    END IF;

    IF NOT EXISTS(SELECT 1
                  FROM information_schema.statistics
                  WHERE TABLE_SCHEMA = db
                    AND TABLE_NAME = 'T_PIPELINE_TRIGGER_EVENT'
                    AND INDEX_NAME = 'IDX_PROJECT_SOURCE_SUBJECT') THEN
        ALTER TABLE T_PIPELINE_TRIGGER_EVENT
            ADD INDEX `IDX_PROJECT_SOURCE_SUBJECT` (`PROJECT_ID`, `EVENT_SOURCE`, `EVENT_SUBJECT`);
    END IF;

    IF NOT EXISTS(SELECT 1
                  FROM information_schema.COLUMNS
                  WHERE TABLE_SCHEMA = db
                    AND TABLE_NAME = 'T_PIPELINE_TRIGGER_DETAIL'
                    AND COLUMN_NAME = 'EVENT_SUBJECT') THEN
        ALTER TABLE T_PIPELINE_TRIGGER_DETAIL
            ADD COLUMN `EVENT_SUBJECT` varchar(255) NULL
            COMMENT '事件主体,冗余自T_PIPELINE_TRIGGER_EVENT.EVENT_SUBJECT';
    END IF;

    IF NOT EXISTS(SELECT 1
                  FROM information_schema.statistics
                  WHERE TABLE_SCHEMA = db
                    AND TABLE_NAME = 'T_PIPELINE_TRIGGER_DETAIL'
                    AND INDEX_NAME = 'IDX_PROJECT_PIPELINE_SUBJECT') THEN
        ALTER TABLE T_PIPELINE_TRIGGER_DETAIL
            ADD INDEX `IDX_PROJECT_PIPELINE_SUBJECT` (`PROJECT_ID`, `PIPELINE_ID`, `EVENT_SUBJECT`);
    END IF;

    IF NOT EXISTS(SELECT 1
                  FROM information_schema.COLUMNS
                  WHERE TABLE_SCHEMA = db
                    AND TABLE_NAME = 'T_PIPELINE_EVENT_SUBSCRIPTION'
                    AND COLUMN_NAME = 'EVENT_SCOPE') THEN
        ALTER TABLE T_PIPELINE_EVENT_SUBSCRIPTION
            ADD COLUMN `EVENT_SCOPE` varchar(255) DEFAULT NULL
            COMMENT '事件作用域,svn路径/制品路径,无则NULL';
    END IF;

    IF NOT EXISTS(SELECT 1
                  FROM information_schema.COLUMNS
                  WHERE TABLE_SCHEMA = db
                    AND TABLE_NAME = 'T_PIPELINE_CALLBACK'
                    AND COLUMN_NAME = 'SOURCE') THEN
        ALTER TABLE `T_PIPELINE_CALLBACK`
            ADD COLUMN `SOURCE` varchar(16) NOT NULL DEFAULT 'MODEL'
            COMMENT '回调来源,MODEL-编排,API-接口';
    END IF;

    IF NOT EXISTS(SELECT 1
                  FROM information_schema.COLUMNS
                  WHERE TABLE_SCHEMA = db
                    AND TABLE_NAME = 'T_PIPELINE_SETTING'
                    AND COLUMN_NAME = 'CANCEL_SUBSCRIPTION') THEN
        ALTER TABLE T_PIPELINE_SETTING
            ADD COLUMN `CANCEL_SUBSCRIPTION` text COMMENT '取消订阅设置';
    END IF;

    IF NOT EXISTS(SELECT 1
                  FROM information_schema.COLUMNS
                  WHERE TABLE_SCHEMA = db
                    AND TABLE_NAME = 'T_PIPELINE_VIEW'
                    AND COLUMN_NAME = 'DISPLAY_NAME') THEN
        ALTER TABLE `T_PIPELINE_VIEW`
            ADD COLUMN `DISPLAY_NAME` varchar(255) DEFAULT NULL COMMENT '展示名称,为空时展示NAME';
    END IF;

    IF NOT EXISTS(SELECT 1
                  FROM information_schema.COLUMNS
                  WHERE TABLE_SCHEMA = db
                    AND TABLE_NAME = 'T_PIPELINE_SETTING'
                    AND COLUMN_NAME = 'PUBLISH_SUBSCRIPTION') THEN
        ALTER TABLE T_PIPELINE_SETTING
            ADD COLUMN `PUBLISH_SUBSCRIPTION` text COMMENT '发布新版本订阅设置';
    END IF;

    IF NOT EXISTS(SELECT 1
                  FROM information_schema.COLUMNS
                  WHERE TABLE_SCHEMA = db
                    AND TABLE_NAME = 'T_PIPELINE_SETTING_VERSION'
                    AND COLUMN_NAME = 'CANCEL_SUBSCRIPTION') THEN
        ALTER TABLE T_PIPELINE_SETTING_VERSION
            ADD COLUMN `CANCEL_SUBSCRIPTION` text COMMENT '取消订阅设置';
    END IF;

    IF NOT EXISTS(SELECT 1
                  FROM information_schema.COLUMNS
                  WHERE TABLE_SCHEMA = db
                    AND TABLE_NAME = 'T_PIPELINE_SETTING_VERSION'
                    AND COLUMN_NAME = 'PUBLISH_SUBSCRIPTION') THEN
        ALTER TABLE T_PIPELINE_SETTING_VERSION
            ADD COLUMN `PUBLISH_SUBSCRIPTION` text COMMENT '发布新版本订阅设置';
    END IF;

    IF NOT EXISTS(SELECT 1
                  FROM information_schema.COLUMNS
                  WHERE TABLE_SCHEMA = db
                    AND TABLE_NAME = 'T_PIPELINE_SETTING_DRAFT_VERSION'
                    AND COLUMN_NAME = 'CANCEL_SUBSCRIPTION') THEN
        ALTER TABLE T_PIPELINE_SETTING_DRAFT_VERSION
            ADD COLUMN `CANCEL_SUBSCRIPTION` text COMMENT '取消订阅设置';
    END IF;

    IF NOT EXISTS(SELECT 1
                  FROM information_schema.COLUMNS
                  WHERE TABLE_SCHEMA = db
                    AND TABLE_NAME = 'T_PIPELINE_SETTING_DRAFT_VERSION'
                    AND COLUMN_NAME = 'PUBLISH_SUBSCRIPTION') THEN
        ALTER TABLE T_PIPELINE_SETTING_DRAFT_VERSION
            ADD COLUMN `PUBLISH_SUBSCRIPTION` text COMMENT '发布新版本订阅设置';
    END IF;

    IF NOT EXISTS(SELECT 1
                  FROM information_schema.COLUMNS
                  WHERE TABLE_SCHEMA = db
                    AND TABLE_NAME = 'T_PIPELINE_TEMPLATE_SETTING_VERSION'
                    AND COLUMN_NAME = 'CANCEL_SUBSCRIPTION') THEN
        ALTER TABLE T_PIPELINE_TEMPLATE_SETTING_VERSION
            ADD COLUMN `CANCEL_SUBSCRIPTION` text COMMENT '取消订阅设置';
    END IF;

    IF NOT EXISTS(SELECT 1
                  FROM information_schema.COLUMNS
                  WHERE TABLE_SCHEMA = db
                    AND TABLE_NAME = 'T_PIPELINE_TEMPLATE_SETTING_VERSION'
                    AND COLUMN_NAME = 'PUBLISH_SUBSCRIPTION') THEN
        ALTER TABLE T_PIPELINE_TEMPLATE_SETTING_VERSION
            ADD COLUMN `PUBLISH_SUBSCRIPTION` text COMMENT '发布新版本订阅设置';
    END IF;

    IF NOT EXISTS(SELECT 1
                  FROM information_schema.COLUMNS
                  WHERE TABLE_SCHEMA = db
                    AND TABLE_NAME = 'T_PIPELINE_TEMPLATE_SETTING_DRAFT_VERSION'
                    AND COLUMN_NAME = 'CANCEL_SUBSCRIPTION') THEN
        ALTER TABLE T_PIPELINE_TEMPLATE_SETTING_DRAFT_VERSION
            ADD COLUMN `CANCEL_SUBSCRIPTION` text COMMENT '取消订阅设置';
    END IF;

    IF NOT EXISTS(SELECT 1
                  FROM information_schema.COLUMNS
                  WHERE TABLE_SCHEMA = db
                    AND TABLE_NAME = 'T_PIPELINE_TEMPLATE_SETTING_DRAFT_VERSION'
                    AND COLUMN_NAME = 'PUBLISH_SUBSCRIPTION') THEN
        ALTER TABLE T_PIPELINE_TEMPLATE_SETTING_DRAFT_VERSION
            ADD COLUMN `PUBLISH_SUBSCRIPTION` text COMMENT '发布新版本订阅设置';
    END IF;

    IF NOT EXISTS(SELECT 1
                  FROM information_schema.COLUMNS
                  WHERE TABLE_SCHEMA = db
                    AND TABLE_NAME = 'T_PIPELINE_TEMPLATE_SETTING_VERSION'
                    AND COLUMN_NAME = 'CANCEL_SUBSCRIPTION') THEN
        ALTER TABLE T_PIPELINE_TEMPLATE_SETTING_VERSION
            ADD COLUMN `CANCEL_SUBSCRIPTION` text COMMENT '取消订阅设置';
    END IF;

    IF NOT EXISTS(SELECT 1
                  FROM information_schema.COLUMNS
                  WHERE TABLE_SCHEMA = db
                    AND TABLE_NAME = 'T_PIPELINE_TEMPLATE_SETTING_VERSION'
                    AND COLUMN_NAME = 'PUBLISH_SUBSCRIPTION') THEN
        ALTER TABLE T_PIPELINE_TEMPLATE_SETTING_VERSION
            ADD COLUMN `PUBLISH_SUBSCRIPTION` text COMMENT '发布新版本订阅设置';
    END IF;

    IF NOT EXISTS(SELECT 1
                  FROM information_schema.COLUMNS
                  WHERE TABLE_SCHEMA = db
                    AND TABLE_NAME = 'T_PIPELINE_TEMPLATE_SETTING_DRAFT_VERSION'
                    AND COLUMN_NAME = 'CANCEL_SUBSCRIPTION') THEN
        ALTER TABLE T_PIPELINE_TEMPLATE_SETTING_DRAFT_VERSION
            ADD COLUMN `CANCEL_SUBSCRIPTION` text COMMENT '取消订阅设置';
    END IF;

    IF NOT EXISTS(SELECT 1
                  FROM information_schema.COLUMNS
                  WHERE TABLE_SCHEMA = db
                    AND TABLE_NAME = 'T_PIPELINE_TEMPLATE_SETTING_DRAFT_VERSION'
                    AND COLUMN_NAME = 'PUBLISH_SUBSCRIPTION') THEN
        ALTER TABLE T_PIPELINE_TEMPLATE_SETTING_DRAFT_VERSION
            ADD COLUMN `PUBLISH_SUBSCRIPTION` text COMMENT '发布新版本订阅设置';
    END IF;

    IF NOT EXISTS(SELECT 1
                  FROM information_schema.COLUMNS
                  WHERE TABLE_SCHEMA = db
                    AND TABLE_NAME = 'T_PIPELINE_YAML_VIEW'
                    AND COLUMN_NAME = 'DISPLAY_NAME') THEN
        ALTER TABLE `T_PIPELINE_YAML_VIEW`
            ADD COLUMN `DISPLAY_NAME` varchar(255) DEFAULT NULL COMMENT '流水线组展示名';
    END IF;

    COMMIT;
END <CI_UBF>
DELIMITER ;
COMMIT;
CALL ci_process_schema_update();
