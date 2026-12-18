package com.tencent.devops.process.yaml.pac

import com.networknt.schema.JsonSchema
import com.networknt.schema.JsonSchemaFactory
import com.networknt.schema.SpecVersion
import com.tencent.devops.common.api.constant.CommonMessageCode
import com.tencent.devops.common.pipeline.pojo.pac.PipelineYamlConfig
import com.tencent.devops.common.pipeline.pojo.pac.PipelineYamlGroup
import com.tencent.devops.common.pipeline.pojo.pac.PipelineYamlGroupNaming
import com.tencent.devops.common.pipeline.pojo.pac.PipelineYamlNotice
import com.tencent.devops.common.pipeline.pojo.pac.PipelineYamlNoticeIf
import com.tencent.devops.common.pipeline.pojo.pac.PipelineYamlNoticeType
import com.tencent.devops.common.pipeline.pojo.pac.PipelineYamlPermissionMode
import com.tencent.devops.common.pipeline.pojo.pac.PipelineYamlSyncFailureType
import com.tencent.devops.process.yaml.transfer.PipelineTransferValidateDetail
import com.tencent.devops.process.yaml.transfer.TransferMapper
import com.tencent.devops.process.yaml.transfer.schema.YamlSchemaMessageMapper
import org.slf4j.LoggerFactory
import org.springframework.core.io.ClassPathResource

/**
 * PAC配置文件.ci/.bkci-pac.yml解析,一次返回全部问题
 */
object PipelineYamlConfigParser {

    private val logger = LoggerFactory.getLogger(PipelineYamlConfigParser::class.java)

    private const val SCHEMA_PATH = "schema/pac/pac_config.json"
    private const val ROOT_DIRECTORY = ".ci"
    private const val GROUP_NAME_MAX_LENGTH = 255

    private val schema: JsonSchema by lazy {
        JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V7).getSchema(
            ClassPathResource(SCHEMA_PATH).inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
        )
    }

    fun parse(content: String): PipelineYamlConfigParseResult {
        val root = try {
            TransferMapper.getObjectMapper().readTree(content)
        } catch (exception: Exception) {
            logger.info("PAC_CONFIG_SYNTAX_ERROR|${exception.message}")
            return PipelineYamlConfigParseResult.failed(
                listOf(
                    PipelineTransferValidateDetail(
                        messageCode = CommonMessageCode.YAML_NOT_VALID,
                        params = listOf("There may be a problem with your yaml syntax ${exception.message}")
                    )
                )
            )
        }
        // 空文件等同全部默认
        if (root == null || root.isMissingNode || root.isNull) {
            return PipelineYamlConfigParseResult.success(PipelineYamlConfig())
        }
        val schemaErrors = schema.validate(root).map { YamlSchemaMessageMapper.map(it) }
        if (schemaErrors.isNotEmpty()) {
            return PipelineYamlConfigParseResult.failed(schemaErrors)
        }
        val preConfig = TransferMapper.getObjectMapper().treeToValue(root, PrePipelineYamlConfig::class.java)
        return PipelineYamlConfigParseResult.success(
            PipelineYamlConfig(
                notices = preConfig.notices?.map { it.toNotice() },
                permissionMode = preConfig.permission?.mode?.let { PipelineYamlPermissionMode.parse(it) },
                groupNaming = preConfig.groupNaming?.toGroupNaming()
            )
        )
    }

    private fun PrePipelineYamlNotice.toNotice(): PipelineYamlNotice {
        val typeValues = if (type.isArray) type.map { it.asText() } else listOf(type.asText())
        return PipelineYamlNotice(
            ifField = PipelineYamlNoticeIf.valueOf(ifField),
            types = typeValues.distinct().mapNotNull { PipelineYamlNoticeType.parse(it) },
            receivers = receivers,
            content = content,
            chatIds = chatId,
            includeFailureTypes = includeFailureTypes?.distinct()?.map { PipelineYamlSyncFailureType.valueOf(it) }
        )
    }

    /**
     * 组名为空等同未配置,超过255字符截断
     */
    private fun PrePipelineYamlGroupNaming.toGroupNaming(): PipelineYamlGroupNaming? {
        val groups = mutableListOf<PipelineYamlGroup>()
        val addGroup = { directory: String, name: String? ->
            val groupName = name?.trim()?.take(GROUP_NAME_MAX_LENGTH)
            if (!groupName.isNullOrBlank()) {
                groups.add(PipelineYamlGroup(directory = directory, name = groupName))
            }
        }
        addGroup(ROOT_DIRECTORY, rootGroup)
        subGroups?.forEach { (subDirectory, name) -> addGroup("$ROOT_DIRECTORY/$subDirectory", name) }
        return groups.ifEmpty { null }?.let { PipelineYamlGroupNaming(groups = it) }
    }
}

data class PipelineYamlConfigParseResult(
    val config: PipelineYamlConfig?,
    val errors: List<PipelineTransferValidateDetail>
) {
    companion object {
        fun success(config: PipelineYamlConfig) = PipelineYamlConfigParseResult(config = config, errors = emptyList())

        fun failed(errors: List<PipelineTransferValidateDetail>) =
            PipelineYamlConfigParseResult(config = null, errors = errors)
    }
}
