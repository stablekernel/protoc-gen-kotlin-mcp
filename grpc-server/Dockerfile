FROM eclipse-temurin:17-jre
WORKDIR /app
COPY build/install/grpc-server/ ./
ENV VIBE_GRPC_HOST=0.0.0.0
EXPOSE 2345
ENTRYPOINT ["/app/bin/grpc-server"]
