// Author: Tinashe K
// Live student self-service plus independent Registry lifecycle decision through the public gateway.
import { expect, request, test, type APIRequestContext, type Browser } from "@playwright/test";
import { spawnSync } from "node:child_process";

const keycloakUrl = process.env.KEYCLOAK_URL ?? "http://localhost:8099";
const gatewayUrl = process.env.GATEWAY_BASE_URL ?? "http://localhost:8080";
const adminPortalUrl = process.env.ADMIN_PORTAL_URL ?? "http://localhost:3100";
const studentPortalUrl = process.env.STUDENT_PORTAL_URL ?? "http://localhost:3002";
const realm = process.env.KEYCLOAK_REALM ?? "emhare";
const staffPassword = "Governed-Student-Lifecycle-42!";
const studentPassword = "Temporary-Student-Self-Service-42";

type StudentFixture = {
  runId: string;
  primaryStudentId: string;
};

type StaffUser = {
  keycloakId: string;
  username: string;
  coreId?: string;
};

function createStudentFixture(fixtureManifestPath: string) {
  const result = spawnSync("bash", ["infrastructure/test/verify_student_self_service.sh"], {
    cwd: process.cwd(),
    encoding: "utf8",
    env: { ...process.env, SELF_SERVICE_FIXTURE_MANIFEST_PATH: fixtureManifestPath },
  });
  if (result.status !== 0) throw new Error(result.stderr || result.stdout);
  return JSON.parse(result.stdout) as StudentFixture;
}

function cleanupStudentFixture(fixtureManifestPath: string) {
  const result = spawnSync(
    "bash",
    [
      "infrastructure/test/verify_student_self_service.sh",
      "--cleanup-manifest",
      fixtureManifestPath,
    ],
    { cwd: process.cwd(), encoding: "utf8" },
  );
  if (result.status !== 0) throw new Error(result.stderr || result.stdout);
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
  expect(tokenResponse.ok(), await tokenResponse.text()).toBeTruthy();
  const { access_token } = await tokenResponse.json();
  await tokenContext.dispose();
  return request.newContext({ extraHTTPHeaders: { Authorization: `Bearer ${access_token}` } });
}

async function createSystemAdministrator(
  keycloakAdmin: APIRequestContext,
  label: string,
  runToken: string,
) {
  const username = `student-lifecycle-${label}-${runToken}@example.test`;
  const response = await keycloakAdmin.post(`${keycloakUrl}/admin/realms/${realm}/users`, {
    data: {
      username,
      email: username,
      firstName: "Student Lifecycle",
      lastName: label,
      enabled: true,
      emailVerified: true,
      credentials: [{ type: "password", value: staffPassword, temporary: false }],
    },
  });
  expect(response.status(), await response.text()).toBe(201);
  const user: StaffUser = {
    keycloakId: response.headers().location!.split("/").at(-1)!,
    username,
  };
  const roleResponse = await keycloakAdmin.get(
    `${keycloakUrl}/admin/realms/${realm}/roles/system-admin`,
  );
  expect(roleResponse.ok(), await roleResponse.text()).toBeTruthy();
  const mapping = await keycloakAdmin.post(
    `${keycloakUrl}/admin/realms/${realm}/users/${user.keycloakId}/role-mappings/realm`,
    { data: [await roleResponse.json()] },
  );
  expect(mapping.ok(), await mapping.text()).toBeTruthy();
  return user;
}

