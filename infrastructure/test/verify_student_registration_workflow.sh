#!/usr/bin/env bash

# Author: Tinashe K
# Proves scoped registration-window enforcement, Finance-owned clearance,
# curriculum-governed confirmation, independent amendments, sequential programme
# transfers, official report materialisation, durable events, and projections.

set -euo pipefail

current_step='initialising registration workflow harness'
report_failure() {
  local exit_status=$?
  printf 'FAIL: %s (exit %s)\n' "${current_step}" "${exit_status}" >&2
  exit "${exit_status}"
}
trap report_failure ERR

keycloak_base_url="${KEYCLOAK_BASE_URL:-http://localhost:8099}"
keycloak_realm="${KEYCLOAK_REALM:-emhare}"
keycloak_admin_username="${KEYCLOAK_ADMIN_USERNAME:-admin}"
keycloak_admin_password="${KEYCLOAK_ADMIN_PASSWORD:-admin}"
student_records_base_url="${STUDENT_RECORDS_BASE_URL:-http://localhost:8085}"
finance_base_url="${FINANCE_BASE_URL:-http://localhost:8084}"
documents_base_url="${DOCUMENTS_BASE_URL:-http://localhost:8090}"
postgres_container="${POSTGRES_CONTAINER:-emhare-postgres}"

test_run_identifier=$(uuidgen | tr '[:upper:]' '[:lower:]')
client_id="e2e-registration-${test_run_identifier}"
staff_email="registry-${test_run_identifier}@example.test"
reviewer_email="registry-reviewer-${test_run_identifier}@example.test"
test_password='Temporary-E2E-Password-42'

programme_id=$(uuidgen | tr '[:upper:]' '[:lower:]')
programme_version_id=$(uuidgen | tr '[:upper:]' '[:lower:]')
target_programme_id=$(uuidgen | tr '[:upper:]' '[:lower:]')
target_programme_version_id=$(uuidgen | tr '[:upper:]' '[:lower:]')
module_id=$(uuidgen | tr '[:upper:]' '[:lower:]')
curriculum_module_id=$(uuidgen | tr '[:upper:]' '[:lower:]')
elective_module_id=$(uuidgen | tr '[:upper:]' '[:lower:]')
elective_curriculum_module_id=$(uuidgen | tr '[:upper:]' '[:lower:]')
student_id=$(uuidgen | tr '[:upper:]' '[:lower:]')
programme_enrolment_id=$(uuidgen | tr '[:upper:]' '[:lower:]')
source_offer_id=$(uuidgen | tr '[:upper:]' '[:lower:]')
finance_account_id=$(uuidgen | tr '[:upper:]' '[:lower:]')
test_run_code=$(printf '%s' "${test_run_identifier%%-*}" | tr '[:lower:]' '[:upper:]' | cut -c1-4)

keycloak_client_uuid=''
staff_keycloak_user_id=''
reviewer_keycloak_user_id=''
registration_id=''
registration_window_id=$(uuidgen | tr '[:upper:]' '[:lower:]')
finance_policy_id=''
amendment_id=''
transfer_request_id=''
created_enrolment_id=''
report_request_id=''
generated_document_id=''

current_step='obtaining Keycloak administration token'
keycloak_admin_token=$(curl -fsS -X POST \
  "${keycloak_base_url}/realms/master/protocol/openid-connect/token" \
  -H 'Content-Type: application/x-www-form-urlencoded' \
  --data-urlencode grant_type=password \
  --data-urlencode client_id=admin-cli \
  --data-urlencode username="${keycloak_admin_username}" \
  --data-urlencode password="${keycloak_admin_password}" | jq -er .access_token)

