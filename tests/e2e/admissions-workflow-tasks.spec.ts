// Author: Tinashe K
// Real Keycloak/Core role access; deterministic paginated task payloads are isolated browser fixtures.
import { expect, request, test, type APIRequestContext } from "@playwright/test";
import { randomUUID } from "node:crypto";

const keycloakUrl = process.env.KEYCLOAK_URL ?? "http://localhost:8099";
const gatewayUrl = process.env.GATEWAY_BASE_URL ?? "http://localhost:8080";
const realm = process.env.KEYCLOAK_REALM ?? "emhare";
const password = "Temporary-Workflow-Task-Test-42";
const suffix = randomUUID();
const identities: { keycloakId: string; username: string; coreId?: string }[] = [];
let keycloakAdmin: APIRequestContext;
let operator: APIRequestContext;
let clientId = "";
let academicUsername = "";
let admissionsUsername = "";

async function createIdentity(label: string, realmRole?: string) {
  const username = `workflow-${label}-${suffix}@example.test`;
  const response = await keycloakAdmin.post(`${keycloakUrl}/admin/realms/${realm}/users`, {
    data: {
      username,
      email: username,
      firstName: "Workflow",
      lastName: label,
      enabled: true,
      emailVerified: true,
      credentials: [{ type: "password", value: password, temporary: false }],
    },
  });
  expect(response.status()).toBe(201);
  const identity = {
    keycloakId: response.headers().location!.split("/").at(-1)!,
    username,
    coreId: undefined as string | undefined,
  };
  identities.push(identity);
  if (realmRole) {
    const role = await keycloakAdmin.get(`${keycloakUrl}/admin/realms/${realm}/roles/${realmRole}`);
    expect(role.ok()).toBeTruthy();
    expect(
      (
        await keycloakAdmin.post(
          `${keycloakUrl}/admin/realms/${realm}/users/${identity.keycloakId}/role-mappings/realm`,
          { data: [await role.json()] },
        )
      ).ok(),
    ).toBeTruthy();
  }
  const tokenResponse = await keycloakAdmin.post(
    `${keycloakUrl}/realms/${realm}/protocol/openid-connect/token`,
    {
      form: { client_id: `workflow-tasks-${suffix}`, grant_type: "password", username, password },
    },
  );
  expect(tokenResponse.ok()).toBeTruthy();
  const { access_token } = await tokenResponse.json();
  const context = await request.newContext({
    baseURL: gatewayUrl,
    extraHTTPHeaders: { Authorization: `Bearer ${access_token}` },
  });
  const profile = await context.get("/api/core/me");
  expect(
    profile.ok(),
    `Core profile returned ${profile.status()}: ${await profile.text()}`,
  ).toBeTruthy();
  identity.coreId = (await profile.json()).user.id;
  return { identity, context };
}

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

test.beforeAll(async () => {
  keycloakAdmin = await keycloakAdministrationContext();
  const client = await keycloakAdmin.post(`${keycloakUrl}/admin/realms/${realm}/clients`, {
    data: {
      clientId: `workflow-tasks-${suffix}`,
      publicClient: true,
      directAccessGrantsEnabled: true,
      standardFlowEnabled: false,
      protocol: "openid-connect",
    },
  });
  expect(client.status()).toBe(201);
  clientId = client.headers().location!.split("/").at(-1)!;
  operator = (await createIdentity("administrator", "system-admin")).context;
  const academic = await createIdentity("academic");
  academicUsername = academic.identity.username;
  const roles = await (
    await operator.get("/api/core/registers/roles?search=ACADEMIC_UNIT_STAFF")
  ).json();
  const academicRole = roles.items.find(
    (role: { code: string }) => role.code === "ACADEMIC_UNIT_STAFF",
  );
  const overview = await (
    await operator.get("/api/academic/lookups/academicUnits?status=ACTIVE&size=1")
  ).json();
  const unit = overview.items.find(
    (candidate: { status: string }) => candidate.status === "ACTIVE",
  );
  expect(unit).toBeTruthy();
  const assignment = await operator.post(
    `/api/core/users/${academic.identity.coreId}/role-assignments`,
    {
      data: {
        roleId: academicRole.id,
        academicUnitId: unit.id,
        startsAt: new Date(Date.now() - 1000).toISOString(),
      },
    },
  );
  expect(assignment.status()).toBe(201);
  await academic.context.dispose();
  const admissions = await createIdentity("admissions", "admissions-officer");
  admissionsUsername = admissions.identity.username;
  await admissions.context.dispose();
});

