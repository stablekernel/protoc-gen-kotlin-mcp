pluginManagement {
    repositories {
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories { mavenCentral() }
}

rootProject.name = "protoc-gen-kotlin-mcp"
include("mcp-runtime", "grpc-server", "mcp-proto")