cleanup_disposable_records() {
  set +e
  docker exec -i "${postgres_container}" psql -q -U postgres -d emhare_documents_reporting \
    -v report_request_id="${report_request_id:-00000000-0000-0000-0000-000000000000}" \
    -v document_id="${generated_document_id:-00000000-0000-0000-0000-000000000000}" >/dev/null <<'SQL'
BEGIN;
SET LOCAL session_replication_role = replica;
DELETE FROM generated_documents_aud WHERE id = :'document_id'::uuid;
DELETE FROM generated_documents WHERE id = :'document_id'::uuid;
DELETE FROM integration_inbox
WHERE payload ->> 'reportRequestId' = :'report_request_id'
   OR payload ->> 'generatedDocumentId' = :'document_id';
DELETE FROM integration_outbox
WHERE payload ->> 'reportRequestId' = :'report_request_id'
   OR payload ->> 'generatedDocumentId' = :'document_id';
COMMIT;
SQL

  docker exec -i "${postgres_container}" psql -q -U postgres -d emhare_assessment_results \
    -v registration_id="${registration_id:-00000000-0000-0000-0000-000000000000}" >/dev/null <<'SQL'
BEGIN;
SET LOCAL session_replication_role = replica;
DELETE FROM assessment_roster_entries_aud WHERE roster_import_id IN (
  SELECT id FROM registration_roster_imports WHERE registration_session_id = :'registration_id'::uuid);
DELETE FROM assessment_roster_entries WHERE roster_import_id IN (
  SELECT id FROM registration_roster_imports WHERE registration_session_id = :'registration_id'::uuid);
DELETE FROM registration_roster_imports_aud WHERE registration_session_id = :'registration_id'::uuid;
DELETE FROM registration_roster_imports WHERE registration_session_id = :'registration_id'::uuid;
DELETE FROM integration_inbox WHERE payload ->> 'registrationSessionId' = :'registration_id';
COMMIT;
SQL

  docker exec -i "${postgres_container}" psql -q -U postgres -d emhare_finance \
    -v registration_id="${registration_id:-00000000-0000-0000-0000-000000000000}" \
    -v account_id="${finance_account_id}" \
    -v policy_id="${finance_policy_id:-00000000-0000-0000-0000-000000000000}" >/dev/null <<'SQL'
BEGIN;
SET LOCAL session_replication_role = replica;
DELETE FROM finance_invoice_lines_aud WHERE invoice_id IN (
  SELECT id FROM finance_invoices WHERE student_finance_account_id = :'account_id'::uuid);
DELETE FROM finance_invoice_lines WHERE invoice_id IN (
  SELECT id FROM finance_invoices WHERE student_finance_account_id = :'account_id'::uuid);
DELETE FROM finance_invoices_aud WHERE student_finance_account_id = :'account_id'::uuid;
DELETE FROM finance_invoices WHERE student_finance_account_id = :'account_id'::uuid;
DELETE FROM finance_billing_event_scopes_aud WHERE billing_event_id IN (
  SELECT id FROM finance_billing_events WHERE student_finance_account_id = :'account_id'::uuid);
DELETE FROM finance_billing_event_scopes WHERE billing_event_id IN (
  SELECT id FROM finance_billing_events WHERE student_finance_account_id = :'account_id'::uuid);
DELETE FROM finance_billing_events_aud WHERE student_finance_account_id = :'account_id'::uuid;
DELETE FROM finance_billing_events WHERE student_finance_account_id = :'account_id'::uuid;
DELETE FROM student_financial_clearance_evaluations_aud
WHERE registration_session_id = :'registration_id'::uuid;
DELETE FROM student_financial_clearance_evaluations
WHERE registration_session_id = :'registration_id'::uuid;
DELETE FROM integration_inbox WHERE payload ->> 'registrationSessionId' = :'registration_id';
DELETE FROM integration_outbox WHERE payload ->> 'registrationSessionId' = :'registration_id';
DELETE FROM student_financial_clearance_policies_aud WHERE id = :'policy_id'::uuid;
DELETE FROM student_financial_clearance_policies WHERE id = :'policy_id'::uuid;
DELETE FROM student_finance_accounts_aud WHERE id = :'account_id'::uuid;
DELETE FROM student_finance_accounts WHERE id = :'account_id'::uuid;
COMMIT;
SQL

  docker exec -i "${postgres_container}" psql -q -U postgres -d emhare_student_records \
    -v registration_id="${registration_id:-00000000-0000-0000-0000-000000000000}" \
    -v window_id="${registration_window_id}" -v student_id="${student_id}" \
    -v enrolment_id="${programme_enrolment_id}" \
    -v created_enrolment_id="${created_enrolment_id:-00000000-0000-0000-0000-000000000000}" \
    -v report_request_id="${report_request_id:-00000000-0000-0000-0000-000000000000}" \
    -v amendment_id="${amendment_id:-00000000-0000-0000-0000-000000000000}" \
    -v transfer_request_id="${transfer_request_id:-00000000-0000-0000-0000-000000000000}" >/dev/null <<'SQL'
BEGIN;
SET LOCAL session_replication_role = replica;
DELETE FROM integration_inbox
WHERE payload ->> 'registrationSessionId' = :'registration_id'
   OR payload ->> 'reportRequestId' = :'report_request_id';
DELETE FROM integration_outbox
WHERE payload ->> 'registrationSessionId' = :'registration_id'
   OR payload ->> 'reportRequestId' = :'report_request_id'
   OR payload ->> 'programmeTransferRequestId' = :'transfer_request_id';
DELETE FROM registration_report_requests_aud WHERE id = :'report_request_id'::uuid;
DELETE FROM registration_report_requests WHERE id = :'report_request_id'::uuid;
DELETE FROM programme_transfer_decisions_aud
WHERE programme_transfer_request_id = :'transfer_request_id'::uuid;
DELETE FROM programme_transfer_decisions
WHERE programme_transfer_request_id = :'transfer_request_id'::uuid;
DELETE FROM programme_transfer_requests_aud WHERE id = :'transfer_request_id'::uuid;
DELETE FROM programme_transfer_requests WHERE id = :'transfer_request_id'::uuid;
DELETE FROM registration_amendments_aud WHERE id = :'amendment_id'::uuid;
DELETE FROM registration_amendments WHERE id = :'amendment_id'::uuid;
DELETE FROM module_capacity_allocations_aud WHERE registration_session_id = :'registration_id'::uuid;
DELETE FROM module_capacity_allocations WHERE registration_session_id = :'registration_id'::uuid;
DELETE FROM student_financial_clearance_projections_aud
WHERE programme_enrolment_id = :'enrolment_id'::uuid;
DELETE FROM student_financial_clearance_projections
WHERE programme_enrolment_id = :'enrolment_id'::uuid;
DELETE FROM registration_status_events_aud WHERE registration_session_id = :'registration_id'::uuid;
DELETE FROM registration_status_events WHERE registration_session_id = :'registration_id'::uuid;
DELETE FROM registration_modules_aud WHERE registration_session_id = :'registration_id'::uuid;
DELETE FROM registration_modules WHERE registration_session_id = :'registration_id'::uuid;
DELETE FROM registration_sessions_aud WHERE id = :'registration_id'::uuid;
DELETE FROM registration_sessions WHERE id = :'registration_id'::uuid;
DELETE FROM registration_windows_aud WHERE id = :'window_id'::uuid;
DELETE FROM registration_windows WHERE id = :'window_id'::uuid;
DELETE FROM student_programme_enrolments WHERE id = :'created_enrolment_id'::uuid;
DELETE FROM student_programme_enrolments WHERE id = :'enrolment_id'::uuid;
DELETE FROM students WHERE id = :'student_id'::uuid;
COMMIT;
SQL

  docker exec -i "${postgres_container}" psql -q -U postgres -d emhare_academic_setup \
    -v curriculum_module_id="${curriculum_module_id}" -v module_id="${module_id}" \
    -v elective_curriculum_module_id="${elective_curriculum_module_id}" \
    -v elective_module_id="${elective_module_id}" \
    -v programme_version_id="${programme_version_id}" -v programme_id="${programme_id}" \
    -v target_programme_version_id="${target_programme_version_id}" \
    -v target_programme_id="${target_programme_id}" \
    >/dev/null <<'SQL'
BEGIN;
SET LOCAL session_replication_role = replica;
DELETE FROM curriculum_modules WHERE id = :'curriculum_module_id'::uuid;
DELETE FROM curriculum_modules WHERE id = :'elective_curriculum_module_id'::uuid;
DELETE FROM modules WHERE id = :'module_id'::uuid;
DELETE FROM modules WHERE id = :'elective_module_id'::uuid;
DELETE FROM programme_versions WHERE id = :'programme_version_id'::uuid;
DELETE FROM programme_versions WHERE id = :'target_programme_version_id'::uuid;
DELETE FROM programmes WHERE id = :'programme_id'::uuid;
DELETE FROM programmes WHERE id = :'target_programme_id'::uuid;
COMMIT;
SQL

  if [[ -n "${reviewer_keycloak_user_id}" ]]; then
    curl -fsS -o /dev/null -X DELETE \
      "${keycloak_base_url}/admin/realms/${keycloak_realm}/users/${reviewer_keycloak_user_id}" \
      -H "Authorization: Bearer ${keycloak_admin_token}"
  fi
  if [[ -n "${staff_keycloak_user_id}" ]]; then
    curl -fsS -o /dev/null -X DELETE \
      "${keycloak_base_url}/admin/realms/${keycloak_realm}/users/${staff_keycloak_user_id}" \
      -H "Authorization: Bearer ${keycloak_admin_token}"
  fi
  if [[ -n "${keycloak_client_uuid}" ]]; then
    curl -fsS -o /dev/null -X DELETE \
      "${keycloak_base_url}/admin/realms/${keycloak_realm}/clients/${keycloak_client_uuid}" \
      -H "Authorization: Bearer ${keycloak_admin_token}"
  fi
}
trap cleanup_disposable_records EXIT

