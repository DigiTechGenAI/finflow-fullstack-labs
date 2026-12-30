# Runtime image for finflow-api. Build the jar first (./mvnw clean package), exactly as CI does;
# the image build only repackages it, so the image never downloads dependencies or runs tests.

# Stage 1: split the executable jar into layers that change at different speeds.
FROM eclipse-temurin:21.0.13_9-jre-noble AS layers
WORKDIR /build
COPY target/finflow-api-*.jar app.jar
RUN java -Djarmode=tools -jar app.jar extract --layers --launcher --destination extracted

# Stage 2: the runtime image. JRE only, no build tools, no source code.
FROM eclipse-temurin:21.0.13_9-jre-noble
RUN groupadd --system finflow && useradd --system --gid finflow --no-create-home finflow
WORKDIR /app
# Least-changing layer first: a code change rebuilds only the last COPY.
COPY --from=layers /build/extracted/dependencies/ ./
COPY --from=layers /build/extracted/spring-boot-loader/ ./
COPY --from=layers /build/extracted/snapshot-dependencies/ ./
COPY --from=layers /build/extracted/application/ ./
USER finflow
EXPOSE 8080 8081
# Size the heap from the container's memory limit, not from the host's.
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75"
ENTRYPOINT ["java", "org.springframework.boot.loader.launch.JarLauncher"]
