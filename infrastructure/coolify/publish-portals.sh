#!/bin/sh
# Author: Tinashe K
# Last step of the Events build, before Coolify removes the current edge.
set -eu

project=${1:?Pass the Events portals Compose project name}
fail() {
    echo "$*" >&2
    exit 1
}

# Coolify tags the generated Compose image with the checkout SHA. In a custom
# build SOURCE_COMMIT may be unavailable during Compose variable interpolation.
if [ "${2:-}" = "--build-edge" ]; then
    shift 2
    portal_compose() {
        docker compose -f ./docker-compose.coolify.portals.yml --env-file /artifacts/build-time.env \
            --project-name "$project" "$@"
    }
    image_tag=$(portal_compose config --no-env-resolution --images)
    revision=${image_tag##*:}
    [ "$image_tag" = "${project}_edge:$revision" ] && [ "${#revision}" -eq 40 ] ||
        fail "Unexpected Events portal image tag."
    case "$revision" in
        *[!0-9a-f]*) fail "Invalid Events portal image tag." ;;
    esac
    portal_compose build --build-arg "EMHARE_SOURCE_REVISION=$revision" "$@"
    set --
fi

network=${2:-emhare-test-runtime}
port=${3:-18086}
standby="$project-standby"
owner_label=zw.ac.uz.emhare.portal-standby

active=$(docker ps -q --filter "label=com.docker.compose.project=$project" \
    --filter "label=com.docker.compose.service=edge" --filter health=healthy)
[ -n "$active" ] && [ "$(echo "$active" | wc -l)" -eq 1 ] ||
    fail "Expected one healthy Events edge. Keep the existing standby for recovery."

# Compose may already have retagged edge:latest. Use the immutable running image.
image=$(docker inspect --format '{{.Image}}' "$active")
release=$(docker exec "$active" cat /usr/share/nginx/html/mhare/release.json)
[ -n "$release" ] || fail "Missing portal release manifest."

check_api() {
    docker exec -i "$1" sh -s < infrastructure/coolify/check-portal-api.sh
}

# DNS and static pages still work during a College outage. Preserve both edges.
check_api "$active" || fail "Events cannot reach the College public API. Keeping both edges."

verify_standby() {
    docker exec "$standby" sh -ec '
        getent hosts emhare-college-gateway >/dev/null
        getent hosts emhare-shared-link >/dev/null
        for path in healthz index.html staff/index.html applicant/index.html; do
            wget -T 3 -qO /dev/null "http://127.0.0.1/mhare/$path"
        done
    ' && check_api "$standby" && [ "$(docker exec "$standby" wget -T 3 -qO - http://127.0.0.1/mhare/release.json)" = "$release" ]
}

if docker container inspect "$standby" >/dev/null 2>&1; then
    owner=$(docker inspect --format "{{index .Config.Labels \"$owner_label\"}}" "$standby")
    [ "$owner" = "$project" ] || fail "Refusing to replace an unrelated container."
    if [ "$(docker inspect --format '{{.Image}}' "$standby")" = "$image" ] &&
        [ "$(docker port "$standby" 80/tcp)" = "127.0.0.1:$port" ] && verify_standby; then
        exit 0
    fi
    check_api "$active" || fail "Lost the public API. Keeping both edges."
    docker stop "$standby"
    docker rm "$standby"
fi

docker run -d --name "$standby" --label "$owner_label=$project" \
    --restart unless-stopped --network "$network" --publish "127.0.0.1:$port:80" \
    --env EMHARE_GATEWAY_AUTHORITY=emhare-college-gateway:8080 \
    --env EMHARE_S3_AUTHORITY=emhare-shared-link:9000 "$image"

for attempt in 1 2 3 4 5; do
    if verify_standby; then
        echo "Verified Events portal standby on 127.0.0.1:$port"
        exit 0
    fi
    sleep 1
done
fail "Standby unavailable. Aborting before the active portal is removed."
