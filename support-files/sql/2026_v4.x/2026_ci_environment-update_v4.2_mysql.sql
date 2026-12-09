USE devops_ci_environment;
SET NAMES utf8mb4;

DROP PROCEDURE IF EXISTS ci_environment_schema_update;

DELIMITER <CI_UBF>

CREATE PROCEDURE ci_environment_schema_update()
BEGIN
    DECLARE db VARCHAR(100);
    SET AUTOCOMMIT = 0;
    SELECT DATABASE() INTO db;

    IF NOT EXISTS(SELECT 1
                      FROM information_schema.COLUMNS
                      WHERE TABLE_SCHEMA = db
                        AND TABLE_NAME = 'T_NODE'
                        AND COLUMN_NAME = 'OPERATOR_STATUS') THEN
    ALTER TABLE T_NODE
            ADD COLUMN `OPERATOR_STATUS` tinyint(4) DEFAULT NULL COMMENT '操作人状态';
    END IF;

    IF NOT EXISTS(SELECT 1
                   FROM information_schema.statistics
                   WHERE TABLE_SCHEMA = db
                     AND TABLE_NAME = 'T_NODE'
                     AND INDEX_NAME = 'PROJECT_ID_OPERATOR_STATUS') THEN
    ALTER TABLE `T_NODE`
            ADD INDEX `PROJECT_ID_OPERATOR_STATUS` (`PROJECT_ID`, `OPERATOR_STATUS`);
    END IF;

    IF NOT EXISTS(SELECT 1
                   FROM information_schema.statistics
                   WHERE TABLE_SCHEMA = db
                     AND TABLE_NAME = 'T_NODE'
                     AND INDEX_NAME = 'PROJECT_ID_NODE_STATUS') THEN
    ALTER TABLE `T_NODE`
            ADD INDEX `PROJECT_ID_NODE_STATUS` (`PROJECT_ID`, `NODE_STATUS`);
    END IF;

    IF NOT EXISTS(SELECT 1
                   FROM information_schema.COLUMNS
                   WHERE TABLE_SCHEMA = db
                     AND TABLE_NAME = 'T_ENV'
                     AND COLUMN_NAME = 'OS') THEN
    ALTER TABLE `T_ENV` ADD COLUMN `OS` varchar(16) NULL COMMENT '环境节点系统类型';
    END IF;

    IF NOT EXISTS(SELECT 1 FROM information_schema.COLUMNS
                  WHERE TABLE_SCHEMA = db AND TABLE_NAME = 'T_ENV_DISPATCH_STRATEGY'
                    AND COLUMN_NAME = 'NODE_SELECT_STRATEGY') THEN
        ALTER TABLE `T_ENV_DISPATCH_STRATEGY`
            ADD COLUMN `NODE_SELECT_STRATEGY` varchar(32) NOT NULL DEFAULT 'DEFAULT' COMMENT '多节点满足条件时的挑选方式：DEFAULT-默认,RANDOM-随机';
    END IF;

    -- 创作流环境节点类型：不改变原有 CREATE 大类，仅限定环境内节点来源 IEG_IMATE(数字分身)/CLOUD_DESKTOP_NODE(云桌面)
    IF NOT EXISTS(SELECT 1
                   FROM information_schema.COLUMNS
                   WHERE TABLE_SCHEMA = db
                     AND TABLE_NAME = 'T_ENV'
                     AND COLUMN_NAME = 'NODE_SOURCE') THEN
    ALTER TABLE `T_ENV`
            ADD COLUMN `NODE_SOURCE` varchar(32) NULL COMMENT '创作流环境节点类型：IEG_IMATE 数字分身/CLOUD_DESKTOP_NODE 云桌面，为空表示存量环境不限制';
    END IF;

    IF NOT EXISTS(SELECT 1
                   FROM information_schema.statistics
                   WHERE TABLE_SCHEMA = db
                     AND TABLE_NAME = 'T_ENV'
                     AND INDEX_NAME = 'PROJECT_ID_ENV_TYPE_NODE_SOURCE') THEN
    ALTER TABLE `T_ENV`
        ADD INDEX `PROJECT_ID_ENV_TYPE_NODE_SOURCE` (`PROJECT_ID`, `ENV_TYPE`, `NODE_SOURCE`);
    END IF;

    COMMIT;
END <CI_UBF>
DELIMITER ;
COMMIT;
CALL ci_environment_schema_update();
