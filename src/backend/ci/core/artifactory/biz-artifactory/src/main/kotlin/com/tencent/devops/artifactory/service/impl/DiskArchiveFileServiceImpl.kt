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

package com.tencent.devops.artifactory.service.impl

import com.tencent.devops.artifactory.constant.BK_CI_ATOM_DIR
import com.tencent.devops.artifactory.constant.REPO_NAME_PLUGIN
import com.tencent.devops.artifactory.pojo.Count
import com.tencent.devops.artifactory.pojo.FileChecksums
import com.tencent.devops.artifactory.pojo.FileDetail
import com.tencent.devops.artifactory.pojo.FileInfo
import com.tencent.devops.artifactory.pojo.GetFileDownloadUrlsResponse
import com.tencent.devops.artifactory.pojo.SearchProps
import com.tencent.devops.artifactory.pojo.enums.ArtifactoryType
import com.tencent.devops.artifactory.pojo.enums.FileChannelTypeEnum
import com.tencent.devops.artifactory.pojo.enums.FileTypeEnum
import com.tencent.devops.artifactory.util.DefaultPathUtils
import com.tencent.devops.common.api.constant.CommonMessageCode
import com.tencent.devops.common.api.constant.KEY_SHA_CONTENT
import com.tencent.devops.common.api.exception.ErrorCodeException
import com.tencent.devops.common.api.pojo.Page
import com.tencent.devops.common.api.util.FileUtil
import com.tencent.devops.common.api.util.PageUtil
import com.tencent.devops.common.api.util.ShaUtils
import com.tencent.devops.common.api.util.UUIDUtil
import com.tencent.devops.common.api.util.timestamp
import com.tencent.devops.common.api.util.timestampmilli
import com.tencent.devops.common.archive.FileDigestUtils
import com.tencent.devops.common.archive.util.MimeUtil
import com.tencent.devops.common.archive.util.PathUtil
import com.tencent.devops.common.auth.api.AuthPermission
import com.tencent.devops.common.auth.api.AuthResourceType
import com.tencent.devops.common.service.utils.HomeHostUtil
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.URLEncoder
import java.time.LocalDateTime
import jakarta.servlet.http.HttpServletResponse
import jakarta.ws.rs.NotFoundException
import org.jooq.impl.DSL
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.stereotype.Service
import org.springframework.util.AntPathMatcher
import org.springframework.util.FileCopyUtils
import org.springframework.util.FileSystemUtils
import org.springframework.web.context.request.RequestContextHolder
import org.springframework.web.context.request.ServletRequestAttributes

@Service
@Suppress("UNUSED", "TooManyFunctions", "UnusedPrivateMember", "NestedBlockDepth", "MagicNumber")
@ConditionalOnProperty(prefix = "artifactory", name = ["realm"], havingValue = "local")
class DiskArchiveFileServiceImpl : ArchiveFileServiceImpl() {
    @Value("\${artifactory.archiveLocalBasePath:/data/bkee/public/ci/artifactory/}")
    private lateinit var archiveLocalBasePath: String

    private val matcher = AntPathMatcher()

    override fun show(userId: String, projectId: String, artifactoryType: ArtifactoryType, path: String): FileDetail {
        val infoRecord = fileDao.getFileInfo(dslContext, path)
        return if (infoRecord == null) {
            FileDetail(
                name = "",
                path = path,
                fullName = "",
                fullPath = path,
                size = 0,
                createdTime = 0,
                modifiedTime = 0,
                checksums = FileChecksums(sha256 = "", sha1 = "", md5 = "", crc64ecma = ""),
                meta = emptyMap()
            )
        } else {
            val file = FileUtil.resolveSafeDecodedChildFile(getBasePath(), path)
            val inputFiles = arrayOf(file.absolutePath)
            return FileDetail(
                name = infoRecord.fileName,
                path = path,
                fullName = infoRecord.fileName,
                fullPath = path,
                size = file.length(),
                createdTime = infoRecord.createTime.timestamp(),
                modifiedTime = infoRecord.updateTime.timestamp(),
                checksums = FileChecksums(
                    sha256 = FileDigestUtils.fileSha256(inputFiles) ?: "",
                    sha1 = FileDigestUtils.fileSha1(inputFiles) ?: "",
                    md5 = FileDigestUtils.fileMD5(inputFiles) ?: "",
                    crc64ecma = ""
                ),
                meta = fileDao.getFileMeta(dslContext, infoRecord.id)
            )
        }
    }

