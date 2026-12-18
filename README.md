# protoc-gen-kotlin-mcp

Generate [Kotlin MCP SDK](https://github.com/modelcontextprotocol/kotlin-sdk) tools for gRPC services. The [Wire compiler](https://square.github.io/wire/wire_compiler/) generates Kotlin messages and client interfaces. This Kotlin/JVM `protoc` plugin adds a server wrapper for each service, following the [Go plugin](https://github.com/stablekernel/protoc-gen-go-mcp).

## Run the example

Install JDK 17. The Gradle wrapper downloads the compiler, `protoc` and library dependencies. Run these commands from the repository root on macOS or Linux.

```sh
./gradlew clean build installDist
build/install/protoc-gen-kotlin-mcp/bin/protoc-gen-kotlin-mcp --version
```

Point an MCP client at the installed executable. Replace `/absolute/path/to/protoc-gen-kotlin-mcp` with the checkout location.

```json
{
  "mcpServers": {
    "vibe": {
      "command": "/absolute/path/to/protoc-gen-kotlin-mcp/mcp-proto/build/install/mcp-vibe/bin/mcp-vibe"
    }
  }
}
```

The executable speaks MCP on stdin and stdout. It starts a private gRPC backend on an ephemeral loopback port and shuts it down on EOF. Call `SetVibe` with `{"vibe":"chill"}`, then call `GetVibe` with `{}`. The second call returns a text block containing `{"vibe":"chill"}`.

To share state across MCP sessions, run `grpc-server/build/install/grpc-server/bin/grpc-server` separately and set `VIBE_GRPC_URL=http://127.0.0.1:2345` in the MCP client's environment. The standalone backend also runs via `docker compose -f grpc-server/docker-compose.yml up --build` after `installDist`. Use HTTPS for TLS endpoints. The example uses HTTP/2 prior knowledge for plaintext endpoints.

Both programs compile the same [example.proto](protos/example/v1/example.proto), imported verbatim from [stablekernel/protoc-gen-go-mcp at 9e072f9](https://github.com/stablekernel/protoc-gen-go-mcp/blob/9e072f9052fd8d5e2a17973864af09742338d278/examples/protos/example.proto). The `go_package` option is part of that file. The build runs entirely on the JVM with native `protoc` and gRPC code generation tools.

## Generate bindings for another service

1. Build the plugin with `./gradlew :installDist`. Keep the installed `bin` and `lib` directories together.
2. Configure Wire to generate Kotlin clients from your proto source directory with `kotlin { rpcRole = "client" }`. Use the default client suffix and one client per service.
3. Run the plugin on the same proto files. The manual command below uses a local `protoc` with proto3 optional support. The [example build](mcp-proto/build.gradle.kts) automates both generators and removes the default Java output from this module.

```sh
mkdir -p build/generated/mcp
protoc -I protos \
  --plugin=protoc-gen-kotlin-mcp="$PWD/build/install/protoc-gen-kotlin-mcp/bin/protoc-gen-kotlin-mcp" \
  --kotlin-mcp_out=build/generated/mcp \
  example/v1/example.proto
```

4. Add the output directory to your Kotlin source set. Compile against `implementation(project(":mcp-runtime"))` in this build. For another Gradle build, use `includeBuild("/path/to/protoc-gen-kotlin-mcp")` in `settings.gradle.kts` and `implementation("com.stablekernel:mcp-runtime:1.0-SNAPSHOT")` in the consuming module. The runtime exposes the Wire gRPC client and MCP server SDK dependencies.

Each selected file with services produces one `<FirstService>MCPServer.kt` containing all its service wrappers. Imports supply types. Wire's package precedence is `wire_package`, `java_package`, then the proto package. The generated code takes an existing Wire client and an SDK server with tools enabled. The application owns the endpoint, credentials and transport.

```kotlin
val server = Server(
    Implementation(name = "vibe", version = "1.0"),
    ServerOptions(ServerCapabilities(tools = ServerCapabilities.Tools())),
)
val tools = VibeServiceMCPServer(GrpcVibeServiceClient(grpc), server)
tools.registerDefaultTools()
```

To expose only one RPC, replace the final line with a single registration. This also lets you disambiguate services with overlapping method names.

```kotlin
tools.registerTool(tools.getVibeTool().copy(name = "ReadVibe"), tools::getVibeHandler)
```

See the [stdio entry point](mcp-proto/src/main/kotlin/com/stablekernel/vibe/Main.kt) for imports, connection setup and shutdown. The generated wrapper can also register tools on an SDK server hosted over HTTP.

## Tool contract

- Each unary RPC becomes a tool named after the method. Client, server and bidirectional streams are skipped. Use an object-shaped request message for MCP.
- RPC and field comments become descriptions. A method without a comment gets a description derived from its name.
- Arguments are the top-level request fields using [ProtoJSON](https://protobuf.dev/programming-guides/json/) names, including explicit `json_name` values. Enums use names, bytes use base64, and 64-bit integers accept numbers or decimal strings. Non-finite floating point values use `"NaN"`, `"Infinity"` or `"-Infinity"`.
- The generated schema describes maps, arrays, nested and recursive messages, oneofs, presence and well-known types. Registration validates arguments before the handler runs. The Kotlin SDK's `ToolSchema` omits the root `additionalProperties` keyword from `tools/list`. The runtime retains the full schema and rejects unknown fields in ordinary requests.
- Each generated file embeds its compressed protobuf descriptors and imports. The runtime uses protobuf's `JsonFormat` for JSON conversion and Wire adapters for typed calls. An `Any` payload must use a message type available in those descriptors.
- A successful call returns one JSON text block. Unset proto3 implicit defaults are omitted. Invalid arguments and gRPC failures return `isError: true` with a diagnostic. Coroutine cancellation propagates.

## Development

```sh
./scripts/generateProtos.sh
./gradlew test
./gradlew distZip
```

The script regenerates the example under the modules' `build/generated` directories. Gradle also runs generation automatically before compilation. Tests compile a multi-service fixture and launch the installed example with a Kotlin SDK client over stdio against a real gRPC backend.

To debug generation, run the manual `protoc` command with `JAVA_OPTS="-agentlib:jdwp=transport=dt_socket,server=y,suspend=y,address=127.0.0.1:5005,quiet=y"` in its environment and attach a JVM debugger on port 5005. Keep plugin diagnostics on stderr because stdout carries the binary `CodeGeneratorResponse`.
