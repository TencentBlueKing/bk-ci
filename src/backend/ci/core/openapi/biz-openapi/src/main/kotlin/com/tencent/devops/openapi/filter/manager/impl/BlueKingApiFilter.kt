package com.tencent.devops.openapi.filter.manager.impl

import com.tencent.devops.common.api.auth.AUTH_HEADER_DEVOPS_APP_CODE
import com.tencent.devops.common.api.auth.AUTH_HEADER_DEVOPS_USER_ID
import com.tencent.devops.common.api.exception.ErrorCodeException
import com.tencent.devops.common.api.util.JsonUtil
import com.tencent.devops.common.service.utils.SpringContextUtil
import com.tencent.devops.openapi.constant.OpenAPIMessageCode.ERROR_OPENAPI_JWT_PARSE_FAIL
import com.tencent.devops.openapi.filter.manager.ApiFilterFlowState
import com.tencent.devops.openapi.filter.manager.ApiFilterManager
import com.tencent.devops.openapi.filter.manager.FilterContext
import com.tencent.devops.openapi.utils.ApiGatewayPubFile
import com.tencent.devops.openapi.utils.ApiGatewayUtil
import io.jsonwebtoken.Jwts
import java.io.ByteArrayInputStream
import java.io.InputStreamReader
import java.security.Security
import jakarta.ws.rs.core.Response
import org.bouncycastle.asn1.x509.SubjectPublicKeyInfo
import org.bouncycastle.jce.provider.BouncyCastleProvider
import org.bouncycastle.openssl.PEMParser
import org.bouncycastle.openssl.jcajce.JcaPEMKeyConverter
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Service

@Service
open class BlueKingApiFilter constructor(
    private val apiGatewayUtil: ApiGatewayUtil
) : ApiFilterManager {
    companion object {
        private val logger = LoggerFactory.getLogger(BlueKingApiFilter::class.java)
        private const val appCodeHeader = "app_code"
        private const val jwtHeader = "X-Bkapi-JWT"
    }

    @Value("\${api.blueKing.enable:#{null}}")
    private val apiFilterEnabled: Boolean? = false

    /*返回true时执行check逻辑*/
    override fun canExecute(requestContext: FilterContext): Boolean {
        if (!apiGatewayUtil.isAuth() || apiFilterEnabled != true) return false
        requestContext.needCheckPermissions = true
        return !requestContext.requestContext.getHeaderString(jwtHeader).isNullOrBlank()
    }

    @Suppress("ComplexMethod", "NestedBlockDepth", "ReturnCount")
    override fun verify(requestContext: FilterContext): ApiFilterFlowState {
        val bkApiJwt = requestContext.requestContext.getHeaderString(jwtHeader)
        if (bkApiJwt.isNullOrBlank()) {
            logger.error("Request bk api jwt is empty for ${requestContext.requestContext.request}")
            abortBadRequest(requestContext, "Request bkapi jwt is empty.")
            return ApiFilterFlowState.BREAK
        }

        val jwt = parseJwt(bkApiJwt)
        logger.debug("Get the bkApiJwt header|X-Bkapi-JWT={}|jwt={}", bkApiJwt, jwt)

        val headers = requestContext.requestContext.headers
        headers.remove(AUTH_HEADER_DEVOPS_APP_CODE)
        if (requestContext.apiType == ApiPathFilter.ApiType.USER) {
            headers.remove(AUTH_HEADER_DEVOPS_USER_ID)
        }

        val app = jwt["app"] as? Map<*, *>
        val appCode = app?.get(appCodeHeader)?.toString()
        val isAppValid = !appCode.isNullOrBlank() && app["verified"]?.toString()?.toBoolean() == true
        if (requestContext.apiType == ApiPathFilter.ApiType.APP && !isAppValid) {
            abortBadRequest(requestContext, "Devops OpenAPI Auth fail：app auth fail.")
            return ApiFilterFlowState.BREAK
        }
        if (isAppValid) {
            headers.putSingle(AUTH_HEADER_DEVOPS_APP_CODE, appCode)
        }

        val user = jwt["user"] as? Map<*, *>
        val username = user?.get("username")?.toString()
        val isUserValid = !username.isNullOrBlank() && user["verified"]?.toString()?.toBoolean() == true
        if (isUserValid) {
            headers.putSingle(AUTH_HEADER_DEVOPS_USER_ID, username)
        } else if (requestContext.apiType == ApiPathFilter.ApiType.USER) {
            abortBadRequest(requestContext, "Request don't has user's access_token.")
            return ApiFilterFlowState.BREAK
        }

        if (requestContext.apiType == ApiPathFilter.ApiType.DEFAULT && !isAppValid && !isUserValid) {
            headers.remove(AUTH_HEADER_DEVOPS_USER_ID)
            abortBadRequest(requestContext, "Devops OpenAPI Auth fail: neither app nor user verified.")
            return ApiFilterFlowState.BREAK
        }
        return ApiFilterFlowState.AUTHORIZED
    }

    private fun abortBadRequest(requestContext: FilterContext, message: String) {
        requestContext.requestContext.abortWith(
            Response.status(Response.Status.BAD_REQUEST)
                .entity(message)
                .build()
        )
    }

    internal open fun parseJwt(bkApiJwt: String): Map<String, Any> {
        var reader: PEMParser? = null
        try {
            val key = SpringContextUtil.getBean(ApiGatewayPubFile::class.java).getPubOuter().toByteArray()

            Security.addProvider(BouncyCastleProvider())
            val bais = ByteArrayInputStream(key)
            reader = PEMParser(InputStreamReader(bais))
            val publicKeyInfo = reader.readObject() as SubjectPublicKeyInfo
            val publicKey = JcaPEMKeyConverter().getPublicKey(publicKeyInfo)
            val jwtParser = Jwts.parser().setSigningKey(publicKey).build()
            val parse = jwtParser.parse(bkApiJwt)
            logger.info("Get the parse body(${parse.body}) and header(${parse.header})")
            return JsonUtil.toMap(parse.body)
        } catch (ignored: Exception) {
            logger.error("BKSystemErrorMonitor| Parse jwt failed.", ignored)
            throw ErrorCodeException(
                errorCode = ERROR_OPENAPI_JWT_PARSE_FAIL,
                defaultMessage = "Parse jwt failed",
                params = arrayOf(bkApiJwt)
            )
        } finally {
            reader?.close()
        }
    }
}
