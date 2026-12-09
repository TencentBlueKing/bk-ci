package com.tencent.devops.process.trigger.scm

import com.github.benmanes.caffeine.cache.Caffeine
import com.tencent.devops.common.api.enums.RepositoryType
import com.tencent.devops.common.api.enums.ScmType
import com.tencent.devops.common.client.Client
import com.tencent.devops.repository.api.ServiceRepositoryPacResource
import com.tencent.devops.repository.api.ServiceRepositoryResource
import com.tencent.devops.repository.pojo.Repository
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.util.concurrent.TimeUnit

/**
 * 代码库触发查询代码库信息, 查询失败时返回null
 */
@Service
class ScmRepositoryQueryService(
    private val client: Client
) {

    private val repositoryCache = Caffeine.newBuilder()
        .maximumSize(REPOSITORY_CACHE_MAX_SIZE)
        .expireAfterWrite(REPOSITORY_CACHE_EXPIRE_MINUTES, TimeUnit.MINUTES)
        .build<String, Repository>()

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

    /**
     * 只缓存查询成功的代码库, 代码库授权和PAC开关的变更最长在缓存过期后生效, 重放需要实时查询
     */
    fun getCachedRepository(projectId: String, repoHashId: String): Repository? {
        val cacheKey = "$projectId:$repoHashId"
        repositoryCache.getIfPresent(cacheKey)?.let { return it }
        return getRepository(projectId = projectId, repoHashId = repoHashId)?.also {
            repositoryCache.put(cacheKey, it)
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
        private const val REPOSITORY_CACHE_MAX_SIZE = 10000L
        private const val REPOSITORY_CACHE_EXPIRE_MINUTES = 5L
    }
}
