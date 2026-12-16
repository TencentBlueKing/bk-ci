package com.tencent.devops.process.trigger.scm

import com.tencent.devops.common.api.enums.RepositoryType
import com.tencent.devops.common.api.enums.ScmType
import com.tencent.devops.common.client.Client
import com.tencent.devops.repository.api.ServiceRepositoryPacResource
import com.tencent.devops.repository.api.ServiceRepositoryResource
import com.tencent.devops.repository.pojo.Repository
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service

/**
 * 代码库触发查询代码库信息, 查询失败时返回null
 */
@Service
class ScmRepositoryQueryService(
    private val client: Client
) {

    fun getRepository(projectId: String, repoHashId: String): Repository? {
        return try {
            client.get(ServiceRepositoryResource::class).get(
                projectId = projectId,
                repositoryId = repoHashId,
                repositoryType = RepositoryType.ID
            ).data
        } catch (ignored: Exception) {
            logger.warn("fail to get repository|$projectId|$repoHashId", ignored)
            null
        }
    }

    fun getPacRepository(externalId: String, scmType: ScmType): Repository? {
        return try {
            client.get(ServiceRepositoryPacResource::class).getPacRepository(
                externalId = externalId,
                scmType = scmType
            ).data
        } catch (ignored: Exception) {
            logger.warn("fail to get pac repository|$externalId|$scmType", ignored)
            null
        }
    }

    companion object {
        private val logger = LoggerFactory.getLogger(ScmRepositoryQueryService::class.java)
    }
}
