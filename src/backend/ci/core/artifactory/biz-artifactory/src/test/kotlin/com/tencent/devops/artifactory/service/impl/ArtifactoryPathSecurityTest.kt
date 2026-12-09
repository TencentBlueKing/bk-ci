package com.tencent.devops.artifactory.service.impl

import com.tencent.devops.artifactory.pojo.enums.ArtifactoryType
import com.tencent.devops.artifactory.pojo.enums.FileChannelTypeEnum
import com.tencent.devops.artifactory.store.service.impl.ArchiveAtomToLocalServiceImpl
import com.tencent.devops.artifactory.store.service.impl.ArchiveStorePkgToLocalServiceImpl
import com.tencent.devops.common.api.exception.ErrorCodeException
import com.tencent.devops.common.service.config.CommonConfig
import com.tencent.devops.store.pojo.common.enums.StoreTypeEnum
import java.io.File
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import org.springframework.test.util.ReflectionTestUtils

class ArtifactoryPathSecurityTest {

    @Test
    fun diskArchiveFileService_blocksFilePathTraversal(@TempDir tempRoot: File) {
        val baseDir = File(tempRoot, "artifactory").apply { mkdirs() }
        val outsideSecret = File(tempRoot, "secret.txt").apply { writeText("top-secret") }
        val legitimateFile = File(baseDir, "custom/hello.txt").apply {
            parentFile.mkdirs()
            writeText("safe-content")
        }

        val service = DiskArchiveFileServiceImpl()
        ReflectionTestUtils.setField(service, "archiveLocalBasePath", baseDir.absolutePath)
        ReflectionTestUtils.setField(service, "commonConfig", CommonConfig())

        Assertions.assertEquals("safe-content", service.getFileContent("proj1", "custom", "hello.txt"))
        Assertions.assertEquals(listOf(legitimateFile.name), service.listFileNamesByPath("proj1", "custom", "."))

        assertThrows<ErrorCodeException> {
            service.getFileContent("proj1", "custom", "../../${outsideSecret.name}")
        }
        assertThrows<ErrorCodeException> {
            service.getFileContent("proj1", "custom", "%252e%252e%252f%252e%252e%252f${outsideSecret.name}")
        }
        assertThrows<ErrorCodeException> {
            service.listFileNamesByPath("proj1", "custom", "%2e%2e/%2e%2e")
        }
        assertThrows<ErrorCodeException> {
            service.deleteFile("user1", "/..%2f${outsideSecret.name}")
        }
        assertThrows<ErrorCodeException> {
            service.deleteFile("user1", ".")
        }
        assertThrows<ErrorCodeException> {
            service.deleteFile("user1", "custom/..")
        }
        assertThrows<ErrorCodeException> {
            service.getFileDownloadUrls(
                userId = "user1",
                projectId = "proj1",
                filePath = "/..%2f*",
                artifactoryType = ArtifactoryType.CUSTOM_DIR,
                fileChannelType = FileChannelTypeEnum.WEB_DOWNLOAD,
                fullUrl = false
            )
        }
        Assertions.assertTrue(outsideSecret.exists())
        Assertions.assertTrue(legitimateFile.exists())
    }

    @Test
    fun localStoreServices_blockDoubleEncodedFilePathTraversal(@TempDir tempRoot: File) {
        val baseDir = File(tempRoot, "store").apply { mkdirs() }
        val outsideDir = File(tempRoot, "keep").apply { mkdirs() }
        val outsideFile = File(outsideDir, "important.txt").apply { writeText("keep") }

        val atomService = ArchiveAtomToLocalServiceImpl()
        ReflectionTestUtils.setField(atomService, "atomArchiveLocalBasePath", baseDir.absolutePath)
        assertThrows<ErrorCodeException> {
            atomService.getAtomFileContent("%252e%252e%252f%252e%252e%252fkeep/important.txt")
        }

        val storePkgService = ArchiveStorePkgToLocalServiceImpl()
        ReflectionTestUtils.setField(storePkgService, "storeArchiveLocalBasePath", baseDir.absolutePath)
        assertThrows<ErrorCodeException> {
            storePkgService.getStoreFileContent(
                "%252e%252e%252f%252e%252e%252fkeep/important.txt",
                StoreTypeEnum.ATOM,
                null
            )
        }
        assertThrows<ErrorCodeException> {
            storePkgService.getStoreFileSize(
                "%252e%252e%252f%252e%252e%252fkeep/important.txt",
                StoreTypeEnum.ATOM,
                null
            )
        }
        Assertions.assertTrue(outsideFile.exists())
    }
}
