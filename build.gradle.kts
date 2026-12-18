import com.google.protobuf.gradle.remove

plugins {
    application
    alias(libs.plugins.kotlin)
    alias(libs.plugins.protobuf)
    alias(libs.plugins.wire) apply false
}

allprojects {
    group = "com.stablekernel"
    version = providers.gradleProperty("version").getOrElse("1.0-SNAPSHOT")

    tasks.withType<Test>().configureEach { useJUnitPlatform() }
}

kotlin { jvmToolchain(17) }
application { mainClass.set("com.stablekernel.mcp.MainKt") }

dependencies {
    implementation(libs.protobuf.java)
    implementation(libs.kotlinpoet)
    implementation(libs.json)
    testImplementation(kotlin("test"))
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.jar {
    manifest.attributes["Implementation-Version"] = project.version
}

// Build the test fixture exactly as protoc sees it, including imports and comments.
protobuf {
    protoc { artifact = "com.google.protobuf:protoc:${libs.versions.protobuf.get()}" }
    generateProtoTasks {
        ofSourceSet("test").configureEach {
            builtins { remove("java") }
            generateDescriptorSet = true
            descriptorSetOptions.includeImports = true
            descriptorSetOptions.includeSourceInfo = true
        }
    }
}

tasks.processTestResources {
    dependsOn("generateTestProto")
    from(layout.buildDirectory.file("generated/sources/proto/test/descriptor_set.desc"))
}
