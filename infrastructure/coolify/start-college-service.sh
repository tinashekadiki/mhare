#!/bin/sh
# Author: Tinashe K
set -eu
while IFS= read -r setting || [ -n "$setting" ]; do
    export "$setting"
done < /run/emhare/service.env
# Coolify also exports the unresolved build argument in managed runtime containers.
# Keep logs and Eureka metadata aligned with the revision used to build this image.
if [ -n "${EMHARE_IMAGE_REVISION:-}" ]; then
    export EMHARE_SOURCE_REVISION="$EMHARE_IMAGE_REVISION"
fi
# Micrometer publishes independently of OTEL_SDK_DISABLED. Distinguish overlapping workers.
export MANAGEMENT_OTLP_METRICS_EXPORT_URL="${MANAGEMENT_OTLP_METRICS_EXPORT_URL:-http://emhare-metrics:9090/api/v1/otlp/v1/metrics}"
export OTEL_RESOURCE_ATTRIBUTES="${OTEL_RESOURCE_ATTRIBUTES:-service.instance.id=$HOSTNAME}"
if [ -n "${EMHARE_COLLEGE_HOSTNAME:-}" ]; then
    export EUREKA_INSTANCE_HOSTNAME="$EMHARE_COLLEGE_HOSTNAME"
    export EUREKA_PREFER_IP_ADDRESS=false
fi
exec java -jar /app/service.jar "$@"
