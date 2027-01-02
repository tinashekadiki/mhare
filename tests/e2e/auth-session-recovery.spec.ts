import { expect, test, type Page } from "@playwright/test";
import { installStaffSession } from "./support/staff-session-fixture";

const issuer =
  process.env.NUXT_PUBLIC_OIDC_ISSUER ??
  process.env.VITE_EMHARE_OIDC_ISSUER ??
  "http://localhost:8099/realms/emhare";
const oidcStorageKey = `oidc.user:${issuer}:${process.env.NUXT_PUBLIC_OIDC_CLIENT_ID ?? process.env.VITE_EMHARE_OIDC_CLIENT_ID ?? "emhare-web"}`;

test.describe("Authentication session recovery", () => {
  test("restarts sign-in when Core rejects a locally cached OIDC session", async ({ page }) => {
    const pageErrors: string[] = [];
    page.on("pageerror", (error) => pageErrors.push(error.message));

    await page.addInitScript(
      ({ storageKey, expiresAt }) => {
        localStorage.setItem(
          storageKey,
          JSON.stringify({
            id_token: "rejected-id-token",
            session_state: "rejected-session",
            access_token: "rejected-access-token",
            token_type: "Bearer",
            scope: "openid profile email",
            profile: {
              sub: "rejected-user",
              email: "rejected.user@example.test",
              name: "Rejected User",
            },
            expires_at: expiresAt,
          }),
        );
      },
      {
        storageKey: oidcStorageKey,
        expiresAt: Math.floor(Date.now() / 1000) + 3600,
      },
    );

    await page.goto("/");

    await expect(page).toHaveURL(/\/realms\/emhare\/protocol\/openid-connect\/auth/, {
      timeout: 15_000,
    });
    await expect(
      page.getByRole("heading", { name: /^sign in to (your account|eMhare)$/i }),
    ).toBeVisible();
    expect(pageErrors).toEqual([]);
  });

  test("restarts sign-in when an authenticated API request reports a revoked session", async ({
    page,
  }) => {
    const pageErrors: string[] = [];
    page.on("pageerror", (error) => pageErrors.push(error.message));

    await page.addInitScript(
      ({ storageKey, expiresAt }) => {
        localStorage.setItem(
          storageKey,
          JSON.stringify({
            id_token: "initially-accepted-id-token",
            session_state: "initially-accepted-session",
            access_token: "initially-accepted-access-token",
            token_type: "Bearer",
            scope: "openid profile email",
            profile: {
              sub: "revoked-user",
              email: "revoked.user@example.test",
              name: "Revoked User",
            },
            expires_at: expiresAt,
          }),
        );
      },
      {
        storageKey: oidcStorageKey,
        expiresAt: Math.floor(Date.now() / 1000) + 3600,
      },
    );

    await page.route("**/api/core/**", (route) => route.fulfill({ status: 401 }));
    await page.route("**/api/core/me", (route) =>
      route.fulfill({
        json: {
          user: {
            id: "00000000-0000-4000-8000-000000000001",
            keycloakUserId: "revoked-user",
            username: "revoked.user@example.test",
            email: "revoked.user@example.test",
            displayName: "Revoked User",
            status: "ACTIVE",
          },
          realmRoles: ["system-admin"],
          roleAssignments: [],
          effectivePermissionCodes: [],
          operationalAccess: true,
        },
      }),
    );

    await page.goto("/operations/core");

    await expect(page).toHaveURL(/\/realms\/emhare\/protocol\/openid-connect\/auth/, {
      timeout: 15_000,
    });
    await expect(
      page.getByRole("heading", { name: /^sign in to (your account|eMhare)$/i }),
    ).toBeVisible();
    expect(pageErrors).toEqual([]);
  });
});

const staffProfile = {
  user: {
    id: "00000000-0000-4000-8000-000000000001",
    keycloakUserId: "staff-session-test",
    username: "staff-session-test",
    email: "staff-session@example.test",
    displayName: "Session Test Staff",
    status: "ACTIVE",
  },
  realmRoles: ["system-admin"],
  roleAssignments: [],
  effectivePermissionCodes: [],
  operationalAccess: true,
};

