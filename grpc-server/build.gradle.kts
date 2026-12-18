import com.google.protobuf.gradle.id

plugins {
    application
    alias(libs.plugins.kotlin)
    alias(libs.plugins.protobuf)
}

kotlin { jvmToolchain(17) }
application { mainClass.set("com.stablekernel.grpc.server.MainKt") }

dependencies {
    implementation(libs.protobuf.java)
    implementation(libs.grpc.netty)
    implementation(libs.grpc.protobuf)
    implementation(libs.grpc.stub)
    implementation(libs.grpc.kotlin)
}

sourceSets.main { proto.srcDir(rootProject.file("protos")) }

protobuf {
    protoc { artifact = "com.google.protobuf:protoc:${libs.versions.protobuf.get()}" }
    plugins {
        id("grpc") { artifact = "io.grpc:protoc-gen-grpc-java:${libs.versions.grpc.asProvider().get()}" }
        id("grpckt") { artifact = "io.grpc:protoc-gen-grpc-kotlin:${libs.versions.grpc.kotlin.get()}:jdk8@jar" }
    }
    generateProtoTasks {
        all().configureEach {
            plugins {
                id("grpc")
                id("grpckt")
            }
        }
    }
}
