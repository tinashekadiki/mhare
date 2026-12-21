// Author: Tinashe K
// Live portrait verification, card generation, loss, replacement, reprint, and cancellation.
import {
  expect,
  request,
  test,
  type APIRequestContext,
  type Browser,
  type Page,
} from "@playwright/test";
import { spawnSync } from "node:child_process";
import path from "node:path";

const keycloakUrl = process.env.KEYCLOAK_URL ?? "http://localhost:8099";
const gatewayUrl = process.env.GATEWAY_BASE_URL ?? "http://localhost:8080";
const adminPortalUrl = process.env.ADMIN_PORTAL_URL ?? "http://localhost:3100";
const studentPortalUrl = process.env.STUDENT_PORTAL_URL ?? "http://localhost:3002";
const realm = process.env.KEYCLOAK_REALM ?? "emhare";
const staffPassword = "Governed-Identity-Card-42!";
const studentPassword = "Temporary-Student-Self-Service-42";
const portraitPath = path.resolve(
  "services/documents-reporting-service/src/main/resources/documents/uz-logo.jpg",
);

type StudentFixture = {
  runId: string;
  primaryStudentId: string;
};

type StaffUser = {
  keycloakId: string;
  username: string;
  coreId?: string;
};

type IdentityCard = {
  id: string;
  cardNumber: string;
  cardVersion: number;
  status: string;
  academicUnitCode: string;
  academicUnitName: string;
  generatedDocumentId: string | null;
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

function identityCardEventTypes(studentId: string) {
  const result = spawnSync(
    "docker",
    [
      "exec",
      process.env.POSTGRES_CONTAINER ?? "emhare-postgres",
      "psql",
      "-qAt",
      "-U",
      "postgres",
      "-d",
      "emhare_student_records",
      "-c",
      `SELECT string_agg(DISTINCT event_type, ',' ORDER BY event_type) FROM student_identity_card_events event JOIN student_identity_cards card ON card.id = event.identity_card_id WHERE card.student_id = '${studentId}';`,
    ],
    { encoding: "utf8" },
  );
  if (result.status !== 0) throw new Error(result.stderr || result.stdout);
  return result.stdout.trim().split(",");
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

async function createSystemAdministrator(keycloakAdmin: APIRequestContext, runToken: string) {
  const username = `identity-card-${runToken}@example.test`;
  const response = await keycloakAdmin.post(`${keycloakUrl}/admin/realms/${realm}/users`, {
    data: {
      username,
      email: username,
      firstName: "Identity Card",
      lastName: "Officer",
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

async function accessToken(page: Page) {
  const token = await page.evaluate(() => {
    for (let index = 0; index < localStorage.length; index += 1) {
      const key = localStorage.key(index);
      if (!key?.startsWith("oidc.user:")) continue;
      const value = localStorage.getItem(key);
      if (!value) continue;
      const storedToken = (JSON.parse(value) as { access_token?: string }).access_token;
      if (storedToken) return storedToken;
    }
    return null;
  });
  expect(token).toBeTruthy();
  return token!;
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
  const api = await request.newContext({
    baseURL: gatewayUrl,
    extraHTTPHeaders: { Authorization: `Bearer ${await accessToken(page)}` },
  });
  const profile = await api.get("/api/core/me");
  expect(profile.ok(), await profile.text()).toBeTruthy();
  user.coreId = (await profile.json()).user.id;
  return { context, page, api };
}

async function loginStudent(page: Page, fixture: StudentFixture) {
  const email = `student-primary-${fixture.runId.slice(0, 8)}@example.test`;
  await page.goto(`${studentPortalUrl}/student`);
  await page.locator("#username").fill(email);
  await page.locator("#password").fill(studentPassword);
  await page.locator("#kc-login").click();
  await expect(page).toHaveURL(`${studentPortalUrl}/student`, { timeout: 30_000 });
  await expect(page.getByRole("heading", { name: "Student workspace" })).toBeVisible();
  return request.newContext({
    baseURL: gatewayUrl,
    extraHTTPHeaders: { Authorization: `Bearer ${await accessToken(page)}` },
  });
}

async function dismissSuccess(page: Page, title: string) {
  const dialog = page.getByRole("dialog", { name: title });
  await expect(dialog).toBeVisible();
  await dialog.getByRole("button", { name: "OK" }).click();
}

async function waitForLatestIssuedCard(api: APIRequestContext, expectedVersion: number) {
  let latestCard: IdentityCard | undefined;
  await expect
    .poll(
      async () => {
        const response = await api.get("/api/student-records/identity-cards/mine");
        expect(response.ok(), await response.text()).toBeTruthy();
        const cards = (await response.json()) as IdentityCard[];
        latestCard = cards[0];
        return `${latestCard?.cardVersion}:${latestCard?.status}`;
      },
      { timeout: 60_000, intervals: [500, 1_000, 2_000] },
    )
    .toBe(`${expectedVersion}:ISSUED`);
  return latestCard!;
}

test("governs the complete official student identity-card lifecycle", async ({
  browser,
  page,
}, testInfo) => {
  test.setTimeout(210_000);
  const fixtureManifestPath = testInfo.outputPath("student-identity-card-fixture.json");
  const fixture = createStudentFixture(fixtureManifestPath);
  const runToken = `${fixture.runId.slice(0, 8)}-${testInfo.project.name.replaceAll(/[^a-z0-9]/gi, "-")}`;
  const keycloakAdmin = await keycloakAdministrationContext();
  const staffUser = await createSystemAdministrator(keycloakAdmin, runToken);
  const staff = await loginStaff(browser, staffUser);
  const studentApi = await loginStudent(page, fixture);

  try {
    await page.getByRole("tab", { name: "My ID card" }).click();
    await expect(page.getByRole("heading", { name: "Student card photograph" })).toBeVisible();
    await page.locator('input[type="file"]').setInputFiles(portraitPath);
    const uploadResponsePromise = page.waitForResponse(
      (response) =>
        new URL(response.url()).pathname === "/api/documents/uploads" &&
        response.request().method() === "POST",
    );
    await page.getByRole("button", { name: "Upload portrait for verification" }).click();
    const uploadResponse = await uploadResponsePromise;
    expect(uploadResponse.ok(), await uploadResponse.text()).toBeTruthy();
    const portrait = (await uploadResponse.json()) as { id: string; version: number };
    await dismissSuccess(page, "Portrait uploaded");

    const verificationResponse = await staff.api.post(
      `/api/documents/uploads/${portrait.id}/verify`,
      { data: { expectedVersion: portrait.version, comment: "Portrait identity verified." } },
    );
    expect(verificationResponse.ok(), await verificationResponse.text()).toBeTruthy();

    await page.reload();
    await page.getByRole("tab", { name: "My ID card" }).click();
    await page.getByRole("button", { name: "Link verified portrait" }).click();
    await expect(page.getByText("Verified portrait linked", { exact: true }).first()).toBeVisible();

    await page.getByRole("button", { name: "Request first ID card" }).click();
    const firstRequestDialog = page.getByRole("dialog", {
      name: "Request an official student identity card?",
    });
    await firstRequestDialog.getByRole("button", { name: "Request ID card" }).click();
    await expect(page.getByText("Identity card requested", { exact: true }).first()).toBeVisible();

    const firstCard = await waitForLatestIssuedCard(studentApi, 1);
    expect(firstCard.academicUnitCode).toBeTruthy();
    expect(firstCard.academicUnitName).toBeTruthy();
    expect(firstCard.generatedDocumentId).toBeTruthy();

    const firstDownloadResponse = await studentApi.get(
      `/api/documents/${firstCard.generatedDocumentId}/student-download?disposition=inline`,
    );
    expect(firstDownloadResponse.ok(), await firstDownloadResponse.text()).toBeTruthy();
    const download = (await firstDownloadResponse.json()) as {
      contentType: string;
      downloadUrl: string;
    };
    expect(download.contentType).toBe("application/pdf");
    const objectStorage = await request.newContext();
    const pdfResponse = await objectStorage.get(download.downloadUrl);
    expect(pdfResponse.ok(), await pdfResponse.text()).toBeTruthy();
    expect((await pdfResponse.body()).subarray(0, 4).toString()).toBe("%PDF");
    await objectStorage.dispose();

    await page.reload();
    await page.getByRole("tab", { name: "My ID card" }).click();
    await expect(page.getByText(firstCard.academicUnitName, { exact: true })).toBeVisible();
    await page.getByRole("button", { name: "Report lost or stolen" }).click();
    const unavailableDialog = page.getByRole("dialog", { name: "Report card unavailable" });
    await unavailableDialog.locator("select").selectOption("LOST");
    await unavailableDialog.getByRole("button", { name: "Continue" }).click();
    const lossDialog = page.getByRole("dialog", { name: "Report card lost" });
    await lossDialog.getByLabel("What happened?").fill("Lost while travelling from campus.");
    await lossDialog.getByRole("button", { name: "Report and invalidate card" }).click();
    await dismissSuccess(page, "Card invalidated");

    await page.getByRole("button", { name: "Request replacement" }).click();
    const replacementDialog = page.getByRole("dialog", {
      name: "Request an official student identity card?",
    });
    await replacementDialog.getByRole("button", { name: "Request ID card" }).click();
    const replacementCard = await waitForLatestIssuedCard(studentApi, 2);
    expect(replacementCard.cardNumber).not.toBe(firstCard.cardNumber);

    const cardsResponse = await studentApi.get("/api/student-records/identity-cards/mine");
    const cards = (await cardsResponse.json()) as IdentityCard[];
    // Self-service shows the latest card. Staff can inspect superseded versions by ID.
    expect(cards).toEqual([
      expect.objectContaining({ id: replacementCard.id, cardVersion: 2, status: "ISSUED" }),
    ]);
    const originalCard = await staff.api.get(
      `/api/student-records/compact-records/student-identity-cards/${firstCard.id}`,
    );
    expect(originalCard.ok()).toBeTruthy();
    expect((await originalCard.json()).details.facts).toEqual(
      expect.arrayContaining([
        { label: "Card number", value: firstCard.cardNumber },
        { label: "Status", value: "REPLACED" },
      ]),
    );

    await staff.page.reload();
    const studentRow = staff.page.locator("tbody tr").filter({
      hasText: `STU-SELF-${fixture.runId.slice(0, 8)}-1`,
    });
    await studentRow.getByRole("button", { name: "Open" }).click();
    await expect(staff.page.getByText(replacementCard.cardNumber, { exact: true })).toBeVisible();
    await staff.page.getByRole("button", { name: "Record reprint" }).click();
    const reprintDialog = staff.page.getByRole("dialog", {
      name: `Authorise reprint of ${replacementCard.cardNumber}?`,
    });
    await reprintDialog.getByLabel("Reprint reason").fill("Replacement physical copy requested.");
    const reprintResponsePromise = staff.page.waitForResponse(
      (response) =>
        response
          .url()
          .endsWith(`/api/student-records/identity-cards/${replacementCard.id}/reprint`) &&
        response.request().method() === "POST",
    );
    await reprintDialog.getByRole("button", { name: "Record and open PDF" }).click();
    expect((await reprintResponsePromise).ok()).toBeTruthy();

    await staff.page.getByRole("button", { name: "Cancel card" }).click();
    const cancellationDialog = staff.page.getByRole("dialog", {
      name: `Cancel ${replacementCard.cardNumber}?`,
    });
    await cancellationDialog
      .getByLabel("Cancellation reason")
      .fill("Physical card damaged during reprint handling.");
    await cancellationDialog.getByRole("button", { name: "Cancel card" }).click();
    await dismissSuccess(staff.page, "Identity card cancelled");

    await page.reload();
    await page.getByRole("tab", { name: "My ID card" }).click();
    await expect(page.getByText("CANCELLED", { exact: true })).toBeVisible();
    expect(
      await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth),
    ).toBe(true);
    expect(
      await staff.page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth),
    ).toBe(true);

    expect(identityCardEventTypes(fixture.primaryStudentId)).toEqual(
      expect.arrayContaining([
        "CANCELLATION",
        "GENERATION",
        "ISSUE",
        "LOSS",
        "REPLACEMENT",
        "REPRINT",
        "REQUEST",
      ]),
    );
  } finally {
    if (staffUser.coreId) await staff.api.delete(`/api/core/users/${staffUser.coreId}`);
    await studentApi.dispose();
    await staff.api.dispose();
    await staff.context.close();
    await keycloakAdmin.delete(
      `${keycloakUrl}/admin/realms/${realm}/users/${staffUser.keycloakId}`,
    );
    await keycloakAdmin.dispose();
    cleanupStudentFixture(fixtureManifestPath);
  }
});
