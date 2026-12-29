import { academicPageRoute, fulfillAcademicPage } from "./academic-page-route";
// Author: Tinashe K
import { expect, test } from "@playwright/test";
import { installStaffSession } from "./support/staff-session-fixture";

const applicantUrl = process.env.APPLICANT_PORTAL_URL ?? "http://localhost:3001";
const studentUrl = process.env.STUDENT_PORTAL_URL ?? "http://localhost:3002";
const navy = "rgb(8, 47, 102)";

test("operational workspaces use the shared masthead across staff services", async ({ page }) => {
  test.setTimeout(90_000);
  // The sweep checks page chrome. Use real error responses for services without a fixture.
  await page.route("**/api/**", (route) =>
    route.fulfill({ status: 503, json: { detail: "Theme check fixture unavailable" } }),
  );
  await installStaffSession(page, "theme-audit-staff", "theme-audit@example.test");
  await page.route("**/api/core/me", (route) =>
    route.fulfill({
      json: {
        user: {
          id: "theme-audit-staff",
          displayName: "Theme audit staff",
          email: "theme-audit@example.test",
          status: "ACTIVE",
        },
        realmRoles: ["system-admin"],
        roleAssignments: [],
        effectivePermissionCodes: [],
        operationalAccess: true,
      },
    }),
  );
  await page.route(academicPageRoute, (route) =>
    fulfillAcademicPage(route, { json: { academicPeriods: [], academicYears: [] } }),
  );

  for (const route of [
    "core",
    "academic-structure",
    "programmes",
    "modules",
    "curriculum",
    "finance-defaults",
    "admissions-dashboard",
    "finance-accounts",
    "students",
    "assessment-capture",
    "exam-timetables",
    "accommodation",
    "dining",
    "documents",
    "notifications",
    "communications",
    "profile",
    "application-fee-payments",
    "admission-correction-reviews",
  ]) {
    await page.goto("/operations/" + route);
    const masthead = page.locator(".emhare-workspace-masthead").first();
    await expect(masthead, route).toBeVisible({ timeout: 18_000 });
    await expect(masthead, route).toHaveCSS("border-inline-start-color", navy);
    const body = page.locator('#emhare-route-content > [data-slot="root"] > [data-slot="body"]');
    const gutter = await page.evaluate(() =>
      matchMedia("(min-width: 40rem)").matches ? "16px" : "12px",
    );
    await expect(body, route).toHaveCSS("padding-left", gutter);
    await expect(body, route).toHaveCSS("padding-top", gutter);
    await expect(masthead, route).toHaveCSS("padding-top", "10px");
    await expect
      .poll(() => page.evaluate(() => document.documentElement.scrollWidth - innerWidth))
      .toBeLessThanOrEqual(1);
  }
});

test("help, confidential references and signed-out pages share the same visual treatment", async ({
  page,
}) => {
  await installStaffSession(page, "theme-audit-reader", "theme-reader@example.test");
  await page.route("**/api/core/me", (route) =>
    route.fulfill({
      json: {
        user: { id: "theme-audit-reader", displayName: "Theme audit reader" },
        realmRoles: ["applicant", "student"],
        roleAssignments: [],
        effectivePermissionCodes: [],
        operationalAccess: false,
      },
    }),
  );
  await page.route("**/api/documents/business-help/*/catalogue.json", (route) =>
    route.fulfill({ json: [] }),
  );
  for (const portal of [applicantUrl, studentUrl]) {
    await page.goto(portal + "/help");
    const title = page.getByRole("heading", { name: "Business process help", exact: true });
    await expect(title).toBeVisible({ timeout: 18_000 });
    await expect(title.locator("..")).toHaveCSS("background-color", navy);
    await expect(
      page.getByRole("searchbox", { name: "Search processes", exact: true }),
    ).toBeVisible();
  }

  await page.route("**/api/admissions/referee-references/theme-fixture", (route) =>
    route.fulfill({
      json: {
        applicantName: "Sample applicant",
        applicationNumber: "THEME-001",
        applicationTypeName: "Programme application",
        refereeName: "Sample referee",
        refereeOrganisation: "Sample institution",
        status: "OPENED",
        expiresAt: "2030-01-01T00:00:00Z",
        submittedAt: null,
      },
    }),
  );
  await page.goto(applicantUrl + "/references/theme-fixture");
  await expect(page.getByRole("heading", { name: "Confidential reference" })).toBeVisible();
  await expect(page.getByRole("main").locator("header").first()).toHaveCSS(
    "background-color",
    navy,
  );
  await expect(page.getByText("Sample applicant", { exact: true })).toBeVisible();

  await page.goto(applicantUrl + "/auth/signed-out");
  await expect(page.getByRole("heading", { name: "You’re signed out" })).toBeVisible();
  await expect(page.getByRole("button", { name: "Sign in", exact: true })).toBeVisible();
});
