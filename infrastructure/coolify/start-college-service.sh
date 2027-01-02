#!/bin/sh
# Author: Tinashe K
set -eu
while IFS= read -r setting || [ -n "$setting" ]; do
    export "$setting"
done < /run/emhare/service.env
if [ -d /run/registration-secret ]; then
    IFS= read -r SPRING_DATA_REDIS_PASSWORD < /run/registration-secret/password
    test -n "$SPRING_DATA_REDIS_PASSWORD"
    export SPRING_DATA_REDIS_PASSWORD
    export SPRING_DATA_REDIS_HOST=emhare-registration-valkey
    export SPRING_DATA_REDIS_PORT=6379
fi
# Coolify injects both empty variables and unresolved build arguments at runtime.
# The image file and OCI label share the same source even during a handoff.
IFS= read -r EMHARE_SOURCE_REVISION < /app/image-revision
export EMHARE_SOURCE_REVISION
# Micrometer publishes independently of OTEL_SDK_DISABLED. Distinguish overlapping workers.
export MANAGEMENT_OTLP_METRICS_EXPORT_URL="${MANAGEMENT_OTLP_METRICS_EXPORT_URL:-http://emhare-metrics:9090/api/v1/otlp/v1/metrics}"
export OTEL_RESOURCE_ATTRIBUTES="${OTEL_RESOURCE_ATTRIBUTES:-service.instance.id=$HOSTNAME}"
if [ -n "${EMHARE_COLLEGE_HOSTNAME:-}" ]; then
    export EUREKA_INSTANCE_HOSTNAME="$EMHARE_COLLEGE_HOSTNAME"
    export EUREKA_PREFER_IP_ADDRESS=false
fi
exec java -jar /app/service.jar "$@"
