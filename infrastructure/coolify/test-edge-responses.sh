#!/bin/sh
# Author: Tinashe K
# Exercise both edge configurations without publishing ports or contacting live services.
set -eu
cd "$(dirname "$0")/../.."
for edge in coolify edge; do
    docker run --rm -i --network none --entrypoint sh \
        --add-host api-gateway:127.0.0.1 --add-host student-portal:127.0.0.1 \
        --add-host applicant-portal:127.0.0.1 --add-host admin-portal:127.0.0.1 \
        -v "$PWD/infrastructure/$edge/nginx.conf:/etc/nginx/templates/default.conf.template:ro" \
        -e EMHARE_GATEWAY_AUTHORITY=127.0.0.1:8080 -e EMHARE_S3_AUTHORITY=127.0.0.1:9000 \
        -e 'NGINX_ENVSUBST_FILTER=^EMHARE_(S3|GATEWAY)_AUTHORITY$' \
        nginx:stable-alpine -es "$edge" <<'TEST'
/docker-entrypoint.d/20-envsubst-on-templates.sh
cat >> /etc/nginx/conf.d/default.conf <<'UPSTREAM'
server {
    listen 8080;
    location = /api/document {
        default_type text/html;
        return 403 '<hr><center>nginx</center>';
    }
    location / {
        default_type application/json;
        return 403 '{"detail":"Access denied"}';
    }
}
UPSTREAM
nginx -t
nginx
check_response() {
    echo "Checking $1 ($2)"
    code=$(curl -sS -D /tmp/headers -o /tmp/body -w '%{http_code}' "http://127.0.0.1$1")
    test "$code" = "$2"
    if grep -i 'nginx' /tmp/body || grep -i '^server:.*nginx/' /tmp/headers; then
        exit 1
    fi
    if [ -n "${3:-}" ]; then
        tr -d '\r' </tmp/headers | grep -Fxi "Location: $3"
    fi
}
if [ "$1" = coolify ]; then
    api=/mhare/api
    check_response /mhare 308 /mhare/
    check_response /mhare/applicant 308 /mhare/applicant/
    check_response /mhare/staff 308 /mhare/staff/
    check_response /mhare/staff/intake-setup-guide/guide.pdf 302 '/mhare/staff/help/?asset=intake-setup-guide/guide.pdf'
    check_response /mhare/healthz 200
    mkdir -p /usr/share/nginx/html/mhare
    echo 'Portal home' >/usr/share/nginx/html/mhare/index.html
    check_response /mhare/ 200
    grep -qi '^etag:' /tmp/headers
    test "$(cat /tmp/body)" = 'Portal home'
    check_response /mhare/_nuxt/missing.js 404
    check_response /mhare/storage/file 403
    check_response '/mhare/storage/file?X-Amz-Signature=fixture' 502
else
    api=/api
    check_response /applicant 308 http://127.0.0.1/applicant/
    check_response /staff 308 http://127.0.0.1/staff/
    check_response /student/ 502
fi
check_response "$api/private" 403
test "$(cat /tmp/body)" = '{"detail":"Access denied"}'
# Even a matching HTML fragment in an upstream response must be preserved.
curl -sS -o /tmp/body "http://127.0.0.1$api/document"
test "$(cat /tmp/body)" = '<hr><center>nginx</center>'
TEST
done