current_step='creating temporary Keycloak client and independent registry operators'
curl -fsS -o /dev/null -X POST "${keycloak_base_url}/admin/realms/${keycloak_realm}/clients" \
  -H "Authorization: Bearer ${keycloak_admin_token}" -H 'Content-Type: application/json' \
  -d "$(jq -nc --arg client_id "${client_id}" \
    '{clientId:$client_id,enabled:true,publicClient:true,directAccessGrantsEnabled:true,standardFlowEnabled:false}')"
keycloak_client_uuid=$(curl -fsS -G "${keycloak_base_url}/admin/realms/${keycloak_realm}/clients" \
  -H "Authorization: Bearer ${keycloak_admin_token}" --data-urlencode clientId="${client_id}" | jq -er '.[0].id')

curl -fsS -o /dev/null -X POST "${keycloak_base_url}/admin/realms/${keycloak_realm}/users" \
  -H "Authorization: Bearer ${keycloak_admin_token}" -H 'Content-Type: application/json' \
  -d "$(jq -nc --arg email "${staff_email}" --arg password "${test_password}" \
    '{username:$email,email:$email,emailVerified:true,enabled:true,firstName:"Registry",lastName:"Operator",credentials:[{type:"password",value:$password,temporary:false}]}')"
staff_keycloak_user_id=$(curl -fsS -G "${keycloak_base_url}/admin/realms/${keycloak_realm}/users" \
  -H "Authorization: Bearer ${keycloak_admin_token}" --data-urlencode username="${staff_email}" \
  --data-urlencode exact=true | jq -er '.[0].id')
system_admin_role=$(curl -fsS "${keycloak_base_url}/admin/realms/${keycloak_realm}/roles/system-admin" \
  -H "Authorization: Bearer ${keycloak_admin_token}")
curl -fsS -o /dev/null -X POST \
  "${keycloak_base_url}/admin/realms/${keycloak_realm}/users/${staff_keycloak_user_id}/role-mappings/realm" \
  -H "Authorization: Bearer ${keycloak_admin_token}" -H 'Content-Type: application/json' \
  -d "[$(printf '%s' "${system_admin_role}")]"

