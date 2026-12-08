package com.tencent.devops.process.trigger.pac

import com.tencent.devops.process.dao.yaml.PipelineYamlVersionFailureDao
import com.tencent.devops.process.pojo.pipeline.PipelineYamlVersionFailure
import org.jooq.DSLContext
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.stereotype.Service

/**
 * yaml资源版本失败记录
 */
@Service
class PipelineYamlVersionFailureService @Autowired constructor(
    private val dslContext: DSLContext,
    private val pipelineYamlVersionFailureDao: PipelineYamlVersionFailureDao
) {

    fun save(failure: PipelineYamlVersionFailure) {
        pipelineYamlVersionFailureDao.save(dslContext = dslContext, failure = failure)
    }

    fun get(
        projectId: String,
        repoHashId: String,
        filePath: String,
        blobId: String
    ): PipelineYamlVersionFailure? {
        return pipelineYamlVersionFailureDao.get(
            dslContext = dslContext,
            projectId = projectId,
            repoHashId = repoHashId,
            filePath = filePath,
            blobId = blobId
        )
    }

    fun delete(
        projectId: String,
        repoHashId: String,
        filePath: String,
        blobId: String
    ) {
        pipelineYamlVersionFailureDao.delete(
            dslContext = dslContext,
            projectId = projectId,
            repoHashId = repoHashId,
            filePath = filePath,
            blobId = blobId
        )
    }

    fun deleteByRepo(projectId: String, repoHashId: String) {
        pipelineYamlVersionFailureDao.deleteByRepo(
            dslContext = dslContext,
            projectId = projectId,
            repoHashId = repoHashId
        )
    }
}
