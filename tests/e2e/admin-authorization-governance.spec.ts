// Author: Tinashe K
// Real Core, Admissions, Keycloak, maker-checker, application-policy, and projection journey.
import {
  expect,
  request,
  test,
  type APIRequestContext,
  type Browser,
  type BrowserContextOptions,
} from "@playwright/test";
import { randomUUID } from "node:crypto";

const keycloakUrl = process.env.KEYCLOAK_URL ?? "http://localhost:8099";
const gatewayUrl = process.env.GATEWAY_BASE_URL ?? "http://localhost:8080";
const adminPortalUrl = process.env.ADMIN_PORTAL_URL ?? "http://localhost:3100";
const realm = process.env.KEYCLOAK_REALM ?? "emhare";
const password = "Governed-Access-Test-42!";
const runId = randomUUID();
const runToken = runId.replaceAll("-", "").slice(0, 12);
const users: Array<{ keycloakId: string; username: string; coreId?: string }> = [];
let keycloakAdmin: APIRequestContext;
let directGrantClientUuid = "";
const directGrantClientId = `authorization-e2e-${runId}`;

async function keycloakAdministrationContext() {
  const tokenContext = await request.newContext();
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
  const { access_token } = await tokenResponse.json();
  await tokenContext.dispose();
  return request.newContext({
    extraHTTPHeaders: { Authorization: `Bearer ${access_token}` },
  });
}

async function createUser(label: string, systemAdministrator: boolean) {
  const username = `authorization-${label}-${runToken}@example.test`;
  const response = await keycloakAdmin.post(`${keycloakUrl}/admin/realms/${realm}/users`, {
    data: {
      username,
      email: username,
      firstName: "Authorization",
      lastName: label,
      enabled: true,
      emailVerified: true,
      credentials: [{ type: "password", value: password, temporary: false }],
    },
  });
  expect(response.status(), await response.text()).toBe(201);
  const user = {
    keycloakId: response.headers().location!.split("/").at(-1)!,
    username,
    coreId: undefined as string | undefined,
  };
  users.push(user);
  if (systemAdministrator) {
    const role = await keycloakAdmin.get(`${keycloakUrl}/admin/realms/${realm}/roles/system-admin`);
    expect(role.ok()).toBeTruthy();
    const mapping = await keycloakAdmin.post(
      `${keycloakUrl}/admin/realms/${realm}/users/${user.keycloakId}/role-mappings/realm`,
      { data: [await role.json()] },
    );
    expect(mapping.ok()).toBeTruthy();
  }
  return user;
}

async function login(
  browser: Browser,
  user: { username: string; coreId?: string },
  device: BrowserContextOptions,
) {
  const context = await browser.newContext(device);
  const page = await context.newPage();
  await page.goto(`${adminPortalUrl}/operations/authorization`);
  await page.getByLabel(/email|username/i).fill(user.username);
  await page.getByRole("textbox", { name: "Password" }).fill(password);
  await page.getByRole("button", { name: /sign in|log in/i }).click();
  await expect(page).toHaveURL(/\/operations\/(authorization)?$/, { timeout: 20_000 });
  const accessToken = await page.evaluate(() => {
    for (let index = 0; index < localStorage.length; index += 1) {
      const key = localStorage.key(index);
      if (!key?.startsWith("oidc.user:")) continue;
      const stored = localStorage.getItem(key);
      if (!stored) continue;
      const token = (JSON.parse(stored) as { access_token?: string }).access_token;
      if (token) return token;
    }
    return null;
  });
  expect(accessToken).toBeTruthy();
  const api = await request.newContext({
    baseURL: gatewayUrl,
    extraHTTPHeaders: { Authorization: `Bearer ${accessToken}` },
  });
  const profile = await api.get("/api/core/me");
  expect(profile.ok(), await profile.text()).toBeTruthy();
  user.coreId = (await profile.json()).user.id;
  return { context, page, api };
}