    override fun downloadArchiveFile(
        userId: String,
        projectId: String,
        pipelineId: String,
        buildId: String,
        fileType: FileTypeEnum,
        customFilePath: String,
        response: HttpServletResponse
    ) {
        val path = generateDestPath(
            fileType = fileType,
            projectId = projectId,
            customFilePath = customFilePath,
            pipelineId = pipelineId,
            buildId = buildId
        )
        val destPath = path.substring(getBasePath().length)
        downloadFileToLocal(userId, destPath, response)
    }

    override fun acrossProjectCopy(
        userId: String,
        projectId: String,
        artifactoryType: ArtifactoryType,
        path: String,
        targetProjectId: String,
        targetPath: String
    ): Count {
        val sourcePathPattern = getSourcePath(projectId, artifactoryType, path)
        val sourceParentPath = sourcePathPattern.substring(0, sourcePathPattern.lastIndexOf(fileSeparator))
        return doAcrossProjectCopy(
            userId = userId,
            sourceParentPath = sourceParentPath,
            sourcePathPattern = sourcePathPattern,
            destPath = targetPath,
            targetProjectId = targetProjectId
        )
    }

    private fun getSourcePath(projectId: String, artifactoryType: ArtifactoryType, path: String?): String {
        if (path == null) {
            throw ErrorCodeException(errorCode = CommonMessageCode.PARAMETER_IS_NULL, params = arrayOf("path"))
        }
        val fileType = if (artifactoryType == ArtifactoryType.CUSTOM_DIR) {
            FileTypeEnum.BK_CUSTOM.fileType
        } else {
            FileTypeEnum.BK_ARCHIVE.fileType
        }
        val scopedBase = File("${getBasePath()}$fileType$fileSeparator$projectId")
        return FileUtil.resolveSafeDecodedChildFile(scopedBase, path).path
    }

    fun uploadFileToRepo(destPath: String, file: File) {
        logger.info("uploadFileToRepo: destPath: $destPath, file: ${file.absolutePath}")
        val targetFile = File(destPath)
        val parentFile = targetFile.parentFile
        if (!parentFile.exists()) {
            parentFile.mkdirs()
        }
        FileCopyUtils.copy(file, targetFile)
    }

    override fun getReportRootUrl(projectId: String, pipelineId: String, buildId: String, taskId: String): String {
        val filePath = generateDestPath(
            fileType = FileTypeEnum.BK_REPORT,
            projectId = projectId,
            pipelineId = pipelineId,
            buildId = buildId,
            customFilePath = taskId
        )
        return transformFileUrl(
            fileType = FileTypeEnum.BK_REPORT,
            wildFlag = false,
            pathPattern = filePath,
            fileChannelType = FileChannelTypeEnum.WEB_SHOW,
            filePath = filePath
        ) ?: ""
    }

    override fun downloadFile(userId: String, filePath: String, outputStream: OutputStream) {
        logger.info("downloadFile, filePath: $filePath")
        val inputStream = getInputStreamByFilePath(filePath)
        FileCopyUtils.copy(inputStream, outputStream)
    }

    private fun getInputStreamByFilePath(filePath: String): InputStream {
        // filePath 来自客户端，先解码再 canonical 前缀校验，禁止读出 archive 根目录
        val file = FileUtil.resolveSafeDecodedChildFile(getBasePath(), filePath)
        return FileInputStream(file)
    }

