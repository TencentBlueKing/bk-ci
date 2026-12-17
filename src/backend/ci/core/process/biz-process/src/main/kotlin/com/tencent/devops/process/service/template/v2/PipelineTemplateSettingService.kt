package com.tencent.devops.process.service.template.v2

import com.tencent.devops.common.api.exception.ErrorCodeException
import com.tencent.devops.common.api.util.HashUtil
import com.tencent.devops.common.pipeline.pojo.setting.PipelineSetting
import com.tencent.devops.process.constant.ProcessMessageCode.ERROR_TEMPLATE_SETTING_DRAFT_VERSION_NOT_EXISTS
import com.tencent.devops.process.constant.ProcessMessageCode.ERROR_TEMPLATE_SETTING_NOT_EXISTS
import com.tencent.devops.process.dao.label.PipelineLabelDao
import com.tencent.devops.process.dao.PipelineTemplateSettingDraftVersionDao
import com.tencent.devops.process.dao.template.PipelineTemplateSettingDao
import com.tencent.devops.process.pojo.template.v2.PipelineTemplateSettingCommonCondition
import com.tencent.devops.process.pojo.template.v2.PipelineTemplateSettingUpdateInfo
import com.tencent.devops.process.service.label.PipelineGroupService
import org.jooq.DSLContext
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.stereotype.Service

/**
 * 流水线模版设置相关类
 */
