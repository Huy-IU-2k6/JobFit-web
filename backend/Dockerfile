# ==============================================================================
# Stage 1: Build Spring Boot executable JAR with Maven
# ==============================================================================
FROM maven:3.9-eclipse-temurin-21-alpine AS builder
WORKDIR /build

COPY pom.xml .
RUN mvn -B dependency:go-offline

COPY src ./src
RUN mvn -B clean package -DskipTests

# ==============================================================================
# Stage 2: Lightweight JRE runtime image (non-root)
# ==============================================================================
FROM eclipse-temurin:21-jre-alpine AS runtime
WORKDIR /app

RUN addgroup -S jobfit && adduser -S jobfit -G jobfit \
    && mkdir -p /uploads/resumes /logs \
    && chown -R jobfit:jobfit /app /uploads /logs

COPY --from=builder /build/target/*.jar app.jar

USER jobfit
EXPOSE 8080

ENTRYPOINT ["java", "-XX:+UseContainerSupport", "-XX:MaxRAMPercentage=75.0", "-jar", "/app/app.jar"]
