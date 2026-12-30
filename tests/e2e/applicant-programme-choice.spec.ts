import { applicantFormOptions } from "../unit/support/applicant-lookup";
import {
  expect,
  request as playwrightRequest,
  test,
  type Page,
  type TestInfo,
} from "@playwright/test";
import { spawnSync } from "node:child_process";
import { randomUUID } from "node:crypto";
import { availableProgrammeCode } from "./support/fixture-programme-codes";
import { mkdirSync, writeFileSync } from "node:fs";
import { dirname } from "node:path";

const applicantPortalUrl = process.env.APPLICANT_PORTAL_URL ?? "http://localhost:3001";
const keycloakBaseUrl = process.env.KEYCLOAK_URL ?? "http://localhost:8099";
const keycloakRealm = process.env.KEYCLOAK_REALM ?? "emhare";
const postgresContainer = process.env.POSTGRES_CONTAINER ?? "emhare-postgres";
const testPassword = "Temporary-Applicant-UI-Password-42";

type ApplicantFixture = {
  userId: string;
  username: string;
  academicUnitTypeRootId: string;
  academicUnitTypeLeafId: string;
  academicUnitRootId: string;
  academicUnitLeafId: string;
  academicYearId: string;
  intakeId: string;
  programmeLevelId: string;
  programmeTypeId: string;
  programmeId: string;
  programmeVersionId: string;
  moduleId: string;
  curriculumModuleId: string;
  examBodyId: string;
  subjectId: string;
  secondSubjectId: string;
  applicationTypeId: string;
  feeStructureId: string;
  feeCatalogueId: string;
  feeRuleId: string;
  countryId: string;
  calendarYear: number;
  codeSuffix: string;
  programmeCode: string;
  intakeName: string;
  applicationTypeName: string;
  firstRefereeEmail: string;
  secondRefereeEmail: string;
  thirdRefereeEmail: string;
};

type ApplicantFixtureOptions = {
  referenceLetterRequired?: boolean;
  route?: "UNDERGRAD" | "POSTGRAD" | "MBA" | "EDUCATION";
  minimumProgrammeChoices?: number;
  withoutCurriculum?: boolean;
};

type ApplicantLoginFixture = Pick<ApplicantFixture, "userId" | "username">;

function executeSql(database: string, sql: string, tuplesOnly = false) {
  const args = [
    "exec",
    "-i",
    postgresContainer,
    "psql",
    "-q",
    "-v",
    "ON_ERROR_STOP=1",
    "-U",
    "postgres",
    "-d",
    database,
  ];
  if (tuplesOnly) args.push("-A", "-t");
  const result = spawnSync("docker", args, { input: sql, encoding: "utf8" });
  if (result.status !== 0) throw new Error(result.stderr || result.stdout);
  return result.stdout;
}

async function keycloakAdminContext() {
  const tokenContext = await playwrightRequest.newContext();
  const tokenResponse = await tokenContext.post(
    `${keycloakBaseUrl}/realms/master/protocol/openid-connect/token`,
    {
      form: {
        client_id: "admin-cli",
        username: "admin",
        password: "admin",
        grant_type: "password",
      },
    },
  );
  expect(tokenResponse.ok()).toBeTruthy();
  const token = (await tokenResponse.json()).access_token;
  await tokenContext.dispose();
  return playwrightRequest.newContext({
    extraHTTPHeaders: {
      Authorization: `Bearer ${token}`,
      "Content-Type": "application/json",
    },
  });
}

async function createApplicantLoginFixture(): Promise<ApplicantLoginFixture> {
  const runId = randomUUID();
  const username = `applicant-route-ui-${runId}@example.test`;
  const keycloak = await keycloakAdminContext();
  const createUser = await keycloak.post(`${keycloakBaseUrl}/admin/realms/${keycloakRealm}/users`, {
    data: {
      username,
      email: username,
      firstName: "Route",
      lastName: "Applicant",
      enabled: true,
      emailVerified: true,
      credentials: [{ type: "password", value: testPassword, temporary: false }],
    },
  });
  expect(createUser.status()).toBe(201);
  const userId = createUser.headers().location!.split("/").at(-1)!;
  const applicantRole = await keycloak.get(
    `${keycloakBaseUrl}/admin/realms/${keycloakRealm}/roles/applicant`,
  );
  await keycloak.post(
    `${keycloakBaseUrl}/admin/realms/${keycloakRealm}/users/${userId}/role-mappings/realm`,
    {
      data: [await applicantRole.json()],
    },
  );
  await keycloak.dispose();
  return { userId, username };
}

async function cleanupApplicantLoginFixture(fixture: ApplicantLoginFixture | null) {
  if (!fixture) return;
  const coreUserId = executeSql(
    "emhare_core_identity",
    `SELECT id FROM users WHERE email = '${fixture.username}';`,
    true,
  ).trim();
  if (coreUserId) {
    const applicationCount = Number(
      executeSql(
        "emhare_admissions",
        `
SELECT COUNT(*) FROM applications WHERE applicant_id IN (SELECT id FROM applicants WHERE user_id = '${coreUserId}');
`,
        true,
      ).trim() || "0",
    );
    if (applicationCount === 0) {
      executeSql(
        "emhare_admissions",
        `
DELETE FROM applicants_aud WHERE user_id = '${coreUserId}';
DELETE FROM applicants WHERE user_id = '${coreUserId}';
`,
      );
      executeSql(
        "emhare_core_identity",
        `
DELETE FROM user_role_assignments_aud WHERE user_id = '${coreUserId}'; DELETE FROM user_role_assignments WHERE user_id = '${coreUserId}';
DELETE FROM login_events_aud WHERE user_id = '${coreUserId}'; DELETE FROM login_events WHERE user_id = '${coreUserId}';
DELETE FROM users_aud WHERE id = '${coreUserId}'; DELETE FROM users WHERE id = '${coreUserId}';
`,
      );
    }
  }
  const keycloak = await keycloakAdminContext();
  await keycloak.delete(`${keycloakBaseUrl}/admin/realms/${keycloakRealm}/users/${fixture.userId}`);
  await keycloak.dispose();
}

async function createFixture(options: ApplicantFixtureOptions = {}): Promise<ApplicantFixture> {
  const admissionRoute = options.route ?? "UNDERGRAD";
  const minimumProgrammeChoices = options.minimumProgrammeChoices ?? 1;
  const isPostgraduateProgramme = admissionRoute !== "UNDERGRAD";
  const requiresEmploymentHistory = admissionRoute !== "UNDERGRAD";
  const refereeMinimumRecords =
    admissionRoute === "POSTGRAD" ? 2 : admissionRoute === "UNDERGRAD" ? 0 : 3;
  const requiresMbaDeclarations = admissionRoute === "MBA";
  const programmeName =
    admissionRoute === "MBA"
      ? "Master of Business Administration"
      : admissionRoute === "POSTGRAD"
        ? "Master of Data Science"
        : admissionRoute === "EDUCATION"
          ? "Master of Education"
          : "Browser Verified Programme";
  const applicationTypeName =
    admissionRoute === "MBA"
      ? "Master of Business Administration"
      : admissionRoute === "POSTGRAD"
        ? "Postgraduate"
        : admissionRoute === "EDUCATION"
          ? "Education"
          : "Undergraduate";
  const programmeCodePrefix =
    admissionRoute === "MBA"
      ? "MBA"
      : admissionRoute === "POSTGRAD"
        ? "PG"
        : admissionRoute === "EDUCATION"
          ? "ED"
          : "UG";
  const runId = randomUUID();
  const codeSuffix = runId.replaceAll("-", "").slice(0, 8).toUpperCase();
  const username = `applicant-programme-${runId}@example.test`;
  const keycloak = await keycloakAdminContext();
  const createUser = await keycloak.post(`${keycloakBaseUrl}/admin/realms/${keycloakRealm}/users`, {
    data: {
      username,
      email: username,
      firstName: "Browser",
      lastName: "Applicant",
      enabled: true,
      emailVerified: true,
      credentials: [{ type: "password", value: testPassword, temporary: false }],
    },
  });
  expect(createUser.status()).toBe(201);
  const userId = createUser.headers().location!.split("/").at(-1)!;
  const applicantRole = await keycloak.get(
    `${keycloakBaseUrl}/admin/realms/${keycloakRealm}/roles/applicant`,
  );
  await keycloak.post(
    `${keycloakBaseUrl}/admin/realms/${keycloakRealm}/users/${userId}/role-mappings/realm`,
    {
      data: [await applicantRole.json()],
    },
  );
  await keycloak.dispose();

  const academicUnitTypeRootId = executeSql(
    "emhare_academic_setup",
    "SELECT id FROM academic_unit_types WHERE code = 'FACULTY' AND deleted_at IS NULL;",
    true,
  ).trim();
  const academicUnitTypeLeafId = executeSql(
    "emhare_academic_setup",
    "SELECT id FROM academic_unit_types WHERE code = 'DEPARTMENT' AND deleted_at IS NULL;",
    true,
  ).trim();
  if (!academicUnitTypeRootId || !academicUnitTypeLeafId)
    throw new Error(
      "Canonical FACULTY and DEPARTMENT academic unit types are required for the browser fixture.",
    );
  const calendarYear = 6000 + (Number.parseInt(codeSuffix.slice(0, 4), 16) % 3000);
  const fixture: ApplicantFixture = {
    userId,
    username,
    academicUnitTypeRootId,
    academicUnitTypeLeafId,
    academicUnitRootId: randomUUID(),
    academicUnitLeafId: randomUUID(),
    academicYearId: executeSql(
      "emhare_academic_setup",
      "SELECT id FROM academic_years WHERE status = 'OPEN' AND CURRENT_DATE BETWEEN start_date AND end_date AND deleted_at IS NULL ORDER BY start_date DESC LIMIT 1;",
      true,
    ).trim(),
    intakeId: randomUUID(),
    programmeLevelId: randomUUID(),
    programmeTypeId: randomUUID(),
    programmeId: randomUUID(),
    programmeVersionId: randomUUID(),
    moduleId: randomUUID(),
    curriculumModuleId: randomUUID(),
    examBodyId: randomUUID(),
    subjectId: randomUUID(),
    secondSubjectId: randomUUID(),
    applicationTypeId: randomUUID(),
    feeStructureId: randomUUID(),
    feeCatalogueId: randomUUID(),
    feeRuleId: randomUUID(),
    countryId: executeSql(
      "emhare_core_identity",
      "SELECT id FROM countries WHERE iso2_code = 'ZW' AND deleted_at IS NULL;",
      true,
    ).trim(),
    calendarYear,
    codeSuffix,
    programmeCode: "",
    intakeName: `Browser E2E Intake ${codeSuffix}`,
    applicationTypeName: `${applicationTypeName} ${codeSuffix}`,
    firstRefereeEmail: `referee-one-${codeSuffix.toLowerCase()}@example.test`,
    secondRefereeEmail: `referee-two-${codeSuffix.toLowerCase()}@example.test`,
    thirdRefereeEmail: `referee-three-${codeSuffix.toLowerCase()}@example.test`,
  };
  const year = calendarYear;
  const uniqueSortOrder = Number.parseInt(codeSuffix.slice(0, 7), 16);
  fixture.programmeCode = executeSql(
    "emhare_academic_setup",
    `
BEGIN;
INSERT INTO academic_units (id, academic_unit_type_id, parent_id, code, name, status, created_at, updated_at, version) VALUES
('${fixture.academicUnitRootId}', '${fixture.academicUnitTypeRootId}', null, 'BSI_${codeSuffix}', 'Faculty of Science', 'ACTIVE', now(), now(), 0),
('${fixture.academicUnitLeafId}', '${fixture.academicUnitTypeLeafId}', '${fixture.academicUnitRootId}', 'BCO_${codeSuffix}', 'Department of Computing', 'ACTIVE', now(), now(), 0);
INSERT INTO intakes (id, academic_year_id, code, name, starts_on, ends_on, status, maximum_programme_choices, created_at, updated_at, version)
VALUES ('${fixture.intakeId}', '${fixture.academicYearId}', 'BI_${codeSuffix}', '${fixture.intakeName}', CURRENT_DATE - 1, CURRENT_DATE + 30, 'DRAFT', 3, now(), now(), 0);
INSERT INTO programme_levels (id, code, name, sort_order, status, created_at, updated_at, version)
VALUES ('${fixture.programmeLevelId}', '${isPostgraduateProgramme ? "BPG" : "BUG"}_${codeSuffix}', '${isPostgraduateProgramme ? "Postgraduate" : "Undergraduate"}', ${uniqueSortOrder}, 'ACTIVE', now(), now(), 0);
INSERT INTO programme_types (id, code, name, status, created_at, updated_at, version)
VALUES ('${fixture.programmeTypeId}', '${admissionRoute}_${codeSuffix}', '${programmeName}', 'ACTIVE', now(), now(), 0);
INSERT INTO intake_programme_level_targets (id, intake_id, programme_level_id, created_at, updated_at, version)
VALUES (gen_random_uuid(), '${fixture.intakeId}', '${fixture.programmeLevelId}', now(), now(), 0);
UPDATE intakes SET status = 'OPEN', updated_at = now(), version = 1 WHERE id = '${fixture.intakeId}';
INSERT INTO modules (id, owning_academic_unit_id, code, name, description, credit_value, academic_level, status, created_at, updated_at, version)
VALUES ('${fixture.moduleId}', '${fixture.academicUnitLeafId}', 'BCS_${codeSuffix}', 'Programming Fundamentals', 'Browser fixture Module.', 12.00, 1, 'ACTIVE', now(), now(), 0);
LOCK TABLE programmes IN SHARE ROW EXCLUSIVE MODE;
INSERT INTO programmes (id, owning_academic_unit_id, programme_type_id, programme_level_id, code, name, award_name, minimum_duration_periods, maximum_duration_periods, status, created_at, updated_at, version)
VALUES ('${fixture.programmeId}', '${fixture.academicUnitLeafId}', '${fixture.programmeTypeId}', '${fixture.programmeLevelId}', ${availableProgrammeCode(programmeCodePrefix, codeSuffix)}, '${programmeName}', '${isPostgraduateProgramme ? programmeName : "Bachelor of Science Honours Degree"}', ${isPostgraduateProgramme ? 4 : 8}, ${isPostgraduateProgramme ? 6 : 12}, 'ACTIVE', now(), now(), 0);
${
  options.withoutCurriculum
    ? ""
    : `INSERT INTO programme_versions (id, programme_id, version_code, effective_from, status, created_at, updated_at, version)
VALUES ('${fixture.programmeVersionId}', '${fixture.programmeId}', '${year}.1', CURRENT_DATE - 1, 'DRAFT', now(), now(), 0);
INSERT INTO curriculum_modules (id, programme_version_id, module_id, period_number, module_type, credit_value, minimum_mark_required, sort_order, created_at, updated_at, version)
VALUES ('${fixture.curriculumModuleId}', '${fixture.programmeVersionId}', '${fixture.moduleId}', 1, 'COMPULSORY', 12.00, 50.00, 1, now(), now(), 0);
UPDATE programme_versions SET status = 'APPROVED', approved_by_user_id = '${userId}', approved_at = now(), version = 1 WHERE id = '${fixture.programmeVersionId}';
`
}
SELECT code FROM programmes WHERE id = '${fixture.programmeId}';
COMMIT;
`,
    true,
  ).trim();
  executeSql(
    "emhare_finance",
    `
BEGIN;
INSERT INTO finance_fee_catalogues (
  id, code, name, description, charge_type, receivable_account_code,
  revenue_account_code, base_currency_code, status, prepared_by_user_id,
  activated_by_user_id, activated_at, activation_reason, created_at, updated_at, version)
VALUES (
  '${fixture.feeCatalogueId}', 'APP-${codeSuffix}', 'Application fee ${codeSuffix}',
  'Playwright-governed application fee.', 'APPLICATION', 'AR-APPLICATION',
  'REV-APPLICATION', 'USD', 'ACTIVE', '${userId}', gen_random_uuid(), now(),
  'Independent Finance activation for browser verification.', now(), now(), 0);
INSERT INTO finance_fee_structures (
  id, code, name, description, fee_context, scope_type, scope_reference_id,
  scope_reference_code, scope_reference_name, programme_level_id,
  programme_level_code, programme_level_name, transaction_currency_code,
  effective_from, status, prepared_by_user_id, activated_by_user_id,
  activated_at, activation_reason, created_at, updated_at, version)
VALUES (
  '${fixture.feeStructureId}', 'APP-STRUCT-${codeSuffix}', 'Application fee structure ${codeSuffix}',
  'Playwright-governed application fee structure.', 'APPLICATION', 'PROGRAMME_LEVEL',
  '${fixture.programmeLevelId}', '${isPostgraduateProgramme ? "BPG" : "BUG"}_${codeSuffix}',
  '${isPostgraduateProgramme ? "Postgraduate" : "Undergraduate"}', '${fixture.programmeLevelId}',
  '${isPostgraduateProgramme ? "BPG" : "BUG"}_${codeSuffix}',
  '${isPostgraduateProgramme ? "Postgraduate" : "Undergraduate"}', 'USD',
  now() - interval '1 day', 'ACTIVE', '${userId}', gen_random_uuid(), now(),
  'Independent Finance activation for browser verification.', now(), now(), 0);
INSERT INTO finance_fee_rules (
  id, fee_catalogue_id, fee_structure_id, structure_line_number,
  structure_line_description, rule_version, transaction_currency_code,
  transaction_amount, base_currency_code, base_amount, rating_status,
  effective_from, status, prepared_by_user_id, created_at, updated_at, version)
VALUES (
  '${fixture.feeRuleId}', '${fixture.feeCatalogueId}', '${fixture.feeStructureId}', 1,
  'Application processing fee', 1, 'USD', 25.00, 'USD', 25.00, 'RATED',
  now() - interval '1 day', 'DRAFT', '${userId}', now(), now(), 0);
INSERT INTO finance_fee_rule_scopes (
  id, fee_rule_id, scope_dimension, reference_id, reference_code, reference_name,
  created_at, updated_at, version)
VALUES (
  gen_random_uuid(), '${fixture.feeRuleId}', 'PROGRAMME_LEVEL', '${fixture.programmeLevelId}',
  '${isPostgraduateProgramme ? "BPG" : "BUG"}_${codeSuffix}',
  '${isPostgraduateProgramme ? "Postgraduate" : "Undergraduate"}', now(), now(), 0);
UPDATE finance_fee_rules
SET status = 'APPROVED', approved_by_user_id = gen_random_uuid(), approved_at = now(),
    approval_reason = 'Independent Finance approval for browser verification.', version = 1
WHERE id = '${fixture.feeRuleId}';
COMMIT;
`,
  );
  executeSql(
    "emhare_admissions",
    `
INSERT INTO application_types (
  id, code, name, requires_employment_history, requires_referees, reference_letter_required, is_active,
  finance_fee_structure_id, finance_fee_structure_code, finance_fee_structure_name,
  fee_policy_status, fee_policy_decided_by_user_id, fee_policy_decided_at,
  created_at, updated_at, version)
VALUES (
  '${fixture.applicationTypeId}', '${admissionRoute}-E2E-${runId.slice(0, 8)}',
  '${fixture.applicationTypeName}', ${requiresEmploymentHistory}, ${refereeMinimumRecords > 0}, ${options.referenceLetterRequired ?? false}, true,
  '${fixture.feeStructureId}', 'APP-STRUCT-${codeSuffix}', 'Application fee structure ${codeSuffix}',
  'FEE_STRUCTURE', '${userId}', now(), now(), now(), 0);
INSERT INTO application_type_programme_mappings (
  id, application_type_id, programme_id, programme_code, programme_name, is_active,
  created_at, updated_at, version)
VALUES (gen_random_uuid(), '${fixture.applicationTypeId}', '${fixture.programmeId}', '${fixture.programmeCode}',
  '${programmeName}', true,
  now(), now(), 0);
INSERT INTO application_type_sections (
  id, application_type_id, section_code, section_name, is_required, is_repeatable,
  minimum_records, sort_order, is_active, created_at, updated_at, version)
VALUES
(gen_random_uuid(), '${fixture.applicationTypeId}', 'PERSONAL_DETAILS', 'Applicant details', true, false, 0, 10, true, now(), now(), 0),
(gen_random_uuid(), '${fixture.applicationTypeId}', 'NEXT_OF_KIN', 'Next of kin', true, true, 1, 20, true, now(), now(), 0),
(gen_random_uuid(), '${fixture.applicationTypeId}', 'QUALIFICATIONS', 'Qualifications', true, true, 1, 30, true, now(), now(), 0),
${requiresEmploymentHistory ? `(gen_random_uuid(), '${fixture.applicationTypeId}', 'EMPLOYMENT_HISTORY', 'Employment history', true, true, 1, 40, true, now(), now(), 0),` : ""}
${
  requiresMbaDeclarations
    ? `(gen_random_uuid(), '${fixture.applicationTypeId}', 'PRIOR_UZ_STUDY', 'Previous UZ study', true, false, 0, 42, true, now(), now(), 0),
(gen_random_uuid(), '${fixture.applicationTypeId}', 'PROFESSIONAL_ACHIEVEMENTS', 'Professional achievements', true, true, 0, 44, true, now(), now(), 0),`
    : ""
}
${refereeMinimumRecords > 0 ? `(gen_random_uuid(), '${fixture.applicationTypeId}', 'REFEREES', 'Referees', true, true, ${refereeMinimumRecords}, 50, true, now(), now(), 0),` : ""}
(gen_random_uuid(), '${fixture.applicationTypeId}', 'PROGRAMME_CHOICES', 'Programme choices', true, true, ${minimumProgrammeChoices}, 60, true, now(), now(), 0),
(gen_random_uuid(), '${fixture.applicationTypeId}', 'DOCUMENTS', 'Supporting documents', true, true, 0, 70, true, now(), now(), 0),
(gen_random_uuid(), '${fixture.applicationTypeId}', 'REVIEW_DECLARATION', 'Review and declaration', true, false, 0, 90, true, now(), now(), 0);
INSERT INTO application_type_document_requirements (id, application_type_id, requirement_code, requirement_name, is_required, capture_section_code, sort_order, is_active, created_at, updated_at, version)
VALUES
(gen_random_uuid(), '${fixture.applicationTypeId}', 'NATIONAL_ID', 'National ID', true, 'PERSONAL_DETAILS', 10, true, now(), now(), 0),
(gen_random_uuid(), '${fixture.applicationTypeId}', 'BIRTH_CERTIFICATE', 'Birth Certificate', true, 'PERSONAL_DETAILS', 20, true, now(), now(), 0);
INSERT INTO exam_bodies (id, code, name, country_id, is_active, created_at, updated_at, version)
VALUES ('${fixture.examBodyId}', 'ZIMSEC_${codeSuffix}', 'Zimbabwe School Examinations Council ${codeSuffix}', '${fixture.countryId}', true, now(), now(), 0);
INSERT INTO admission_subjects (id, code, name, level, subject_group_code, is_active, created_at, updated_at, version)
VALUES
('${fixture.subjectId}', 'ENG_${codeSuffix}', 'English Language ${codeSuffix}', 'O_LEVEL', 'LANGUAGE', true, now(), now(), 0),
('${fixture.secondSubjectId}', 'MATH_${codeSuffix}', 'Mathematics ${codeSuffix}', 'O_LEVEL', 'SCIENCE', true, now(), now(), 0);
`,
  );
  return fixture;
}

