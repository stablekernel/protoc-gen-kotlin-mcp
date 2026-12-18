package com.stablekernel.mcp

import com.google.protobuf.DescriptorProtos.FileDescriptorSet
import com.google.protobuf.Descriptors.FileDescriptor
import com.google.protobuf.Descriptors.MethodDescriptor
import com.google.protobuf.DynamicMessage
import com.google.protobuf.TypeRegistry
import com.google.protobuf.util.JsonFormat
import com.squareup.wire.ProtoAdapter
import io.modelcontextprotocol.kotlin.sdk.types.CallToolRequest
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import io.modelcontextprotocol.kotlin.sdk.types.Tool
import java.util.Base64
import java.util.zip.GZIPInputStream

/** Shared by all generated services in one file. The last descriptor is the target file. */
class ProtoFile(encodedDescriptors: String) {
    private val file: FileDescriptor
    private val parser: JsonFormat.Parser
    private val printer: JsonFormat.Printer

    init {
        val bytes = Base64.getDecoder().decode(encodedDescriptors)
        val descriptors = GZIPInputStream(bytes.inputStream()).use { FileDescriptorSet.parseFrom(it) }
        val files = linkedMapOf<String, FileDescriptor>()
        for (proto in descriptors.fileList) {
            val dependencies = proto.dependencyList.map { files.getValue(it) }
            files[proto.name] = FileDescriptor.buildFrom(proto, dependencies.toTypedArray())
        }
        file = files.values.last()
        val types = TypeRegistry.newBuilder().add(files.values.flatMap { it.messageTypes }).build()
        parser = JsonFormat.parser().usingTypeRegistry(types)
        printer = JsonFormat.printer().usingTypeRegistry(types).omittingInsignificantWhitespace()
    }

    internal fun bind(service: String, tool: Tool): ProtoRpc {
        val method = file.findServiceByName(service).findMethodByName(tool.name)
        return ProtoRpc(tool, method, parser, printer)
    }
}

class ProtoRpc internal constructor(
    val tool: Tool,
    private val method: MethodDescriptor,
    private val parser: JsonFormat.Parser,
    private val printer: JsonFormat.Printer,
) {
    /** Use protobuf bytes as the boundary between canonical ProtoJSON and Wire's Kotlin types. */
    suspend fun <I : Any, O : Any> call(
        request: CallToolRequest,
        input: ProtoAdapter<I>,
        output: ProtoAdapter<O>,
        invoke: suspend (I) -> O,
    ): CallToolResult = asToolResult {
        val builder = DynamicMessage.newBuilder(method.inputType)
        parser.merge(request.arguments?.toString() ?: "{}", builder)
        val response = invoke(input.decode(builder.build().toByteArray()))
        val message = DynamicMessage.parseFrom(method.outputType, output.encode(response))
        CallToolResult(content = listOf(TextContent(printer.print(message))))
    }
}
