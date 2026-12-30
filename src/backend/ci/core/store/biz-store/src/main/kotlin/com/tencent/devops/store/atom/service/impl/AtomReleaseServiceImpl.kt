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

package com.tencent.devops.store.atom.service.impl

import com.fasterxml.jackson.core.type.TypeReference
import com.tencent.devops.artifactory.api.ServiceArchiveComponentPkgResource
import com.tencent.devops.common.api.constant.CommonMessageCode
import com.tencent.devops.common.api.constant.DEFAULT_LOCALE_LANGUAGE
import com.tencent.devops.common.api.constant.DEPLOY
import com.tencent.devops.common.api.constant.DEVELOP
import com.tencent.devops.common.api.constant.IN_READY_TEST
import com.tencent.devops.common.api.constant.KEY_DEFAULT_LOCALE_LANGUAGE
import com.tencent.devops.common.api.constant.KEY_REPOSITORY_HASH_ID
import com.tencent.devops.common.api.constant.MASTER
import com.tencent.devops.common.api.constant.SECURITY
import com.tencent.devops.common.api.constant.TEST
import com.tencent.devops.common.api.enums.FrontendTypeEnum
import com.tencent.devops.common.api.exception.ErrorCodeException
import com.tencent.devops.common.api.exception.RemoteServiceException
import com.tencent.devops.common.api.pojo.Result
import com.tencent.devops.common.api.util.JsonSchemaUtil
import com.tencent.devops.common.api.util.JsonUtil
import com.tencent.devops.common.api.util.UUIDUtil
import com.tencent.devops.common.client.Client
import com.tencent.devops.common.notify.enums.NotifyType
import com.tencent.devops.common.pipeline.pojo.element.market.MarketBuildAtomElement
import com.tencent.devops.common.pipeline.pojo.element.market.MarketBuildLessAtomElement
import com.tencent.devops.common.redis.RedisLock
import com.tencent.devops.common.redis.RedisOperation
import com.tencent.devops.common.service.config.CommonConfig
import com.tencent.devops.common.service.prometheus.BkTimed
import com.tencent.devops.common.web.utils.I18nUtil
import com.tencent.devops.model.store.tables.records.TAtomRecord
import com.tencent.devops.notify.api.service.ServiceNotifyMessageTemplateResource
import com.tencent.devops.notify.pojo.SendNotifyMessageTemplateRequest
import com.tencent.devops.quality.api.v2.ServiceQualityControlPointMarketResource
import com.tencent.devops.quality.api.v2.ServiceQualityIndicatorMarketResource
import com.tencent.devops.quality.api.v2.ServiceQualityMetadataMarketResource
import com.tencent.devops.quality.api.v2.pojo.ControlPointPosition
import com.tencent.devops.quality.api.v2.pojo.ControlPointPosition.Companion.AFTER_POSITION
import com.tencent.devops.quality.api.v2.pojo.ControlPointPosition.Companion.BEFORE_POSITION
import com.tencent.devops.quality.api.v2.pojo.QualityControlPoint
import com.tencent.devops.quality.api.v2.pojo.enums.IndicatorType
import com.tencent.devops.quality.api.v2.pojo.op.IndicatorUpdate
import com.tencent.devops.quality.api.v2.pojo.op.QualityMetaData
import com.tencent.devops.store.atom.dao.AtomDao
import com.tencent.devops.store.atom.util.AtomOsMapUtil
import com.tencent.devops.store.atom.dao.AtomLabelRelDao
import com.tencent.devops.store.atom.dao.MarketAtomDao
import com.tencent.devops.store.atom.dao.MarketAtomEnvInfoDao
import com.tencent.devops.store.atom.dao.MarketAtomFeatureDao
import com.tencent.devops.store.atom.dao.MarketAtomVersionLogDao
import com.tencent.devops.store.atom.service.AtomIndexTriggerCalService
import com.tencent.devops.store.atom.service.AtomNotifyService
import com.tencent.devops.store.atom.service.AtomQualityService
import com.tencent.devops.store.atom.service.AtomReleaseService
import com.tencent.devops.store.atom.service.MarketAtomArchiveService
import com.tencent.devops.store.atom.service.MarketAtomCommonService
import com.tencent.devops.store.common.dao.ClassifyDao
import com.tencent.devops.store.common.configuration.StoreNotifyProperties
import com.tencent.devops.store.common.dao.StoreErrorCodeInfoDao
import com.tencent.devops.store.common.dao.StoreMemberDao
import com.tencent.devops.store.common.dao.StoreProjectRelDao
import com.tencent.devops.store.common.dao.StoreReleaseDao
import com.tencent.devops.store.common.dao.StoreStatisticTotalDao
import com.tencent.devops.store.common.service.StoreCommonService
import com.tencent.devops.store.common.service.StoreComponentContractService
import com.tencent.devops.store.common.service.StoreFileService
import com.tencent.devops.store.common.service.StoreI18nMessageService
import com.tencent.devops.store.common.service.StoreNotifyService
import com.tencent.devops.store.common.service.StoreWebsocketService
import com.tencent.devops.store.common.utils.AtomPropsCacheManager
import com.tencent.devops.store.common.utils.StoreRunInfoCacheManager
import com.tencent.devops.store.common.utils.StoreUtils
import com.tencent.devops.store.constant.StoreMessageCode
import com.tencent.devops.store.constant.StoreMessageCode.GET_INFO_NO_PERMISSION
import com.tencent.devops.store.constant.StoreMessageCode.NO_COMPONENT_ADMIN_AND_CREATETOR_PERMISSION
import com.tencent.devops.store.constant.StoreMessageCode.NO_COMPONENT_ADMIN_PERMISSION
import com.tencent.devops.store.constant.StoreMessageCode.STORE_ATOM_NOT_BRANCH_TEST_VERSION
import com.tencent.devops.store.constant.StoreMessageCode.STORE_ATOM_OPERATE_CONCURRENT
import com.tencent.devops.store.constant.StoreMessageCode.STORE_ATOM_NOT_IN_RELEASE_PROCESS
import com.tencent.devops.store.constant.StoreMessageCode.STORE_BRANCH_TEST_END_STATUS_INVALID
import com.tencent.devops.store.constant.StoreMessageCode.USER_REPOSITORY_ERROR_JSON_FIELD_IS_INVALID
import com.tencent.devops.store.constant.StoreMessageCode.USER_UPLOAD_PACKAGE_INVALID
import com.tencent.devops.store.pojo.atom.AtomEnvRequest
import com.tencent.devops.store.pojo.atom.AtomFeatureRequest
import com.tencent.devops.store.pojo.atom.AtomOfflineReq
import com.tencent.devops.store.pojo.atom.AtomReleaseRequest
import com.tencent.devops.store.pojo.atom.GetAtomConfigResult
import com.tencent.devops.store.pojo.atom.GetAtomQualityConfigResult
import com.tencent.devops.store.pojo.atom.MarketAtomCreateRequest
import com.tencent.devops.store.pojo.atom.MarketAtomUpdateRequest
import com.tencent.devops.store.pojo.atom.UpdateAtomInfo
import com.tencent.devops.store.pojo.atom.UpdateAtomPackageInfo
import com.tencent.devops.store.pojo.atom.enums.AtomStatusEnum
import com.tencent.devops.store.pojo.common.ATOM_UPLOAD_ID_KEY_PREFIX
import com.tencent.devops.store.pojo.common.BK_STORE_ATOM_AUDIT_NOTIFY
import com.tencent.devops.store.pojo.common.ERROR_JSON_NAME
import com.tencent.devops.store.pojo.common.KEY_CODE_SRC
import com.tencent.devops.store.pojo.common.KEY_CONFIG
import com.tencent.devops.store.pojo.common.KEY_EXECUTION
import com.tencent.devops.store.pojo.common.KEY_INPUT
import com.tencent.devops.store.pojo.common.KEY_INPUT_GROUPS
import com.tencent.devops.store.pojo.common.KEY_LANGUAGE
import com.tencent.devops.store.pojo.common.KEY_OUTPUT
import com.tencent.devops.store.pojo.common.KEY_PACKAGE_PATH
import com.tencent.devops.store.pojo.common.KEY_RELEASE_INFO
import com.tencent.devops.store.pojo.common.KEY_VERSION_INFO
import com.tencent.devops.store.pojo.common.QUALITY_JSON_NAME
import com.tencent.devops.store.pojo.common.STORE_BRANCH_TEST_LOCK_KEY_PREFIX
import com.tencent.devops.store.pojo.common.STORE_LATEST_TEST_FLAG_KEY_PREFIX
import com.tencent.devops.store.pojo.common.ServiceScopeConfig
import com.tencent.devops.store.pojo.common.StoreErrorCodeInfo
import com.tencent.devops.store.pojo.common.StoreI18nConfig
import com.tencent.devops.store.pojo.common.StorePackageInfoReq
import com.tencent.devops.store.pojo.common.TASK_JSON_NAME
import com.tencent.devops.store.pojo.common.UN_RELEASE
import com.tencent.devops.store.pojo.common.enums.AuditTypeEnum
import com.tencent.devops.store.pojo.common.enums.PackageSourceTypeEnum
import com.tencent.devops.store.pojo.common.enums.ReleaseTypeEnum
import com.tencent.devops.store.pojo.common.enums.StoreMemberTypeEnum
import com.tencent.devops.store.pojo.common.enums.StoreProjectTypeEnum
import com.tencent.devops.store.pojo.common.enums.StoreTypeEnum
import com.tencent.devops.store.pojo.common.publication.ReleaseProcessItem
import com.tencent.devops.store.pojo.common.publication.StoreProcessInfo
import com.tencent.devops.store.pojo.common.publication.StoreReleaseCreateRequest
import com.tencent.devops.store.utils.VersionUtils
import java.time.LocalDateTime
import java.util.Locale
import org.jooq.DSLContext
import org.jooq.impl.DSL
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Value

@Suppress("ALL")
abstract class AtomReleaseServiceImpl @Autowired constructor() : AtomReleaseService {

    @Autowired
    lateinit var dslContext: DSLContext

    @Autowired
    lateinit var atomDao: AtomDao

    @Autowired
    lateinit var marketAtomDao: MarketAtomDao

    @Autowired
    lateinit var storeProjectRelDao: StoreProjectRelDao

    @Autowired
    lateinit var marketAtomEnvInfoDao: MarketAtomEnvInfoDao

    @Autowired
    lateinit var storeMemberDao: StoreMemberDao

    @Autowired
    lateinit var marketAtomVersionLogDao: MarketAtomVersionLogDao

    @Autowired
    lateinit var marketAtomFeatureDao: MarketAtomFeatureDao

    @Autowired
    lateinit var atomLabelRelDao: AtomLabelRelDao

    @Autowired
    lateinit var storeReleaseDao: StoreReleaseDao

    @Autowired
    lateinit var storeErrorCodeInfoDao: StoreErrorCodeInfoDao

