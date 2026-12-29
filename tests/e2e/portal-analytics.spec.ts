// Author: Tinashe K
import { expect, test } from "@playwright/test";
import { installStaffSession } from "./support/staff-session-fixture";

const origin = process.env.EMHARE_ANALYTICS_TEST_ORIGIN;
const project = process.env.VITE_EMHARE_CLARITY_PROJECT_ID;
test.skip(
  !origin || !project,
  "Requires the mounted portal builds with a Clarity project configured.",
);

test("analytics consent applies across portals, including withdrawal", async ({ page }) => {
  const requests: string[] = [];
  await page.route("https://**.clarity.ms/**", (route) => {
    requests.push(route.request().url());
    return route.fulfill({
      contentType: "application/javascript",
      body: "/* intercepted test tag */",
    });
  });
  await page.route("**/api/**", (route) =>
    route.fulfill({
      json: {
        items: [],
        totalElements: 0,
        latestNews: [],
        importantLinks: [],
        urgentNotices: [],
        upcomingEvents: [],
        featuredCampaign: null,
      },
    }),
  );
  const allow = page.getByRole("button", { name: "Allow analytics" });
  const decline = page.getByRole("button", { name: "Decline", exact: true });
  const settings = page.getByRole("button", { name: "Analytics settings" });
  const masked = async () =>
    expect(page.locator("body")).toHaveAttribute("data-clarity-mask", "true");
  await page.goto(origin + "/mhare/");
  await expect(allow).toBeVisible();
  await masked();
  await decline.click();
  await page.goto(origin + "/mhare/applicant/");
  await masked();
  await settings.click();
  expect(requests).toEqual([]);
  await allow.click();
  const tag = "https://www.clarity.ms/tag/" + project;
  await expect.poll(() => requests).toEqual([tag]);
  const id = "00000000-0000-4000-8000-000000000095";
  await installStaffSession(page, id, "registers@example.test");
  await page.route("**/api/core/me", (route) =>
    route.fulfill({
      json: {
        user: { id, keycloakUserId: id, displayName: "Register staff", status: "ACTIVE" },
        realmRoles: [],
        roleAssignments: [],
        effectivePermissionCodes: ["ADMISSIONS_APPLICATION_REVIEW"],
        operationalAccess: true,
      },
    }),
  );
  await page.goto(origin + "/mhare/staff/operations");
  await masked();
  await expect.poll(() => requests).toEqual([tag, tag]);
  await page.getByRole("button", { name: "Register staff", exact: true }).click();
  await page.getByRole("menuitem", { name: "Analytics settings" }).click();
  await decline.click();
  await page.goto(origin + "/mhare/");
  await expect(settings).toBeAttached();
  expect(requests).toEqual([tag, tag]);
});
