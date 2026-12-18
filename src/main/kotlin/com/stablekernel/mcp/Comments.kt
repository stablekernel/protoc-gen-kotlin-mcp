package com.stablekernel.mcp

import com.google.protobuf.DescriptorProtos.DescriptorProto
import com.google.protobuf.DescriptorProtos.FileDescriptorProto
import com.google.protobuf.DescriptorProtos.ServiceDescriptorProto
import com.google.protobuf.Descriptors.Descriptor
import com.google.protobuf.Descriptors.EnumDescriptor
import com.google.protobuf.Descriptors.FieldDescriptor
import com.google.protobuf.Descriptors.MethodDescriptor

/** SourceCodeInfo identifies declarations by alternating field numbers and list indices. */
internal class Comments(files: List<FileDescriptorProto>) {
    private val locations = files.associate { file ->
        file.name to file.sourceCodeInfo.locationList
            .filter { it.hasLeadingComments() }
            .associate { it.pathList to it.leadingComments.trim().replace(Regex("\\s+"), " ") }
    }

    private fun Descriptor.path(): List<Int> = containingType?.let {
        it.path() + listOf(DescriptorProto.NESTED_TYPE_FIELD_NUMBER, index)
    } ?: listOf(FileDescriptorProto.MESSAGE_TYPE_FIELD_NUMBER, index)

    operator fun get(type: Descriptor) = locations[type.file.name]?.get(type.path())

    operator fun get(field: FieldDescriptor): String? {
        val path = field.containingType.path() + listOf(DescriptorProto.FIELD_FIELD_NUMBER, field.index)
        return locations[field.file.name]?.get(path)
    }

    operator fun get(type: EnumDescriptor): String? {
        val path = type.containingType?.let {
            it.path() + listOf(DescriptorProto.ENUM_TYPE_FIELD_NUMBER, type.index)
        } ?: listOf(FileDescriptorProto.ENUM_TYPE_FIELD_NUMBER, type.index)
        return locations[type.file.name]?.get(path)
    }

    operator fun get(method: MethodDescriptor): String {
        val path = listOf(
            FileDescriptorProto.SERVICE_FIELD_NUMBER, method.service.index,
            ServiceDescriptorProto.METHOD_FIELD_NUMBER, method.index,
        )
        return locations[method.file.name]?.get(path).orEmpty().ifBlank {
            method.name.replace(Regex("(?<=[a-z])(?=[A-Z])|(?<=\\D)(?=\\d)|(?<=\\d)(?=\\D)"), " ")
        }
    }
}
