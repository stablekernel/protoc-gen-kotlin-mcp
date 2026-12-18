package com.stablekernel.vibe

import com.squareup.wire.GrpcCall
import example.api.ArchiveClient
import example.api.ArchiveMCPServer
import example.api.DirectoryClient
import example.api.DirectoryMCPServer
import example.`data`.Envelope
import io.modelcontextprotocol.kotlin.sdk.client.Client
import io.modelcontextprotocol.kotlin.sdk.client.StdioClientTransport
import io.modelcontextprotocol.kotlin.sdk.server.Server
import io.modelcontextprotocol.kotlin.sdk.server.ServerOptions
import io.modelcontextprotocol.kotlin.sdk.types.CallToolRequest
import io.modelcontextprotocol.kotlin.sdk.types.CallToolRequestParams
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.Implementation
import io.modelcontextprotocol.kotlin.sdk.types.ServerCapabilities
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.io.asSink
import kotlinx.io.asSource
import kotlinx.io.buffered
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class VibeTest {
    private fun CallToolResult.text() = assertIs<TextContent>(content.single()).text

    private suspend fun Client.call(name: String, args: String? = null): CallToolResult =
        callTool(CallToolRequest(CallToolRequestParams(name, args?.let { Json.parseToJsonElement(it).jsonObject })))

    private suspend fun Client.expect(name: String, args: String?, expected: String) {
        val response = call(name, args)
        assertFalse(response.isError == true, response.text())
        assertEquals(Json.parseToJsonElement(expected), Json.parseToJsonElement(response.text()))
    }

    @Test
    fun installedServerSpeaksStdioAndForwardsToGrpc() = runBlocking {
        val process = ProcessBuilder(System.getProperty("vibe.command"))
            .redirectError(ProcessBuilder.Redirect.INHERIT)
            .apply { environment().remove("VIBE_GRPC_URL") }
            .start()
        val client = Client(Implementation("vibe-test", "1.0"))
        try {
            withTimeout(30_000) {
                client.connect(
                    StdioClientTransport(
                        input = process.inputStream.asSource().buffered(),
                        output = process.outputStream.asSink().buffered(),
                    ),
                )
                val tools = client.listTools().tools.associateBy { it.name }
                assertEquals(setOf("SetVibe", "GetVibe", "SetVibeDetails", "SetVibeArray", "SetVibeObjects"), tools.keys)
                val set = tools.getValue("SetVibe")
                assertContains(set.description!!, "\"Hello World\", a `backtick`, and a path like C:\\vibes\\new")
                val field = set.inputSchema.properties!!.getValue("vibe").jsonObject
                assertEquals(JsonPrimitive("string"), field["type"])
                assertContains(field.getValue("description").toString(), "code")
                assertTrue(set.inputSchema.required.isNullOrEmpty())

                client.expect("GetVibe", null, """{"vibe":"initial vibe"}""")
                client.expect("SetVibe", """{"vibe":"chill"}""", """{"previousVibe":"initial vibe","vibe":"chill"}""")
                client.expect(
                    "SetVibeDetails",
                    """{"vibe":"ok","vibeScalar":{"vibeEnum":["VIBE_GOOD"],"vibeUint32":0,
                       "vibeUint64":"18446744073709551615","vibeBool":true,"vibeBytes":"AAEC"}}""",
                    """{"previousVibe":"chill","vibe":"ok"}""",
                )
                val array = """{"vibeArray":{"vibeInt64s":[123,"9223372036854775807"],
                    "vibeDoubles":["Infinity","NaN","-Infinity"],"vibeByteses":["AAEC"],"vibeBools":[true,false]}}"""
                client.expect("SetVibeArray", array, array.replace("123", "\"123\""))
                val objects = """{"vibeObject":[{"vibe":"single \"quote\""},{"vibe":"bright"}]}"""
                client.expect("SetVibeObjects", objects, objects)

                for (args in listOf("""{"vibe":42}""", """{"vibe":"bad","other":0}""", """{"vibe":null}""")) {
                    assertEquals(true, client.call("SetVibe", args).isError)
                }
                for (args in listOf(
                    """{"vibe":"bad","vibe_scalar":{}}""",
                    """{"vibe":"bad","vibeScalar":{"vibeEnum":[1]}}""",
                    """{"vibe":"bad","vibeScalar":{"vibeUint32":-1}}""",
                    """{"vibe":"bad","vibeScalar":{"vibeUint64":"18446744073709551616"}}""",
                    """{"vibe":"bad","vibeScalar":{"unknown":true}}""",
                )) {
                    assertEquals(true, client.call("SetVibeDetails", args).isError, args)
                }
                val error = client.call("SetVibe", "{}")
                assertEquals(true, error.isError)
                assertContains(error.text(), "INVALID_ARGUMENT")
                assertContains(error.text(), "vibe cannot be empty")
                client.expect("GetVibe", "{}", """{"vibe":"bright"}""")
            }
        } finally {
            process.outputStream.close()
            val exited = process.waitFor(10, TimeUnit.SECONDS)
            if (!exited) process.destroyForcibly()
            client.close()
            assertTrue(exited, "Server did not terminate on EOF")
            assertEquals(0, process.exitValue())
        }
    }

    @Test
    fun multipleServicesSupportSelectiveRegistrationAndRecursiveRequests() = runBlocking {
        val server = Server(
            Implementation("custom", "1.0"),
            ServerOptions(ServerCapabilities(tools = ServerCapabilities.Tools())),
        )
        var stored = Envelope.Request()
        val directory = object : DirectoryClient {
            override fun FindUser2() = GrpcCall<Envelope.Request, Unit> { stored = it }
            override fun Watch() = error("Streaming RPC was called")
            override fun Upload() = error("Streaming RPC was called")
            override fun Chat() = error("Streaming RPC was called")
        }
        val archive = object : ArchiveClient {
            override fun Restore() = GrpcCall<Unit, Envelope.Request> { stored }
        }
        try {
            val reader = ArchiveMCPServer(archive, server)
            reader.registerTool(reader.restoreTool().copy(name = "Read"), reader::restoreHandler)
            val writer = DirectoryMCPServer(directory, server)
            writer.registerDefaultTools()
            assertEquals(setOf("Read", "FindUser2"), server.tools.keys)
            val read = CallToolRequest(CallToolRequestParams("Read"))
            assertEquals("{}", reader.restoreHandler(read).text())
            val input = Json.parseToJsonElement(
                """{"userID":"abc","labels":{"x":"OPEN"},"size":"0","children":[{"userID":"child"}],
                   "phone":"123","createdAt":"2025-01-01T00:00:00Z","bytes":"AAEC",
                   "metadata":{"flag":true},
                   "payload":{"@type":"type.googleapis.com/fixture.types.Envelope.Request","userID":"inner"}}""",
            ).jsonObject
            val write = CallToolRequest(CallToolRequestParams("FindUser2", input))
            assertEquals("{}", writer.findUser2Handler(write).text())
            assertEquals(input, Json.parseToJsonElement(reader.restoreHandler(read).text()))
            val invalid = Json.parseToJsonElement("""{"email":"a","phone":"b"}""").jsonObject
            assertEquals(true, writer.findUser2Handler(CallToolRequest(CallToolRequestParams("FindUser2", invalid))).isError)
        } finally {
            server.close()
        }
    }
}
