# Builds any backend module into an image:
#   docker build --build-arg SERVICE=booking-service -t bookkaro-booking-service backend
#
# Locally the jar is compiled inside Docker (stage "build").
# CI compiles it on the runner, where Maven's downloads are cached, and builds the "prebuilt" target
# with app.jar as the whole build context. That way CI never downloads dependencies inside Docker.

# The build stage runs on the build host's architecture; only the runtime stage is per-platform.
FROM --platform=$BUILDPLATFORM maven:3.9-eclipse-temurin-21 AS build
ARG MAVEN_SCOPE=""
WORKDIR /src
COPY . .
RUN --mount=type=cache,target=/root/.m2 mvn -B -q -T 1C -DskipTests ${MAVEN_SCOPE} package

FROM eclipse-temurin:21-jre AS runtime
WORKDIR /app
# numeric UID so Kubernetes can enforce runAsNonRoot
RUN groupadd --system --gid 10001 bookkaro && useradd --system --uid 10001 --gid bookkaro bookkaro
USER 10001
# Heap sized from the container limit; SerialGC and C1-only for small, 1-2 CPU containers.
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+UseSerialGC -XX:TieredStopAtLevel=1"
ENTRYPOINT ["java", "-jar", "/app/app.jar"]

# CI: the jar was built outside Docker
FROM runtime AS prebuilt
COPY app.jar /app/app.jar

# Default: the jar from the build stage (keep this stage last)
FROM runtime AS app
ARG SERVICE=booking-service
COPY --from=build /src/services/${SERVICE}/target/${SERVICE}.jar /app/app.jar
