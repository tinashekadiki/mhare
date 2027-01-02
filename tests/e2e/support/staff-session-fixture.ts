// Author: Tinashe K
import type { Page } from "@playwright/test";

export async function installStaffSession(page: Page, userId: string, email: string) {
  await page.route("**/api/*/approval-tasks?**", (route) =>
    route.fulfill({ json: { items: [], totalElements: 0, pendingCount: 0 } }),
  );
  // The staff shell fetches its inbox on every page. This fixture has no server-issued token.
  await page.route("**/api/notifications/my-inbox/unread-count", (route) =>
    route.fulfill({ json: 0 }),
  );
  await page.route("**/api/notifications/my-inbox?**", (route) =>
    route.fulfill({ json: { items: [], totalElements: 0 } }),
  );
  // The staff shell also polls the signed-in user's import and report queues.
  for (const path of ["academic/catalogue-imports", "admissions/reports"]) {
    await page.route("**/api/" + path + "/jobs?**", (route) =>
      route.fulfill({ json: { items: [], totalElements: 0, activeCount: 0 } }),
    );
  }
  await page.route("**/api/reports/runs/tables/catalogue", (route) => route.fulfill({ json: {} }));
  for (const path of ["reports", "admissions/reports"]) {
    await page.route("**/api/" + path + "/runs?**", (route) =>
      route.fulfill({ json: { items: [], totalElements: 0, activeCount: 0 } }),
    );
  }
  const issuer =
    process.env.NUXT_PUBLIC_OIDC_ISSUER ??
    process.env.VITE_EMHARE_OIDC_ISSUER ??
    "http://localhost:8099/realms/emhare";
  const clientId =
    process.env.NUXT_PUBLIC_OIDC_CLIENT_ID ??
    process.env.VITE_EMHARE_OIDC_CLIENT_ID ??
    "emhare-web";
  await page.addInitScript(
    ({ storageKey, userId, email }) => {
      localStorage.setItem(
        storageKey,
        JSON.stringify({
          id_token: "staff-session-fixture",
          access_token: "staff-session-fixture",
          token_type: "Bearer",
          scope: "openid profile email",
          profile: { sub: userId, email },
          expires_at: Math.floor(Date.now() / 1000) + 3600,
        }),
      );
    },
    { storageKey: `oidc.user:${issuer}:${clientId}`, userId, email },
  );
}