curl -fsS -o /dev/null -X POST "${keycloak_base_url}/admin/realms/${keycloak_realm}/users" \
  -H "Authorization: Bearer ${keycloak_admin_token}" -H 'Content-Type: application/json' \
  -d "$(jq -nc --arg email "${reviewer_email}" --arg password "${test_password}" \
    '{username:$email,email:$email,emailVerified:true,enabled:true,firstName:"Independent",lastName:"Reviewer",credentials:[{type:"password",value:$password,temporary:false}]}')"
reviewer_keycloak_user_id=$(curl -fsS -G "${keycloak_base_url}/admin/realms/${keycloak_realm}/users" \
  -H "Authorization: Bearer ${keycloak_admin_token}" --data-urlencode username="${reviewer_email}" \
  --data-urlencode exact=true | jq -er '.[0].id')
curl -fsS -o /dev/null -X POST \
  "${keycloak_base_url}/admin/realms/${keycloak_realm}/users/${reviewer_keycloak_user_id}/role-mappings/realm" \
  -H "Authorization: Bearer ${keycloak_admin_token}" -H 'Content-Type: application/json' \
  -d "[$(printf '%s' "${system_admin_role}")]"

access_token=$(curl -fsS -X POST \
  "${keycloak_base_url}/realms/${keycloak_realm}/protocol/openid-connect/token" \
  -H 'Content-Type: application/x-www-form-urlencoded' \
  --data-urlencode grant_type=password --data-urlencode client_id="${client_id}" \
  --data-urlencode username="${staff_email}" --data-urlencode password="${test_password}" | jq -er .access_token)
reviewer_access_token=$(curl -fsS -X POST \
  "${keycloak_base_url}/realms/${keycloak_realm}/protocol/openid-connect/token" \
  -H 'Content-Type: application/x-www-form-urlencoded' \
  --data-urlencode grant_type=password --data-urlencode client_id="${client_id}" \
  --data-urlencode username="${reviewer_email}" --data-urlencode password="${test_password}" | jq -er .access_token)

current_step='resolving active governed academic reference data'
academic_unit_id=$(docker exec "${postgres_container}" psql -qAt -U postgres -d emhare_academic_setup -c \
  "SELECT unit.id FROM academic_units unit JOIN academic_unit_types unit_type ON unit_type.id=unit.academic_unit_type_id WHERE unit.status='ACTIVE' AND unit_type.status='ACTIVE' AND unit_type.is_leaf_allowed AND unit.deleted_at IS NULL AND unit_type.deleted_at IS NULL ORDER BY unit.code LIMIT 1")
academic_period_id=$(docker exec "${postgres_container}" psql -qAt -U postgres -d emhare_academic_setup -c \
  "SELECT id FROM academic_periods WHERE status='OPEN' AND deleted_at IS NULL ORDER BY start_date DESC LIMIT 1")
programme_level_id=$(docker exec "${postgres_container}" psql -qAt -U postgres -d emhare_academic_setup -c \
  "SELECT id FROM programme_levels WHERE status='ACTIVE' AND deleted_at IS NULL ORDER BY sort_order,code LIMIT 1")
programme_type_id=$(docker exec "${postgres_container}" psql -qAt -U postgres -d emhare_academic_setup -c \
  "SELECT id FROM programme_types WHERE status='ACTIVE' AND deleted_at IS NULL ORDER BY code LIMIT 1")
[[ -n "${academic_unit_id}" && -n "${academic_period_id}" && -n "${programme_level_id}" && -n "${programme_type_id}" ]]

current_step='creating disposable academic and student source records'
docker exec -i "${postgres_container}" psql -q -U postgres -d emhare_academic_setup \
  -v ON_ERROR_STOP=1 \
  -v unit_id="${academic_unit_id}" -v period_id="${academic_period_id}" -v level_id="${programme_level_id}" \
  -v type_id="${programme_type_id}" -v programme_id="${programme_id}" \
  -v version_id="${programme_version_id}" -v module_id="${module_id}" \
  -v curriculum_id="${curriculum_module_id}" -v elective_module_id="${elective_module_id}" \
  -v elective_curriculum_id="${elective_curriculum_module_id}" \
  -v target_programme_id="${target_programme_id}" \
  -v target_version_id="${target_programme_version_id}" \
  -v run_code="${test_run_code}" >/dev/null <<'SQL'
