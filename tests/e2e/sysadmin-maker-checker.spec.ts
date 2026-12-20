// Author: Tinashe K
import { expect, test, type Page } from "@playwright/test";

const maker = "00000000-0000-4000-8000-000000000001";
const subject = "00000000-0000-4000-8000-000000000002";
const approval = {
  id: "00000000-0000-4000-8000-000000000003",
  requestedByUserId: subject,
  targetType: "ROLE_VERSION",
  actionCode: "PUBLISH",
  requestedAt: "2026-12-03T08:00:00Z",
  requestSnapshot: { role: "Registry test role" },
};

async function openOwnRequest(page: Page, sysadmin: boolean) {
  await page.addInitScript(
    ({ subject, issuer }) => {
      localStorage.setItem(
        `oidc.user:${issuer}:emhare-web`,
        JSON.stringify({
          access_token: "portal-test-session",
          token_type: "Bearer",
          scope: "openid profile email",
          profile: { sub: subject, name: "Workflow checker" },
          expires_at: Math.floor(Date.now() / 1000) + 3600,
        }),
      );
    },
    {
      subject,
      issuer: process.env.NUXT_PUBLIC_OIDC_ISSUER ?? "http://localhost:8099/realms/emhare",
    },
  );
  await page.route("**/api/**", (route) => route.fulfill({ json: [] }));
  await page.route("**/api/core/me", (route) =>
    route.fulfill({
      json: {
        user: {
          id: maker,
          keycloakUserId: subject,
          username: "checker",
          displayName: "Workflow checker",
          status: "ACTIVE",
        },
        realmRoles: sysadmin ? ["system-admin"] : [],
        effectivePermissionCodes: ["CORE_AUTHORIZATION_APPROVE"],
        roleAssignments: [],
        operationalAccess: true,
      },
    }),
  );
  await page.route("**/api/core/registers/*?**", (route) =>
    route.fulfill({ json: { items: [], totalElements: 0 } }),
  );
  await page.route("**/api/core/registers/authorisationApprovals?**", (route) =>
    route.fulfill({ json: { items: [approval], totalElements: 1 } }),
  );
  await page.goto("/operations/authorization");
  await page.getByRole("tab", { name: /Approvals/ }).click();
  await expect(page.getByText(/Registry test role/)).toBeVisible();
}

for (const approved of [true, false]) {
  test(`a Sysadmin can ${approved ? "approve" : "reject"} their own request`, async ({ page }) => {
    const label = approved ? "Approve" : "Reject";
    await openOwnRequest(page, true);
    const decisionUrl = "**/api/core/authorization/approvals/*/decision";
    await page.route(decisionUrl, (route) =>
      route.fulfill({ json: { ...approval, status: approved ? "APPROVED" : "REJECTED" } }),
    );
    await page.getByRole("button", { name: label, exact: true }).click();
    await expect(page.getByText(/recorded as a Sysadmin override/)).toBeVisible();
    const posted = page.waitForRequest(decisionUrl);
    await page.getByRole("button", { name: label + " change", exact: true }).click();
    expect((await posted).postDataJSON()).toEqual({
      approved,
      comment: "Sysadmin decision on own authorization request.",
    });
  });
}

test("an ordinary checker cannot decide their own request", async ({ page }) => {
  await openOwnRequest(page, false);
  await expect(page.getByRole("button", { name: "Approve", exact: true })).toBeDisabled();
  await expect(page.getByRole("button", { name: "Reject", exact: true })).toBeDisabled();
});
