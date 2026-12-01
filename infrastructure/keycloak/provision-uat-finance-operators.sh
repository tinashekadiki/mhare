#!/usr/bin/env bash

# Author: Tinashe K
# Provisions the two independent Finance operator logins used for manual UAT
# (ADM-SETUP-022 / ADM-SETUP-023): one prepares fees and exchange rates, the other approves them.
# Idempotent: existing users keep their identity; the password and finance-officer role are re-applied.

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
uat_finance_operator_password="${UAT_FINANCE_OPERATOR_PASSWORD:-}"
uat_identity_email_domain="${UAT_IDENTITY_EMAIL_DOMAIN:-uat.emhare.test}"

if [[ "${EMHARE_ENVIRONMENT:-}" != "uat" ]]; then
  echo 'Refusing to run: set EMHARE_ENVIRONMENT=uat to confirm this is a UAT Keycloak realm.' >&2
  exit 1
fi
if [[ ${#uat_finance_operator_password} -lt 12 ]]; then
  echo 'UAT_FINANCE_OPERATOR_PASSWORD must be set (at least 12 characters).' >&2
  exit 1
fi

admin_access_token="$(curl --fail --silent --show-error \
  --request POST "${keycloak_base_url}/realms/master/protocol/openid-connect/token" \
  --header 'Content-Type: application/x-www-form-urlencoded' \
  --data-urlencode grant_type=password \
  --data-urlencode client_id=admin-cli \
  --data-urlencode username="${keycloak_admin_username}" \
  --data-urlencode password="${keycloak_admin_password}" | jq --exit-status --raw-output .access_token)"

realm_admin_url="${keycloak_base_url}/admin/realms/${keycloak_realm}"
finance_officer_role="$(curl --fail --silent --show-error \
  "${realm_admin_url}/roles/finance-officer" \
  --header "Authorization: Bearer ${admin_access_token}")"

provision_finance_operator() {
  local username="$1" first_name="$2" last_name="$3"
  local email="${username}@${uat_identity_email_domain}"
  local user_id

  user_id="$(curl --fail --silent --show-error --get "${realm_admin_url}/users" \
    --header "Authorization: Bearer ${admin_access_token}" \
    --data-urlencode username="${username}" --data-urlencode exact=true | jq --raw-output '.[0].id // empty')"

  if [[ -z "${user_id}" ]]; then
    curl --fail --silent --show-error --output /dev/null --request POST "${realm_admin_url}/users" \
      --header "Authorization: Bearer ${admin_access_token}" --header 'Content-Type: application/json' \
      --data "$(jq --null-input --compact-output --arg username "${username}" --arg email "${email}" \
        --arg first "${first_name}" --arg last "${last_name}" \
        '{username:$username,email:$email,emailVerified:true,enabled:true,firstName:$first,lastName:$last,attributes:{emhare_uat_identity:["true"]}}')"
    user_id="$(curl --fail --silent --show-error --get "${realm_admin_url}/users" \
      --header "Authorization: Bearer ${admin_access_token}" \
      --data-urlencode username="${username}" --data-urlencode exact=true | jq --exit-status --raw-output '.[0].id')"
  fi

  curl --fail --silent --show-error --output /dev/null --request PUT "${realm_admin_url}/users/${user_id}/reset-password" \
    --header "Authorization: Bearer ${admin_access_token}" --header 'Content-Type: application/json' \
    --data "$(jq --null-input --compact-output --arg password "${uat_finance_operator_password}" \
      '{type:"password",value:$password,temporary:false}')"

  curl --fail --silent --show-error --output /dev/null --request POST "${realm_admin_url}/users/${user_id}/role-mappings/realm" \
    --header "Authorization: Bearer ${admin_access_token}" --header 'Content-Type: application/json' \
    --data "[${finance_officer_role}]"

  printf '%-28s %-40s keycloak-id=%s\n' "${username}" "${email}" "${user_id}"
}

echo 'UAT Finance operators (realm role: finance-officer):'
provision_finance_operator 'uat.finance.preparer' 'UAT Finance' 'Preparer'
provision_finance_operator 'uat.finance.approver' 'UAT Finance' 'Approver'