    @Autowired
    lateinit var storeStatisticTotalDao: StoreStatisticTotalDao

    @Autowired
    lateinit var classifyDao: ClassifyDao
    @Autowired
    lateinit var marketAtomCommonService: MarketAtomCommonService

    @Autowired
    lateinit var marketAtomArchiveService: MarketAtomArchiveService

    @Autowired
    lateinit var atomNotifyService: AtomNotifyService

    @Autowired
    lateinit var atomQualityService: AtomQualityService

    @Autowired
    lateinit var atomIndexTriggerCalService: AtomIndexTriggerCalService

    @Autowired
    lateinit var storeCommonService: StoreCommonService

    @Autowired
    lateinit var storeI18nMessageService: StoreI18nMessageService

    @Autowired
    lateinit var redisOperation: RedisOperation

    @Autowired
    lateinit var storeRunInfoCacheManager: StoreRunInfoCacheManager
    @Autowired
    lateinit var client: Client

    @Autowired
    lateinit var storeWebsocketService: StoreWebsocketService

    @Autowired
    lateinit var storeFileService: StoreFileService

    @Autowired
    lateinit var config: CommonConfig
    @Autowired
    lateinit var storeNotifyService: StoreNotifyService
    @Autowired
    lateinit var storeComponentContractService: StoreComponentContractService

    @Value("\${store.defaultAtomErrorCodeLength:6}")
    private var defaultAtomErrorCodeLength: Int = 6

    @Value("\${store.defaultAtomErrorCodePrefix:8}")
    private lateinit var defaultAtomErrorCodePrefix: String

    @Value("\${store.defaultAtomPublishReviewers:#{null}}")
    private val defaultAtomPublishReviewers: String? = null

    @Autowired
    lateinit var storeNotifyProperties: StoreNotifyProperties

    companion object {
        private val logger = LoggerFactory.getLogger(AtomReleaseServiceImpl::class.java)
    }

    private fun validateAddMarketAtomReq(
        marketAtomCreateRequest: MarketAtomCreateRequest,
        tenantId: String?
    ): Result<String>? {
        val atomCode = marketAtomCreateRequest.atomCode
        // 判断插件代码是否存在
        val codeCount = atomDao.countByCode(dslContext, atomCode, tenantId)
        if (codeCount > 0) {
            // 抛出错误提示
            return I18nUtil.generateResponseDataObject(
                messageCode = CommonMessageCode.PARAMETER_IS_EXIST,
                params = arrayOf(atomCode)
            )
        }
        val atomName = marketAtomCreateRequest.name
        // 判断插件名称是否存在
        val nameCount = atomDao.countByName(dslContext = dslContext, name = atomName, tenantId = tenantId)
        if (nameCount > 0) {
            // 抛出错误提示
            return I18nUtil.generateResponseDataObject(
                messageCode = CommonMessageCode.PARAMETER_IS_EXIST,
                params = arrayOf(atomName)
            )
        }
        return null
    }

    @BkTimed(extraTags = ["publish", "addMarketAtom"], value = "store_publish_pipeline_atom")
    override fun addMarketAtom(
        userId: String,
        marketAtomCreateRequest: MarketAtomCreateRequest,
        tenantId: String?
    ): Result<String> {
        logger.info("addMarketAtom userId is :$userId,marketAtomCreateRequest is :$marketAtomCreateRequest")
        val atomCode = marketAtomCreateRequest.atomCode
        val validateResult = validateAddMarketAtomReq(marketAtomCreateRequest, tenantId)
        if (validateResult != null) {
            logger.info("the validateResult is :$validateResult")
            return validateResult
        }
        val handleAtomPackageResult = handleAtomPackage(marketAtomCreateRequest, userId, atomCode)
        logger.info("the handleAtomPackageResult is :$handleAtomPackageResult")
        if (handleAtomPackageResult.isNotOk()) {
            return Result(handleAtomPackageResult.status, handleAtomPackageResult.message, null)
        }
        val handleAtomPackageMap = handleAtomPackageResult.data
        val id = UUIDUtil.generate()
        val atomEnvRequest = AtomEnvRequest(
            userId = userId,
            language = marketAtomCreateRequest.language,
            defaultFlag = true
        )
        dslContext.transaction { t ->
            val context = DSL.using(t)
            // 添加插件基本信息
            marketAtomDao.addMarketAtom(
                dslContext = context,
                userId = userId,
                id = id,
                repositoryHashId = handleAtomPackageMap?.get(KEY_REPOSITORY_HASH_ID) ?: "",
                codeSrc = handleAtomPackageMap?.get(KEY_CODE_SRC) ?: "",
                docsLink = storeCommonService.getStoreDetailUrl(StoreTypeEnum.ATOM, atomCode),
                marketAtomCreateRequest = marketAtomCreateRequest,
                tenantId = tenantId
            )
            // 初始化插件统计表数据
            storeStatisticTotalDao.initStatisticData(
                dslContext = context,
                storeCode = atomCode,
                storeType = StoreTypeEnum.ATOM.type.toByte()
            )
            // 默认给新建插件的人赋予管理员权限
            storeMemberDao.addStoreMember(
                dslContext = context,
                userId = userId,
                storeCode = atomCode,
                userName = userId,
                type = StoreMemberTypeEnum.ADMIN.type.toByte(),
                storeType = StoreTypeEnum.ATOM.type.toByte()
            )
            // 添加插件特性信息
            marketAtomFeatureDao.addAtomFeature(
                dslContext = context,
                userId = userId,
                atomFeatureRequest = AtomFeatureRequest(
                    atomCode = atomCode,
                    recommendFlag = true,
                    yamlFlag = false
                )
            )
            if (marketAtomCreateRequest.projectCode.isBlank()) {
                return@transaction
            }
            // 添加插件与项目关联关系，type为0代表新增插件时关联的初始化项目
            storeProjectRelDao.addStoreProjectRel(
                dslContext = context,
                userId = userId,
                storeCode = atomCode,
                projectCode = marketAtomCreateRequest.projectCode,
                type = StoreProjectTypeEnum.INIT.type.toByte(),
                storeType = StoreTypeEnum.ATOM.type.toByte()
            )
            storeProjectRelDao.addStoreProjectRel(
                dslContext = context,
                userId = userId,
                storeCode = atomCode,
                projectCode = marketAtomCreateRequest.projectCode,
                type = StoreProjectTypeEnum.TEST.type.toByte(),
                storeType = StoreTypeEnum.ATOM.type.toByte()
            )
            marketAtomEnvInfoDao.addMarketAtomEnvInfo(context, id, listOf(atomEnvRequest))
        }
        handleAtomExtend(marketAtomCreateRequest, userId, atomCode)
        return Result(id)
    }

    abstract fun handleAtomPackage(
        marketAtomCreateRequest: MarketAtomCreateRequest,
        userId: String,
        atomCode: String
    ): Result<Map<String, String>?>

    abstract fun handleAtomExtend(
        marketAtomCreateRequest: MarketAtomCreateRequest,
        userId: String,
        atomCode: String
    )

    fun getAtomPackageSourceType(repositoryHashId: String?): PackageSourceTypeEnum {
        return if (repositoryHashId.isNullOrBlank()) {
            PackageSourceTypeEnum.UPLOAD
        } else {
            PackageSourceTypeEnum.REPO
        }
    }

