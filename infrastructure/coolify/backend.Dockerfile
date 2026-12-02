# syntax=docker/dockerfile:1.20
# Author: Tinashe K
FROM maven:3.9.11-eclipse-temurin-21 AS build
WORKDIR /workspace
COPY pom.xml ./
COPY --parents libraries/*/pom.xml services/*/pom.xml ./
COPY --parents libraries/*/src/main/ ./
ARG SERVICE
COPY services/${SERVICE}/src/main/ services/${SERVICE}/src/main/
RUN --mount=type=cache,target=/root/.m2,sharing=locked \
    mvn -B -ntp -pl services/${SERVICE} -am -Dmaven.test.skip=true package

FROM eclipse-temurin:21-jre
RUN apt-get update && apt-get install -y --no-install-recommends curl fonts-dejavu-core && rm -rf /var/lib/apt/lists/*
ARG SERVICE
WORKDIR /app
COPY --from=build /workspace/services/${SERVICE}/target/${SERVICE}-*.jar /app/service.jar
USER 10001:10001
ENTRYPOINT ["java", "-jar", "/app/service.jar"]
