#!/bin/sh
# Author: Tinashe K
# Run from the repository root on a local Docker engine. Only fixture containers are stopped.
set -eu
project=emhare-rehearsal-$$
network=$project-network
standby=$project-standby
port=${TEST_STANDBY_PORT:-28086}

cleanup() {
    docker rm -f "$project-proxy" "$project-edge" "$standby" "$project-relay" >/dev/null 2>&1 || true
    docker network rm "$network" >/dev/null || true
    docker image rm "$project" >/dev/null 2>&1 || true
}
docker network create "$network" >/dev/null
trap cleanup EXIT
docker run -d --network "$network" --network-alias emhare-college-gateway \
    --network-alias emhare-shared-link --name "$project-relay" nginx:stable-alpine >/dev/null
docker exec -i "$project-relay" sh -ec 'cat >/etc/nginx/conf.d/default.conf && nginx -t && nginx -s reload' <<'CONFIG'
server {
    listen 8080;
    location = /api/communications/public/home {
        default_type application/json;
        if (-f /tmp/outage) { return 502; }
        if (-f /tmp/redirect) { return 302 /maintenance; }
        if (-f /tmp/fallback) { return 200 "<html>maintenance</html>"; }
        return 200 '{"latestNews":[],"importantLinks":[]}';
    }
}
CONFIG
docker build -q -t "$project" -f - infrastructure/coolify <<'BUILD'
FROM nginx:stable-alpine
ENV EMHARE_GATEWAY_AUTHORITY=emhare-college-gateway:8080 EMHARE_S3_AUTHORITY=emhare-shared-link:9000 NGINX_ENVSUBST_FILTER="^EMHARE_(S3|GATEWAY)_AUTHORITY$"
COPY nginx.conf /etc/nginx/templates/default.conf.template
RUN cd /usr/share/nginx/html && mkdir -p mhare/staff mhare/applicant && \
    for site in mhare mhare/staff mhare/applicant; do echo original > "$site/index.html"; done && \
    echo ok > mhare/healthz && echo fixture >mhare/release.json
BUILD
docker run -d --name "$project-edge" --network "$network" \
    --label com.docker.compose.project="$project" --label com.docker.compose.service=edge \
    --health-cmd='nginx -t' --health-interval=1s "$project" >/dev/null
for attempt in 1 2 3 4 5; do
    if [ "$(docker inspect --format '{{.State.Health.Status}}' "$project-edge")" = healthy ]; then break; fi
    sleep 1
done
publish() {
    sh infrastructure/coolify/publish-portals.sh "$project" "$network" "$port"
}
# A conflicting name must never result in removal of somebody else's container.
docker run -d --name "$standby" --network "$network" nginx:stable-alpine >/dev/null
if publish; then echo "Unowned standby accepted"; exit 1; fi
docker rm -f "$standby" >/dev/null
publish
previous=$(docker inspect --format '{{.Id}}' "$standby")
publish
[ "$previous" = "$(docker inspect --format '{{.Id}}' "$standby")" ]
docker run -d --name "$project-proxy" --network "$network" nginx:stable-alpine >/dev/null
docker exec -i "$project-proxy" sh -c 'cat >/etc/nginx/conf.d/default.conf && nginx -t && nginx -s reload' <<CONFIG
upstream emhare_release_edge {
    zone emhare_test 64k;
    server $project-edge:80 max_fails=1 fail_timeout=2s;
    server $standby:80 backup;
}
server {
    listen 80;
    location /mhare/ {
        proxy_connect_timeout 1s;
        proxy_pass http://emhare_release_edge;
    }
}
CONFIG
sleep 1
probe() {
    for path in mhare/ mhare/applicant/ mhare/staff/; do
        docker exec "$project-proxy" wget -T 5 -qO - "http://127.0.0.1/$path" | grep -x "$1"
    done
}
probe original
# The old edge can stay healthy and serve all three sites while the relay fails.
for fault in outage fallback redirect; do
    docker exec "$project-relay" touch "/tmp/$fault"
    probe original
    if publish; then echo "Published with broken API ($fault)"; exit 1; fi
    [ "$previous" = "$(docker inspect --format '{{.Id}}' "$standby")" ]
    docker exec "$project-relay" rm "/tmp/$fault"
    publish
done
docker stop "$project-edge"
if publish; then echo "Missing primary accepted"; exit 1; fi
probe original
docker start "$project-edge"
docker exec "$project-edge" sh -c 'cd /usr/share/nginx/html && for site in mhare mhare/staff mhare/applicant; do echo recovered > "$site/index.html"; done'
sleep 3
probe recovered
