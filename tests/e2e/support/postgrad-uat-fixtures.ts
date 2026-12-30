// Author: Tinashe K
// Shared fixtures for the POSTGRAD UAT specs (postgrad-*.spec.ts).
// Isolated, resettable data: every fixture owns unique codes and removes its own rows afterwards.
import {
  expect,
  request as playwrightRequest,
  type APIRequestContext,
  type Page,
} from "@playwright/test";
import { spawnSync } from "node:child_process";
import { randomUUID } from "node:crypto";
import { availableProgrammeCode } from "./fixture-programme-codes";

export const applicantPortalUrl = process.env.APPLICANT_PORTAL_URL ?? "http://localhost:3001";
export const gatewayUrl = process.env.GATEWAY_BASE_URL ?? "http://localhost:8080";
export const keycloakUrl = process.env.KEYCLOAK_URL ?? "http://localhost:8099";
export const keycloakRealm = process.env.KEYCLOAK_REALM ?? "emhare";
const postgresContainer = process.env.POSTGRES_CONTAINER ?? "emhare-postgres";
export const uatPassword = "Temporary-Postgrad-UAT-Password-42";

export function executeSql(database: string, sql: string, tuplesOnly = false) {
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

/** True when the Docker/Postgres/gateway stack the UAT specs need is reachable. */
export async function stackIsAvailable() {
  const docker = spawnSync("docker", ["ps", "-q", "--filter", `name=${postgresContainer}`], {
    encoding: "utf8",
  });
  if (docker.status !== 0 || !docker.stdout.trim()) return false;
  const context = await playwrightRequest.newContext();
  try {
    const deadline = Date.now() + 15_000;
    do {
      try {
        const response = await context.get(`${gatewayUrl}/actuator/health/readiness`, {
          timeout: 3_000,
        });
        if (response.ok() && (await response.json()).status === "UP") return true;
      } catch {
        // A busy or starting gateway may time out before the next readiness check.
      }
      await new Promise((resolve) => setTimeout(resolve, 500));
    } while (Date.now() < deadline);
    return false;
  } finally {
    await context.dispose();
  }
}

async function keycloakAdminContext() {
  const tokenContext = await playwrightRequest.newContext();
  const tokenResponse = await tokenContext.post(
    `${keycloakUrl}/realms/master/protocol/openid-connect/token`,
    {
      form: {
        client_id: "admin-cli",
        username: process.env.KEYCLOAK_ADMIN_USERNAME ?? "admin",
        password: process.env.KEYCLOAK_ADMIN_PASSWORD ?? "admin",
        grant_type: "password",
      },
    },
  );
  expect(tokenResponse.ok()).toBeTruthy();
  const token = (await tokenResponse.json()).access_token;
  await tokenContext.dispose();
  return playwrightRequest.newContext({
    extraHTTPHeaders: { Authorization: `Bearer ${token}` },
  });
}

export type UatIdentity = { keycloakId: string; username: string; coreId?: string };

/**
 * Creates real Keycloak users and a throw-away direct-grant client so API calls run as those users
 * through the gateway (same pattern as admissions-workflow-tasks.spec.ts, but nothing is mocked).
 */
export class UatIdentityKit {
  private readonly suffix = randomUUID();
  private readonly identities: UatIdentity[] = [];
  private admin!: APIRequestContext;
  private clientUuid = "";
  private operator: APIRequestContext | null = null;

  async open() {
    this.admin = await keycloakAdminContext();
    const client = await this.admin.post(`${keycloakUrl}/admin/realms/${keycloakRealm}/clients`, {
      data: {
        clientId: this.clientId,
        publicClient: true,
        directAccessGrantsEnabled: true,
        standardFlowEnabled: false,
        protocol: "openid-connect",
      },
    });
    expect(client.status()).toBe(201);
    this.clientUuid = client.headers().location!.split("/").at(-1)!;
    return this;
  }

  private get clientId() {
    return `postgrad-uat-${this.suffix}`;
  }

  async createUser(label: string, realmRole: string) {
    const username = `postgrad-uat-${label}-${this.suffix}@example.test`;
    const created = await this.admin.post(`${keycloakUrl}/admin/realms/${keycloakRealm}/users`, {
      data: {
        username,
        email: username,
        firstName: "Postgrad",
        lastName: label,
        enabled: true,
        emailVerified: true,
        credentials: [{ type: "password", value: uatPassword, temporary: false }],
      },
    });
    expect(created.status()).toBe(201);
    const identity: UatIdentity = {
      keycloakId: created.headers().location!.split("/").at(-1)!,
      username,
    };
    this.identities.push(identity);
    const role = await this.admin.get(
      `${keycloakUrl}/admin/realms/${keycloakRealm}/roles/${realmRole}`,
    );
    expect(role.ok(), `Keycloak realm role ${realmRole} must exist`).toBeTruthy();
    const mapped = await this.admin.post(
      `${keycloakUrl}/admin/realms/${keycloakRealm}/users/${identity.keycloakId}/role-mappings/realm`,
      { data: [await role.json()] },
    );
    expect(mapped.ok()).toBeTruthy();
    return identity;
  }

  /** Authenticated gateway client for an identity; also links the Core user on first use. */
  async apiFor(identity: UatIdentity) {
    const tokenResponse = await this.admin.post(
      `${keycloakUrl}/realms/${keycloakRealm}/protocol/openid-connect/token`,
      {
        form: {
          client_id: this.clientId,
          grant_type: "password",
          username: identity.username,
          password: uatPassword,
        },
      },
    );
    expect(tokenResponse.ok(), await tokenResponse.text()).toBeTruthy();
    const { access_token } = await tokenResponse.json();
    const context = await playwrightRequest.newContext({
      baseURL: gatewayUrl,
      extraHTTPHeaders: { Authorization: `Bearer ${access_token}` },
    });
    if (!identity.coreId) {
      const profile = await context.get("/api/core/me");
      expect(profile.ok(), `Core profile returned ${profile.status()}`).toBeTruthy();
      identity.coreId = (await profile.json()).user.id;
    }
    return context;
  }

  async systemAdministrator() {
    if (!this.operator) {
      const identity = await this.createUser("administrator", "system-admin");
      this.operator = await this.apiFor(identity);
    }
    return this.operator;
  }

  async close() {
    const operator = this.operator;
    for (const identity of [...this.identities].reverse()) {
      if (identity.coreId && operator && !identity.username.includes("-administrator-")) {
        await operator.delete(`/api/core/users/${identity.coreId}`).catch(() => undefined);
      }
    }
    for (const identity of this.identities) {
      await this.admin
        .delete(`${keycloakUrl}/admin/realms/${keycloakRealm}/users/${identity.keycloakId}`)
        .catch(() => undefined);
    }
    if (this.clientUuid)
      await this.admin
        .delete(`${keycloakUrl}/admin/realms/${keycloakRealm}/clients/${this.clientUuid}`)
        .catch(() => undefined);
    await operator?.dispose();
    await this.admin?.dispose();
  }
}

export type PostgradFixture = {
  codeSuffix: string;
  applicantUsername: string;
  academicUnitTypeRootId: string;
  academicUnitTypeLeafId: string;
  academicUnitRootId: string;
  academicUnitLeafId: string;
  academicYearId: string;
  intakeId: string;
  postgradLevelId: string;
  undergradLevelId: string;
  mastersTypeId: string;
  bachelorsTypeId: string;
  mastersProgrammeId: string;
  mastersProgrammeCode: string;
  mastersVersionId: string;
  secondMastersProgrammeId: string;
  secondMastersProgrammeCode: string;
  bachelorsProgrammeId: string;
  bachelorsProgrammeCode: string;
  moduleId: string;
  curriculumModuleId: string;
  applicationTypeId: string;
  applicationTypeCode: string;
  applicationTypeName: string;
  intakeName: string;
  feeCatalogueId: string;
  feeStructureId: string;
  feeRuleId: string;
  countryId: string;
  firstRefereeEmail: string;
  secondRefereeEmail: string;
  referenceThreshold: number;
};

/**
 * Builds an isolated POSTGRAD-style route: two Masters programmes on offer (mapped), one Bachelor
 * programme that is deliberately NOT mapped, an OPEN intake, a USD 25.00 active application fee and
 * the full section set including PAYMENT (the pre-existing programme-choice fixture omits PAYMENT).
 *
 * NOTE: the route code is unique (POSTGRAD-UAT-xxxx). ApplicationRouteConfigurationService derives its
 * reference threshold from the literal codes POSTGRAD/MBA/EDUCATION, so these rows are written directly
 * and do NOT exercise FR-ADM-014 activation; see postgrad-route-activation.spec.ts.
 */
export function createPostgradFixture(
  applicantUsername: string,
  referenceThreshold = 2,
): PostgradFixture {
  const runId = randomUUID();
  const codeSuffix = runId.replaceAll("-", "").slice(0, 8).toUpperCase();
  const first = (sql: string, database: string) => executeSql(database, sql, true).trim();
  const fixture: PostgradFixture = {
    codeSuffix,
    applicantUsername,
    academicUnitTypeRootId: first(
      "SELECT id FROM academic_unit_types WHERE code = 'FACULTY' AND deleted_at IS NULL;",
      "emhare_academic_setup",
    ),
    academicUnitTypeLeafId: first(
      "SELECT id FROM academic_unit_types WHERE code = 'DEPARTMENT' AND deleted_at IS NULL;",
      "emhare_academic_setup",
    ),
    academicUnitRootId: randomUUID(),
    academicUnitLeafId: randomUUID(),
    academicYearId: first(
      "SELECT id FROM academic_years WHERE status = 'OPEN' AND CURRENT_DATE BETWEEN start_date AND end_date AND deleted_at IS NULL ORDER BY start_date DESC LIMIT 1;",
      "emhare_academic_setup",
    ),
    intakeId: randomUUID(),
    postgradLevelId: randomUUID(),
    undergradLevelId: randomUUID(),
    mastersTypeId: randomUUID(),
    bachelorsTypeId: randomUUID(),
    mastersProgrammeId: randomUUID(),
    mastersProgrammeCode: "",
    mastersVersionId: randomUUID(),
    secondMastersProgrammeId: randomUUID(),
    secondMastersProgrammeCode: "",
    bachelorsProgrammeId: randomUUID(),
    bachelorsProgrammeCode: "",
    moduleId: randomUUID(),
    curriculumModuleId: randomUUID(),
    applicationTypeId: randomUUID(),
    applicationTypeCode: `POSTGRAD-UAT-${codeSuffix}`,
    applicationTypeName: `Postgraduate UAT ${codeSuffix}`,
    intakeName: `Postgrad UAT Intake ${codeSuffix}`,
    feeCatalogueId: randomUUID(),
    feeStructureId: randomUUID(),
    feeRuleId: randomUUID(),
    countryId: first(
      "SELECT id FROM countries WHERE iso2_code = 'ZW' AND deleted_at IS NULL;",
      "emhare_core_identity",
    ),
    firstRefereeEmail: `pg-referee-one-${codeSuffix.toLowerCase()}@example.test`,
    secondRefereeEmail: `pg-referee-two-${codeSuffix.toLowerCase()}@example.test`,
    referenceThreshold,
  };
  if (
    !fixture.academicUnitTypeRootId ||
    !fixture.academicUnitTypeLeafId ||
    !fixture.academicYearId ||
    !fixture.countryId
  ) {
    throw new Error(
      "Canonical FACULTY/DEPARTMENT types, an OPEN academic year and the ZW country row are required.",
    );
  }
  const sortOrder = Number.parseInt(codeSuffix.slice(0, 7), 16);
  const f = fixture;
  const programmeCodes = executeSql(
    "emhare_academic_setup",
    `
BEGIN;
INSERT INTO academic_units (id, academic_unit_type_id, parent_id, code, name, status, created_at, updated_at, version) VALUES
('${f.academicUnitRootId}', '${f.academicUnitTypeRootId}', null, 'PGF_${codeSuffix}', 'Faculty of Science', 'ACTIVE', now(), now(), 0),
('${f.academicUnitLeafId}', '${f.academicUnitTypeLeafId}', '${f.academicUnitRootId}', 'PGD_${codeSuffix}', 'Department of Computing', 'ACTIVE', now(), now(), 0);
INSERT INTO intakes (id, academic_year_id, code, name, starts_on, ends_on, status, maximum_programme_choices, created_at, updated_at, version)
VALUES ('${f.intakeId}', '${f.academicYearId}', 'PGI_${codeSuffix}', '${f.intakeName}', CURRENT_DATE - 1, CURRENT_DATE + 30, 'DRAFT', 3, now(), now(), 0);
INSERT INTO programme_levels (id, code, name, sort_order, status, created_at, updated_at, version) VALUES
('${f.postgradLevelId}', 'PGL_${codeSuffix}', 'Postgraduate', ${sortOrder}, 'ACTIVE', now(), now(), 0),
('${f.undergradLevelId}', 'UGL_${codeSuffix}', 'Undergraduate', ${sortOrder + 1}, 'ACTIVE', now(), now(), 0);
INSERT INTO programme_types (id, code, name, status, created_at, updated_at, version) VALUES
('${f.mastersTypeId}', 'MAS_${codeSuffix}', 'Masters Degree', 'ACTIVE', now(), now(), 0),
('${f.bachelorsTypeId}', 'BAC_${codeSuffix}', 'Bachelor Degree', 'ACTIVE', now(), now(), 0);
INSERT INTO intake_programme_level_targets (id, intake_id, programme_level_id, created_at, updated_at, version) VALUES
(gen_random_uuid(), '${f.intakeId}', '${f.postgradLevelId}', now(), now(), 0),
(gen_random_uuid(), '${f.intakeId}', '${f.undergradLevelId}', now(), now(), 0);
UPDATE intakes SET status = 'OPEN', updated_at = now(), version = 1 WHERE id = '${f.intakeId}';
INSERT INTO modules (id, owning_academic_unit_id, code, name, description, credit_value, academic_level, status, created_at, updated_at, version)
VALUES ('${f.moduleId}', '${f.academicUnitLeafId}', 'PGM_${codeSuffix}', 'Research Methods', 'Postgrad UAT Module.', 12.00, 1, 'ACTIVE', now(), now(), 0);
LOCK TABLE programmes IN SHARE ROW EXCLUSIVE MODE;
INSERT INTO programmes (id, owning_academic_unit_id, programme_type_id, programme_level_id, code, name, award_name, minimum_duration_periods, maximum_duration_periods, status, created_at, updated_at, version) VALUES
('${f.mastersProgrammeId}', '${f.academicUnitLeafId}', '${f.mastersTypeId}', '${f.postgradLevelId}', ${availableProgrammeCode("PG", codeSuffix)}, 'Master of Data Science', 'Master of Data Science', 4, 6, 'ACTIVE', now(), now(), 0),
('${f.secondMastersProgrammeId}', '${f.academicUnitLeafId}', '${f.mastersTypeId}', '${f.postgradLevelId}', ${availableProgrammeCode("PH", codeSuffix)}, 'Master of Applied Statistics', 'Master of Applied Statistics', 4, 6, 'ACTIVE', now(), now(), 0),
('${f.bachelorsProgrammeId}', '${f.academicUnitLeafId}', '${f.bachelorsTypeId}', '${f.undergradLevelId}', ${availableProgrammeCode("UG", codeSuffix)}, 'Bachelor of Science Honours', 'Bachelor of Science Honours Degree', 8, 12, 'ACTIVE', now(), now(), 0);
INSERT INTO programme_versions (id, programme_id, version_code, effective_from, status, created_at, updated_at, version)
VALUES ('${f.mastersVersionId}', '${f.mastersProgrammeId}', '${6000 + (sortOrder % 3000)}.1', CURRENT_DATE - 1, 'DRAFT', now(), now(), 0);
INSERT INTO curriculum_modules (id, programme_version_id, module_id, period_number, module_type, credit_value, minimum_mark_required, sort_order, created_at, updated_at, version)
VALUES ('${f.curriculumModuleId}', '${f.mastersVersionId}', '${f.moduleId}', 1, 'COMPULSORY', 12.00, 50.00, 1, now(), now(), 0);
UPDATE programme_versions SET status = 'APPROVED', approved_by_user_id = gen_random_uuid(), approved_at = now(), version = 1 WHERE id = '${f.mastersVersionId}';
SELECT json_build_object(
  'mastersProgrammeCode', (SELECT code FROM programmes WHERE id = '${f.mastersProgrammeId}'),
  'secondMastersProgrammeCode', (SELECT code FROM programmes WHERE id = '${f.secondMastersProgrammeId}'),
  'bachelorsProgrammeCode', (SELECT code FROM programmes WHERE id = '${f.bachelorsProgrammeId}')
);
COMMIT;
`,
    true,
  );
  Object.assign(f, JSON.parse(programmeCodes));
  executeSql(
    "emhare_finance",
    `
BEGIN;
INSERT INTO finance_fee_catalogues (id, code, name, description, charge_type, receivable_account_code, revenue_account_code, base_currency_code, status, prepared_by_user_id, activated_by_user_id, activated_at, activation_reason, created_at, updated_at, version)
VALUES ('${f.feeCatalogueId}', 'PGAPP-${codeSuffix}', 'Postgrad application fee ${codeSuffix}', 'Postgrad UAT application fee.', 'APPLICATION', 'AR-APPLICATION', 'REV-APPLICATION', 'USD', 'ACTIVE', gen_random_uuid(), gen_random_uuid(), now(), 'Independent Finance activation for UAT fixture.', now(), now(), 0);
INSERT INTO finance_fee_structures (id, code, name, description, fee_context, scope_type, scope_reference_id, scope_reference_code, scope_reference_name, programme_level_id, programme_level_code, programme_level_name, transaction_currency_code, effective_from, status, prepared_by_user_id, activated_by_user_id, activated_at, activation_reason, created_at, updated_at, version)
VALUES ('${f.feeStructureId}', 'PGAPP-STRUCT-${codeSuffix}', 'Postgrad application fee structure ${codeSuffix}', 'Postgrad UAT fee structure.', 'APPLICATION', 'PROGRAMME_LEVEL', '${f.postgradLevelId}', 'PGL_${codeSuffix}', 'Postgraduate', '${f.postgradLevelId}', 'PGL_${codeSuffix}', 'Postgraduate', 'USD', now() - interval '1 day', 'ACTIVE', gen_random_uuid(), gen_random_uuid(), now(), 'Independent Finance activation for UAT fixture.', now(), now(), 0);
INSERT INTO finance_fee_rules (id, fee_catalogue_id, fee_structure_id, structure_line_number, structure_line_description, rule_version, transaction_currency_code, transaction_amount, base_currency_code, base_amount, rating_status, effective_from, status, prepared_by_user_id, created_at, updated_at, version)
VALUES ('${f.feeRuleId}', '${f.feeCatalogueId}', '${f.feeStructureId}', 1, 'Application processing fee', 1, 'USD', 25.00, 'USD', 25.00, 'RATED', now() - interval '1 day', 'DRAFT', gen_random_uuid(), now(), now(), 0);
INSERT INTO finance_fee_rule_scopes (id, fee_rule_id, scope_dimension, reference_id, reference_code, reference_name, created_at, updated_at, version)
VALUES (gen_random_uuid(), '${f.feeRuleId}', 'PROGRAMME_LEVEL', '${f.postgradLevelId}', 'PGL_${codeSuffix}', 'Postgraduate', now(), now(), 0);
UPDATE finance_fee_rules SET status = 'APPROVED', approved_by_user_id = gen_random_uuid(), approved_at = now(), approval_reason = 'Independent Finance approval for UAT fixture.', version = 1 WHERE id = '${f.feeRuleId}';
COMMIT;
`,
  );
  const sections: Array<[string, string, boolean, boolean, number, number]> = [
    ["PERSONAL_DETAILS", "Applicant details", true, false, 0, 10],
    ["NEXT_OF_KIN", "Next of kin", true, true, 1, 20],
    ["QUALIFICATIONS", "Qualifications", true, true, 1, 30],
    ["EMPLOYMENT_HISTORY", "Employment history", true, true, 1, 40],
    ["REFEREES", "Referees", true, true, referenceThreshold, 50],
    ["PROGRAMME_CHOICES", "Programme choices", true, true, 1, 60],
    ["DOCUMENTS", "Supporting documents", true, true, 0, 70],
    ["PAYMENT", "Application fee", true, false, 0, 80],
    ["REVIEW_DECLARATION", "Review and declaration", true, false, 0, 90],
  ];
  executeSql(
    "emhare_admissions",
    `
INSERT INTO application_types (id, code, name, requires_employment_history, requires_referees, is_active, finance_fee_structure_id, finance_fee_structure_code, finance_fee_structure_name, fee_policy_status, fee_policy_decided_by_user_id, fee_policy_decided_at, created_at, updated_at, version)
VALUES ('${f.applicationTypeId}', '${f.applicationTypeCode}', '${f.applicationTypeName}', true, true, true, '${f.feeStructureId}', 'PGAPP-STRUCT-${codeSuffix}', 'Postgrad application fee structure ${codeSuffix}', 'FEE_STRUCTURE', gen_random_uuid(), now(), now(), now(), 0);
INSERT INTO application_type_programme_mappings (id, application_type_id, programme_id, programme_code, programme_name, is_active, created_at, updated_at, version) VALUES
(gen_random_uuid(), '${f.applicationTypeId}', '${f.mastersProgrammeId}', '${f.mastersProgrammeCode}', 'Master of Data Science', true, now(), now(), 0),
(gen_random_uuid(), '${f.applicationTypeId}', '${f.secondMastersProgrammeId}', '${f.secondMastersProgrammeCode}', 'Master of Applied Statistics', true, now(), now(), 0);
INSERT INTO application_type_sections (id, application_type_id, section_code, section_name, is_required, is_repeatable, minimum_records, sort_order, is_active, created_at, updated_at, version) VALUES
${sections
  .map(
    ([code, name, required, repeatable, minimum, order]) =>
      `(gen_random_uuid(), '${f.applicationTypeId}', '${code}', '${name}', ${required}, ${repeatable}, ${minimum}, ${order}, true, now(), now(), 0)`,
  )
  .join(",\n")};
INSERT INTO application_type_document_requirements (id, application_type_id, requirement_code, requirement_name, is_required, capture_section_code, sort_order, is_active, created_at, updated_at, version) VALUES
(gen_random_uuid(), '${f.applicationTypeId}', 'NATIONAL_ID', 'National ID', true, 'PERSONAL_DETAILS', 10, true, now(), now(), 0),
(gen_random_uuid(), '${f.applicationTypeId}', 'BIRTH_CERTIFICATE', 'Birth Certificate', true, 'PERSONAL_DETAILS', 20, true, now(), now(), 0);
`,
  );
  return fixture;
}

const applicationScope = (userId: string) =>
  `(SELECT id FROM applications WHERE applicant_id IN (SELECT id FROM applicants WHERE user_id = '${userId}'))`;

export async function cleanupPostgradFixture(fixture: PostgradFixture | null) {
  if (!fixture) return;
  const coreUserId = executeSql(
    "emhare_core_identity",
    `SELECT id FROM users WHERE email = '${fixture.applicantUsername}';`,
    true,
  ).trim();
  if (coreUserId) {
    const apps = applicationScope(coreUserId);
    const applicants = `(SELECT id FROM applicants WHERE user_id = '${coreUserId}')`;
    const sittings = `(SELECT id FROM applicant_qualification_sittings WHERE application_id IN ${apps})`;
    const choices = `(SELECT id FROM application_programme_choices WHERE application_id IN ${apps})`;
    const byApplication = [
      "applicant_referee_invitations",
      "application_referee_nominations",
      "application_payment_references",
      "application_documents",
      "application_document_requirement_snapshots",
      "application_programme_option_snapshots",
      "application_accommodation_requests",
      "application_exam_arrangements",
      "application_evaluations",
      "application_sections",
      "application_status_events",
      "application_prior_uz_declarations",
      "application_professional_achievements",
      "applicant_qualification_sittings",
    ];
    const statements = [
      `DELETE FROM applicant_qualification_results_aud WHERE qualification_sitting_id IN ${sittings};`,
      `DELETE FROM applicant_qualification_results WHERE qualification_sitting_id IN ${sittings};`,
      `DELETE FROM application_programme_entry_option_selections_aud WHERE programme_choice_id IN ${choices};`,
      `DELETE FROM application_programme_entry_option_selections WHERE programme_choice_id IN ${choices};`,
      ...byApplication.flatMap((table) => [
        `DELETE FROM ${table}_aud WHERE application_id IN ${apps};`,
        `DELETE FROM ${table} WHERE application_id IN ${apps};`,
      ]),
      ...["applicant_next_of_kin", "applicant_employment_histories", "applicant_referees"].flatMap(
        (table) => [
          `DELETE FROM ${table}_aud WHERE applicant_id IN ${applicants};`,
          `DELETE FROM ${table} WHERE applicant_id IN ${applicants};`,
        ],
      ),
      `DELETE FROM application_programme_choices_aud WHERE application_id IN ${apps};`,
      `DELETE FROM application_programme_choices WHERE application_id IN ${apps};`,
      `DELETE FROM applications_aud WHERE id IN ${apps};`,
      `DELETE FROM applications WHERE applicant_id IN ${applicants};`,
      `DELETE FROM applicants_aud WHERE user_id = '${coreUserId}';`,
      `DELETE FROM applicants WHERE user_id = '${coreUserId}';`,
    ];
    executeSql("emhare_admissions", statements.join("\n"));
    executeSql(
      "emhare_core_identity",
      `
DELETE FROM user_role_assignments_aud WHERE user_id = '${coreUserId}'; DELETE FROM user_role_assignments WHERE user_id = '${coreUserId}';
DELETE FROM login_events_aud WHERE user_id = '${coreUserId}'; DELETE FROM login_events WHERE user_id = '${coreUserId}';
DELETE FROM users_aud WHERE id = '${coreUserId}'; DELETE FROM users WHERE id = '${coreUserId}';
`,
    );
  }
  const type = fixture.applicationTypeId;
  executeSql(
    "emhare_admissions",
    `
DELETE FROM application_type_sections_aud WHERE application_type_id = '${type}';
DELETE FROM application_type_sections WHERE application_type_id = '${type}';
DELETE FROM application_type_programme_mappings_aud WHERE application_type_id = '${type}';
DELETE FROM application_type_programme_mappings WHERE application_type_id = '${type}';
DELETE FROM application_type_document_requirements_aud WHERE application_type_id = '${type}';
DELETE FROM application_type_document_requirements WHERE application_type_id = '${type}';
DELETE FROM application_fees_aud WHERE application_type_id = '${type}';
DELETE FROM application_fees WHERE application_type_id = '${type}';
DELETE FROM admission_cycles_aud WHERE id IN (SELECT id FROM admission_cycles WHERE intake_id = '${fixture.intakeId}');
DELETE FROM admission_cycles WHERE intake_id = '${fixture.intakeId}';
DELETE FROM application_types WHERE id = '${type}';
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
DELETE FROM curriculum_modules WHERE id = '${fixture.curriculumModuleId}'; DELETE FROM programme_versions WHERE id = '${fixture.mastersVersionId}';
DELETE FROM programmes WHERE id IN ('${fixture.mastersProgrammeId}', '${fixture.secondMastersProgrammeId}', '${fixture.bachelorsProgrammeId}');
DELETE FROM modules WHERE id = '${fixture.moduleId}';
DELETE FROM intake_programme_targets WHERE intake_id = '${fixture.intakeId}';
DELETE FROM intake_programme_level_targets WHERE intake_id = '${fixture.intakeId}';
DELETE FROM programme_types WHERE id IN ('${fixture.mastersTypeId}', '${fixture.bachelorsTypeId}');
DELETE FROM programme_levels WHERE id IN ('${fixture.postgradLevelId}', '${fixture.undergradLevelId}');
DELETE FROM intakes WHERE id = '${fixture.intakeId}';
DELETE FROM academic_units WHERE id = '${fixture.academicUnitLeafId}'; DELETE FROM academic_units WHERE id = '${fixture.academicUnitRootId}'; COMMIT;
`,
  );
}

/** Creates a DRAFT application through the real API (same call the portal makes). */
export async function createDraftApplication(api: APIRequestContext, fixture: PostgradFixture) {
  const response = await api.post("/api/admissions/applications", {
    data: {
      applicantCategoryCode: "LOCAL",
      intakeId: fixture.intakeId,
      applicationTypeId: fixture.applicationTypeId,
      programmeIds: [],
    },
  });
  expect(response.status(), await response.text()).toBe(201);
  return (await response.json()) as { id: string; applicationNumber: string };
}

export async function readWorkspace(api: APIRequestContext, applicationId: string, staff = false) {
  const response = await api.get(
    `/api/admissions/applications/${applicationId}/workspace${staff ? "/staff" : ""}`,
  );
  expect(response.ok(), await response.text()).toBeTruthy();
  return (await response.json()) as Record<string, any>;
}

export async function nominateReferee(
  api: APIRequestContext,
  applicationId: string,
  email: string,
  name: string,
  phoneNumber: string,
) {
  const response = await api.post(`/api/admissions/applications/${applicationId}/referees`, {
    data: {
      fullName: name,
      title: "Dr",
      organisation: "University of Zimbabwe",
      positionTitle: "Dean",
      expertise: "Postgraduate supervision",
      relationshipToApplicant: "Line manager",
      email,
      phoneNumber,
      expectedVersion: 0,
    },
  });
  expect(response.ok(), await response.text()).toBeTruthy();
  return (await response.json()) as Record<string, any>;
}

/** Reads the delivered invitation e-mail (Notifications DB) and returns the token and response URL. */
export async function waitForReferenceInvitation(email: string) {
  const deadline = Date.now() + 30_000;
  while (Date.now() < deadline) {
    const serialized = executeSql(
      "emhare_notifications",
      `SELECT json_build_object('status', status, 'body', body)::text FROM notification_requests WHERE recipient_address = '${email}' AND template_code = 'REFEREE_REFERENCE_REQUEST_EMAIL' ORDER BY created_at DESC LIMIT 1;`,
      true,
    ).trim();
    if (serialized) {
      const notification = JSON.parse(serialized) as { status: string; body: string };
      if (notification.status === "SENT") {
        const responseUrl = notification.body.match(
          /https?:\/\/[^\s<]+\/references\/([A-Za-z0-9_-]+)/,
        );
        if (!responseUrl) throw new Error(`Reference response URL was not rendered for ${email}.`);
        return { responseUrl: responseUrl[0], token: responseUrl[1]! };
      }
    }
    await new Promise((resolve) => setTimeout(resolve, 500));
  }
  throw new Error(`Reference invitation was not delivered to ${email} within 30 seconds.`);
}

export const confidentialReferenceBody = {
  relationshipToApplicant: "Line manager",
  yearsKnown: 5,
  recommendation: "STRONGLY_RECOMMEND",
  comments:
    "CONFIDENTIAL-MARKER The applicant shows sound judgement and strong academic readiness.",
  declarationAccepted: true,
};

export function submitReferenceViaApi(
  anonymous: APIRequestContext,
  token: string,
  body = confidentialReferenceBody,
) {
  return anonymous.post(`${gatewayUrl}/api/admissions/referee-references/${token}`, { data: body });
}

export async function loginThroughKeycloak(page: Page, username: string) {
  await page.getByRole("button", { name: "Continue Application" }).click();
  await page.locator("#username").fill(username);
  await page.locator("#password").fill(uatPassword);
  await page.locator("#kc-login").click();
  await page.waitForURL(`${applicantPortalUrl}/**`, { timeout: 30_000 });
  await page.waitForLoadState("networkidle");
}
