#!/usr/bin/env bash

# Author: Tinashe K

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
provisioning_client_id="${ADMISSIONS_ACADEMIC_CLIENT_ID:-emhare-admissions-academic}"
provisioning_client_secret="${ADMISSIONS_ACADEMIC_CLIENT_SECRET:-}"

if [[ -z "${provisioning_client_secret}" ]]; then
  echo 'ADMISSIONS_ACADEMIC_CLIENT_SECRET must be configured before Admissions background processing can start.' >&2
  exit 1
fi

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
client_payload="$(jq --null-input \
  --arg client_id "${provisioning_client_id}" \
  --arg client_secret "${provisioning_client_secret}" \
  '{
    clientId: $client_id,
    name: "eMhare Admissions Academic Reader",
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
  --data-urlencode "clientId=${provisioning_client_id}" \
  "${keycloak_base_url}/admin/realms/${keycloak_realm}/clients" \
  | jq --raw-output '.[0].id // empty')"

if [[ -z "${client_uuid}" ]]; then
  curl --fail --silent --show-error \
    --request POST \
    --header "${authorization_header}" \
    --header 'Content-Type: application/json' \
    --data "${client_payload}" \
    "${keycloak_base_url}/admin/realms/${keycloak_realm}/clients" >/dev/null
  client_uuid="$(curl --fail --silent --show-error \
    --header "${authorization_header}" \
    --get \
    --data-urlencode "clientId=${provisioning_client_id}" \
    "${keycloak_base_url}/admin/realms/${keycloak_realm}/clients" \
    | jq --raw-output '.[0].id // empty')"
else
  curl --fail --silent --show-error \
    --request PUT \
    --header "${authorization_header}" \
    --header 'Content-Type: application/json' \
    --data "${client_payload}" \
    "${keycloak_base_url}/admin/realms/${keycloak_realm}/clients/${client_uuid}" >/dev/null
fi

if [[ -z "${client_uuid}" ]]; then
  echo 'The Keycloak provisioning client could not be resolved after configuration.' >&2
  exit 1
fi

# No realm-management or administrative roles are assigned to this reader.
echo 'Admissions Academic reader configured without administrative role grants.'
