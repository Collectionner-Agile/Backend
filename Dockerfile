# ============================================================================
# Multi-stage Dockerfile for Collectioneer Java Backend
# Stage 1: Build the application using Eclipse Temurin Java 21
# Stage 2: Runtime image with minimal JRE footprint
# ============================================================================

# Stage 1: Build
FROM eclipse-temurin:21-jdk-jammy AS builder
WORKDIR /workspace

# Copy maven wrapper and pom.xml first to take advantage of Docker layer caching
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
# The committed mvnw has Windows line endings, which Linux cannot run.
RUN sed -i 's/\r$//' ./mvnw && chmod +x ./mvnw
RUN ./mvnw dependency:go-offline -B

# Copy source code and build package
COPY src ./src
RUN ./mvnw clean package -DskipTests

# Stage 2: Runtime
FROM eclipse-temurin:21-jre-jammy AS runner
WORKDIR /app

# Run as non-root user for enhanced container security
RUN groupadd -r collectioneer && useradd -r -g collectioneer collectioneer

COPY --from=builder /workspace/target/collectioneer-backend-1.0.0.jar app.jar
RUN chown -R collectioneer:collectioneer /app

USER collectioneer

ENV PORT=8080
# The profile for a hosted PostgreSQL (see docs/deployment); docker-compose overrides it.
ENV SPRING_PROFILES_ACTIVE=supabase

EXPOSE 8080

HEALTHCHECK --interval=30s --timeout=5s --start-period=60s --retries=3 \
  CMD curl -f http://localhost:8080/actuator/health || exit 1

# Leave room beside the heap in the container's memory, and restart rather than limp on without it.
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=70", "-XX:+ExitOnOutOfMemoryError", "-jar", "app.jar"]
