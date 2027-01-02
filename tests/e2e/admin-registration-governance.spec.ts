// Author: Tinashe K
// Live responsive acceptance for the Student Records governance operator workspaces.
import { expect, request, test, type APIRequestContext } from "@playwright/test";
import { randomUUID } from "node:crypto";

const keycloakUrl = process.env.KEYCLOAK_URL ?? "http://localhost:8099";
const realm = process.env.KEYCLOAK_REALM ?? "emhare";
const password = "Registration-Governance-E2E-42!";
const username = `registration-governance-${randomUUID()}@example.test`;
let keycloakAdmin: APIRequestContext;
let keycloakUserId = "";

test.beforeAll(async () => {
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
  const { access_token: accessToken } = await tokenResponse.json();
  await tokenContext.dispose();
  keycloakAdmin = await request.newContext({
    extraHTTPHeaders: { Authorization: `Bearer ${accessToken}` },
  });

  const createUser = await keycloakAdmin.post(`${keycloakUrl}/admin/realms/${realm}/users`, {
    data: {
      username,
      email: username,
      firstName: "Registration",
      lastName: "Governance",
      emailVerified: true,
      enabled: true,
      credentials: [{ type: "password", value: password, temporary: false }],
    },
  });
  expect(createUser.status(), await createUser.text()).toBe(201);
  keycloakUserId = createUser.headers().location!.split("/").at(-1)!;
  const roleResponse = await keycloakAdmin.get(
    `${keycloakUrl}/admin/realms/${realm}/roles/system-admin`,
  );
  expect(roleResponse.ok(), await roleResponse.text()).toBeTruthy();
  const mapping = await keycloakAdmin.post(
    `${keycloakUrl}/admin/realms/${realm}/users/${keycloakUserId}/role-mappings/realm`,
    { data: [await roleResponse.json()] },
  );
  expect(mapping.ok(), await mapping.text()).toBeTruthy();
});

test.afterAll(async () => {
  if (keycloakUserId) {
    await keycloakAdmin?.delete(`${keycloakUrl}/admin/realms/${realm}/users/${keycloakUserId}`);
  }
  await keycloakAdmin?.dispose();
});

test("loads the complete registration governance workspace without horizontal overflow", async ({
  page,
}) => {
  test.setTimeout(90_000);
  await page.goto("/operations/registration-governance");
  await page.getByLabel(/email|username/i).fill(username);
  await page.getByRole("textbox", { name: "Password" }).fill(password);
  await page.getByRole("button", { name: /sign in|log in/i }).click();
  await expect(page).toHaveURL(/\/operations\/registration-governance$/, { timeout: 20_000 });

  const workspaces = [
    ["/operations/registration-governance", "Registration windows"],
    ["/operations/academic-registration-rules", "Programmes"],
    ["/operations/finance-clearance-policies", "Registration clearance policies"],
    ["/operations/registration-changes", "Registration amendments"],
    ["/operations/registration-reports", "Generate export"],
    ["/operations/authorization", "Roles & Permissions"],
  ] as const;

  for (const [path, title] of workspaces) {
    await page.goto(path);
    const heading =
      path === "/operations/academic-registration-rules"
        ? page.getByRole("heading", { name: title, exact: true })
        : page.getByText(title, { exact: true }).first();
    await expect(heading).toBeVisible({ timeout: 20_000 });
    if (path === "/operations/registration-reports") {
      await page.getByRole("combobox", { name: "Programme", exact: true }).click();
      await page.getByRole("option", { name: "All programmes", exact: true }).click();
      const reportRequest = page.waitForRequest(
        (request) =>
          new URL(request.url()).pathname === "/api/student-records/registration-reports/register",
      );
      await page.getByRole("button", { name: "Apply filters" }).click();
      expect(new URL((await reportRequest).url()).searchParams.has("programmeId")).toBe(false);
    }
    await expect
      .poll(() =>
        page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth + 1),
      )
      .toBe(true);
  }
});
