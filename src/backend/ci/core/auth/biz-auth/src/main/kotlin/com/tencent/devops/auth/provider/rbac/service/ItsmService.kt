package com.tencent.devops.auth.provider.rbac.service

import com.tencent.bk.sdk.iam.dto.itsm.ItsmAttrs
import com.tencent.bk.sdk.iam.dto.itsm.ItsmColumn
import com.tencent.bk.sdk.iam.dto.itsm.ItsmContentDTO
import com.tencent.bk.sdk.iam.dto.itsm.ItsmScheme
import com.tencent.bk.sdk.iam.dto.itsm.ItsmStyle
import com.tencent.bk.sdk.iam.dto.itsm.ItsmValue
import com.tencent.devops.auth.constant.AuthI18nConstants
import com.tencent.devops.auth.constant.AuthMessageCode
import com.tencent.devops.auth.pojo.ApplyJoinGroupFormDataInfo
import com.tencent.devops.auth.pojo.ItsmCancelApplicationInfo
import com.tencent.devops.auth.pojo.ItsmTicketDetail
import com.tencent.devops.auth.pojo.ItsmTicketsRevoked
import com.tencent.devops.auth.pojo.ResponseDTO
import com.tencent.devops.auth.service.BkHttpRequestService
import com.tencent.devops.common.api.exception.ErrorCodeException
import com.tencent.devops.common.auth.api.pojo.SubjectScopeInfo
import com.tencent.devops.common.web.utils.I18nUtil
import com.tencent.devops.project.pojo.enums.ProjectAuthSecrecyStatus
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value

