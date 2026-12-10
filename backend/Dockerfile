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

# ---------- runtime stage: small JRE image, non-root user, CDS for a fast start ----------
FROM eclipse-temurin:21-jre
WORKDIR /app
# Fixed numeric UID: Kubernetes "runAsNonRoot" can only verify numeric users.
RUN groupadd --system --gid 10001 bookkaro && useradd --system --uid 10001 --gid bookkaro bookkaro
# MaxRAMPercentage: size the heap from the container memory limit, not the host's RAM.
# SerialGC: the smallest-footprint collector - right for small containers (one or two CPUs, < 1 GB).
# (Set BEFORE the training run below: the CDS archive is only used when the JVM flags match.)
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+UseSerialGC -XX:TieredStopAtLevel=1"
COPY --from=build /app.jar /tmp/app.jar
# CDS = Class Data Sharing: start the app ONCE while building the image, save every class it loaded into
# app.jsa, and load that file at every real start. Roughly 30-40% faster startup and less memory per JVM -
# it matters on a 2-CPU server where a deploy starts several services at once.
#   1. extract: the jar becomes application/app.jar + application/lib/ (CDS needs plain jars, not a fat jar)
#   2. training run: start Spring, stop right after the context is built (spring.context.exit=onRefresh).
#      No database, Kafka or Redis exist during a build, so everything that would connect at startup is
#      switched off for this one run only. If the run fails, the image still works, just without CDS.
RUN java -Djarmode=tools -jar /tmp/app.jar extract --destination /app/application && rm /tmp/app.jar \
    && (java -XX:ArchiveClassesAtExit=/app/application/app.jsa \
          -Dspring.context.exit=onRefresh -Dbookkaro.demo.enabled=false \
          -Dspring.flyway.enabled=false -Dspring.jpa.hibernate.ddl-auto=none \
          -Dspring.jpa.properties.hibernate.boot.allow_jdbc_metadata_access=false \
          -Dspring.jpa.database-platform=org.hibernate.dialect.PostgreSQLDialect \
          -Dspring.kafka.admin.auto-create=false -Dspring.ai.vectorstore.pgvector.initialize-schema=false \
          -Xlog:cds=off -Xlog:cds+dynamic=off \
          -jar /app/application/app.jar > /tmp/cds-training.log 2>&1 \
        || { echo "WARNING: CDS training run failed, image starts without CDS"; tail -30 /tmp/cds-training.log; rm -f /app/application/app.jsa; }) \
    && rm -f /tmp/cds-training.log && chown -R root:root /app && chmod -R a+rX /app
USER 10001
# Use the archive when it exists. "exec" makes Java PID 1, so it receives Kubernetes' SIGTERM (graceful shutdown).
ENTRYPOINT ["sh", "-c", "if [ -f /app/application/app.jsa ]; then exec java -XX:SharedArchiveFile=/app/application/app.jsa -jar /app/application/app.jar; else exec java -jar /app/application/app.jar; fi"]