async function passwordGrantApi(user: { username: string; coreId?: string }) {
  const tokenContext = await request.newContext();
  const tokenResponse = await tokenContext.post(
    `${keycloakUrl}/realms/${realm}/protocol/openid-connect/token`,
    {
      form: {
        client_id: directGrantClientId,
        username: user.username,
        password,
        grant_type: "password",
      },
    },
  );
  expect(tokenResponse.ok(), await tokenResponse.text()).toBeTruthy();
  const { access_token } = await tokenResponse.json();
  await tokenContext.dispose();
  return request.newContext({
    baseURL: gatewayUrl,
    extraHTTPHeaders: { Authorization: `Bearer ${access_token}` },
  });
}

async function waitForProjection(api: APIRequestContext, aggregateId: string) {
  await expect
    .poll(
      async () => {
        const response = await api.get(`/api/core/registers/keycloakSync?search=${aggregateId}`);
        expect(response.ok(), await response.text()).toBeTruthy();
        const events = (await response.json()).items as Array<{
          aggregateId: string;
          status: string;
        }>;
        return events.find((event) => event.aggregateId === aggregateId)?.status;
      },
      { timeout: 20_000, intervals: [250, 500, 1_000] },
    )
    .toBe("SYNCED");
}

test.beforeAll(async () => {
  keycloakAdmin = await keycloakAdministrationContext();
  const client = await keycloakAdmin.post(`${keycloakUrl}/admin/realms/${realm}/clients`, {
    data: {
      clientId: directGrantClientId,
      publicClient: true,
      directAccessGrantsEnabled: true,
      standardFlowEnabled: false,
      protocol: "openid-connect",
    },
  });
  expect(client.status()).toBe(201);
  directGrantClientUuid = client.headers().location!.split("/").at(-1)!;
  await createUser("maker", true);
  await createUser("checker", true);
  await createUser("faculty-officer", false);
});

test.afterAll(async () => {
  for (const user of [...users].reverse()) {
    await keycloakAdmin?.delete(`${keycloakUrl}/admin/realms/${realm}/users/${user.keycloakId}`);
  }
  if (directGrantClientUuid) {
    await keycloakAdmin?.delete(
      `${keycloakUrl}/admin/realms/${realm}/clients/${directGrantClientUuid}`,
    );
  }
  await keycloakAdmin?.dispose();
});

test("a Sysadmin can approve and reject their own role submissions in the approval queue", async ({
  browser,
  viewport,
  isMobile,
  hasTouch,
  userAgent,
  deviceScaleFactor,
}) => {
  const device = { viewport, isMobile, hasTouch, userAgent, deviceScaleFactor };
  test.setTimeout(120_000);
  const maker = await login(browser, users[0]!, device);
  try {
    for (const approved of [true, false]) {
      const roleCode = `SELF_TEST_${approved ? "APPROVE" : "REJECT"}_${runToken.toUpperCase()}`;
      const create = await maker.api.post("/api/core/authorization/roles", {
        data: {
          code: roleCode,
          name: roleCode,
          description: "Workflow acceptance test",
          systemManaged: false,
          changeSummary: "Read the institution profile",
          scopeSlots: [{ slotKey: "institution", scopeType: "INSTITUTION", required: true }],
          grants: [{ capabilityCode: "CORE_INSTITUTION_READ", scopeSlotKey: "institution" }],
        },
      });
      expect(create.status(), await create.text()).toBe(201);
      const role = await create.json();
      const submission = await maker.api.post(
        `/api/core/authorization/role-versions/${role.versions[0].id}/submit`,
      );
      expect(submission.ok(), await submission.text()).toBeTruthy();
      const pending = await submission.json();
      await maker.page.reload();
      await maker.page.getByRole("tab", { name: /Approvals/ }).click();
      await maker.page.getByLabel("Search register").fill(pending.targetId);
      await maker.page.getByRole("button", { name: "Apply", exact: true }).click();
      const row = maker.page.locator("article").filter({ hasText: roleCode });
      const verb = approved ? "Approve" : "Reject";
      await row.getByRole("button", { name: verb, exact: true }).click();
      await expect(maker.page.getByText(/recorded as a Sysadmin override/)).toBeVisible();
      const decided = maker.page.waitForResponse(
        (response) =>
          response.url().endsWith(`/approvals/${pending.id}/decision`) &&
          response.request().method() === "POST",
      );
      await maker.page.getByRole("button", { name: verb + " change", exact: true }).click();
      const response = await decided;
      expect(response.ok(), await response.text()).toBeTruthy();
      expect(await response.json()).toMatchObject({
        status: approved ? "APPROVED" : "REJECTED",
        requestedByUserId: pending.requestedByUserId,
        decidedByUserId: pending.requestedByUserId,
        decisionComment: "Sysadmin decision on own authorization request.",
      });
      await maker.page.getByRole("button", { name: "OK", exact: true }).click();
      await expect(row).toHaveCount(0);
    }
  } finally {
    await maker.api.dispose();
    await maker.context.close();
  }
});

