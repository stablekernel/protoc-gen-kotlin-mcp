package com.stablekernel.mcp

import com.google.protobuf.DescriptorProtos.FileDescriptorSet
import com.google.protobuf.Descriptors.FileDescriptor
import com.google.protobuf.compiler.PluginProtos.CodeGeneratorRequest
import com.google.protobuf.compiler.PluginProtos.CodeGeneratorResponse.Feature
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GeneratorTest {
    private val protos = javaClass.getResourceAsStream("/descriptor_set.desc")!!.use {
        FileDescriptorSet.parseFrom(it).fileList
    }

    private fun request(vararg targets: String) = CodeGeneratorRequest.newBuilder()
        .addAllProtoFile(protos)
        .addAllFileToGenerate(targets.asList())
        .build()

    @Test
    fun generatesOnlySelectedServicesAndUnaryMethods() {
        val request = request("services.proto", "payload.proto")
        val response = generate(request)
        assertEquals(response, generate(request))
        assertTrue(response.supportedFeatures and Feature.FEATURE_PROTO3_OPTIONAL.number.toLong() != 0L)
        val file = response.fileList.single()
        assertEquals("example/api/DirectoryMCPServer.kt", file.name)
        assertContains(file.content, "class DirectoryMCPServer")
        assertContains(file.content, "class ArchiveMCPServer")
        assertContains(file.content, "import example.`data`.Envelope")
        assertContains(file.content, "Envelope.Request.ADAPTER")
        assertContains(file.content, "ProtoAdapter.EMPTY")
        assertContains(file.content, "Find User 2")
        assertContains(file.content, "client.FindUser2().execute(it)")
        listOf("Watch", "Upload", "Chat").forEach { assertFalse(it in file.content) }

        // services.proto is present in the descriptor graph but is not a generation target.
        assertTrue(generate(request("payload.proto")).fileList.isEmpty())
    }

    @Test
    fun rejectsUnsupportedOptions() {
        val request = request("services.proto").toBuilder().setParameter("unknown=on").build()
        assertFailsWith<IllegalArgumentException> { generate(request) }
    }

    @Test
    fun buildsRecursiveSchemaWithJsonNamesAndImports() {
        val files = mutableMapOf<String, FileDescriptor>()
        for (proto in protos) {
            files[proto.name] = FileDescriptor.buildFrom(proto, proto.dependencyList.map(files::getValue).toTypedArray())
        }
        val type = files.getValue("services.proto").services.first().methods.first().inputType
        val schema = InputSchema(Comments(protos)).build(type)
        val properties = schema.getValue("properties").jsonObject
        fun field(name: String) = properties.getValue(name).jsonObject
        assertEquals(JsonPrimitive("object"), schema["type"])
        assertEquals(JsonPrimitive(false), schema["additionalProperties"])
        assertFalse("required" in schema)
        assertFalse("user_id" in properties)
        assertContains(field("userID").getValue("description").toString(), "\$dollar")
        assertContains(field("email").getValue("description").toString(), "oneof")
        assertFalse("description" in field("size"))
        assertEquals(JsonArray(listOf("integer", "string").map(::JsonPrimitive)), field("size")["type"])
        assertEquals(JsonPrimitive(0), field("size")["minimum"])
        val labels = field("labels").getValue("additionalProperties").jsonObject
        assertEquals(JsonArray(listOf("UNSET", "OPEN").map(::JsonPrimitive)), labels["enum"])
        assertEquals(JsonPrimitive("date-time"), field("createdAt")["format"])
        assertEquals(JsonPrimitive("base64"), field("bytes")["contentEncoding"])
        assertFalse("additionalProperties" in field("metadata"))
        assertEquals(JsonArray(listOf(JsonPrimitive("@type"))), field("payload")["required"])
        assertEquals(setOf(type.fullName), schema.getValue("\$defs").jsonObject.keys)
        val child = field("children").getValue("items").jsonObject
        assertEquals(JsonPrimitive("#/\$defs/${type.fullName}"), child["\$ref"])
    }
}
