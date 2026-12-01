# Author: Tinashe K
FROM postgres:18
COPY --chmod=755 infrastructure/coolify/init-service-databases.sh /docker-entrypoint-initdb.d/10-emhare.sh
