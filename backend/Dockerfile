# Builds any backend module into an image:
#   docker build --build-arg SERVICE=booking-service -t bookkaro-booking-service backend

# The build stage runs on the build host's architecture; only the runtime stage is per-platform.
# It does not use SERVICE, so a compose build of all services shares one Maven run.
# CI builds one image per job and narrows the build with MAVEN_SCOPE="-pl services/<name> -am".
FROM --platform=$BUILDPLATFORM maven:3.9-eclipse-temurin-21 AS build
ARG MAVEN_SCOPE=""
WORKDIR /src
COPY . .
RUN --mount=type=cache,target=/root/.m2 mvn -B -q -T 1C -DskipTests ${MAVEN_SCOPE} package

FROM eclipse-temurin:21-jre
ARG SERVICE=booking-service
WORKDIR /app
# numeric UID so Kubernetes can enforce runAsNonRoot
RUN groupadd --system --gid 10001 bookkaro && useradd --system --uid 10001 --gid bookkaro bookkaro
COPY --from=build /src/services/${SERVICE}/target/${SERVICE}.jar app.jar
USER 10001
# Heap sized from the container limit; SerialGC and C1-only for small, 1-2 CPU containers.
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+UseSerialGC -XX:TieredStopAtLevel=1"
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
