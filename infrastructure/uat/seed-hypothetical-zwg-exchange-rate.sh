#!/usr/bin/env bash

# Author: Tinashe K
# Seeds a HYPOTHETICAL ZWG->USD effective rate for UAT only (ADM-SETUP-023 rate scenarios).
# It goes through the governed Finance API: prepared by uat.finance.preparer, approved by
# uat.finance.approver, so maker-checker is exercised. Never run against production; this is
# deliberately not a Flyway migration so it can never ship with a release.
# Prerequisite: infrastructure/keycloak/provision-uat-finance-operators.sh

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
finance_base_url="${FINANCE_BASE_URL:-http://localhost:8084}"
uat_finance_operator_password="${UAT_FINANCE_OPERATOR_PASSWORD:-}"
# Hypothetical: 1 ZWG = 0.037 USD (about 27 ZWG per USD). USD amount = ZWG amount x rate.
hypothetical_zwg_rate_to_usd="${UAT_HYPOTHETICAL_ZWG_RATE_TO_USD:-0.037}"
hypothetical_rate_source_reference='UAT-HYPOTHETICAL-NOT-FOR-PRODUCTION'

if [[ "${EMHARE_ENVIRONMENT:-}" != "uat" ]]; then
  echo 'Refusing to run: set EMHARE_ENVIRONMENT=uat to confirm this is a UAT environment.' >&2
  exit 1
fi
if [[ -z "${uat_finance_operator_password}" ]]; then
  echo 'UAT_FINANCE_OPERATOR_PASSWORD must be set (same value used to provision the operators).' >&2
  exit 1
fi

admin_access_token="$(curl --fail --silent --show-error \
  --request POST "${keycloak_base_url}/realms/master/protocol/openid-connect/token" \
  --header 'Content-Type: application/x-www-form-urlencoded' \
  --data-urlencode grant_type=password --data-urlencode client_id=admin-cli \
  --data-urlencode username="${keycloak_admin_username}" \
  --data-urlencode password="${keycloak_admin_password}" | jq --exit-status --raw-output .access_token)"

# Short-lived direct-grant client so the operators can obtain tokens from this script; removed on exit.
realm_admin_url="${keycloak_base_url}/admin/realms/${keycloak_realm}"
seeding_client_id="uat-rate-seeding-$(uuidgen | tr '[:upper:]' '[:lower:]')"
seeding_client_uuid=''
remove_seeding_client() {
  [[ -z "${seeding_client_uuid}" ]] || curl --silent --output /dev/null --request DELETE \
    "${realm_admin_url}/clients/${seeding_client_uuid}" --header "Authorization: Bearer ${admin_access_token}"
}
trap remove_seeding_client EXIT

curl --fail --silent --show-error --output /dev/null --request POST "${realm_admin_url}/clients" \
  --header "Authorization: Bearer ${admin_access_token}" --header 'Content-Type: application/json' \
  --data "$(jq --null-input --compact-output --arg id "${seeding_client_id}" \
    '{clientId:$id,enabled:true,publicClient:true,directAccessGrantsEnabled:true,standardFlowEnabled:false}')"
seeding_client_uuid="$(curl --fail --silent --show-error --get "${realm_admin_url}/clients" \
  --header "Authorization: Bearer ${admin_access_token}" --data-urlencode clientId="${seeding_client_id}" \
  | jq --exit-status --raw-output '.[0].id')"

operator_access_token() {
  curl --fail --silent --show-error --request POST "${keycloak_base_url}/realms/${keycloak_realm}/protocol/openid-connect/token" \
    --header 'Content-Type: application/x-www-form-urlencoded' \
    --data-urlencode grant_type=password --data-urlencode client_id="${seeding_client_id}" \
    --data-urlencode username="$1" --data-urlencode password="${uat_finance_operator_password}" \
    | jq --exit-status --raw-output .access_token
}
preparer_access_token="$(operator_access_token uat.finance.preparer)"
approver_access_token="$(operator_access_token uat.finance.approver)"

existing_active_rate="$(curl --fail --silent --show-error "${finance_base_url}/api/finance/collections" \
  --header "Authorization: Bearer ${preparer_access_token}" \
  | jq --compact-output --arg reference "${hypothetical_rate_source_reference}" \
    'first(.exchangeRates[] | select(.sourceCurrencyCode=="ZWG" and .status=="ACTIVE" and .sourceReference==$reference)) // empty')"
if [[ -n "${existing_active_rate}" ]]; then
  echo "Hypothetical ZWG rate already active: ${existing_active_rate}"
  exit 0
fi

effective_from="$(date -u +%Y-%m-%dT%H:%M:%SZ)"
draft_rate="$(curl --fail --silent --show-error --request POST "${finance_base_url}/api/finance/collections/exchange-rates" \
  --header "Authorization: Bearer ${preparer_access_token}" --header 'Content-Type: application/json' \
  --data "$(jq --null-input --compact-output --arg rate "${hypothetical_zwg_rate_to_usd}" --arg from "${effective_from}" \
    --arg reference "${hypothetical_rate_source_reference}" \
    '{sourceCurrencyCode:"ZWG",rateToBase:($rate|tonumber),effectiveFrom:$from,effectiveTo:null,sourceName:"UAT hypothetical rate",sourceReference:$reference}')")"
draft_rate_id="$(jq --exit-status --raw-output .id <<<"${draft_rate}")"
draft_rate_version="$(jq --exit-status --raw-output .version <<<"${draft_rate}")"

approved_rate="$(curl --fail --silent --show-error --request POST \
  "${finance_base_url}/api/finance/collections/exchange-rates/${draft_rate_id}/approve" \
  --header "Authorization: Bearer ${approver_access_token}" --header 'Content-Type: application/json' \
  --data "$(jq --null-input --compact-output --argjson version "${draft_rate_version}" \
    '{reason:"Hypothetical UAT rate for ZWG payment scenarios; not an official rate.",expectedVersion:$version}')")"

echo "Hypothetical ZWG rate active: $(jq --compact-output '{id,sourceCurrencyCode,baseCurrencyCode,rateToBase,effectiveFrom,status,preparedByUserId,approvedByUserId}' <<<"${approved_rate}")"