async function loginStaff(browser: Browser, user: StaffUser) {
  const context = await browser.newContext();
  const page = await context.newPage();
  await page.goto(`${adminPortalUrl}/operations/students`);
  await page.locator("#username").fill(user.username);
  await page.locator("#password").fill(staffPassword);
  await page.locator("#kc-login").click();
  await expect(page).toHaveURL(/\/operations\/students$/, { timeout: 30_000 });
  await expect(page.getByRole("heading", { name: "Student register" })).toBeVisible();
  const accessToken = await page.evaluate(() => {
    for (let index = 0; index < localStorage.length; index += 1) {
      const key = localStorage.key(index);
      if (!key?.startsWith("oidc.user:")) continue;
      const value = localStorage.getItem(key);
      if (!value) continue;
      const token = (JSON.parse(value) as { access_token?: string }).access_token;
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

async function dismissSuccess(page: import("@playwright/test").Page, title: string) {
  const dialog = page.getByRole("dialog", { name: title });
  await expect(dialog).toBeVisible();
  await dialog.getByRole("button", { name: "OK" }).click();
}

test("updates the student-owned profile and independently applies a lifecycle change", async ({
  browser,
  page,
}, testInfo) => {
  test.setTimeout(150_000);
  const fixtureManifestPath = testInfo.outputPath("student-profile-lifecycle-fixture.json");
  const fixture = createStudentFixture(fixtureManifestPath);
  const runToken = fixture.runId.slice(0, 8);
  const studentEmail = `student-primary-${runToken}@example.test`;
  const updatedPhone = `+26377${runToken
    .replaceAll(/[^0-9]/g, "")
    .padEnd(7, "4")
    .slice(0, 7)}`;
  const keycloakAdmin = await keycloakAdministrationContext();
  const staffUsers: StaffUser[] = [];
  let maker: Awaited<ReturnType<typeof loginStaff>> | undefined;
  let checker: Awaited<ReturnType<typeof loginStaff>> | undefined;

  try {
    staffUsers.push(
      await createSystemAdministrator(keycloakAdmin, "maker", runToken),
      await createSystemAdministrator(keycloakAdmin, "checker", runToken),
    );
    maker = await loginStaff(browser, staffUsers[0]!);

    const studentRow = maker.page.locator("tbody tr").filter({
      hasText: `STU-SELF-${runToken}-1`,
    });
    await expect(studentRow).toBeVisible();
    await studentRow.getByRole("button", { name: "Open" }).click();
    await maker.page.getByRole("button", { name: "Request status change" }).click();
    const requestDialog = maker.page.getByRole("dialog", { name: "Request status change" });
    await requestDialog.getByLabel("New status").click();
    await maker.page.getByRole("option", { name: "Deferred", exact: true }).click();
    await requestDialog.getByLabel("Reason and evidence").fill("Approved temporary study break");
    await requestDialog.getByRole("button", { name: "Submit for approval" }).click();
    await dismissSuccess(maker.page, "Lifecycle change requested");

    checker = await loginStaff(browser, staffUsers[1]!);
    await expect(checker.page.getByText(`STU-SELF-${runToken}-1`).first()).toBeVisible();
    await expect(checker.page.getByText("Deferred", { exact: true }).first()).toBeVisible();
    await checker.page.getByRole("button", { name: "Approve and apply" }).first().click();
    const decisionDialog = checker.page.getByRole("dialog", { name: /Approve Deferred/ });
    await decisionDialog
      .getByLabel("Decision reason")
      .fill("Independent Registry evidence verified");
    await decisionDialog.getByRole("button", { name: "Approve and apply" }).click();
    await dismissSuccess(checker.page, "Lifecycle change applied");

    await page.goto(`${studentPortalUrl}/student`);
    await page.locator("#username").fill(studentEmail);
    await page.locator("#password").fill(studentPassword);
    await page.locator("#kc-login").click();
    await expect(page).toHaveURL(`${studentPortalUrl}/student`, { timeout: 30_000 });
    await expect(page.getByText("Current status: DEFERRED")).toBeVisible();
    await page.getByRole("tab", { name: "My profile" }).click();
    await page.getByRole("button", { name: "Update profile" }).click();
    const profileWorkspace = page.getByRole("region", { name: "Update my student profile" });
    await profileWorkspace.getByLabel("Primary phone").fill(updatedPhone);
    await profileWorkspace.getByLabel("Full name").first().fill("Emergency Contact");
    await profileWorkspace.getByLabel("Medical information").fill("Carries an asthma inhaler");
    await profileWorkspace.getByRole("button", { name: "Save profile" }).click();
    await expect(page.getByText("Student profile updated", { exact: true })).toBeVisible();
    await expect(page.getByText(updatedPhone)).toBeVisible();
    await expect(page.locator("dd").filter({ hasText: "Emergency Contact" })).toBeVisible();

    const recordResponse = await checker.api.get(
      `/api/student-records/students/${fixture.primaryStudentId}`,
    );
    expect(recordResponse.ok(), await recordResponse.text()).toBeTruthy();
    expect(await recordResponse.json()).toEqual(
      expect.objectContaining({
        status: "DEFERRED",
        primaryPhone: updatedPhone,
        emergencyContactName: "Emergency Contact",
      }),
    );
    expect(
      await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth),
    ).toBe(true);
  } finally {
    if (maker) {
      for (const user of staffUsers) {
        if (user.coreId) await maker.api.delete(`/api/core/users/${user.coreId}`);
      }
    }
    await checker?.api.dispose();
    await maker?.api.dispose();
    await checker?.context.close();
    await maker?.context.close();
    for (const user of [...staffUsers].reverse()) {
      await keycloakAdmin.delete(`${keycloakUrl}/admin/realms/${realm}/users/${user.keycloakId}`);
    }
    await keycloakAdmin.dispose();
    cleanupStudentFixture(fixtureManifestPath);
  }
});
