# syntax=docker/dockerfile:1
# ---------- build stage: compile all modules with Maven ----------
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /src
COPY . .
# The cache mount keeps ~/.m2 between builds, so dependencies download only once.
RUN --mount=type=cache,target=/root/.m2 mvn -B -q -DskipTests package

# ---------- runtime stage: small JRE image, non-root user ----------
FROM eclipse-temurin:21-jre
WORKDIR /app
# Fixed numeric UID: Kubernetes "runAsNonRoot" can only verify numeric users.
RUN groupadd --system --gid 10001 bookkaro && useradd --system --uid 10001 --gid bookkaro bookkaro
COPY --from=build /src/app/bookkaro-app/target/bookkaro.jar app.jar
USER 10001
EXPOSE 8080
# MaxRAMPercentage: size the heap from the container memory limit, not the host's RAM.
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "/app/app.jar"]
