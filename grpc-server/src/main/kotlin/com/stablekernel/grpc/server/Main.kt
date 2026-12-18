package com.stablekernel.grpc.server

import io.grpc.netty.shaded.io.grpc.netty.NettyServerBuilder
import java.net.InetSocketAddress
import java.util.concurrent.TimeUnit

/** The stdio example uses a private ephemeral port. The standalone server can bind a fixed port. */
class VibeBackend(port: Int = 0, host: String = "127.0.0.1") : AutoCloseable {
    private val server = NettyServerBuilder.forAddress(InetSocketAddress(host, port))
        .addService(VibeService())
        .build()
        .start()

    val port: Int get() = server.port

    fun awaitTermination() = server.awaitTermination()

    override fun close() {
        if (!server.shutdown().awaitTermination(5, TimeUnit.SECONDS)) server.shutdownNow()
    }
}

fun main() {
    val backend = VibeBackend(port = 2345, host = System.getenv("VIBE_GRPC_HOST") ?: "127.0.0.1")
    Runtime.getRuntime().addShutdownHook(Thread { backend.close() })
    backend.awaitTermination()
}