async function cleanupFixture(fixture: ApplicantFixture | null) {
  if (!fixture) return;
  const coreUserId = executeSql(
    "emhare_core_identity",
    `SELECT id FROM users WHERE email = '${fixture.username}';`,
    true,
  ).trim();
  if (coreUserId) {
    executeSql(
      "emhare_admissions",
      `
DELETE FROM applicant_qualification_results_aud WHERE qualification_sitting_id IN (SELECT id FROM applicant_qualification_sittings WHERE application_id IN (SELECT id FROM applications WHERE applicant_id IN (SELECT id FROM applicants WHERE user_id = '${coreUserId}')));
DELETE FROM applicant_qualification_results WHERE qualification_sitting_id IN (SELECT id FROM applicant_qualification_sittings WHERE application_id IN (SELECT id FROM applications WHERE applicant_id IN (SELECT id FROM applicants WHERE user_id = '${coreUserId}')));
DELETE FROM applicant_qualification_sittings_aud WHERE application_id IN (SELECT id FROM applications WHERE applicant_id IN (SELECT id FROM applicants WHERE user_id = '${coreUserId}'));
DELETE FROM applicant_qualification_sittings WHERE application_id IN (SELECT id FROM applications WHERE applicant_id IN (SELECT id FROM applicants WHERE user_id = '${coreUserId}'));
DELETE FROM applicant_next_of_kin_aud WHERE applicant_id IN (SELECT id FROM applicants WHERE user_id = '${coreUserId}');
DELETE FROM applicant_next_of_kin WHERE applicant_id IN (SELECT id FROM applicants WHERE user_id = '${coreUserId}');
DELETE FROM applicant_employment_histories_aud WHERE applicant_id IN (SELECT id FROM applicants WHERE user_id = '${coreUserId}');
DELETE FROM applicant_employment_histories WHERE applicant_id IN (SELECT id FROM applicants WHERE user_id = '${coreUserId}');
DELETE FROM applicant_referee_invitations_aud WHERE application_id IN (SELECT id FROM applications WHERE applicant_id IN (SELECT id FROM applicants WHERE user_id = '${coreUserId}'));
DELETE FROM applicant_referee_invitations WHERE application_id IN (SELECT id FROM applications WHERE applicant_id IN (SELECT id FROM applicants WHERE user_id = '${coreUserId}'));
DELETE FROM application_referee_nominations_aud WHERE application_id IN (SELECT id FROM applications WHERE applicant_id IN (SELECT id FROM applicants WHERE user_id = '${coreUserId}'));
DELETE FROM application_referee_nominations WHERE application_id IN (SELECT id FROM applications WHERE applicant_id IN (SELECT id FROM applicants WHERE user_id = '${coreUserId}'));
DELETE FROM applicant_referees_aud WHERE applicant_id IN (SELECT id FROM applicants WHERE user_id = '${coreUserId}');
DELETE FROM applicant_referees WHERE applicant_id IN (SELECT id FROM applicants WHERE user_id = '${coreUserId}');
DELETE FROM application_prior_uz_declarations_aud WHERE application_id IN (SELECT id FROM applications WHERE applicant_id IN (SELECT id FROM applicants WHERE user_id = '${coreUserId}'));
DELETE FROM application_prior_uz_declarations WHERE application_id IN (SELECT id FROM applications WHERE applicant_id IN (SELECT id FROM applicants WHERE user_id = '${coreUserId}'));
DELETE FROM application_professional_achievements_aud WHERE application_id IN (SELECT id FROM applications WHERE applicant_id IN (SELECT id FROM applicants WHERE user_id = '${coreUserId}'));
DELETE FROM application_professional_achievements WHERE application_id IN (SELECT id FROM applications WHERE applicant_id IN (SELECT id FROM applicants WHERE user_id = '${coreUserId}'));
DELETE FROM application_payment_references_aud WHERE application_id IN (SELECT id FROM applications WHERE applicant_id IN (SELECT id FROM applicants WHERE user_id = '${coreUserId}'));
DELETE FROM application_payment_references WHERE application_id IN (SELECT id FROM applications WHERE applicant_id IN (SELECT id FROM applicants WHERE user_id = '${coreUserId}'));
DELETE FROM application_documents_aud WHERE application_id IN (SELECT id FROM applications WHERE applicant_id IN (SELECT id FROM applicants WHERE user_id = '${coreUserId}'));
DELETE FROM application_documents WHERE application_id IN (SELECT id FROM applications WHERE applicant_id IN (SELECT id FROM applicants WHERE user_id = '${coreUserId}'));
DELETE FROM application_document_requirement_snapshots_aud WHERE application_id IN (SELECT id FROM applications WHERE applicant_id IN (SELECT id FROM applicants WHERE user_id = '${coreUserId}'));
DELETE FROM application_document_requirement_snapshots WHERE application_id IN (SELECT id FROM applications WHERE applicant_id IN (SELECT id FROM applicants WHERE user_id = '${coreUserId}'));
DELETE FROM application_programme_option_snapshots_aud WHERE application_id IN (SELECT id FROM applications WHERE applicant_id IN (SELECT id FROM applicants WHERE user_id = '${coreUserId}'));
DELETE FROM application_programme_option_snapshots WHERE application_id IN (SELECT id FROM applications WHERE applicant_id IN (SELECT id FROM applicants WHERE user_id = '${coreUserId}'));
DELETE FROM application_accommodation_requests_aud WHERE application_id IN (SELECT id FROM applications WHERE applicant_id IN (SELECT id FROM applicants WHERE user_id = '${coreUserId}'));
DELETE FROM application_accommodation_requests WHERE application_id IN (SELECT id FROM applications WHERE applicant_id IN (SELECT id FROM applicants WHERE user_id = '${coreUserId}'));
DELETE FROM application_exam_arrangements_aud WHERE application_id IN (SELECT id FROM applications WHERE applicant_id IN (SELECT id FROM applicants WHERE user_id = '${coreUserId}'));
DELETE FROM application_exam_arrangements WHERE application_id IN (SELECT id FROM applications WHERE applicant_id IN (SELECT id FROM applicants WHERE user_id = '${coreUserId}'));
DELETE FROM application_evaluations_aud WHERE application_id IN (SELECT id FROM applications WHERE applicant_id IN (SELECT id FROM applicants WHERE user_id = '${coreUserId}'));
DELETE FROM application_evaluations WHERE application_id IN (SELECT id FROM applications WHERE applicant_id IN (SELECT id FROM applicants WHERE user_id = '${coreUserId}'));
DELETE FROM application_sections_aud WHERE application_id IN (SELECT id FROM applications WHERE applicant_id IN (SELECT id FROM applicants WHERE user_id = '${coreUserId}'));
DELETE FROM application_sections WHERE application_id IN (SELECT id FROM applications WHERE applicant_id IN (SELECT id FROM applicants WHERE user_id = '${coreUserId}'));
DELETE FROM application_status_events_aud WHERE application_id IN (SELECT id FROM applications WHERE applicant_id IN (SELECT id FROM applicants WHERE user_id = '${coreUserId}'));
DELETE FROM application_status_events WHERE application_id IN (SELECT id FROM applications WHERE applicant_id IN (SELECT id FROM applicants WHERE user_id = '${coreUserId}'));
DELETE FROM application_programme_entry_option_selections_aud WHERE programme_choice_id IN (SELECT id FROM application_programme_choices WHERE application_id IN (SELECT id FROM applications WHERE applicant_id IN (SELECT id FROM applicants WHERE user_id = '${coreUserId}')));
DELETE FROM application_programme_entry_option_selections WHERE programme_choice_id IN (SELECT id FROM application_programme_choices WHERE application_id IN (SELECT id FROM applications WHERE applicant_id IN (SELECT id FROM applicants WHERE user_id = '${coreUserId}')));
DELETE FROM application_programme_choices_aud WHERE application_id IN (SELECT id FROM applications WHERE applicant_id IN (SELECT id FROM applicants WHERE user_id = '${coreUserId}'));
DELETE FROM application_programme_choices WHERE application_id IN (SELECT id FROM applications WHERE applicant_id IN (SELECT id FROM applicants WHERE user_id = '${coreUserId}'));
DELETE FROM applications_aud WHERE id IN (SELECT id FROM applications WHERE applicant_id IN (SELECT id FROM applicants WHERE user_id = '${coreUserId}'));
DELETE FROM applications WHERE applicant_id IN (SELECT id FROM applicants WHERE user_id = '${coreUserId}');
DELETE FROM applicants_aud WHERE user_id = '${coreUserId}';
DELETE FROM applicants WHERE user_id = '${coreUserId}';
`,
    );
    executeSql(
      "emhare_core_identity",
      `
DELETE FROM user_role_assignments_aud WHERE user_id = '${coreUserId}'; DELETE FROM user_role_assignments WHERE user_id = '${coreUserId}';
DELETE FROM login_events_aud WHERE user_id = '${coreUserId}'; DELETE FROM login_events WHERE user_id = '${coreUserId}';
DELETE FROM users_aud WHERE id = '${coreUserId}'; DELETE FROM users WHERE id = '${coreUserId}';
`,
    );
  }
  executeSql(
    "emhare_admissions",
    `
DELETE FROM application_type_sections_aud WHERE application_type_id = '${fixture.applicationTypeId}';
DELETE FROM application_type_sections WHERE application_type_id = '${fixture.applicationTypeId}';
DELETE FROM application_type_programme_mappings_aud WHERE application_type_id = '${fixture.applicationTypeId}';
DELETE FROM application_type_programme_mappings WHERE application_type_id = '${fixture.applicationTypeId}';
DELETE FROM application_type_document_requirements_aud WHERE application_type_id = '${fixture.applicationTypeId}';
DELETE FROM application_type_document_requirements WHERE application_type_id = '${fixture.applicationTypeId}';
DELETE FROM application_fees_aud WHERE application_type_id = '${fixture.applicationTypeId}';
DELETE FROM application_fees WHERE application_type_id = '${fixture.applicationTypeId}';
DELETE FROM admission_cycles_aud WHERE id IN (SELECT id FROM admission_cycles WHERE intake_id = '${fixture.intakeId}');
DELETE FROM admission_cycles WHERE intake_id = '${fixture.intakeId}';
DELETE FROM application_types WHERE id = '${fixture.applicationTypeId}';
DELETE FROM admission_subjects WHERE id IN ('${fixture.subjectId}', '${fixture.secondSubjectId}');
DELETE FROM exam_bodies WHERE id = '${fixture.examBodyId}';
`,
  );
  executeSql(
    "emhare_finance",
    `
BEGIN;
SET LOCAL session_replication_role = replica;
DELETE FROM finance_fee_rule_scopes_aud WHERE fee_rule_id = '${fixture.feeRuleId}';
DELETE FROM finance_fee_rule_scopes WHERE fee_rule_id = '${fixture.feeRuleId}';
DELETE FROM finance_fee_rules_aud WHERE id = '${fixture.feeRuleId}';
DELETE FROM finance_fee_rules WHERE id = '${fixture.feeRuleId}';
DELETE FROM finance_fee_structures_aud WHERE id = '${fixture.feeStructureId}';
DELETE FROM finance_fee_structures WHERE id = '${fixture.feeStructureId}';
DELETE FROM finance_fee_catalogues_aud WHERE id = '${fixture.feeCatalogueId}';
DELETE FROM finance_fee_catalogues WHERE id = '${fixture.feeCatalogueId}';
COMMIT;
`,
  );
  executeSql(
    "emhare_academic_setup",
    `
BEGIN; SET LOCAL session_replication_role = replica;
DELETE FROM curriculum_modules WHERE id = '${fixture.curriculumModuleId}'; DELETE FROM programme_versions WHERE id = '${fixture.programmeVersionId}';
DELETE FROM programmes WHERE id = '${fixture.programmeId}'; DELETE FROM modules WHERE id = '${fixture.moduleId}';
DELETE FROM intake_programme_targets WHERE intake_id = '${fixture.intakeId}';
DELETE FROM intake_programme_level_targets WHERE intake_id = '${fixture.intakeId}';
DELETE FROM programme_types WHERE id = '${fixture.programmeTypeId}'; DELETE FROM programme_levels WHERE id = '${fixture.programmeLevelId}';
DELETE FROM intakes WHERE id = '${fixture.intakeId}';
DELETE FROM academic_units WHERE id = '${fixture.academicUnitLeafId}'; DELETE FROM academic_units WHERE id = '${fixture.academicUnitRootId}'; COMMIT;
`,
  );
  const keycloak = await keycloakAdminContext();
  await keycloak.delete(`${keycloakBaseUrl}/admin/realms/${keycloakRealm}/users/${fixture.userId}`);
  await keycloak.dispose();
}

async function login(page: Page, fixture: ApplicantLoginFixture) {
  await page.getByRole("button", { name: "Continue Application" }).click();
  await page.locator("#username").fill(fixture.username);
  await page.locator("#password").fill(testPassword);
  await page.locator("#kc-login").click();
  await page.waitForURL(`${applicantPortalUrl}/**`, { timeout: 30_000 });
  await page.waitForLoadState("networkidle");
}

async function selectOption(page: Page, label: string, option: string, index = 0) {
  const field = page.getByLabel(label, { exact: true }).nth(index);
  await expect(field).toBeEnabled({ timeout: 30_000 });
  await field.click();
  const choices = page.getByRole("listbox");
  const remoteLookup = [
    "Country",
    "Country of residence",
    "Nationality",
    "Subject",
    "Exam body",
  ].includes(label);
  if (remoteLookup) {
    await choices.getByRole("combobox").fill(option);
  }
  await choices
    .getByRole("option", { name: option, exact: !remoteLookup })
    .click({ timeout: 10000 });
  await expect(choices).toBeHidden();
  await expect(field).toContainText(option);
}

async function selectStartField(page: Page, label: "Application type" | "Intake", name: string) {
  const field = page.getByRole("button", { name: label, exact: true });
  await field.click();
  await page.keyboard.type(name);
  await page.getByRole("option").filter({ hasText: name }).click();
  await expect(field).toContainText(name);
}

async function clickVisibleButtonContaining(page: Page, label: string) {
  if (label.startsWith("Continue:")) {
    await page.getByRole("button", { name: /^(Save and next|Next)$/ }).click();
    return;
  }
  if (label === "Save") {
    await page.getByRole("button", { name: "Save", exact: true }).click();
    return;
  }
  await page.waitForFunction((buttonLabel) => {
    return Array.from(document.querySelectorAll("button")).some(
      (button) =>
        !button.disabled &&
        button.offsetParent !== null &&
        (button.textContent ?? "").replace(/\s+/g, " ").includes(buttonLabel),
    );
  }, label);
  await page.evaluate((buttonLabel) => {
    const buttons = Array.from(document.querySelectorAll("button")).filter(
      (candidate) =>
        !candidate.disabled &&
        candidate.offsetParent !== null &&
        (candidate.textContent ?? "").replace(/\s+/g, " ").includes(buttonLabel),
    );
    const button = buttons.at(-1);
    if (!(button instanceof HTMLButtonElement))
      throw new Error(`Button was not found: ${buttonLabel}`);
    button.click();
  }, label);
}

