# Author: Tinashe K
ARG POSTGRES_BASE_IMAGE=postgres:18
FROM ${POSTGRES_BASE_IMAGE}
COPY --chmod=755 infrastructure/coolify/init-service-databases.sh /docker-entrypoint-initdb.d/10-emhare.sh
