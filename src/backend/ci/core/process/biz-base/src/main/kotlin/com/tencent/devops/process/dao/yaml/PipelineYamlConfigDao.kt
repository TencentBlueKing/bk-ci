package com.tencent.devops.process.dao.yaml

import com.fasterxml.jackson.core.type.TypeReference
import com.tencent.devops.common.api.util.JsonUtil
import com.tencent.devops.common.pipeline.pojo.pac.PipelineYamlConfig
import com.tencent.devops.common.pipeline.pojo.pac.PipelineYamlGroupNaming
import com.tencent.devops.common.pipeline.pojo.pac.PipelineYamlNotice
import com.tencent.devops.common.pipeline.pojo.pac.PipelineYamlPermissionMode
import com.tencent.devops.model.process.tables.TPipelineYamlConfig
import com.tencent.devops.model.process.tables.records.TPipelineYamlConfigRecord
import com.tencent.devops.process.pojo.pac.PipelineYamlConfigInfo
import com.tencent.devops.process.pojo.pac.PipelineYamlConfigStatus
import com.tencent.devops.process.pojo.trigger.PipelineTransferFailed
import org.jooq.DSLContext
import org.springframework.stereotype.Repository
import java.time.LocalDateTime

@Repository
class PipelineYamlConfigDao {

    /**
     * 解析成功:覆盖配置字段并清空错误
     */
    fun saveParseSuccess(
        dslContext: DSLContext,
        projectId: String,
        repoHashId: String,
        config: PipelineYamlConfig
    ) {
        val now = LocalDateTime.now()
        val permissionMode = config.permissionMode?.name
        val notices = config.notices?.let { JsonUtil.toJson(it, false) }
        val groupNaming = config.groupNaming?.let { JsonUtil.toJson(it, false) }
        with(TPipelineYamlConfig.T_PIPELINE_YAML_CONFIG) {
            dslContext.insertInto(
                this,
                PROJECT_ID,
                REPO_HASH_ID,
                STATUS,
                PERMISSION_MODE,
                NOTICES,
                GROUP_NAMING,
                ERRORS,
                CREATE_TIME,
                UPDATE_TIME
            ).values(
                projectId,
                repoHashId,
                PipelineYamlConfigStatus.ACTIVE.name,
                permissionMode,
                notices,
                groupNaming,
                null,
                now,
                now
            ).onDuplicateKeyUpdate()
                .set(STATUS, PipelineYamlConfigStatus.ACTIVE.name)
                .set(PERMISSION_MODE, permissionMode)
                .set(NOTICES, notices)
                .set(GROUP_NAMING, groupNaming)
                .setNull(ERRORS)
                .set(UPDATE_TIME, now)
                .execute()
        }
    }

    /**
     * 解析失败:只写入错误,保留上一次解析成功的配置字段
     */
    fun saveParseFailed(
        dslContext: DSLContext,
        projectId: String,
        repoHashId: String,
        errors: PipelineTransferFailed
    ) {
        val now = LocalDateTime.now()
        val errorsJson = JsonUtil.toJson(errors, false)
        with(TPipelineYamlConfig.T_PIPELINE_YAML_CONFIG) {
            dslContext.insertInto(
                this,
                PROJECT_ID,
                REPO_HASH_ID,
                STATUS,
                ERRORS,
                CREATE_TIME,
                UPDATE_TIME
            ).values(
                projectId,
                repoHashId,
                PipelineYamlConfigStatus.PARSE_FAILED.name,
                errorsJson,
                now,
                now
            ).onDuplicateKeyUpdate()
                .set(STATUS, PipelineYamlConfigStatus.PARSE_FAILED.name)
                .set(ERRORS, errorsJson)
                .set(UPDATE_TIME, now)
                .execute()
        }
    }

    fun get(
        dslContext: DSLContext,
        projectId: String,
        repoHashId: String
    ): PipelineYamlConfigInfo? {
        with(TPipelineYamlConfig.T_PIPELINE_YAML_CONFIG) {
            return dslContext.selectFrom(this)
                .where(PROJECT_ID.eq(projectId))
                .and(REPO_HASH_ID.eq(repoHashId))
                .fetchOne()?.let { convert(it) }
        }
    }

    fun delete(
        dslContext: DSLContext,
        projectId: String,
        repoHashId: String
    ): Int {
        with(TPipelineYamlConfig.T_PIPELINE_YAML_CONFIG) {
            return dslContext.deleteFrom(this)
                .where(PROJECT_ID.eq(projectId))
                .and(REPO_HASH_ID.eq(repoHashId))
                .execute()
        }
    }

    fun convert(record: TPipelineYamlConfigRecord): PipelineYamlConfigInfo {
        return with(record) {
            PipelineYamlConfigInfo(
                projectId = projectId,
                repoHashId = repoHashId,
                status = PipelineYamlConfigStatus.valueOf(status),
                config = PipelineYamlConfig(
                    notices = notices?.let {
                        JsonUtil.to(it, object : TypeReference<List<PipelineYamlNotice>>() {})
                    },
                    permissionMode = permissionMode?.let { PipelineYamlPermissionMode.valueOf(it) },
                    groupNaming = groupNaming?.let { JsonUtil.to(it, PipelineYamlGroupNaming::class.java) }
                ),
                errors = errors?.let { JsonUtil.to(it, PipelineTransferFailed::class.java) }
            )
        }
    }
}
