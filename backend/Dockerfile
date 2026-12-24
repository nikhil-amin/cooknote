# syntax=docker/dockerfile:1

# ---- build ----
FROM eclipse-temurin:25-jdk AS build
WORKDIR /workspace
COPY .mvn .mvn
COPY mvnw pom.xml ./
RUN --mount=type=cache,target=/root/.m2 ./mvnw -B -q dependency:go-offline
COPY src src
RUN --mount=type=cache,target=/root/.m2 ./mvnw -B -q -DskipTests package \
    && cp target/cooknote-backend-*.jar /workspace/app.jar \
    && java -Djarmode=tools -jar /workspace/app.jar extract --layers --launcher --destination /workspace/extracted \
    && java -Djarmode=tools -jar /workspace/app.jar extract --destination /workspace/plain

# ---- lambda ----
# Production on AWS Lambda (decision 0026). deploy/serverless/build-image.sh builds this stage, makes the
# Java start-up cache with it and adds the cache. Ordinary jar files, because the cache doesn't work with
# Spring Boot's unpacked layers and launcher.
FROM eclipse-temurin:25-jre AS lambda
# AWS Lambda Web Adapter: turns Lambda events into HTTP requests for the app.
COPY --from=public.ecr.aws/awsguru/aws-lambda-adapter:1.1.0 /lambda-adapter /opt/extensions/lambda-adapter
# Lambda runs the image as a user of its own, so everything must be readable by everybody.
COPY --from=build /workspace/plain /app
WORKDIR /app
ENV JAVA_TOOL_OPTIONS="--enable-native-access=ALL-UNNAMED -XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError"
EXPOSE 8080
ENTRYPOINT ["java", "-XX:+UseSerialGC", "-jar", "/app/app.jar"]

# ---- run ----
# Ubuntu-based, so glibc is there for the bundled WebP native library (Alpine would not work).
FROM eclipse-temurin:25-jre
RUN groupadd --system app && useradd --system --gid app --home /app app \
    && mkdir -p /app/data/photos && chown -R app:app /app
WORKDIR /app
COPY --from=build --chown=app:app /workspace/extracted/dependencies/ ./
COPY --from=build --chown=app:app /workspace/extracted/spring-boot-loader/ ./
COPY --from=build --chown=app:app /workspace/extracted/snapshot-dependencies/ ./
COPY --from=build --chown=app:app /workspace/extracted/application/ ./
USER app
ENV JAVA_TOOL_OPTIONS="--enable-native-access=ALL-UNNAMED -XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError"
EXPOSE 8080
# No curl in the image, so the check opens the port with bash.
HEALTHCHECK --interval=10s --timeout=3s --start-period=60s --retries=5 \
  CMD ["bash", "-c", "exec 3<>/dev/tcp/127.0.0.1/8080 && printf 'GET /api/v1/status HTTP/1.0\\r\\n\\r\\n' >&3 && head -n1 <&3 | grep -q ' 200 '"]
ENTRYPOINT ["java", "org.springframework.boot.loader.launch.JarLauncher"]
