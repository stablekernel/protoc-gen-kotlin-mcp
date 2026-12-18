package com.stablekernel.mcp

import io.github.optimumcode.json.schema.JsonSchema
import io.modelcontextprotocol.kotlin.sdk.server.Server
import io.modelcontextprotocol.kotlin.sdk.types.CallToolRequest
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import io.modelcontextprotocol.kotlin.sdk.types.Tool
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject

/** Common registration path for the generated defaults and individually customized tools. */
abstract class McpService(
    val mcpServer: Server,
    private val file: ProtoFile,
    private val service: String,
) {
    // Keep the original schema for validation. ToolSchema models only a subset of the
    // top-level keywords and would otherwise lose additionalProperties on the way back.
    private val schemas = mutableMapOf<ToolSchema, JsonObject>()

    protected fun rpc(name: String, description: String, schema: String): ProtoRpc {
        val root = Json.parseToJsonElement(schema).jsonObject
        val input = schemaJson.decodeFromJsonElement<ToolSchema>(root)
        schemas[input] = root
        return file.bind(service, Tool(name = name, description = description, inputSchema = input))
    }

    fun registerTool(tool: Tool, handler: suspend (CallToolRequest) -> CallToolResult) {
        val schema = schemas[tool.inputSchema] ?: Json.encodeToJsonElement(tool.inputSchema)
        val validator = JsonSchema.fromJsonElement(schema)
        mcpServer.addTool(tool) { request ->
            asToolResult {
                var problem: String? = null
                val valid = validator.validate(request.arguments ?: JsonObject(emptyMap())) { error ->
                    if (problem == null) problem = "${error.objectPath}: ${error.message}"
                }
                require(valid) { "Invalid arguments for ${tool.name} $problem" }
                handler(request)
            }
        }
    }

    private companion object {
        val schemaJson = Json { ignoreUnknownKeys = true }
    }
}

internal suspend fun asToolResult(block: suspend () -> CallToolResult): CallToolResult = try {
    block()
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (e: Exception) {
    CallToolResult(content = listOf(TextContent(e.message ?: e.javaClass.simpleName)), isError = true)
}
