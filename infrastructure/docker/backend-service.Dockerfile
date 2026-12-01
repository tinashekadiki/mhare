# syntax=docker/dockerfile:1.7
# Author: Tinashe K
#
# Shared image definition for every Spring Boot service in the Maven reactor.
# The build stage compiles the whole reactor once; BuildKit reuses that stage
# for every service, so `docker compose build` does not rebuild it per image.
# Select the service with the SERVICE build argument (the Maven module name).

FROM maven:3.9.11-eclipse-temurin-21 AS build

WORKDIR /workspace
COPY pom.xml ./
COPY libraries ./libraries
COPY services ./services
RUN --mount=type=cache,target=/root/.m2 \
    mvn -B -q -DskipTests package

FROM eclipse-temurin:21-jre AS runtime

ARG SERVICE
RUN test -n "${SERVICE}" || (echo 'SERVICE build argument is required.' >&2; exit 1)
RUN useradd --create-home --uid 10001 emhare
WORKDIR /app
COPY --from=build /workspace/services/${SERVICE}/target/${SERVICE}-*.jar /app/service.jar
USER emhare
ENTRYPOINT ["java", "-jar", "/app/service.jar"]
