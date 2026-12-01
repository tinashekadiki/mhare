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
    const link = page.locator(`a[href="${mount.pathname}${portal}"]`).first();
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
    ["applicant/applications/new", "applicant/auth/callback"],
  ]) {
    const authorization = page.waitForRequest(
      (req) => req.url().split("?")[0] === metadata.authorization_endpoint,
    );
    await page.goto(new URL(entry, mount).href);
    if (entry.startsWith("applicant/"))
      await page.getByRole("button", { name: "Sign in", exact: true }).click();
    const parameters = new URL((await authorization).url()).searchParams;
    assert.equal(parameters.get("client_id"), process.env.EMHARE_WEB_CLIENT_ID ?? "emhare-web");
    assert.equal(parameters.get("redirect_uri"), new URL(callback, mount).href);
    assert.equal(parameters.get("code_challenge_method"), "S256");
    assert.ok(parameters.get("code_challenge"));
    await page.waitForURL(metadata.authorization_endpoint + "**");
  }
  assert.deepEqual([...escapedPaths], []);
  console.log("Public home, API, portal links and three PKCE callback requests passed.");
} finally {
  await browser.close();
}
