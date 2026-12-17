/*
 * Tencent is pleased to support the open source community by making BK-CI 蓝鲸持续集成平台 available.
 *
 * Copyright (C) 2019 Tencent.  All rights reserved.
 *
 * BK-CI 蓝鲸持续集成平台 is licensed under the MIT license.
 *
 * A copy of the MIT License is included in this file.
 *
 *
 * Terms of the MIT License:
 * ---------------------------------------------------
 * Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated
 * documentation files (the "Software"), to deal in the Software without restriction, including without limitation the
 * rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the Software, and to
 * permit persons to whom the Software is furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all copies or substantial portions of
 * the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT
 * LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN
 * NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY,
 * WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION WITH THE
 * SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
 */

package com.tencent.devops.common.archive.client

import com.fasterxml.jackson.core.JacksonException
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.module.kotlin.jacksonTypeRef
import com.fasterxml.jackson.module.kotlin.readValue
import com.tencent.bkrepo.common.api.constant.MediaTypes
import com.tencent.bkrepo.common.api.pojo.Page
import com.tencent.bkrepo.common.api.pojo.Response
import com.tencent.bkrepo.common.api.util.toJsonString
import com.tencent.bkrepo.common.artifact.path.PathUtils
import com.tencent.bkrepo.common.artifact.pojo.RepositoryCategory
import com.tencent.bkrepo.common.artifact.pojo.RepositoryType
import com.tencent.bkrepo.common.query.enums.OperationType
import com.tencent.bkrepo.common.query.model.PageLimit
import com.tencent.bkrepo.common.query.model.QueryModel
import com.tencent.bkrepo.common.query.model.Rule
import com.tencent.bkrepo.common.query.model.Sort
import com.tencent.bkrepo.generic.pojo.FileInfo
import com.tencent.bkrepo.generic.pojo.TemporaryAccessToken
import com.tencent.bkrepo.generic.pojo.TemporaryAccessUrl
import com.tencent.bkrepo.generic.pojo.TemporaryUrlCreateRequest
import com.tencent.bkrepo.repository.pojo.metadata.MetadataModel
import com.tencent.bkrepo.repository.pojo.metadata.UserMetadataSaveRequest
import com.tencent.bkrepo.repository.pojo.metadata.label.MetadataLabelDetail
import com.tencent.bkrepo.repository.pojo.metadata.label.UserLabelCreateRequest
import com.tencent.bkrepo.repository.pojo.metadata.label.UserLabelUpdateRequest
import com.tencent.bkrepo.repository.pojo.node.NodeDetail
import com.tencent.bkrepo.repository.pojo.node.NodeInfo
import com.tencent.bkrepo.repository.pojo.node.NodeSizeInfo
import com.tencent.bkrepo.repository.pojo.node.user.UserNodeMoveCopyRequest
import com.tencent.bkrepo.repository.pojo.node.user.UserNodeRenameRequest
import com.tencent.bkrepo.repository.pojo.project.UserProjectCreateRequest
import com.tencent.bkrepo.repository.pojo.share.ShareRecordCreateRequest
import com.tencent.bkrepo.repository.pojo.share.ShareRecordInfo
import com.tencent.bkrepo.repository.pojo.token.TemporaryTokenCreateRequest
import com.tencent.bkrepo.repository.pojo.token.TokenType
import com.tencent.devops.common.api.auth.AUTH_HEADER_BK_TENANT_ID
import com.tencent.devops.common.api.auth.AUTH_HEADER_DEVOPS_CHANNEL

import com.tencent.devops.common.api.auth.AUTH_HEADER_DEVOPS_PROJECT_ID
import com.tencent.devops.common.api.auth.AUTH_HEADER_IAM_TOKEN
import com.tencent.devops.common.api.context.ChannelContext
import com.tencent.devops.common.api.exception.ErrorCodeException
import com.tencent.devops.common.api.exception.RemoteServiceException
import com.tencent.devops.common.api.util.OkhttpUtils
import com.tencent.devops.common.archive.config.BkRepoClientConfig
import com.tencent.devops.common.archive.constant.REPO_CUSTOM
import com.tencent.devops.common.archive.constant.REPO_LOG
import com.tencent.devops.common.archive.constant.REPO_PIPELINE
import com.tencent.devops.common.archive.constant.REPO_REPORT
import com.tencent.devops.common.archive.constant.REPO_VARIABLE
import com.tencent.devops.common.archive.pojo.ArtifactorySearchParam
import com.tencent.devops.common.archive.pojo.BKRepoProjectUpdateRequest
import com.tencent.devops.common.archive.pojo.BkRepoFile
import com.tencent.devops.common.archive.pojo.PackageVersionInfo
import com.tencent.devops.common.archive.pojo.ProjectMetadata
import com.tencent.devops.common.archive.pojo.QueryData
import com.tencent.devops.common.archive.pojo.QueryNodeInfo
import com.tencent.devops.common.archive.pojo.RepoCreateRequest
import com.tencent.devops.common.archive.pojo.webhook.BkRepoWebhook
import com.tencent.devops.common.archive.pojo.webhook.BkRepoAssociationType
import com.tencent.devops.common.archive.pojo.webhook.BkRepoWebhookCreateRequest
import com.tencent.devops.common.archive.pojo.webhook.BkRepoWebhookUpdateRequest
import com.tencent.devops.common.archive.pojo.defender.ApkDefenderRequest
import com.tencent.devops.common.archive.pojo.defender.ApkDefenderTasks
import com.tencent.devops.common.archive.pojo.defender.ScanTask
import com.tencent.devops.common.archive.pojo.replica.ReplicaObjectType
import com.tencent.devops.common.archive.pojo.replica.ReplicaTaskCreateRequest
import com.tencent.devops.common.archive.pojo.replica.ReplicaType
import com.tencent.devops.common.archive.pojo.replica.objects.PathConstraint
import com.tencent.devops.common.archive.pojo.replica.objects.ReplicaObjectInfo
import com.tencent.devops.common.archive.pojo.replica.setting.ConflictStrategy
import com.tencent.devops.common.archive.pojo.replica.setting.ReplicaSetting
import com.tencent.devops.common.archive.util.PathUtil
import com.tencent.devops.common.archive.util.STREAM_BUFFER_SIZE
import com.tencent.devops.common.archive.util.closeQuietly
import com.tencent.devops.common.security.util.EnvironmentUtil
import com.tencent.devops.common.service.config.CommonConfig
import com.tencent.devops.common.service.tenant.TenantUtils
import com.tencent.devops.common.service.utils.HomeHostUtil
import io.opentelemetry.api.trace.Span
import jakarta.ws.rs.NotFoundException
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.URLEncoder
import java.nio.file.FileSystems
import java.nio.file.Paths
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import okhttp3.Credentials
import okhttp3.Headers.Companion.toHeaders
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import org.slf4j.LoggerFactory
import org.springframework.data.domain.Sort.Direction
import org.springframework.stereotype.Component
import org.springframework.util.FileCopyUtils

