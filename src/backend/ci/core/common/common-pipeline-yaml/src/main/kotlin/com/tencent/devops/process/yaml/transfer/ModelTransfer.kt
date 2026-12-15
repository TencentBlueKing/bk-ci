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

package com.tencent.devops.process.yaml.transfer

import com.tencent.devops.common.api.constant.CommonMessageCode.DISPATCH_NOT_SUPPORT_TRANSFER
import com.tencent.devops.common.api.constant.CommonMessageCode.RUNTIME_RESOURCE_NOT_UNIQUE
import com.tencent.devops.common.api.constant.CommonMessageCode.YAML_NOT_VALID
import com.tencent.devops.common.api.enums.ScmType
import com.tencent.devops.common.api.pojo.PipelineAsCodeSettings
import com.tencent.devops.common.client.Client
import com.tencent.devops.common.pipeline.Model
import com.tencent.devops.common.pipeline.TemplateInstanceDescriptor
import com.tencent.devops.common.pipeline.container.Stage
import com.tencent.devops.common.pipeline.container.TriggerContainer
import com.tencent.devops.common.pipeline.dialect.PipelineDialectType
import com.tencent.devops.common.pipeline.enums.ChannelCode
import com.tencent.devops.common.pipeline.enums.TemplateRefType
import com.tencent.devops.common.pipeline.pojo.PublicVarGroupRef
import com.tencent.devops.common.pipeline.pojo.TemplateInstanceField
import com.tencent.devops.common.pipeline.pojo.TemplateInstanceRecommendedVersion
import com.tencent.devops.common.pipeline.pojo.TemplateInstanceTriggerConfig
import com.tencent.devops.common.pipeline.pojo.TemplateVariable
import com.tencent.devops.common.pipeline.pojo.setting.BuildCancelPolicy
import com.tencent.devops.common.pipeline.pojo.setting.PipelineRunLockType
import com.tencent.devops.common.pipeline.pojo.setting.PipelineSetting
import com.tencent.devops.common.pipeline.pojo.setting.PipelineSettingGroupType
import com.tencent.devops.common.pipeline.pojo.setting.PipelineSubscriptionType
import com.tencent.devops.common.pipeline.pojo.setting.RuntimeResource
import com.tencent.devops.common.pipeline.pojo.setting.RuntimeResourceType
import com.tencent.devops.common.pipeline.pojo.setting.Subscription
import com.tencent.devops.common.pipeline.pojo.transfer.ExtendsRecommendedVersion
import com.tencent.devops.common.pipeline.pojo.transfer.ExtendsTriggerConfig
import com.tencent.devops.common.pipeline.pojo.transfer.IfType
import com.tencent.devops.common.pipeline.pojo.transfer.PreTemplateVariable
import com.tencent.devops.common.pipeline.utils.PIPELINE_SETTING_CONCURRENCY_GROUP_DEFAULT
import com.tencent.devops.common.pipeline.utils.PIPELINE_SETTING_MAX_CON_QUEUE_SIZE_DEFAULT
import com.tencent.devops.environment.pojo.enums.CreateEnvType
import com.tencent.devops.process.yaml.pojo.YamlVersion
import com.tencent.devops.process.yaml.transfer.VariableDefault.nullIfDefault
import com.tencent.devops.process.yaml.transfer.aspect.PipelineTransferAspectWrapper
import com.tencent.devops.process.yaml.transfer.pojo.ModelTransferInput
import com.tencent.devops.process.yaml.transfer.pojo.YamlTransferInput
import com.tencent.devops.process.yaml.v3.enums.SyntaxDialectType
import com.tencent.devops.process.yaml.v3.models.Concurrency
import com.tencent.devops.process.yaml.v3.models.ExtendsTemplate
import com.tencent.devops.process.yaml.v3.models.IPreTemplateScriptBuildYamlParser
import com.tencent.devops.process.yaml.v3.models.Notices
import com.tencent.devops.process.yaml.v3.models.PacNotices
import com.tencent.devops.process.yaml.v3.models.PreExtends
import com.tencent.devops.process.yaml.v3.models.PreTemplateScriptBuildYamlV3Parser
import com.tencent.devops.process.yaml.v3.models.RootRunsOn
import com.tencent.devops.process.yaml.v3.models.TriggerType
import com.tencent.devops.process.yaml.v3.models.VariableTemplate
import com.tencent.devops.process.yaml.v3.models.on.IPreTriggerOn
import com.tencent.devops.process.yaml.v3.models.on.PreTriggerOn
import com.tencent.devops.process.yaml.v3.models.on.PreTriggerOnV3
import com.tencent.devops.process.yaml.v3.models.on.TriggerOn
import com.tencent.devops.process.yaml.v3.models.stage.PreStage
import com.tencent.devops.process.yaml.v3.parsers.template.Constants.TEMPLATE_KEY
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.stereotype.Component
import java.util.concurrent.atomic.AtomicInteger