    @Suppress("UNCHECKED_CAST")
    @BkTimed(extraTags = ["publish", "updateMarketAtom"], value = "store_publish_pipeline_atom")
    override fun updateMarketAtom(
        userId: String,
        projectCode: String,
        marketAtomUpdateRequest: MarketAtomUpdateRequest,
        tenantId: String?
    ): Result<String> {
        logger.info("updateMarketAtom userId is :$userId,marketAtomUpdateRequest is :$marketAtomUpdateRequest")
        val atomCode = marketAtomUpdateRequest.atomCode
        val version = marketAtomUpdateRequest.version
        // 判断插件是不是首次创建版本
        val atomCount = atomDao.countByCode(dslContext, atomCode, tenantId)
        if (atomCount < 1) {
            return I18nUtil.generateResponseDataObject(
                messageCode = CommonMessageCode.PARAMETER_IS_INVALID,
                params = arrayOf(atomCode),
                language = I18nUtil.getLanguage(userId)
            )
        }
        val atomRecord = atomDao.getMaxVersionAtomByCode(
            dslContext = dslContext,
            atomCode = atomCode,
            tenantId = tenantId
        ) ?: return I18nUtil.generateResponseDataObject(
            messageCode = CommonMessageCode.PARAMETER_IS_INVALID,
            params = arrayOf(atomCode),
            language = I18nUtil.getLanguage(userId)
        )
        val atomPackageSourceType = getAtomPackageSourceType(atomRecord.repositoryHashId)
        logger.info("updateMarketAtom atomPackageSourceType is :$atomPackageSourceType")
        val releaseType = marketAtomUpdateRequest.releaseType
        // 历史大版本下的小版本更新发布类型支持用户自定义分支，其他发布类型只支持master分支发布
        val branch = if (marketAtomUpdateRequest.branch.isNullOrBlank() ||
            releaseType != ReleaseTypeEnum.HIS_VERSION_UPGRADE
        ) {
            marketAtomUpdateRequest.branch = MASTER
            MASTER
        } else {
            marketAtomUpdateRequest.branch
        }
        val getAtomConfResult = getAtomConfig(
            projectCode = projectCode,
            atomCode = atomCode,
            atomVersion = version,
            userId = userId,
            repositoryHashId = atomRecord.repositoryHashId,
            branch = branch
        )
        if (getAtomConfResult.errorCode != "0") {
            return I18nUtil.generateResponseDataObject(
                messageCode = getAtomConfResult.errorCode,
                params = getAtomConfResult.errorParams,
                language = I18nUtil.getLanguage(userId)
            )
        }
        val taskJsonMap = getAtomConfResult.taskDataMap
        val executionInfoMap = taskJsonMap[KEY_EXECUTION] as Map<String, Any>
        val atomLanguage = executionInfoMap[KEY_LANGUAGE].toString()
        // 把传入的请求报文参数做国际化
        val jsonMap = JsonUtil.toMutableMap(marketAtomUpdateRequest)
        val versionContentFieldName = MarketAtomUpdateRequest::versionContent.name
        jsonMap["$KEY_VERSION_INFO.$versionContentFieldName"] = marketAtomUpdateRequest.versionContent
        val defaultLocaleLanguage = taskJsonMap[KEY_DEFAULT_LOCALE_LANGUAGE]?.toString()
        jsonMap[KEY_DEFAULT_LOCALE_LANGUAGE] = defaultLocaleLanguage ?: DEFAULT_LOCALE_LANGUAGE
        val i18nDir = StoreUtils.getStoreI18nDir(atomLanguage, atomPackageSourceType)
        val updateRequestDataMap = storeI18nMessageService.parseJsonMapI18nInfo(
            userId = userId,
            jsonMap = jsonMap,
            storeI18nConfig = StoreI18nConfig(
                projectCode = projectCode,
                storeCode = atomCode,
                fileDir = "$atomCode/$version",
                i18nDir = i18nDir,
                propertiesKeyPrefix = KEY_RELEASE_INFO,
                dbKeyPrefix = StoreUtils.getStoreFieldKeyPrefix(StoreTypeEnum.ATOM, atomCode, version),
                repositoryHashId = atomRecord.repositoryHashId,
                branch = branch
            ),
            version = version
        ).toMutableMap()
        updateRequestDataMap[versionContentFieldName] =
            updateRequestDataMap["$KEY_VERSION_INFO.$versionContentFieldName"].toString()
        val convertUpdateRequest = JsonUtil.mapTo(updateRequestDataMap, MarketAtomUpdateRequest::class.java)
        // 判断更新的插件名称是否重复
        if (validateAtomNameIsExist(
                atomCode = atomCode,
                atomName = convertUpdateRequest.name,
                tenantId = tenantId
            )
        ) return I18nUtil.generateResponseDataObject(
            CommonMessageCode.PARAMETER_IS_EXIST,
            arrayOf(convertUpdateRequest.name)
        )
        // 校验前端传的版本号是否正确
        val osList = convertUpdateRequest.os
        val serviceScopeConfigs = marketAtomUpdateRequest.toServiceScopeConfigs()
        val effectiveOsList = if (osList.isEmpty() && serviceScopeConfigs.isNotEmpty()) {
            val allOs = linkedSetOf<String>()
            for (config in serviceScopeConfigs) {
                config.getEffectiveOsMap().values.forEach { allOs.addAll(it) }
                for (jobType in config.getEffectiveJobTypes()) {
                    if (jobType.isBuildEnv() && jobType.name !in config.getEffectiveOsMap()) {
                        jobType.getDefaultOs()?.let { allOs.addAll(it) }
                    }
                }
            }
            ArrayList(allOs.toList())
        } else {
            osList
        }
        val newestAtomRecord = atomDao.getNewestAtomByCode(
            dslContext = dslContext,
            atomCode = atomCode,
            tenantId = tenantId
        ) ?: return I18nUtil.generateResponseDataObject(
            messageCode = CommonMessageCode.PARAMETER_IS_INVALID,
            params = arrayOf(atomCode),
            language = I18nUtil.getLanguage(userId)
        )
        val validateAtomVersionResult =
            marketAtomCommonService.validateAtomVersion(
                atomRecord = if (releaseType == ReleaseTypeEnum.CANCEL_RE_RELEASE) newestAtomRecord else atomRecord,
                releaseType = releaseType,
                osList = effectiveOsList,
                version = version,
                serviceScopeConfigs = serviceScopeConfigs
            )
        logger.info("validateAtomVersionResult is :$validateAtomVersionResult")
        if (validateAtomVersionResult.isNotOk()) {
            return Result(status = validateAtomVersionResult.status, message = validateAtomVersionResult.message ?: "")
        }
        val atomId = if (atomPackageSourceType == PackageSourceTypeEnum.UPLOAD) {
            redisOperation.get("$ATOM_UPLOAD_ID_KEY_PREFIX:$atomCode:$version")
                ?: throw ErrorCodeException(errorCode = USER_UPLOAD_PACKAGE_INVALID)
        } else {
            UUIDUtil.generate()
        }
        val newVersionFlag = !(releaseType == ReleaseTypeEnum.NEW || releaseType == ReleaseTypeEnum.CANCEL_RE_RELEASE)
        return updateAtomVersionInfo(
            userId = userId,
            projectCode = projectCode,
            newVersionFlag = newVersionFlag,
            updateAtomPackageInfo = UpdateAtomPackageInfo(
                atomId = if (newVersionFlag) atomId else newestAtomRecord.id,
                i18nDir = i18nDir,
                packagePath = executionInfoMap[KEY_PACKAGE_PATH] as? String,
                atomPackageSourceType = atomPackageSourceType
            ),
            convertUpdateRequest = convertUpdateRequest,
            getAtomConfResult = getAtomConfResult,
            tenantId = tenantId
        )
    }

    /**
     * 校验升级插件参数
     */
    abstract fun validateUpdateMarketAtomReq(
        userId: String,
        marketAtomUpdateRequest: MarketAtomUpdateRequest,
        repositoryHashId: String?
    ): Result<Boolean>

    /**
     * 异步处理上架插件信息
     */
    abstract fun asyncHandleUpdateAtom(
        context: DSLContext,
        atomId: String,
        userId: String,
        branch: String? = null,
        validOsNameFlag: Boolean? = null,
        validOsArchFlag: Boolean? = null
    )

    open fun asyncHandleUpdateAtom(
        context: DSLContext,
        atomId: String,
        userId: String,
        branch: String? = null,
        validOsNameFlag: Boolean? = null,
        validOsArchFlag: Boolean? = null,
        tenantId: String?
    ) {
        asyncHandleUpdateAtom(
            context = context,
            atomId = atomId,
            userId = userId,
            branch = branch,
            validOsNameFlag = validOsNameFlag,
            validOsArchFlag = validOsArchFlag
        )
    }

    protected fun updateMarketAtom(
        context: DSLContext,
        userId: String,
        atomId: String,
        atomStatus: AtomStatusEnum,
        classType: String,
        props: String,
        releaseType: Byte,
        marketAtomUpdateRequest: MarketAtomUpdateRequest,
        atomEnvRequests: List<AtomEnvRequest>,
        repositoryHashId: String?,
        tenantId: String?,
        packageSize: String?
    ) {
        marketAtomDao.updateMarketAtom(
            dslContext = context,
            userId = userId,
            id = atomId,
            atomStatus = atomStatus,
            classType = classType,
            props = props,
            marketAtomUpdateRequest = marketAtomUpdateRequest,
            tenantId = tenantId
        )
        val atomPackageSourceType = getAtomPackageSourceType(repositoryHashId)
        if (atomPackageSourceType != PackageSourceTypeEnum.UPLOAD) {
            marketAtomEnvInfoDao.deleteAtomEnvInfoById(context, atomId)
            marketAtomEnvInfoDao.addMarketAtomEnvInfo(context, atomId, atomEnvRequests)
        }
        addAtomVersionLogWithPkgSize(
            context = context,
            userId = userId,
            atomId = atomId,
            releaseType = releaseType,
            request = marketAtomUpdateRequest,
            packageSize = packageSize
        )
        // 通过websocket推送状态变更消息
        storeWebsocketService.sendWebsocketMessage(userId, atomId)
    }

    override fun syncAtomErrorCodeConfig(
        atomCode: String,
        atomVersion: String,
        userId: String,
        repositoryHashId: String?,
        branch: String?
    ) {
        val projectCode = storeProjectRelDao.getInitProjectCodeByStoreCode(
            dslContext = dslContext,
            storeCode = atomCode,
            storeType = StoreTypeEnum.ATOM.type.toByte()
        ) ?: ""
        try {
            // 获取插件error.json文件内容
            val errorJsonStr = getFileStr(
                projectCode = projectCode,
                atomCode = atomCode,
                atomVersion = atomVersion,
                fileName = ERROR_JSON_NAME,
                repositoryHashId = repositoryHashId,
                branch = if (branch.isNullOrBlank()) MASTER else branch
            )
            if (!errorJsonStr.isNullOrBlank() && JsonSchemaUtil.validateJson(errorJsonStr)) {
                val errorCodes = JsonUtil.to(errorJsonStr, object : TypeReference<Set<Int>>() {})
                if (errorCodes.isEmpty()) {
                    return
                }
                // 校验code码是否符合插件自定义错误码规范
                errorCodes.forEach { errorCode ->
                    val errorCodeStr = errorCode.toString()
                    if (errorCodeStr.length != defaultAtomErrorCodeLength ||
                        (!errorCodeStr.startsWith(defaultAtomErrorCodePrefix))
                    ) {
                        throw ErrorCodeException(errorCode = USER_REPOSITORY_ERROR_JSON_FIELD_IS_INVALID)
                    }
                }
                val atomLanguage =
                    marketAtomEnvInfoDao.getAtomLanguage(dslContext, atomCode, atomVersion) ?: throw ErrorCodeException(
                        errorCode = CommonMessageCode.ERROR_CLIENT_REST_ERROR
                    )
                storeI18nMessageService.parseErrorCodeI18nInfo(
                    userId = userId,
                    errorCodes = errorCodes,
                    version = atomVersion,
                    storeI18nConfig = StoreI18nConfig(
                        projectCode = projectCode,
                        storeCode = atomCode,
                        fileDir = "$atomCode/$atomVersion",
                        i18nDir = StoreUtils.getStoreI18nDir(atomLanguage, getAtomPackageSourceType(repositoryHashId)),
                        dbKeyPrefix = "${StoreTypeEnum.ATOM.name}.$atomCode.$atomVersion",
                        repositoryHashId = repositoryHashId,
                        branch = branch
                    )
                )
                val storeErrorCodeInfo = StoreErrorCodeInfo(
                    storeCode = atomCode,
                    storeType = StoreTypeEnum.ATOM,
                    errorCodes = errorCodes
                )
                storeErrorCodeInfoDao.batchUpdateErrorCodeInfo(dslContext, userId, storeErrorCodeInfo)
            }
        } catch (ignored: Exception) {
            logger.warn("syncAtomErrorCodeConfig fail $atomCode|error=${ignored.message}", ignored)
        }
    }