test.afterAll(async () => {
  await keycloakAdmin?.dispose();
  keycloakAdmin = await keycloakAdministrationContext();
  for (const identity of [...identities].reverse()) {
    if (identity.coreId && operator)
      expect((await operator.delete(`/api/core/users/${identity.coreId}`)).ok()).toBeTruthy();
    if (keycloakAdmin)
      expect(
        (
          await keycloakAdmin.delete(
            `${keycloakUrl}/admin/realms/${realm}/users/${identity.keycloakId}`,
          )
        ).ok(),
      ).toBeTruthy();
  }
  if (clientId)
    expect(
      (await keycloakAdmin.delete(`${keycloakUrl}/admin/realms/${realm}/clients/${clientId}`)).ok(),
    ).toBeTruthy();
  await operator?.dispose();
  await keycloakAdmin?.dispose();
});

for (const role of ["academic", "admissions"] as const) {
  test(`${role} staff can open Identity tasks and paginate the browser queue`, async ({
    page,
  }, testInfo) => {
    test.setTimeout(60_000);
    const administrativeReads: string[] = [];
    page.on("request", (request) => {
      if (/\/api\/core\/(users|roles|workflows\/tasks)$/.test(new URL(request.url()).pathname))
        administrativeReads.push(request.url());
    });
    await page.goto("/operations/core");
    await page
      .getByLabel(/email|username/i)
      .fill(role === "academic" ? academicUsername : admissionsUsername);
    await page.getByRole("textbox", { name: "Password" }).fill(password);
    const actualQueue = page.waitForResponse(
      (response) => new URL(response.url()).pathname === "/api/admissions/workflow-tasks",
    );
    await page.getByRole("button", { name: /sign in|log in/i }).click();
    await expect(page.getByRole("heading", { name: "Core Identity", exact: true })).toBeVisible();
    const response = await actualQueue;
    expect(response.ok()).toBeTruthy();
    expect((await response.json()).size).toBe(25);
    const panel = page.getByTestId("admissions-workflow-tasks");
    await expect(panel).toBeVisible();
    expect(administrativeReads).toEqual([]);
    const tasks = Array.from({ length: 27 }, (_, index) => ({
      applicationId: `00000000-0000-4000-8000-${String(index + 1).padStart(12, "0")}`,
      applicationNumber: `TASK-${String(index + 1).padStart(3, "0")}`,
      applicantName: `Task Applicant ${index + 1}`,
      programmeCode: "TASK",
      programmeName: "Test programme",
      stage: role === "academic" ? "ACADEMIC_REVIEW" : "VERIFICATION",
      blockers: [],
    }));
    await page.route("**/api/admissions/workflow-tasks?*", (route) => {
      const query = new URL(route.request().url()).searchParams;
      const pageIndex = Number(query.get("page"));
      const size = Number(query.get("size"));
      const filtered = tasks.filter((task) =>
        task.applicationNumber.includes(query.get("search") ?? ""),
      );
      return route.fulfill({
        json: {
          content: filtered.slice(pageIndex * size, (pageIndex + 1) * size),
          page: pageIndex,
          size,
          totalElements: filtered.length,
          totalPages: Math.ceil(filtered.length / size),
        },
      });
    });
    await panel.getByRole("button", { name: "Refresh admissions tasks" }).click();
    await expect(panel.getByRole("link", { name: "TASK-001", exact: true })).toHaveAttribute(
      "href",
      `/operations/admissions/${tasks[0]!.applicationId}`,
    );
    await expect(panel.getByRole("link", { name: /^TASK-/ })).toHaveCount(25);
    await panel.locator('[data-slot="next"]').click();
    await expect(panel.getByRole("link", { name: /^TASK-/ })).toHaveCount(2);
    await expect(panel.getByRole("link", { name: "TASK-026", exact: true })).toBeVisible();
    await panel.getByPlaceholder("Search", { exact: true }).fill("TASK-002");
    await expect(panel.getByRole("link", { name: /^TASK-/ })).toHaveCount(1);
    await expect(panel.getByText("1 total", { exact: true })).toBeVisible();
    expect(administrativeReads).toEqual([]);
    expect(
      await page.evaluate(
        () => document.documentElement.scrollWidth - document.documentElement.clientWidth,
      ),
    ).toBeLessThanOrEqual(1);
    await page.screenshot({
      path: testInfo.outputPath(`${role}-workflow-tasks.png`),
      fullPage: true,
    });
  });
}
