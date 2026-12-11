# syntax=docker/dockerfile:1
# ONE Dockerfile for all six services. Which one is built is a build argument:
#   docker build --build-arg SERVICE=booking-service -t bookkaro-booking-service backend
# (docker-compose.yml and the CI pipeline pass it for you.)
ARG SERVICE=booking-service

# ---------- build stage: compile with Maven ----------
# --platform=$BUILDPLATFORM: compile on the build machine's own CPU even when the image is for ARM (Oracle's free
# servers). Java bytecode runs everywhere, so only the small runtime stage below is per-architecture.
FROM --platform=$BUILDPLATFORM maven:3.9-eclipse-temurin-21 AS build
ARG SERVICE
WORKDIR /src
COPY . .
# -pl = only this service, -am = "also make" the libraries it needs (common, contracts).
# The cache mount keeps ~/.m2 between builds, so dependencies download only once.
RUN --mount=type=cache,target=/root/.m2 mvn -B -q -DskipTests -pl services/${SERVICE} -am package \
    && cp services/${SERVICE}/target/${SERVICE}.jar /app.jar

# ---------- runtime stage: small JRE image, non-root user ----------
FROM eclipse-temurin:21-jre
WORKDIR /app
# Fixed numeric UID: Kubernetes "runAsNonRoot" can only verify numeric users.
RUN groupadd --system --gid 10001 bookkaro && useradd --system --uid 10001 --gid bookkaro bookkaro
COPY --from=build /app.jar app.jar
USER 10001
# MaxRAMPercentage: size the heap from the container memory limit, not the host's RAM.
# SerialGC: the smallest-footprint collector - right for small containers (one or two CPUs, < 1 GB).
# (Faster starts would be possible with CDS - a class archive made at build time - see docs/PRODUCTION_EXPLAINED.md.
#  We keep the plain "java -jar" here: simpler to read and debug while learning.)
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+UseSerialGC -XX:TieredStopAtLevel=1"
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