    @Suppress("UNCHECKED_CAST")
    protected fun getAtomQualityConfig(
        projectCode: String,
        atomCode: String,
        atomName: String,
        atomVersion: String,
        userId: String,
        i18nDir: String,
        repositoryHashId: String? = null,
        branch: String? = null
    ): GetAtomQualityConfigResult {
        try {
            val qualityJsonStr = getFileStr(
                projectCode = projectCode,
                atomCode = atomCode,
                atomVersion = atomVersion,
                fileName = QUALITY_JSON_NAME,
                repositoryHashId = repositoryHashId,
                branch = branch
            )
            return if (!qualityJsonStr.isNullOrBlank() && JsonSchemaUtil.validateJson(qualityJsonStr)) {
                val qualityDataMap = storeI18nMessageService.parseJsonMapI18nInfo(
                    userId = userId,
                    jsonMap = JsonUtil.toMutableMap(qualityJsonStr),
                    storeI18nConfig = StoreI18nConfig(
                        projectCode = projectCode,
                        storeCode = atomCode,
                        fileDir = "$atomCode/$atomVersion",
                        i18nDir = i18nDir,
                        dbKeyPrefix = StoreUtils.getStoreFieldKeyPrefix(StoreTypeEnum.ATOM, atomCode, atomVersion),
                        repositoryHashId = repositoryHashId,
                        branch = branch
                    ),
                    version = atomVersion
                )
                val indicators = qualityDataMap["indicators"] as Map<String, Any>
                val stageCode = (qualityDataMap["stage"] as String).lowercase(Locale.getDefault())
                if (stageCode !in listOf(DEVELOP, TEST, DEPLOY, SECURITY)) {
                    throw ErrorCodeException(
                        errorCode = CommonMessageCode.PARAMETER_IS_INVALID,
                        params = arrayOf(stageCode)
                    )
                }

                // 分支测试版本使用带版本号的标签，正式版本使用不带版本号的标签
                val tagVersion = if (atomVersion.startsWith("$TEST-$branch-")) atomVersion else null

                // 先注册基础数据
                val metadataResultMap = registerMetadata(
                    userId = userId,
                    atomCode = atomCode,
                    atomName = atomName,
                    indicators = indicators,
                    version = tagVersion
                )

                // 再注册指标
                registerIndicator(
                    userId = userId,
                    projectId = projectCode,
                    atomCode = atomCode,
                    atomName = atomName,
                    atomVersion = atomVersion,
                    tagVersion = tagVersion,
                    stage = stageCode,
                    metadataResultMap = metadataResultMap,
                    indicators = indicators
                )

                // 最后注册控制点
                registerControlPoint(
                    userId = userId,
                    atomCode = atomCode,
                    atomName = atomName,
                    atomVersion = atomVersion,
                    tagVersion = tagVersion,
                    stage = stageCode,
                    projectId = projectCode
                )

                GetAtomQualityConfigResult("0", arrayOf(""))
            } else {
                val extra = if (atomVersion.startsWith("$TEST-$branch-")) {
                    "$IN_READY_TEST($atomVersion)"
                } else {
                    IN_READY_TEST
                }
                try {
                    client.get(ServiceQualityIndicatorMarketResource::class)
                        .deleteTestIndicator(atomCode, extra)
                    client.get(ServiceQualityMetadataMarketResource::class).deleteTestMetadata(atomCode, extra)
                    client.get(ServiceQualityControlPointMarketResource::class).deleteTestControlPoint(atomCode, extra)
                } catch (ignored: Throwable) {
                    logger.warn("clear atom:$atomCode test quality data fail", ignored)
                }

                GetAtomQualityConfigResult(
                    StoreMessageCode.USER_REPOSITORY_PULL_QUALITY_JSON_FILE_FAIL,
                    arrayOf(branch ?: MASTER, QUALITY_JSON_NAME)
                )
            }
        } catch (ignored: Throwable) {
            logger.error("BKSystemErrorMonitor|getQualityJsonContent|$atomCode|error=${ignored.message}", ignored)
            return GetAtomQualityConfigResult(
                StoreMessageCode.USER_ATOM_QUALITY_CONF_INVALID,
                arrayOf(QUALITY_JSON_NAME)
            )
        }
    }

    /**
     * 获取文件信息
     */
    abstract fun getFileStr(
        projectCode: String,
        atomCode: String,
        atomVersion: String,
        fileName: String,
        repositoryHashId: String? = null,
        branch: String? = null
    ): String?

    private fun registerControlPoint(
        userId: String,
        atomCode: String,
        atomName: String,
        atomVersion: String,
        tagVersion: String?,
        stage: String,
        projectId: String
    ) {
        client.get(ServiceQualityControlPointMarketResource::class).setTestControlPoint(
            userId = userId,
            tag = tagVersion?.let { "$IN_READY_TEST($tagVersion)" } ?: IN_READY_TEST,
            controlPoint = QualityControlPoint(
                hashId = "",
                type = atomCode,
                name = atomName,
                stage = stage,
                availablePos = listOf(
                    ControlPointPosition.create(BEFORE_POSITION),
                    ControlPointPosition.create(AFTER_POSITION)
                ),
                defaultPos = ControlPointPosition.create(BEFORE_POSITION),
                enable = true,
                atomVersion = atomVersion,
                testProject = projectId
            )
        )
    }

    @Suppress("UNCHECKED_CAST")
    private fun registerIndicator(
        userId: String,
        projectId: String,
        atomCode: String,
        atomName: String,
        atomVersion: String,
        tagVersion: String?,
        stage: String,
        metadataResultMap: Map<String, Long>,
        indicators: Map<String, Any>
    ) {
        val tag = tagVersion?.let { "$IN_READY_TEST($tagVersion)" } ?: IN_READY_TEST
        val indicatorsList = indicators.map {
            val map = it.value as Map<String, Any>
            val type = map["type"] as String?
            val valueType = map["valueType"] as String?
            IndicatorUpdate(
                elementType = atomCode,
                elementName = atomName,
                elementDetail = if (type.isNullOrBlank()) atomCode else type,
                elementVersion = atomVersion,
                enName = it.key,
                cnName = map["label"] as String,
                metadataIds = metadataResultMap[it.key]?.toString(),
                defaultOperation = map["defaultOp"] as String,
                operationAvailable = map["availableOp"] as String,
                threshold = map["threshold"] as String,
                thresholdType = if (valueType.isNullOrBlank()) "INT" else valueType,
                desc = map["desc"] as String?,
                readOnly = map["readOnly"] as Boolean? ?: false,
                stage = stage,
                range = projectId,
                tag = tag,
                enable = true,
                type = IndicatorType.MARKET,
                logPrompt = map["logPrompt"] as? String ?: ""
            )
        }
        client.get(ServiceQualityIndicatorMarketResource::class).setTestIndicator(
            userId = userId,
            atomCode = atomCode,
            tag = tag,
            indicatorUpdateList = indicatorsList
        )
    }

    @Suppress("UNCHECKED_CAST")
    private fun registerMetadata(
        userId: String,
        atomCode: String,
        atomName: String,
        indicators: Map<String, Any>,
        version: String?
    ): Map<String, Long> {
        val extra = version?.let { "$IN_READY_TEST($version)" } ?: IN_READY_TEST // 标注是正在测试中的
        val metadataList = indicators.map {
            val map = it.value as Map<String, Any>
            val type = map["type"] as String?
            QualityMetaData(
                id = -1L,
                dataId = it.key,
                dataName = map["label"] as String,
                elementType = atomCode,
                elementName = atomName,
                elementDetail = if (type.isNullOrBlank()) atomCode else type,
                valueType = map["valueType"] as String? ?: "INT",
                desc = map["desc"] as String? ?: "",
                extra = extra
            )
        }
        return client.get(ServiceQualityMetadataMarketResource::class).setTestMetadata(
            userId = userId,
            atomCode = atomCode,
            extra = extra,
            metadataList = metadataList
        ).data ?: mapOf()
    }

    @Suppress("UNCHECKED_CAST")
    protected fun getAtomConfig(
        projectCode: String,
        atomCode: String,
        atomVersion: String,
        userId: String,
        repositoryHashId: String? = null,
        branch: String? = null
    ): GetAtomConfigResult {
        // 拉取task.json配置文件校验其合法性
        val taskJsonStr: String?
        try {
            taskJsonStr = getFileStr(
                projectCode = projectCode,
                atomCode = atomCode,
                atomVersion = atomVersion,
                fileName = TASK_JSON_NAME,
                repositoryHashId = repositoryHashId,
                branch = branch
            )
        } catch (exception: RemoteServiceException) {
            logger.error("BKSystemErrorMonitor|getTaskJsonContent|$atomCode|error=${exception.message}", exception)
            throw ErrorCodeException(
                errorCode = StoreMessageCode.USER_PULL_FILE_FAIL,
                params = arrayOf(TASK_JSON_NAME, exception.message ?: "")
            )
        } catch (ignored: Throwable) {
            logger.error("BKSystemErrorMonitor|getTaskJsonContent|$atomCode|error=${ignored.message}", ignored)
            throw ErrorCodeException(
                errorCode = StoreMessageCode.USER_ATOM_CONF_INVALID,
                params = arrayOf(TASK_JSON_NAME, "${ignored.message}")
            )
        }
        if (null == taskJsonStr) {
            throw ErrorCodeException(
                errorCode = StoreMessageCode.USER_REPOSITORY_PULL_TASK_JSON_FILE_FAIL,
                params = arrayOf(branch ?: MASTER, TASK_JSON_NAME)
            )
        }

        // 校验task.json配置文件格式合法性
        try {
            JsonSchemaUtil.jsonNodeFromString(taskJsonStr)
        } catch (ignored: Exception) {
            throw ErrorCodeException(
                errorCode = StoreMessageCode.USER_ATOM_CONF_INVALID,
                params = arrayOf(
                    TASK_JSON_NAME, ignored.message ?: ("Maybe missing parentheses commas," +
                            " quotation marks, or containing illegal characters.")
                )
            )
        }

        return marketAtomCommonService.parseBaseTaskJson(
            taskJsonStr = taskJsonStr,
            projectCode = projectCode,
            atomCode = atomCode,
            version = atomVersion,
            userId = userId
        )
    }

    private fun validateAtomNameIsExist(
        atomCode: String,
        atomName: String,
        tenantId: String?
    ): Boolean {
        var flag = false
        val count = atomDao.countByName(dslContext = dslContext, name = atomName, tenantId = tenantId)
        if (count > 0) {
            // 判断插件名称是否重复（插件升级允许名称一样）
            flag = atomDao.countByName(
                dslContext = dslContext,
                name = atomName,
                atomCode = atomCode,
                tenantId = tenantId
            ) < count
        }
        return flag
    }

    private fun upgradeMarketAtom(
        marketAtomUpdateRequest: MarketAtomUpdateRequest,
        context: DSLContext,
        userId: String,
        atomId: String,
        atomStatus: AtomStatusEnum,
        classType: String,
        props: String,
        atomEnvRequests: List<AtomEnvRequest>,
        atomRecord: TAtomRecord,
        tenantId: String?,
        packageSize: String?
    ) {
        marketAtomDao.upgradeMarketAtom(
            dslContext = context,
            userId = userId,
            id = atomId,
            atomStatus = atomStatus,
            classType = classType,
            props = props,
            atomRecord = atomRecord,
            atomRequest = marketAtomUpdateRequest,
            tenantId = tenantId
        )
        val atomPackageSourceType = getAtomPackageSourceType(atomRecord.repositoryHashId)
        if (atomPackageSourceType != PackageSourceTypeEnum.UPLOAD) {
            marketAtomEnvInfoDao.addMarketAtomEnvInfo(context, atomId, atomEnvRequests)
        }
        addAtomVersionLogWithPkgSize(
            context = context,
            userId = userId,
            atomId = atomId,
            releaseType = marketAtomUpdateRequest.releaseType.releaseType.toByte(),
            request = marketAtomUpdateRequest,
            packageSize = packageSize
        )
        // 通过websocket推送状态变更消息
        storeWebsocketService.sendWebsocketMessage(userId, atomId)
    }