@Service
class PipelineTemplateSettingService @Autowired constructor(
    private val dslContext: DSLContext,
    private val pipelineTemplateSettingDao: PipelineTemplateSettingDao,
    private val pipelineGroupService: PipelineGroupService,
    private val pipelineLabelDao: PipelineLabelDao,
    private val pipelineTemplateSettingDraftVersionDao: PipelineTemplateSettingDraftVersionDao
) {
    fun get(commonCondition: PipelineTemplateSettingCommonCondition): PipelineSetting {
        return pipelineTemplateSettingDao.get(
            commonCondition = commonCondition,
            dslContext = dslContext
        ) ?: throw ErrorCodeException(errorCode = ERROR_TEMPLATE_SETTING_NOT_EXISTS)
    }

    fun get(
        projectId: String,
        templateId: String,
        settingVersion: Int
    ): PipelineSetting {
        return pipelineTemplateSettingDao.get(
            commonCondition = PipelineTemplateSettingCommonCondition(
                projectId = projectId,
                templateId = templateId,
                settingVersion = settingVersion
            ),
            dslContext = dslContext
        ) ?: throw ErrorCodeException(errorCode = ERROR_TEMPLATE_SETTING_NOT_EXISTS)
    }

    fun getWithLabels(
        userId: String,
        projectId: String,
        templateId: String,
        settingVersion: Int
    ): PipelineSetting {
        val templateSetting = get(
            projectId = projectId,
            templateId = templateId,
            settingVersion = settingVersion
        )
        return enrichLabels(
            userId = userId,
            projectId = projectId,
            templateId = templateId,
            setting = templateSetting
        )
    }

    /**
     * labels 为空时回查分组标签，历史 setting 表可能未存 labels。
     */
    private fun enrichLabels(
        userId: String,
        projectId: String,
        templateId: String,
        setting: PipelineSetting
    ): PipelineSetting {
        // 历史的settingVersion表中labels字段可能为空,需要单独再查询
        return if (setting.labels.isNotEmpty()) {
            val labelIds = setting.labels.map { HashUtil.decodeIdToLong(it) }.toSet()
            val labelNames = pipelineLabelDao.getByIds(dslContext, projectId, labelIds).map { it.name }
            setting.copy(labelNames = labelNames)
        } else {
            // 获取模版labels
            val labels = ArrayList<String>()
            val labelNames = ArrayList<String>()
            pipelineGroupService.getGroups(
                userId = userId,
                projectId = projectId,
                pipelineId = templateId
            ).forEach {
                labels.addAll(it.labels)
                labelNames.addAll(it.labelNames)
            }
            setting.copy(labels = labels, labelNames = labelNames)
        }
    }

    fun getOrNull(
        projectId: String,
        templateId: String,
        settingVersion: Int
    ): PipelineSetting? {
        return pipelineTemplateSettingDao.get(
            commonCondition = PipelineTemplateSettingCommonCondition(
                projectId = projectId,
                templateId = templateId,
                settingVersion = settingVersion
            ),
            dslContext = dslContext
        )
    }

    /**
     * 查询指定版本的模板设置，并在 labels 为空时补齐分组标签。
     * 设置版本不存在时返回 null，供更新链路沿用当前生效设置使用。
     */
    fun getWithLabelsOrNull(
        userId: String,
        projectId: String,
        templateId: String,
        settingVersion: Int
    ): PipelineSetting? {
        if (settingVersion <= 0) return null
        val templateSetting = getOrNull(
            projectId = projectId,
            templateId = templateId,
            settingVersion = settingVersion
        ) ?: return null
        return enrichLabels(
            userId = userId,
            projectId = projectId,
            templateId = templateId,
            setting = templateSetting
        )
    }

    fun count(commonCondition: PipelineTemplateSettingCommonCondition): Int {
        return pipelineTemplateSettingDao.count(
            commonCondition = commonCondition,
            dslContext = dslContext
        )
    }

    fun getPipelineTemplateSetting(
        projectId: String,
        templateId: String,
        settingVersion: Int
    ): PipelineSetting {
        return pipelineTemplateSettingDao.get(
            commonCondition = PipelineTemplateSettingCommonCondition(
                projectId = projectId,
                templateId = templateId,
                settingVersion = settingVersion
            ),
            dslContext = dslContext
        ) ?: throw ErrorCodeException(errorCode = ERROR_TEMPLATE_SETTING_NOT_EXISTS)
    }

    fun delete(
        transactionContext: DSLContext? = null,
        commonCondition: PipelineTemplateSettingCommonCondition
    ) {
        pipelineTemplateSettingDao.delete(
            dslContext = dslContext,
            commonCondition = commonCondition
        )
    }

    // 修剪最新的版本记录。
    fun pruneLatestVersions(
        transactionContext: DSLContext? = null,
        projectId: String,
        templateId: String,
        limit: Int
    ) {
        pipelineTemplateSettingDao.pruneLatestVersions(
            dslContext = transactionContext ?: dslContext,
            projectId = projectId,
            templateId = templateId,
            limit = limit
        )
    }

    fun list(commonCondition: PipelineTemplateSettingCommonCondition): List<PipelineSetting> {
        return pipelineTemplateSettingDao.list(
            dslContext = dslContext,
            commonCondition = commonCondition
        )
    }

    fun createOrUpdate(
        transactionContext: DSLContext? = null,
        pipelineTemplateSetting: PipelineSetting
    ) {
        pipelineTemplateSettingDao.createOrUpdate(
            dslContext = transactionContext ?: dslContext,
            record = pipelineTemplateSetting
        )
    }

    fun update(
        transactionContext: DSLContext? = null,
        record: PipelineTemplateSettingUpdateInfo,
        commonCondition: PipelineTemplateSettingCommonCondition
    ) {
        pipelineTemplateSettingDao.update(
            dslContext = transactionContext ?: dslContext,
            record = record,
            commonCondition = commonCondition
        )
    }

    fun getByDraftVersion(
        projectId: String,
        templateId: String,
        version: Long,
        draftVersion: Int
    ): PipelineSetting {
        return pipelineTemplateSettingDraftVersionDao.get(
            dslContext = dslContext,
            projectId = projectId,
            templateId = templateId,
            version = version,
            draftVersion = draftVersion
        )?.toPipelineSetting() ?: throw ErrorCodeException(
            errorCode = ERROR_TEMPLATE_SETTING_DRAFT_VERSION_NOT_EXISTS,
            params = arrayOf(draftVersion.toString())
        )
    }
}
