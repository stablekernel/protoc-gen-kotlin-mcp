package com.stablekernel.mcp

import com.google.protobuf.DescriptorProtos.Edition
import com.google.protobuf.Descriptors.FileDescriptor
import com.google.protobuf.compiler.PluginProtos.CodeGeneratorRequest
import com.google.protobuf.compiler.PluginProtos.CodeGeneratorResponse
import com.google.protobuf.compiler.PluginProtos.CodeGeneratorResponse.Feature

internal val version = object {}.javaClass.`package`.implementationVersion ?: "dev"

fun main(args: Array<String>) {
    if (args.singleOrNull() in listOf("--version", "-version")) {
        println("protoc-gen-kotlin-mcp $version")
        return
    }
    // stdout is exclusively the binary protoc response, including on generation errors.
    val response = try {
        generate(CodeGeneratorRequest.parseFrom(System.`in`))
    } catch (e: Exception) {
        CodeGeneratorResponse.newBuilder().setError(e.message ?: e.toString()).build()
    }
    response.writeTo(System.out)
    System.out.flush()
}

internal fun generate(request: CodeGeneratorRequest): CodeGeneratorResponse {
    require(request.parameter.isBlank()) { "Unsupported kotlin-mcp option: ${request.parameter}" }
    val response = CodeGeneratorResponse.newBuilder()
        .setSupportedFeatures(
            Feature.FEATURE_PROTO3_OPTIONAL_VALUE.toLong() or Feature.FEATURE_SUPPORTS_EDITIONS_VALUE.toLong(),
        )
        .setMinimumEdition(Edition.EDITION_PROTO2_VALUE)
        .setMaximumEdition(Edition.EDITION_2023_VALUE)

    // protoc includes imports before their dependants. Only explicit targets produce output.
    val files = mutableMapOf<String, FileDescriptor>()
    for (proto in request.protoFileList) {
        val dependencies = proto.dependencyList.map { files.getValue(it) }
        files[proto.name] = FileDescriptor.buildFrom(proto, dependencies.toTypedArray())
    }
    val comments = Comments(request.protoFileList)
    for (name in request.fileToGenerateList) {
        val file = files.getValue(name)
        if (file.services.isEmpty()) continue
        val kotlin = generateFile(file, comments)
        response.addFile(
            CodeGeneratorResponse.File.newBuilder()
                .setName(kotlin.relativePath)
                .setContent(kotlin.toString()),
        )
    }
    return response.build()
}