    /**
     * 写入版本日志并附带包大小信息。
     */
    private fun addAtomVersionLogWithPkgSize(
        context: DSLContext,
        userId: String,
        atomId: String,
        releaseType: Byte,
        request: MarketAtomUpdateRequest,
        packageSize: String?
    ) {
        marketAtomVersionLogDao.addMarketAtomVersion(
            dslContext = context,
            userId = userId,
            atomId = atomId,
            releaseType = releaseType,
            versionContent = request.versionContent,
            packageSize = packageSize
        )
    }

    /**
     * 根据 atomEnvRequests 中的 pkgRepoPath 调用 BkRepo 实时获取包大小，序列化为 JSON。
     * 任意一项查询失败不阻断主流程，仅记录日志。
     */
    private fun fetchAtomPackageSizeJson(atomEnvRequests: List<AtomEnvRequest>): String? {
        if (atomEnvRequests.isEmpty()) return null
        val storePackageInfos = atomEnvRequests.mapNotNull { envRequest ->
            val pkgPath = envRequest.pkgRepoPath
            if (pkgPath.isBlank()) {
                return@mapNotNull null
            }
            val size = try {
                client.get(ServiceArchiveComponentPkgResource::class)
                    .getFileSize(StoreTypeEnum.ATOM, pkgPath).data
            } catch (ignored: Throwable) {
                logger.warn("fetchAtomPackageSizeJson|getFileSize error, pkgPath=$pkgPath", ignored)
                null
            }
            if (size == null) {
                logger.warn("fetchAtomPackageSizeJson|size is null, pkgPath=$pkgPath")
                return@mapNotNull null
            }
            StorePackageInfoReq(
                storeType = StoreTypeEnum.ATOM,
                osName = envRequest.osName,
                arch = envRequest.osArch,
                size = size
            )
        }
        return if (storePackageInfos.isEmpty()) null else JsonUtil.toJson(storePackageInfos)
    }

    /**
     * 获取插件版本发布进度
     */
    override fun getProcessInfo(userId: String, atomId: String, tenantId: String?): Result<StoreProcessInfo> {
        logger.info("getProcessInfo userId is $userId,atomId is $atomId")
        val record = marketAtomDao.getAtomRecordById(dslContext, atomId, tenantId)
        return if (null == record) {
            I18nUtil.generateResponseDataObject(
                messageCode = CommonMessageCode.PARAMETER_IS_INVALID,
                params = arrayOf(atomId),
                language = I18nUtil.getLanguage(userId)
            )
        } else {
            val atomCode = record.atomCode
            // 判断用户是否有查询权限
            val queryFlag = storeMemberDao.isStoreMember(
                dslContext = dslContext,
                userId = userId,
                storeCode = atomCode,
                storeType = StoreTypeEnum.ATOM.type.toByte()
            )
            if (!queryFlag) {
                throw ErrorCodeException(
                    errorCode = GET_INFO_NO_PERMISSION,
                    params = arrayOf(atomCode)
                )
            }
            val status = record.atomStatus.toInt()
            // 分支测试版本仅展示到测试环节，不展示测试之后的发布流程
            val branchTestFlag = record.branchTestFlag ?: false
            // 查看当前版本之前的版本是否有已发布的，如果有已发布的版本则只是普通的升级操作而不需要审核（分支测试版本无需该标记）
            val isNormalUpgrade = if (branchTestFlag) {
                false
            } else {
                marketAtomCommonService.getNormalUpgradeFlag(atomCode, status, tenantId)
            }
            val processInfo = handleProcessInfo(
                userId = userId,
                atomId = atomId,
                isNormalUpgrade = isNormalUpgrade,
                status = status,
                branchTestFlag = branchTestFlag
            )
            val storeProcessInfo = storeCommonService.generateStoreProcessInfo(
                userId = userId,
                storeId = atomId,
                storeCode = atomCode,
                storeType = StoreTypeEnum.ATOM,
                creator = record.creator,
                processInfo = processInfo
            )
            Result(storeProcessInfo)
        }
    }

    override fun checkCanAddMainVersion(userId: String, atomCode: String): Result<Boolean> {
        // 判断用户是否有查询权限
        if (!storeMemberDao.isStoreMember(
                dslContext = dslContext,
                userId = userId,
                storeCode = atomCode,
                storeType = StoreTypeEnum.ATOM.type.toByte()
            )
        ) {
            throw ErrorCodeException(
                errorCode = GET_INFO_NO_PERMISSION,
                params = arrayOf(atomCode)
            )
        }
        // 存在发布中的正式版本时不可新增（含仅有一个处于发布流程中的1.0.0版本的情况）
        if (marketAtomDao.countPublishingAtomByCode(dslContext, atomCode) > 0) {
            return Result(false)
        }
        return Result(true)
    }

    abstract fun handleProcessInfo(
        userId: String,
        atomId: String,
        isNormalUpgrade: Boolean,
        status: Int,
        branchTestFlag: Boolean
    ): List<ReleaseProcessItem>

    /**
     * 取消发布
     */
    override fun cancelRelease(userId: String, atomId: String, tenantId: String?): Result<Boolean> {
        logger.info("cancelRelease, userId=$userId, atomId=$atomId")
        val record = marketAtomDao.getAtomRecordById(dslContext, atomId, tenantId) ?: return Result(true)
        val atomCode = record.atomCode
        val status = AtomStatusEnum.GROUNDING_SUSPENSION.status.toByte()
        if (!doCancelReleaseLocked(userId, atomId, atomCode, status, tenantId)) return Result(true)
        // 更新插件当前大版本内是否有测试版本标识
        storeRunInfoCacheManager.setAtomVersionTestFlag(
            atomCode = atomCode,
            latestVersion = VersionUtils.convertLatestVersion(record.version),
            values = "false"
        )
        doCancelReleaseBus(userId, atomId)
        // 通过websocket推送状态变更消息
        storeWebsocketService.sendWebsocketMessage(userId, atomId)
        // 删除质量红线相关数据
        client.get(ServiceQualityIndicatorMarketResource::class).deleteTestIndicator(atomCode, IN_READY_TEST)
        client.get(ServiceQualityMetadataMarketResource::class).deleteTestMetadata(atomCode, IN_READY_TEST)
        client.get(ServiceQualityControlPointMarketResource::class).deleteTestControlPoint(atomCode, IN_READY_TEST)
        return Result(true)
    }

    /**
     * 取消发布实际变更：权限与状态校验、状态变更与最新测试版本标记在同一事务内完成
     * @return 记录存在并完成变更为 true；记录不存在时为 false
     */
    private fun doCancelReleaseLocked(
        userId: String,
        atomId: String,
        atomCode: String,
        status: Byte,
        tenantId: String? = null
    ): Boolean {
        val latestRecord = marketAtomDao.getAtomRecordById(dslContext, atomId, tenantId) ?: return false
        // 分支测试版本不属于发布流程，取消发布属错误调用
        if (latestRecord.branchTestFlag == true) {
            throw ErrorCodeException(
                errorCode = STORE_ATOM_NOT_IN_RELEASE_PROCESS,
                params = arrayOf(latestRecord.version)
            )
        }
        // 权限与状态校验在锁内执行
        withLatestTestFlagLock(atomCode) {
            val (checkResult, code, params) = checkAtomVersionOptRight(
                userId = userId,
                atomId = atomId,
                status = status,
                tenantId = tenantId
            )
            if (!checkResult) {
                throw ErrorCodeException(
                    errorCode = code,
                    params = params
                )
            }
            storeFileService.cleanStoreVersionReferenceFile(atomCode, latestRecord.version)
            // 状态变更与最新测试版本标记转移在同一事务内完成
            dslContext.transaction { configuration ->
                val context = DSL.using(configuration)
                marketAtomDao.setAtomStatusById(
                    dslContext = context,
                    atomId = atomId,
                    atomStatus = status,
                    userId = userId,
                    msg = I18nUtil.getCodeLanMessage(UN_RELEASE)
                )
                transferAtomLatestTestFlag(
                    context = context,
                    userId = userId,
                    atomCode = atomCode,
                    atomId = atomId
                )
            }
        }
        return true
    }

    abstract fun doCancelReleaseBus(userId: String, atomId: String)

    abstract fun getPreValidatePassTestStatus(atomCode: String, atomId: String, atomStatus: Byte): Byte

    /**
     * 通过测试
     */
    @BkTimed(extraTags = ["publish", "passTest"], value = "store_publish_pipeline_atom")
    override fun passTest(userId: String, atomId: String, tenantId: String?): Result<Boolean> {
        logger.info("passTest, userId=$userId, atomId=$atomId")
        val atomRecord = marketAtomDao.getAtomRecordById(dslContext, atomId, tenantId)
            ?: return I18nUtil.generateResponseDataObject(
                messageCode = CommonMessageCode.PARAMETER_IS_INVALID,
                params = arrayOf(atomId),
                data = false,
                language = I18nUtil.getLanguage(userId)
            )
        val atomCode = atomRecord.atomCode
        // 分支测试版本不走发布流程，转测试结束
        if (atomRecord.branchTestFlag == true) {
            return endBranchVersionTestById(userId, atomId)
        }
        // 查看当前版本之前的版本是否有已发布的，如果有已发布的版本则只是普通的升级操作而不需要审核
        val isNormalUpgrade = marketAtomCommonService.getNormalUpgradeFlag(
            atomCode = atomCode,
            status = atomRecord.atomStatus.toInt(),
            tenantId = tenantId
        )
        logger.info("passTest isNormalUpgrade is:$isNormalUpgrade")
        val atomStatus = getPreValidatePassTestStatus(atomCode, atomId, atomRecord.atomStatus)
        val (checkResult, code, params) = checkAtomVersionOptRight(
            userId = userId,
            atomId = atomId,
            status = atomStatus,
            isNormalUpgrade = isNormalUpgrade,
            tenantId = tenantId
        )
        if (!checkResult) {
            throw ErrorCodeException(errorCode = code, params = params)
        }
        val version = atomRecord.version
        val releaseFlag = atomStatus == AtomStatusEnum.RELEASED.status.toByte()
        val atomReleaseRecord = marketAtomCommonService.getOrCreateAtomVersionLog(
            dslContext = dslContext,
            userId = userId,
            atomId = atomId,
            atomCode = atomCode
        ) ?: throw ErrorCodeException(errorCode = StoreMessageCode.STORE_ATOM_VERSION_LOG_MISSING)
        return handleAtomRelease(
            userId = userId,
            releaseFlag = releaseFlag,
            atomReleaseRequest = AtomReleaseRequest(
                atomId = atomId,
                atomCode = atomCode,
                version = version,
                atomStatus = atomStatus,
                releaseType = ReleaseTypeEnum.getReleaseTypeObj(atomReleaseRecord.releaseType.toInt())!!,
                repositoryHashId = atomRecord.repositoryHashId,
                branch = atomRecord.branch,
                atomName = atomRecord.name
            ),
            tenantId = tenantId
        )
    }

