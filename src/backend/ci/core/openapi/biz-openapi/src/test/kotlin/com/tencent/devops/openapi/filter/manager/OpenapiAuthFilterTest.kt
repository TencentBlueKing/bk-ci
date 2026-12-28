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

package com.tencent.devops.openapi.filter.manager

import com.fasterxml.jackson.databind.ObjectMapper
import com.tencent.devops.auth.api.service.ServiceTokenResource
import com.tencent.devops.auth.pojo.TokenInfo
import com.tencent.devops.common.api.auth.AUTH_HEADER_DEVOPS_APP_CODE
import com.tencent.devops.common.api.auth.AUTH_HEADER_DEVOPS_USER_ID
import com.tencent.devops.common.api.constant.API_ACCESS_TOKEN_PROPERTY
import com.tencent.devops.common.api.pojo.Result
import com.tencent.devops.common.client.Client
import com.tencent.devops.common.client.ClientErrorDecoder
import com.tencent.devops.common.service.BkTag
import com.tencent.devops.common.service.config.CommonConfig
import com.tencent.devops.openapi.filter.manager.impl.AccessTokenFilter
import com.tencent.devops.openapi.filter.manager.impl.ApiPathFilter
import com.tencent.devops.openapi.filter.manager.impl.BlueKingApiFilter
import com.tencent.devops.openapi.filter.manager.impl.NoPermissionFilter
import com.tencent.devops.openapi.utils.ApiGatewayUtil
import jakarta.ws.rs.container.ContainerRequestContext
import jakarta.ws.rs.core.MultivaluedHashMap
import jakarta.ws.rs.core.Response
import jakarta.ws.rs.core.UriInfo
import java.lang.reflect.Proxy
import java.net.URI
import java.util.concurrent.atomic.AtomicReference
import kotlin.reflect.KClass
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class OpenapiAuthFilterTest {

    private class StubBlueKingApiFilter(
        apiGatewayUtil: ApiGatewayUtil,
        private val jwtPayload: Map<String, Any> = emptyMap()
    ) : BlueKingApiFilter(apiGatewayUtil) {
        override fun parseJwt(bkApiJwt: String): Map<String, Any> = jwtPayload
    }

    private fun setField(target: Any, name: String, value: Any?) {
        var clazz: Class<*>? = target.javaClass
        while (clazz != null) {
            try {
                val field = clazz.getDeclaredField(name)
                field.isAccessible = true
                field.set(target, value)
                return
            } catch (_: NoSuchFieldException) {
                clazz = clazz.superclass
            }
        }
        error("Field $name not found on ${target.javaClass}")
    }

    private fun createApiGatewayUtil(authEnabled: Boolean): ApiGatewayUtil {
        val util = ApiGatewayUtil(BkTag("devops"))
        setField(util, "apiGatewayAuth", authEnabled)
        return util
    }

    private fun createFilterCache(filters: Map<Class<out ApiFilterManager>, ApiFilterManager>): ApiFilterManagerCache {
        return object : ApiFilterManagerCache() {
            override fun getFilter(clazz: Class<out ApiFilterManager>): ApiFilterManager {
                return filters[clazz] ?: error("Missing filter ${clazz.name}")
            }
        }
    }

    private data class RequestHarness(
        val context: ContainerRequestContext,
        val headers: MultivaluedHashMap<String, String>,
        val abortedResponse: AtomicReference<Response?>
    )

    private fun createRequest(
        path: String,
        initialHeaders: Map<String, String> = emptyMap(),
        queryParams: Map<String, String> = emptyMap()
    ): RequestHarness {
        val headers = MultivaluedHashMap<String, String>()
        initialHeaders.forEach { (k, v) -> headers.putSingle(k, v) }
        val query = MultivaluedHashMap<String, String>()
        queryParams.forEach { (k, v) -> query.putSingle(k, v) }
        val aborted = AtomicReference<Response?>(null)

        val uriInfo = Proxy.newProxyInstance(
            UriInfo::class.java.classLoader,
            arrayOf(UriInfo::class.java)
        ) { _, method, _ ->
            when (method.name) {
                "getRequestUri" -> URI.create("http://127.0.0.1$path")
                "getPath" -> path
                "getQueryParameters" -> query
                "getPathParameters" -> MultivaluedHashMap<String, String>()
                else -> null
            }
        } as UriInfo

        val context = Proxy.newProxyInstance(
            ContainerRequestContext::class.java.classLoader,
            arrayOf(ContainerRequestContext::class.java)
        ) { _, method, args ->
            when (method.name) {
                "getUriInfo" -> uriInfo
                "getHeaders" -> headers
                "getHeaderString" -> headers.getFirst(args[0] as String)
                "abortWith" -> {
                    aborted.set(args[0] as Response)
                    null
                }
                else -> null
            }
        } as ContainerRequestContext

        return RequestHarness(context, headers, aborted)
    }

    private fun buildChain(
        authEnabled: Boolean,
        blueKingEnabled: Boolean,
        accessTokenEnabled: Boolean = false,
        jwtPayload: Map<String, Any> = emptyMap(),
        tokenUserId: String? = null
    ): DefaultApiFilterChain {
        val util = createApiGatewayUtil(authEnabled)
        val mapper = ObjectMapper()
        val tokenResource = object : ServiceTokenResource {
            override fun validateToken(accessToken: String): Result<TokenInfo> {
                return Result(
                    TokenInfo(
                        userId = tokenUserId,
                        expirationTime = Long.MAX_VALUE,
                        accessToken = accessToken
                    )
                )
            }

            override fun getAccessToken(userId: String): Result<TokenInfo> {
                error("unused")
            }
        }
        val client = object : Client(
            compositeDiscoveryClient = null,
            clientErrorDecoder = ClientErrorDecoder(mapper),
            commonConfig = CommonConfig(),
            bkTag = BkTag("devops"),
            objectMapper = mapper
        ) {
            @Suppress("UNCHECKED_CAST")
            override fun <T : Any> get(clz: KClass<T>): T {
                if (clz == ServiceTokenResource::class) {
                    return tokenResource as T
                }
                error("Unexpected client call: $clz")
            }
        }
        val accessTokenFilter = AccessTokenFilter(client).also {
            setField(it, "apiFilterEnabled", accessTokenEnabled)
        }
        val noPermissionFilter = NoPermissionFilter(util).also {
            setField(it, "apiBlueKingEnabled", blueKingEnabled)
        }
        val blueKingFilter = StubBlueKingApiFilter(util, jwtPayload).also {
            setField(it, "apiFilterEnabled", blueKingEnabled)
        }
        val cache = createFilterCache(
            mapOf(
                ApiPathFilter::class.java to ApiPathFilter(),
                AccessTokenFilter::class.java to accessTokenFilter,
                NoPermissionFilter::class.java to noPermissionFilter,
                BlueKingApiFilter::class.java to blueKingFilter
            )
        )
        return DefaultApiFilterChain(cache, util)
    }

    @Test
    fun failClosedWhenAuthEnabledAndBlueKingDisabled() {
        val chain = buildChain(authEnabled = true, blueKingEnabled = false)
        val req = createRequest(
            path = "/api/apigw-user/v3/projects/demo/pipelines",
            initialHeaders = mapOf(AUTH_HEADER_DEVOPS_USER_ID to "admin")
        )
        chain.doFilterCheck(req.context)
        assertEquals(Response.Status.FORBIDDEN.statusCode, req.abortedResponse.get()?.status)
    }

    @Test
    fun rejectMissingJwtWhenAuthAndBlueKingEnabled() {
        val chain = buildChain(authEnabled = true, blueKingEnabled = true)
        val req = createRequest(
            path = "/api/apigw-user/v3/projects/demo/pipelines",
            initialHeaders = mapOf(AUTH_HEADER_DEVOPS_USER_ID to "admin")
        )
        chain.doFilterCheck(req.context)
        assertEquals(Response.Status.FORBIDDEN.statusCode, req.abortedResponse.get()?.status)
    }

    @Test
    fun allowOpPathEvenWhenAuthEnabled() {
        val chain = buildChain(authEnabled = true, blueKingEnabled = false)
        val req = createRequest(path = "/api/op/appCodeGroup/list")
        chain.doFilterCheck(req.context)
        assertNull(req.abortedResponse.get())
    }

    @Test
    fun allowRequestWhenAuthExplicitlyDisabled() {
        val chain = buildChain(authEnabled = false, blueKingEnabled = false)
        val req = createRequest(
            path = "/api/apigw-user/v3/projects/demo/pipelines",
            initialHeaders = mapOf(AUTH_HEADER_DEVOPS_USER_ID to "admin")
        )
        chain.doFilterCheck(req.context)
        assertNull(req.abortedResponse.get())
    }

    @Test
    fun blueKingUserApiOverwritesSpoofedUidAndAppCode() {
        val chain = buildChain(
            authEnabled = true,
            blueKingEnabled = true,
            jwtPayload = mapOf(
                "app" to mapOf("app_code" to "real_app", "verified" to true),
                "user" to mapOf("username" to "alice", "verified" to true)
            )
        )
        val req = createRequest(
            path = "/api/apigw-user/v3/projects/demo/pipelines",
            initialHeaders = mapOf(
                "X-Bkapi-JWT" to "dummy.jwt.token",
                AUTH_HEADER_DEVOPS_USER_ID to "admin",
                AUTH_HEADER_DEVOPS_APP_CODE to "fake_app"
            )
        )
        chain.doFilterCheck(req.context)
        assertNull(req.abortedResponse.get())
        assertEquals("alice", req.headers.getFirst(AUTH_HEADER_DEVOPS_USER_ID))
        assertEquals("real_app", req.headers.getFirst(AUTH_HEADER_DEVOPS_APP_CODE))
    }

    @Test
    fun blueKingUserApiRejectsJwtWithoutUserClaimAndStripsSpoofedUid() {
        val chain = buildChain(
            authEnabled = true,
            blueKingEnabled = true,
            jwtPayload = mapOf(
                "app" to mapOf("app_code" to "real_app", "verified" to true)
            )
        )
        val req = createRequest(
            path = "/api/apigw-user/v3/projects/demo/pipelines",
            initialHeaders = mapOf(
                "X-Bkapi-JWT" to "dummy.jwt.token",
                AUTH_HEADER_DEVOPS_USER_ID to "admin"
            )
        )
        chain.doFilterCheck(req.context)
        assertEquals(Response.Status.BAD_REQUEST.statusCode, req.abortedResponse.get()?.status)
        assertNull(req.headers.getFirst(AUTH_HEADER_DEVOPS_USER_ID))
    }

    @Test
    fun blueKingAppApiAllowsVerifiedAppAndPreservesCallerUid() {
        val chain = buildChain(
            authEnabled = true,
            blueKingEnabled = true,
            jwtPayload = mapOf(
                "app" to mapOf("app_code" to "real_app", "verified" to true)
            )
        )
        val req = createRequest(
            path = "/api/apigw-app/v3/projects/demo/pipelines",
            initialHeaders = mapOf(
                "X-Bkapi-JWT" to "dummy.jwt.token",
                AUTH_HEADER_DEVOPS_USER_ID to "alice",
                AUTH_HEADER_DEVOPS_APP_CODE to "fake_app"
            )
        )
        chain.doFilterCheck(req.context)
        assertNull(req.abortedResponse.get())
        assertEquals("real_app", req.headers.getFirst(AUTH_HEADER_DEVOPS_APP_CODE))
        assertEquals("alice", req.headers.getFirst(AUTH_HEADER_DEVOPS_USER_ID))
    }

    @Test
    fun blueKingAppApiRejectsJwtWithoutAppClaim() {
        val chain = buildChain(
            authEnabled = true,
            blueKingEnabled = true,
            jwtPayload = mapOf(
                "user" to mapOf("username" to "alice", "verified" to true)
            )
        )
        val req = createRequest(
            path = "/api/apigw-app/v3/projects/demo/pipelines",
            initialHeaders = mapOf(
                "X-Bkapi-JWT" to "dummy.jwt.token",
                AUTH_HEADER_DEVOPS_APP_CODE to "fake_app"
            )
        )
        chain.doFilterCheck(req.context)
        assertEquals(Response.Status.BAD_REQUEST.statusCode, req.abortedResponse.get()?.status)
        assertNull(req.headers.getFirst(AUTH_HEADER_DEVOPS_APP_CODE))
    }

    @Test
    fun blueKingDefaultApiRejectsJwtWithNeitherAppNorUserVerified() {
        val chain = buildChain(
            authEnabled = true,
            blueKingEnabled = true,
            jwtPayload = mapOf(
                "app" to mapOf("app_code" to "x", "verified" to false),
                "user" to mapOf("username" to "admin", "verified" to false)
            )
        )
        val req = createRequest(
            path = "/api/apigw/v3/projects/demo/pipelines",
            initialHeaders = mapOf(
                "X-Bkapi-JWT" to "dummy.jwt.token",
                AUTH_HEADER_DEVOPS_USER_ID to "admin",
                AUTH_HEADER_DEVOPS_APP_CODE to "fake_app"
            )
        )
        chain.doFilterCheck(req.context)
        assertEquals(Response.Status.BAD_REQUEST.statusCode, req.abortedResponse.get()?.status)
        assertNull(req.headers.getFirst(AUTH_HEADER_DEVOPS_USER_ID))
        assertNull(req.headers.getFirst(AUTH_HEADER_DEVOPS_APP_CODE))
    }

    @Test
    fun accessTokenFilterAuthorizesAndOverwritesSpoofedUid() {
        val chain = buildChain(
            authEnabled = true,
            blueKingEnabled = false,
            accessTokenEnabled = true,
            tokenUserId = "bob"
        )
        val req = createRequest(
            path = "/api/apigw-user/v3/projects/demo/pipelines",
            initialHeaders = mapOf(AUTH_HEADER_DEVOPS_USER_ID to "admin"),
            queryParams = mapOf(API_ACCESS_TOKEN_PROPERTY to "valid-token")
        )
        chain.doFilterCheck(req.context)
        assertNull(req.abortedResponse.get())
        assertEquals("bob", req.headers.getFirst(AUTH_HEADER_DEVOPS_USER_ID))
    }
}