async function mockStaffSession(page: Page, profileStatus: () => number = () => 200) {
  await page.route("**/api/**", (route) => route.fulfill({ json: [] }));
  await page.route("**/api/core/me", (route) =>
    route.fulfill({ status: profileStatus(), json: staffProfile }),
  );
  await installStaffSession(page, staffProfile.user.keycloakUserId, staffProfile.user.email);
}

test("signs out directly from the staff header after notifications", async ({ page }) => {
  await mockStaffSession(page);
  const logoutUrl = `${issuer}/protocol/openid-connect/logout`;
  await page.route("**/.well-known/openid-configuration", (route) =>
    route.fulfill({ json: { issuer, end_session_endpoint: logoutUrl } }),
  );
  await page.route("**/protocol/openid-connect/logout?**", (route) =>
    route.fulfill({ status: 302, headers: { Location: new URL("/", page.url()).href } }),
  );
  await page.goto("/operations");
  const header = page
    .locator("header")
    .filter({ has: page.getByRole("button", { name: "Notifications" }) });
  await expect(header.getByRole("button", { name: "Sign out" })).toBeVisible();
  await expect(header.getByRole("button", { name: "Search" })).toHaveCount(0);
  await header.getByRole("button", { name: "Notifications" }).focus();
  await page.keyboard.press("Tab");
  await expect(header.getByRole("button", { name: "Sign out" })).toBeFocused();
  const logout = page.waitForRequest((request) => request.url().startsWith(logoutUrl));
  await page.keyboard.press("Enter");
  expect(new URL((await logout).url()).searchParams.get("id_token_hint")).toBe(
    "staff-session-fixture",
  );
  await expect(page.getByRole("heading", { name: "You’re signed out" })).toBeVisible();
});

test("keeps an explicitly signed-out staff portal signed out even with an existing SSO session", async ({
  page,
  isMobile,
}) => {
  await mockStaffSession(page);
  await page.route("**/protocol/openid-connect/logout?**", (route) =>
    route.fulfill({ status: 302, headers: { Location: new URL("/", page.url()).href } }),
  );
  const authorizationCalls: URL[] = [];
  await page.route("**/protocol/openid-connect/auth?**", (route) => {
    authorizationCalls.push(new URL(route.request().url()));
    return route.fulfill({ contentType: "text/html", body: "<h1>Keycloak sign-in</h1>" });
  });

  await page.goto("/operations");
  if (isMobile) await page.getByRole("button", { name: "Open sidebar" }).click();
  await page.getByRole("button", { name: "Session Test Staff" }).click();
  await page.getByRole("menuitem", { name: "Sign out" }).click();
  await expect(page).toHaveURL(/\/auth\/signed-out/);
  await expect(page.getByRole("heading", { name: "You’re signed out" })).toBeVisible();

  await page.goto("/operations/core");
  await expect(page.getByRole("heading", { name: "You’re signed out" })).toBeVisible();
  expect(authorizationCalls).toEqual([]);

  await page.getByRole("button", { name: "Sign in", exact: true }).click();
  await expect(page.getByRole("heading", { name: "Keycloak sign-in" })).toBeVisible();
  expect(authorizationCalls).toHaveLength(1);
  expect(authorizationCalls[0]?.searchParams.get("prompt")).toBe("login");
  expect(authorizationCalls[0]?.searchParams.get("redirect_uri")).toContain("/auth/callback");
});

test("recovers in the staff portal when an idle access check gets a 401", async ({ page }) => {
  let profileStatus = 200;
  await page.clock.install();
  await mockStaffSession(page, () => profileStatus);
  await page.route("**/protocol/openid-connect/auth?**", (route) =>
    route.fulfill({ contentType: "text/html", body: "<h1>Staff sign-in recovery</h1>" }),
  );

  await page.goto("/operations");
  await expect(page.getByRole("heading", { name: "Operations", exact: true })).toBeVisible();
  profileStatus = 401;
  await page.clock.runFor(121_000);

  await expect(page.getByRole("heading", { name: "Staff sign-in recovery" })).toBeVisible();
  const recoveryUrl = new URL(page.url());
  expect(recoveryUrl.searchParams.get("redirect_uri")).toBe(
    new URL("/auth/callback", process.env.ADMIN_PORTAL_URL).href,
  );
});