    @BkTimed(extraTags = ["publish", "handleAtomRelease"], value = "store_publish_pipeline_atom")
    override fun handleAtomRelease(
        userId: String,
        releaseFlag: Boolean,
        atomReleaseRequest: AtomReleaseRequest,
        tenantId: String?
    ): Result<Boolean> {
        val atomId = atomReleaseRequest.atomId
        val atomCode = atomReleaseRequest.atomCode
        val atomStatus = atomReleaseRequest.atomStatus
        val atomName = atomReleaseRequest.atomName
        if (releaseFlag) {
            storeFileService.cleanStoreVersionReferenceFile(atomCode, atomReleaseRequest.version)
            // 处理插件发布逻辑
            doAtomReleaseBus(userId, atomReleaseRequest)
            // 更新质量红线信息
            atomQualityService.updateQualityInApprove(atomCode, atomStatus)
            checkUpdateAtomLatestTestFlag(userId, atomCode, atomId)
            var becomeLatest = false
            dslContext.transaction { t ->
                val context = DSL.using(t)
                // 记录发布信息
                val pubTime = LocalDateTime.now()
                storeReleaseDao.addStoreReleaseInfo(
                    dslContext = context,
                    userId = userId,
                    storeReleaseCreateRequest = StoreReleaseCreateRequest(
                        storeCode = atomCode,
                        storeType = StoreTypeEnum.ATOM,
                        latestUpgrader = atomReleaseRequest.publisher ?: userId,
                        latestUpgradeTime = pubTime
                    )
                )
                val newestVersionFlag = atomDao.getLatestAtomByCode(context, atomCode, tenantId)?.let {
                    StoreUtils.isGreaterVersion(atomReleaseRequest.version, it.version)
                } ?: true
                val releaseType = atomReleaseRequest.releaseType
                val latestFlag = if (releaseType == ReleaseTypeEnum.HIS_VERSION_UPGRADE && !newestVersionFlag) {
                    // 历史大版本下的小版本更新不把latestFlag置为true（利用这种发布方式发布最新版本除外）
                    null
                } else {
                    // 清空旧版本LATEST_FLAG
                    marketAtomDao.cleanLatestFlag(context, atomCode, tenantId)
                    true
                }
                becomeLatest = latestFlag == true
                marketAtomDao.updateAtomInfoById(
                    dslContext = context,
                    userId = userId,
                    atomId = atomId,
                    updateAtomInfo = UpdateAtomInfo(
                        atomStatus = atomStatus,
                        latestFlag = latestFlag,
                        pubTime = pubTime
                    )
                )
                // 处理插件缓存
                marketAtomCommonService.handleAtomCache(
                    atomId = atomId,
                    atomCode = atomCode,
                    version = atomReleaseRequest.version,
                    releaseFlag = true
                )
                // 计算插件指标数据
                atomIndexTriggerCalService.upgradeTriggerCalculate(
                    userId = userId,
                    atomCode = atomCode,
                    version = atomReleaseRequest.version,
                    releaseType = releaseType
                )
                // 通过websocket推送状态变更消息
                storeWebsocketService.sendWebsocketMessage(userId, atomId)
            }
            if (becomeLatest) {
                storeComponentContractService.markStaleOnRelease(
                    storeType = StoreTypeEnum.ATOM,
                    storeCode = atomCode,
                    version = atomReleaseRequest.version
                )
            }
            // 发送版本发布邮件
            atomNotifyService.sendAtomReleaseAuditNotifyMessage(atomId, AuditTypeEnum.AUDIT_SUCCESS)
        } else {
            marketAtomDao.setAtomStatusById(
                dslContext = dslContext,
                atomId = atomId,
                atomStatus = atomStatus,
                userId = userId,
                msg = ""
            )
            // 通过websocket推送状态变更消息
            storeWebsocketService.sendWebsocketMessage(userId, atomId)
            // 研发商店插件上架进入审核阶段时通知管理员审批
            if (!atomName.isNullOrBlank() && !defaultAtomPublishReviewers.isNullOrBlank()) {
                sendPendingReview(
                    userId = userId,
                    atomName = atomName,
                    version = atomReleaseRequest.version,
                    atomId = atomId
                )
            }
        }
        return Result(true)
    }

    abstract fun doAtomReleaseBus(
        userId: String,
        atomReleaseRequest: AtomReleaseRequest
    )

    /**
     * 检查版本发布过程中的操作权限
     */
    abstract fun checkAtomVersionOptRight(
        userId: String,
        atomId: String,
        status: Byte,
        isNormalUpgrade: Boolean? = null
    ): Triple<Boolean, String, Array<String>?>

    open fun checkAtomVersionOptRight(
        userId: String,
        atomId: String,
        status: Byte,
        isNormalUpgrade: Boolean? = null,
        tenantId: String?
    ): Triple<Boolean, String, Array<String>?> {
        return checkAtomVersionOptRight(
            userId = userId,
            atomId = atomId,
            status = status,
            isNormalUpgrade = isNormalUpgrade
        )
    }

    /**
     * 处理用户提交的下架插件请求
     */
    override fun offlineAtom(
        userId: String,
        atomCode: String,
        atomOfflineReq: AtomOfflineReq,
        checkPermissionFlag: Boolean,
        tenantId: String?
    ): Result<Boolean> {
        // 判断用户是否有权限下线
        if (checkPermissionFlag && !storeMemberDao.isStoreAdmin(
                dslContext = dslContext,
                userId = userId,
                storeCode = atomCode,
                storeType = StoreTypeEnum.ATOM.type.toByte()
            )
        ) {
            throw ErrorCodeException(errorCode = NO_COMPONENT_ADMIN_PERMISSION)
        }
        val version = atomOfflineReq.version
        val reason = atomOfflineReq.reason
        if (!version.isNullOrEmpty()) {
            offlineAtomByVersion(
                atomCode = atomCode,
                version = version,
                userId = userId,
                reason = reason,
                tenantId = tenantId
            )
        } else {
            // 设置插件状态为下架
            dslContext.transaction { t ->
                val context = DSL.using(t)
                marketAtomDao.setAtomStatusByCode(
                    dslContext = context,
                    atomCode = atomCode,
                    atomOldStatus = AtomStatusEnum.RELEASED.status.toByte(),
                    atomNewStatus = AtomStatusEnum.UNDERCARRIAGED.status.toByte(),
                    userId = userId,
                    msg = reason,
                    latestFlag = false,
                    tenantId = tenantId
                )
                val newestUndercarriagedAtom =
                    marketAtomDao.getNewestUndercarriagedAtomsByCode(dslContext, atomCode, tenantId)
                if (null != newestUndercarriagedAtom) {
                    // 把发布时间最晚的下架版本latestFlag置为true
                    marketAtomDao.updateAtomInfoById(
                        dslContext = context,
                        atomId = newestUndercarriagedAtom.id,
                        userId = userId,
                        updateAtomInfo = UpdateAtomInfo(
                            latestFlag = true
                        )
                    )
                }
            }
        }
        // 通过websocket推送状态变更消息
        storeWebsocketService.sendWebsocketMessageByAtomCodeAndUserId(atomCode, userId, tenantId)
        // 通知使用方插件即将下架 -- todo

        return Result(true)
    }

    private fun offlineAtomByVersion(
        atomCode: String,
        version: String,
        userId: String,
        reason: String?,
        tenantId: String?
    ) {
        val atomRecord = atomDao.getPipelineAtom(dslContext, atomCode, version.trim())
            ?: throw ErrorCodeException(
                errorCode = CommonMessageCode.PARAMETER_IS_INVALID,
                params = arrayOf("$atomCode:$version")
            )
        if (AtomStatusEnum.RELEASED.status.toByte() != atomRecord.atomStatus) {
            throw ErrorCodeException(errorCode = CommonMessageCode.ERROR_CLIENT_REST_ERROR)
        }
        dslContext.transaction { t ->
            val context = DSL.using(t)
            handleOfflineAtomByVersion(
                context = context,
                atomCode = atomCode,
                atomId = atomRecord.id,
                userId = userId,
                reason = reason,
                tenantId = tenantId
            )
        }
    }

    private fun handleOfflineAtomByVersion(
        context: DSLContext,
        atomCode: String,
        atomId: String,
        userId: String,
        reason: String?,
        tenantId: String?
    ) {
        marketAtomDao.updateAtomInfoById(
            dslContext = context,
            userId = userId,
            atomId = atomId,
            updateAtomInfo = UpdateAtomInfo(
                atomStatus = AtomStatusEnum.UNDERCARRIAGED.status.toByte(),
                atomStatusMsg = reason,
                latestFlag = false
            )
        )
        storeRunInfoCacheManager.deleteAtomRunInfoCache(listOf(atomCode))
        // 获取插件已发布版本数量
        val releaseCount = marketAtomDao.countReleaseAtomByCode(
            dslContext = context,
            atomCode = atomCode,
            tenantId = tenantId
        )
        val tmpAtomId = if (releaseCount > 0) {
            // 获取已发布最大版本的插件记录
            val maxReleaseVersionRecord = marketAtomDao.getMaxVersionAtomByCode(
                dslContext = context,
                atomCode = atomCode,
                atomStatus = AtomStatusEnum.RELEASED,
                tenantId = tenantId
            )
            maxReleaseVersionRecord?.let {
                // 处理插件缓存(保证用户用到当前大版本中已发布的版本)
                marketAtomCommonService.handleAtomCache(
                    atomId = maxReleaseVersionRecord.id,
                    atomCode = atomCode,
                    version = maxReleaseVersionRecord.version,
                    releaseFlag = false
                )
            }
            maxReleaseVersionRecord?.id
        } else {
            // 获取已下架最大版本的插件记录
            val maxUndercarriagedVersionRecord = marketAtomDao.getMaxVersionAtomByCode(
                dslContext = context,
                atomCode = atomCode,
                atomStatus = AtomStatusEnum.UNDERCARRIAGED,
                tenantId = tenantId
            )
            maxUndercarriagedVersionRecord?.id
        }
        if (null != tmpAtomId) {
            marketAtomDao.cleanLatestFlag(context, atomCode, tenantId)
            marketAtomDao.updateAtomInfoById(
                dslContext = context,
                userId = userId,
                atomId = tmpAtomId,
                updateAtomInfo = UpdateAtomInfo(
                    latestFlag = true
                )
            )
        }
    }