INSERT INTO programmes (id,code,name,award_name,owning_academic_unit_id,programme_type_id,programme_level_id,minimum_duration_periods,maximum_duration_periods,status,created_at,updated_at,version)
VALUES (:'programme_id','E' || :'run_code','Registration Workflow Test','Registration Workflow Test',:'unit_id',:'type_id',:'level_id',6,8,'ACTIVE',now(),now(),0);
INSERT INTO programmes (id,code,name,award_name,owning_academic_unit_id,programme_type_id,programme_level_id,minimum_duration_periods,maximum_duration_periods,status,created_at,updated_at,version)
VALUES (:'target_programme_id','T' || :'run_code','Transfer Workflow Target','Transfer Workflow Target',:'unit_id',:'type_id',:'level_id',6,8,'ACTIVE',now(),now(),0);
INSERT INTO programme_versions (id,programme_id,version_code,effective_from,status,created_at,updated_at,version)
VALUES (:'version_id',:'programme_id','E2E-' || :'run_code',CURRENT_DATE,'DRAFT',now(),now(),0);
INSERT INTO programme_versions (id,programme_id,version_code,effective_from,status,created_at,updated_at,version)
VALUES (:'target_version_id',:'target_programme_id','TARGET-' || :'run_code',CURRENT_DATE,'DRAFT',now(),now(),0);
INSERT INTO modules (id,code,name,description,owning_academic_unit_id,credit_value,academic_level,status,created_at,updated_at,version)
VALUES (:'module_id','M-' || :'run_code','Registration Workflow Module','Registration workflow proof Module',:'unit_id',12.00,1,'ACTIVE',now(),now(),0);
INSERT INTO modules (id,code,name,description,owning_academic_unit_id,credit_value,academic_level,status,created_at,updated_at,version)
VALUES (:'elective_module_id','E-' || :'run_code','Registration Amendment Elective','Registration amendment proof Module',:'unit_id',6.00,1,'ACTIVE',now(),now(),0);
INSERT INTO curriculum_modules (id,programme_version_id,module_id,period_number,module_type,credit_value,minimum_mark_required,sort_order,created_at,updated_at,version)
VALUES (:'curriculum_id',:'version_id',:'module_id',1,'COMPULSORY',12.00,50.00,1,now(),now(),0);
INSERT INTO curriculum_modules (id,programme_version_id,module_id,period_number,module_type,credit_value,minimum_mark_required,sort_order,created_at,updated_at,version)
VALUES (:'elective_curriculum_id',:'version_id',:'elective_module_id',1,'ELECTIVE',6.00,50.00,2,now(),now(),0);
UPDATE programme_versions
SET status='APPROVED', approved_by_user_id=gen_random_uuid(), approved_at=now(), updated_at=now(), version=version+1
WHERE id IN (:'version_id'::uuid, :'target_version_id'::uuid);
SQL

docker exec -i "${postgres_container}" psql -q -U postgres -d emhare_student_records \
  -v ON_ERROR_STOP=1 \
  -v student_id="${student_id}" -v user_id="${staff_keycloak_user_id}" \
  -v offer_id="${source_offer_id}" -v enrolment_id="${programme_enrolment_id}" \
  -v programme_id="${programme_id}" -v version_id="${programme_version_id}" \
  -v window_id="${registration_window_id}" -v period_id="${academic_period_id}" \
  -v level_id="${programme_level_id}" -v unit_id="${academic_unit_id}" \
  -v run_code="${test_run_code}" >/dev/null <<'SQL'
INSERT INTO students (
  id,student_number,user_id,source_applicant_id,source_applicant_number,source_application_id,
  source_offer_id,applicant_category_code,first_name,last_name,primary_email,status,activated_at,
  created_at,updated_at,version)
VALUES (:'student_id','STU-' || :'run_code',:'user_id',gen_random_uuid(),'APL-' || :'run_code',gen_random_uuid(),
  :'offer_id','LOCAL','Tariro','Moyo','student@example.test','ACTIVE',now(),now(),now(),0);
INSERT INTO student_programme_enrolments (
  id,student_id,source_offer_id,source_programme_choice_id,programme_id,programme_version_id,
  programme_code,programme_name,intake_id,commencement_date,status,status_reason,approved_at,
  created_at,updated_at,version)
VALUES (:'enrolment_id',:'student_id',:'offer_id',gen_random_uuid(),:'programme_id',:'version_id',
  'E' || :'run_code','Registration Workflow Test',gen_random_uuid(),CURRENT_DATE,'ACTIVE',
  'Provisioned for registration workflow proof',now(),now(),now(),0);
INSERT INTO registration_windows (
  id,code,name,academic_period_id,window_type,opens_at,closes_at,status,
  programme_level_id,academic_unit_id,programme_id,student_type_code,study_stage,
  minimum_module_count,maximum_module_count,minimum_credits,maximum_credits,rule_configuration_json,
  requested_by_user_id,requested_at,approved_by_user_id,approved_at,approval_reason,
  created_at,updated_at,version)
VALUES (:'window_id','E2E-NORMAL-' || :'window_id','E2E normal registration',:'period_id',
  'NORMAL',now() - interval '1 day',now() + interval '1 day','ACTIVE',:'level_id',
  :'unit_id',:'programme_id','REGULAR',1,1,6,12,72,'{"requireFinancialClearance":true}'::jsonb,
  gen_random_uuid(),now() - interval '2 days',
  gen_random_uuid(),now() - interval '1 day','Independent E2E policy approval',now(),now(),0);
SQL

current_step='creating the disposable USD student Finance account'
docker exec -i "${postgres_container}" psql -q -U postgres -d emhare_finance \
  -v ON_ERROR_STOP=1 -v account_id="${finance_account_id}" -v student_id="${student_id}" \
  -v user_id="${staff_keycloak_user_id}" -v offer_id="${source_offer_id}" \
  -v run_code="${test_run_code}" >/dev/null <<'SQL'
INSERT INTO student_finance_accounts (
  id,account_number,student_id,student_number,user_id,source_offer_id,primary_email,
  base_currency_code,status,opened_at,created_at,updated_at,version)
