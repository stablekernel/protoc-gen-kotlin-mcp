package com.stablekernel.grpc.server

import examples.v1.Example.GetVibeRequest
import examples.v1.Example.GetVibeResponse
import examples.v1.Example.SetVibeArrayRequest
import examples.v1.Example.SetVibeArrayResponse
import examples.v1.Example.SetVibeDetailsRequest
import examples.v1.Example.SetVibeObjectsRequest
import examples.v1.Example.SetVibeObjectsResponse
import examples.v1.Example.SetVibeRequest
import examples.v1.Example.SetVibeResponse
import examples.v1.VibeServiceGrpcKt
import io.grpc.Status
import java.util.concurrent.atomic.AtomicReference

class VibeService : VibeServiceGrpcKt.VibeServiceCoroutineImplBase() {
    private val vibe = AtomicReference("initial vibe")

    override suspend fun getVibe(request: GetVibeRequest): GetVibeResponse =
        GetVibeResponse.newBuilder().setVibe(vibe.get()).build()

    override suspend fun setVibe(request: SetVibeRequest): SetVibeResponse = update(request.vibe)

    override suspend fun setVibeDetails(request: SetVibeDetailsRequest): SetVibeResponse = update(request.vibe)

    private fun update(value: String): SetVibeResponse {
        if (value.isEmpty()) {
            throw Status.INVALID_ARGUMENT.withDescription("vibe cannot be empty").asException()
        }
        return SetVibeResponse.newBuilder()
            .setPreviousVibe(vibe.getAndSet(value))
            .setVibe(value)
            .build()
    }

    override suspend fun setVibeArray(request: SetVibeArrayRequest): SetVibeArrayResponse =
        SetVibeArrayResponse.newBuilder().apply {
            if (request.hasVibeArray()) setVibeArray(request.vibeArray)
        }.build()

    override suspend fun setVibeObjects(request: SetVibeObjectsRequest): SetVibeObjectsResponse {
        request.vibeObjectList.lastOrNull()?.let { vibe.set(it.vibe) }
        return SetVibeObjectsResponse.newBuilder().addAllVibeObject(request.vibeObjectList).build()
    }
}
