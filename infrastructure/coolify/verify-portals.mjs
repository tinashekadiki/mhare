// Author: Tinashe K
// Read-only acceptance check against the built portals. No account is required.
import assert from "node:assert/strict";
import { chromium } from "playwright";

const mount = new URL(process.argv[2] ?? "https://events.uz.ac.zw/mhare/");
const issuer = process.env.EMHARE_OIDC_ISSUER ?? "https://egate.uz.ac.zw/realms/emhare";
const browser = await chromium.launch({ executablePath: process.env.CHROMIUM_EXECUTABLE });
try {
  const page = await browser.newPage();
  const escapedPaths = new Set();
  page.on("request", (request) => {
    const url = new URL(request.url());
    if (url.origin === mount.origin && !url.pathname.startsWith(mount.pathname)) {
      escapedPaths.add(url.pathname);
    }
  });
  assert.equal((await page.request.get(new URL("healthz", mount).href)).status(), 200);
  const homeRequest = page.waitForResponse(new URL("api/communications/public/home", mount).href);
  await page.goto(mount.href);
  assert.equal((await homeRequest).status(), 200);
  for (const portal of ["applicant", "student", "staff"]) {
    const fragment = portal === "applicant" ? "" : "#sign-in";
    const link = page.locator(`a[href="${mount.pathname}${portal}${fragment}"]`).first();
    await link.waitFor();
  }
  const discovery = await page.request.get(issuer + "/.well-known/openid-configuration");
  assert.equal(discovery.status(), 200);
  const metadata = await discovery.json();
  assert.equal(metadata.issuer, issuer);
  // Inspect each browser-generated authorization request before it leaves for Keycloak.
  await page.route(metadata.authorization_endpoint + "**", (route) =>
    route.fulfill({
      status: 200,
      contentType: "text/plain",
      body: "Authorization request received",
    }),
  );
  for (const [entry, callback] of [
    ["student", "auth/callback"],
    ["staff/operations", "staff/auth/callback"],
    ["applicant/", "applicant/auth/callback"],
  ]) {
    const authorization = page.waitForRequest(
      (req) => req.url().split("?")[0] === metadata.authorization_endpoint,
    );
    await page.goto(new URL(entry, mount).href);
    if (entry.startsWith("applicant/")) await page.getByTestId("applicant-sign-in").click();
    const parameters = new URL((await authorization).url()).searchParams;
    assert.equal(parameters.get("client_id"), process.env.EMHARE_WEB_CLIENT_ID ?? "emhare-web");
    assert.equal(parameters.get("redirect_uri"), new URL(callback, mount).href);
    assert.equal(parameters.get("code_challenge_method"), "S256");
    assert.ok(parameters.get("code_challenge"));
    await page.waitForURL(metadata.authorization_endpoint + "**");
  }
  assert.deepEqual([...escapedPaths], []);
  const staff = await browser.newPage({ serviceWorkers: "block" });
  await staff.setViewportSize({ width: 1920, height: 1080 });
  const clientId = process.env.EMHARE_WEB_CLIENT_ID ?? "emhare-web";
  await staff.addInitScript(
    ({ issuer, clientId }) => {
      localStorage.setItem(
        `oidc.user:${issuer}:${clientId}`,
        JSON.stringify({
          access_token: "portal-routing-fixture",
          token_type: "Bearer",
          expires_at: Math.floor(Date.now() / 1000) + 3600,
          profile: { sub: "portal-routing-fixture" },
        }),
      );
    },
    { issuer, clientId },
  );
  const authenticatedPaths = new Set();
  await staff.route("**/*", async (route) => {
    const request = route.request();
    if (request.headers().authorization !== "Bearer portal-routing-fixture")
      return route.continue();
    const url = new URL(request.url());
    authenticatedPaths.add(url.origin + url.pathname);
    if (url.pathname.endsWith("/api/core/me")) {
      return route.fulfill({
        json: {
          user: { displayName: "System Admin" },
          roleAssignments: [],
          operationalAccess: true,
          effectivePermissionCodes: [],
          realmRoles: [],
        },
      });
    }
    return route.fulfill({ status: 403, json: { detail: "No fixture permissions" } });
  });
  const profileRequest = staff.waitForRequest((request) =>
    new URL(request.url()).pathname.endsWith("/api/core/me"),
  );
  const [requestedProfile] = await Promise.all([
    profileRequest,
    staff.goto(new URL("staff/", mount).href, { waitUntil: "domcontentloaded" }),
  ]);
  assert.equal(requestedProfile.url(), new URL("api/core/me", mount).href);
  await staff
    .getByRole("heading", { name: "Operations", exact: true })
    .first()
    .waitFor({ state: "attached" });
  const operations = staff.getByRole("link", { name: "Operations", exact: true }).first();
  const account = staff.getByRole("button", { name: "System Admin", exact: true });
  for (const [accountSlot, navigationSlot] of [
    ["leadingIcon", "linkLeadingIcon"],
    ["label", "linkLabel"],
  ]) {
    const accountBox = await account.locator(`[data-slot="${accountSlot}"]`).boundingBox();
    const navigationBox = await operations.locator(`[data-slot="${navigationSlot}"]`).boundingBox();
    assert.equal(accountBox.x, navigationBox.x, `Sidebar account ${accountSlot} alignment`);
  }
  for (const url of authenticatedPaths) assert.ok(url.startsWith(new URL("api/", mount).href), url);
  console.log(
    "Public home, API, portal links, three PKCE callbacks and mounted staff API requests passed.",
  );
} finally {
  await browser.close();
}
