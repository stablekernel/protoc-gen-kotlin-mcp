package com.stablekernel.mcp

import com.google.protobuf.Descriptors.Descriptor
import com.google.protobuf.Descriptors.FieldDescriptor
import com.google.protobuf.Descriptors.FieldDescriptor.Type
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/** One builder per tool so recursive references are local to its input schema. */
internal class InputSchema(private val comments: Comments) {
    private val active = mutableSetOf<String>()
    private val definitions = linkedMapOf<String, JsonObject>()

    fun build(request: Descriptor): JsonObject {
        val schema = message(request)
        val root = definitions[request.fullName] ?: schema
        require(root["type"] == JsonPrimitive("object")) {
            "MCP tools require an object input. Wrap ${request.fullName} in a request message."
        }
        return buildJsonObject {
            root.forEach { (key, value) -> put(key, value) }
            if (definitions.isNotEmpty()) put("\$defs", JsonObject(definitions))
        }
    }

    private fun message(type: Descriptor): JsonObject {
        wellKnown(type.fullName)?.let { return it }
        val name = type.fullName
        if (!active.add(name)) {
            definitions[name] = JsonObject(emptyMap())
            return reference(name)
        }
        val schema = buildJsonObject {
            put("type", "object")
            put("additionalProperties", false)
            putJsonObject("properties") {
                for (field in type.fields) put(field.jsonName, property(field))
            }
            val required = type.fields.filter { it.isRequired }
            if (required.isNotEmpty()) put("required", strings(required.map { it.jsonName }))
            comments[type]?.let { put("description", it) }
        }
        active.remove(name)
        if (name !in definitions) return schema
        definitions[name] = schema
        return reference(name)
    }

    private fun reference(name: String) = buildJsonObject { put("\$ref", "#/\$defs/$name") }

    private fun property(field: FieldDescriptor): JsonObject = buildJsonObject {
        when {
            field.isMapField -> {
                put("type", "object")
                put("additionalProperties", value(field.messageType.findFieldByNumber(2)))
            }
            field.isRepeated -> {
                put("type", "array")
                put("items", value(field))
            }
            else -> value(field).forEach { (key, value) -> put(key, value) }
        }
        val note = field.realContainingOneof?.let {
            "Part of the \"${it.name}\" oneof. At most one of its fields may be set."
        }
        val description = listOfNotNull(comments[field], note).joinToString(" ")
        if (description.isNotBlank()) put("description", description)
    }

    private fun value(field: FieldDescriptor): JsonObject = when (field.type) {
        Type.MESSAGE, Type.GROUP -> message(field.messageType)
        Type.ENUM -> buildJsonObject {
            put("type", "string")
            put("enum", strings(field.enumType.values.map { it.name }))
            comments[field.enumType]?.let { put("description", it) }
        }
        else -> scalar(field.type)
    }

    private fun scalar(type: Type): JsonObject = buildJsonObject {
        when (type) {
            Type.BOOL -> put("type", "boolean")
            Type.STRING -> put("type", "string")
            Type.BYTES -> {
                put("type", "string")
                put("contentEncoding", "base64")
            }
            Type.DOUBLE, Type.FLOAT -> put("anyOf", JsonArray(listOf(
                buildJsonObject { put("type", "number") },
                buildJsonObject {
                    put("type", "string")
                    put("enum", strings(listOf("NaN", "Infinity", "-Infinity")))
                },
            )))
            Type.INT32, Type.SINT32, Type.SFIXED32, Type.UINT32, Type.FIXED32 -> put("type", "integer")
            Type.INT64, Type.SINT64, Type.SFIXED64, Type.UINT64, Type.FIXED64 ->
                put("type", strings(listOf("integer", "string")))
            else -> error("Expected a scalar, got $type")
        }
        if (type in setOf(Type.UINT32, Type.UINT64, Type.FIXED32, Type.FIXED64)) put("minimum", 0)
    }

    private fun wellKnown(name: String): JsonObject? = when (name) {
        "google.protobuf.Timestamp" -> buildJsonObject {
            put("type", "string")
            put("format", "date-time")
        }
        "google.protobuf.Duration", "google.protobuf.FieldMask" -> scalar(Type.STRING)
        "google.protobuf.Struct" -> buildJsonObject { put("type", "object") }
        "google.protobuf.ListValue" -> buildJsonObject { put("type", "array") }
        "google.protobuf.Value" -> JsonObject(emptyMap())
        "google.protobuf.Any" -> buildJsonObject {
            put("type", "object")
            putJsonObject("properties") { put("@type", scalar(Type.STRING)) }
            put("required", strings(listOf("@type")))
        }
        "google.protobuf.DoubleValue" -> scalar(Type.DOUBLE)
        "google.protobuf.FloatValue" -> scalar(Type.FLOAT)
        "google.protobuf.Int64Value" -> scalar(Type.INT64)
        "google.protobuf.UInt64Value" -> scalar(Type.UINT64)
        "google.protobuf.Int32Value" -> scalar(Type.INT32)
        "google.protobuf.UInt32Value" -> scalar(Type.UINT32)
        "google.protobuf.BoolValue" -> scalar(Type.BOOL)
        "google.protobuf.StringValue" -> scalar(Type.STRING)
        "google.protobuf.BytesValue" -> scalar(Type.BYTES)
        else -> null
    }

    private fun strings(items: List<String>) = JsonArray(items.map(::JsonPrimitive))
}
