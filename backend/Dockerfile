# ONE Dockerfile for the six services AND the gateway. Which one ends up in the image is a build argument:
#   docker build --build-arg SERVICE=booking-service -t bookkaro-booking-service backend
# (docker-compose.yml and the CI pipeline pass it for you.)

# ---------- build stage: compile with Maven ----------
# --platform=$BUILDPLATFORM: compile on the build machine's own CPU even when the image is for ARM (Oracle's free
# servers). Java bytecode runs everywhere, so only the small runtime stage below is per-architecture.
#
# BUILD ONCE, NOT SEVEN TIMES. This stage does not depend on SERVICE, so when docker compose builds all seven
# images, Docker sees seven IDENTICAL build stages and runs Maven only ONCE (it compiles every module, -T 1C = one
# thread per CPU core). Each image then copies its own jar out of that one result.
# CI builds a single image per machine, so it passes MAVEN_SCOPE="-pl services/<name> -am" to compile only that one.
FROM --platform=$BUILDPLATFORM maven:3.9-eclipse-temurin-21 AS build
ARG MAVEN_SCOPE=""
WORKDIR /src
COPY . .
# The cache mount keeps ~/.m2 between builds, so dependencies download only once.
RUN --mount=type=cache,target=/root/.m2 mvn -B -q -T 1C -DskipTests ${MAVEN_SCOPE} package

# ---------- runtime stage: small JRE image, non-root user ----------
FROM eclipse-temurin:21-jre
ARG SERVICE=booking-service
WORKDIR /app
# Fixed numeric UID: Kubernetes "runAsNonRoot" can only verify numeric users.
RUN groupadd --system --gid 10001 bookkaro && useradd --system --uid 10001 --gid bookkaro bookkaro
COPY --from=build /src/services/${SERVICE}/target/${SERVICE}.jar app.jar
USER 10001
# MaxRAMPercentage: size the heap from the container memory limit, not the host's RAM.
# SerialGC: the smallest-footprint collector - right for small containers (one or two CPUs, < 1 GB).
# (Faster starts would be possible with CDS - a class archive made at build time - see docs/PRODUCTION_EXPLAINED.md.
#  We keep the plain "java -jar" here: simpler to read and debug while learning.)
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+UseSerialGC -XX:TieredStopAtLevel=1"
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