    override fun searchFileList(
        userId: String,
        projectId: String,
        page: Int?,
        pageSize: Int?,
        searchProps: SearchProps
    ): Page<FileInfo> {
        val props = searchProps.props
        val fileTypeList = listOf(FileTypeEnum.BK_ARCHIVE.fileType, FileTypeEnum.BK_CUSTOM.fileType)
        val fileInfoRecords = fileDao.getFileListByProps(
            dslContext = dslContext,
            projectId = projectId,
            fileTypeList = fileTypeList,
            props = props,
            page = page,
            pageSize = pageSize
        )
        val fileCount = fileDao.getFileCountByProps(dslContext, projectId, fileTypeList, props)
        val fileInfoList = mutableListOf<FileInfo>()
        fileInfoRecords?.forEach {
            var artifactoryType = ArtifactoryType.PIPELINE
            if (it["fileType"] == FileTypeEnum.BK_CUSTOM.fileType) {
                artifactoryType = ArtifactoryType.CUSTOM_DIR
            }
            fileInfoList.add(
                FileInfo(
                    name = it["fileName"] as String,
                    fullName = it["fileName"] as String,
                    path = it["filePath"] as String,
                    fullPath = it["filePath"] as String,
                    size = it["fileSize"] as Long,
                    folder = false,
                    modifiedTime = (it["createTime"] as LocalDateTime).timestampmilli(),
                    artifactoryType = artifactoryType
                )
            )
        }
        val totalPages = PageUtil.calTotalPage(pageSize, fileCount)
        return Page(
            count = fileCount,
            page = page ?: 1,
            pageSize = pageSize ?: DEFAULT_PAGESIZE,
            totalPages = totalPages,
            records = fileInfoList
        )
    }

    override fun generateDestPath(
        fileType: FileTypeEnum,
        projectId: String,
        customFilePath: String?,
        pipelineId: String?,
        buildId: String?
    ): String {
        val destPathBuilder = StringBuilder(getBasePath()).append(fileType.fileType).append(fileSeparator)
        if (projectId.isNotBlank()) {
            destPathBuilder.append(projectId).append(fileSeparator)
        }

        // customFilePath 由客户端指定，禁止再用 contains("..") 黑名单（可被 URL 编码绕过）。
        // 先圈定 fileType/projectId（及 pipeline/build）作为根，再 canonical 校验落点仍在根下。
        val scopedBase = File(destPathBuilder.toString())
        val destPath = if (FileTypeEnum.BK_CUSTOM == fileType) {
            if (customFilePath == null) {
                throw ErrorCodeException(
                    errorCode = CommonMessageCode.PARAMETER_IS_NULL,
                    params = arrayOf("customFilePath")
                )
            }
            FileUtil.resolveSafeDecodedChildFile(scopedBase, customFilePath.removePrefix(fileSeparator)).path
        } else {
            // 先锁定 pipelineId/buildId 目录，再解析 customFilePath。
            // 不能把三段拼成一次相对路径：foo/bar/../.. 会逃到同项目其它流水线。
            val pipelineBase = FileUtil.resolveSafeChildFile(
                scopedBase,
                "${pipelineId ?: "null"}$fileSeparator${buildId ?: "null"}"
            )
            if (customFilePath.isNullOrBlank()) {
                pipelineBase.path
            } else {
                FileUtil.resolveSafeDecodedChildFile(
                    pipelineBase,
                    customFilePath.removePrefix(fileSeparator)
                ).path
            }
        }
        logger.info("[$buildId]|archiveFile destPath=$destPath")
        return destPath
    }

    override fun downloadFile(userId: String, filePath: String, response: HttpServletResponse, logo: Boolean?) {
        logger.info("downloadFile, filePath: $filePath")
        // 与 getFileContent 相同：解码后再做根目录前缀校验，防止本地任意文件读取
        val file = FileUtil.resolveSafeDecodedChildFile(getBasePath(), filePath)
        response.contentType = MimeUtil.mediaType(filePath)
        FileCopyUtils.copy(FileInputStream(file), response.outputStream)
    }

