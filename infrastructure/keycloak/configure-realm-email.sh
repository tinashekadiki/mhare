#!/usr/bin/env bash

# Author: Tinashe K
#
# Reconciles the local realm's outgoing email settings. The realm enables
# self-registration with email verification, so Keycloak must be able to send
# mail. It uses the SMTP_* settings from .env, like the Notifications service.

set -euo pipefail

script_directory="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
project_directory="$(cd "${script_directory}/../.." && pwd)"

if [[ -f "${project_directory}/.env" ]]; then
  set -a
  # shellcheck disable=SC1091
  source "${project_directory}/.env"
  set +a
fi

keycloak_base_url="${KEYCLOAK_BASE_URL:-http://localhost:8099}"
keycloak_realm="${KEYCLOAK_REALM:-emhare}"
keycloak_admin_username="${KEYCLOAK_ADMIN_USERNAME:-admin}"
keycloak_admin_password="${KEYCLOAK_ADMIN_PASSWORD:-admin}"

admin_access_token="$(curl --fail --silent --show-error \
  --request POST \
  --header 'Content-Type: application/x-www-form-urlencoded' \
  --data-urlencode 'grant_type=password' \
  --data-urlencode 'client_id=admin-cli' \
  --data-urlencode "username=${keycloak_admin_username}" \
  --data-urlencode "password=${keycloak_admin_password}" \
  "${keycloak_base_url}/realms/master/protocol/openid-connect/token" \
  | jq --raw-output '.access_token // empty')"

if [[ -z "${admin_access_token}" ]]; then
  echo 'Keycloak did not issue an administration token.' >&2
  exit 1
fi

# Use the same SMTP_* settings as Notifications (.env). Keycloak always runs in
# Docker, where a localhost SMTP_HOST (the host's Mailpit) is the mailpit
# service. KEYCLOAK_SMTP_* values override individual settings.
smtp_host="${KEYCLOAK_SMTP_HOST:-${SMTP_HOST:-mailpit}}"
if [[ "${smtp_host}" == "localhost" || "${smtp_host}" == "127.0.0.1" ]]; then
  smtp_host='mailpit'
fi
smtp_port="${KEYCLOAK_SMTP_PORT:-${SMTP_PORT:-1025}}"
smtp_auth="${KEYCLOAK_SMTP_AUTH:-${SMTP_AUTH:-false}}"
smtp_from="${KEYCLOAK_SMTP_FROM:-${SMTP_FROM_ADDRESS:-no-reply@emhare.localhost}}"

email_payload="$(jq --null-input \
  --arg host "${smtp_host}" \
  --arg port "${smtp_port}" \
  --arg from "${smtp_from}" \
  --arg from_name "${KEYCLOAK_SMTP_FROM_NAME:-${SMTP_FROM_NAME:-University of Zimbabwe}}" \
  --arg auth "${smtp_auth}" \
  --arg ssl "${KEYCLOAK_SMTP_SSL:-${SMTP_SSL_ENABLE:-false}}" \
  --arg starttls "${KEYCLOAK_SMTP_STARTTLS:-${SMTP_STARTTLS:-false}}" \
  --arg user "${KEYCLOAK_SMTP_USERNAME:-${SMTP_USERNAME:-}}" \
  --arg password "${KEYCLOAK_SMTP_PASSWORD:-${SMTP_PASSWORD:-}}" \
  '{smtpServer: ({host: $host, port: $port, from: $from, fromDisplayName: $from_name,
                  auth: $auth, ssl: $ssl, starttls: $starttls}
                 + (if $auth == "true" then {user: $user, password: $password} else {} end))}')"

# A partial realm representation updates only the fields it contains.
curl --fail --silent --show-error \
  --request PUT \
  --header "Authorization: Bearer ${admin_access_token}" \
  --header 'Content-Type: application/json' \
  --data "${email_payload}" \
  "${keycloak_base_url}/admin/realms/${keycloak_realm}" >/dev/null

echo "Keycloak realm '${keycloak_realm}' sends email through ${smtp_host}:${smtp_port} as ${smtp_from}."
