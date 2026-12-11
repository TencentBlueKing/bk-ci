package com.tencent.devops.openapi.service.doc

import com.tencent.devops.openapi.pojo.SwaggerDocParameterInfo
import io.swagger.v3.oas.models.OpenAPI
import io.swagger.v3.oas.models.Operation
import io.swagger.v3.oas.models.PathItem
import io.swagger.v3.oas.models.Paths
import io.swagger.v3.oas.models.Components
import io.swagger.v3.oas.models.media.ArraySchema
import io.swagger.v3.oas.models.media.Content
import io.swagger.v3.oas.models.media.MediaType
import io.swagger.v3.oas.models.media.ObjectSchema
import io.swagger.v3.oas.models.media.Schema
import io.swagger.v3.oas.models.media.StringSchema
import io.swagger.v3.oas.models.parameters.HeaderParameter
import io.swagger.v3.oas.models.parameters.PathParameter
import io.swagger.v3.oas.models.parameters.QueryParameter
import io.swagger.v3.oas.models.parameters.RequestBody
import io.swagger.v3.oas.models.responses.ApiResponse
import io.swagger.v3.oas.models.responses.ApiResponses
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class DocumentServiceOpenapiSchemaTest {

    @Test
    @Suppress("UNCHECKED_CAST")
    fun `buildOpenapiSchema filters gateway params and expands refs for ai user api`() {
        val documentService = DocumentService()
        val nestedSchema = ObjectSchema().apply {
            name = "NestedModel"
            title = "NestedTitle"
            description = "嵌套对象"
            properties = linkedMapOf(
                "env" to StringSchema().apply {
                    title = "环境枚举"
                    enum = listOf("DEV", "PROD")
                }
            )
        }
        val bodySchema = ObjectSchema().apply {
            description = "请求体"
            properties = linkedMapOf(
                "name" to StringSchema().apply { description = "名称" },
                "nested" to Schema<Any>().apply { `$ref` = "#/components/schemas/NestedModel" },
                "self" to Schema<Any>().apply { `$ref` = "#/components/schemas/DemoBody" }
            )
            required = listOf("name")
        }
        val respSchema = ObjectSchema().apply {
            properties = linkedMapOf(
                "status" to StringSchema().apply { description = "状态码" }
            )
        }

        val operation = Operation().apply {
            summary = "测试AI接口"
            tags = listOf("v4_app_demo", "v4_user_demo", "ai_user_demo")
            parameters = listOf(
                PathParameter().name("apigwType").required(true).schema(StringSchema()),
                PathParameter().name("projectId").required(true).description("项目英文名").schema(StringSchema()),
                HeaderParameter().name("X-DEVOPS-APP-CODE").required(true).schema(StringSchema()),
                HeaderParameter().name("X-DEVOPS-UID").required(true).schema(StringSchema()),
                HeaderParameter().name("X-CUSTOM-HEADER").required(false).description("业务头").schema(StringSchema()),
                QueryParameter().name("statuses").required(false).description("状态列表").schema(
                    ArraySchema().items(StringSchema().apply { enum = listOf("RUNNING", "SUCCEED") })
                )
            )
            requestBody = RequestBody().apply {
                description = "请求正文"
                required = true
                content = Content().addMediaType(
                    "application/json",
                    MediaType().schema(Schema<Any>().apply { `$ref` = "#/components/schemas/DemoBody" })
                )
            }
            responses = ApiResponses().addApiResponse(
                "200",
                ApiResponse().description("successful operation").content(
                    Content().addMediaType(
                        "application/json",
                        MediaType().schema(Schema<Any>().apply { `$ref` = "#/components/schemas/DemoResp" })
                    )
                )
            )
        }

        val openApi = OpenAPI().apply {
            components = Components()
                .addSchemas("NestedModel", nestedSchema)
                .addSchemas("DemoBody", bodySchema)
                .addSchemas("DemoResp", respSchema)
            paths = Paths().addPathItem(
                "/{apigwType}/v4/projects/{projectId}/demo",
                PathItem().post(operation)
            )
        }

        val parametersInfo = mapOf(
            "NestedTitle@NestedModel" to mapOf(
                "env" to SwaggerDocParameterInfo(markedNullable = false, defaultValue = null)
            )
        )

        val result = documentService.docInit(
            checkMetaData = true,
            checkMDData = false,
            swagger = openApi,
            parametersInfo = parametersInfo,
            apigwPathTailMap = mapOf("ai_user_demo" to "/projects/{projectId}/custom_demo")
        )

        val aiDoc = result["ai_user_demo"]
        assertNotNull(aiDoc)
        assertEquals("/projects/{projectId}/custom_demo", aiDoc!!.apigwPathTail)

        val aiSchema = aiDoc.openapiSchema
        assertNotNull(aiSchema)

        val params = aiSchema!!["parameters"] as List<Map<String, Any>>
        val paramNames = params.map { it["name"] }
        assertEquals(listOf("projectId", "X-CUSTOM-HEADER", "statuses"), paramNames)
        assertFalse(paramNames.contains("apigwType"))
        assertFalse(paramNames.contains("X-DEVOPS-APP-CODE"))
        assertFalse(paramNames.contains("X-DEVOPS-UID"))

        val statusesParam = params.first { it["name"] == "statuses" }
        val statusesSchema = statusesParam["schema"] as Map<String, Any>
        assertEquals("array", statusesSchema["type"])
        val itemsSchema = statusesSchema["items"] as Map<String, Any>
        assertEquals(listOf("RUNNING", "SUCCEED"), itemsSchema["enum"])

        val reqBody = aiSchema["request_body"] as Map<String, Any>
        assertEquals(true, reqBody["required"])
        val reqJsonSchema = ((reqBody["content"] as Map<String, Any>)["application/json"] as Map<String, Any>)["schema"]
            as Map<String, Any>
        assertEquals("object", reqJsonSchema["type"])
        assertEquals(listOf("name"), reqJsonSchema["required"])
        val props = reqJsonSchema["properties"] as Map<String, Map<String, Any>>
        val nestedProps = (props["nested"]!!["properties"] as Map<String, Map<String, Any>>)
        assertEquals("环境枚举", nestedProps["env"]!!["description"])
        assertEquals(listOf("DEV", "PROD"), nestedProps["env"]!!["enum"])
        assertEquals(listOf("env"), props["nested"]!!["required"])
        // Recursive self-reference terminates safely without infinite recursion
        assertNotNull(props["self"])

        val responses = aiSchema["responses"] as Map<String, Map<String, Any>>
        assertTrue(responses.containsKey("200"))

        // App API should retain X-DEVOPS-UID header while still excluding apigwType & X-DEVOPS-APP-CODE
        val appDoc = result["v4_app_demo"]
        assertNotNull(appDoc)
        val appParams = appDoc!!.openapiSchema!!["parameters"] as List<Map<String, Any>>
        assertTrue(appParams.any { it["name"] == "X-DEVOPS-UID" })
        assertFalse(appParams.any { it["name"] == "apigwType" })
        assertFalse(appParams.any { it["name"] == "X-DEVOPS-APP-CODE" })
    }
}