    protected fun updateAtomVersionInfo(
        userId: String,
        projectCode: String,
        newVersionFlag: Boolean,
        updateAtomPackageInfo: UpdateAtomPackageInfo,
        convertUpdateRequest: MarketAtomUpdateRequest,
        getAtomConfResult: GetAtomConfigResult,
        tenantId: String? = null
    ): Result<String> {
        val preparedResult = prepareAtomVersionInfo(
            userId = userId,
            projectCode = projectCode,
            newVersionFlag = newVersionFlag,
            updateAtomPackageInfo = updateAtomPackageInfo,
            convertUpdateRequest = convertUpdateRequest,
            getAtomConfResult = getAtomConfResult,
            tenantId = tenantId
        )
        val prepared = preparedResult.data
            ?: return Result(preparedResult.status, preparedResult.message, null)
        commitAtomVersionInfo(prepared)
        return startAtomBuild(prepared)
    }

    /**
     * 版本信息提交所需的准备结果，由 [prepareAtomVersionInfo] 构造
     */
    protected data class PreparedAtomVersionInfo(
        val userId: String,
        val atomId: String,
        val newVersionFlag: Boolean,
        val atomRecord: TAtomRecord,
        val updateRequest: MarketAtomUpdateRequest,
        val atomEnvRequests: List<AtomEnvRequest>,
        val classType: String,
        val props: String,
        val atomStatus: AtomStatusEnum,
        val packageSize: String?,
        val qualityFlag: Boolean,
        val serviceScopeConfigs: List<ServiceScopeConfig>,
        val tenantId: String? = null
    )

    /**
     * 版本信息准备：解析多语言配置、校验发布参数、读取质量配置与包大小，返回提交所需数据
     */
    protected fun prepareAtomVersionInfo(
        userId: String,
        projectCode: String,
        newVersionFlag: Boolean,
        updateAtomPackageInfo: UpdateAtomPackageInfo,
        convertUpdateRequest: MarketAtomUpdateRequest,
        getAtomConfResult: GetAtomConfigResult,
        tenantId: String? = null
    ): Result<PreparedAtomVersionInfo> {
        val atomId = updateAtomPackageInfo.atomId
        val atomCode = convertUpdateRequest.atomCode
        val version = convertUpdateRequest.version
        val branch = convertUpdateRequest.branch
        val atomRecord = atomDao.getMaxVersionAtomByCode(
            dslContext = dslContext,
            atomCode = atomCode,
            tenantId = tenantId
        ) ?: return I18nUtil.generateResponseDataObject(
            messageCode = CommonMessageCode.PARAMETER_IS_INVALID,
            params = arrayOf(atomCode),
            language = I18nUtil.getLanguage(userId)
        )
        val releaseType = convertUpdateRequest.releaseType
        val taskDataMap = storeI18nMessageService.parseJsonMapI18nInfo(
            userId = userId,
            jsonMap = getAtomConfResult.taskDataMap.toMutableMap(),
            storeI18nConfig = StoreI18nConfig(
                projectCode = projectCode,
                storeCode = atomCode,
                fileDir = "$atomCode/$version",
                i18nDir = updateAtomPackageInfo.i18nDir,
                dbKeyPrefix = StoreUtils.getStoreFieldKeyPrefix(StoreTypeEnum.ATOM, atomCode, version),
                repositoryHashId = atomRecord.repositoryHashId,
                branch = branch
            ),
            version = version
        )
        if (!convertUpdateRequest.branchTestFlag) {
            // 校验插件发布类型
            marketAtomCommonService.validateReleaseType(
                atomId = atomRecord.id,
                atomCode = atomCode,
                version = version,
                releaseType = releaseType,
                taskDataMap = taskDataMap,
                fieldCheckConfirmFlag = convertUpdateRequest.fieldCheckConfirmFlag,
                tenantId = tenantId
            )
        }
        val validateResult = validateUpdateMarketAtomReq(userId, convertUpdateRequest, atomRecord.repositoryHashId)
        logger.info("validateUpdateMarketAtomReq validateResult is :$validateResult")
        if (validateResult.isNotOk()) {
            return Result(validateResult.status, validateResult.message, null)
        }

        // 解析quality.json
        val getAtomQualityResult = getAtomQualityConfig(
            projectCode = projectCode,
            atomCode = atomCode,
            atomName = convertUpdateRequest.name,
            atomVersion = version,
            userId = userId,
            i18nDir = updateAtomPackageInfo.i18nDir,
            repositoryHashId = atomRecord.repositoryHashId,
            branch = branch
        )
        logger.info("update market atom, getAtomQualityResult: $getAtomQualityResult")
        if (getAtomQualityResult.errorCode == StoreMessageCode.USER_REPOSITORY_PULL_QUALITY_JSON_FILE_FAIL) {
            logger.info("quality.json not found , skip...")
        } else if (getAtomQualityResult.errorCode != "0") {
            return I18nUtil.generateResponseDataObject(
                messageCode = getAtomQualityResult.errorCode,
                params = getAtomQualityResult.errorParams,
                language = I18nUtil.getLanguage(userId)
            )
        }

        val atomEnvRequests = getAtomConfResult.atomEnvRequests ?: return I18nUtil.generateResponseDataObject(
            messageCode = StoreMessageCode.USER_REPOSITORY_TASK_JSON_FIELD_IS_NULL,
            params = arrayOf(KEY_EXECUTION),
            language = I18nUtil.getLanguage(userId)
        )
        val packagePath = updateAtomPackageInfo.packagePath
        val atomPackageSourceType = updateAtomPackageInfo.atomPackageSourceType
        val serviceScopeConfigs = convertUpdateRequest.toServiceScopeConfigs()
        val classType = if (packagePath.isNullOrBlank() && atomPackageSourceType == PackageSourceTypeEnum.UPLOAD) {
            atomCode
        } else if (convertUpdateRequest.os.isNotEmpty()) {
            MarketBuildAtomElement.classType
        } else if (AtomOsMapUtil.hasAnyBuildEnvJobType(serviceScopeConfigs)) {
            MarketBuildAtomElement.classType
        } else {
            MarketBuildLessAtomElement.classType
        }
        val propsMap = mutableMapOf<String, Any?>()
        val inputDataMap = taskDataMap[KEY_INPUT] as? Map<String, Any>
        if (convertUpdateRequest.frontendType == FrontendTypeEnum.HISTORY) {
            inputDataMap?.let { propsMap.putAll(inputDataMap) }
        } else {
            propsMap[KEY_INPUT_GROUPS] = taskDataMap[KEY_INPUT_GROUPS]
            propsMap[KEY_INPUT] = inputDataMap
            propsMap[KEY_OUTPUT] = taskDataMap[KEY_OUTPUT]
            propsMap[KEY_CONFIG] = taskDataMap[KEY_CONFIG]
        }
        convertUpdateRequest.os.sort() // 给操作系统排序
        val atomStatus =
            if (atomPackageSourceType == PackageSourceTypeEnum.REPO) {
                AtomStatusEnum.COMMITTING
            } else AtomStatusEnum.TESTING
        // 调用 BkRepo 获取每个 OS/Arch 的包大小
        val packageSize = fetchAtomPackageSizeJson(atomEnvRequests)
        return Result(
            PreparedAtomVersionInfo(
                userId = userId,
                atomId = atomId,
                newVersionFlag = newVersionFlag,
                atomRecord = atomRecord,
                updateRequest = convertUpdateRequest,
                atomEnvRequests = atomEnvRequests,
                classType = classType,
                props = JsonUtil.toJson(propsMap, formatted = false),
                atomStatus = atomStatus,
                packageSize = packageSize,
                qualityFlag = getAtomQualityResult.errorCode == "0",
                serviceScopeConfigs = serviceScopeConfigs,
                tenantId = tenantId
            )
        )
    }

    /**
     * 版本信息提交：在单个事务内写入版本数据、测试版本缓存标记、标签关联与红线标识
     * 并发控制由调用方保证
     */
    protected fun commitAtomVersionInfo(prepared: PreparedAtomVersionInfo) {
        val atomId = prepared.atomId
        val atomCode = prepared.updateRequest.atomCode
        val version = prepared.updateRequest.version
        val userId = prepared.userId
        dslContext.transaction { t ->
            val context = DSL.using(t)
            if (!prepared.newVersionFlag) {
                updateMarketAtom(
                    context = context,
                    userId = userId,
                    atomId = atomId,
                    atomStatus = prepared.atomStatus,
                    classType = prepared.classType,
                    props = prepared.props,
                    releaseType = prepared.updateRequest.releaseType.releaseType.toByte(),
                    marketAtomUpdateRequest = prepared.updateRequest,
                    atomEnvRequests = prepared.atomEnvRequests,
                    repositoryHashId = prepared.atomRecord.repositoryHashId,
                    tenantId = prepared.tenantId,
                    packageSize = prepared.packageSize
                )
            } else {
                // 升级插件
                upgradeMarketAtom(
                    marketAtomUpdateRequest = prepared.updateRequest,
                    context = context,
                    userId = userId,
                    atomId = atomId,
                    atomStatus = prepared.atomStatus,
                    classType = prepared.classType,
                    props = prepared.props,
                    atomEnvRequests = prepared.atomEnvRequests,
                    atomRecord = prepared.atomRecord,
                    tenantId = prepared.tenantId,
                    packageSize = prepared.packageSize
                )
            }
            if (!prepared.updateRequest.branchTestFlag && prepared.atomStatus == AtomStatusEnum.TESTING) {
                // 插件大版本内有测试版本则写入缓存
                storeRunInfoCacheManager.setAtomVersionTestFlag(
                    atomCode = atomCode,
                    latestVersion = VersionUtils.convertLatestVersion(version),
                    values = "true"
                )
            }
            // 更新标签信息
            // 删除旧的关联关系
            atomLabelRelDao.deleteByAtomId(context, atomId)
            // 为每个服务范围创建标签关联
            prepared.serviceScopeConfigs.forEach { config ->
                val labelIdList = config.labelIdList?.filter { !it.isNullOrBlank() }
                if (!prepared.updateRequest.branchTestFlag && !labelIdList.isNullOrEmpty()) {
                    atomLabelRelDao.batchAdd(context, userId = userId, atomId = atomId, labelIdList = labelIdList)
                }
            }

            // 更新红线标识
            marketAtomFeatureDao.updateAtomFeature(
                dslContext = context,
                userId = userId,
                atomFeatureRequest = AtomFeatureRequest(atomCode = atomCode, qualityFlag = prepared.qualityFlag)
            )
        }

        // 上面事务更新了插件的 PROPS，所以插件参数定义变更后，失效参数联动配置缓存。
        AtomPropsCacheManager.invalidate(redisOperation, atomCode)
    }