@Suppress("MaxLineLength")
class ItsmService constructor(
    val bkHttpRequestService: BkHttpRequestService
) {

    @Value("\${itsm.url:#{null}}")
    private val itsmUrlPrefix: String = ""

    @Deprecated("ESB接口下线", replaceWith = ReplaceWith("ticketsRevoked(itsmTicketsRevoked)"))
    fun cancelItsmApplication(itsmCancelApplicationInfo: ItsmCancelApplicationInfo): Boolean {
        val itsmResponseDTO: ResponseDTO<List<Any>> = bkHttpRequestService.executeHttpPost(
            url = itsmUrlPrefix + ITSM_APPLICATION_CANCEL_URL_SUFFIX,
            body = itsmCancelApplicationInfo
        )
        if (itsmResponseDTO.message != "success") {
            logger.warn("cancel itsm application failed!$itsmCancelApplicationInfo")
            throw ErrorCodeException(
                errorCode = AuthMessageCode.ERROR_ITSM_APPLICATION_CANCEL_FAIL,
                params = arrayOf(itsmCancelApplicationInfo.sn),
                defaultMessage = "cancel itsm application failed!sn(${itsmCancelApplicationInfo.sn})"
            )
        }
        return true
    }

    fun ticketsRevoked(itsmTicketsRevoked: ItsmTicketsRevoked): Boolean {
        val itsmResponseDTO: ResponseDTO<Any> = bkHttpRequestService.executeHttpPost(
            url = itsmUrlPrefix + ITSM_TICKETS_REVOKED_URL_SUFFIX,
            body = itsmTicketsRevoked
        )
        if (itsmResponseDTO.message != "success") {
            logger.warn("tickets revoked failed! $itsmTicketsRevoked")
            throw ErrorCodeException(
                errorCode = AuthMessageCode.ERROR_ITSM_APPLICATION_CANCEL_FAIL,
                params = arrayOf(itsmTicketsRevoked.ticket_id),
                defaultMessage = "tickets revoked failed! ticket_id(${itsmTicketsRevoked.ticket_id})"
            )
        }
        return true
    }

    @Deprecated("ESB接口下线", replaceWith = ReplaceWith("verifyItsmTicket(\"\")"))
    fun verifyItsmToken(token: String) {
        val param = mapOf("token" to token)
        val itsmResponseDTO: ResponseDTO<Map<*, *>> = bkHttpRequestService.executeHttpPost(
            url = itsmUrlPrefix + ITSM_TOKEN_VERITY_URL_SUFFIX,
            body = param
        )
        val itsmApiResData = itsmResponseDTO.data
        logger.info("itsmApiResData:$itsmApiResData")

        if (!itsmApiResData?.get("is_passed").toString().toBoolean()) {
            logger.warn("verify itsm token failed!$token")
            throw ErrorCodeException(
                errorCode = AuthMessageCode.ERROR_ITSM_VERIFY_TOKEN_FAIL,
                defaultMessage = "verify itsm token failed!"
            )
        }
    }

    fun verifyItsmTicket(ticketId: String) {
        if (getItsmTicketDetail(ticketId) == null) {
            throw ErrorCodeException(
                errorCode = AuthMessageCode.ERROR_ITSM_VERIFY_TOKEN_FAIL,
                defaultMessage = "verify itsm token failed!"
            )
        }
    }

    @Deprecated("ESB接口下线", replaceWith = ReplaceWith("getItsmTicketStatusV2(\"\")"))
    fun getItsmTicketStatus(sn: String): String {
        val itsmResponseDTO: ResponseDTO<Map<*, *>> =
            bkHttpRequestService.executeHttpGet(
                url = itsmUrlPrefix + String.format(ITSM_TICKET_STATUS_URL_SUFFIX, sn)
            )
        return itsmResponseDTO.data?.get("current_status").toString()
    }

    fun getItsmTicketStatusV2(ticketId: String): String {
        val itsmTicketDetail = getItsmTicketDetail(ticketId)
        return itsmTicketDetail?.status.toString()
    }

    private fun getItsmTicketDetail(ticketId: String): ItsmTicketDetail? {
        try {
            val itsmResponseDTO: ResponseDTO<ItsmTicketDetail> = bkHttpRequestService.executeHttpGet(
                url = itsmUrlPrefix + String.format(ITSM_TICKET_DETAIL_URL_SUFFIX, ticketId)
            )
            return itsmResponseDTO.data
        } catch (e: Exception) {
            logger.error("get itsm ticket detail failed, ticketId: $ticketId", e)
            return null
        }
    }

    @Suppress("LongParameterList")
    fun buildGradeManagerItsmContentDTO(
        projectName: String,
        projectId: String,
        desc: String,
        organization: String,
        authSecrecy: Int,
        subjectScopes: List<SubjectScopeInfo>,
        productName: String,
        kpiProductName: String? = null,
        isCreateProject: Boolean = true
    ): ItsmContentDTO {
        logger.info(
            "build grade manager itsm content:" +
                "$projectName|$projectId|$organization|$productName|$kpiProductName"
        )
        val itsmColumns = mutableListOf(
            ItsmColumn.builder().key("projectName")
                .name(I18nUtil.getCodeLanMessage(AuthI18nConstants.BK_PROJECT_NAME)).type(TEXT_TYPE).build(),
            ItsmColumn.builder().key("projectId").name(
                I18nUtil.getCodeLanMessage(AuthI18nConstants.BK_PROJECT_ID)
            ).type(TEXT_TYPE).build(),
            ItsmColumn.builder().key("productName")
                .name(I18nUtil.getCodeLanMessage(AuthI18nConstants.BK_PROJECT_PRODUCT)).type(TEXT_TYPE).build(),
            ItsmColumn.builder().key("kpiProductName")
                .name(I18nUtil.getCodeLanMessage(AuthI18nConstants.BK_PROJECT_KPI_PRODUCT)).type(TEXT_TYPE).build(),
            ItsmColumn.builder().key("organization")
                .name(I18nUtil.getCodeLanMessage(AuthI18nConstants.BK_ORGANIZATION)).type(TEXT_TYPE).build(),
            ItsmColumn.builder().key("authSecrecy")
                .name(I18nUtil.getCodeLanMessage(AuthI18nConstants.BK_AUTH_SECRECY)).type(TEXT_TYPE).build(),
            ItsmColumn.builder().key("subjectScopes")
                .name(I18nUtil.getCodeLanMessage(AuthI18nConstants.BK_SUBJECT_SCOPES)).type(TEXT_TYPE).build(),
            ItsmColumn.builder().key("desc")
                .name(I18nUtil.getCodeLanMessage(AuthI18nConstants.BK_PROJECT_DESC)).type(TEXT_TYPE).build()
        )
        val itsmAttrs = ItsmAttrs.builder().column(itsmColumns).build()
        val itsmScheme = ItsmScheme.builder().attrs(itsmAttrs).type("table").build()
        val scheme = HashMap<String, ItsmScheme>()
        scheme["content_table"] = itsmScheme
        val value = HashMap<String, ItsmStyle>()
        value["projectName"] = ItsmStyle.builder().value(projectName).build()
        value["projectId"] = ItsmStyle.builder().value(projectId).build()
        value["desc"] = ItsmStyle.builder().value(desc).build()
        value["organization"] = ItsmStyle.builder().value(organization).build()
        value["productName"] = ItsmStyle.builder().value(productName).build()
        value["kpiProductName"] = ItsmStyle.builder().value(kpiProductName ?: "").build()
        value["authSecrecy"] =
            ItsmStyle.builder().value(ProjectAuthSecrecyStatus.getStatus(authSecrecy)?.desc ?: "").build()
        value["subjectScopes"] = ItsmStyle.builder().value(subjectScopes.joinToString(",") { it.name }).build()
        val itsmValue = ItsmValue.builder()
            .scheme("content_table")
            .label(
                I18nUtil.getCodeLanMessage(
                    if (isCreateProject)
                        AuthI18nConstants.BK_CREATE_PROJECT_APPROVAL
                    else
                        AuthI18nConstants.BK_UPDATE_PROJECT_APPROVAL
                )
            )
            .value(listOf(value))
            .build()
        val formData = mutableListOf(itsmValue)
        if (isCreateProject) {
            formData.add(buildCreatorAdminReminder(scheme))
        }
        return ItsmContentDTO.builder().formData(formData).schemes(scheme).build()
    }

    private fun buildCreatorAdminReminder(scheme: MutableMap<String, ItsmScheme>): ItsmValue {
        val reminderScheme = "creator_admin_reminder"
        scheme[reminderScheme] = ItsmScheme.builder()
            .attrs(
                ItsmAttrs.builder().column(
                    listOf(
                        ItsmColumn.builder()
                            .key("reminder")
                            .name(
                                I18nUtil.getCodeLanMessage(
                                    AuthI18nConstants.BK_PROJECT_CREATOR_ADMIN_REMINDER_COLUMN
                                )
                            )
                            .type(TEXT_TYPE)
                            .build()
                    )
                ).build()
            )
            .type("table")
            .build()
        val reminderValue = mapOf(
            "reminder" to ItsmStyle.builder()
                .value(I18nUtil.getCodeLanMessage(AuthI18nConstants.BK_PROJECT_CREATOR_ADMIN_REMINDER))
                .build()
        )
        return ItsmValue.builder()
            .scheme(reminderScheme)
            .label(I18nUtil.getCodeLanMessage(AuthI18nConstants.BK_PROJECT_CREATOR_ADMIN_REMINDER_TITLE))
            .value(listOf(reminderValue))
            .build()
    }

    fun buildGroupApplyItsmContentDTO(): ItsmContentDTO {
        val itsmColumns = listOf(
            ItsmColumn.builder().key("projectName").name(
                I18nUtil.getCodeLanMessage(AuthI18nConstants.BK_BELONG_PROJECT_NAME)
            ).type(TEXT_TYPE).build(),
            ItsmColumn.builder().key("resourceName").name(
                I18nUtil.getCodeLanMessage(AuthI18nConstants.BK_RESOURCE_NAME)
            ).type(URL_TYPE).build(),
            ItsmColumn.builder().key("groupName").name(
                I18nUtil.getCodeLanMessage(AuthI18nConstants.BK_GROUP_NAME)
            ).type(URL_TYPE).iframe(true).build(),
            ItsmColumn.builder().key("validityPeriod").name(
                I18nUtil.getCodeLanMessage(AuthI18nConstants.BK_VALIDITY_PERIOD)
            ).type(TEXT_TYPE).build()
        )
        val itsmAttrs = ItsmAttrs.builder().column(itsmColumns).build()
        val itsmScheme = ItsmScheme.builder().attrs(itsmAttrs).type("table").build()
        val scheme = HashMap<String, ItsmScheme>()
        scheme["content_table"] = itsmScheme
        val itsmValue = ItsmValue.builder()
            .scheme("content_table")
            .value(emptyList())
            .label(I18nUtil.getCodeLanMessage(AuthI18nConstants.BK_APPLY_TO_JOIN_GROUP))
            .build()
        return ItsmContentDTO.builder().formData(listOf(itsmValue)).schemes(scheme).build()
    }

    fun buildGroupApplyItsmValue(formData: ApplyJoinGroupFormDataInfo): Map<String, ItsmStyle> {
        val value = HashMap<String, ItsmStyle>()
        value["projectName"] = ItsmStyle.builder().value(formData.projectName).build()
        value["resourceName"] = ItsmStyle.builder()
            .label(formData.resourceTypeName.plus("-").plus(formData.resourceName))
            .value(formData.resourceRedirectUri).build()
        value["groupName"] = ItsmStyle.builder().label(formData.groupName)
            .value(formData.groupPermissionDetailRedirectUri).build()
        value["validityPeriod"] = ItsmStyle.builder().value(formData.validityPeriod).build()
        return value
    }

    companion object {
        private val logger = LoggerFactory.getLogger(ItsmService::class.java)

        // ESB 接口参数
        private const val ITSM_APPLICATION_CANCEL_URL_SUFFIX = "/operate_ticket/"
        private const val ITSM_TOKEN_VERITY_URL_SUFFIX = "/token/verify/"
        private const val ITSM_TICKET_STATUS_URL_SUFFIX = "/get_ticket_status?sn=%s"
        private const val TEXT_TYPE = "text"
        private const val URL_TYPE = "url"

        // APIGW 接口参数
        private const val ITSM_TICKETS_REVOKED_URL_SUFFIX = "/api/v1/tickets/revoked/"
        private const val ITSM_TICKET_DETAIL_URL_SUFFIX = "/api/v1/ticket/detail/?%s"
    }
}
