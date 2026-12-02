#!/usr/bin/env bash
# Reconcile the two client-scoped permissions and the role-only web token. Author: Tinashe K
set -euo pipefail

: "${KEYCLOAK_REALM_ADMIN_URL:?}" "${KEYCLOAK_ADMIN_BEARER:?}" "${PROVISIONER_USER_ID:?}"
base=$KEYCLOAK_REALM_ADMIN_URL
projection=${AUTHORIZATION_KEYCLOAK_PROJECTION_CLIENT_ID:-emhare-authorization}
permissions=${AUTHORIZATION_KEYCLOAK_PERMISSION_CLIENT_ID:-emhare-permissions}
reference="$(dirname "$0")/realm-export.json"

api() {
  local method=$1 path=$2
  shift 2
  curl -fsS -X "$method" -H "Authorization: Bearer $KEYCLOAK_ADMIN_BEARER" \
    -H 'Content-Type: application/json' "$@" "$base$path"
}
client_id() {
  api GET /clients --get --data-urlencode "clientId=$1" | jq -er --arg n "$1" '.[]|select(.clientId==$n)|.id'
}
if ! api GET '' | jq -e '.adminPermissionsEnabled == true' >/dev/null; then
  api PUT '' -d '{"adminPermissionsEnabled":true}'
fi
admin=$(client_id admin-permissions)
authz="/clients/$admin/authz/resource-server"
name='eMhare Core projection worker'
policy=$(api GET "$authz/policy" --get --data-urlencode "name=$name" | jq -r --arg n "$name" '.[]|select(.name==$n)|.id')
body=$(jq -nc --arg name "$name" --arg user "$PROVISIONER_USER_ID" '{name:$name,logic:"POSITIVE",type:"user",users:[$user]}')
if [[ -z $policy ]]; then
  api POST "$authz/policy/user" -d "$body"
  policy=$(api GET "$authz/policy" --get --data-urlencode "name=$name" | jq -er --arg n "$name" '.[]|select(.name==$n)|.id')
else
  api PUT "$authz/policy/user/$policy" -d "$(jq -c --arg id "$policy" '.+{id:$id}' <<<"$body")"
fi
for client in "$projection" "$permissions"; do
  id=$(client_id "$client") || {
    source=emhare-authorization
    [[ $client != "$permissions" ]] || source=emhare-permissions
    api POST /clients -d "$(jq -ce --arg c "$client" --arg s "$source" '.clients[]|select(.clientId==$s)|.clientId=$c' "$reference")"
    id=$(client_id "$client")
  }
  scope=map-roles
  [[ $client != "$permissions" ]] || scope=map-roles-composite
  name="Core projects $client"
  body=$(jq -nc --arg n "$name" --arg id "$id" --arg p "$policy" --arg s "$scope" \
    '{name:$n,type:"scope",resourceType:"Clients",resources:[$id],scopes:["view","manage",$s],policies:[$p],logic:"POSITIVE",decisionStrategy:"UNANIMOUS"}')
  existing=$(api GET "$authz/permission/scope" --get --data-urlencode "name=$name" | jq -r --arg n "$name" '.[]|select(.name==$n)|.id')
  if [[ -n $existing ]]; then
    api PUT "$authz/permission/scope/$existing" -d "$(jq -c --arg id "$existing" '.+{id:$id}' <<<"$body")"
  else
    api POST "$authz/permission/scope" -d "$body"
  fi
done

web=$(client_id emhare-web)
for name in 'emhare realm roles' 'emhare role codes' groups; do
  body=$(jq -ce --arg n "$name" --arg c "$projection" '.clients[]|select(.clientId=="emhare-web").protocolMappers[]|select(.name==$n)
    |if .name=="emhare role codes" then .config["usermodel.clientRoleMapping.clientId"]=$c | .config["claim.name"]=("resource_access."+$c+".roles") else . end' "$reference")
  path="/clients/$web/protocol-mappers/models"
  id=$(api GET "$path" | jq -r --arg n "$name" '.[]|select(.name==$n)|.id')
  if [[ -n $id ]]; then
    api PUT "$path/$id" -d "$(jq -c --arg id "$id" '.+{id:$id}' <<<"$body")"
  else
    api POST "$path" -d "$body"
  fi
done
scope=$(api GET "/clients/$web/default-client-scopes" | jq -r '.[]|select(.name=="roles")|.id')
if [[ -n $scope ]]; then api DELETE "/clients/$web/default-client-scopes/$scope"; fi