    override fun downloadFileToLocal(userId: String, filePath: String, response: HttpServletResponse) {
        logger.info("downloadFileToLocal, filePath: $filePath")
        // 原先无任何路径校验，filePath 可直接拼到 archiveLocalBasePath 下读任意本地文件
        val file = FileUtil.resolveSafeDecodedChildFile(getBasePath(), filePath)
        // 如果文件不存在，提示404
        if (!file.exists()) {
            logger.info("file($filePath) not found")
            throw NotFoundException("file not found")
        }
        val fileName = URLEncoder.encode(file.name, "UTF-8")

        response.setHeader("Content-Type", MimeUtil.mediaType(file.name))
        response.setHeader("Content-disposition", "attachment;filename=$fileName")
        response.setHeader("Cache-Control", "no-cache")
        FileCopyUtils.copy(file.inputStream(), response.outputStream)
    }

    override fun downloadReport(
        userId: String,
        projectId: String,
        pipelineId: String,
        buildId: String,
        elementId: String,
        path: String
    ) {
        val reportSubDir = "${FileTypeEnum.BK_REPORT.fileType}/$projectId/$pipelineId/$buildId/$elementId"
        val reportBase = File(getBasePath(), reportSubDir)
        val targetFile = FileUtil.resolveSafeDecodedChildFile(reportBase, path)
        val filePath = targetFile.path.removePrefix(getBasePath())
        val response = (RequestContextHolder.getRequestAttributes() as ServletRequestAttributes).response!!
        downloadFile(userId, filePath, response)
    }

    fun getBasePath(): String {
        return if (archiveLocalBasePath.endsWith("/")) {
            archiveLocalBasePath
        } else {
            "$archiveLocalBasePath/"
        }
    }

