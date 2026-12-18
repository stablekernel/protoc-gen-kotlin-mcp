plugins {
    `java-library`
    alias(libs.plugins.kotlin)
}

kotlin { jvmToolchain(17) }

dependencies {
    api(libs.mcp.server)
    api(libs.wire.client)
    implementation(libs.protobuf.util)
    implementation(libs.schema.validator)
}