@Component
@Suppress("ComplexMethod")
class ModelTransfer @Autowired constructor(
    val client: Client,
    val modelStage: StageTransfer,
    val elementTransfer: ElementTransfer,
    val variableTransfer: VariableTransfer,
    val transferCache: TransferCacheService
) {

    companion object {
        private val logger = LoggerFactory.getLogger(ModelTransfer::class.java)
    }

    fun yaml2Labels(yamlInput: YamlTransferInput): List<String> {
        return preparePipelineLabels(yamlInput.userId, yamlInput.projectCode, yamlInput.yaml)
    }

    fun yaml2Setting(yamlInput: YamlTransferInput): PipelineSetting {
        val yaml = yamlInput.yaml
        return PipelineSetting(
            projectId = yamlInput.pipelineInfo?.projectId ?: "",
            pipelineId = yamlInput.pipelineInfo?.pipelineId ?: "",
            buildNumRule = yaml.customBuildNum,
            // 如果yaml内容缺失，先用pac文件名兜底，没有文件名才用原流水线名
            pipelineName = yaml.name ?: yamlInput.yamlFileName ?: yamlInput.pipelineInfo?.pipelineName ?: "",
            desc = yaml.desc ?: yamlInput.pipelineInfo?.pipelineDesc ?: "",
            concurrencyGroup = yaml.concurrency?.group ?: PIPELINE_SETTING_CONCURRENCY_GROUP_DEFAULT,
            // Cancel-In-Progress 配置group后默认为true
            concurrencyCancelInProgress = yaml.concurrency?.cancelInProgress ?: false,
            // YAML 是完整声明。不写 sub-group 用空白表示清空，避免沿用库里的旧标识。
            concurrencySubGroup = yaml.concurrency?.subGroup?.trim()?.takeIf { it.isNotEmpty() } ?: "",
            runLockType = when {
                yaml.concurrency?.group != null -> PipelineRunLockType.GROUP_LOCK
                else -> PipelineRunLockType.MULTIPLE
            },
            yamlLocked = yaml.disablePipeline == true,
            waitQueueTimeMinute = yaml.concurrency?.queueTimeoutMinutes
                ?: VariableDefault.DEFAULT_WAIT_QUEUE_TIME_MINUTE,
            maxQueueSize = yaml.concurrency?.queueLength ?: VariableDefault.DEFAULT_PIPELINE_SETTING_MAX_QUEUE_SIZE,
            maxConRunningQueueSize = yaml.concurrency?.maxParallel ?: PIPELINE_SETTING_MAX_CON_QUEUE_SIZE_DEFAULT,
            labels = yaml2Labels(yamlInput),
            pipelineAsCodeSettings = yamlSyntaxDialect2Setting(yaml.syntaxDialect),
            successSubscriptionList = yamlNotice2Setting(
                yamlInput = yamlInput,
                notices = yaml.notices?.filter { it.checkNotifyForSuccess() }
            ),
            failSubscriptionList = yamlNotice2Setting(
                yamlInput = yamlInput,
                notices = yaml.notices?.filter { it.checkNotifyForFail() }
            ),
            cancelSubscriptionList = yamlNotice2Setting(
                yamlInput = yamlInput,
                notices = yaml.notices?.filter { it.checkNotifyForCancel() }
            ),
            publishSubscriptionList = yamlNotice2Setting(
                yamlInput = yamlInput,
                notices = yaml.notices?.filter { it.checkNotifyForRelease() }
            ),
            failIfVariableInvalid = yaml.failIfVariableInvalid.nullIfDefault(false),
            buildCancelPolicy = BuildCancelPolicy.codeParse(yaml.cancelPolicy),
        ).also { setting ->
            if (yamlInput.channelCode == ChannelCode.CREATIVE_STREAM) {
                parseRuntimeResource(yaml.runsOn, yamlInput)?.let(setting::applyRuntimeResource)
            }
        }
    }

    /** 解析根级 `runs-on`，并校验四个运行资源键只填了一个 */
    private fun parseRuntimeResource(rawRunsOn: Any?, yamlInput: YamlTransferInput): RuntimeResource? {
        val runsOn = RootRunsOn.parse(rawRunsOn)
        val specifiedKeys = runsOn.specifiedKeys()
        if (specifiedKeys.size > 1) {
            throw PipelineTransferException(
                RUNTIME_RESOURCE_NOT_UNIQUE,
                arrayOf(specifiedKeys.joinToString(", "))
            )
        }
        return runsOn.toRuntimeResource()?.let { resolvePool(it, yamlInput) }
    }

    /**
     * `pool-id` / `pool-name` 本身不带类型。保存前补上 hashId 和环境名。
     * 类型的判定见 [runtimeTypeOf]。
     *
     * 只写了环境名却查不到时必须拒绝保存，否则 [RuntimeResource.of] 视为未配置，旧的 pool-id 会留在库里。
     * 已经写了 pool-id 但暂时查不到环境时，保留这个 id 继续保存。
     */
    private fun resolvePool(resource: RuntimeResource, yamlInput: YamlTransferInput): RuntimeResource {
        if (!resource.group) return resource
        val envHashId = resource.resourceId?.trim()?.takeIf { it.isNotEmpty() }
        val envName = resource.resourceName?.trim()?.takeIf { it.isNotEmpty() }
        if (envHashId == null && envName == null) return resource
        val env = if (envHashId != null) {
            transferCache.findEnvByHashId(yamlInput.userId, yamlInput.projectCode, envHashId)
        } else {
            transferCache.findEnvByName(yamlInput.userId, yamlInput.projectCode, envName!!)
        }
        if (env == null) {
            if (envHashId != null) return resource
            throw PipelineTransferException(DISPATCH_NOT_SUPPORT_TRANSFER, arrayOf(envName!!))
        }
        return resource.copy(
            type = runtimeTypeOf(env, yamlInput),
            resourceId = env.envHashId,
            resourceName = env.name
        )
    }

    /**
     * 环境自身限定的节点类型是唯一可靠的判据：创建环境时限定了只收数字分身或只收云桌面节点，两者一一对应。
     * 环境用途 EnvType 做不到这件事，两种环境都是 EnvType.CREATE。
     *
     * 未限定节点类型的存量环境（[RuntimeEnvRef.nodeSource] 为空）退而求其次：这次写的还是流水线上已经
     * 保存过的那个环境时，沿用用户在 UI 上选过的类型，不把他的显式选择冲掉；
     * 换了环境或从没保存过运行资源，就按产品对存量环境的约定当作数字分身环境。
     */
    private fun runtimeTypeOf(env: RuntimeEnvRef, yamlInput: YamlTransferInput): RuntimeResourceType {
        when (env.nodeSource) {
            CreateEnvType.IEG_IMATE -> return RuntimeResourceType.AVATAR_GROUP
            CreateEnvType.CLOUD_DESKTOP_NODE -> return RuntimeResourceType.DESKTOP_GROUP
            null -> Unit
        }
        val savedType = yamlInput.pipelineInfo?.pipelineId?.let { pipelineId ->
            transferCache.findSavedRuntimeResource(
                projectId = yamlInput.projectCode,
                pipelineId = pipelineId,
                channelCode = yamlInput.channelCode
            )
        }?.let { saved -> saved.type?.takeIf { it.group && saved.resourceId == env.envHashId } }
        return savedType ?: RuntimeResourceType.AVATAR_GROUP
    }

    private fun yamlNotice2Setting(
        yamlInput: YamlTransferInput,
        notices: List<Notices>?
    ): List<Subscription> {
        if (notices.isNullOrEmpty()) return listOf()
        val creativeStream = yamlInput.channelCode == ChannelCode.CREATIVE_STREAM
        return notices.map {
            val subscription = prepareModelGroups(yamlInput.projectCode, it.toSubscription())
            if (creativeStream) {
                // 创作流渠道将 RTX 归一为 WEWORK
                subscription.copy(
                    types = subscription.types.map { type ->
                        if (type == PipelineSubscriptionType.RTX) PipelineSubscriptionType.WEWORK else type
                    }.toSet()
                )
            } else {
                subscription
            }
        }
    }

    private fun yamlSyntaxDialect2Setting(syntaxDialectType: String?): PipelineAsCodeSettings? {
        if (syntaxDialectType.isNullOrBlank()) return null
        return when (syntaxDialectType) {
            SyntaxDialectType.CLASSIC.name -> PipelineAsCodeSettings(
                inheritedDialect = false,
                pipelineDialect = PipelineDialectType.CLASSIC.name
            )

            SyntaxDialectType.CONSTRAINT.name -> PipelineAsCodeSettings(
                inheritedDialect = false,
                pipelineDialect = PipelineDialectType.CONSTRAINED.name
            )

            else -> PipelineAsCodeSettings(inheritedDialect = true)
        }
    }

    private fun prepareModelGroups(projectId: String, notice: Subscription): Subscription {
        if (notice.groups.isEmpty()) return notice
        val info = transferCache.getProjectGroupAndUsers(projectId)?.associateBy { it.displayName } ?: return notice
        val groups = notice.groups.map { info[it]?.roleName ?: "" }.toSet()
        return notice.copy(groups = groups)
    }

    private fun prepareYamlGroups(projectId: String, notice: PacNotices): PacNotices {
        if (notice.groups.isNullOrEmpty()) return notice
        val info = transferCache.getProjectGroupAndUsers(projectId)?.associateBy { it.roleName } ?: return notice
        val groups = notice.groups.mapNotNull { info[it]?.displayName }.ifEmpty { null }
        return notice.copy(groups = groups)
    }

    fun yaml2Model(
        yamlInput: YamlTransferInput
    ): Model {
        yamlInput.aspectWrapper.setYaml4Yaml(yamlInput.yaml, PipelineTransferAspectWrapper.AspectType.BEFORE)
        val stageList = mutableListOf<Stage>()
        val model = Model(
            name = yamlInput.yaml.name ?: yamlInput.pipelineInfo?.pipelineName ?: "",
            desc = yamlInput.yaml.desc ?: yamlInput.pipelineInfo?.pipelineDesc ?: "",
            stages = stageList,
            labels = emptyList(),
            instanceFromTemplate = yamlInput.yaml.checkForTemplateUse(),
            pipelineCreator = yamlInput.pipelineInfo?.creator ?: yamlInput.userId
        )
        model.latestVersion = yamlInput.pipelineInfo?.version ?: 0
        model.publicVarGroups = yamlInput.yaml.formatVariableTemplates().map {
            PublicVarGroupRef.create(groupName = it.name, versionName = it.version)
        }

        // 蓝盾引擎会将stageId从1开始顺序强制重写，因此在生成model时保持一致
        val stageIndex = AtomicInteger(0)
        // trigger stage
        if (!yamlInput.yaml.checkForTemplateUse()) {
            stageList.add(modelStage.yaml2TriggerStage(yamlInput, stageIndex.incrementAndGet()))
        }

        // 其他的stage
        formatStage(yamlInput, stageList, stageIndex)
        // 添加finally
        formatFinally(yamlInput, stageList, stageIndex.incrementAndGet())
        formatTemplate(yamlInput, model)
        yamlInput.aspectWrapper.setModel4Model(model, PipelineTransferAspectWrapper.AspectType.AFTER)
        return model
    }

    private fun formatTemplate(
        input: YamlTransferInput,
        model: Model
    ) {
        val template = input.yaml.formatExtends()?.template
        if (template != null) {
            model.templateId = template.templateId
            model.template = TemplateInstanceDescriptor(
                templateRefType = if (template.templateId != null) {
                    TemplateRefType.ID
                } else {
                    TemplateRefType.PATH
                },
                templatePath = template.templatePath,
                templateRef = template.templateRef,
                templateId = template.templateId,
                templateVersionName = template.templateVersionName,
                templateVariables = template.variables?.map {
                    TemplateVariable(
                        key = it.key,
                        value = it.value.value,
                        allowModifyAtStartup = it.value.allowModifyAtStartup ?: false
                    )
                },
                triggerConfigs = template.triggerConfig?.map {
                    TemplateInstanceTriggerConfig(
                        stepId = it.key,
                        disabled = it.value.disabled,
                        cron = it.value.cron?.let { c -> listOf(c) },
                        variables = it.value.variables?.map { v ->
                            TemplateVariable(key = v.key, value = v.value)
                        }
                    )
                },
                recommendedVersion = template.recommendedVersion?.let {
                    TemplateInstanceRecommendedVersion(
                        allowModifyAtStartup = it.allowModifyAtStartup,
                        major = it.major,
                        minor = it.minor,
                        fix = it.fix,
                        buildNo = it.buildNo?.let { buildNo ->
                            TemplateInstanceRecommendedVersion.BuildNo(buildNo.initialValue)
                        }
                    )
                }
            )
            model.overrideTemplateField = TemplateInstanceField(
                paramIds = template.variables?.keys?.toList(),
                triggerStepIds = template.triggerConfig?.keys?.toList(),
                settingGroups = input.yaml.settingGroups(),
            )
        }
    }

    private fun formatStage(
        yamlInput: YamlTransferInput,
        stageList: MutableList<Stage>,
        stageIndex: AtomicInteger
    ) {
        yamlInput.yaml.formatStages().forEach { stage ->
            yamlInput.aspectWrapper.setYamlStage4Yaml(
                yamlStage = stage,
                aspectType = PipelineTransferAspectWrapper.AspectType.BEFORE
            )
            stageList.add(
                modelStage.yaml2Stage(
                    stage = stage,
                    // stream的stage标号从1开始，后续都加1
                    stageIndex = stageIndex.incrementAndGet(),
                    yamlInput = yamlInput
                ).also {
                    yamlInput.aspectWrapper.setModelStage4Model(it, PipelineTransferAspectWrapper.AspectType.AFTER)
                }
            )
        }
    }

    private fun formatFinally(
        yamlInput: YamlTransferInput,
        stageList: MutableList<Stage>,
        stageIndex: Int
    ) {
        val finallyJobs = yamlInput.yaml.formatFinallyStage()
        if (finallyJobs.isNotEmpty()) {
            yamlInput.aspectWrapper.setYamlStage4Yaml(
                aspectType = PipelineTransferAspectWrapper.AspectType.BEFORE
            )
            stageList.add(
                modelStage.yaml2FinallyStage(
                    stageIndex = stageIndex,
                    finallyJobs = finallyJobs,
                    yamlInput = yamlInput
                ).also {
                    yamlInput.aspectWrapper.setModelStage4Model(it, PipelineTransferAspectWrapper.AspectType.AFTER)
                }
            )
        }
    }

    fun model2yaml(modelInput: ModelTransferInput): IPreTemplateScriptBuildYamlParser {
        modelInput.aspectWrapper.setModel4Model(modelInput.model, PipelineTransferAspectWrapper.AspectType.BEFORE)
        val label = prepareYamlLabels(modelInput.setting).ifEmpty { null }
        val yaml = when (modelInput.version) {
            YamlVersion.V2_0 -> throw PipelineTransferException(YAML_NOT_VALID, arrayOf("only support v3"))
            YamlVersion.V3_0 -> PreTemplateScriptBuildYamlV3Parser(
                version = "v3.0",
                name = modelInput.setting.pipelineName,
                desc = modelInput.setting.desc.ifEmpty { null },
                label = label,
                resources = modelInput.model.resources,
                syntaxDialect = makeSyntaxDialect(modelInput.setting)
            )
        }

        val triggerOn = makeTriggerOn(modelInput)
        when (modelInput.version) {
            YamlVersion.V2_0 -> {
                throw PipelineTransferException(YAML_NOT_VALID, arrayOf("only support v3"))
            }

            YamlVersion.V3_0 -> {
                yaml.triggerOn = triggerOn.ifEmpty { null }?.let { if (it.size == 1) it.first() else it }
            }
        }
        yaml.notices = makeNoticesV3(modelInput)
        yaml.stages = makeStages(modelInput).ifEmpty { null }?.let { TransferMapper.anyTo(it) }
        val variables = mutableMapOf<String, Any>()
        modelInput.model.handlePublicVarInfo()
        val publicVarGroups = modelInput.model.publicVarGroups
        if (!publicVarGroups.isNullOrEmpty()) {
            variables[TEMPLATE_KEY] = publicVarGroups.map {
                VariableTemplate(it.groupName, it.versionName)
            }
        }
        // 模板实例化流水线：仅输出公共变量组引用，不输出模板参数变量
        if (modelInput.model.template == null) {
            variableTransfer.makeVariableFromModel(modelInput.model.getTriggerContainer())?.let { variables.putAll(it) }
        }
        yaml.variables = if (variables.isEmpty()) null else variables
        yaml.extends = makeExtend(modelInput.model)
        yaml.finally = makeFinally(modelInput)?.ifEmpty { null }
        yaml.concurrency = makeConcurrency(modelInput)
        yaml.customBuildNum = makeBuildNum(modelInput)
        yaml.recommendedVersion = variableTransfer.makeRecommendedVersion(getTriggerContainer(modelInput))
        yaml.disablePipeline = modelInput.setting.yamlDisabled().nullIfDefault(false)
        yaml.failIfVariableInvalid = modelInput.setting.failIfVariableInvalid.nullIfDefault(false)
        yaml.cancelPolicy =
            modelInput.setting.buildCancelPolicy.nullIfDefault(BuildCancelPolicy.EXECUTE_PERMISSION)?.yamlCode()
        if (modelInput.channelCode == ChannelCode.CREATIVE_STREAM) {
            yaml.runsOn = RootRunsOn.fromRuntimeResource(
                modelInput.setting.runtimeResource()
            ).toYaml()
        }
        modelInput.aspectWrapper.setYaml4Yaml(yaml, PipelineTransferAspectWrapper.AspectType.AFTER)
        return yaml
    }

    private fun makeStages(modelInput: ModelTransferInput): MutableList<PreStage> {
        val stages = mutableListOf<PreStage>()
        if (modelInput.fromTemplate()) return mutableListOf()
        modelInput.model.stages.forEachIndexed { index, stage ->
            if (index == 0 || stage.finally) return@forEachIndexed
            modelInput.aspectWrapper.setModelStage4Model(stage, PipelineTransferAspectWrapper.AspectType.BEFORE)
            val ymlStage = modelStage.model2YamlStage(
                stage = stage,
                userId = modelInput.userId,
                projectId = modelInput.setting.projectId,
                aspectWrapper = modelInput.aspectWrapper,
                channelCode = modelInput.channelCode
            )
            modelInput.aspectWrapper.setYamlStage4Yaml(
                yamlPreStage = ymlStage,
                aspectType = PipelineTransferAspectWrapper.AspectType.AFTER
            )
            stages.add(ymlStage)
        }
        return stages
    }

    private fun makeFinally(modelInput: ModelTransferInput): LinkedHashMap<String, Any>? {
        if (modelInput.fromTemplate()) return LinkedHashMap()
        val lastStage = modelInput.model.stages.lastOrNull()
        val finally = if (lastStage != null && lastStage.finally) {
            modelInput.aspectWrapper.setModelStage4Model(lastStage, PipelineTransferAspectWrapper.AspectType.BEFORE)
            modelStage.model2YamlStage(
                stage = lastStage,
                userId = modelInput.userId,
                projectId = modelInput.setting.projectId,
                aspectWrapper = modelInput.aspectWrapper,
                channelCode = modelInput.channelCode
            ).jobs
        } else null
        return finally as LinkedHashMap<String, Any>?
    }

    private fun makeExtend(templateInfo: Model): PreExtends? {
        if (templateInfo.template == null) return null
        with(templateInfo.template!!) {
            return PreExtends(
                template = ExtendsTemplate(
                    templatePath = templatePath,
                    templateRef = templateRef,
                    templateId = templateId,
                    templateVersionName = templateVersionName,
                    variables = templateVariables?.associateBy(
                        { it.key },
                        { PreTemplateVariable(it.value, it.allowModifyAtStartup) }
                    )?.ifEmpty { null },
                    triggerConfig = triggerConfigs?.filter { it.stepId != null }?.associateBy(
                        { it.stepId!! },
                        {
                            ExtendsTriggerConfig(
                                disabled = it.disabled,
                                cron = it.cron?.firstOrNull(),
                                variables = it.variables?.filter { v -> v.value != null }
                                    ?.associateBy({ v -> v.key }, { v -> v.value!! })
                            )
                        }
                    )?.ifEmpty { null },
                    recommendedVersion = recommendedVersion?.let {
                        ExtendsRecommendedVersion(
                            allowModifyAtStartup = it.allowModifyAtStartup,
                            major = it.major,
                            minor = it.minor,
                            fix = it.fix,
                            buildNo = it.buildNo?.let { buildNo ->
                                ExtendsRecommendedVersion.BuildNo(
                                    initialValue = buildNo.buildNo,
                                )
                            }
                        )
                    }
                )
            )
        }
    }

    fun getTriggerContainer(modelInput: ModelTransferInput): TriggerContainer? {
        if (modelInput.fromTemplate()) return null
        return modelInput.model.stages.firstOrNull()?.containers?.firstOrNull() as TriggerContainer?
    }

    fun makeNoticesV3(modelInput: ModelTransferInput): List<PacNotices>? {
        if (modelInput.fromTemplate() && !modelInput.overrideTemplateSettingGroups(PipelineSettingGroupType.NOTICES)) {
            return null
        }
        return makeNoticesV3(modelInput.setting)
    }


    fun makeNoticesV3(setting: PipelineSetting): List<PacNotices>? {
        val res = mutableListOf<PacNotices>()
        setting.successSubscriptionList?.ifEmpty { setting.successSubscription?.let { listOf(it) } }?.forEach {
            if (it.types.isNotEmpty()) {
                val notice = PacNotices(it, IfType.SUCCESS.name)
                res.add(prepareYamlGroups(setting.projectId, notice))
            }
        }
        setting.failSubscriptionList?.ifEmpty { setting.failSubscription?.let { listOf(it) } }?.forEach {
            if (it.types.isNotEmpty()) {
                val notice = PacNotices(it, IfType.FAILURE.name)
                res.add(prepareYamlGroups(setting.projectId, notice))
            }
        }
        setting.cancelSubscriptionList.orEmpty().forEach {
            if (it.types.isNotEmpty()) {
                val notice = PacNotices(it, IfType.CANCELED.name)
                res.add(prepareYamlGroups(setting.projectId, notice))
            }
        }
        setting.publishSubscriptionList.orEmpty().forEach {
            if (it.types.isNotEmpty()) {
                val notice = PacNotices(it, IfType.RELEASED.name)
                res.add(prepareYamlGroups(setting.projectId, notice))
            }
        }
        return res.ifEmpty { null }
    }

    fun makeBuildNum(modelInput: ModelTransferInput): String? {
        if (modelInput.fromTemplate() &&
            !modelInput.overrideTemplateSettingGroups(PipelineSettingGroupType.CUSTOM_BUILD_NUM)
        ) {
            return null
        }
        return modelInput.setting.buildNumRule
    }

    fun makeConcurrency(modelInput: ModelTransferInput): Concurrency? {
        if (modelInput.fromTemplate() &&
            !modelInput.overrideTemplateSettingGroups(PipelineSettingGroupType.CONCURRENCY)
        ) {
            return null
        }
        return makeConcurrency(modelInput.setting)
    }

    fun makeConcurrency(setting: PipelineSetting): Concurrency? {
        if (setting.runLockType == PipelineRunLockType.GROUP_LOCK ||
            setting.runLockType == PipelineRunLockType.LOCK
        ) {
            val subGroup = setting.concurrencySubGroup?.takeIf { it.isNotBlank() }
            // ① 整组取消不输出队列字段；③④ 带 sub-group，仍然输出队列字段。
            val groupWideCancel = setting.concurrencyCancelInProgress && subGroup == null
            return Concurrency(
                group = setting.concurrencyGroup,
                cancelInProgress = if (subGroup != null) {
                    setting.concurrencyCancelInProgress
                } else {
                    setting.concurrencyCancelInProgress.nullIfDefault(false)
                },
                queueLength = if (groupWideCancel) {
                    null
                } else {
                    setting.maxQueueSize.nullIfDefault(VariableDefault.DEFAULT_PIPELINE_SETTING_MAX_QUEUE_SIZE)
                },
                queueTimeoutMinutes = if (groupWideCancel) {
                    null
                } else {
                    setting.waitQueueTimeMinute.nullIfDefault(VariableDefault.DEFAULT_WAIT_QUEUE_TIME_MINUTE)
                },
                maxParallel = null,
                subGroup = subGroup
            )
        }
        if (setting.runLockType == PipelineRunLockType.MULTIPLE) {
            return Concurrency(
                group = null,
                cancelInProgress = null,
                queueLength = null,
                queueTimeoutMinutes = setting.waitQueueTimeMinute
                    .nullIfDefault(VariableDefault.DEFAULT_WAIT_QUEUE_TIME_MINUTE),
                maxParallel = setting.maxConRunningQueueSize.nullIfDefault(PIPELINE_SETTING_MAX_CON_QUEUE_SIZE_DEFAULT)
            )
        }
        return null
    }

    private fun makeTriggerOn(modelInput: ModelTransferInput): List<IPreTriggerOn> {
        if (modelInput.model.stages.isEmpty()) return emptyList()
        modelInput.aspectWrapper.setModelStage4Model(
            modelInput.model.stages[0],
            PipelineTransferAspectWrapper.AspectType.BEFORE
        )
        modelInput.aspectWrapper.setModelJob4Model(
            modelInput.model.stages[0].containers[0],
            PipelineTransferAspectWrapper.AspectType.BEFORE
        )
        val triggers = getTriggerContainer(modelInput)?.elements ?: return emptyList()
        val baseTrigger = elementTransfer.baseTriggers2yaml(
            elements = triggers,
            aspectWrapper = modelInput.aspectWrapper,
            channelCode = modelInput.channelCode,
            userId = modelInput.userId,
            projectId = modelInput.setting.projectId
        )?.toPre(modelInput.version)
        val scmTrigger = elementTransfer.scmTriggers2Yaml(
            triggers, modelInput.setting.projectId, modelInput.aspectWrapper
        )
        // TAPD 触发独立聚合，与代码库触发平级
        val tapdTrigger = elementTransfer.tapdTriggers2Yaml(triggers, modelInput.aspectWrapper)
            .map { it.toPre(modelInput.version) }
        // 统一框架触发器（如制品到达）：注册表驱动，已带 type 标识，与代码库触发平级
        val registryTrigger = elementTransfer.registryTriggers2Yaml(
            triggers, modelInput.version, modelInput.aspectWrapper
        )
        return when (modelInput.version) {
            YamlVersion.V2_0 -> makeTriggerOnV2(modelInput, scmTrigger, baseTrigger)
            YamlVersion.V3_0 -> makeTriggerOnV3(
                version = modelInput.version,
                scmTrigger = scmTrigger,
                tapdTrigger = tapdTrigger,
                registryTrigger = registryTrigger,
                baseTrigger = baseTrigger
            )
        }
    }

    private fun makeTriggerOnV2(
        modelInput: ModelTransferInput,
        scmTrigger: Map<ScmType, List<TriggerOn>>,
        baseTrigger: IPreTriggerOn?
    ): List<IPreTriggerOn> {
        val defaultScm = scmTrigger[modelInput.defaultScmType]
        // 融合默认git触发器 + 基础触发器
        if (defaultScm != null && defaultScm.size == 1) {
            val res = defaultScm.first().toPre(modelInput.version) as PreTriggerOn
            return listOf(
                res.copy(
                    manual = baseTrigger?.manual,
                    schedules = baseTrigger?.schedules,
                    remote = baseTrigger?.remote
                )
            )
        }
        // 只带基础触发器 / 不带触发器
        return if (baseTrigger != null) listOf(baseTrigger) else emptyList()
    }

    private fun makeTriggerOnV3(
        version: YamlVersion,
        scmTrigger: Map<ScmType, List<TriggerOn>>,
        tapdTrigger: List<IPreTriggerOn>,
        registryTrigger: List<IPreTriggerOn>,
        baseTrigger: IPreTriggerOn?
    ): List<IPreTriggerOn> {
        val triggerV3 = collectTriggerOnV3(version, scmTrigger, tapdTrigger)
        triggerV3.addAll(registryTrigger)
        return mergeBaseTriggerOnV3(baseTrigger, triggerV3)
    }

    private fun collectTriggerOnV3(
        version: YamlVersion,
        scmTrigger: Map<ScmType, List<TriggerOn>>,
        tapdTrigger: List<IPreTriggerOn>
    ): MutableList<IPreTriggerOn> {
        val triggerV3: MutableList<IPreTriggerOn> = scmTrigger.flatMap { (scmType, triggerOns) ->
            triggerOns.map { pre ->
                val preV3 = pre.toPre(version) as PreTriggerOnV3
                if (!preV3.repoName.isNullOrBlank() || scmType != ScmType.CODE_GIT) {
                    preV3.type = scmType.alis
                }
                preV3
            }
        }.toMutableList()
        tapdTrigger.forEach { pre ->
            (pre as? PreTriggerOnV3)?.type = TriggerType.TAPD.alis
            triggerV3.add(pre)
        }
        return triggerV3
    }

    private fun mergeBaseTriggerOnV3(
        baseTrigger: IPreTriggerOn?,
        triggerV3: List<IPreTriggerOn>
    ): List<IPreTriggerOn> {
        if (baseTrigger == null) return triggerV3
        return when (triggerV3.size) {
            // 只带基础触发器
            0 -> listOf(baseTrigger)
            1 -> listOf(mergeSingleTriggerOnV3(baseTrigger, triggerV3.first() as PreTriggerOnV3))
            // 队列首插入基础触发器
            else -> listOf(baseTrigger) + triggerV3
        }
    }

    private fun mergeSingleTriggerOnV3(
        baseTrigger: IPreTriggerOn,
        only: PreTriggerOnV3
    ): IPreTriggerOn {
        // 融合唯一触发器（代码库 / TAPD / 通用框架触发器）+ 基础触发器
        return only.copy(
            manual = baseTrigger.manual,
            schedules = baseTrigger.schedules,
            remote = baseTrigger.remote
        )
    }

    private fun makeSyntaxDialect(setting: PipelineSetting): String? {
        val asCodeSettings = setting.pipelineAsCodeSettings ?: return null
        return when {
            asCodeSettings.inheritedDialect == true -> SyntaxDialectType.INHERIT.name
            asCodeSettings.pipelineDialect == PipelineDialectType.CLASSIC.name -> SyntaxDialectType.CLASSIC.name
            asCodeSettings.pipelineDialect == PipelineDialectType.CONSTRAINED.name -> SyntaxDialectType.CONSTRAINT.name
            else -> null
        }
    }

    @Suppress("NestedBlockDepth")
    private fun preparePipelineLabels(
        userId: String,
        projectCode: String,
        yaml: IPreTemplateScriptBuildYamlParser
    ): List<String> {
        val ymlLabel = yaml.label ?: return emptyList()
        val labels = mutableListOf<String>()

        transferCache.getPipelineLabel(userId, projectCode)?.forEach { group ->
            group.labels.forEach {
                if (ymlLabel.contains(it.name)) labels.add(it.id)
            }
        }
        return labels
    }

    private fun prepareYamlLabels(
        pipelineSetting: PipelineSetting
    ): List<String> {
        val labels = mutableListOf<String>()
        pipelineSetting.labels.forEach { labelId ->
            transferCache.getPipelineLabelById(
                projectId = pipelineSetting.projectId, labelId = labelId
            )?.let {
                labels.add(it.name)
            }
        }
        return labels
    }
}