async function checkApplicantFormLayout(page: Page, testInfo: TestInfo) {
  const initialViewport = page.viewportSize();
  await page.emulateMedia({ reducedMotion: "reduce" });
  for (const viewport of [
    { width: 375, height: 812 },
    { width: 812, height: 375 },
  ]) {
    await page.setViewportSize(viewport);
    await expect(page.getByRole("button", { name: "Save", exact: true })).toBeVisible();
    const primaryContactSwitch = await page.getByRole("switch").boundingBox();
    expect(primaryContactSwitch!.width).toBeGreaterThan(primaryContactSwitch!.height);
    expect(
      await page.evaluate(
        () => document.documentElement.scrollWidth > document.documentElement.clientWidth,
      ),
    ).toBe(false);
    await page.evaluate(() => window.scrollTo({ top: 0, behavior: "instant" }));
    await page.screenshot({
      path: testInfo.outputPath(`contact-${viewport.width}.png`),
      fullPage: true,
    });
  }
  if (initialViewport) await page.setViewportSize(initialViewport);
}

async function verifyRepeatedApplicantRecordEdits(
  page: Page,
  resource: "next-of-kin" | "employment-history",
  collection: "nextOfKin" | "employmentHistory",
  fieldLabel: string,
  updatedValues: string[],
) {
  let expectedVersion: number | null = null;
  const activeSection = page.locator("#application-section-editor");
  for (const updatedValue of updatedValues) {
    await activeSection.getByRole("button", { name: "Edit", exact: true }).first().click();
    await activeSection.getByLabel(fieldLabel, { exact: true }).fill(updatedValue);
    const savedResponse = page.waitForResponse(
      (response) =>
        response.url().includes(`/${resource}/`) && response.request().method() === "PUT",
    );
    await clickVisibleButtonContaining(page, "Save");
    const response = await savedResponse;
    expect(response.ok(), await response.text()).toBeTruthy();
    if (expectedVersion !== null) {
      expect(response.request().postDataJSON().expectedVersion).toBe(expectedVersion);
    }
    const updatedWorkspace = await response.json();
    expectedVersion = updatedWorkspace[collection][0].version;
    expect(expectedVersion).toBeGreaterThan(0);
  }
}

async function uploadAutomaticEvidence(page: Page, requirementName: string, filePath: string) {
  const evidenceCard = page
    .getByRole("heading", { name: new RegExp(`^${requirementName}(?: \\*)?$`) })
    .locator("xpath=ancestor::section[1]");
  const fileInput = evidenceCard.locator('input[type="file"]');
  const applicationId = new URL(page.url()).pathname.split("/").at(-1);
  const attachmentResponsePromise =
    requirementName === "Qualification evidence"
      ? Promise.resolve(null)
      : page.waitForResponse(
          (response) =>
            new URL(response.url()).pathname ===
              `/api/admissions/applications/${applicationId}/documents` &&
            response.request().method() === "POST",
        );
  const [uploadResponse, , attachmentResponse] = await Promise.all([
    page.waitForResponse(
      (response) =>
        new URL(response.url()).pathname === "/api/documents/uploads" &&
        response.request().method() === "POST",
    ),
    fileInput.setInputFiles(filePath),
    attachmentResponsePromise,
  ]);
  expect(uploadResponse.ok()).toBe(true);
  const uploadedDocument = (await uploadResponse.json()) as { id: string };
  expect(uploadedDocument.id).toEqual(expect.any(String));
  expect(uploadedDocument.id).not.toBe("");
  if (attachmentResponse) {
    expect(attachmentResponse.ok()).toBe(true);
    const attachment = (await attachmentResponse.json()) as {
      requirements: Array<{ documentId: string | null; state: string }>;
    };
    expect(attachment.requirements).toEqual(
      expect.arrayContaining([
        expect.objectContaining({ documentId: uploadedDocument.id, state: "PENDING" }),
      ]),
    );
    await expect(evidenceCard.locator("..")).toHaveAttribute(
      "data-evidence-document-id",
      uploadedDocument.id,
    );
  }
  // Storage/linking unlock manual entry; OCR completion is a separate acceptance contract.
  await expect(
    evidenceCard.getByRole("button", {
      name: /Drop a replacement or click to choose/,
    }),
  ).toBeVisible();
}

async function uploadRequiredPersonalEvidence(
  page: Page,
  testInfo: { outputPath: (...pathSegments: string[]) => string },
  codeSuffix: string,
) {
  const evidencePath = testInfo.outputPath(`identity-evidence-${codeSuffix}.pdf`);
  mkdirSync(dirname(evidencePath), { recursive: true });
  writeFileSync(evidencePath, `%PDF-1.4\n% redacted identity evidence ${codeSuffix}\n%%EOF\n`);
  await uploadAutomaticEvidence(page, "National ID", evidencePath);
  await uploadAutomaticEvidence(page, "Birth Certificate", evidencePath);
  await expect(page.getByText("Upload the required identity evidence to continue")).toHaveCount(0);
  await expect(page.getByLabel("Title")).toBeEnabled();
}

async function completeSchoolQualification(
  page: Page,
  testInfo: { outputPath: (...pathSegments: string[]) => string },
  fixture: ApplicantFixture,
  institutionName: string,
  centreNumber: string,
  candidateNumber: string,
  saveAction: "Save" | "Save and add another" = "Save",
) {
  const evidencePath = testInfo.outputPath(`qualification-evidence-${fixture.codeSuffix}.pdf`);
  mkdirSync(dirname(evidencePath), { recursive: true });
  writeFileSync(
    evidencePath,
    `%PDF-1.4\n% redacted qualification evidence ${fixture.codeSuffix}\n%%EOF\n`,
  );
  await uploadAutomaticEvidence(page, "Qualification evidence", evidencePath);
  await selectOption(page, "Exam body", `ZIMSEC_${fixture.codeSuffix}`);
  await page.getByLabel("School or institution").click();
  await page.getByLabel("School or institution").fill(institutionName);
  await page.getByLabel("Year written").fill("2024");
  await page.getByLabel("Centre number").fill(centreNumber);
  await page.getByLabel("Candidate number").fill(candidateNumber);
  await selectOption(page, "Country", "Zimbabwe");

  while ((await page.getByRole("button", { name: /Remove subject/ }).count()) > 2) {
    await page
      .getByRole("button", { name: /Remove subject/ })
      .last()
      .click();
  }
  await selectOption(page, "Subject", `English Language ${fixture.codeSuffix}`);
  await selectOption(page, "Grade", "A");
  await selectOption(page, "Subject", `Mathematics ${fixture.codeSuffix}`, 1);
  await selectOption(page, "Grade", "B", 1);
  await Promise.all([
    page.waitForResponse(
      (response) =>
        response.url().endsWith("/qualification-aggregates") &&
        response.request().method() === "POST" &&
        response.ok(),
    ),
    page.getByRole("button", { name: saveAction, exact: true }).click(),
  ]);
  await expect(page.getByText(`English Language ${fixture.codeSuffix}`)).toBeVisible();
  await expect(page.getByText(`Mathematics ${fixture.codeSuffix}`)).toBeVisible();
}

async function waitForReferenceInvitation(email: string, previousResponseUrl?: string) {
  const deadline = Date.now() + 30_000;
  while (Date.now() < deadline) {
    const serializedNotification = executeSql(
      "emhare_notifications",
      `
SELECT json_build_object('status', status, 'providerCode', provider_code, 'body', body)::text
FROM notification_requests
WHERE recipient_address = '${email}'
  AND template_code = 'REFEREE_REFERENCE_REQUEST_EMAIL'
ORDER BY created_at DESC
LIMIT 1;
`,
      true,
    ).trim();
    if (serializedNotification) {
      const notification = JSON.parse(serializedNotification) as {
        status: string;
        providerCode: string | null;
        body: string;
      };
      if (notification.status === "SENT") {
        const responseUrl = notification.body.match(
          /https?:\/\/[^\s<]+\/references\/[A-Za-z0-9_-]+/,
        )?.[0];
        if (!responseUrl) throw new Error(`Reference response URL was not rendered for ${email}.`);
        if (responseUrl !== previousResponseUrl) return { ...notification, responseUrl };
      }
    }
    await new Promise((resolve) => setTimeout(resolve, 500));
  }
  throw new Error(`Reference invitation was not delivered to ${email} within 30 seconds.`);
}

async function submitConfidentialReference(
  page: Page,
  responseUrl: string,
  relationship: string,
  requiredLetter?: Buffer,
) {
  await page.goto(responseUrl);
  await page.waitForLoadState("networkidle");
  await expect(
    page.getByRole("heading", { name: "Confidential reference", exact: true }),
  ).toBeVisible({ timeout: 15_000 });
  await page.getByLabel("Relationship to applicant").fill(relationship);
  await page.getByLabel("Years known").fill("5");
  await selectOption(page, "Recommendation", "Strongly recommend");
  await page
    .getByLabel("Reference comments")
    .fill(
      "The applicant demonstrates sound judgement, leadership, academic readiness, and strong potential for MBA study.",
    );
  await page
    .getByLabel(
      "I confirm that this confidential reference is accurate and represents my own assessment.",
    )
    .evaluate((element: HTMLElement) => element.click());
  if (requiredLetter) {
    const submit = page.getByRole("button", { name: "Submit confidential reference" });
    await expect(submit).toBeDisabled();
    await page.getByLabel("Reference letter (required)").setInputFiles({
      name: "academic-reference.pdf",
      mimeType: "application/pdf",
      buffer: requiredLetter,
    });
    await expect(submit).toBeEnabled();
    const upload = page.waitForResponse(
      (response) => response.request().method() === "POST" && response.url().endsWith("/letter"),
    );
    await submit.click();
    const receipt = await upload;
    const documentReceipt = await receipt.json();
    expect(receipt.status(), documentReceipt.detail).toBe(200);
    expect(documentReceipt.letterFileName).toBe("academic-reference.pdf");
  } else {
    await clickVisibleButtonContaining(page, "Submit confidential reference");
  }
  await expect(
    page.getByRole("heading", { name: "Reference submitted", exact: true }),
  ).toBeVisible();
}

test("a short programme code shared by older fixtures advances to the next unused code", () => {
  const codes = executeSql(
    "emhare_academic_setup",
    `
    BEGIN;
    CREATE TEMPORARY TABLE programmes (code varchar(5) PRIMARY KEY) ON COMMIT DROP;
    INSERT INTO programmes VALUES ('PGA6D'), ('PGA6E'), ('MBAFF');
    SELECT ${availableProgrammeCode("PG", "A6D01234")};
    SELECT ${availableProgrammeCode("MBA", "FF003456")};
    ROLLBACK;`,
    true,
  );
  expect(codes.trim().split("\n")).toEqual(["PGA6F", "MBA00"]);
});

