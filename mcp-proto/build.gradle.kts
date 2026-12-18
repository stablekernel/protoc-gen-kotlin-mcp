import com.google.protobuf.gradle.id
import com.google.protobuf.gradle.remove

plugins {
    application
    alias(libs.plugins.kotlin)
    alias(libs.plugins.protobuf)
    alias(libs.plugins.wire)
}

kotlin { jvmToolchain(17) }
application {
    applicationName = "mcp-vibe"
    mainClass.set("com.stablekernel.vibe.MainKt")
}

dependencies {
    implementation(project(":mcp-runtime"))
    implementation(project(":grpc-server"))
    runtimeOnly(libs.slf4j.nop)
    testImplementation(kotlin("test"))
    testImplementation(libs.mcp.client)
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

val protoDir = rootProject.file("protos")
sourceSets.main { proto.srcDir(protoDir) }

wire {
    sourcePath { srcDir(protoDir) }
    kotlin { rpcRole = "client" }
}

val pluginDist = rootProject.layout.buildDirectory.dir("install/protoc-gen-kotlin-mcp")
protobuf {
    protoc { artifact = "com.google.protobuf:protoc:${libs.versions.protobuf.get()}" }
    plugins {
        id("kotlin-mcp") {
            path = pluginDist.get().file("bin/protoc-gen-kotlin-mcp").asFile.absolutePath
        }
    }
    generateProtoTasks {
        all().configureEach {
            dependsOn(":installDist")
            inputs.dir(pluginDist)
            builtins { remove("java") }
            plugins { id("kotlin-mcp") }
        }
    }
}

tasks.test {
    dependsOn(tasks.installDist)
    val installation = layout.buildDirectory.dir("install/mcp-vibe")
    inputs.dir(installation)
    systemProperty("vibe.command", installation.get().file("bin/mcp-vibe").asFile.absolutePath)
}

// Compile the generator's multi-service fixtures as well, without shipping them in mcp-vibe.
// The Wire Gradle plugin only targets main, so invoke the same compiler for the test source set.
val fixtureDir = rootProject.file("src/test/proto")
sourceSets.test { proto.srcDir(fixtureDir) }
val wireCompiler by configurations.creating
dependencies {
    wireCompiler(libs.wire.compiler)
    testImplementation(libs.protobuf.java)
}
val generateTestWire by tasks.registering(JavaExec::class) {
    val output = layout.buildDirectory.dir("generated/source/testWire")
    inputs.dir(fixtureDir)
    outputs.dir(output)
    classpath = wireCompiler
    mainClass.set("com.squareup.wire.WireCompiler")
    args("--proto_path=$fixtureDir", "--kotlin_out=${output.get().asFile}")
}
kotlin.sourceSets.test { kotlin.srcDir(generateTestWire) }