VALUES (:'account_id','STU-' || :'run_code',:'student_id','STU-' || :'run_code',:'user_id',
  :'offer_id','student@example.test','USD','ACTIVE',now(),now(),now(),0);
SQL

current_step='creating and independently activating the Finance clearance policy'
effective_finance_policy_id=$(docker exec "${postgres_container}" psql -qAt -U postgres -d emhare_finance -c \
  "SELECT id FROM student_financial_clearance_policies WHERE academic_period_id='${academic_period_id}'::uuid AND status='ACTIVE' AND deleted_at IS NULL AND valid_from<=now() AND (valid_until IS NULL OR valid_until>now()) LIMIT 1")
if [[ -z "${effective_finance_policy_id}" ]]; then
  finance_policy=$(curl -fsS -X POST "${finance_base_url}/api/finance/registration-clearance-policies" \
    -H "Authorization: Bearer ${access_token}" -H 'Content-Type: application/json' \
    -d "$(jq -nc --arg code "E2E-${test_run_code}" --arg period "${academic_period_id}" \
      '{code:$code,name:"E2E registration clearance",academicPeriodId:$period,maximumOutstandingBaseAmount:0,validFrom:"2020-01-01T00:00:00Z",validUntil:null}')")
  finance_policy_id=$(jq -er .id <<<"${finance_policy}")
  finance_policy=$(curl -fsS -X POST \
    "${finance_base_url}/api/finance/registration-clearance-policies/${finance_policy_id}/activate" \
    -H "Authorization: Bearer ${reviewer_access_token}" -H 'Content-Type: application/json' \
    -d '{"reason":"Independently approved for the isolated registration E2E proof."}')
  [[ $(jq -er '.status == "ACTIVE" and .approvedByUserId != .requestedByUserId' <<<"${finance_policy}") == true ]]
  effective_finance_policy_id="${finance_policy_id}"
fi

current_step='creating curriculum-governed registration'
registration=$(curl -fsS -X POST "${student_records_base_url}/api/student-records/registrations" \
  -H "Authorization: Bearer ${access_token}" -H 'Content-Type: application/json' \
  -d "$(jq -nc --arg student "${student_id}" --arg enrolment "${programme_enrolment_id}" \
    --arg period "${academic_period_id}" \
    '{studentId:$student,programmeEnrolmentId:$enrolment,academicPeriodId:$period,programmePeriodNumber:1,registrationType:"NORMAL",selectedElectiveCurriculumModuleIds:[]}')")
registration_id=$(jq -er .id <<<"${registration}")
[[ $(jq -er '.status == "DRAFT" and .financialClearanceRequestSequence == 1 and (.modules | length) == 1 and .modules[0].selectionSource == "AUTO_COMPULSORY"' <<<"${registration}") == true ]]

current_step='waiting for Finance clearance evaluation and Student Records projection'
finance_clearance_count=0
student_clearance_count=0
for _ in {1..45}; do
  finance_clearance_count=$(docker exec "${postgres_container}" psql -qAt -U postgres -d emhare_finance -c \
    "SELECT count(*) FROM student_financial_clearance_evaluations WHERE registration_session_id='${registration_id}'::uuid AND cleared")
  student_clearance_count=$(docker exec "${postgres_container}" psql -qAt -U postgres -d emhare_student_records -c \
    "SELECT count(*) FROM student_financial_clearance_projections WHERE programme_enrolment_id='${programme_enrolment_id}'::uuid AND academic_period_id='${academic_period_id}'::uuid AND cleared")
  [[ "${finance_clearance_count}" == '1' && "${student_clearance_count}" == '1' ]] && break
  sleep 1
done
[[ "${finance_clearance_count}" == '1' && "${student_clearance_count}" == '1' ]]

current_step='completing registration with automatic confirmation and roster publication'
registration_version=$(jq -er .version <<<"${registration}")
registration=$(curl -fsS -X POST "${student_records_base_url}/api/student-records/registrations/${registration_id}/complete" \
  -H "Authorization: Bearer ${access_token}" -H 'Content-Type: application/json' \
  -d "$(jq -nc --argjson version "$(jq -er .version <<<"${registration}")" \
    '{expectedVersion:$version,reason:"Student and approved curriculum load verified."}')")

[[ $(jq -er '.status == "CONFIRMED" and .automaticallyConfirmed and .academicApprovedAt == null and .confirmedAt != null' <<<"${registration}") == true ]]

current_step='retrying completion without duplicating audit or events'
registration=$(curl -fsS -X POST "${student_records_base_url}/api/student-records/registrations/${registration_id}/complete" \
  -H "Authorization: Bearer ${access_token}" -H 'Content-Type: application/json' \
  -d "$(jq -nc --argjson version "${registration_version}" \
    '{expectedVersion:$version,reason:"Student and approved curriculum load verified."}')")
[[ $(jq -er '.status == "CONFIRMED" and .confirmedAt != null' <<<"${registration}") == true ]]

current_step='waiting for Assessment roster projection'
for _ in {1..30}; do
  projected_count=$(docker exec "${postgres_container}" psql -qAt -U postgres -d emhare_assessment_results -c \
    "SELECT count(*) FROM assessment_roster_entries entry JOIN registration_roster_imports import ON import.id=entry.roster_import_id WHERE import.registration_session_id='${registration_id}'::uuid")
  [[ "${projected_count}" == '1' ]] && break
  sleep 1