test.describe("Applicant programme choices", () => {
  test("limits an applicant to one application in the portal and API", async ({
    page,
  }, testInfo) => {
    test.setTimeout(90_000);
    let fixture: ApplicantFixture | null = null;
    try {
      fixture = await createFixture();
      await page.goto(applicantPortalUrl);
      await login(page, fixture);
      await page.getByRole("link", { name: "Start application", exact: true }).first().click();
      await selectStartField(page, "Application type", fixture.applicationTypeName);
      await selectStartField(page, "Intake", fixture.intakeName);
      const creationResponse = page.waitForResponse(
        (response) =>
          response.url().endsWith("/api/admissions/applications") &&
          response.request().method() === "POST",
      );
      await page.getByRole("button", { name: "Create draft", exact: true }).click();
      const created = await creationResponse;
      expect(created.status()).toBe(201);
      const application = await created.json();
      const applicationUrl = `${applicantPortalUrl}/applications/${application.id}`;
      await expect(page).toHaveURL(applicationUrl);
      const repeated = await page.request.post(created.url(), {
        headers: { Authorization: created.request().headers().authorization! },
        data: created.request().postDataJSON(),
      });
      expect(repeated.status()).toBe(409);
      expect(await repeated.text()).toContain("Only one application is allowed at the moment");
      await page.goto(applicantPortalUrl);
      await expect(page.getByText(application.applicationNumber, { exact: true })).toBeVisible();
      await expect(page.getByRole("link", { name: "Start application", exact: true })).toHaveCount(
        0,
      );
      await page.goto(`${applicantPortalUrl}/applications/new`);
      await expect(page).toHaveURL(applicationUrl);
      await expect(page.getByRole("button", { name: "Create draft", exact: true })).toHaveCount(0);
      await page.screenshot({
        path: testInfo.outputPath("single-application.png"),
        fullPage: true,
      });
    } finally {
      await cleanupFixture(fixture);
    }
  });
  test("an applicant saves, resends and withdraws a referee nomination", async ({
    page,
    browser,
  }) => {
    test.setTimeout(90_000);
    let fixture: ApplicantFixture | null = null;
    try {
      fixture = await createFixture({ route: "POSTGRAD", referenceLetterRequired: true });
      await page.goto(applicantPortalUrl);
      await login(page, fixture);
      await page.getByRole("link", { name: "Start application", exact: true }).first().click();
      await selectStartField(page, "Application type", fixture.applicationTypeName);
      await selectStartField(page, "Intake", fixture.intakeName);
      await page.getByRole("button", { name: "Create draft", exact: true }).click();
      const steps = page.getByRole("navigation", { name: "Application process" });
      await steps.getByRole("button", { name: /Referees/ }).click();
      const editor = page.locator("#inline-record-editor");
      await editor.getByLabel("Full name").fill("Dr Tariro Dube");
      await editor.getByLabel("Organisation").fill("Graduate School");
      await editor.getByLabel("Position").fill("Lecturer");
      await editor.getByLabel("Relationship to applicant").fill("Academic supervisor");
      await editor.getByLabel("Area of expertise").fill("Computing");
      await editor.getByLabel("Email").fill(fixture.firstRefereeEmail);
      await editor.getByLabel("Mobile number").fill("+263771000001");
      await editor.getByLabel("Work telephone").fill("+263 242 000002");
      await editor.getByLabel("Postal address").fill("PO Box 12, Harare");
      const saved = page.waitForResponse(
        (response) =>
          response.url().endsWith("/referees") && response.request().method() === "POST",
      );
      await page.getByRole("button", { name: "Save", exact: true }).click();
      const response = await saved;
      expect(response.status()).toBe(201);
      expect((await response.json()).referees[0]).toMatchObject({
        phoneNumber: "+263771000001",
        workPhoneNumber: "+263 242 000002",
        postalAddress: "PO Box 12, Harare",
        countsTowardsRequirement: false,
      });
      await page.reload();
      await steps.getByRole("button", { name: /Referees/ }).click();
      await expect(page.getByText("Invitations sent: 1")).toBeVisible();
      await expect(page.getByText("0 of 2 required references received")).toBeVisible();
      const initialInvitation = await waitForReferenceInvitation(fixture.firstRefereeEmail);
      const resent = page.waitForResponse(
        (response) =>
          response.url().includes("/invitation?") && response.request().method() === "POST",
      );
      await page.getByRole("button", { name: "Resend", exact: true }).click();
      expect((await resent).ok()).toBe(true);
      const currentInvitation = await waitForReferenceInvitation(
        fixture.firstRefereeEmail,
        initialInvitation.responseUrl,
      );
      const refereeContext = await browser.newContext();
      try {
        const refereePage = await refereeContext.newPage();
        await refereePage.setContent(
          "<h1>Academic reference</h1><p>For this test application, I recommend admission.</p>",
        );
        const letter = await refereePage.pdf();
        await submitConfidentialReference(
          refereePage,
          currentInvitation.responseUrl,
          "Academic supervisor",
          letter,
        );
      } finally {
        await refereeContext.close();
      }
      const [applicantWorkspaceResponse] = await Promise.all([
        page.waitForResponse(
          (response) =>
            response.request().method() === "GET" &&
            response.url().endsWith("/workspace") &&
            response.ok(),
        ),
        page.reload(),
      ]);
      expect((await applicantWorkspaceResponse.json()).referees[0]).toMatchObject({
        countsTowardsRequirement: true,
        referenceDocumentId: null,
        referenceComments: null,
        recommendation: null,
        invitationId: null,
      });
      await steps.getByRole("button", { name: /Referees/ }).click();
      await expect(page.getByText("1 of 2 required references received")).toBeVisible();
      await expect(page.getByText("academic-reference.pdf")).toHaveCount(0);
      await page.getByRole("button", { name: "Withdraw nomination" }).click();
      await page.getByRole("button", { name: "Remove", exact: true }).click();
      await expect(page.getByText("Invitations sent: 0")).toBeVisible();
      await expect(page.getByText("0 of 2 required references received")).toBeVisible();
      await expect(page.getByText("Dr Tariro Dube", { exact: true })).toHaveCount(0);
    } finally {
      await cleanupFixture(fixture);
    }
  });

  test("reviews both saved qualification certificates without requesting another upload", async ({
    page,
  }, testInfo) => {
    test.setTimeout(90_000);
    let fixture: ApplicantLoginFixture | null = null;
    try {
      fixture = await createApplicantLoginFixture();
      await page.goto(applicantPortalUrl);
      await login(page, fixture);
      const applicationId = randomUUID();
      const evidenceDocuments = ["O Level", "A Level"].map((label, index) => ({
        label: `${label} · 2025`,
        qualificationSittingId: randomUUID(),
        documentId: randomUUID(),
        fileName: `${index === 0 ? "ordinary" : "advanced"}-certificate.png`,
        mimeType: "image/png",
        state: "PENDING",
        documentVersion: 3,
        version: 0,
        checksumSha256: "checksum",
        linkedAt: "2026-08-01T12:00:00Z",
        verifiedByUserId: null,
        verifiedAt: null,
        rejectionReason: null,
      }));
      await page.route(`**/api/admissions/applications/${applicationId}/workspace`, (route) =>
        route.fulfill({
          json: {
            application: {
              id: applicationId,
              applicationNumber: "EMH-EVIDENCE-REVIEW",
              applicantNumber: "A-REVIEW",
              status: "DRAFT",
              applicationTypeId: randomUUID(),
              applicationTypeName: "Undergraduate",
              intakeCode: "AUG-2027",
              paymentRequired: false,
              paymentClearanceStatus: "NOT_REQUIRED",
              payment: null,
              programmeChoices: [],
            },
            profile: {
              id: randomUUID(),
              userId: fixture!.userId,
              applicantNumber: "A-REVIEW",
              applicantCategoryCode: "LOCAL",
              firstName: "Route",
              lastName: "Applicant",
              primaryEmail: fixture!.username,
              missingRequiredFields: [],
              version: 0,
            },
            sections: [
              {
                id: randomUUID(),
                code: "REVIEW_DECLARATION",
                name: "Review and declaration",
                required: true,
                repeatable: false,
                minimumRecords: 1,
                sortOrder: 10,
                status: "IN_PROGRESS",
                version: 0,
              },
            ],
            nextOfKin: [],
            employmentHistory: [],
            referees: [],
            qualifications: [],
            ...applicantFormOptions,
            professionalAchievements: [],
            programmeEntryPreferences: [],
            priorUzDeclaration: null,
            documents: {
              requiredDocumentsUploaded: true,
              requiredDocumentsVerified: false,
              missingRequirementCodes: [],
              pendingRequirementCodes: ["ACADEMIC_QUALIFICATIONS"],
              rejectedRequirementCodes: [],
              requirements: [
                {
                  requirementCode: "ACADEMIC_QUALIFICATIONS",
                  requirementName: "Academic qualification evidence",
                  required: true,
                  captureSectionCode: "QUALIFICATIONS",
                  applicantCategoryCodes: [],
                  state: "PENDING",
                  documentId: null,
                  applicationDocumentId: null,
                  fileName: null,
                  mimeType: null,
                  checksumSha256: null,
                  linkedAt: null,
                  verifiedByUserId: null,
                  verifiedAt: null,
                  rejectionReason: null,
                  documentVersion: 0,
                  version: 0,
                  evidenceDocuments,
                },
              ],
            },
            readyForSubmission: false,
            missingRequirements: [
              "Review and declaration: Review and accept the applicant declaration.",
            ],
            workflowProgress: { currentStageCode: "DRAFT", stages: [] },
          },
        }),
      );
      await page.route("**/api/admissions/lookups/myRoute?**", (route) =>
        route.fulfill({ json: { sections: [] } }),
      );
      await page.route("**/api/admissions/lookups/myProgrammes?**", (route) =>
        route.fulfill({ json: { items: [], totalElements: 0 } }),
      );
      for (const evidence of evidenceDocuments) {
        await page.route(
          `**/api/documents/uploads/${evidence.documentId}/download?disposition=inline`,
          (route) =>
            route.fulfill({
              json: {
                documentId: evidence.documentId,
                originalFileName: evidence.fileName,
                mimeType: "image/png",
                downloadUrl:
                  "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jGAAAAABJRU5ErkJggg==",
              },
            }),
        );
      }
      await page.goto(`${applicantPortalUrl}/applications/${applicationId}`);
      await expect(
        page.getByRole("heading", { name: "Review and declaration", exact: true }),
      ).toBeVisible();
      await expect(page.getByText("No file uploaded", { exact: true })).toHaveCount(0);
      await expect(
        page.getByText("Supporting documents: Required documents are missing or rejected.", {
          exact: true,
        }),
      ).toHaveCount(0);
      for (const evidence of evidenceDocuments) {
        await expect(
          page.getByText(`${evidence.fileName} · image/png`, { exact: true }),
        ).toBeVisible();
        await page
          .getByRole("button", {
            name: `Preview Academic qualification evidence · ${evidence.label}`,
            exact: true,
          })
          .click();
        await expect(page.locator("#application-document-preview img")).toBeVisible();
        await page.getByRole("button", { name: "Close document preview" }).click();
      }
      await expect(
        page.getByRole("button", { name: "Submit application", exact: true }),
      ).toBeDisabled();
      await page.screenshot({
        path: testInfo.outputPath("qualification-evidence-review.png"),
        fullPage: true,
      });
    } finally {
      await page.unrouteAll({ behavior: "ignoreErrors" });
      if (fixture) await cleanupApplicantLoginFixture(fixture);
    }
  });
  test("prefills all three A Level subject and grade controls from the 2005 certificate proposals", async ({
    page,
  }, testInfo) => {
    test.setTimeout(90_000);
    let fixture: ApplicantLoginFixture | null = null;
    try {
      fixture = await createApplicantLoginFixture();
      await page.goto(applicantPortalUrl);
      await login(page, fixture);
      const applicationId = randomUUID();
      const documentId = randomUUID();
      const examBodyId = randomUUID();
      const countryId = randomUUID();
      const botswanaId = randomUUID();
      const school = {
        id: randomUUID(),
        schoolName: "North High",
        countryCode: "ZA",
        startedOn: "2001-01-01",
        endedOn: "2003-11-30",
        version: 0,
      };
      await page.route(
        `**/api/admissions/applications/${applicationId}/schools/${school.id}`,
        (route) => {
          expect(route.request().method()).toBe("PUT");
          school.countryCode = route.request().postDataJSON().countryCode;
          return route.fulfill({ json: school });
        },
      );
      const subjects = [
        { id: randomUUID(), code: "6073", name: "Economics", grade: "A", points: 5 },
        { id: randomUUID(), code: "6001", name: "Accounting", grade: "D", points: 2 },
        { id: randomUUID(), code: "6025", name: "Business Studies", grade: "C", points: 3 },
      ];
      await page.route(`**/api/admissions/applications/${applicationId}/workspace`, (route) =>
        route.fulfill({
          json: {
            application: {
              id: applicationId,
              applicationNumber: "EMH-OCR-2005",
              applicantNumber: "A-OCR",
              applicantName: "Route Applicant",
              intakeCode: "AUG-2027",
              applicationTypeId: randomUUID(),
              applicationTypeName: "Undergraduate and Diploma",
              status: "DRAFT",
              paymentRequired: false,
              paymentClearanceStatus: "NOT_REQUIRED",
              programmeChoices: [],
              payment: null,
            },
            profile: {
              id: randomUUID(),
              userId: fixture!.userId,
              applicantNumber: "A-OCR",
              applicantCategoryCode: "LOCAL",
              firstName: "Route",
              lastName: "Applicant",
              primaryEmail: fixture!.username,
              completenessPercentage: 100,
              missingRequiredFields: [],
              version: 0,
            },
            sections: [
              {
                id: randomUUID(),
                code: "QUALIFICATIONS",
                name: "Qualifications",
                required: true,
                repeatable: true,
                minimumRecords: 1,
                sortOrder: 10,
                status: "NOT_STARTED",
                version: 0,
              },
            ],
            schoolsAttended: [school],
            nextOfKin: [],
            employmentHistory: [],
            referees: [],
            qualifications: [],
            ...applicantFormOptions,
            professionalAchievements: [],
            programmeEntryPreferences: [],
            priorUzDeclaration: null,
            documents: {
              requirements: [],
              requiredDocumentsUploaded: false,
              allRequiredDocumentsVerified: false,
            },
            readyForSubmission: false,
            missingRequirements: [],
            workflowProgress: { currentStageCode: "DRAFT", stages: [] },
          },
        }),
      );
      await page.route("**/api/admissions/lookups/myRoute?**", (route) =>
        route.fulfill({ json: { sections: [] } }),
      );
      await page.route("**/api/admissions/lookups/myProgrammes?**", (route) =>
        route.fulfill({ json: { items: [], totalElements: 0 } }),
      );
      await page.route("**/api/admissions/lookups/examBodies?**", (route) =>
        route.fulfill({
          json: {
            items: [
              { id: examBodyId, code: "ZIMSEC", name: "Zimbabwe School Examinations Council" },
            ],
            totalElements: 1,
          },
        }),
      );
      await page.route("**/api/admissions/lookups/subjects?**", (route) =>
        route.fulfill({ json: { items: subjects, totalElements: subjects.length } }),
      );
      await page.route("**/api/admissions/lookups/grades?**", (route) =>
        route.fulfill({
          json: {
            items: subjects.map(({ grade }) => ({ id: grade, name: grade })),
            totalElements: subjects.length,
          },
        }),
      );
      await page.route("**/api/core/lookups/countries?**", (route) => {
        const params = new URL(route.request().url()).searchParams;
        if (params.get("iso2Code") === "BW" || params.get("ids") === botswanaId) {
          return route.fulfill({
            json: {
              items: [
                { id: botswanaId, code: "BW", iso2Code: "BW", iso3Code: "BWA", name: "Botswana" },
              ],
              totalElements: 1,
            },
          });
        }
        const byCode = params.get("byCode") === "true";
        const schoolCountry =
          params.get("search") === "Bots"
            ? { id: "BW", code: "BW", iso2Code: "BW", name: "Botswana" }
            : { id: "ZA", code: "ZA", iso2Code: "ZA", name: "South Africa" };
        return route.fulfill({
          json: {
            items: byCode
              ? [schoolCountry]
              : [{ id: countryId, code: "ZW", iso2Code: "ZW", iso3Code: "ZWE", name: "Zimbabwe" }],
            totalElements: 1,
          },
        });
      });
      await page.route("**/api/documents/uploads?**", (route) =>
        route.fulfill({ json: { items: [], totalElements: 0 } }),
      );
      await page.route("**/api/documents/uploads", (route) =>
        route.fulfill({
          json: {
            id: documentId,
            extractionStatus: "COMPLETED",
            verificationStatus: "PENDING",
          },
        }),
      );
      await page.route("**/api/documents/uploads/*/ocr-extraction", (route) =>
        route.fulfill({
          json: {
            documentId,
            status: "COMPLETED",
            warningsJson: "[]",
          },
        }),
      );
      // Backend regression tests assert this contract against the actual Docling output.
      await page.route(
        `**/api/admissions/applications/${applicationId}/documents/*/prefill**`,
        (route) =>
          route.fulfill({
            json: {
              personalFields: { examBodyCode: "ZIMSEC", countryCode: "ZWE", yearWritten: 2005 },
              qualificationResults: subjects.map((subject) => ({
                subjectId: subject.id,
                subjectName: subject.name,
                grade: subject.grade,
                confirmationRequired: false,
                matchedSubjectNames: [subject.name],
              })),
              warnings: [],
              manualEntryAllowed: true,
            },
          }),
      );
      await page.goto(`${applicantPortalUrl}/applications/${applicationId}`);
      const schools = page.getByRole("region", { name: "Schools attended" });
      await page.getByRole("combobox", { name: "Qualification type" }).click();
      await page.getByRole("option", { name: "A Level", exact: true }).click();
      const evidencePath = testInfo.outputPath("redacted-a-level-evidence.pdf");
      mkdirSync(dirname(evidencePath), { recursive: true });
      writeFileSync(evidencePath, "%PDF-1.4\n% redacted browser fixture\n%%EOF\n");
      await uploadAutomaticEvidence(page, "Qualification evidence", evidencePath);
      await expect(page.getByLabel("Year written")).toHaveAttribute("aria-valuenow", "2005");
      await expect(page.getByLabel("Country", { exact: true })).toContainText("Zimbabwe");
      await expect(schools).toContainText("South Africa");
      await schools.getByRole("button", { name: "Edit" }).click();
      const dialog = page.getByRole("dialog", { name: "Edit school" });
      const schoolCountry = dialog.getByLabel("Country", { exact: true });
      await expect(schoolCountry).toContainText("South Africa");
      await schoolCountry.click();
      await page.locator('[data-slot="content"] input[role="combobox"]:visible').fill("Bots");
      await page.getByRole("option", { name: "Botswana", exact: true }).click();
      await dialog.getByRole("button", { name: "Save school" }).click();
      await expect(schools).toContainText("Botswana");
      expect(school.countryCode).toBe("BW");
      await expect(dialog).toBeHidden();
      await expect(page.getByLabel("Year written")).toHaveAttribute("aria-valuenow", "2005");
      await expect(page.getByLabel("Country", { exact: true })).toContainText("Zimbabwe");
      const selector = page.getByLabel("Use a saved school", { exact: true });
      await selector.click();
      await page.getByRole("option", { name: "North High · Botswana" }).click();
      await expect(page.getByRole("listbox")).toBeHidden();
      await expect(page.getByLabel("School or institution")).toHaveValue("North High");
      await expect(page.getByLabel("Country", { exact: true })).toContainText("Botswana");
      await page.getByLabel("School or institution").fill("North High Campus");
      await expect(schools).not.toContainText("North High Campus");
      await expect(schools).toContainText("North High");
      for (const [index, subject] of subjects.entries()) {
        await expect(page.getByLabel("Subject", { exact: true }).nth(index)).toContainText(
          subject.name,
        );
        await expect(
          page.getByRole("button", { name: "Grade", exact: true }).nth(index),
        ).toHaveText(subject.grade);
      }
      await expect(page.getByRole("switch", { name: "Principal subject" })).toHaveCount(3);
      for (const principal of await page.getByRole("switch", { name: "Principal subject" }).all())
        await expect(principal).toBeChecked();
      await expect(
        page.getByText("A grouped qualification grade column could not be aligned safely", {
          exact: false,
        }),
      ).toHaveCount(0);
      await page.screenshot({ path: testInfo.outputPath("prefilled-a-level.png"), fullPage: true });
    } finally {
      await cleanupApplicantLoginFixture(fixture);
    }
  });

  for (const evidenceScenario of (
    [
      {
        categoryCode: "LOCAL",
        label: "Local",
        requirements: [
          ["NATIONAL_ID", "National ID"],
          ["BIRTH_CERTIFICATE", "Birth Certificate"],
        ],
      },
      {
        categoryCode: "INTERNATIONAL",
        label: "International",
        requirements: [["PASSPORT", "Passport"]],
      },
    ] as const
  ).flatMap((scenario) =>
    (["COMPLETED", "QUEUED", "FAILED"] as const).map((extractionStatus) => ({
      ...scenario,
      extractionStatus,
    })),
  )) {
    test(`${evidenceScenario.label} personal details unlock only after applicable evidence auto-uploads (${evidenceScenario.extractionStatus} OCR)`, async ({
      page,
    }, testInfo) => {
      test.setTimeout(90_000);
      let fixture: ApplicantLoginFixture | null = null;
      try {
        fixture = await createApplicantLoginFixture();
        await page.goto(applicantPortalUrl);
        await login(page, fixture);

        const applicationId = randomUUID();
        const uploadedRequirementCodes = new Set<string>();
        const requirementDocumentIds = new Map<string, string>();
        const workspace = () => ({
          application: {
            id: applicationId,
            applicationNumber: `EMH-EVIDENCE-${evidenceScenario.categoryCode}`,
            applicantNumber: "A-EVIDENCE-001",
            applicantName: "Route Applicant",
            intakeId: randomUUID(),
            intakeCode: "AUG-2027",
            applicationTypeId: randomUUID(),
            applicationTypeName: "Undergraduate and Diploma",
            status: "DRAFT",
            paymentRequired: false,
            paymentClearanceStatus: "NOT_REQUIRED",
            paymentWaiverReason: null,
            canSubmit: false,
            canEnterReview: false,
            calculatedTotalPoints: null,
            pointsCalculatedAt: null,
            programmeChoices: [],
            payment: null,
          },
          profile: {
            id: randomUUID(),
            userId: fixture!.userId,
            applicantNumber: "A-EVIDENCE-001",
            applicantCategoryCode: evidenceScenario.categoryCode,
            titleCode: null,
            firstName: "Route",
            middleNames: null,
            lastName: "Applicant",
            dateOfBirth: null,
            genderCode: null,
            maritalStatusCode: null,
            nationalIdNumber: null,
            passportNumber: null,
            countryId: null,
            nationalityCountryId: null,
            placeOfBirth: null,
            disabilityStatusCode: null,
            specialNeeds: null,
            sponsorTypeCode: null,
            primaryEmail: fixture!.username,
            primaryPhone: null,
            postalAddress: null,
            residentialAddress: null,
            completenessPercentage: 20,
            missingRequiredFields: ["dateOfBirth"],
            createdAt: "2026-08-23T10:00:00Z",
            updatedAt: "2026-08-23T10:00:00Z",
            version: 0,
          },
          sections: [
            {
              id: randomUUID(),
              code: "PERSONAL_DETAILS",
              name: "Personal Details",
              required: true,
              repeatable: false,
              minimumRecords: 0,
              sortOrder: 10,
              status: "IN_PROGRESS",
              completedAt: null,
              completionSummary: "Upload identity evidence and complete personal details.",
              version: 0,
            },
            {
              id: randomUUID(),
              code: "QUALIFICATIONS",
              name: "Qualifications",
              required: true,
              repeatable: true,
              minimumRecords: 1,
              sortOrder: 20,
              status: "NOT_STARTED",
              completedAt: null,
              completionSummary: null,
              version: 0,
            },
            {
              id: randomUUID(),
              code: "DOCUMENTS",
              name: "Supporting Documents",
              required: false,
              repeatable: true,
              minimumRecords: 0,
              sortOrder: 30,
              status: "NOT_STARTED",
              completedAt: null,
              completionSummary: null,
              version: 0,
            },
          ],
          nextOfKin: [],
          employmentHistory: [],
          referees: [],
          qualifications: [],
          priorUzDeclaration: null,
          professionalAchievementsDeclaredNone: false,
          ...applicantFormOptions,
          professionalAchievements: [],
          programmeEntryPreferences: [],
          documents: {
            requirements: evidenceScenario.requirements.map(([code, name]) => ({
              requirementCode: code,
              requirementName: name,
              required: true,
              captureSectionCode: "PERSONAL_DETAILS",
              applicantCategoryCodes: [evidenceScenario.categoryCode],
              state: uploadedRequirementCodes.has(code) ? "PENDING" : "MISSING",
              applicationDocumentId: null,
              documentId: requirementDocumentIds.get(code) ?? null,
              fileName: uploadedRequirementCodes.has(code) ? `${code.toLowerCase()}.pdf` : null,
              mimeType: uploadedRequirementCodes.has(code) ? "application/pdf" : null,
              checksumSha256: null,
              linkedAt: null,
              verifiedByUserId: null,
              verifiedAt: null,
              rejectionReason: null,
              documentVersion: 0,
              version: 0,
            })),
            requiredDocumentsUploaded:
              uploadedRequirementCodes.size === evidenceScenario.requirements.length,
            allRequiredDocumentsVerified: false,
          },
          readyForSubmission: false,
          missingRequirements: [],
          declarationAcceptedAt: null,
          declarationVersion: null,
          workflowProgress: { currentStageCode: "DRAFT", stages: [] },
        });

        await page.route(`**/api/admissions/applications/${applicationId}/workspace`, (route) =>
          route.fulfill({ json: workspace() }),
        );
        await page.route("**/api/admissions/lookups/myRoute?**", (route) =>
          route.fulfill({ json: { sections: [] } }),
        );
        await page.route("**/api/admissions/lookups/myProgrammes?**", (route) =>
          route.fulfill({ json: { items: [], totalElements: 0 } }),
        );
        await page.route("**/api/core/lookups/countries?**", (route) =>
          route.fulfill({ json: { items: [], totalElements: 0 } }),
        );
        await page.route("**/api/documents/uploads", async (route) => {
          const requestBody = route.request().postData() ?? "";
          const requirementCode = evidenceScenario.requirements.find(([code]) =>
            requestBody.includes(code),
          )?.[0];
          if (!requirementCode) throw new Error("Uploaded requirement code was not found.");
          const documentId = randomUUID();
          requirementDocumentIds.set(requirementCode, documentId);
          await route.fulfill({
            json: {
              id: documentId,
              extractionStatus: evidenceScenario.extractionStatus,
              verificationStatus: "PENDING",
            },
          });
        });
        await page.route(
          `**/api/admissions/applications/${applicationId}/documents`,
          async (route) => {
            const body = route.request().postDataJSON() as { requirementCode: string };
            uploadedRequirementCodes.add(body.requirementCode);
            await route.fulfill({ status: 201, json: workspace().documents });
          },
        );
        await page.route("**/api/documents/uploads/*/ocr-extraction", (route) =>
          route.fulfill({
            json: {
              documentId: route.request().url().split("/").at(-2),
              status: evidenceScenario.extractionStatus,
              warningsJson: "[]",
            },
          }),
        );
        await page.route(
          `**/api/admissions/applications/${applicationId}/documents/*/prefill**`,
          (route) =>
            route.fulfill({
              json: {
                personalFields:
                  evidenceScenario.extractionStatus === "COMPLETED"
                    ? {
                        dateOfBirth: "15/01/1999",
                        genderCode: "F",
                        ...(evidenceScenario.categoryCode === "INTERNATIONAL"
                          ? { passportNumber: "ab123456" }
                          : { nationalIdNumber: "12-345678-a-90" }),
                      }
                    : {},
                qualificationResults: [],
                warnings: [],
                manualEntryAllowed: true,
              },
            }),
        );

        await page.goto(`${applicantPortalUrl}/applications/${applicationId}`);
        await expect(
          page.getByText("Upload the required identity evidence to continue", { exact: true }),
        ).toBeVisible();
        await expect(page.getByLabel("Date of birth")).not.toBeEditable();
        await expect(
          page
            .getByRole("navigation", { name: "Application process" })
            .getByRole("button", { name: /Supporting Documents/i }),
        ).toHaveCount(0);

        const evidencePath = testInfo.outputPath(
          `${evidenceScenario.categoryCode.toLowerCase()}-identity.pdf`,
        );
        mkdirSync(dirname(evidencePath), { recursive: true });
        writeFileSync(evidencePath, "%PDF-1.4\n% redacted identity fixture\n%%EOF\n");
        for (const [, requirementName] of evidenceScenario.requirements) {
          const evidenceCard = page
            .getByRole("heading", { name: new RegExp(`^${requirementName}`) })
            .locator("xpath=ancestor::section[1]");
          await uploadAutomaticEvidence(page, requirementName, evidencePath);
          const expectedStatus = {
            COMPLETED: "Ready to review",
            QUEUED: "Reading document",
            FAILED: "Uploaded — enter details manually",
          }[evidenceScenario.extractionStatus];
          await expect(evidenceCard.getByText(expectedStatus, { exact: true })).toBeVisible();
        }

        await expect(
          page.getByText("Upload the required identity evidence to continue", { exact: true }),
        ).toHaveCount(0);
        await expect(page.getByLabel("Date of birth")).toBeEditable();
        await expect(page.getByLabel("Date of birth")).toHaveValue(
          evidenceScenario.extractionStatus === "COMPLETED" ? "1999-01-15" : "",
        );
        await expect(page.getByLabel("First name")).not.toBeEditable();
        await expect(page.getByLabel("Last name")).not.toBeEditable();
        await expect(page.getByLabel("Applicant category")).toHaveCount(0);
        if (evidenceScenario.extractionStatus === "COMPLETED") {
          const titleLookup = page.waitForResponse(
            (response) =>
              response.url().includes("/api/core/lookups/applicantProfile/TITLES?") &&
              response.ok(),
          );
          await page.getByLabel("Title", { exact: true }).click();
          const { items } = await (await titleLookup).json();
          const firstTitle = page.getByRole("listbox").getByRole("option").first();
          await expect(firstTitle).toHaveText(items[0].name);
          await firstTitle.click();
          await expect(page.getByLabel("Title", { exact: true })).toContainText(items[0].name);
          await expect(page.getByLabel("Gender", { exact: true })).toContainText("Female");
        }
        if (evidenceScenario.extractionStatus === "QUEUED") {
          await page.getByLabel("Date of birth").fill("1999-01-15");
          for (const [, requirementName] of evidenceScenario.requirements) {
            const evidenceCard = page
              .getByRole("heading", { name: new RegExp(`^${requirementName}`) })
              .locator("xpath=ancestor::section[1]");
            await expect(evidenceCard.getByText("Uploaded — enter details below")).toBeVisible({
              timeout: 20_000,
            });
            await expect(
              evidenceCard.getByText("Document reading is taking longer than expected"),
            ).toHaveCount(0);
            await expect(evidenceCard.getByRole("progressbar")).toHaveCount(0);
            await expect(evidenceCard.getByRole("button", { name: "Check again" })).toHaveCount(0);
          }
          await expect(page.getByLabel("Date of birth")).toBeEditable();
          await expect(page.getByLabel("Date of birth")).toHaveValue("1999-01-15");
        }
        if (evidenceScenario.categoryCode === "INTERNATIONAL") {
          await expect(page.getByLabel("Passport number")).toHaveValue(
            evidenceScenario.extractionStatus === "COMPLETED" ? "AB123456" : "",
          );
        } else {
          await expect(page.getByLabel("National ID number")).toHaveValue(
            evidenceScenario.extractionStatus === "COMPLETED" ? "12-345678-A-90" : "",
          );
        }
      } finally {
        await cleanupApplicantLoginFixture(fixture);
      }
    });
  }

  test("selects application types in a compact form before creating a draft", async ({
    page,
  }, testInfo) => {
    test.setTimeout(60_000);
    let fixture: ApplicantLoginFixture | null = null;
    try {
      fixture = await createApplicantLoginFixture();
      const intakeId = randomUUID();
      const intake = {
        id: intakeId,
        code: "AUG-2027",
        name: "August 2027 intake",
        startsOn: "2027-08-18",
        endsOn: "2027-07-31",
        maximumProgrammeChoices: 3,
      };
      const routeDefinitions = (
        [
          {
            code: "UNDERGRAD",
            name: "Undergraduate",
            feeRequired: true,
            sections: [
              ["PERSONAL_DETAILS", "Applicant details", 0],
              ["NEXT_OF_KIN", "Next of kin", 1],
              ["QUALIFICATIONS", "Qualifications", 1],
              ["PROGRAMME_CHOICES", "Programme choices", 1],
              ["DOCUMENTS", "Supporting documents", 0],
              ["PAYMENT", "Application fee", 0],
              ["REVIEW_DECLARATION", "Review and declaration", 0],
            ],
          },
          {
            code: "POSTGRAD",
            name: "Postgraduate",
            feeRequired: false,
            sections: [
              ["PERSONAL_DETAILS", "Applicant details", 0],
              ["NEXT_OF_KIN", "Next of kin", 1],
              ["QUALIFICATIONS", "Qualifications", 1],
              ["EMPLOYMENT_HISTORY", "Employment history", 1],
              ["REFEREES", "Referees", 2],
              ["PROGRAMME_CHOICES", "Programme choices", 1],
              ["DOCUMENTS", "Supporting documents", 0],
              ["REVIEW_DECLARATION", "Review and declaration", 0],
            ],
          },
          {
            code: "MBA",
            name: "Master of Business Administration",
            feeRequired: true,
            sections: [
              ["PERSONAL_DETAILS", "Applicant details", 0],
              ["NEXT_OF_KIN", "Next of kin", 1],
              ["QUALIFICATIONS", "Qualifications", 1],
              ["PRIOR_UZ_STUDY", "Previous UZ study", 1],
              ["PROFESSIONAL_ACHIEVEMENTS", "Professional achievements", 1],
              ["EMPLOYMENT_HISTORY", "Employment history", 1],
              ["REFEREES", "Referees", 3],
              ["PROGRAMME_CHOICES", "Programme choices", 1],
              ["DOCUMENTS", "Supporting documents", 0],
              ["PAYMENT", "Application fee", 0],
              ["REVIEW_DECLARATION", "Review and declaration", 0],
            ],
          },
          {
            code: "EDUCATION",
            name: "Education",
            feeRequired: false,
            sections: [
              ["PERSONAL_DETAILS", "Applicant details", 0],
              ["NEXT_OF_KIN", "Next of kin", 1],
              ["QUALIFICATIONS", "Qualifications", 1],
              ["EMPLOYMENT_HISTORY", "Employment history", 1],
              ["REFEREES", "Referees", 3],
              ["PROGRAMME_CHOICES", "Programme choices", 1],
              ["DOCUMENTS", "Supporting documents", 0],
              ["REVIEW_DECLARATION", "Review and declaration", 0],
            ],
          },
        ] as const
      ).map((definition, routeIndex) => ({
        ...definition,
        id: randomUUID(),
        routeIndex,
        sections: definition.sections.map(([code, name, minimumRecords], sectionIndex) => ({
          code,
          name,
          required: true,
          repeatable: minimumRecords > 0,
          minimumRecords,
          sortOrder: (sectionIndex + 1) * 10,
        })),
      }));
      let routesAvailable = false;
      const applicantCategories = [
        { code: "LOCAL", label: "Local applicant" },
        { code: "MATURE_ENTRY", label: "Mature Entry" },
      ];
      await page.route("**/api/admissions/applications/applicant-categories", (route) =>
        route.fulfill({ json: applicantCategories }),
      );
      await page.route("**/api/admissions/lookups/startAvailability?**", (route) =>
        route.fulfill({
          json: {
            applicantCategories,
            open: routesAvailable,
          },
        }),
      );
      await page.route("**/api/admissions/lookups/startTypes?**", (route) => {
        const items = routeDefinitions.map((definition) => ({
          id: definition.id,
          code: definition.code,
          name: definition.name,
          requiresEmploymentHistory: definition.sections.some(
            (section) => section.code === "EMPLOYMENT_HISTORY",
          ),
          requiresReferees: definition.sections.some((section) => section.code === "REFEREES"),
          fee: definition.feeRequired
            ? { required: true, amount: 25, currencyCode: "USD" }
            : { required: false, amount: null, currencyCode: null },
          sections: definition.sections,
        }));
        return route.fulfill({ json: { items, totalElements: items.length } });
      });
      await page.route("**/api/admissions/lookups/startIntakes?**", (route) =>
        route.fulfill({
          json: { items: [{ ...intake, maximumProgrammeChoices: 3 }], totalElements: 1 },
        }),
      );
      await page.goto(applicantPortalUrl);
      await login(page, fixture);
      await page.getByRole("link", { name: "Start application" }).first().click();

      await expect(page.getByText("No applications are currently open")).toBeVisible();
      routesAvailable = true;
      await page
        .getByRole("button", { name: "Check again" })
        .evaluate((element: HTMLElement) => element.click());
      await expect(
        page.getByRole("heading", { name: "Application route", exact: true }),
      ).toBeVisible();
      await expect(page.getByText("Build your application on the right route.")).toHaveCount(0);
      await expect(page.getByTestId("selected-route-evidence")).toHaveCount(0);
      const matureAvailability = page.waitForResponse((response) =>
        response.url().includes("startAvailability?applicantCategoryCode=MATURE_ENTRY"),
      );
      await page.getByLabel("Applicant category", { exact: true }).first().click();
      await page.getByRole("option", { name: "Mature Entry", exact: true }).click();
      expect((await matureAvailability).ok()).toBe(true);
      for (const routeDefinition of routeDefinitions) {
        await selectStartField(page, "Application type", routeDefinition.name);
        const navigation = page.getByRole("navigation", { name: "Application process" });
        for (const section of routeDefinition.sections) {
          await expect(
            navigation.getByRole("button", { name: new RegExp(section.name) }),
          ).toHaveCount(1);
        }
        await expect(
          page.getByText(
            routeDefinition.feeRequired ? "Application fee required" : "No application fee",
            { exact: true },
          ),
        ).toBeVisible();
      }
      const fieldWidths = await page
        .locator(
          '#application-start-journey :is([role="combobox"], button[aria-haspopup="listbox"])',
        )
        .evaluateAll((fields) => fields.map((field) => field.getBoundingClientRect().width));
      expect(fieldWidths).toHaveLength(3);
      expect(Math.max(...fieldWidths) - Math.min(...fieldWidths)).toBeLessThanOrEqual(1);
      const horizontalOverflow = await page.evaluate(
        () => document.documentElement.scrollWidth - document.documentElement.clientWidth,
      );
      expect(horizontalOverflow).toBeLessThanOrEqual(1);
      await expect(page.getByLabel("Intake")).toBeEnabled();
      await page.screenshot({
        path: testInfo.outputPath("application-start-form.png"),
        fullPage: true,
      });
    } finally {
      await cleanupApplicantLoginFixture(fixture);
    }
  });

  for (const routeExpectation of [
    { route: "POSTGRAD" as const, referenceCount: 2 },
    { route: "EDUCATION" as const, referenceCount: 3 },
  ]) {
    test(`creates a ${routeExpectation.route} draft with its governed evidence threshold`, async ({
      page,
    }) => {
      test.setTimeout(90_000);
      let fixture: ApplicantFixture | null = null;
      try {
        fixture = await createFixture({ route: routeExpectation.route });
        const failedApiResponses: string[] = [];
        page.on("response", (response) => {
          if (response.url().includes("/api/") && response.status() >= 500) {
            failedApiResponses.push(
              `${response.status()} ${response.request().method()} ${response.url()}`,
            );
          }
        });

        await page.goto(applicantPortalUrl);
        await login(page, fixture);
        await page.getByRole("link", { name: "Start application" }).first().click();
        await selectStartField(page, "Application type", fixture.applicationTypeName);
        await selectStartField(page, "Intake", fixture.intakeName);
        await Promise.all([
          page.waitForURL(`${applicantPortalUrl}/applications/**`),
          page
            .getByRole("button", { name: "Create draft", exact: true })
            .evaluate((element: HTMLElement) => element.click()),
        ]);

        const workspaceNavigator = page.getByRole("navigation", {
          name: "Application process",
        });
        await expect(
          workspaceNavigator.getByRole("button", {
            name: /Employment history/,
          }),
        ).toBeVisible();
        await expect(workspaceNavigator.getByRole("button", { name: /Referees/ })).toBeVisible();
        await expect(
          workspaceNavigator.getByRole("button", { name: /Previous UZ study/ }),
        ).toHaveCount(0);
        await expect(
          workspaceNavigator.getByRole("button", {
            name: /Professional achievements/,
          }),
        ).toHaveCount(0);
        const refereeStep = workspaceNavigator.getByRole("button", {
          name: /Referees/,
        });
        await expect(refereeStep).toBeEnabled();
        await refereeStep.evaluate((element: HTMLElement) => element.click());
        await expect(page.getByRole("heading", { name: "Referees", exact: true })).toBeVisible();
        await expect(page.getByLabel("Full name", { exact: true })).toBeVisible();
        await expect(page.getByTestId("application-context")).toContainText(
          fixture.applicationTypeName,
        );
        expect(failedApiResponses).toEqual([]);
      } finally {
        await cleanupFixture(fixture);
      }
    });
  }

  test("loads the authenticated applicant dashboard without service contract errors", async ({
    page,
  }) => {
    test.setTimeout(60_000);
    let fixture: ApplicantFixture | null = null;
    try {
      fixture = await createFixture();
      const failedApiResponses: string[] = [];
      page.on("response", (response) => {
        if (response.url().includes("/api/") && response.status() >= 500) {
          failedApiResponses.push(
            `${response.status()} ${response.request().method()} ${response.url()}`,
          );
        }
      });

      await page.goto(applicantPortalUrl);
      await login(page, fixture);

      await expect(
        page.getByRole("heading", { name: "Browser Applicant", exact: true }),
      ).toBeVisible();
      await expect(
        page.getByRole("link", { name: "Start application", exact: true }).first(),
      ).toBeVisible();
      await expect(
        page.getByRole("heading", {
          name: "Applications unavailable",
          exact: true,
        }),
      ).toHaveCount(0);
      expect(failedApiResponses).toEqual([]);
    } finally {
      await cleanupFixture(fixture);
    }
  });

  test("shows offer-letter actions only when a current portal publication is available", async ({
    page,
  }) => {
    test.setTimeout(60_000);
    let fixture: ApplicantFixture | null = null;
    try {
      fixture = await createFixture();

      const publishedOfferId = randomUUID();
      const unpublishedOfferId = randomUUID();
      const publishedApplicationId = randomUUID();
      const publicationId = randomUUID();
      const documentVersionId = randomUUID();
      const generatedDocumentId = randomUUID();
      const commonOffer = {
        offerBatchId: null,
        applicationId: publishedApplicationId,
        applicationNumber: "EMH-OFFER-UI-0001",
        applicantNumber: "APP-OFFER-UI-0001",
        applicantName: "Browser Applicant",
        programmeChoiceId: randomUUID(),
        programmeId: fixture.programmeId,
        programmeVersionId: fixture.programmeVersionId,
        programmeCode: fixture.programmeCode,
        programmeName: "Browser Verified Programme",
        intakeId: fixture.intakeId,
        offerType: "FIRM",
        amendmentPending: false,
        conditionsText: null,
        acceptanceDeadline: "2099-12-31T23:59:59Z",
        registrationDate: null,
        orientationDate: null,
        commencementDate: "2099-01-15",
        approvedAt: "2098-11-01T10:00:00Z",
        sentAt: "2098-11-02T10:00:00Z",
        expiredAt: null,
        expiryReason: null,
        conversionRequestedAt: null,
        conversionRequestId: null,
        convertedStudentId: null,
        convertedStudentNumber: null,
        convertedAt: null,
        conditions: [],
      };

      await page.route("**/api/admissions/registers/myOffers?**", (route) =>
        route.fulfill({
          json: {
            totalElements: 2,
            items: [
              {
                ...commonOffer,
                id: publishedOfferId,
                offerNumber: "OFR-PUBLISHED-0001",
                status: "ACCEPTED",
                currentDocumentVersionId: documentVersionId,
                currentPublicationId: publicationId,
                generatedDocumentId,
                response: {
                  response: "ACCEPTED",
                  respondedAt: "2098-11-03T10:00:00Z",
                  notes: null,
                },
              },
              {
                ...commonOffer,
                id: unpublishedOfferId,
                offerNumber: "OFR-PREPARING-0002",
                status: "SENT",
                currentDocumentVersionId: null,
                currentPublicationId: null,
                generatedDocumentId: null,
                response: null,
              },
            ],
          },
        }),
      );
      await page.route(
        `**/api/admissions/applicant/offers/${publishedOfferId}/published-document`,
        (route) =>
          route.fulfill({
            json: {
              offerId: publishedOfferId,
              publicationId,
              generatedDocumentId,
              documentNumber: "OFR-PUBLISHED-0001-V1",
              checksumSha256: "e2e-checksum",
            },
          }),
      );
      await page.route(
        `**/api/documents/${generatedDocumentId}/applicant-download?disposition=inline`,
        (route) =>
          route.fulfill({
            json: { downloadUrl: `${applicantPortalUrl}/e2e-offer-letter.pdf` },
          }),
      );

      await page.goto(applicantPortalUrl);
      const [offersResponse] = await Promise.all([
        page.waitForResponse("**/api/admissions/registers/myOffers?**"),
        login(page, fixture),
      ]);
      expect(offersResponse.ok()).toBe(true);
      await expect(
        page.getByRole("heading", { name: "Admission offers", exact: true }),
      ).toBeVisible();

      const publishedOffer = page.getByTestId(`admission-offer-${publishedOfferId}`);
      await expect(
        publishedOffer.getByRole("button", { name: "Preview", exact: true }),
      ).toBeVisible();
      await expect(
        publishedOffer.getByRole("button", { name: "Download", exact: true }),
      ).toBeVisible();
      await expect(
        publishedOffer.getByRole("button", {
          name: "Accept offer",
          exact: true,
        }),
      ).toHaveCount(0);
      await expect(
        publishedOffer.getByRole("button", { name: "Decline", exact: true }),
      ).toHaveCount(0);

      const publishedDocumentRequest = page.waitForRequest((request) =>
        request
          .url()
          .includes(`/api/admissions/applicant/offers/${publishedOfferId}/published-document`),
      );
      const offerPreviewPagePromise = page.context().waitForEvent("page");
      await publishedOffer.getByRole("button", { name: "Preview", exact: true }).click();
      await publishedDocumentRequest;
      const offerPreviewPage = await offerPreviewPagePromise;
      await expect(offerPreviewPage).toHaveURL(`${applicantPortalUrl}/e2e-offer-letter.pdf`);
      await offerPreviewPage.close();

      const unpublishedOffer = page.getByTestId(`admission-offer-${unpublishedOfferId}`);
      await expect(
        unpublishedOffer.getByText("Offer letter being prepared", {
          exact: true,
        }),
      ).toBeVisible();
      await expect(
        unpublishedOffer.getByRole("button", { name: "Preview", exact: true }),
      ).toHaveCount(0);
      await expect(
        unpublishedOffer.getByRole("button", { name: "Download", exact: true }),
      ).toHaveCount(0);
      await expect(
        unpublishedOffer.getByRole("button", {
          name: "Accept offer",
          exact: true,
        }),
      ).toHaveCount(0);
      await expect(
        unpublishedOffer.getByRole("button", { name: "Decline", exact: true }),
      ).toHaveCount(0);

      await page.route(
        `**/api/admissions/applications/${publishedApplicationId}/workspace`,
        (route) =>
          route.fulfill({
            json: {
              application: {
                id: publishedApplicationId,
                applicationNumber: commonOffer.applicationNumber,
                applicantNumber: commonOffer.applicantNumber,
                applicantName: commonOffer.applicantName,
                intakeId: fixture!.intakeId,
                intakeCode: `BI_${fixture!.codeSuffix}`,
                applicationTypeId: fixture!.applicationTypeId,
                applicationTypeName: fixture!.applicationTypeName,
                status: "OFFERED",
                paymentRequired: false,
                paymentClearanceStatus: "NOT_REQUIRED",
                paymentWaiverReason: null,
                canSubmit: false,
                canEnterReview: true,
                calculatedTotalPoints: null,
                pointsCalculatedAt: null,
                programmeChoices: [],
                payment: null,
              },
              profile: {
                id: randomUUID(),
                userId: randomUUID(),
                applicantNumber: commonOffer.applicantNumber,
                applicantCategoryCode: "LOCAL",
                titleCode: "MR",
                firstName: "Browser",
                middleNames: null,
                lastName: "Applicant",
                dateOfBirth: "1999-01-15",
                genderCode: "MALE",
                maritalStatusCode: "SINGLE",
                nationalIdNumber: "99-OFFER-UI",
                passportNumber: null,
                countryId: fixture!.countryId,
                nationalityCountryId: fixture!.countryId,
                placeOfBirth: "Harare",
                disabilityStatusCode: "NONE",
                specialNeeds: null,
                sponsorTypeCode: "SELF",
                primaryEmail: fixture!.username,
                primaryPhone: "+263772000001",
                postalAddress: null,
                residentialAddress: "Harare",
                completenessPercentage: 100,
                missingRequiredFields: [],
                createdAt: "2098-10-01T10:00:00Z",
                updatedAt: "2098-11-03T10:00:00Z",
                version: 0,
              },
              sections: [
                {
                  id: randomUUID(),
                  code: "REVIEW_DECLARATION",
                  name: "Review and declaration",
                  required: true,
                  repeatable: false,
                  minimumRecords: 0,
                  sortOrder: 90,
                  status: "COMPLETE",
                  completedAt: "2098-10-02T10:00:00Z",
                  completionSummary: "Application submitted.",
                  version: 0,
                },
              ],
              nextOfKin: [],
              employmentHistory: [],
              referees: [],
              priorUzDeclaration: null,
              professionalAchievementsDeclaredNone: true,
              ...applicantFormOptions,
              professionalAchievements: [],
              programmeEntryPreferences: [],
              qualifications: [],
              documents: {
                requirements: [],
                requiredDocumentsUploaded: true,
                allRequiredDocumentsVerified: true,
              },
              readyForSubmission: false,
              missingRequirements: [],
              declarationAcceptedAt: "2098-10-02T10:00:00Z",
              declarationVersion: "2026.1",
              workflowProgress: {
                currentStageCode: "OFFER",
                stages: [],
              },
            },
          }),
      );
      await page.route("**/api/admissions/lookups/myRoute?**", (route) =>
        route.fulfill({ json: { sections: [] } }),
      );
      await page.route("**/api/admissions/lookups/myProgrammes?**", (route) =>
        route.fulfill({ json: { items: [], totalElements: 0 } }),
      );
      await page.route("**/api/core/lookups/countries?**", (route) =>
        route.fulfill({ json: { items: [], totalElements: 0 } }),
      );

      await page.route(
        `**/api/admissions/applications/${publishedApplicationId}/choice-changes?**`,
        (route) =>
          route.fulfill({
            json: { canRequest: false, maximumChoices: 2, options: [], current: [], history: [] },
          }),
      );
      await page.goto(`${applicantPortalUrl}/applications/${publishedApplicationId}`);
      const previewFromWorkspace = page.getByRole("button", {
        name: "Preview offer letter",
        exact: true,
      });
      await expect(previewFromWorkspace).toBeVisible();
      await expect(
        page.getByRole("button", { name: "Download offer letter", exact: true }),
      ).toBeVisible();

      const workspacePreviewPagePromise = page.context().waitForEvent("page");
      await previewFromWorkspace.click();
      const workspacePreviewPage = await workspacePreviewPagePromise;
      await expect(workspacePreviewPage).toHaveURL(`${applicantPortalUrl}/e2e-offer-letter.pdf`);
      await workspacePreviewPage.close();
    } finally {
      await cleanupFixture(fixture);
    }
  });

  test("shows manual payment evidence and keeps card checkout inside the application", async ({
    page,
  }) => {
    test.setTimeout(90_000);
    let fixture: ApplicantFixture | null = null;
    try {
      fixture = await createFixture();
      await page.goto(applicantPortalUrl);
      await login(page, fixture);

      const applicationId = randomUUID();
      const financePaymentReferenceId = randomUUID();
      const checkoutAttemptId = randomUUID();
      let paymentConfirmed = false;
      let paymentProofUploaded = false;
      let reconciledAttemptId: string | undefined;
      let declarationAcceptedAt: string | null = null;
      const workspaceRoute = `**/api/admissions/applications/${applicationId}/{workspace,declaration}`;
      await page.route(workspaceRoute, (route) => {
        const feeStepComplete = paymentProofUploaded || paymentConfirmed;
        if (route.request().method() === "PUT") {
          expect(feeStepComplete).toBe(true);
          expect(route.request().postDataJSON().accepted).toBe(true);
          declarationAcceptedAt = "2026-08-10T08:16:00Z";
        }
        return route.fulfill({
          status: 200,
          contentType: "application/json",
          body: JSON.stringify({
            application: {
              id: applicationId,
              applicationNumber: "EMH-PAYMENT-UI-0001",
              applicantNumber: "APP-PAYMENT-UI-0001",
              applicantName: "Browser Applicant",
              intakeId: fixture!.intakeId,
              intakeCode: `BI_${fixture!.codeSuffix}`,
              applicationTypeId: fixture!.applicationTypeId,
              applicationTypeName: fixture!.applicationTypeName,
              status: "DRAFT",
              paymentRequired: true,
              paymentClearanceStatus: paymentConfirmed ? "PAID" : "PENDING",
              paymentWaiverReason: null,
              canSubmit: feeStepComplete && Boolean(declarationAcceptedAt),
              canEnterReview: paymentConfirmed,
              calculatedTotalPoints: null,
              pointsCalculatedAt: null,
              programmeChoices: [],
              payment: {
                financePaymentReferenceId,
                reference: "EMH-PAY-0000000442",
                amountDue: 25,
                currencyCode: "USD",
                baseCurrencyCode: "USD",
                baseAmountDue: 25,
                ratingStatus: "RATED",
                status: paymentConfirmed ? "PAID" : "PENDING",
                requiredForSubmission: true,
                workflowCleared: paymentConfirmed,
                paidAt: paymentConfirmed ? "2026-08-10T08:43:33Z" : null,
              },
            },
            profile: {
              id: randomUUID(),
              userId: randomUUID(),
              applicantNumber: "APP-PAYMENT-UI-0001",
              applicantCategoryCode: "LOCAL",
              titleCode: "MR",
              firstName: "Browser",
              middleNames: null,
              lastName: "Applicant",
              dateOfBirth: "1999-01-15",
              genderCode: "MALE",
              maritalStatusCode: "SINGLE",
              nationalIdNumber: "99-UI",
              passportNumber: null,
              countryId: fixture!.countryId,
              nationalityCountryId: fixture!.countryId,
              placeOfBirth: "Harare",
              disabilityStatusCode: "NONE",
              specialNeeds: null,
              sponsorTypeCode: "SELF",
              primaryEmail: fixture!.username,
              primaryPhone: "+263772000001",
              postalAddress: null,
              residentialAddress: "Harare",
              completenessPercentage: 100,
              missingRequiredFields: [],
              createdAt: "2026-08-10T06:00:00Z",
              updatedAt: "2026-08-10T06:00:00Z",
              version: 0,
            },
            sections: [
              {
                id: randomUUID(),
                code: "PAYMENT",
                name: "Application fee",
                required: true,
                repeatable: false,
                minimumRecords: 0,
                sortOrder: 80,
                status: feeStepComplete ? "COMPLETE" : "IN_PROGRESS",
                completedAt: feeStepComplete ? "2026-08-10T08:15:00Z" : null,
                completionSummary: paymentConfirmed
                  ? "Application fee confirmed."
                  : paymentProofUploaded
                    ? "Proof of payment uploaded. Finance verification is pending."
                    : "Upload proof of payment or pay online before submitting.",
                version: 0,
              },
              {
                id: randomUUID(),
                code: "REVIEW_DECLARATION",
                name: "Review and declaration",
                required: true,
                repeatable: false,
                minimumRecords: 0,
                sortOrder: 90,
                status: declarationAcceptedAt ? "COMPLETE" : "IN_PROGRESS",
                completedAt: declarationAcceptedAt,
                completionSummary: declarationAcceptedAt
                  ? "Applicant declaration accepted."
                  : "Review and accept the applicant declaration.",
                version: 0,
              },
            ],
            nextOfKin: [],
            employmentHistory: [],
            referees: [],
            qualifications: [],
            priorUzDeclaration: null,
            professionalAchievementsDeclaredNone: false,
            ...applicantFormOptions,
            professionalAchievements: [],
            documents: {
              requirements: [],
              requiredDocumentsUploaded: true,
              allRequiredDocumentsVerified: false,
            },
            readyForSubmission: feeStepComplete && Boolean(declarationAcceptedAt),
            missingRequirements: [
              ...(!feeStepComplete
                ? ["Application fee: Upload proof of payment or pay online before submitting."]
                : []),
              ...(!declarationAcceptedAt ? ["Review and accept the applicant declaration."] : []),
            ],
            declarationAcceptedAt,
            declarationVersion: declarationAcceptedAt ? "2026.1" : null,
          }),
        });
      });
      await page.route("**/api/admissions/lookups/myRoute?**", (route) =>
        route.fulfill({ json: { sections: [] } }),
      );
      await page.route("**/api/admissions/lookups/myProgrammes?**", (route) =>
        route.fulfill({ json: { items: [], totalElements: 0 } }),
      );
      await page.route("**/api/core/lookups/countries?**", (route) =>
        route.fulfill({
          status: 200,
          contentType: "application/json",
          body: JSON.stringify({ items: [], totalElements: 0 }),
        }),
      );
      await page.route(
        `**/api/finance/application-payment-references/by-application/${applicationId}/payment-options`,
        (route) =>
          route.fulfill({
            status: 200,
            contentType: "application/json",
            body: JSON.stringify({
              proofOfPaymentUploadAvailable: true,
              onlinePayment: {
                available: true,
                availabilityMessage: "Pay the application fee securely by debit or credit card.",
              },
            }),
          }),
      );
      await page.route(
        `**/api/finance/application-payment-references/by-application/${applicationId}/online-checkouts`,
        (route) =>
          route.fulfill({
            status: 201,
            contentType: "application/json",
            body: JSON.stringify({
              attemptId: checkoutAttemptId,
              embeddedCheckoutUrl: "https://portal.host.iveri.com/Lite/LiteBox",
              returnMessageOrigin: new URL(applicantPortalUrl).origin,
              formParameters: {
                Lite_Merchant_ApplicationId: "{00000000-0000-0000-0000-000000000001}",
                Lite_Order_Amount: "2500",
                Lite_ConsumerOrderID_PreFix: "EMH",
                Lite_Merchant_Trace: "payment-ui-trace",
                Ecom_BillTo_Online_Email: fixture!.username,
              },
              expiresAt: "2026-08-10T07:30:00Z",
            }),
          }),
      );
      await page.route(
        `**/api/finance/application-payment-references/by-application/${applicationId}/online-checkouts/reconcile`,
        (route) => {
          const request = route.request().postDataJSON() as {
            attemptId?: string;
          };
          if (request.attemptId) {
            reconciledAttemptId = request.attemptId;
            paymentConfirmed = true;
          }
          return route.fulfill({
            status: 200,
            contentType: "application/json",
            body: JSON.stringify({
              status: paymentConfirmed ? "PAID" : "PENDING",
              workflowCleared: paymentConfirmed,
            }),
          });
        },
      );
      await page.route("https://portal.host.iveri.com/Lite/LiteBox", (route) =>
        route.fulfill({
          status: 200,
          contentType: "text/html",
          body: `<!doctype html><html><body><main></main><script>
          addEventListener('message', event => {
            const request = JSON.parse(event.data)
            const fields = Object.fromEntries(request.form.map(field => [field.name, field.value]))
            if (!fields.Lite_ConsumerOrderID_PreFix) return
            document.querySelector('main').innerHTML = '<label>Card Number <input name="cardNumber"></label>'
          })
        </script></body></html>`,
        }),
      );
      await page.route(
        `**/api/documents/uploads?ownerType=FINANCE_RECORD&ownerId=${financePaymentReferenceId}&**`,
        (route) =>
          route.fulfill({
            status: 200,
            contentType: "application/json",
            body: JSON.stringify({
              totalElements: paymentProofUploaded ? 1 : 0,
              items: paymentProofUploaded
                ? [
                    {
                      id: "pending-payment-proof",
                      documentTypeCode: "PROOF_OF_PAYMENT",
                      originalFileName: "bank-proof.pdf",
                      uploadedAt: "2026-08-10T08:15:00Z",
                      verificationStatus: "PENDING",
                      rejectionReason: null,
                    },
                  ]
                : [],
            }),
          }),
      );
      await page.route("**/api/documents/uploads", (route) => {
        if (route.request().method() !== "POST") return route.continue();
        paymentProofUploaded = true;
        return route.fulfill({
          status: 201,
          contentType: "application/json",
          body: JSON.stringify({
            id: "pending-payment-proof",
            documentTypeCode: "PROOF_OF_PAYMENT",
            originalFileName: "bank-proof.pdf",
            uploadedAt: "2026-08-10T08:15:00Z",
            verificationStatus: "PENDING",
            rejectionReason: null,
          }),
        });
      });

      await page.goto(`${applicantPortalUrl}/applications/${applicationId}`);
      await expect(
        page.getByRole("heading", { name: "Application fee", exact: true }),
      ).toBeVisible();
      await expect(page.getByText("EMH-PAY-0000000442", { exact: true })).toHaveCount(0);
      await expect(
        page.getByRole("heading", {
          name: "Already paid by bank?",
          exact: true,
        }),
      ).toBeVisible();
      await expect(page.getByLabel("Proof of payment")).toBeVisible();
      await expect(page.getByRole("heading", { name: "Pay online", exact: true })).toBeVisible();
      await expect(page.getByRole("button", { name: "Pay USD 25 now", exact: true })).toBeVisible();
      await expect(page.getByText(/Pay by card with iVeri/i)).toBeVisible();

      await page.getByLabel("Proof of payment").setInputFiles({
        name: "bank-proof.pdf",
        mimeType: "application/pdf",
        buffer: Buffer.from("%PDF-1.4\n% pending bank proof\n%%EOF\n"),
      });
      await expect(page.getByRole("heading", { name: "Proof of payment uploaded" })).toBeVisible();
      await page.getByRole("button", { name: "OK" }).click();
      await page
        .getByRole("navigation", { name: "Application process" })
        .getByRole("button", { name: /Review and declaration/ })
        .click();
      const submitApplication = page.getByRole("button", {
        name: "Submit application",
        exact: true,
      });
      await expect(submitApplication).toBeDisabled();
      await page.getByRole("button", { name: "Accept declaration", exact: true }).click();
      await page.getByRole("dialog").getByRole("button", { name: "Accept declaration" }).click();
      await expect(
        page.getByText("You can submit while Finance checks your payment."),
      ).toBeVisible();
      await expect(submitApplication).toBeEnabled();
      await submitApplication.click();
      await expect(page.getByRole("heading", { name: "Submit this application?" })).toBeVisible();
      await page.getByRole("button", { name: "Cancel", exact: true }).click();
      await page
        .getByRole("navigation", { name: "Application process" })
        .getByRole("button", { name: /Application fee/ })
        .click();

      await page.getByRole("button", { name: "Pay USD 25 now", exact: true }).click();
      await expect(page.getByRole("dialog", { name: "Make payment" })).toHaveCount(0);
      await expect(page.getByRole("heading", { name: "Pay USD 25", exact: true })).toBeVisible();
      await expect(page.getByTitle("Secure card payment")).toBeVisible();
      await expect(page.getByRole("button", { name: "Cancel payment", exact: true })).toBeVisible();
      await expect(page).toHaveURL(`${applicantPortalUrl}/applications/${applicationId}`);

      const checkoutFrame = page
        .frames()
        .find((frame) => frame.url() === "https://portal.host.iveri.com/Lite/LiteBox");
      expect(checkoutFrame).toBeTruthy();
      await expect(checkoutFrame!.getByLabel("Card Number")).toBeVisible();
      await checkoutFrame!.evaluate((merchantSiteOrigin) => {
        window.parent.postMessage(
          JSON.stringify({
            Lite_Payment_Card_Status: "0",
            Lite_Merchant_Trace: "payment-ui-trace",
          }),
          merchantSiteOrigin,
        );
      }, new URL(applicantPortalUrl).origin);
      await expect(page.getByTitle("Secure card payment")).toBeHidden();
      await expect(page.getByRole("heading", { name: "Payment confirmed" })).toBeVisible();
      expect(reconciledAttemptId).toBe(checkoutAttemptId);
      await expect(page.getByText("Application fee confirmed", { exact: true })).toBeVisible();

      await page.route("**/api/admissions/registers/myApplications?**", (route) =>
        route.fulfill({
          status: 200,
          contentType: "application/json",
          body: JSON.stringify({
            totalElements: 1,
            items: [
              {
                id: applicationId,
                applicationNumber: "EMH-PAYMENT-UI-0001",
                applicantNumber: "APP-PAYMENT-UI-0001",
                applicantName: "Browser Applicant",
                intakeId: fixture!.intakeId,
                intakeCode: `BI_${fixture!.codeSuffix}`,
                applicationTypeId: fixture!.applicationTypeId,
                applicationTypeName: fixture!.applicationTypeName,
                status: "SUBMITTED",
                paymentRequired: true,
                feePolicy: {
                  policyStatus: "FEE_STRUCTURE",
                  feeStructureId: randomUUID(),
                  feeStructureCode: "APPLICATION_FEE",
                  feeStructureName: "Application fee",
                  feeStructureVersion: 0,
                  programmeLevelId: fixture!.programmeLevelId,
                  programmeLevelCode: `BUG_${fixture!.codeSuffix}`,
                  applicantCategoryCode: "LOCAL",
                  amount: 25,
                  currencyCode: "USD",
                  effectiveAt: "2026-08-10T06:00:00Z",
                  feeFreeReason: null,
                  feePolicyDecidedByUserId: null,
                  feePolicyDecidedAt: null,
                },
                paymentClearanceStatus: "PENDING",
                paymentWaiverReason: null,
                canSubmit: false,
                canEnterReview: false,
                calculatedTotalPoints: null,
                pointsCalculatedAt: null,
                admissionsClearanceStatus: "NOT_CONFIRMED",
                confirmedByUserId: null,
                confirmedAt: null,
                confirmationReason: null,
                payment: {
                  financePaymentReferenceId,
                  reference: "EMH-PAY-0000000442",
                  amountDue: 25,
                  currencyCode: "USD",
                  baseCurrencyCode: "USD",
                  baseAmountDue: 25,
                  ratingStatus: "RATED",
                  status: "PENDING",
                  requiredForSubmission: false,
                  workflowCleared: false,
                  paidAt: null,
                },
                programmeChoices: [],
              },
            ],
          }),
        }),
      );
      await page.route(`**/api/admissions/applications/${applicationId}/documents/mine`, (route) =>
        route.fulfill({
          status: 200,
          contentType: "application/json",
          body: JSON.stringify({
            applicationId,
            applicationNumber: "EMH-PAYMENT-UI-0001",
            requiredDocumentsUploaded: true,
            requiredDocumentsVerified: true,
            missingRequirementCodes: [],
            pendingRequirementCodes: [],
            rejectedRequirementCodes: [],
            requirements: [],
          }),
        }),
      );
      await page.goto(applicantPortalUrl);
      await expect(
        page.getByText("Admissions will review your application once Finance clears the fee.", {
          exact: true,
        }),
      ).toBeVisible();
    } finally {
      await cleanupFixture(fixture);
    }
  });

  test("selects an Academic Setup programme and persists its curriculum snapshot", async ({
    page,
  }, testInfo) => {
    await verifyProgrammeChoice(page, testInfo, false);
  });

  test("saves an eligible programme choice before curriculum setup", async ({ page }, testInfo) => {
    await verifyProgrammeChoice(page, testInfo, true);
  });

  async function verifyProgrammeChoice(page: Page, testInfo: TestInfo, withoutCurriculum: boolean) {
    test.setTimeout(60_000);
    let fixture: ApplicantFixture | null = null;
    try {
      fixture = await createFixture({ withoutCurriculum });
      const consoleErrors: string[] = [];
      page.on(
        "console",
        (message) => message.type() === "error" && consoleErrors.push(message.text()),
      );
      await page.goto(applicantPortalUrl);
      await login(page, fixture);
      await page.getByRole("link", { name: "Start application" }).first().click();
      await expect(page).toHaveURL(`${applicantPortalUrl}/applications/new`);
      await expect(page.getByRole("dialog")).toHaveCount(0);

      await selectStartField(page, "Application type", fixture.applicationTypeName);
      expect(
        await page.evaluate(
          () => document.documentElement.scrollWidth - document.documentElement.clientWidth,
        ),
      ).toBeLessThanOrEqual(1);
      const startJourneyNavigator = page.getByRole("navigation", {
        name: "Application process",
      });
      await expect(
        startJourneyNavigator.getByRole("button", {
          name: /Application route/,
        }),
      ).toBeVisible();
      await expect(
        startJourneyNavigator.getByRole("button", {
          name: /Applicant details/,
        }),
      ).toBeVisible();
      await expect(
        startJourneyNavigator.getByRole("button", {
          name: /Programme choices/,
        }),
      ).toBeVisible();
      await expect(
        startJourneyNavigator.getByRole("button", { name: /Personal details/ }),
      ).toHaveCount(0);
      await expect(
        startJourneyNavigator.getByRole("button", { name: /Qualifications/ }),
      ).toBeVisible();
      await expect(
        startJourneyNavigator.getByRole("button", {
          name: /Review and declaration/,
        }),
      ).toBeVisible();
      await selectStartField(page, "Intake", fixture.intakeName);

      await Promise.all([
        page.waitForURL(`${applicantPortalUrl}/applications/**`),
        page
          .getByRole("button", { name: "Create draft", exact: true })
          .evaluate((element: HTMLElement) => element.click()),
      ]);

      const workspaceNavigator = page.getByRole("navigation", {
        name: "Application process",
      });
      await expect(
        workspaceNavigator.getByRole("button", { name: /Application setup/ }),
      ).toHaveCount(0);
      await expect(workspaceNavigator.getByRole("button").first()).toContainText(
        "Application route",
      );
      await expect(
        workspaceNavigator.getByRole("button", { name: /Applicant details/ }),
      ).toBeVisible();
      await expect(
        workspaceNavigator.getByRole("button", { name: /Personal details/ }),
      ).toHaveCount(0);
      await expect(
        page.getByRole("heading", { name: "Applicant details", exact: true }),
      ).toBeVisible();
      const profileSaveRequests: string[] = [];
      page.on("request", (request) => {
        if (request.method() === "PUT" && request.url().includes("/profile"))
          profileSaveRequests.push(request.url());
      });
      await expect(page.getByLabel("First name")).not.toBeEditable();
      await expect(page.getByLabel("First name")).toHaveValue("Browser");
      await expect(page.getByLabel("Last name")).not.toBeEditable();
      await expect(page.getByLabel("Last name")).toHaveValue("Applicant");
      await page.waitForTimeout(1_100);
      expect(profileSaveRequests).toEqual([]);
      await expect(page.getByRole("dialog")).toHaveCount(0);
      await workspaceNavigator.getByRole("button", { name: /Next of kin/ }).click();
      await expect(page.getByLabel("Full name", { exact: true })).toBeVisible();
      await expect(page.getByLabel("Full name")).toBeVisible();
      await expect(page.getByRole("dialog")).toHaveCount(0);
      await workspaceNavigator
        .getByRole("button", { name: /Programme choices/ })
        .evaluate((element: HTMLElement) => element.click());
      await expect(
        page.getByRole("heading", {
          name: "Programme choices",
          exact: true,
          level: 1,
        }),
      ).toBeVisible();
      await page.getByLabel("Programme choices").click();
      await expect(
        page.getByRole("option", { name: new RegExp(fixture.programmeCode) }),
      ).toBeVisible();
      await page.getByRole("option", { name: new RegExp(fixture.programmeCode) }).click();
      await page.keyboard.press("Escape");
      await expect(page.getByRole("listbox")).toBeHidden();
      await page.getByRole("button", { name: "Save", exact: true }).click();
      await expect(page.getByText(/^Saved$/).first()).toBeVisible();
      await expect(
        page
          .getByText(`${fixture.programmeCode} · Browser Verified Programme`, {
            exact: true,
          })
          .last(),
      ).toBeVisible();
      await expect(
        page
          .locator("#application-section-editor")
          .getByText(
            withoutCurriculum
              ? "Department of Computing"
              : `Department of Computing · Curriculum ${fixture.calendarYear}.1`,
            {
              exact: true,
            },
          ),
      ).toBeVisible();
      const savedVersion = executeSql(
        "emhare_admissions",
        `SELECT COALESCE(programme_version_id::text, 'unassigned') FROM application_programme_choices
         WHERE programme_id = '${fixture.programmeId}' AND catalogue_snapshot_status = 'VALIDATED' AND deleted_at IS NULL;`,
        true,
      ).trim();
      expect(savedVersion).toBe(withoutCurriculum ? "unassigned" : fixture.programmeVersionId);
      await page.screenshot({
        path: testInfo.outputPath("applicant-programme-choice.png"),
        fullPage: true,
      });
      expect(consoleErrors).toEqual([]);
    } finally {
      await cleanupFixture(fixture);
    }
  }

  test("enforces the configured minimum of two programme choices before saving", async ({
    page,
  }) => {
    test.setTimeout(60_000);
    let fixture: ApplicantFixture | null = null;
    try {
      fixture = await createFixture({ minimumProgrammeChoices: 2 });
      await page.goto(applicantPortalUrl);
      await login(page, fixture);
      await page.getByRole("link", { name: "Start application" }).first().click();
      await selectStartField(page, "Application type", fixture.applicationTypeName);
      await selectStartField(page, "Intake", fixture.intakeName);
      await Promise.all([
        page.waitForURL(`${applicantPortalUrl}/applications/**`),
        page
          .getByRole("button", { name: "Create draft", exact: true })
          .evaluate((element: HTMLElement) => element.click()),
      ]);

      const workspaceNavigator = page.getByRole("navigation", { name: "Application process" });
      await expect(
        page.getByRole("heading", { name: "Applicant details", exact: true }),
      ).toBeVisible();
      await page.waitForTimeout(1_100);
      await workspaceNavigator.getByRole("button", { name: /Next of kin/ }).click();
      await expect(page.getByLabel("Full name", { exact: true })).toBeVisible();
      await workspaceNavigator
        .getByRole("button", { name: /Programme choices/ })
        .evaluate((element: HTMLButtonElement) => {
          element.click();
        });
      await page.getByLabel("Programme choices").click();
      await page.getByRole("option", { name: new RegExp(fixture.programmeCode) }).click();
      await page.keyboard.press("Escape");
      const programmeChoiceWrites: string[] = [];
      page.on("request", (request) => {
        if (request.method() === "PUT" && request.url().endsWith("/programme-choices"))
          programmeChoiceWrites.push(request.url());
      });

      await page.getByRole("button", { name: "Save", exact: true }).click();

      await expect(
        page.getByText("Choose at least 2 distinct Programmes.", { exact: true }),
      ).toBeVisible();
      expect(programmeChoiceWrites).toEqual([]);
    } finally {
      await cleanupFixture(fixture);
    }
  });

  test("completes the draft workspace as one sequential applicant journey", async ({
    page,
  }, testInfo) => {
    test.setTimeout(180_000);
    let fixture: ApplicantFixture | null = null;
    try {
      fixture = await createFixture();
      const consoleErrors: string[] = [];
      const failedResponses: string[] = [];
      page.on(
        "console",
        (message) => message.type() === "error" && consoleErrors.push(message.text()),
      );
      page.on("response", (response) => {
        if (response.url().includes("/api/") && response.status() >= 400) {
          failedResponses.push(
            `${response.status()} ${response.request().method()} ${response.url()}`,
          );
        }
      });

      await page.goto(applicantPortalUrl);
      await login(page, fixture);
      await page.getByRole("link", { name: "Start application" }).first().click();

      await selectStartField(page, "Application type", fixture.applicationTypeName);
      await selectStartField(page, "Intake", fixture.intakeName);
      await Promise.all([
        page.waitForURL(`${applicantPortalUrl}/applications/**`),
        page
          .getByRole("button", { name: "Create draft", exact: true })
          .evaluate((element: HTMLElement) => element.click()),
      ]);

      const workspaceNavigator = page.getByRole("navigation", {
        name: "Application process",
      });
      await expect(
        workspaceNavigator.getByRole("button", { name: /Application setup/ }),
      ).toHaveCount(0);
      await expect(workspaceNavigator.getByRole("button").first()).toContainText(
        "Application route",
      );
      await expect(
        workspaceNavigator.getByRole("button", { name: /Applicant details/ }),
      ).toBeVisible();
      await expect(
        workspaceNavigator.getByRole("button", { name: /Personal details/ }),
      ).toHaveCount(0);
      await expect(
        page.getByRole("heading", { name: "Applicant details", exact: true }),
      ).toBeVisible();
      await expect(page.getByLabel("First name")).not.toBeEditable();
      await expect(page.getByLabel("First name")).toHaveValue("Browser");
      await expect(page.getByLabel("Last name")).not.toBeEditable();
      await expect(page.getByLabel("Last name")).toHaveValue("Applicant");
      await page.route("**/documents/*/prefill", (route) =>
        route.fulfill({
          json: {
            personalFields: {},
            qualificationResults: [],
            warnings: [],
            manualEntryAllowed: true,
            identityNameMismatch: {
              id: null,
              applicationId: page.url().split("/").at(-1),
              documentId: new URL(route.request().url()).pathname.split("/").at(-2),
              registeredName: { firstName: "Browser", middleNames: null, lastName: "Applicant" },
              documentName: { firstName: "Jordan", middleNames: "Alex", lastName: "Document" },
              status: "UNRESOLVED",
              version: 0,
            },
          },
        }),
      );
      await uploadRequiredPersonalEvidence(page, testInfo, fixture.codeSuffix);
      const replacementIdentityPath = testInfo.outputPath(
        `replacement-identity-${fixture.codeSuffix}.pdf`,
      );
      writeFileSync(
        replacementIdentityPath,
        `%PDF-1.4\n% corrected identity evidence ${fixture.codeSuffix}\n%%EOF\n`,
      );
      await uploadAutomaticEvidence(page, "National ID", replacementIdentityPath);
      await page.reload();
      await expect(page.getByRole("button", { name: "Use document details" })).toHaveCount(0);
      await expect(page.getByLabel("First name")).not.toBeEditable();
      await expect(page.getByLabel("Last name")).not.toBeEditable();
      await page.getByLabel("Middle names").fill("Alex");

      const profileSave = page.waitForResponse(
        (response) =>
          response.url().includes("/api/admissions/applications/") &&
          response.url().endsWith("/profile") &&
          response.request().method() === "PUT" &&
          response.ok(),
      );
      await selectOption(page, "Title", "Mr");
      await page.getByLabel("Date of birth").fill("1999-01-15");
      await selectOption(page, "Gender", "Male");
      await selectOption(page, "Marital status", "Single");
      await page
        .getByLabel("National ID number")
        .fill(`99-${String(parseInt(fixture.codeSuffix, 16) % 10000000).padStart(7, "0")}-A-01`);
      await selectOption(page, "Country of residence", "Zimbabwe");
      await selectOption(page, "Nationality", "Zimbabwe");
      const activeSection = page.locator("#application-section-editor");
      await activeSection.getByLabel("Phone number").fill("+263772000001");
      await activeSection.getByLabel("Residential address").fill("630 Churchill Avenue, Harare");
      await profileSave;
      await expect(page.getByText(/^Draft saved/)).toBeVisible();
      await page.reload();
      await workspaceNavigator.getByRole("button", { name: /Applicant details/ }).click();
      await expect(page.getByLabel("First name")).toHaveValue("Browser");
      await expect(page.getByLabel("Last name")).toHaveValue("Applicant");
      const accountContext = await keycloakAdminContext();
      try {
        const account = await accountContext.get(
          `${keycloakBaseUrl}/admin/realms/${keycloakRealm}/users/${fixture.userId}`,
        );
        expect(account.ok()).toBeTruthy();
        expect(await account.json()).toMatchObject({ firstName: "Browser", lastName: "Applicant" });
      } finally {
        await accountContext.dispose();
      }

      await clickVisibleButtonContaining(page, "Continue: Next of kin");
      await expect(page.getByRole("heading", { name: "Next of kin", exact: true })).toBeVisible();
      await expect(page.getByLabel("Full name", { exact: true })).toBeVisible();
      await expect(page.getByRole("dialog")).toHaveCount(0);
      await checkApplicantFormLayout(page, testInfo);
      await page.getByLabel("Full name").fill("Tariro Applicant");
      await selectOption(page, "Relationship", "Parent");
      await page.getByLabel("Phone number").fill("+263772000002");
      await page.getByLabel("Email").fill(`kin-${fixture.codeSuffix.toLowerCase()}@example.test`);
      await page.getByLabel("Address").fill("Harare");
      await clickVisibleButtonContaining(page, "Save");
      await expect(page.getByText("Tariro Applicant")).toBeVisible();

      await clickVisibleButtonContaining(page, "Continue: Qualifications");
      await expect(
        page.getByRole("heading", { name: "Qualifications", exact: true }),
      ).toBeVisible();
      await expect(page.getByLabel("Qualification type", { exact: true })).toBeVisible();
      await expect(page.getByRole("dialog")).toHaveCount(0);
      await completeSchoolQualification(
        page,
        testInfo,
        fixture,
        "Browser Test High School",
        "C1234",
        `N${fixture.codeSuffix}`,
        "Save and add another",
      );
      await expect(
        page.getByRole("heading", { name: "Add qualification", exact: true }),
      ).toBeInViewport();
      await expect(page.getByText("Upload evidence to continue", { exact: true })).toBeVisible();
      await expect(page.getByLabel("School or institution")).toHaveCount(0);
      await expect(page.getByRole("button", { name: "Save and add another" })).toBeDisabled();
      await clickVisibleButtonContaining(page, "Continue: Programme choices");
      await expect(
        page.getByRole("heading", {
          name: "Programme choices",
          exact: true,
          level: 1,
        }),
      ).toBeVisible();
      await page
        .getByLabel("Programme choices")
        .evaluate((element: HTMLElement) => element.click());
      await expect(
        page.getByRole("option", { name: new RegExp(fixture.programmeCode) }),
      ).toBeVisible();
      await page
        .getByRole("option", { name: new RegExp(fixture.programmeCode) })
        .click({ force: true });
      await page.keyboard.press("Escape");
      await clickVisibleButtonContaining(page, "Save");
      await expect(page.getByText(/^Saved$/).first()).toBeVisible();
      await expect(
        page
          .getByText(`${fixture.programmeCode} · Browser Verified Programme`, {
            exact: true,
          })
          .last(),
      ).toBeVisible();
      await clickVisibleButtonContaining(page, "Continue: Review and declaration");

      await page.waitForFunction(() =>
        Array.from(document.querySelectorAll("h1")).some(
          (heading) => (heading.textContent ?? "").trim() === "Review and declaration",
        ),
      );
      await expect(
        activeSection.getByRole("button", { name: "Accept declaration", exact: true }),
      ).toBeVisible();
      await expect(
        activeSection.getByRole("heading", {
          name: "Application overview",
          exact: true,
        }),
      ).toBeVisible();
      await expect(
        activeSection.getByText(fixture.applicationTypeName, { exact: true }),
      ).toBeVisible();
      await expect(
        activeSection.getByRole("heading", {
          name: "Applicant details",
          exact: true,
        }),
      ).toBeVisible();
      await expect(activeSection.getByText("Browser", { exact: true })).toBeVisible();
      await expect(activeSection.getByText("Applicant", { exact: true })).toBeVisible();
      await expect(
        activeSection.getByRole("heading", {
          name: "Next of kin",
          exact: true,
        }),
      ).toBeVisible();
      await expect(activeSection.getByText("Tariro Applicant", { exact: true })).toBeVisible();
      await expect(
        activeSection.getByRole("heading", {
          name: "Qualifications and results",
          exact: true,
        }),
      ).toBeVisible();
      await expect(
        activeSection.getByText(`English Language ${fixture.codeSuffix}`, {
          exact: true,
        }),
      ).toBeVisible();
      await expect(
        activeSection.getByText(`Mathematics ${fixture.codeSuffix}`, {
          exact: true,
        }),
      ).toBeVisible();
      await expect(
        activeSection.getByRole("heading", {
          name: "Programme choices",
          exact: true,
        }),
      ).toBeVisible();
      await expect(
        activeSection.getByText(`${fixture.programmeCode} · Browser Verified Programme`, {
          exact: true,
        }),
      ).toBeVisible();
      await expect(
        activeSection.getByRole("heading", {
          name: "Supporting documents",
          exact: true,
        }),
      ).toBeVisible();
      await expect(
        activeSection.getByText(`identity-evidence-${fixture.codeSuffix}.pdf`).first(),
      ).toBeVisible();
      await expect(
        activeSection.getByRole("heading", {
          name: "Application fee",
          exact: true,
        }),
      ).toBeVisible();

      const documentDownloadResponse = page.waitForResponse(
        (response) =>
          response.url().includes("/api/documents/uploads/") &&
          response.url().endsWith("/download?disposition=inline") &&
          response.request().method() === "GET" &&
          response.ok(),
      );
      await activeSection
        .getByRole("button", { name: "Preview National ID", exact: true })
        .evaluate((element: HTMLElement) => element.click());
      await documentDownloadResponse;
      await expect(activeSection.getByTitle("National ID preview")).toBeVisible();
      await activeSection
        .getByRole("button", { name: "Close document preview", exact: true })
        .evaluate((element: HTMLElement) => element.click());
      await expect(activeSection.getByTitle("National ID preview")).toHaveCount(0);

      await clickVisibleButtonContaining(page, "Accept declaration");
      await clickVisibleButtonContaining(page, "Accept declaration");
      await expect(page.getByText("Ready for submission")).toBeVisible();

      await clickVisibleButtonContaining(page, "Submit application");
      await clickVisibleButtonContaining(page, "Submit application");
      await expect(page.getByRole("heading", { name: "Application submitted" })).toBeVisible();
      await page
        .getByRole("button", { name: "OK" })
        .evaluate((element: HTMLElement) => element.click());
      await expect(page).toHaveURL(applicantPortalUrl + "/");

      await page.screenshot({
        path: testInfo.outputPath("applicant-full-journey.png"),
        fullPage: true,
      });
      expect(failedResponses).toEqual([]);
      expect(consoleErrors).toEqual([]);
    } finally {
      await cleanupFixture(fixture);
    }
  });

  for (const routeScenario of [
    {
      route: "POSTGRAD" as const,
      programmeName: "Master of Data Science",
      referenceCount: 2,
      requiresMbaDeclarations: false,
    },
    {
      route: "MBA" as const,
      programmeName: "Master of Business Administration",
      referenceCount: 3,
      requiresMbaDeclarations: true,
    },
    {
      route: "EDUCATION" as const,
      programmeName: "Master of Education",
      referenceCount: 3,
      requiresMbaDeclarations: false,
    },
  ]) {
    test(`completes a ${routeScenario.route} application with governed evidence and confidential references`, async ({
      page,
      browser,
    }, testInfo) => {
      test.setTimeout(240_000);
      let fixture: ApplicantFixture | null = null;
      try {
        fixture = await createFixture({ route: routeScenario.route });
        const consoleErrors: string[] = [];
        const failedResponses: string[] = [];
        page.on(
          "console",
          (message) => message.type() === "error" && consoleErrors.push(message.text()),
        );
        page.on("response", (response) => {
          if (response.url().includes("/api/") && response.status() >= 400) {
            failedResponses.push(
              `${response.status()} ${response.request().method()} ${response.url()}`,
            );
          }
        });

        await page.goto(applicantPortalUrl);
        await login(page, fixture);
        await page.getByRole("link", { name: "Start application" }).first().click();
        await selectStartField(page, "Application type", fixture.applicationTypeName);
        await selectStartField(page, "Intake", fixture.intakeName);
        await Promise.all([
          page.waitForURL(`${applicantPortalUrl}/applications/**`),
          page
            .getByRole("button", { name: "Create draft", exact: true })
            .evaluate((element: HTMLElement) => element.click()),
        ]);

        const workspaceNavigator = page.getByRole("navigation", {
          name: "Application process",
        });
        await expect(
          workspaceNavigator.getByRole("button", {
            name: /Employment history/,
          }),
        ).toBeVisible();
        await expect(workspaceNavigator.getByRole("button", { name: /Referees/ })).toBeVisible();
        await expect(
          workspaceNavigator.getByRole("button", { name: /Personal details/ }),
        ).toHaveCount(0);
        await expect(page.getByLabel("First name")).not.toBeEditable();
        await expect(page.getByLabel("First name")).toHaveValue("Browser");
        await expect(page.getByLabel("Last name")).not.toBeEditable();
        await expect(page.getByLabel("Last name")).toHaveValue("Applicant");
        await uploadRequiredPersonalEvidence(page, testInfo, fixture.codeSuffix);

        const profileSave = page.waitForResponse(
          (response) =>
            response.url().endsWith("/profile") &&
            response.request().method() === "PUT" &&
            response.ok(),
        );
        await selectOption(page, "Title", "Mr");
        await page.getByLabel("Date of birth").fill("1994-04-12");
        await selectOption(page, "Gender", "Male");
        await selectOption(page, "Marital status", "Single");
        await page
          .getByLabel("National ID number")
          .fill(`94-${String(parseInt(fixture.codeSuffix, 16) % 10000000).padStart(7, "0")}-A-01`);
        await selectOption(page, "Country of residence", "Zimbabwe");
        await selectOption(page, "Nationality", "Zimbabwe");
        const activeSection = page.locator("#application-section-editor");
        await activeSection.getByLabel("Phone number").fill("+263772100001");
        await activeSection.getByLabel("Residential address").fill("630 Churchill Avenue, Harare");
        await profileSave;

        await clickVisibleButtonContaining(page, "Continue: Next of kin");
        await page.getByLabel("Full name").fill("Tariro Applicant");
        await selectOption(page, "Relationship", "Parent");
        await page.getByLabel("Phone number").fill("+263772100002");
        await page.getByLabel("Email").fill(`kin-${fixture.codeSuffix.toLowerCase()}@example.test`);
        await page.getByLabel("Address").fill("Harare");
        await Promise.all([
          page.waitForResponse(
            (response) =>
              response.url().endsWith("/next-of-kin") &&
              response.request().method() === "POST" &&
              response.ok(),
          ),
          clickVisibleButtonContaining(page, "Save"),
        ]);
        await expect(page.getByText("Tariro Applicant")).toBeVisible();

        await verifyRepeatedApplicantRecordEdits(page, "next-of-kin", "nextOfKin", "Address", [
          "Harare, first correction",
          "Harare, verified contact address",
        ]);

        await clickVisibleButtonContaining(page, "Continue: Qualifications");
        await completeSchoolQualification(
          page,
          testInfo,
          fixture,
          "University of Zimbabwe",
          `UZ-${routeScenario.route}`,
          `${routeScenario.route}${fixture.codeSuffix}`,
        );

        await clickVisibleButtonContaining(page, "Continue: Employment history");
        await expect(
          page.getByRole("heading", {
            name: "Employment history",
            exact: true,
          }),
        ).toBeVisible();
        await page.getByLabel("Employer").fill("UZ Business School");
        await page.getByLabel("Position").fill("Operations Manager");
        await page.getByLabel("Started on").fill("2020-01-15");
        await page.getByLabel("Ended on").fill("2025-12-31");
        await page
          .getByLabel("Responsibilities")
          .fill("Leading operational planning, people management, and service improvement.");
        await Promise.all([
          page.waitForResponse(
            (response) =>
              response.url().endsWith("/employment-history") &&
              response.request().method() === "POST" &&
              response.ok(),
          ),
          clickVisibleButtonContaining(page, "Save"),
        ]);
        await expect(page.getByText("Operations Manager · UZ Business School")).toBeVisible();

        await verifyRepeatedApplicantRecordEdits(
          page,
          "employment-history",
          "employmentHistory",
          "Responsibilities",
          [
            "Leading operational planning and people management.",
            "Leading operational planning, people management, and service improvement.",
          ],
        );

        if (routeScenario.requiresMbaDeclarations) {
          await clickVisibleButtonContaining(page, "Continue: Previous UZ study");
          await expect(
            page.getByRole("heading", {
              name: "Previous UZ study",
              exact: true,
              level: 1,
            }),
          ).toBeVisible();
          await clickVisibleButtonContaining(page, "Save");
          await expect(page.getByText(/^Saved$/).first()).toBeVisible();

          await clickVisibleButtonContaining(page, "Continue: Professional achievements");
          await page
            .getByLabel("I have no professional achievements to declare")
            .evaluate((element: HTMLElement) => element.click());
          await clickVisibleButtonContaining(page, "Save");
          await expect(page.getByText(/^Saved$/).first()).toBeVisible();
        }

        await clickVisibleButtonContaining(page, "Continue: Referees");
        await expect(page.getByRole("heading", { name: "Referees", exact: true })).toBeVisible();
        await page.getByLabel("Title").fill("Dr");
        await page.getByLabel("Full name").fill("Tariro Dube");
        await page.getByLabel("Organisation").fill("University of Zimbabwe");
        await page.getByLabel("Position").fill("Dean");
        await page.getByLabel("Relationship to applicant").fill("Line manager");
        await page
          .getByLabel("Area of expertise")
          .fill("Academic leadership and postgraduate admissions");
        await page.getByLabel("Email").fill(fixture.firstRefereeEmail);
        await page.getByLabel("Mobile number").fill("+263772100003");
        await page.getByLabel("Work telephone").fill("+263 242 100003");
        await page.getByLabel("Postal address").fill("PO Box 12, Harare");
        const [nominationResponse] = await Promise.all([
          page.waitForResponse(
            (response) =>
              response.url().endsWith("/referees") &&
              response.request().method() === "POST" &&
              response.ok(),
          ),
          clickVisibleButtonContaining(page, "Save"),
        ]);
        expect((await nominationResponse.json()).referees).toEqual(
          expect.arrayContaining([
            expect.objectContaining({
              email: fixture.firstRefereeEmail,
              phoneNumber: "+263772100003",
              workPhoneNumber: "+263 242 100003",
              postalAddress: "PO Box 12, Harare",
            }),
          ]),
        );
        await expect(page.getByText("Tariro Dube")).toBeVisible();
        await expect(page.getByText("Invitation sent").first()).toBeVisible();

        await page.getByLabel("Title").fill("Prof");
        await page.getByLabel("Full name").fill("Rutendo Moyo");
        await page.getByLabel("Organisation").fill("Graduate School of Management");
        await page.getByLabel("Position").fill("Programme Director");
        await page.getByLabel("Relationship to applicant").fill("Academic supervisor");
        await page
          .getByLabel("Area of expertise")
          .fill("Business management and executive education");
        await page.getByLabel("Email").fill(fixture.secondRefereeEmail);
        await page.getByLabel("Mobile number").fill("+263772100004");
        await Promise.all([
          page.waitForResponse(
            (response) =>
              response.url().endsWith("/referees") &&
              response.request().method() === "POST" &&
              response.ok(),
          ),
          clickVisibleButtonContaining(page, "Save"),
        ]);
        await expect(page.getByText("Rutendo Moyo")).toBeVisible();

        if (routeScenario.referenceCount === 3) {
          await page.getByLabel("Title").fill("Ms");
          await page.getByLabel("Full name").fill("Nyasha Sibanda");
          await page.getByLabel("Organisation").fill("Zimbabwe Institute of Management");
          await page.getByLabel("Position").fill("Executive Director");
          await page.getByLabel("Relationship to applicant").fill("Professional mentor");
          await page
            .getByLabel("Area of expertise")
            .fill("Executive leadership and professional development");
          await page.getByLabel("Email").fill(fixture.thirdRefereeEmail);
          await page.getByLabel("Mobile number").fill("+263772100005");
          await Promise.all([
            page.waitForResponse(
              (response) =>
                response.url().endsWith("/referees") &&
                response.request().method() === "POST" &&
                response.ok(),
            ),
            clickVisibleButtonContaining(page, "Save"),
          ]);
          await expect(page.getByText("Nyasha Sibanda")).toBeVisible();
        }

        const refereeEmails = [fixture.firstRefereeEmail, fixture.secondRefereeEmail];
        const refereeRelationships = ["Line manager", "Academic supervisor"];
        if (routeScenario.referenceCount === 3) {
          refereeEmails.push(fixture.thirdRefereeEmail);
          refereeRelationships.push("Professional mentor");
        }
        const invitations = await Promise.all(
          refereeEmails.map((email) => waitForReferenceInvitation(email)),
        );
        for (const invitation of invitations) {
          expect(invitation.providerCode).toBeTruthy();
        }

        const refereeContexts = await Promise.all(invitations.map(() => browser.newContext()));
        try {
          await Promise.all(
            invitations.map(async (invitation, index) =>
              submitConfidentialReference(
                await refereeContexts[index]!.newPage(),
                invitation.responseUrl,
                refereeRelationships[index]!,
              ),
            ),
          );
        } finally {
          await Promise.all(refereeContexts.map((context) => context.close()));
        }

        await page.reload();
        await workspaceNavigator
          .getByRole("button", { name: /Referees/ })
          .evaluate((element: HTMLElement) => element.click());
        await expect(
          activeSection.locator(".rounded-lg").filter({ hasText: "Tariro Dube" }).first(),
        ).toContainText("Reference received");
        await expect(
          activeSection.locator(".rounded-lg").filter({ hasText: "Rutendo Moyo" }).first(),
        ).toContainText("Reference received");
        if (routeScenario.referenceCount === 3) {
          await expect(
            activeSection.locator(".rounded-lg").filter({ hasText: "Nyasha Sibanda" }).first(),
          ).toContainText("Reference received");
        }

        await clickVisibleButtonContaining(page, "Continue: Programme choices");
        await page
          .getByLabel("Programme choices")
          .evaluate((element: HTMLElement) => element.click());
        await page
          .getByRole("option", { name: new RegExp(fixture.programmeCode) })
          .click({ force: true });
        await page.keyboard.press("Escape");
        await clickVisibleButtonContaining(page, "Save");
        await expect(page.getByText(/^Saved$/).first()).toBeVisible();
        await expect(
          page
            .getByText(`${fixture.programmeCode} · ${routeScenario.programmeName}`, { exact: true })
            .last(),
        ).toBeVisible();

        await clickVisibleButtonContaining(page, "Continue: Review and declaration");
        await expect(
          page.getByRole("heading", {
            name: "Review and declaration",
            exact: true,
          }),
        ).toBeVisible();
        await expect(
          activeSection.getByText(fixture.applicationTypeName, { exact: true }),
        ).toBeVisible();
        await expect(
          activeSection.getByRole("heading", {
            name: "Employment history",
            exact: true,
          }),
        ).toBeVisible();
        if (routeScenario.requiresMbaDeclarations) {
          await expect(
            activeSection.getByRole("heading", {
              name: "Previous UZ study",
              exact: true,
            }),
          ).toBeVisible();
          await expect(
            activeSection.getByRole("heading", {
              name: "Professional achievements",
              exact: true,
            }),
          ).toBeVisible();
          await expect(
            activeSection.getByText("No previous UZ study declared.", {
              exact: true,
            }),
          ).toBeVisible();
          await expect(
            activeSection.getByText("No professional achievements declared.", {
              exact: true,
            }),
          ).toBeVisible();
        } else {
          await expect(
            activeSection.getByRole("heading", {
              name: "Previous UZ study",
              exact: true,
            }),
          ).toHaveCount(0);
          await expect(
            activeSection.getByRole("heading", {
              name: "Professional achievements",
              exact: true,
            }),
          ).toHaveCount(0);
        }
        await expect(
          activeSection.getByRole("heading", { name: "Referees", exact: true }),
        ).toBeVisible();
        await expect(
          activeSection.getByRole("heading", {
            name: `${fixture.programmeCode} · ${routeScenario.programmeName}`,
            exact: true,
          }),
        ).toBeVisible();

        await clickVisibleButtonContaining(page, "Accept declaration");
        await clickVisibleButtonContaining(page, "Accept declaration");
        await expect(page.getByText("Ready for submission")).toBeVisible();
        await clickVisibleButtonContaining(page, "Submit application");
        await clickVisibleButtonContaining(page, "Submit application");
        await expect(page.getByRole("heading", { name: "Application submitted" })).toBeVisible();
        await page
          .getByRole("button", { name: "OK" })
          .evaluate((element: HTMLElement) => element.click());
        await expect(page).toHaveURL(applicantPortalUrl + "/");
        await expect(page.getByRole("heading", { name: "Application submitted" })).toBeHidden();
        await page.waitForLoadState("networkidle");
        await expect(page.getByText(fixture.applicationTypeName, { exact: true })).toBeVisible();
        await expect(page.getByText("Before submission", { exact: true })).toHaveCount(0);
        await expect(page.getByText("Documents & fee", { exact: true })).toHaveClass(/font-medium/);
        await page.screenshot({
          path: testInfo.outputPath(
            `${routeScenario.route.toLowerCase()}-application-complete.png`,
          ),
          fullPage: true,
        });
        expect(failedResponses).toEqual([]);
        expect(consoleErrors).toEqual([]);
      } finally {
        await cleanupFixture(fixture);
      }
    });
  }
});
