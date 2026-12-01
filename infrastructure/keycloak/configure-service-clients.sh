#!/usr/bin/env bash

# Author: Tinashe K
#
# Reconciles the confidential Keycloak clients that services use for background calls with
# client credentials (ADR 0015). Each client authenticates the service itself; no realm roles are
# granted, so receiving endpoints accept it only where any authenticated caller may read.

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

authorization_header="Authorization: Bearer ${admin_access_token}"

reconcile_service_client() {
  local client_id="$1" client_name="$2" client_secret="$3"
  if [[ -z "${client_secret}" ]]; then
    echo "Skipping Keycloak service client '${client_id}': no client secret is configured." >&2
    return 0
  fi
  local payload client_uuid
  payload="$(jq --null-input \
    --arg client_id "${client_id}" \
    --arg name "${client_name}" \
    --arg client_secret "${client_secret}" \
    '{
      clientId: $client_id,
      name: $name,
      enabled: true,
      publicClient: false,
      secret: $client_secret,
      serviceAccountsEnabled: true,
      standardFlowEnabled: false,
      directAccessGrantsEnabled: false,
      authorizationServicesEnabled: false,
      fullScopeAllowed: false,
      protocol: "openid-connect"
    }')"
  client_uuid="$(curl --fail --silent --show-error \
    --header "${authorization_header}" \
    --get \
    --data-urlencode "clientId=${client_id}" \
    "${keycloak_base_url}/admin/realms/${keycloak_realm}/clients" \
    | jq --raw-output '.[0].id // empty')"
  if [[ -z "${client_uuid}" ]]; then
    curl --fail --silent --show-error \
      --request POST \
      --header "${authorization_header}" \
      --header 'Content-Type: application/json' \
      --data "${payload}" \
      "${keycloak_base_url}/admin/realms/${keycloak_realm}/clients" >/dev/null
  else
    curl --fail --silent --show-error \
      --request PUT \
      --header "${authorization_header}" \
      --header 'Content-Type: application/json' \
      --data "${payload}" \
      "${keycloak_base_url}/admin/realms/${keycloak_realm}/clients/${client_uuid}" >/dev/null
  fi
  echo "Keycloak service client '${client_id}' is configured for realm '${keycloak_realm}'."
}

reconcile_service_client \
  "${ADMISSIONS_SERVICE_CLIENT_ID:-emhare-admissions-service}" \
  'eMhare Admissions background service' \
  "${ADMISSIONS_SERVICE_CLIENT_SECRET:-}"