done
[[ "${projected_count}" == '1' ]]

current_step='requesting and independently approving a registration amendment'
amendment=$(curl -fsS -X POST \
  "${student_records_base_url}/api/student-records/registration-amendments" \
  -H "Authorization: Bearer ${access_token}" -H 'Content-Type: application/json' \
  -d "$(jq -nc --arg registration "${registration_id}" \
    --arg compulsory "${curriculum_module_id}" --arg elective "${elective_curriculum_module_id}" \
    '{registrationSessionId:$registration,proposedCurriculumModuleIds:[$compulsory,$elective],reason:"Add the governed elective Module for the E2E amendment proof."}')")
amendment_id=$(jq -er .id <<<"${amendment}")
[[ $(jq -er '.status == "REQUESTED" and .approvalRequired' <<<"${amendment}") == true ]]
amendment=$(curl -fsS -X POST \
  "${student_records_base_url}/api/student-records/registration-amendments/${amendment_id}/decision" \
  -H "Authorization: Bearer ${reviewer_access_token}" -H 'Content-Type: application/json' \
  -d '{"approve":true,"reason":"Independent approval after checking curriculum membership and registration limits."}')
[[ $(jq -er '.status == "APPLIED" and .decidedByUserId != .requestedByUserId' <<<"${amendment}") == true ]]
registered_module_count=$(docker exec "${postgres_container}" psql -qAt -U postgres -d emhare_student_records -c \
  "SELECT count(*) FROM registration_modules WHERE registration_session_id='${registration_id}'::uuid AND deleted_at IS NULL")
[[ "${registered_module_count}" == '2' ]]

current_step='requesting and materialising the requester-owned registration report'
report_request=$(curl -fsS -X POST \
  "${student_records_base_url}/api/student-records/registration-reports/requests" \
  -H "Authorization: Bearer ${access_token}" -H 'Content-Type: application/json' \
  -d "$(jq -nc --arg period "${academic_period_id}" --arg programme "${programme_id}" \
    --arg unit "${academic_unit_id}" \
    '{reportType:"REGISTRATION_PROGRESS",outputFormat:"CSV",academicPeriodId:$period,programmeId:$programme,academicUnitId:$unit,moduleId:null}')")
report_request_id=$(jq -er .id <<<"${report_request}")
report_status='REQUESTED'
for _ in {1..45}; do
  report_state=$(curl -fsS -G \
    "${student_records_base_url}/api/student-records/registration-reports/requests" \
    -H "Authorization: Bearer ${access_token}" --data-urlencode page=0 --data-urlencode size=100)
  report_status=$(jq -r --arg id "${report_request_id}" '.content[] | select(.id == $id) | .status' <<<"${report_state}")
  generated_document_id=$(jq -r --arg id "${report_request_id}" '.content[] | select(.id == $id) | .generatedDocumentId // empty' <<<"${report_state}")
  [[ "${report_status}" == 'COMPLETED' && -n "${generated_document_id}" ]] && break
  [[ "${report_status}" == 'FAILED' ]] && break
  sleep 1
done
[[ "${report_status}" == 'COMPLETED' && -n "${generated_document_id}" ]]
document_download=$(curl -fsS -G \
  "${documents_base_url}/api/documents/${generated_document_id}/registration-report-download" \
  -H "Authorization: Bearer ${access_token}" --data-urlencode disposition=attachment)
report_download_url=$(jq -er .downloadUrl <<<"${document_download}")
report_csv=$(curl -fsS "${report_download_url}")
[[ "${report_csv}" == *"Registration number"* && "${report_csv}" == *"STU-${test_run_code}"* ]]

current_step='requesting the sequential same-unit programme transfer'
transfer=$(curl -fsS -X POST \
  "${student_records_base_url}/api/student-records/programme-transfers" \
  -H "Authorization: Bearer ${access_token}" -H 'Content-Type: application/json' \
  -d "$(jq -nc --arg student "${student_id}" --arg source "${programme_enrolment_id}" \
    --arg programme "${target_programme_id}" --arg version "${target_programme_version_id}" \
    --arg date "$(date +%F)" \
    '{studentId:$student,sourceEnrolmentId:$source,targetProgrammeId:$programme,targetProgrammeVersionId:$version,transferKind:"INTERNAL_TRANSFER",requestedSpecialisation:null,effectiveDate:$date,equivalenceEvidence:{reviewed:true},reason:"Move the student through the governed programme transfer E2E route."}')")
transfer_request_id=$(jq -er .id <<<"${transfer}")
[[ $(jq -er '.status == "REQUESTED" and .currentDecisionStage == "CURRENT_DEPARTMENT_REVIEW" and ([.decisions[] | select(.status == "SKIPPED")] | length) == 2' <<<"${transfer}") == true ]]

current_step='proving out-of-order programme-transfer decisions are blocked'
out_of_order_response=$(curl -sS -w $'\n%{http_code}' -X POST \
  "${student_records_base_url}/api/student-records/programme-transfers/${transfer_request_id}/final-decision" \
  -H "Authorization: Bearer ${reviewer_access_token}" -H 'Content-Type: application/json' \
  -d '{"approve":true,"reason":"This intentionally out-of-order decision must be rejected.","evidence":{"e2e":true}}')
