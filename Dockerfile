# syntax=docker/dockerfile:1

# ---- Build: Gradle wrapper on JDK 17 ----
FROM eclipse-temurin:17-jdk-jammy AS build
WORKDIR /workspace

# Dependencies first so they stay cached while only the source changes
COPY gradlew settings.gradle build.gradle ./
COPY gradle ./gradle
RUN chmod +x gradlew && ./gradlew --no-daemon dependencies > /dev/null

# Only tracked sources; .dockerignore keeps the local application.properties (real secrets) out
COPY src/main ./src/main
RUN ./gradlew --no-daemon bootJar -x test \
 && cp build/libs/*-SNAPSHOT.jar /workspace/app.jar

# ---- Runtime: JRE only, non-root ----
FROM eclipse-temurin:17-jre-jammy
WORKDIR /app

RUN groupadd --system --gid 1001 gatherly \
 && useradd --system --uid 1001 --gid gatherly --home-dir /app --shell /usr/sbin/nologin gatherly \
 && mkdir -p /app/images /app/tmp \
 && chown -R gatherly:gatherly /app

COPY --from=build --chown=gatherly:gatherly /workspace/app.jar /app/app.jar

USER gatherly

ENV SPRING_PROFILES_ACTIVE=prod \
    SERVER_PORT=9698 \
    IMAGE_DIR=/app/images \
    TZ=Asia/Seoul \
    JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -Djava.io.tmpdir=/app/tmp -Djava.awt.headless=true -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -Dstderr.encoding=UTF-8"

# Uploaded images (mount a volume); /app/tmp holds multipart temp files and Tomcat's work dir
VOLUME ["/app/images"]
EXPOSE 9698

HEALTHCHECK --interval=15s --timeout=3s --start-period=60s --retries=5 \
  CMD bash -c '</dev/tcp/127.0.0.1/${SERVER_PORT}' || exit 1

# Exec form: java is PID 1 and receives SIGTERM directly, so Spring's graceful shutdown runs
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
