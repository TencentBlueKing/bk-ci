package com.tencent.devops.websocket.v2

import com.tencent.devops.common.api.exception.RemoteServiceException
import com.tencent.devops.common.auth.api.AuthPermission
import com.tencent.devops.common.client.Client
import com.tencent.devops.common.websocket.v2.WsTopic
import com.tencent.devops.process.api.service.ServiceBuildPermissionResource
import com.tencent.devops.process.api.service.ServicePipelinePermissionResource
import org.slf4j.LoggerFactory
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

@Configuration(proxyBeanMethods = false)
class ProcessWsTopicAuthorizer {
    @Bean
    @ConditionalOnMissingBean(WsTopicAuthorizer::class)
    fun websocketTopicAuthorizer(client: Client): WsTopicAuthorizer = WsTopicAuthorizer { userId, topics ->
        if (topics.isEmpty()) return@WsTopicAuthorizer emptySet()
        val accepted = mutableSetOf<String>()
        topics.groupBy { it.projectId }.forEach { (projectId, projectTopics) ->
            val byPipeline = projectTopics.groupBy { it.pipelineId }
            val allowedPipelines = filterViewPipelines(client, userId, projectId, byPipeline.keys)
            allowedPipelines.forEach { pipelineId ->
                val interests = byPipeline[pipelineId].orEmpty()
                interests.filter { it.buildId == null }.forEach { accepted.add(it.value) }
                interests.filter { it.buildId != null }.groupBy { it.buildId!! }.forEach { (buildId, attempts) ->
                    if (client.get(ServiceBuildPermissionResource::class).checkViewPermission(
                            userId, projectId, pipelineId, buildId
                        ).data == true
                    ) attempts.forEach { accepted.add(it.value) }
                }
            }
        }
        accepted
    }

    private fun filterViewPipelines(
        client: Client,
        userId: String,
        projectId: String,
        pipelineIds: Set<String>
    ): Set<String> {
        if (pipelineIds.isEmpty()) return emptySet()
        return try {
            client.get(ServicePipelinePermissionResource::class).filterPipelines(
                userId = userId,
                projectId = projectId,
                permission = AuthPermission.VIEW,
                pipelineIds = pipelineIds
            ).data.orEmpty()
        } catch (exception: RemoteServiceException) {
            if (exception.httpStatus != 404) throw exception
            logger.info("Batch pipeline permission endpoint unavailable, falling back to single checks")
            pipelineIds.filterTo(mutableSetOf()) { pipelineId ->
                client.get(ServicePipelinePermissionResource::class).checkPipelinePermission(
                    userId, projectId, pipelineId, AuthPermission.VIEW
                ).data == true
            }
        }
    }

    companion object {
        private val logger = LoggerFactory.getLogger(ProcessWsTopicAuthorizer::class.java)
    }
}
