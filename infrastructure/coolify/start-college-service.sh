#!/bin/sh
# Author: Tinashe K
set -eu
while IFS= read -r setting || [ -n "$setting" ]; do
    export "$setting"
done < /run/emhare/service.env
if [ -n "${EMHARE_COLLEGE_HOSTNAME:-}" ]; then
    export EUREKA_INSTANCE_HOSTNAME="$EMHARE_COLLEGE_HOSTNAME"
    export EUREKA_PREFER_IP_ADDRESS=false
fi
exec java -jar /app/service.jar "$@"