test("publishes, assigns, enforces, and projects a mixed-scope role", async ({
  browser,
  viewport,
  isMobile,
  hasTouch,
  userAgent,
  deviceScaleFactor,
}) => {
  const device = { viewport, isMobile, hasTouch, userAgent, deviceScaleFactor };
  test.setTimeout(120_000);
  const makerUser = users[0]!;
  const checkerUser = users[1]!;
  const facultyUser = users[2]!;
  const maker = await login(browser, makerUser, device);
  const checker = await login(browser, checkerUser, device);

  const facultyApi = await passwordGrantApi(facultyUser);
  const facultyProfile = await facultyApi.get("/api/core/me");
  expect(facultyProfile.ok(), await facultyProfile.text()).toBeTruthy();
  facultyUser.coreId = (await facultyProfile.json()).user.id;

  const overviewResponse = await maker.api.get(
    "/api/academic/lookups/academicUnits?status=ACTIVE&size=1",
  );
  expect(overviewResponse.ok(), await overviewResponse.text()).toBeTruthy();
  const overview = await overviewResponse.json();
  const academicUnit = overview.items.find(
    (unit: { id: string; status: string }) => unit.status === "ACTIVE",
  );
  expect(academicUnit).toBeTruthy();

  // ADR-0023: every service publishes its permissions; Core collects them.
  const collectResponse = await maker.api.post(
    "/api/core/authorization/capability-manifests/collect",
  );
  expect(collectResponse.ok(), await collectResponse.text()).toBeTruthy();

  const roleCode = `FACULTY_ADMISSIONS_${runId.replaceAll("-", "_").toUpperCase()}`;
  const createRole = await maker.api.post("/api/core/authorization/roles", {
    data: {
      code: roleCode,
      name: `Faculty admissions ${runId.slice(0, 8)}`,
      description:
        "Admissions review, academic registration rules, Finance clearance, Student Records, and scoped recommendation authority.",
      changeSummary: "E2E governed mixed-scope role",
      scopeSlots: [
        {
          slotKey: "institution",
          scopeType: "INSTITUTION",
          required: true,
          description: "Institution admissions review",
        },
        {
          slotKey: "faculty",
          scopeType: "ACADEMIC_UNIT",
          required: true,
          description: "Bound faculty recommendation",
        },
      ],
      grants: [
        {
          capabilityCode: "ADMISSIONS_APPLICATION_REVIEW",
          scopeSlotKey: "institution",
        },
        {
          capabilityCode: "ADMISSIONS_ACADEMIC_UNIT_RECOMMEND",
          scopeSlotKey: "faculty",
        },
        {
          capabilityCode: "STUDENT_RECORDS_PROFILE_READ",
          scopeSlotKey: "institution",
        },
        {
          capabilityCode: "ACADEMIC_REGISTRATION_RULE_READ",
          scopeSlotKey: "institution",
        },
        {
          capabilityCode: "FINANCE_CLEARANCE_POLICY_READ",
          scopeSlotKey: "institution",
        },
      ],
    },
  });
  expect(createRole.status(), await createRole.text()).toBe(201);
  const role = await createRole.json();
  const version = role.versions[0];

  const submit = await maker.api.post(`/api/core/authorization/role-versions/${version.id}/submit`);
  expect(submit.ok(), await submit.text()).toBeTruthy();
  const publicationApproval = await submit.json();
  const approvePublication = await checker.api.post(
    `/api/core/authorization/approvals/${publicationApproval.id}/decision`,
    { data: { approved: true, comment: "Independent E2E publication approval" } },
  );
  expect(approvePublication.ok(), await approvePublication.text()).toBeTruthy();
  await waitForProjection(checker.api, role.id);

  const assignmentResponse = await maker.api.post("/api/core/authorization/assignments", {
    data: {
      principalType: "USER",
      principalReference: facultyUser.coreId,
      roleBundleId: role.id,
      roleVersionId: null,
      versionPolicy: "FLOATING",
      scopeBindings: {
        institution: "INSTITUTION",
        faculty: academicUnit.id,
      },
      startsAt: null,
      endsAt: null,
    },
  });
  expect(assignmentResponse.status(), await assignmentResponse.text()).toBe(201);
  const assignment = await assignmentResponse.json();
  const pendingApprovalsResponse = await checker.api.get(
    `/api/core/registers/authorisationApprovals?search=${assignment.id}`,
  );
  expect(pendingApprovalsResponse.ok(), await pendingApprovalsResponse.text()).toBeTruthy();
  const assignmentApproval = (await pendingApprovalsResponse.json()).items.find(
    (approval: { targetType: string; targetId: string }) =>
      approval.targetType === "ASSIGNMENT" && approval.targetId === assignment.id,
  );
  expect(assignmentApproval).toBeTruthy();
  const approveAssignment = await checker.api.post(
    `/api/core/authorization/approvals/${assignmentApproval.id}/decision`,
    { data: { approved: true, comment: "Independent E2E assignment approval" } },
  );
  expect(approveAssignment.ok(), await approveAssignment.text()).toBeTruthy();

  const effectiveResponse = await facultyApi.get("/api/core/authorization/effective-access/me");
  expect(effectiveResponse.ok(), await effectiveResponse.text()).toBeTruthy();
  const effectiveAccess = await effectiveResponse.json();
  expect(effectiveAccess.grants).toEqual(
    expect.arrayContaining([
      expect.objectContaining({
        roleCode,
        capabilityCode: "ADMISSIONS_APPLICATION_REVIEW",
        scopeType: "INSTITUTION",
      }),
      expect.objectContaining({
        roleCode,
        capabilityCode: "ADMISSIONS_ACADEMIC_UNIT_RECOMMEND",
        scopeType: "ACADEMIC_UNIT",
        scopeId: academicUnit.id,
      }),
      expect.objectContaining({
        roleCode,
        capabilityCode: "STUDENT_RECORDS_PROFILE_READ",
        scopeType: "INSTITUTION",
      }),
      expect.objectContaining({
        roleCode,
        capabilityCode: "ACADEMIC_REGISTRATION_RULE_READ",
        scopeType: "INSTITUTION",
      }),
      expect.objectContaining({
        roleCode,
        capabilityCode: "FINANCE_CLEARANCE_POLICY_READ",
        scopeType: "INSTITUTION",
      }),
    ]),
  );
  expect(effectiveAccess.permissionEpoch).toBeGreaterThan(0);

  const workflowTasks = await facultyApi.get("/api/admissions/workflow-tasks?page=0&size=10");
  expect(workflowTasks.ok(), await workflowTasks.text()).toBeTruthy();
  const studentRegister = await facultyApi.get("/api/student-records/students?page=0&size=10");
  expect(studentRegister.ok(), await studentRegister.text()).toBeTruthy();
  let programmeVersion: { id: string; status: string } | undefined;
  for (const programme of (
    await (await maker.api.get("/api/academic/lookups/programmes?status=ACTIVE&size=25")).json()
  ).items.filter((item: { id: string; status: string }) => item.status === "ACTIVE")) {
    const programmeVersionsResponse = await maker.api.get(
      `/api/academic/programmes/${programme.id}/versions`,
    );
    expect(programmeVersionsResponse.ok(), await programmeVersionsResponse.text()).toBeTruthy();
    programmeVersion = (await programmeVersionsResponse.json()).find(
      (item: { id: string; status: string }) => item.status === "APPROVED",
    );
    if (programmeVersion) break;
  }
  expect(programmeVersion).toBeTruthy();
  const academicRules = await facultyApi.get(
    `/api/academic/registration-rules/requirements?programmeVersionId=${programmeVersion.id}`,
  );
  expect(academicRules.ok(), await academicRules.text()).toBeTruthy();
  const financePolicies = await facultyApi.get(
    "/api/finance/registers/clearancePolicies?page=0&size=25",
  );
  expect(financePolicies.ok(), await financePolicies.text()).toBeTruthy();
  await waitForProjection(checker.api, assignment.id);

  const projectionClients = await keycloakAdmin.get(
    `${keycloakUrl}/admin/realms/${realm}/clients?clientId=emhare-authorization`,
  );
  expect(projectionClients.ok()).toBeTruthy();
  const projectionClient = (await projectionClients.json())[0];
  expect(projectionClient).toBeTruthy();
  const mappings = await keycloakAdmin.get(
    `${keycloakUrl}/admin/realms/${realm}/users/${facultyUser.keycloakId}/role-mappings/clients/${projectionClient.id}`,
  );
  expect(mappings.ok()).toBeTruthy();
  expect((await mappings.json()).map((mapping: { name: string }) => mapping.name)).toContain(
    `emhare-role-${roleCode.toLowerCase().replaceAll("_", "-")}`,
  );

  await maker.page.reload();
  await expect(
    maker.page.getByRole("heading", { name: "Roles and access governance" }),
  ).toBeVisible();
  await maker.page.getByLabel("Search register").fill(roleCode);
  const applySearch = maker.page.getByRole("button", { name: "Apply", exact: true });
  // The unfiltered list can already contain the role. Replacing it closes expanded versions.
  const filteredRoles = maker.page.waitForResponse((response) => {
    const url = new URL(response.url());
    return (
      url.pathname.endsWith("/registers/governedRoles") &&
      url.searchParams.get("search") === roleCode
    );
  });
  await applySearch.click();
  expect((await filteredRoles).ok()).toBeTruthy();
  await expect(applySearch).toBeEnabled();
  const createdRoleRecord = maker.page.locator("article").filter({ hasText: roleCode });
  await expect(createdRoleRecord).toBeVisible();
  await expect(createdRoleRecord.getByText("Published", { exact: true }).first()).toBeVisible();
  await expect(createdRoleRecord.getByText("Version 1", { exact: true })).toHaveCount(0);
  const versionsLoaded = maker.page.waitForResponse((response) => {
    const url = new URL(response.url());
    return (
      url.pathname.endsWith("/registers/governedRoleVersions") &&
      url.searchParams.get("roleId") === role.id &&
      url.searchParams.get("size") === "25"
    );
  });
  await createdRoleRecord.getByRole("button", { name: "View versions" }).click();
  expect((await versionsLoaded).ok()).toBeTruthy();
  await expect(createdRoleRecord.getByText("Version 1", { exact: true })).toBeVisible();
  await createdRoleRecord.getByRole("button", { name: "View permissions" }).click();
  await expect(createdRoleRecord.getByText(/capabilities ·/)).toBeVisible();

  for (const user of [facultyUser, checkerUser, makerUser]) {
    if (user.coreId) await maker.api.delete(`/api/core/users/${user.coreId}`);
  }
  await facultyApi.dispose();
  await maker.api.dispose();
  await checker.api.dispose();
  await maker.context.close();
  await checker.context.close();
});
