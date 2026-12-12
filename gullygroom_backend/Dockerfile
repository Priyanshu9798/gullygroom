# ==============================================================================
# GullyGroom Backend — Production Multi-Stage Dockerfile
# Compatible with Zoho Catalyst AppSail, AWS ECS/App Runner, Render, or VPS.
# ==============================================================================

FROM eclipse-temurin:21-jdk-alpine AS build
WORKDIR /workspace

COPY mvnw pom.xml ./
COPY .mvn .mvn
RUN chmod +x mvnw && ./mvnw -B -ntp dependency:go-offline

COPY src src
RUN ./mvnw -B -ntp package -DskipTests

FROM eclipse-temurin:21-jre-alpine AS runtime
WORKDIR /app

RUN addgroup -S gullygroom && adduser -S gullygroom -G gullygroom

COPY --from=build --chown=gullygroom:gullygroom /workspace/target/gullygroom-backend-*.jar /app/app.jar

USER gullygroom

ENV SERVER_PORT=8080
ENV JAVA_OPTS="-XX:+UseContainerSupport -XX:MaxRAMPercentage=75.0 -Djava.security.egd=file:/dev/urandom"

EXPOSE 8080

# exec ensures SIGTERM reaches the JVM directly for Spring Boot graceful shutdown
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]