out_of_order_status=${out_of_order_response##*$'\n'}
[[ "${out_of_order_status}" == '409' ]]

current_step='approving the ordered department, faculty, credit, and Registry transfer route'
transfer=$(curl -fsS -X POST \
  "${student_records_base_url}/api/student-records/programme-transfers/${transfer_request_id}/department-decision" \
  -H "Authorization: Bearer ${reviewer_access_token}" -H 'Content-Type: application/json' \
  -d '{"stage":"CURRENT_DEPARTMENT_REVIEW","approve":true,"reason":"Current department confirms the transfer evidence.","evidence":{"verified":true}}')
[[ $(jq -er '.currentDecisionStage == "CURRENT_FACULTY_APPROVAL"' <<<"${transfer}") == true ]]
transfer=$(curl -fsS -X POST \
  "${student_records_base_url}/api/student-records/programme-transfers/${transfer_request_id}/faculty-decision" \
  -H "Authorization: Bearer ${reviewer_access_token}" -H 'Content-Type: application/json' \
  -d '{"stage":"CURRENT_FACULTY_APPROVAL","approve":true,"reason":"Current faculty approves the same-faculty transfer.","evidence":{"verified":true}}')
[[ $(jq -er '.currentDecisionStage == "REGISTRY_CREDIT_EVALUATION"' <<<"${transfer}") == true ]]
transfer=$(curl -fsS -X POST \
  "${student_records_base_url}/api/student-records/programme-transfers/${transfer_request_id}/credit-evaluation" \
  -H "Authorization: Bearer ${reviewer_access_token}" -H 'Content-Type: application/json' \
  -d '{"approve":true,"reason":"Registry recorded the credit-equivalence decision.","evidence":{"creditsReviewed":true}}')
[[ $(jq -er '.currentDecisionStage == "REGISTRY_FINAL_APPROVAL"' <<<"${transfer}") == true ]]
transfer=$(curl -fsS -X POST \
  "${student_records_base_url}/api/student-records/programme-transfers/${transfer_request_id}/final-decision" \
  -H "Authorization: Bearer ${reviewer_access_token}" -H 'Content-Type: application/json' \
  -d '{"approve":true,"reason":"Registry grants final approval after all required stages.","evidence":{"routeComplete":true}}')
created_enrolment_id=$(jq -er .createdEnrolmentId <<<"${transfer}")
[[ $(jq -er '.status == "APPLIED" and .currentDecisionStage == null and ([.decisions[] | select(.status == "APPROVED")] | length) == 4 and ([.decisions[] | select(.status == "SKIPPED")] | length) == 2' <<<"${transfer}") == true ]]
transfer_enrolment_state=$(docker exec "${postgres_container}" psql -qAt -U postgres -d emhare_student_records -c \
  "SELECT string_agg(status, ',' ORDER BY id) FROM student_programme_enrolments WHERE id IN ('${programme_enrolment_id}'::uuid,'${created_enrolment_id}'::uuid)")
[[ "${transfer_enrolment_state}" == *'ACTIVE'* && "${transfer_enrolment_state}" == *'TRANSFERRED'* ]]

status_event_count=$(docker exec "${postgres_container}" psql -qAt -U postgres -d emhare_student_records -c \
  "SELECT count(*) FROM registration_status_events WHERE registration_session_id='${registration_id}'::uuid")
[[ "${status_event_count}" == '2' ]]
outbox_status=$(docker exec "${postgres_container}" psql -qAt -U postgres -d emhare_student_records -c \
  "SELECT status FROM integration_outbox WHERE payload ->> 'registrationSessionId'='${registration_id}' ORDER BY occurred_at DESC LIMIT 1")
inbox_processed=$(docker exec "${postgres_container}" psql -qAt -U postgres -d emhare_assessment_results -c \
  "SELECT processed_at IS NOT NULL FROM integration_inbox WHERE payload ->> 'registrationSessionId'='${registration_id}' LIMIT 1")

jq -n \
  --arg result PASS --arg registrationStatus "$(jq -er .status <<<"${registration}")" \
  --arg moduleCode "$(jq -er .modules[0].moduleCode <<<"${registration}")" \
  --arg outboxStatus "${outbox_status}" --arg inboxProcessed "${inbox_processed}" \
  --arg financeClearancePolicyId "${effective_finance_policy_id}" \
  --arg amendmentStatus "$(jq -er .status <<<"${amendment}")" \
  --arg reportStatus "${report_status}" --arg transferStatus "$(jq -er .status <<<"${transfer}")" \
  --argjson registeredModules "${registered_module_count}" \
  --argjson statusEvents "${status_event_count}" --argjson assessmentRosterEntries "${projected_count}" \
  '{result:$result,registrationStatus:$registrationStatus,moduleCode:$moduleCode,financeClearancePolicyId:$financeClearancePolicyId,amendmentStatus:$amendmentStatus,registeredModules:$registeredModules,reportStatus:$reportStatus,transferStatus:$transferStatus,statusEvents:$statusEvents,outboxStatus:$outboxStatus,inboxProcessed:($inboxProcessed=="t"),assessmentRosterEntries:$assessmentRosterEntries}'
