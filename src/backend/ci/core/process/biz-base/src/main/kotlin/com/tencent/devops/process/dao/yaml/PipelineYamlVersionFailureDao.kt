package com.tencent.devops.process.dao.yaml

import com.tencent.devops.model.process.tables.TPipelineYamlVersionFailure
import com.tencent.devops.model.process.tables.records.TPipelineYamlVersionFailureRecord
import com.tencent.devops.process.pojo.pipeline.PipelineYamlVersionFailure
import com.tencent.devops.process.pojo.pipeline.enums.PipelineYamlVersionFailureType
import org.jooq.DSLContext
import org.springframework.stereotype.Repository
import java.time.LocalDateTime

@Repository
class PipelineYamlVersionFailureDao {

    /**
     * 保存失败记录,已存在时更新旧文件路径、失败类型和原因,保留首次失败的分支和commit
     */
    fun save(
        dslContext: DSLContext,
        failure: PipelineYamlVersionFailure
    ) {
        val now = LocalDateTime.now()
        with(TPipelineYamlVersionFailure.T_PIPELINE_YAML_VERSION_FAILURE) {
            dslContext.insertInto(
                this,
                PROJECT_ID,
                REPO_HASH_ID,
                FILE_PATH,
                BLOB_ID,
                OLD_FILE_PATH,
                REF,
                COMMIT_ID,
                ERROR_TYPE,
                REASON_DETAIL,
                CREATE_TIME,
                UPDATE_TIME
            ).values(
                failure.projectId,
                failure.repoHashId,
                failure.filePath,
                failure.blobId,
                failure.oldFilePath,
                failure.ref,
                failure.commitId,
                failure.errorType.name,
                failure.reasonDetail,
                now,
                now
            ).onDuplicateKeyUpdate()
                .set(OLD_FILE_PATH, failure.oldFilePath)
                .set(ERROR_TYPE, failure.errorType.name)
                .set(REASON_DETAIL, failure.reasonDetail)
                .set(UPDATE_TIME, now)
                .execute()
        }
    }

    fun get(
        dslContext: DSLContext,
        projectId: String,
        repoHashId: String,
        filePath: String,
        blobId: String
    ): PipelineYamlVersionFailure? {
        with(TPipelineYamlVersionFailure.T_PIPELINE_YAML_VERSION_FAILURE) {
            return dslContext.selectFrom(this)
                .where(PROJECT_ID.eq(projectId))
                .and(REPO_HASH_ID.eq(repoHashId))
                .and(FILE_PATH.eq(filePath))
                .and(BLOB_ID.eq(blobId))
                .fetchOne()?.convert()
        }
    }

    fun delete(
        dslContext: DSLContext,
        projectId: String,
        repoHashId: String,
        filePath: String,
        blobId: String
    ) {
        with(TPipelineYamlVersionFailure.T_PIPELINE_YAML_VERSION_FAILURE) {
            dslContext.deleteFrom(this)
                .where(PROJECT_ID.eq(projectId))
                .and(REPO_HASH_ID.eq(repoHashId))
                .and(FILE_PATH.eq(filePath))
                .and(BLOB_ID.eq(blobId))
                .execute()
        }
    }

    fun deleteByRepo(
        dslContext: DSLContext,
        projectId: String,
        repoHashId: String
    ) {
        with(TPipelineYamlVersionFailure.T_PIPELINE_YAML_VERSION_FAILURE) {
            dslContext.deleteFrom(this)
                .where(PROJECT_ID.eq(projectId))
                .and(REPO_HASH_ID.eq(repoHashId))
                .execute()
        }
    }

    private fun TPipelineYamlVersionFailureRecord.convert(): PipelineYamlVersionFailure {
        return PipelineYamlVersionFailure(
            projectId = projectId,
            repoHashId = repoHashId,
            filePath = filePath,
            blobId = blobId,
            oldFilePath = oldFilePath,
            ref = ref,
            commitId = commitId,
            errorType = PipelineYamlVersionFailureType.parse(errorType),
            reasonDetail = reasonDetail
        )
    }
}
