package com.stablekernel.vibe

import com.squareup.wire.GrpcClient
import com.stablekernel.grpc.server.VibeBackend
import examples.v1.GrpcVibeServiceClient
import examples.v1.VibeServiceMCPServer
import io.modelcontextprotocol.kotlin.sdk.server.Server
import io.modelcontextprotocol.kotlin.sdk.server.ServerOptions
import io.modelcontextprotocol.kotlin.sdk.server.StdioServerTransport
import io.modelcontextprotocol.kotlin.sdk.types.Implementation
import io.modelcontextprotocol.kotlin.sdk.types.ServerCapabilities
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.io.asSink
import kotlinx.io.asSource
import kotlinx.io.buffered
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Protocol
import java.util.concurrent.TimeUnit

fun main() = runBlocking {
    // The logging library otherwise prints a startup banner on the JSON-RPC stream.
    System.setProperty("kotlin-logging.logStartupMessage", "false")
    val url = System.getenv("VIBE_GRPC_URL")
    val local = if (url == null) VibeBackend() else null
    local.use {
        val endpoint = (url ?: "http://127.0.0.1:${checkNotNull(local).port}").toHttpUrl()
        val http = OkHttpClient.Builder().apply {
            if (!endpoint.isHttps) protocols(listOf(Protocol.H2_PRIOR_KNOWLEDGE))
        }.build()
        val server = Server(
            Implementation(name = "vibe", version = "1.0"),
            ServerOptions(ServerCapabilities(tools = ServerCapabilities.Tools())),
        )
        try {
            val grpc = GrpcClient.Builder()
                .client(http)
                .baseUrl(endpoint)
                .callTimeout(30, TimeUnit.SECONDS)
                .build()
            VibeServiceMCPServer(GrpcVibeServiceClient(grpc), server).registerDefaultTools()
            val transport = StdioServerTransport(
                input = System.`in`.asSource().buffered(),
                output = System.out.asSink().buffered(),
            )
            val closed = CompletableDeferred<Unit>()
            transport.onClose { closed.complete(Unit) }
            server.createSession(transport)
            closed.await()
        } finally {
            server.close()
            http.connectionPool.evictAll()
            http.dispatcher.executorService.shutdown()
        }
    }
}