@Component
class BkRepoClient constructor(
    private val objectMapper: ObjectMapper,
    private val commonConfig: CommonConfig,
    private val bkRepoClientConfig: BkRepoClientConfig
) {
    private fun getGatewayUrl(): String {
        return HomeHostUtil.getHost(commonConfig.devopsIdcGateway!!)
    }

    fun getRkRepoIdcHost(): String {
        return HomeHostUtil.getHost(bkRepoClientConfig.bkRepoIdcHost!!)
    }

    fun useBkRepo(): Boolean {
        return BKREPO_REALM == bkRepoClientConfig.artifactoryRealm
    }

    fun createBkRepoResource(userId: String, projectId: String, tenantId: String? = null): Boolean {
        val logRepoCredentialsKey = bkRepoClientConfig.logRepoCredentialsKey.ifBlank { null }
        return try {
            createProject(userId, projectId, tenantId)
            val finalProjectId = TenantUtils.parseEnglishName(tenantId, projectId)
            createGenericRepo(userId, finalProjectId, REPO_PIPELINE)
            createGenericRepo(userId, finalProjectId, REPO_CUSTOM)
            createGenericRepo(userId, finalProjectId, REPO_REPORT, display = false)
            createGenericRepo(userId, finalProjectId, REPO_LOG, logRepoCredentialsKey, display = false)
            createGenericRepo(userId, finalProjectId, REPO_VARIABLE, display = false)
            true
        } catch (e: Exception) {
            logger.error("BKSystemErrorMonitor|BK_REPO|create repo resource error", e)
            false
        }
    }

    private fun createProject(userId: String, projectId: String, tenantId: String?) {
        logger.info("createProject, userId: $userId, projectId: $projectId")
        val requestData = UserProjectCreateRequest(
            name = projectId,
            displayName = projectId,
            description = projectId
        )
        val headers = getCommonHeaders(userId, projectId)
        if (null != tenantId) {
            headers[AUTH_HEADER_BK_TENANT_ID] = tenantId
        }
        val request = Request.Builder()
            .url("${getGatewayUrl()}/bkrepo/api/service/repository/api/project")
            .headers(headers.toHeaders())
            .post(objectMapper.writeValueAsString(requestData).toRequestBody(JSON_MEDIA_TYPE))
            .build()
        doRequest(request).resolveResponse<Response<Void>>(ERROR_PROJECT_EXISTED)
    }

    fun enableProject(userId: String, projectId: String, enabled: Boolean): Boolean {
        logger.info("enableProject, userId: $userId, projectId: $projectId, enabled: $enabled")
        val requestData = BKRepoProjectUpdateRequest(
            metadata = listOf(ProjectMetadata(key = "enabled", value = enabled))
        )
        val request = Request.Builder()
            .url("${getGatewayUrl()}/bkrepo/api/service/repository/api/project/$projectId")
            .headers(getCommonHeaders(SYSTEM_USER, projectId).toHeaders())
            .put(objectMapper.writeValueAsString(requestData).toRequestBody(JSON_MEDIA_TYPE))
            .build()
        doRequest(request).resolveResponse<Response<Void>>(ERROR_PROJECT_EXISTED)
        return true
    }

    fun updateProjectShareEnabled(userId: String, projectId: String, enabled: Boolean): Boolean {
        logger.info("updateProjectShareEnabled, userId: $userId, projectId: $projectId, enabled: $enabled")
        val url = "${getGatewayUrl()}/bkrepo/api/service/repository/api/project/$projectId/share/enabled" +
            "?enabled=$enabled"
        val request = Request.Builder()
            .url(url)
            .headers(getCommonHeaders(userId, projectId).toHeaders())
            .put("".toRequestBody(JSON_MEDIA_TYPE))
            .build()
        doRequest(request).resolveResponse<Response<Void>>()
        return true
    }

    private fun createGenericRepo(
        userId: String,
        projectId: String,
        repoName: String,
        storageCredentialsKey: String? = null,
        display: Boolean = true
    ) {
        logger.info("createRepo, userId: $userId, projectId: $projectId, repoName: $repoName")
        val requestData = RepoCreateRequest(
            category = RepositoryCategory.LOCAL,
            name = repoName,
            projectId = projectId,
            type = RepositoryType.GENERIC,
            public = false,
            description = "storage for devops ci $repoName",
            storageCredentialsKey = storageCredentialsKey,
            display = display
        )
        val request = Request.Builder()
            .url("${getGatewayUrl()}/bkrepo/api/service/repository/api/repo")
            .headers(getCommonHeaders(userId, projectId).toHeaders())
            .post(objectMapper.writeValueAsString(requestData).toRequestBody(JSON_MEDIA_TYPE))
            .build()
        doRequest(request).resolveResponse<Response<Void>>(ERROR_REPO_EXISTED)
    }

    /**
     * 确认大变量仓库存在。创建成功时报文是 code=0、data=null，不能用 data 判断结果。
     * 仓库重名返回 [ERROR_REPO_EXISTED]，同样视为已存在。其它失败抛出，由调用方决定是否重试。
     */
    fun ensureVariableRepo(userId: String, projectId: String) {
        try {
            createGenericRepo(userId = userId, projectId = projectId, repoName = REPO_VARIABLE, display = false)
        } catch (ignored: RemoteServiceException) {
            if (ignored.errorCode == ERROR_REPO_EXISTED) {
                return
            }
            throw ignored
        }
    }

    private fun businessCode(content: String): Int? {
        val codeNode = runCatching { objectMapper.readTree(content).get("code") }.getOrNull() ?: return null
        return businessCodeOf(codeNode)
    }

    private fun businessCodeOf(codeNode: JsonNode): Int? {
        if (!codeNode.isNumber && !codeNode.isTextual) {
            return null
        }
        return codeNode.asText().toIntOrNull()
    }

    fun getFileSize(userId: String, projectId: String, repoName: String, path: String): NodeSizeInfo {
        logger.info("getFileSize, userId: $userId, projectId: $projectId, repoName: $repoName, path: $path")
        val url = "${getGatewayUrl()}/bkrepo/api/service/repository/api/node/size/$projectId/$repoName/$path"
        val request = Request.Builder()
            .url(url)
            .headers(getCommonHeaders(userId, projectId).toHeaders())
            .get()
            .build()
        return doRequest(request).resolveResponse<Response<NodeSizeInfo>>()!!.data!!
    }

    fun setMetadata(userId: String, projectId: String, repoName: String, path: String, metadata: Map<String, String>) {
        logger.info(
            "setMetadata, userId: $userId, projectId: $projectId, repoName: $repoName, path: $path," +
                    " metadata: $metadata"
        )
        val url = "${getGatewayUrl()}/bkrepo/api/service/repository/api/metadata/$projectId/$repoName/$path"
        // nodeMetadata 是当前字段（报告归档走它）；metadata 保留给仍认旧字段的制品库
        val requestData = UserMetadataSaveRequest(
            metadata = metadata,
            nodeMetadata = metadata.map { (key, value) -> MetadataModel(key, value) }
        )
        val request = Request.Builder()
            .url(url)
            .headers(getCommonHeaders(userId, projectId).toHeaders())
            .post(objectMapper.writeValueAsString(requestData).toRequestBody(JSON_MEDIA_TYPE)).build()
        doRequest(request).resolveResponse<Response<Void>>()
    }

    fun listMetadata(userId: String, projectId: String, repoName: String, path: String): Map<String, String> {
        logger.info("listMetadata, userId: $userId, projectId: $projectId, repoName: $repoName, path: $path")
        val url = "${getGatewayUrl()}/bkrepo/api/service/repository/api/metadata/$projectId/$repoName/$path"
        val request = Request.Builder()
            .url(url)
            .headers(getCommonHeaders(userId, projectId).toHeaders())
            .get()
            .build()
        return doRequest(request).resolveResponse<Response<Map<String, Any>>>()!!.data!!
            .mapValues { it.value.toString() }
    }

    @Deprecated(message = "api已废弃", replaceWith = ReplaceWith("listFilePage"))
    fun listFile(
        userId: String,
        projectId: String,
        repoName: String,
        path: String,
        includeFolders: Boolean = false,
        deep: Boolean = false
    ): List<FileInfo> {
        logger.info(
            "listFile, userId: $userId, projectId: $projectId, repoName: $repoName, path: $path," +
                    " includeFolders: $includeFolders, deep: $deep"
        )
        val url = "${getGatewayUrl()}/bkrepo/api/service/generic/list/$projectId/$repoName/$path" +
                "?deep=$deep&includeFolder=$includeFolders"
        val request = Request.Builder()
            .url(url)
            .headers(getCommonHeaders(userId, projectId).toHeaders())
            .get()
            .build()
        return doRequest(request).resolveResponse<Response<List<FileInfo>>>()!!.data!!
    }

    fun listFilePage(
        userId: String,
        projectId: String,
        repoName: String,
        path: String,
        includeFolders: Boolean = false,
        deep: Boolean = false,
        page: Int,
        pageSize: Int,
        modifiedTimeDesc: Boolean
    ): Page<NodeInfo> {
        logger.info(
            "listFilePage, userId: $userId, projectId: $projectId, repoName: $repoName, path: $path," +
                    " includeFolders: $includeFolders, deep: $deep, page: $page, pageSize: $pageSize"
        )
        val direction = if (modifiedTimeDesc) Direction.DESC.name else Direction.ASC.name
        val url = "${getGatewayUrl()}/bkrepo/api/service/repository/api/node/page/$projectId/$repoName/$path" +
                "?deep=$deep&includeFolder=$includeFolders&includeMetadata=true&pageNumber=$page&pageSize=$pageSize" +
                "&sortProperty=lastModifiedDate&direction=$direction"
        val request = Request.Builder()
            .url(url)
            .headers(getCommonHeaders(userId, projectId).toHeaders())
            .get()
            .build()
        return doRequest(request).resolveResponse<Response<Page<NodeInfo>>>()!!.data!!
    }

    fun uploadFile(
        userId: String,
        projectId: String,
        repoName: String,
        path: String,
        inputStream: InputStream,
        properties: Map<String, String>? = null,
        gatewayUrl: String? = null,
        fileSizeLimitInMB: Int = 0
    ) {
        logger.info(
            "uploadFile, userId: $userId, projectId: $projectId, repoName: $repoName, path: $path," +
                    " fileSizeLimitInMB: $fileSizeLimitInMB"
        )
        if (PathUtil.isFolder(path)) {
            throw ErrorCodeException(errorCode = INVALID_CUSTOM_ARTIFACTORY_PATH)
        }
        val gateway = gatewayUrl ?: getGatewayUrl()
        val url = "$gateway/bkrepo/api/service/generic/$projectId/$repoName/$path"
        val requestBody = object : RequestBody() {
            override fun writeTo(sink: BufferedSink) {
                val limit = if (fileSizeLimitInMB > 0) {
                    fileSizeLimitInMB * 1024 * 1024L
                } else {
                    Long.MAX_VALUE
                }
                var bytesCopied: Long = 0
                val buffer = ByteArray(STREAM_BUFFER_SIZE)
                var bytes = inputStream.read(buffer)
                while (bytes >= 0) {
                    sink.write(buffer, 0, bytes)
                    bytesCopied += bytes
                    if (bytesCopied > limit) {
                        sink.closeQuietly()
                        throw ErrorCodeException(
                            errorCode = FILE_SIZE_EXCEEDS_LIMIT,
                            params = arrayOf("${fileSizeLimitInMB}MB")
                        )
                    }
                    bytes = inputStream.read(buffer)
                }
                sink.flush()
            }

            override fun contentType(): MediaType? {
                return "application/octet-stream".toMediaTypeOrNull()
            }
        }

        // 生成归档头部
        val header = getCommonHeaders(userId, projectId)
        header[BK_REPO_OVERRIDE] = "true"
        properties?.forEach {
            header["$METADATA_PREFIX${it.key}"] = it.value
        }
        val request = Request.Builder()
            .url(url)
            .headers(header.toHeaders())
            .put(requestBody).build()
        doRequest(request).resolveResponse<Response<Void>>()
    }

    fun uploadLocalFile(userId: String, projectId: String, repoName: String, path: String, file: File) {
        logger.info(
            "uploadLocalFile, userId: $userId, projectId: $projectId, repoName: $repoName, path: $path," +
                    " localFile: ${file.canonicalPath}"
        )
        uploadLocalFile(
            userId = userId,
            projectId = projectId,
            repoName = repoName,
            path = path,
            file = file,
            gatewayFlag = true
        )
    }

    fun uploadLocalFile(
        userId: String,
        projectId: String,
        repoName: String,
        path: String,
        file: File,
        gatewayFlag: Boolean = true,
        bkrepoApiUrl: String? = null,
        userName: String? = null,
        password: String? = null,
        properties: Map<String, String>? = null,
        gatewayUrl: String? = null
    ) {
        logger.info(
            "uploadLocalFile, projectId: $projectId, repoName: $repoName, path: $path," +
                    " localFile: ${file.canonicalPath}"
        )
        val gateway = gatewayUrl ?: getGatewayUrl()
        val repoUrlPrefix = if (gatewayFlag) "$gateway/bkrepo/api/service/generic" else bkrepoApiUrl
        val url = "$repoUrlPrefix/$projectId/$repoName/${path.removePrefix("/")}"
        val requestBuilder = Request.Builder()
            .url(url)
        // 生成归档头部
        val header = getCommonHeaders(userId, projectId)
        if (userName != null && password != null) {
            header["Authorization"] = Credentials.basic(userName, password)
        }
        header[BK_REPO_OVERRIDE] = "true"
        properties?.forEach {
            header["$METADATA_PREFIX${it.key}"] = tryEncode(it.value)
        }
        requestBuilder.headers(header.toHeaders())
            .put(file.asRequestBody("application/octet-stream".toMediaTypeOrNull()))
        val request = requestBuilder.build()
        doRequest(request).resolveResponse<Response<Void>>()
    }

    private fun tryEncode(str: String?): String {
        return if (str.isNullOrBlank()) {
            ""
        } else {
            URLEncoder.encode(str, "UTF-8")
        }
    }

    fun delete(userId: String, projectId: String, repoName: String, path: String) {
        logger.info("delete, userId: $userId, projectId: $projectId, repoName: $repoName, path: $path")
        val url = "${getGatewayUrl()}/bkrepo/api/service/repository/api/node/$projectId/$repoName/$path"
        val request = Request.Builder()
            .url(url)
            .headers(getCommonHeaders(userId, projectId).toHeaders())
            .delete()
            .build()
        doRequest(request).resolveResponse<Response<Void>>()
    }

    fun deleteNode(userName: String, projectId: String, repoName: String, path: String, authorization: String) {
        logger.info("delete,  projectId: $projectId, repoName: $repoName, path: $path")
        val url = "${getGatewayUrl()}/bkrepo/api/service/repository/api/node/delete/$projectId/$repoName/$path"
        val headers = getCommonHeaders(userName, projectId).apply {
            put("Authorization", authorization)
        }
        val request = Request.Builder()
            .url(url)
            .headers(headers.toHeaders())
            .delete()
            .build()
        doRequest(request).resolveResponse<Response<Void>>()
    }

    fun move(userId: String, projectId: String, repoName: String, fromPath: String, toPath: String) {
        logger.info(
            "move, userId: $userId, projectId: $projectId, repoName: $repoName, fromPath: $fromPath," +
                    " toPath: $toPath"
        )
        val url = "${getGatewayUrl()}/bkrepo/api/service/repository/api/node/move"
        val requestData = UserNodeMoveCopyRequest(
            srcProjectId = projectId,
            srcRepoName = repoName,
            srcFullPath = fromPath,
            destProjectId = projectId,
            destRepoName = repoName,
            destFullPath = toPath,
            overwrite = true
        )
        val request = Request.Builder()
            .url(url)
            .headers(getCommonHeaders(userId, projectId).toHeaders())
            .post(
                objectMapper.writeValueAsString(requestData).toRequestBody(JSON_MEDIA_TYPE)
            ).build()
        doRequest(request).resolveResponse<Response<Void>>()
    }

    fun copy(
        userId: String,
        fromProject: String,
        fromRepo: String,
        fromPath: String,
        toProject: String,
        toRepo: String,
        toPath: String
    ) {
        logger.info(
            "copy, userId: $userId, fromProject: $fromProject, fromRepo: $fromRepo, fromPath: $fromPath," +
                    " toProject: $toProject, toRepo: $toRepo, toPath: $toPath"
        )
        val url = "${getGatewayUrl()}/bkrepo/api/service/repository/api/node/copy"
        val requestData = UserNodeMoveCopyRequest(
            srcProjectId = fromProject,
            srcRepoName = fromRepo,
            srcFullPath = fromPath,
            destProjectId = toProject,
            destRepoName = toRepo,
            destFullPath = toPath,
            overwrite = true
        )
        val request = Request.Builder()
            .url(url)
            .headers(getCommonHeaders(userId, fromProject).toHeaders())
            .post(objectMapper.writeValueAsString(requestData).toRequestBody(JSON_MEDIA_TYPE)).build()
        doRequest(request).resolveResponse<Response<Void>>()
    }

    fun rename(userId: String, projectId: String, repoName: String, fromPath: String, toPath: String) {
        logger.info(
            "rename, userId: $userId, projectId: $projectId, repoName: $repoName, fromPath: $fromPath," +
                    " toPath: $toPath"
        )
        val url = "${getGatewayUrl()}/bkrepo/api/service/repository/api/node/rename"
        val requestData = UserNodeRenameRequest(projectId, repoName, fromPath, toPath)
        val request = Request.Builder()
            .url(url)
            .headers(getCommonHeaders(userId, projectId).toHeaders())
            .post(objectMapper.writeValueAsString(requestData).toRequestBody(JSON_MEDIA_TYPE))
            .build()
        doRequest(request).resolveResponse<Response<Void>>()
    }

    fun mkdir(userId: String, projectId: String, repoName: String, path: String) {
        logger.info("mkdir, path: $path")
        val url = "${getGatewayUrl()}/bkrepo/api/service/repository/api/node/$projectId/$repoName/$path"
        val request = Request.Builder()
            .url(url)
            .headers(getCommonHeaders(userId, projectId).toHeaders())
            .post(RequestBody.create(null, ""))
            .build()
        doRequest(request).resolveResponse<Response<Void>>()
    }

    fun getFileDetail(userId: String, projectId: String, repoName: String, path: String): NodeDetail? {
        logger.info("getFileInfo, projectId:$projectId, repoName: $repoName, path: $path")
        val url = "${getGatewayUrl()}/bkrepo/api/service/repository/api/node/$projectId/$repoName/${
            path.replace(
                "#",
                "%23"
            )
        }"
        val request = Request.Builder()
            .url(url)
            .headers(getCommonHeaders(userId, projectId).toHeaders())
            .get()
            .build()
        val nodeDetail = doRequest(request).resolveResponse<Response<NodeDetail>>()!!.data ?: return null
        return nodeDetail.copy(md5 = ignoreFakeChecksum(nodeDetail.md5), sha256 = ignoreFakeChecksum(nodeDetail.sha256))
    }

    fun matchBkRepoFile(
        userId: String,
        srcPath: String,
        projectId: String,
        pipelineId: String,
        buildId: String,
        isCustom: Boolean
    ): List<BkRepoFile> {
        logger.info(
            "matchBkRepoFile, userId: $userId, srcPath: $srcPath, projectId: $projectId," +
                    " pipelineId: $pipelineId, buildId: $buildId, isCustom: $isCustom"
        )
        val repoName: String
        val filePath: String
        val fileName: String
        if (isCustom) {
            val normalizedPath = "/${srcPath.removePrefix("./").removePrefix("/")}"
            repoName = "custom"
            filePath = PathUtil.getParentFolder(normalizedPath)
            fileName = PathUtil.getFileName(normalizedPath)
        } else {
            repoName = "pipeline"
            filePath = "/$pipelineId/$buildId/"
            fileName = PathUtil.getFileName(srcPath)
        }

        return queryByPathEqOrNameMatchOrMetadataEqAnd(
            userId = userId,
            projectId = projectId,
            repoNames = listOf(repoName),
            filePaths = listOf(filePath),
            fileNames = listOf(fileName),
            metadata = mapOf(),
            page = 0,
            pageSize = 10000
        ).records.map {
            BkRepoFile(
                fullPath = it.fullPath,
                displayPath = it.fullPath,
                size = it.size,
                folder = it.folder
            )
        }
    }

    fun getFileDownloadUrl(param: ArtifactorySearchParam): List<String> {
        logger.info("getFileDownloadUrl, param: $param")
        val repoName = if (param.custom) "custom" else "pipeline"
        val files = matchBkRepoFile(
            userId = param.userId,
            srcPath = param.regexPath,
            projectId = param.projectId,
            pipelineId = param.pipelineId,
            buildId = param.buildId,
            isCustom = param.custom
        )
        logger.info("match files: $files")
        return files.map {
            "${getGatewayUrl()}/bkrepo/api/service/generic/${param.projectId}/$repoName${it.fullPath}"
        }
    }

    fun downloadFile(userId: String, projectId: String, repoName: String, fullPath: String, destFile: File) {
        val url = "${getGatewayUrl()}/bkrepo/api/service/generic/$projectId/$repoName/${fullPath.removePrefix("/")}"
        OkhttpUtils.downloadFile(
            url,
            destFile,
            getCommonHeaders(userId, projectId)
        )
    }

    fun downloadFile(
        userId: String,
        projectId: String,
        repoName: String,
        fullPath: String,
        outputStream: OutputStream,
        connectTimeoutSeconds: Long? = null,
        readTimeoutSeconds: Long? = null
    ) {
        val url = "${getGatewayUrl()}/bkrepo/api/service/generic/$projectId/$repoName/${fullPath.removePrefix("/")}"
        val request = Request.Builder().url(url)
            .headers(getCommonHeaders(userId, projectId).toHeaders())
            .get()
            .build()
        val call = if (connectTimeoutSeconds == null || readTimeoutSeconds == null) {
            OkhttpUtils.doHttp(request)
        } else {
            timeoutClient(connectTimeoutSeconds, readTimeoutSeconds).newCall(request).execute()
        }
        call.use { response ->
            if (response.code == 404) {
                logger.warn("file($url) not found")
                throw NotFoundException("File is not exist!")
            }
            if (!response.isSuccessful) {
                val responseContent = response.body?.string()
                logger.warn("download file($url) failed, code ${response.code}, content: $responseContent")
                throw RemoteServiceException("download file failed", response.code, responseContent)
            }
            FileCopyUtils.copy(response.body!!.byteStream(), outputStream)
        }
    }

    fun listFileByPattern(
        userId: String,
        projectId: String,
        pipelineId: String,
        buildId: String,
        repoName: String,
        pathPattern: String
    ): List<FileInfo> {
        logger.info(
            "listFileByPattern, userId: $userId, projectId: $projectId, pipelineId: $pipelineId," +
                    " buildId: $buildId, repoName: $repoName, pathPattern: $pathPattern"
        )
        return if (pathPattern.endsWith("/")) {
            val path = if (repoName == "pipeline") {
                "$pipelineId/$buildId/${pathPattern.removeSuffix("/")}"
            } else {
                pathPattern.removeSuffix("/")
            }
            listFile(userId, projectId, repoName, path, includeFolders = false, deep = false)
        } else {
            val f = File(pathPattern)
            val path = if (f.parent.isNullOrBlank()) {
                if (repoName == "pipeline") {
                    "$pipelineId/$buildId"
                } else {
                    ""
                }
            } else {
                if (repoName == "pipeline") {
                    "$pipelineId/$buildId/${f.parent}"
                } else {
                    f.parent
                }
            }
            val regex = f.name
            val matcher = FileSystems.getDefault().getPathMatcher("glob:$regex")
            listFile(userId, projectId, repoName, path, includeFolders = false, deep = false).filter {
                matcher.matches(Paths.get(it.name))
            }
        }
    }

    fun downloadFileByPattern(
        userId: String,
        projectId: String,
        pipelineId: String,
        buildId: String,
        repoName: String,
        pathPattern: String,
        destPath: String
    ): List<File> {
        logger.info(
            "downloadFileByPattern, userId: $userId, projectId: $projectId, pipelineId: $pipelineId," +
                    " buildId: $buildId, repoName: $repoName, pathPattern: $pathPattern, destPath: $destPath"
        )
        val fileList = listFileByPattern(
            userId,
            projectId,
            pipelineId,
            buildId,
            repoName,
            pathPattern
        )
        logger.info("match files: ${fileList.map { it.fullPath }}")

        val destFiles = mutableListOf<File>()
        fileList.forEach {
            val destFile = File(destPath, it.name)
            downloadFile(userId, projectId, repoName, it.fullPath, destFile)
            destFiles.add(destFile)
            logger.info("save file : ${destFile.canonicalPath} (${destFile.length()})")
        }
        return destFiles
    }

    fun createShareUri(
        creatorId: String,
        projectId: String,
        repoName: String,
        fullPath: String,
        downloadUsers: List<String>,
        downloadIps: List<String>,
        timeoutInSeconds: Long,
        bkrepoPrefixUrl: String? = null,
        userName: String? = null,
        password: String? = null
    ): String {
        logger.info(
            "createShareUri, creatorId: $creatorId, projectId: $projectId, repoName: $repoName, " +
                    "fullPath: $fullPath, downloadUsers: $downloadUsers, downloadIps: $downloadIps, " +
                    "timeoutInSeconds: $timeoutInSeconds"
        )
        val repoUrlPrefix = if (bkrepoPrefixUrl.isNullOrBlank()) {
            "${getGatewayUrl()}/bkrepo/api/service"
        } else {
            bkrepoPrefixUrl
        }
        val url = "$repoUrlPrefix/repository/api/share/$projectId/$repoName/${
            fullPath.removePrefix("/").replace(
                "#",
                "%23"
            )
        }"
        val requestData = ShareRecordCreateRequest(
            authorizedUserList = downloadUsers,
            authorizedIpList = downloadIps,
            expireSeconds = timeoutInSeconds
        )
        val requestBody = objectMapper.writeValueAsString(requestData)
        val header = getCommonHeaders(creatorId, projectId)
        if (userName != null && password != null) {
            header[AUTH_HEADER_IAM_TOKEN] = Credentials.basic(userName, password)
        }
        val request = Request.Builder()
            .url(url)
            .headers(header.toHeaders())
            .post(requestBody.toRequestBody(JSON_MEDIA_TYPE))
            .build()
        return doRequest(request).resolveResponse<Response<ShareRecordInfo>>()!!.data!!.shareUrl
    }

    fun createTemporaryAccessUrl(
        temporaryUrlCreateRequest: TemporaryUrlCreateRequest,
        bkrepoPrefixUrl: String,
        userName: String,
        password: String
    ): List<TemporaryAccessUrl> {
        val url = "$bkrepoPrefixUrl/generic/temporary/url/create"
        val requestBody = objectMapper.writeValueAsString(temporaryUrlCreateRequest)
        val header = mutableMapOf<String, String>()
        header[AUTH_HEADER_IAM_TOKEN] = Credentials.basic(userName, password)
        val request = Request.Builder()
            .url(url)
            .headers(header.toHeaders())
            .post(requestBody.toRequestBody(JSON_MEDIA_TYPE))
            .build()
        return doRequest(request).resolveResponse<Response<List<TemporaryAccessUrl>>>()!!.data!!
    }

    fun apkDefender(
        userId: String,
        projectId: String,
        repoName: String,
        fullPath: String,
        userIds: Collection<String>,
        batchSize: Int
    ): ApkDefenderTasks {
        logger.info(
            "apkDefender , projectId: $projectId , repoName: $repoName , fullPath: $fullPath , " +
                    "userIds: $userIds, batchSize: $batchSize"
        )
        val url = "${getGatewayUrl()}/bkrepo/api/external/analyst/api/ext/apk/defender"
        val apkDefenderRequest = ApkDefenderRequest(
            projectId = projectId,
            repoName = repoName,
            fullPath = fullPath,
            users = userIds,
            batchSize = batchSize
        )
        val request = Request.Builder()
            .url(url)
            .headers(getCommonHeaders(userId, projectId).toHeaders())
            .post(objectMapper.writeValueAsString(apkDefenderRequest).toRequestBody(JSON_MEDIA_TYPE))
            .build()
        return doRequest(request).resolveResponse<Response<ApkDefenderTasks>>()!!.data!!
    }

    fun checkApkDefenderTask(projectId: String, userId: String, taskId: String): Boolean {
        logger.info("checkApkDefenderTask , taskId : $taskId")
        val url = "${getGatewayUrl()}/bkrepo/api/external/analyst/api/scan/tasks/$taskId"
        val request = Request.Builder()
            .url(url)
            .headers(getCommonHeaders(userId, projectId).toHeaders())
            .get()
            .build()
        val data = doRequest(request).resolveResponse<Response<ScanTask>>()!!.data!!
        return data.status == "FINISHED"
    }

    fun createTemporaryToken(
        userId: String,
        projectId: String,
        repoName: String,
        fullPath: String,
        timeoutInSeconds: Long,
        type: TokenType
    ): String {
        val url = "${getGatewayUrl()}/bkrepo/api/service/generic/temporary/token/create"
        val requestData = TemporaryTokenCreateRequest(
            projectId = projectId,
            repoName = repoName,
            fullPathSet = setOf(fullPath),
            expireSeconds = timeoutInSeconds,
            type = type
        )
        val requestBody = objectMapper.writeValueAsString(requestData)
        val request = Request.Builder().url(url)
            .headers(getCommonHeaders(userId, projectId).toHeaders())
            .post(requestBody.toRequestBody(JSON_MEDIA_TYPE))
            .build()
        return doRequest(request).resolveResponse<Response<List<TemporaryAccessToken>>>()!!.data!!.first().token
    }

    fun createTemporaryAccessUrls(
        userId: String,
        projectId: String,
        repoName: String,
        fullPathSet: Set<String>,
        downloadUsersSet: Set<String>,
        downloadIpsSet: Set<String>,
        permits: Int?,
        timeoutInSeconds: Long
    ): List<String> {
        logger.info(
            "createTemporaryAccessUrl, userId: $userId, projectId: $projectId, repoName: $repoName, " +
                    "fullPathSet: $fullPathSet, downloadUsersSet: $downloadUsersSet, downloadIps: $downloadIpsSet," +
                    " timeoutInSeconds: $timeoutInSeconds"
        )
        val url = "${getGatewayUrl()}/bkrepo/api/service/generic/temporary/url/create"
        val requestData = TemporaryTokenCreateRequest(
            projectId = projectId,
            repoName = repoName,
            fullPathSet = fullPathSet,
            authorizedUserSet = downloadUsersSet,
            authorizedIpSet = downloadIpsSet,
            expireSeconds = timeoutInSeconds,
            permits = permits,
            type = TokenType.DOWNLOAD
        )
        val requestBody = objectMapper.writeValueAsString(requestData)
        val request = Request.Builder()
            .url(url)
            .headers(getCommonHeaders(userId, projectId).toHeaders())
            .post(requestBody.toRequestBody(JSON_MEDIA_TYPE)).build()
        return doRequest(request).resolveResponse<Response<List<TemporaryAccessUrl>>>()!!.data!!
            .map { "${it.url}&download=true" }
    }

    fun queryByNameAndMetadata(
        userId: String,
        projectId: String, // eq
        repoNames: List<String>, // eq or
        fileNames: List<String>, // match or
        metadata: Map<String, String>, // eq and
        qualityMetadata: List<Pair<String, String>>, // eq or
        page: Int,
        pageSize: Int
    ): QueryData {
        logger.info(
            "queryByRepoAndMetadata, userId: $userId, projectId: $projectId, repoNames: $repoNames," +
                    " fileNames: $fileNames, metadata: $metadata, page: $page, pageSize: $pageSize"
        )
        val projectRule = Rule.QueryRule("projectId", projectId, OperationType.EQ)
        val ruleList = mutableListOf<Rule>(projectRule, Rule.QueryRule("folder", false, OperationType.EQ))
        if (repoNames.isNotEmpty()) {
            val repoRule = Rule.QueryRule("repoName", repoNames, OperationType.IN)
            ruleList.add(repoRule)
        }
        if (fileNames.isNotEmpty()) {
            val fileNameRule = Rule.NestedRule(fileNames.map {
                Rule.QueryRule("name", it, OperationType.MATCH)
            }.toMutableList(), Rule.NestedRule.RelationType.OR)
            ruleList.add(fileNameRule)
        }
        if (metadata.isNotEmpty()) {
            val metadataRule = Rule.NestedRule(metadata.map {
                Rule.QueryRule("metadata.${it.key}", it.value, OperationType.EQ)
            }.toMutableList())
            ruleList.add(metadataRule)
        }
        if (qualityMetadata.isNotEmpty()) {
            val qualityRule = Rule.NestedRule(qualityMetadata.map {
                Rule.QueryRule("metadata.${it.first}", it.second, OperationType.EQ)
            }.toMutableList(), Rule.NestedRule.RelationType.OR)
            ruleList.add(qualityRule)
        }
        val rule = Rule.NestedRule(ruleList, Rule.NestedRule.RelationType.AND)

        return query(
            userId = userId,
            projectId = projectId,
            rule = rule,
            page = page,
            pageSize = pageSize,
            sortBy = "lastModifiedDate",
            direction = Sort.Direction.DESC
        )
    }

    fun queryByPathEqOrNameMatchOrMetadataEqAnd(
        userId: String,
        projectId: String, // eq
        repoNames: List<String>, // eq or
        filePaths: List<String>, // eq or
        fileNames: List<String>, // match or
        metadata: Map<String, String>, // eq and
        page: Int,
        pageSize: Int,
        sortBy: String? = null,
        direction: Sort.Direction? = null
    ): QueryData {
        logger.info(
            "queryByPathEqOrNameMatchOrMetadataEqAnd, userId: $userId, projectId: $projectId," +
                    " repoNames: $repoNames, filePaths: $filePaths, fileNames: $fileNames, metadata: $metadata," +
                    " page: $page, pageSize: $pageSize"
        )
        val projectRule = Rule.QueryRule("projectId", projectId, OperationType.EQ)
        val repoRule = Rule.QueryRule("repoName", repoNames, OperationType.IN)
        val ruleList = mutableListOf<Rule>(projectRule, repoRule, Rule.QueryRule("folder", false, OperationType.EQ))
        if (filePaths.isNotEmpty()) {
            val filePathRule = Rule.NestedRule(filePaths.map {
                Rule.QueryRule("path", it, OperationType.EQ)
            }.toMutableList(), Rule.NestedRule.RelationType.OR)
            ruleList.add(filePathRule)
        }
        if (fileNames.isNotEmpty()) {
            val fileNameRule = Rule.NestedRule(fileNames.map {
                Rule.QueryRule("name", it, OperationType.MATCH)
            }.toMutableList(), Rule.NestedRule.RelationType.OR)
            ruleList.add(fileNameRule)
        }
        if (metadata.isNotEmpty()) {
            val metadataRule = Rule.NestedRule(metadata.map {
                Rule.QueryRule("metadata.${it.key}", it.value, OperationType.EQ)
            }.toMutableList(), Rule.NestedRule.RelationType.AND)
            ruleList.add(metadataRule)
        }
        val rule = Rule.NestedRule(ruleList, Rule.NestedRule.RelationType.AND)

        return query(userId, projectId, rule, page, pageSize, sortBy, direction)
    }

    private fun getPathNameAndRule(path: String, name: String): Rule.NestedRule {
        val pathRule = Rule.QueryRule("path", path, OperationType.EQ)
        val nameRule = Rule.QueryRule("name", name, if (name.contains('*')) OperationType.MATCH else OperationType.EQ)
        return Rule.NestedRule(mutableListOf(pathRule, nameRule), Rule.NestedRule.RelationType.AND)
    }

    fun queryByPathNamePairOrMetadataEqAnd(
        userId: String,
        projectId: String, // eq
        repoNames: List<String>, // eq or
        pathNamePairs: List<Pair<String, String>>, // (path eq and name match) or
        metadata: Map<String, String>, // eq and
        page: Int,
        pageSize: Int,
        sortBy: String? = null,
        direction: Sort.Direction? = null
    ): QueryData {
        logger.info(
            "queryByPathNamePairOrMetadataEqAnd, userId: $userId, projectId: $projectId," +
                    " repoNames: $repoNames, pathNamePairs: $pathNamePairs, metadata: $metadata," +
                    " page: $page, pageSize: $pageSize"
        )
        val projectRule = Rule.QueryRule("projectId", projectId, OperationType.EQ)
        val repoRule = Rule.QueryRule("repoName", repoNames, OperationType.IN)
        val ruleList = mutableListOf<Rule>(projectRule, repoRule, Rule.QueryRule("folder", false, OperationType.EQ))

        if (pathNamePairs.size == 1) {
            ruleList.add(getPathNameAndRule(pathNamePairs[0].first, pathNamePairs[0].second))
        } else if (pathNamePairs.size > 1) {
            val pathNameRules = mutableListOf<Rule>()
            pathNamePairs.forEach {
                pathNameRules.add(getPathNameAndRule(it.first, it.second))
            }
            ruleList.add(Rule.NestedRule(pathNameRules, Rule.NestedRule.RelationType.OR))
        }

        if (metadata.isNotEmpty()) {
            val metadataRule = Rule.NestedRule(metadata.map {
                Rule.QueryRule("metadata.${it.key}", it.value, OperationType.EQ)
            }.toMutableList(), Rule.NestedRule.RelationType.AND)
            ruleList.add(metadataRule)
        }
        val rule = Rule.NestedRule(ruleList, Rule.NestedRule.RelationType.AND)

        return query(userId, projectId, rule, page, pageSize, sortBy, direction)
    }

    fun queryByPattern(
        userId: String,
        projectId: String,
        repoNames: List<String>,
        fullPathPatterns: List<String>,
        metadata: Map<String, String>
    ): QueryData {
        logger.info(
            "queryByPattern, userId: $userId, projectId: $projectId, repoNames: $repoNames," +
                    " fullPathPatterns: $fullPathPatterns, metadata: $metadata"
        )
        val projectRule = Rule.QueryRule("projectId", projectId, OperationType.EQ)
        val repoRule = Rule.QueryRule("repoName", repoNames, OperationType.IN)
        val ruleList = mutableListOf<Rule>(projectRule, repoRule, Rule.QueryRule("folder", false, OperationType.EQ))
        if (fullPathPatterns.isNotEmpty()) {
            val fullPathRule = Rule.NestedRule(fullPathPatterns.map {
                Rule.QueryRule("fullPath", it, OperationType.MATCH)
            }.toMutableList(), Rule.NestedRule.RelationType.OR)
            ruleList.add(fullPathRule)
        }
        if (metadata.isNotEmpty()) {
            val metadataRule = Rule.NestedRule(metadata.map {
                Rule.QueryRule("metadata.${it.key}", it.value, OperationType.EQ)
            }.toMutableList())
            ruleList.add(metadataRule)
        }
        val rule = Rule.NestedRule(ruleList, Rule.NestedRule.RelationType.AND)

        return query(userId, projectId, rule, 0, 10000)
    }

    fun listFileByQuery(
        userId: String,
        projectId: String,
        repoName: String,
        path: String,
        includeFolders: Boolean = false,
        page: Int = 1,
        pageSize: Int = 10000
    ): QueryData {
        logger.info(
            "listFileByQuery, userId: $userId, projectId: $projectId, repoName: $repoName," +
                    " path: $path, includeFolders: $includeFolders"
        )
        val projectRule = Rule.QueryRule("projectId", projectId, OperationType.EQ)
        val repoRule = Rule.QueryRule("repoName", repoName, OperationType.EQ)
        val pathRule = Rule.QueryRule("path", "${path.removeSuffix("/")}/", OperationType.EQ)
        val ruleList = mutableListOf<Rule>(projectRule, repoRule, pathRule)
        if (!includeFolders) {
            ruleList.add(Rule.QueryRule("folder", false, OperationType.EQ))
        }
        val rule = Rule.NestedRule(ruleList, Rule.NestedRule.RelationType.AND)

        val queryModel = QueryModel(
            page = PageLimit(page, pageSize),
            sort = Sort(listOf("lastModifiedDate"), Sort.Direction.DESC),
            select = mutableListOf(),
            rule = rule
        )
        return query(userId, projectId, queryModel)
    }

    // 更新文件(目前只支持更新过期时间)
    fun update(
        userId: String,
        projectId: String,
        repoName: String,
        path: String,
        expires: Int
    ) {
        logger.info("update , userId:$userId, projectId:$projectId , repo:$repoName , path:$path , expires:$expires")
        val request = Request.Builder()
            .url("${getGatewayUrl()}/bkrepo/api/service/repository/api/node/update/$projectId/$repoName/$path")
            .headers(getCommonHeaders(userId, projectId).toHeaders())
            .post(
                objectMapper.writeValueAsString(mapOf("expires" to expires))
                    .toRequestBody(JSON_MEDIA_TYPE)
            )
            .build()
        doRequest(request)
    }

    @SuppressWarnings("ReturnCount")
    fun allowDownload(
        userId: String,
        projectId: String,
        repoName: String,
        path: String,
        ip: String
    ): Pair<Boolean/*是否可以下载*/, String/*错误信息*/> {
        logger.info("allowDownload, userId: $userId, projectId: $projectId, repoName: $repoName, path: $path, ip: $ip")
        val url = "${getGatewayUrl()}/bkrepo/api/service/generic/allow/download/" +
                "$projectId/$repoName/$path?ip=$ip&fromApp=true"
        val request = Request.Builder()
            .url(url)
            .headers(getCommonHeaders(userId, projectId).toHeaders())
            .get()
            .build()

        try {
            return doRequest(request).resolveResponse<Response<Any>>()?.let {
                return if (it.isOk()) {
                    Pair(true, "")
                } else {
                    Pair(false, it.message ?: "Unknown Error")
                }
            } ?: Pair(false, "Unknown Error")
        } catch (e: Exception) {
            logger.warn("allowDownload error: ${e.message}")
            return Pair(false, e.message ?: "Unknown Error")
        }
    }

    fun getPackageVersionInfo(
        userId: String,
        projectId: String,
        repoName: String,
        packageKey: String,
        version: String? = null,
        metadata: Map<String, String>? = null
    ): PackageVersionInfo {
        val url = "${getGatewayUrl()}/bkrepo/api/service/docker/ext/version/detail/$projectId/$repoName" +
                "?packageKey=$packageKey&version=$version"
        val request = Request.Builder().url(url).headers(getCommonHeaders(userId, projectId).toHeaders()).get().build()
        return doRequest(request).resolveResponse<Response<PackageVersionInfo>>()!!.data!!
    }

    fun listDir(
        userId: String,
        projectId: String,
        repoName: String,
        path: String?,
        name: String?,
        page: Int,
        pageSize: Int
    ): QueryData {
        if (path.isNullOrBlank() && name.isNullOrBlank()) {
            throw IllegalArgumentException()
        }
        val projectRule = Rule.QueryRule("projectId", projectId)
        val repoRule = Rule.QueryRule("repoName", repoName)
        val folderRule = Rule.QueryRule("folder", true)
        val ruleList = mutableListOf<Rule>(projectRule, repoRule, folderRule)
        if (!path.isNullOrBlank()) {
            ruleList.add(Rule.QueryRule("path", PathUtils.normalizePath(path)))
        }
        if (!name.isNullOrBlank()) {
            ruleList.add(Rule.QueryRule("name", name, OperationType.MATCH))
        }
        val rule = Rule.NestedRule(ruleList, Rule.NestedRule.RelationType.AND)
        return query(userId, projectId, rule, page, pageSize)
    }

    fun createReplicaTask(
        userId: String,
        projectId: String,
        repoName: String,
        fullPath: String,
        taskType: ReplicaType = ReplicaType.EDGE_PULL
    ) {
        val url = "${getGatewayUrl()}/bkrepo/api/service/replication/api/task/edge/create"
        val taskCreateRequest = ReplicaTaskCreateRequest(
            name = "$fullPath-${UUID.randomUUID()}",
            localProjectId = projectId,
            replicaObjectType = ReplicaObjectType.PATH,
            replicaTaskObjects = listOf(
                ReplicaObjectInfo(
                    localRepoName = repoName,
                    remoteProjectId = projectId,
                    remoteRepoName = repoName,
                    repoType = RepositoryType.GENERIC,
                    packageConstraints = null,
                    pathConstraints = listOf(PathConstraint(fullPath))
                )
            ),
            replicaType = taskType,
            setting = ReplicaSetting(conflictStrategy = ConflictStrategy.OVERWRITE),
            remoteClusterIds = emptySet()
        )
        val request = Request.Builder().url(url).headers(getCommonHeaders(userId, projectId).toHeaders())
            .post(taskCreateRequest.toJsonString().toRequestBody(JSON_MEDIA_TYPE))
            .build()
        doRequest(request).resolveResponse<Response<Void>>()
    }

    private fun query(
        userId: String,
        projectId: String,
        rule: Rule,
        page: Int,
        pageSize: Int,
        sortBy: String? = null,
        direction: Sort.Direction? = null
    ): QueryData {
        logger.info("query, userId: $userId, rule: $rule, page: $page, pageSize: $pageSize")
        val queryModel = QueryModel(
            page = PageLimit(page, pageSize),
            sort = if (!sortBy.isNullOrBlank() && direction != null) {
                Sort(listOf(sortBy), direction)
            } else {
                Sort(listOf("fullPath"), Sort.Direction.ASC)
            },
            select = mutableListOf(),
            rule = rule
        )
        return query(userId, projectId, queryModel)
    }

    private fun query(userId: String, projectId: String, queryModel: QueryModel): QueryData {
        logger.info("query, userId: $userId, queryModel: $queryModel")
        val url = "${getGatewayUrl()}/bkrepo/api/service/repository/api/node/search"
        val requestBody = objectMapper.writeValueAsString(queryModel)
        logger.info("requestBody: $requestBody")
        val request = Request.Builder()
            .url(url)
            .headers(getCommonHeaders(userId, projectId).toHeaders())
            .post(requestBody.toRequestBody(JSON_MEDIA_TYPE))
            .build()
        val queryData = doRequest(request).resolveResponse<Response<QueryData>>()!!.data!!
        val records = queryData.records.map {
            it.copy(md5 = ignoreFakeChecksum(it.md5), sha256 = ignoreFakeChecksum(it.sha256))
        }
        return queryData.copy(records = records)
    }

    fun listArtifactQualityMetadataLabels(
        userId: String,
        projectId: String
    ): List<MetadataLabelDetail> {
        logger.info("list artifact quality metadata label, userId: $userId, projectId: $projectId")
        val url = "${getGatewayUrl()}/bkrepo/api/service/repository/api/metadata/label/$projectId"
        val request = Request.Builder()
            .url(url)
            .headers(getCommonHeaders(userId, projectId).toHeaders())
            .get()
            .build()
        return doRequest(request).resolveResponse<Response<List<MetadataLabelDetail>>>()!!.data!!
    }

    fun getArtifactQualityMetadataLabel(
        userId: String,
        projectId: String,
        labelKey: String
    ): MetadataLabelDetail {
        val url = "${getGatewayUrl()}/bkrepo/api/service/repository/api/metadata/label/$projectId/$labelKey"
        val request = Request.Builder()
            .url(url)
            .headers(getCommonHeaders(userId, projectId).toHeaders())
            .get()
            .build()
        return doRequest(request).resolveResponse<Response<MetadataLabelDetail>>()!!.data!!
    }

    fun createArtifactQualityMetadataLabel(
        userId: String,
        projectId: String,
        metadataLabel: UserLabelCreateRequest
    ) {
        val url = "${getGatewayUrl()}/bkrepo/api/service/repository/api/metadata/label/$projectId"
        val request = Request.Builder().url(url).headers(getCommonHeaders(userId, projectId).toHeaders())
            .post(metadataLabel.toJsonString().toRequestBody(JSON_MEDIA_TYPE))
            .build()
        doRequest(request).resolveResponse<Response<Void>>()
    }

    fun updateArtifactQualityMetadataLabel(
        userId: String,
        projectId: String,
        labelKey: String,
        metadataLabelUpdate: UserLabelUpdateRequest
    ) {
        val url = "${getGatewayUrl()}/bkrepo/api/service/repository/api/metadata/label/$projectId/$labelKey"
        val request = Request.Builder().url(url).headers(getCommonHeaders(userId, projectId).toHeaders())
            .put(metadataLabelUpdate.toJsonString().toRequestBody(JSON_MEDIA_TYPE))
            .build()
        doRequest(request).resolveResponse<Response<Void>>()
    }

    fun batchSaveArtifactQualityMetadataLabel(
        userId: String,
        projectId: String,
        metadataLabels: List<UserLabelCreateRequest>
    ) {
        val url = "${getGatewayUrl()}/bkrepo/api/service/repository/api/metadata/label/batch/$projectId/"
        val request = Request.Builder().url(url).headers(getCommonHeaders(userId, projectId).toHeaders())
            .post(metadataLabels.toJsonString().toRequestBody(JSON_MEDIA_TYPE))
            .build()
        doRequest(request).resolveResponse<Response<Void>>()
    }

    fun deleteArtifactQualityMetadataLabel(
        userId: String,
        projectId: String,
        labelKey: String
    ) {
        val url = "${getGatewayUrl()}/bkrepo/api/service/repository/api/metadata/label/$projectId/$labelKey"
        val request = Request.Builder().url(url).headers(getCommonHeaders(userId, projectId).toHeaders())
            .delete()
            .build()
        doRequest(request).resolveResponse<Response<Void>>()
    }

    /**
     * 查询关联对象下的 webhook 列表
     *
     * associationId 规则：
     * - PROJECT: associationId = {projectId}
     * - REPO: associationId = {projectId}:{repoName}
     * - PATH: associationId = {projectId}:{repoName}:{path}
     */
    fun listWebhooks(
        userId: String,
        projectId: String,
        associationType: BkRepoAssociationType,
        associationId: String
    ): List<BkRepoWebhook> {
        val url = "${getGatewayUrl()}/bkrepo/api/service/webhook/api/webhook/list" +
                "?associationType=${associationType.name}&associationId=$associationId"
        val request = Request.Builder()
            .url(url)
            .headers(getCommonHeaders(userId, projectId).toHeaders())
            .get()
            .build()
        return doRequest(request).resolveResponse<Response<List<BkRepoWebhook>>>()?.data ?: emptyList()
    }

    /**
     * 创建 webhook
     */
    fun createWebhook(
        userId: String,
        projectId: String,
        createRequest: BkRepoWebhookCreateRequest
    ) {
        val url = "${getGatewayUrl()}/bkrepo/api/service/webhook/api/webhook/create"
        val request = Request.Builder()
            .url(url)
            .headers(getCommonHeaders(userId, projectId).toHeaders())
            .post(objectMapper.writeValueAsString(createRequest).toRequestBody(JSON_MEDIA_TYPE))
            .build()
        doRequest(request).resolveResponse<Response<Void>>()
    }

    /**
     * 更新 webhook
     */
    fun updateWebhook(
        userId: String,
        projectId: String,
        updateRequest: BkRepoWebhookUpdateRequest
    ) {
        val url = "${getGatewayUrl()}/bkrepo/api/service/webhook/api/webhook/update"
        val request = Request.Builder()
            .url(url)
            .headers(getCommonHeaders(userId, projectId).toHeaders())
            .put(objectMapper.writeValueAsString(updateRequest).toRequestBody(JSON_MEDIA_TYPE))
            .build()
        doRequest(request).resolveResponse<Response<Void>>()
    }

    /**
     * 删除 webhook
     */
    fun deleteWebhook(
        userId: String,
        projectId: String,
        webhookId: String
    ) {
        val url = "${getGatewayUrl()}/bkrepo/api/service/webhook/api/webhook/delete/$webhookId"
        val request = Request.Builder()
            .url(url)
            .headers(getCommonHeaders(userId, projectId).toHeaders())
            .delete()
            .build()
        doRequest(request).resolveResponse<Response<Void>>()
    }

    private fun getCommonHeaders(userId: String, projectId: String): MutableMap<String, String> {
        val headers = mutableMapOf<String, String>()
        headers[BK_REPO_UID] = userId
        headers[BK_REPO_PROJECT_ID] = projectId
        headers[AUTH_HEADER_DEVOPS_PROJECT_ID] = projectId
        val devopsToken = EnvironmentUtil.gatewayDevopsToken()
        devopsToken?.let { headers[DEVOPS_TOKEN] = it }
        val traceHeader = getTraceHeader()
        traceHeader?.let { headers[BK_REPO_TRACE] = it }
        ChannelContext.getChannel()?.takeIf { it.isNotBlank() }?.let { headers[AUTH_HEADER_DEVOPS_CHANNEL] = it }
        return headers
    }

    private fun getTraceHeader(): String? {
        return try {
            val currentSpan = Span.current()
            val traceId = currentSpan.spanContext.traceId
            val spanId = currentSpan.spanContext.spanId
            "$traceId-$spanId"
        } catch (e: Exception) {
            logger.warn("get trace id failed: ${e.localizedMessage}")
            null
        }
    }

    private fun doRequest(request: Request): okhttp3.Response {
        try {
            return OkhttpUtils.doHttp(request)
        } catch (e: IOException) {
            throw RemoteServiceException("request api[${request.url.toUrl()}] error: ${e.localizedMessage}")
        }
    }

    private fun ignoreFakeChecksum(checksum: String?): String {
        if (checksum == null || checksum.toLongOrNull() == 0L) {
            return ""
        }
        return checksum
    }

    private inline fun <reified T> okhttp3.Response.resolveResponse(allowCode: Int? = null): T? {
        this.use {
            val responseContent = this.body!!.string()
            // 业务码在响应体里。HTTP 200 和非 2xx 都可能带上可忽略的码，例如创建仓库重名 251007。
            if (allowCode != null && businessCode(responseContent) == allowCode) {
                logger.info("request bkrepo api failed but it can be allowed: $responseContent")
                return null
            }
            if (this.isSuccessful) {
                return objectMapper.readValue(responseContent, jacksonTypeRef<T>())
            }

            val responseData = try {
                objectMapper.readValue<Response<Void>>(responseContent)
            } catch (e: JacksonException) {
                throw RemoteServiceException(responseContent, this.code)
            }
            throw RemoteServiceException(
                errorMessage = responseData.message ?: responseData.code.toString(),
                httpStatus = this.code,
                responseContent = responseContent,
                errorCode = responseData.code
            )
        }
    }

    fun getStoreComponentPkgSize(
        userId: String,
        projectId: String,
        repoName: String,
        fullPath: String
    ): Long? {
        // 对路径每一段做 URL encode，保留 / 分隔符，避免中文/空格/#/? 等字符引起的问题
        val encodedPath = fullPath.split("/")
            .joinToString("/") { if (it.isEmpty()) it else URLEncoder.encode(it, "UTF-8") }
        val url = "${getGatewayUrl()}/bkrepo/api/service/repository/api/node/detail/$projectId/$repoName/$encodedPath"
        val request = Request.Builder()
            .url(url)
            .headers(getCommonHeaders(userId, projectId).toHeaders())
            .get()
            .build()
        return doRequest(request).resolveResponse<Response<QueryNodeInfo>>()?.data?.size
    }

    companion object {
        private val logger = LoggerFactory.getLogger(BkRepoClient::class.java)
        private val JSON_MEDIA_TYPE = MediaTypes.APPLICATION_JSON.toMediaTypeOrNull()
        private const val METADATA_PREFIX = "X-BKREPO-META-"

        private const val BK_REPO_UID = "X-BKREPO-UID"
        private const val BK_REPO_OVERRIDE = "X-BKREPO-OVERWRITE"
        private const val BK_REPO_PROJECT_ID = "X-BKREPO-PROJECT-ID"
        private const val BK_REPO_TRACE = "b3"

        private const val DEVOPS_TOKEN = "X-DEVOPS-TOKEN"

        private const val ERROR_PROJECT_EXISTED = 251005
        private const val ERROR_REPO_EXISTED = 251007

        private const val SYSTEM_USER = "system"
        private const val BKREPO_REALM = "bkrepo"
        const val FILE_SIZE_EXCEEDS_LIMIT = "2102003" // 文件大小不能超过{0}
        const val INVALID_CUSTOM_ARTIFACTORY_PATH = "2102004" // 非法自定义仓库路径

        /** 按 (连接超时, 读超时) 复用 client，避免每次请求新建连接池。 */
        private val timeoutClients = ConcurrentHashMap<Pair<Long, Long>, OkHttpClient>()

        private fun timeoutClient(connectTimeoutSeconds: Long, readTimeoutSeconds: Long): OkHttpClient =
            timeoutClients.computeIfAbsent(connectTimeoutSeconds to readTimeoutSeconds) { (connect, read) ->
                OkhttpUtils.getOkHttpClientWithCustomTimeout(
                    connectTimeout = connect,
                    readTimeout = read,
                    writeTimeout = read
                )
            }
    }
}
