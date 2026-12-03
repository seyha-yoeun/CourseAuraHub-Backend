FROM maven:3.9.9-eclipse-temurin-21-alpine AS builder

WORKDIR /app

COPY pom.xml .
RUN mvn dependency:go-offline -B
COPY src ./src
RUN mvn clean package -DskipTests -B

FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
# Java needs these to shape Khmer text for certificates
RUN apk add --no-cache fontconfig freetype ttf-dejavu
# FFmpeg transcodes lesson videos to HLS when app.video.transcoding-enabled is on
RUN apk add --no-cache ffmpeg
RUN addgroup -S appgroup && adduser -S appuser -G appgroup
COPY --from=builder /app/target/*.jar app.jar
RUN chown -R appuser:appgroup /app
USER appuser
EXPOSE 8080
# 8081 is the management port (health checks, metrics): reachable inside the container and by the platform's
# private network, never published to the internet
HEALTHCHECK --interval=30s --timeout=5s --start-period=90s --retries=3 \
    CMD wget -q -O /dev/null "http://localhost:${MANAGEMENT_PORT:-8081}/actuator/health/liveness" || exit 1
ENTRYPOINT ["java", "-XX:+UseContainerSupport", "-XX:MaxRAMPercentage=75.0", "-jar", "app.jar"]
