# syntax=docker/dockerfile:1.20
# Author: Tinashe K
FROM maven:3.9.11-eclipse-temurin-21 AS workspace
WORKDIR /workspace
COPY pom.xml ./
COPY --parents libraries/*/pom.xml services/*/pom.xml ./
# Formatting is checked in developer builds; an image build has no Git checkout. Several service
# builds share the dependency cache (file locks keep them safe) and run beside live Test services,
# so each Maven process has a fixed heap.
ENV MAVEN_OPTS="-Xmx768m"
ENV MAVEN_ARGS="-B -ntp -Dmaven.test.skip=true -Dspotless.check.skip=true -Daether.syncContext.named.factory=file-lock -Daether.syncContext.named.nameMapper=file-gav"

# The shared libraries do not depend on SERVICE, so BuildKit compiles them once per revision
# and every service image of that revision reuses this layer.
FROM workspace AS libraries
COPY --parents libraries/*/src/main/ ./
# The libraries leave the shared cache again, so a service never picks up another revision's copy.
RUN --mount=type=cache,target=/root/.m2,sharing=shared \
    rm -rf /root/.m2/repository/zw/ac/uz/emhare \
 && mvn -pl ".,$(ls -d libraries/*/ | sed 's#/$##' | paste -sd, -)" install \
 && mkdir -p /opt/emhare-libraries/zw/ac/uz \
 && mv /root/.m2/repository/zw/ac/uz/emhare /opt/emhare-libraries/zw/ac/uz/emhare

FROM workspace AS build
COPY --from=libraries /opt/emhare-libraries /opt/emhare-libraries
ARG SERVICE
COPY services/${SERVICE}/src/main/ services/${SERVICE}/src/main/
RUN --mount=type=cache,target=/root/.m2,sharing=shared \
    mvn -Dmaven.repo.local.tail=/opt/emhare-libraries -pl services/${SERVICE} package

FROM eclipse-temurin:21-jre
RUN apt-get update && apt-get install -y --no-install-recommends curl fonts-dejavu-core && rm -rf /var/lib/apt/lists/*
ARG SERVICE
WORKDIR /app
COPY --from=build /workspace/services/${SERVICE}/target/${SERVICE}-*.jar /app/service.jar
USER 10001:10001
ENTRYPOINT ["java", "-jar", "/app/service.jar"]