    /**
     * 启动构建流水线；构建启动失败时把版本置为构建失败并抛出 STORE_ATOM_BUILD_START_FAIL，
     * 旧构建未结束时保持版本状态不变并原样抛出 USER_ATOM_VERSION_IS_NOT_FINISH
     * @throws ErrorCodeException 构建启动失败或旧构建未结束
     */
    protected fun startAtomBuild(prepared: PreparedAtomVersionInfo): Result<String> {
        val userId = prepared.userId
        val atomId = prepared.atomId
        val branch = prepared.updateRequest.branch
        try {
            asyncHandleUpdateAtom(
                context = dslContext,
                atomId = atomId,
                userId = userId,
                branch = branch,
                validOsNameFlag = marketAtomCommonService.getValidOsNameFlag(prepared.atomEnvRequests),
                validOsArchFlag = marketAtomCommonService.getValidOsArchFlag(prepared.atomEnvRequests),
                tenantId = prepared.tenantId
            )
        } catch (e: ErrorCodeException) {
            // 旧构建未结束属业务拒绝，版本状态保持原样
            if (e.errorCode == StoreMessageCode.USER_ATOM_VERSION_IS_NOT_FINISH) {
                throw e
            }
            markBuildFailAndRethrow(prepared, e)
        } catch (e: Throwable) {
            markBuildFailAndRethrow(prepared, e)
        }
        return Result(atomId)
    }

    /**
     * 记录构建启动失败日志，把版本置为构建失败、推送状态变更消息并抛出构建启动失败错误码
     */
    private fun markBuildFailAndRethrow(prepared: PreparedAtomVersionInfo, e: Throwable): Nothing {
        val userId = prepared.userId
        val atomId = prepared.atomId
        logger.error(
            "asyncHandleUpdateAtom failed after transaction commit" +
                "|atomId=$atomId|atomCode=${prepared.updateRequest.atomCode}" +
                "|userId=$userId|branch=${prepared.updateRequest.branch}",
            e
        )
        marketAtomDao.setAtomStatusById(
            dslContext = dslContext,
            atomId = atomId,
            atomStatus = AtomStatusEnum.BUILD_FAIL.status.toByte(),
            userId = userId,
            msg = AtomStatusEnum.BUILD_FAIL.getI18n(I18nUtil.getLanguage(userId))
        )
        // 通过websocket推送状态变更消息
        storeWebsocketService.sendWebsocketMessage(userId, atomId)
        throw ErrorCodeException(errorCode = StoreMessageCode.STORE_ATOM_BUILD_START_FAIL)
    }

    protected fun branchTestLockKey(atomCode: String, branch: String?): String =
        "$STORE_BRANCH_TEST_LOCK_KEY_PREFIX:$atomCode:$branch"

    fun checkUpdateAtomLatestTestFlag(userId: String, atomCode: String, atomId: String) {
        withLatestTestFlagLock(atomCode) {
            transferAtomLatestTestFlag(
                context = dslContext,
                userId = userId,
                atomCode = atomCode,
                atomId = atomId
            )
        }
    }

    /**
     * 在最新测试版本标记锁内执行变更
     */
    private fun withLatestTestFlagLock(atomCode: String, block: () -> Unit) {
        RedisLock(
            redisOperation,
            "$STORE_LATEST_TEST_FLAG_KEY_PREFIX:$atomCode",
            60L
        ).use { redisLock ->
            redisLock.lock()
            block()
        }
    }

    /**
     * 将插件的最新测试版本标记转移给继任测试版本，无继任版本则只清空标记
     */
    private fun transferAtomLatestTestFlag(
        context: DSLContext,
        userId: String,
        atomCode: String,
        atomId: String
    ) {
        if (marketAtomDao.isLatestTestVersion(context, atomId)) {
            marketAtomDao.resetAtomLatestTestFlagByCode(context, atomCode)
            val successorId = marketAtomDao.queryAtomLatestTestVersionId(context, atomCode, atomId)
            if (successorId != null) {
                marketAtomDao.setupAtomLatestTestFlagById(
                    dslContext = context,
                    atomId = successorId,
                    userId = userId,
                    latestFlag = true
                )
            } else {
                logger.info("no successor test version, reset latest test flag|atomCode=$atomCode")
            }
        }
    }

    override fun updateAtomLatestTestFlag(userId: String, atomCode: String, atomId: String) {
        dslContext.transaction { configuration ->
            val transactionContext = DSL.using(configuration)
            marketAtomDao.resetAtomLatestTestFlagByCode(
                dslContext = transactionContext,
                atomCode = atomCode
            )
            marketAtomDao.setupAtomLatestTestFlagById(
                dslContext = transactionContext,
                atomId = atomId,
                userId = userId,
                latestFlag = true
            )
        }
    }

    /**
     * 结束分支版本测试：校验权限与状态后，将测试中的分支测试版本置为测试结束
     */
    override fun endBranchVersionTestById(userId: String, atomId: String): Result<Boolean> {
        logger.info("endBranchVersionTestById, userId=$userId, atomId=$atomId")
        val atomRecord = marketAtomDao.getAtomRecordById(dslContext, atomId) ?: throw ErrorCodeException(
            errorCode = CommonMessageCode.PARAMETER_IS_INVALID,
            params = arrayOf(atomId)
        )
        val atomCode = atomRecord.atomCode
        // 判断用户是否有权限(当前版本的创建者和管理员可以操作)
        if (!(storeMemberDao.isStoreAdmin(
                dslContext = dslContext,
                userId = userId,
                storeCode = atomCode,
                storeType = StoreTypeEnum.ATOM.type.toByte()
            ) || atomRecord.creator == userId)
        ) {
            throw ErrorCodeException(
                errorCode = NO_COMPONENT_ADMIN_AND_CREATETOR_PERMISSION,
                params = arrayOf(atomCode)
            )
        }
        // 并发控制：同一插件同一分支的结束测试操作串行化
        val finishedRecord = RedisLock(
            redisOperation,
            branchTestLockKey(atomCode, atomRecord.branch),
            60L
        ).use { redisLock ->
            if (!redisLock.tryLock()) {
                throw ErrorCodeException(errorCode = STORE_ATOM_OPERATE_CONCURRENT)
            }
            // 锁内重读版本记录
            val latestRecord = marketAtomDao.getAtomRecordById(dslContext, atomId) ?: throw ErrorCodeException(
                errorCode = CommonMessageCode.PARAMETER_IS_INVALID,
                params = arrayOf(atomId)
            )
            // 仅分支测试版本可结束测试
            if (latestRecord.branchTestFlag != true) {
                throw ErrorCodeException(errorCode = STORE_ATOM_NOT_BRANCH_TEST_VERSION)
            }
            // 仅测试中的分支测试版本可结束测试
            if (latestRecord.atomStatus != AtomStatusEnum.TESTING.status.toByte()) {
                throw ErrorCodeException(errorCode = STORE_BRANCH_TEST_END_STATUS_INVALID)
            }
            finishBranchVersionTest(userId, atomCode, latestRecord)
            latestRecord
        }
        // 通过websocket推送状态变更消息
        storeWebsocketService.sendWebsocketMessage(userId, atomId)
        // 取消发布总线产物、删除质量红线数据在锁外执行
        afterBranchVersionTestEnd(userId, atomCode, finishedRecord)
        logger.info("endBranchVersionTestById success, userId=$userId, atomId=$atomId")
        return Result(true)
    }

    /**
     * 结束分支版本测试的状态提交：置测试结束状态、转移最新测试版本标记
     */
    protected fun finishBranchVersionTest(userId: String, atomCode: String, record: TAtomRecord) {
        withLatestTestFlagLock(atomCode) {
            // 状态变更与最新测试版本标记转移在同一事务内完成
            dslContext.transaction { configuration ->
                val context = DSL.using(configuration)
                marketAtomDao.setAtomStatusById(
                    dslContext = context,
                    atomId = record.id,
                    atomStatus = AtomStatusEnum.TESTED.status.toByte(),
                    userId = userId,
                    msg = AtomStatusEnum.TESTED.getI18n(I18nUtil.getLanguage(userId))
                )
                transferAtomLatestTestFlag(
                    context = context,
                    userId = userId,
                    atomCode = atomCode,
                    atomId = record.id
                )
            }
        }
    }

    /**
     * 结束分支版本测试的锁外副作用：取消发布总线产物、删除质量红线数据
     * 每一步失败单独记录 error 日志，不向上抛出，也不影响其余清理步骤
     */
    protected fun afterBranchVersionTestEnd(userId: String, atomCode: String, record: TAtomRecord) {
        val testFlag = "$IN_READY_TEST(${record.version})"
        runCatching { doCancelReleaseBus(userId, record.id) }
            .onFailure { logTestEndCleanupFailure("cancelBus", atomCode, record, it) }
        runCatching {
            // 删除质量红线相关数据
            client.get(ServiceQualityIndicatorMarketResource::class).deleteTestIndicator(atomCode, testFlag)
        }.onFailure { logTestEndCleanupFailure("deleteTestIndicator", atomCode, record, it) }
        runCatching {
            client.get(ServiceQualityMetadataMarketResource::class).deleteTestMetadata(atomCode, testFlag)
        }.onFailure { logTestEndCleanupFailure("deleteTestMetadata", atomCode, record, it) }
        runCatching {
            client.get(ServiceQualityControlPointMarketResource::class).deleteTestControlPoint(atomCode, testFlag)
        }.onFailure { logTestEndCleanupFailure("deleteTestControlPoint", atomCode, record, it) }
    }

    /**
     * 记录结束分支测试后清理步骤的失败，带插件标识、版本ID与版本号
     */
    private fun logTestEndCleanupFailure(
        step: String,
        atomCode: String,
        record: TAtomRecord,
        e: Throwable
    ) {
        logger.error(
            "afterBranchVersionTestEnd $step failed" +
                "|atomCode=$atomCode|atomId=${record.id}|version=${record.version}",
            e
        )
    }

    private fun sendPendingReview(userId: String, atomName: String, version: String, atomId: String) {
        val atomReleaseStatusUrl = "${config.devopsHostGateway}/console/store/releaseProgress/upgrade/%s"
        val bodyParams = mapOf(
            "userId" to userId,
            "atomName" to atomName,
            "version" to version,
            "url" to String.format(atomReleaseStatusUrl, atomId)
        )

        val receivers = defaultAtomPublishReviewers!!
            .split(",")
            .map { it.trim() }
            .toMutableSet()

        val request = SendNotifyMessageTemplateRequest(
            templateCode = BK_STORE_ATOM_AUDIT_NOTIFY,
            receivers = receivers,
            bodyParams = bodyParams,
            notifyType = mutableSetOf(NotifyType.WEWORK.name)
        )

        try {
            client.get(ServiceNotifyMessageTemplateResource::class).sendNotifyMessageByTemplate(request)
            val weworkGroupIds = storeNotifyProperties.groupIds.filter { it.isNotBlank() }.toSet()
            if (weworkGroupIds.isNotEmpty()) {
                storeNotifyService.sendNotifyMessageToWeworkGroup(
                    userId = userId,
                    templateCode = BK_STORE_ATOM_AUDIT_NOTIFY,
                    weworkGroupIds = weworkGroupIds,
                    bodyParams = bodyParams
                )
            }
        } catch (ignored: Throwable) {
            logger.warn("Failed to send notify message", ignored)
        }
    }
}