    override fun uploadFile(
        userId: String,
        file: File,
        projectId: String?,
        filePath: String?,
        fileName: String?,
        fileType: FileTypeEnum?,
        props: Map<String, String?>?,
        fileChannelType: FileChannelTypeEnum,
        staticFlag: Boolean?
    ): String {
        logger.info("uploadFile|filePath=$filePath|fileName=$fileName|props=$props")
        val uploadFileName = fileName ?: file.name
        val fileTypeStr = fileType?.fileType ?: "file"
        val fileTypeName = file.name.substring(file.name.indexOf(".") + 1)
        val destPath = if (null == filePath) {
            "${getBasePath()}$fileSeparator$${
                DefaultPathUtils.getUploadPathByTime(
                    filePath = filePath,
                    fileType = fileType?.fileType,
                    type = fileTypeName
                )
            }"
        } else {
            // #5176 修正未对上传类型来决定存放路径的问题，统一在此生成归档路径，而不是由外部指定会存在内部路径泄露风险
            if (fileType != null && !projectId.isNullOrBlank()) {
                generateDestPath(
                    fileType = fileType,
                    projectId = projectId,
                    customFilePath = filePath,
                    pipelineId = props?.get("pipelineId"),
                    buildId = props?.get("buildId")
                )
            } else {
                // fileType/projectId 缺失时仍不能把客户端 filePath 原样拼到本地根目录
                FileUtil.resolveSafeDecodedChildFile(getBasePath(), filePath).path
            }
        }
        logger.info("uploadFile|$uploadFileName destPath is:$destPath")
        uploadFileToRepo(destPath, file)
        val shaContent = file.inputStream().use { ShaUtils.sha1InputStream(it) }
        var fileProps: Map<String, String?> = props ?: mapOf()
        fileProps = fileProps.plus(KEY_SHA_CONTENT to shaContent)
        val path = destPath.substring(getBasePath().length)
        val fileId = UUIDUtil.generate()
        dslContext.transaction { t ->
            val context = DSL.using(t)
            fileDao.addFileInfo(
                dslContext = context,
                userId = userId,
                fileId = fileId,
                projectId = projectId,
                fileType = fileTypeStr,
                filePath = path,
                fileName = uploadFileName,
                fileSize = file.length()
            )
            if (null != props) {
                fileDao.batchAddFileProps(context, userId, fileId, fileProps)
            }
        }
        return generateFileDownloadUrl(fileChannelType, path)
    }

    override fun getFileDownloadUrls(
        userId: String,
        projectId: String,
        pipelineId: String,
        buildId: String,
        artifactoryType: ArtifactoryType,
        customFilePath: String?,
        fileChannelType: FileChannelTypeEnum,
        fullUrl: Boolean
    ): GetFileDownloadUrlsResponse {
        val filePath = generateDestPath(
            fileType = artifactoryType.toFileType(),
            projectId = projectId,
            customFilePath = customFilePath,
            pipelineId = pipelineId,
            buildId = buildId
        )
        return getFileDownloadUrls(userId, projectId, filePath, artifactoryType, fileChannelType, fullUrl = fullUrl)
    }

    override fun getFileDownloadUrls(
        userId: String,
        projectId: String,
        filePath: String,
        artifactoryType: ArtifactoryType,
        fileChannelType: FileChannelTypeEnum,
        fullUrl: Boolean
    ): GetFileDownloadUrlsResponse {
        val baseDir = File(getBasePath())
        val baseCanonical = baseDir.canonicalFile
        val rawFile = File(filePath)
        // 通配符方式的路径遍历父目录下的所有文件
        val targetPatternFile = if (
            rawFile.isAbsolute &&
            rawFile.canonicalFile.toPath().startsWith(baseCanonical.toPath())
        ) {
            rawFile
        } else {
            FileUtil.resolveSafeDecodedChildFile(baseDir, filePath)
        }
        val file = targetPatternFile.parentFile
        if (file == null || !file.canonicalFile.toPath().startsWith(baseCanonical.toPath())) {
            throw ErrorCodeException(errorCode = CommonMessageCode.PARAMETER_IS_INVALID, params = arrayOf(filePath))
        }
        val pathPattern = targetPatternFile.path

        if (!file.exists()) {
            throw ErrorCodeException(errorCode = CommonMessageCode.PARAMETER_IS_INVALID, params = arrayOf(filePath))
        }
        val response = traverseFolder(
            file = file,
            fileType = artifactoryType.toFileType(),
            pathPattern = pathPattern,
            wildFlag = true,
            fileChannelType = fileChannelType,
            fullUrl = fullUrl
        )
        if (response.fileUrlList.isEmpty()) {
            throw ErrorCodeException(errorCode = CommonMessageCode.PARAMETER_IS_INVALID, params = arrayOf(filePath))
        }
        logger.info("getFileDownloadUrls, response: $response")
        return response
    }

    private fun traverseFolder(
        file: File,
        fileType: FileTypeEnum,
        pathPattern: String,
        wildFlag: Boolean,
        fileChannelType: FileChannelTypeEnum,
        fullUrl: Boolean
    ): GetFileDownloadUrlsResponse {
        val fileUrlList = mutableListOf<String>()
        if (file.isDirectory) {
            file.listFiles()?.forEach { subFile ->
                // 考虑到文件夹下面层级太深的问题，只支持遍历当前文件夹下的文件
                if (!subFile.isDirectory) {
                    val url = transformFileUrl(
                        fileType = fileType,
                        wildFlag = wildFlag,
                        pathPattern = pathPattern,
                        fileChannelType = fileChannelType,
                        filePath = subFile.absolutePath,
                        fullUrl = fullUrl
                    )
                    if (!url.isNullOrBlank()) {
                        fileUrlList.add(url)
                    }
                }
            }
        } else {
            val url = transformFileUrl(
                fileType = fileType,
                wildFlag = wildFlag,
                pathPattern = pathPattern,
                fileChannelType = fileChannelType,
                filePath = file.absolutePath,
                fullUrl = fullUrl
            )
            if (!url.isNullOrBlank()) {
                fileUrlList.add(url)
            }
        }
        return GetFileDownloadUrlsResponse(fileUrlList)
    }

    private fun transformFileUrl(
        fileType: FileTypeEnum,
        wildFlag: Boolean,
        pathPattern: String,
        fileChannelType: FileChannelTypeEnum,
        filePath: String,
        fullUrl: Boolean = true
    ): String? {
        var flag = false
        if (wildFlag) {
            if (matcher.match(pathPattern, filePath)) {
                flag = true
            }
        } else {
            flag = true
        }
        if (flag) {
            val destPath = filePath.substring(getBasePath().length)
            return generateFileDownloadUrl(fileChannelType, destPath, fullUrl = fullUrl)
        }
        return null
    }

    private fun doAcrossProjectCopy(
        userId: String,
        sourceParentPath: String,
        sourcePathPattern: String,
        destPath: String,
        targetProjectId: String
    ): Count {
        val sourceFile = File(sourceParentPath)
        if (!sourceFile.exists()) {
            logger.info("acrossProjectCopy source file not exist, $sourceParentPath")
            return Count(0)
        }
        val fileList = mutableListOf<File>()
        if (sourceFile.isDirectory) {
            sourceFile.listFiles()?.forEach {
                if (it.isDirectory) {
                    return@forEach
                }
                if (matcher.match(sourcePathPattern, it.absolutePath)) {
                    fileList.add(it)
                }
            }
        } else {
            if (matcher.match(sourcePathPattern, sourceFile.absolutePath)) {
                fileList.add(sourceFile)
            }
        }
        fileList.forEach {
            uploadFile(
                userId = userId,
                file = it,
                projectId = targetProjectId,
                filePath = "$destPath$fileSeparator${it.name}",
                fileType = FileTypeEnum.BK_CUSTOM,
                fileChannelType = FileChannelTypeEnum.BUILD
            )
        }
        return Count(fileList.size)
    }

    override fun validateUserDownloadFilePermission(userId: String, filePath: String): Boolean {
        logger.info("validateUserDownloadFilePermission, userId: =$userId, filePath: $filePath")
        val normalizedFilePath = PathUtil.getNormalizedPath(filePath)
        val realFilePathParts = normalizedFilePath.split("/")
        // 兼容用户路径里面带多个/的情况，先把路径里的文件类型、项目代码和流水线ID放到集合里
        var num = 0
        val dataList = mutableListOf<String>()
        realFilePathParts.forEach {
            if (num == 3) {
                return@forEach
            }
            if (it.isNotBlank()) {
                dataList.add(it)
                num++
            }
        }
        if (dataList.isEmpty()) {
            return false
        }
        val fileType = dataList[0]
        var flag = true
        val validateFileTypeList = listOf(
            FileTypeEnum.BK_CUSTOM.fileType,
            FileTypeEnum.BK_ARCHIVE.fileType,
            FileTypeEnum.BK_REPORT.fileType
        )
        // 校验用户是否有下载流水线文件的权限
        if (validateFileTypeList.contains(fileType)) {
            flag = authPermissionApi.validateUserResourcePermission(
                user = userId,
                serviceCode = pipelineAuthServiceCode,
                resourceType = AuthResourceType.PIPELINE_DEFAULT,
                projectCode = dataList[1],
                resourceCode = dataList[2],
                permission = AuthPermission.DOWNLOAD
            )
        }
        logger.info("validateUserDownloadFilePermission, result: $flag")
        return flag
    }

    override fun generateFileDownloadUrl(
        fileChannelType: FileChannelTypeEnum,
        destPath: String,
        fullUrl: Boolean
    ): String {
        val urlPrefix = StringBuilder()
        when (fileChannelType) {
            FileChannelTypeEnum.WEB_SHOW -> {
                if (fullUrl) {
                    urlPrefix.append(HomeHostUtil.getHost(commonConfig.devopsHostGateway!!))
                }
                urlPrefix.append("/ms/artifactory/api/user/artifactories/file/download")
            }
            FileChannelTypeEnum.WEB_DOWNLOAD -> {
                if (fullUrl) {
                    urlPrefix.append(HomeHostUtil.getHost(commonConfig.devopsHostGateway!!))
                }
                urlPrefix.append("/ms/artifactory/api/user/artifactories/file/download/local")
            }
            FileChannelTypeEnum.SERVICE -> {
                if (fullUrl) {
                    urlPrefix.append(HomeHostUtil.getHost(commonConfig.devopsApiGateway!!))
                }
                urlPrefix.append("/ms/artifactory/api/service/artifactories/file/download")
            }
            FileChannelTypeEnum.BUILD -> {
                if (fullUrl) {
                    urlPrefix.append(HomeHostUtil.getHost(commonConfig.devopsBuildGateway!!))
                }
                urlPrefix.append("/ms/artifactory/api/build/artifactories/file/download")
            }
        }
        val filePath = URLEncoder.encode("/$destPath", "UTF-8")
        return if (fileChannelType == FileChannelTypeEnum.WEB_SHOW) {
            "$urlPrefix/${URLEncoder.encode(filePath, "UTF-8")}"
        } else {
            "$urlPrefix?filePath=$filePath"
        }
    }

    override fun deleteFile(userId: String, filePath: String) {
        val baseCanonical = File(getBasePath()).canonicalFile
        val file = FileUtil.resolveSafeDecodedChildFile(getBasePath(), filePath)
        if (file.canonicalFile == baseCanonical) {
            throw ErrorCodeException(errorCode = CommonMessageCode.PARAMETER_IS_INVALID, params = arrayOf(filePath))
        }
        FileSystemUtils.deleteRecursively(file)
    }

    override fun listCustomFiles(
        userId: String,
        projectId: String,
        filePath: String,
        includeFolder: Boolean?,
        deep: Boolean?,
        page: Int?,
        pageSize: Int?,
        modifiedTime: Boolean?
    ): Page<FileInfo> {
        TODO("Not yet implemented")
    }

    override fun copyFile(
        userId: String,
        srcProjectId: String,
        srcArtifactoryType: ArtifactoryType,
        srcFullPath: String,
        dstProjectId: String,
        dstArtifactoryType: ArtifactoryType,
        dstFullPath: String
    ) {
        TODO("Not yet implemented")
    }

    override fun getFileContent(
        projectId: String,
        repoName: String,
        filePath: String
    ): String {
        val bkRepoName = if (repoName == REPO_NAME_PLUGIN) BK_CI_ATOM_DIR else repoName
        // 原逻辑先 contains("../") 再 URLDecoder.decode，%2e%2e%2f 可绕过黑名单后读任意本地文件。
        // 必须先解码，再用 canonical path 确认仍位于 $archiveLocalBasePath/$bkRepoName 之下。
        val file = FileUtil.resolveSafeDecodedChildFile("$archiveLocalBasePath/$bkRepoName", filePath)
        return if (file.exists()) file.readText((Charsets.UTF_8)) else ""
    }

    override fun listFileNamesByPath(
        projectId: String,
        repoName: String,
        filePath: String
    ): List<String> {
        val bkRepoName = if (repoName == REPO_NAME_PLUGIN) BK_CI_ATOM_DIR else repoName
        // 与 getFileContent 相同：原先完全没有路径校验，解码后直接 File(...).listFiles()
        val file = FileUtil.resolveSafeDecodedChildFile("$archiveLocalBasePath/$bkRepoName", filePath)
        val fileNames = mutableListOf<String>()
        file.listFiles()?.forEach { tmpFile ->
            if (tmpFile.isFile) {
                fileNames.add(tmpFile.name)
            }
        }
        return fileNames
    }

    companion object {
        private const val DEFAULT_PAGESIZE = 100
        private val logger = LoggerFactory.getLogger(DiskArchiveFileServiceImpl::class.java)
    }
}
