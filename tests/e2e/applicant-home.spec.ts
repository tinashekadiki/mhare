// Author: Tinashe K
import { expect, test } from "@playwright/test";

const applicantPortalUrl = process.env.APPLICANT_PORTAL_URL ?? "http://localhost:3001";
const issuer =
  process.env.NUXT_PUBLIC_OIDC_ISSUER ??
  process.env.VITE_EMHARE_OIDC_ISSUER ??
  "http://localhost:8099/realms/emhare";
const clientId =
  process.env.NUXT_PUBLIC_OIDC_CLIENT_ID ?? process.env.VITE_EMHARE_OIDC_CLIENT_ID ?? "emhare-web";

test("applicants can start an application or sign out directly without list controls", async ({
  page,
}) => {
  await signInFixture(page);
  await page.route("**/api/admissions/registers/my{Applications,Offers}?**", (route) =>
    route.fulfill({ json: { items: [], totalElements: 0 } }),
  );
  const logoutEndpoint = issuer + "/protocol/openid-connect/logout";
  await page.route(issuer + "/.well-known/openid-configuration", (route) =>
    route.fulfill({ json: { issuer, end_session_endpoint: logoutEndpoint } }),
  );
  await page.route(logoutEndpoint + "**", (route) => route.fulfill({ body: "Signed out" }));

  await page.goto(applicantPortalUrl);
  await expect(page.getByText("No applications yet")).toBeVisible();
  await expect(page.getByRole("link", { name: "Start application" })).toBeVisible();
  await expect(page.getByRole("searchbox")).toHaveCount(0);
  await expect(page.getByRole("combobox")).toHaveCount(0);
  await expect(page.getByRole("button", { name: "Reverse applications order" })).toHaveCount(0);
  const signOut = page.locator("header").getByRole("button", { name: "Sign out" });
  await expect(signOut).toBeVisible();
  await signOut.click();
  await expect(page).toHaveURL((url) => url.origin + url.pathname === logoutEndpoint);
});

async function signInFixture(page: import("@playwright/test").Page) {
  await page.addInitScript((key) => {
    localStorage.setItem(
      key,
      JSON.stringify({
        id_token: "applicant-fixture",
        access_token: "applicant-fixture",
        token_type: "Bearer",
        profile: { sub: "applicant", name: "Applicant Example" },
        expires_at: Math.floor(Date.now() / 1000) + 3600,
      }),
    );
  }, `oidc.user:${issuer}:${clientId}`);
  await page.route("**/api/core/me", (route) =>
    route.fulfill({
      json: {
        user: { id: "applicant", displayName: "Applicant Example" },
        portalAccess: "APPLICANT",
        roleAssignments: [],
      },
    }),
  );
}

test("a failed application list shows the support reference returned by the edge", async ({
  page,
}) => {
  await signInFixture(page);
  await page.route("**/api/admissions/registers/myOffers?**", (route) =>
    route.fulfill({ json: { items: [], totalElements: 0 } }),
  );
  await page.route("**/api/admissions/registers/myApplications?**", (route) =>
    route.fulfill({
      status: 503,
      headers: {
        "X-Correlation-ID": "support-home-503",
        "Access-Control-Expose-Headers": "X-Correlation-ID",
      },
      json: { detail: "Unable to load applications." },
    }),
  );
  await page.goto(applicantPortalUrl);
  await expect(
    page.getByText("Unable to load applications. Support reference support-home-503"),
  ).toBeVisible();
});

for (const newTab of [false, true]) {
  test(`password setup returns a signed-out applicant to applications in ${newTab ? "a new tab" : "the original tab"}`, async ({
    page,
    context,
  }) => {
    const authorizationEndpoint = issuer + "/protocol/openid-connect/auth";
    const tokenEndpoint = issuer + "/protocol/openid-connect/token";
    await context.route(issuer + "/.well-known/openid-configuration", (route) =>
      route.fulfill({
        json: {
          issuer,
          authorization_endpoint: authorizationEndpoint,
          token_endpoint: tokenEndpoint,
        },
      }),
    );
    await context.route(authorizationEndpoint + "?**", (route) =>
      route.fulfill({ contentType: "text/html", body: "<h1>Set password</h1>" }),
    );
    let exchanges = 0;
    await context.route(tokenEndpoint, (route) => {
      exchanges++;
      const claims = {
        sub: "applicant",
        iss: issuer,
        aud: clientId,
        exp: Math.floor(Date.now() / 1000) + 300,
      };
      return route.fulfill({
        json: {
          id_token:
            "fixture." + Buffer.from(JSON.stringify(claims)).toString("base64url") + ".fixture",
          access_token: "applicant-fixture",
          token_type: "Bearer",
          expires_in: 300,
        },
      });
    });
    await context.route("**/api/core/me", (route) =>
      route.fulfill({
        json: {
          user: { id: "applicant", displayName: "Applicant Example" },
          portalAccess: "APPLICANT",
          roleAssignments: [],
        },
      }),
    );
    await context.route("**/api/admissions/registers/my{Applications,Offers}?**", (route) =>
      route.fulfill({ json: { items: [], totalElements: 0 } }),
    );
    await page.goto(applicantPortalUrl);
    await page.evaluate(() => localStorage.setItem("emhare:explicitSignOut", "previous-logout"));
    await page.reload();
    await page.getByTestId("create-applicant-account").click();
    await page.waitForURL(authorizationEndpoint + "?**");
    const params = new URL(page.url()).searchParams;
    expect(params.get("prompt")).toBe("create");
    const callback = new URL(params.get("redirect_uri")!);
    callback.searchParams.set("state", params.get("state")!);
    if (newTab) {
      // eGate can expire the waiting tab while the email link completes in another.
      const expired = new URL(callback);
      expired.searchParams.set("error", "temporarily_unavailable");
      expired.searchParams.set("error_description", "authentication_expired");
      await page.goto(expired.href);
      await expect(page.getByTestId("applicant-sign-in")).toBeVisible();
      expect(exchanges).toBe(0);
    }
    callback.searchParams.set("code", "registration-fixture");
    const returningPage = newTab ? await context.newPage() : page;
    await returningPage.goto(callback.href);
    await expect(returningPage.getByRole("link", { name: "Start application" })).toBeVisible();
    expect(exchanges).toBe(1);
    expect(
      await returningPage.evaluate(() => localStorage.getItem("emhare:explicitSignOut")),
    ).toBeNull();
  });
}
