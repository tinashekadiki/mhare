import { academicPageRoute, fulfillAcademicPage } from "./academic-page-route";
// Author: Tinashe K
import { expect, test, type Page } from "@playwright/test";
import { installStaffSession } from "./support/staff-session-fixture";

const applicantUrl = process.env.APPLICANT_PORTAL_URL ?? "http://localhost:3001";
const studentUrl = process.env.STUDENT_PORTAL_URL ?? "http://localhost:3002";
const dashboardNavy = "rgb(8, 47, 102)";
const workspaceCanvas = "rgb(244, 247, 251)";

async function installPortalProfile(page: Page, role: string, realmRoles: string[] = [role]) {
  const profileId = `operations-style-${role}`;
  await page.route("**/api/**", (route) => route.fulfill({ json: [] }));
  await installStaffSession(page, profileId, `operations-style-${role}@example.test`);
  await page.route("**/api/core/me", (route) =>
    route.fulfill({
      json: {
        user: { id: profileId, displayName: `Operations style ${role}` },
        realmRoles,
        roleAssignments: [],
        effectivePermissionCodes: [],
        operationalAccess: role === "staff",
      },
    }),
  );
}

test("staff workspaces carry the Operations canvas and register treatment", async ({
  page,
}, testInfo) => {
  await installPortalProfile(page, "staff", ["system-admin"]);
  await page.route(academicPageRoute, (route) =>
    fulfillAcademicPage(route, { json: { academicPeriods: [], academicYears: [] } }),
  );
  await page.route("**/api/admissions/work-items?**", (route) =>
    route.fulfill({ json: { content: [], totalElements: 0, totalPages: 0 } }),
  );

  await page.goto("/operations");
  const pulse = page.getByRole("region", { name: "Institution pulse" });
  await expect(pulse).toHaveCSS("background-color", dashboardNavy, { timeout: 20_000 });
  await page.goto("/operations/admissions");
  const controls = page.getByRole("region", { name: "Admissions controls" });
  await expect(controls).toHaveCSS("background-color", "rgb(255, 255, 255)");
  await expect(page.locator("[data-emhare-workspace]")).toHaveCSS(
    "background-color",
    workspaceCanvas,
  );
  await expect(
    page.getByRole("columnheader").getByRole("button", { name: "Sort by Stage", exact: true }),
  ).toBeVisible();
  await expect(page.getByText("No applicant cases match these filters.")).toBeVisible();
  await expect(page.getByText("Admissions unavailable", { exact: true })).toHaveCount(0);
  await expect(controls.getByRole("combobox", { name: "Stage" })).toBeEnabled();
  await page.screenshot({ path: testInfo.outputPath("staff-register.png") });
});

test("applicant entry and the navy public portal bar retain UZ colours", async ({
  page,
}, testInfo) => {
  await page.route("**/api/communications/public/home", (route) =>
    route.fulfill({
      json: {
        urgentNotices: [],
        importantLinks: [],
        featuredCampaign: null,
        upcomingEvents: [],
        latestNews: [],
      },
    }),
  );
  await page.goto(applicantUrl);
  const continuation = page.getByRole("region", { name: "Apply to the University of Zimbabwe" });
  await expect(continuation.getByTestId("create-applicant-account")).toHaveCSS(
    "background-color",
    "rgb(0, 31, 110)",
  );
  await expect(continuation.getByTestId("applicant-sign-in")).toBeVisible();
  await expect(page.getByRole("region", { name: "Before you apply" })).toHaveCSS(
    "background-color",
    "rgb(255, 255, 255)",
  );

  await page.screenshot({ path: testInfo.outputPath("applicant-entry.png") });
  await page.goto(studentUrl);
  const gateway = page.getByRole("navigation", { name: "Portals" });
  await expect(gateway).toHaveCSS("background-color", "rgb(0, 31, 110)");
  await expect(gateway).toHaveCSS("border-bottom-color", "rgb(203, 146, 14)");
  for (const portal of ["Student", "Applicant", "Staff"]) {
    await expect(gateway.getByRole("link", { name: new RegExp(portal, "i") })).toBeVisible();
  }
  await expect
    .poll(() => page.evaluate(() => document.documentElement.scrollWidth - innerWidth))
    .toBeLessThanOrEqual(1);
  await page.screenshot({ path: testInfo.outputPath("student-gateway.png") });
});

test("signed-in applicant workspace retains its primary action", async ({ page }, testInfo) => {
  await installPortalProfile(page, "applicant");
  for (const register of ["myApplications", "myOffers"]) {
    await page.route("**/api/admissions/registers/" + register + "?**", (route) =>
      route.fulfill({ json: { items: [], totalElements: 0 } }),
    );
  }
  await page.goto(applicantUrl);
  await expect(page.getByRole("heading", { name: "Operations style applicant" })).toBeVisible({
    timeout: 20_000,
  });
  await expect(page.getByRole("link", { name: "Start application", exact: true })).toHaveAttribute(
    "href",
    "/applications/new",
  );
  await expect(page.locator("body")).toHaveCSS("background-color", workspaceCanvas);
  await page.screenshot({ path: testInfo.outputPath("applicant-workspace.png") });
});

test("student workspace lists verified Finance methods and preserves Module navigation", async ({
  page: studentPage,
}, testInfo) => {
  await installPortalProfile(studentPage, "student");
  await studentPage.route("**/api/student-records/registrations/mine?**", (route) =>
    route.fulfill({
      json: {
        items: [],
        totalElements: 0,
        counts: { CONFIRMED: 0 },
        context: { periods: [], latestConfirmed: null, confirmedCredits: 0 },
      },
    }),
  );
  await studentPage.route("**/api/documents/uploads?**", (route) =>
    route.fulfill({ json: { items: [], totalElements: 0 } }),
  );
  await studentPage.route("**/api/student-records/me", (route) =>
    route.fulfill({
      json: {
        id: "example-student",
        studentNumber: "STU-123",
        firstName: "Sample",
        lastName: "Student",
        primaryEmail: "sample@example.test",
        status: "ACTIVE",
        programmeEnrolments: [],
      },
    }),
  );
  await studentPage.route(academicPageRoute, (route) =>
    fulfillAcademicPage(route, { json: { academicPeriods: [], academicYears: [] } }),
  );
  await studentPage.goto(studentUrl.replace(/\/$/, "") + "/student");
  await expect(
    studentPage.getByRole("heading", { name: "Student workspace", exact: true }),
  ).toBeVisible({
    timeout: 20_000,
  });
  await expect(
    studentPage.getByRole("main").getByText("STU-123", { exact: true }).first(),
  ).toBeVisible();
  await expect(
    studentPage.getByRole("button", { name: "Start registration", exact: true }),
  ).toBeVisible();
  await expect(studentPage.locator("body")).toHaveCSS("background-color", workspaceCanvas);
  await studentPage.screenshot({ path: testInfo.outputPath("student-workspace.png") });
  await studentPage.route("**/api/finance/payment-methods", (route) =>
    route.fulfill({
      json: [{ code: "ECOCASH", currencies: ["USD", "ZWG"], logoDocumentId: null }],
    }),
  );
  await studentPage.getByRole("tab", { name: "Payment methods", exact: true }).click();
  const payments = studentPage.getByRole("region", { name: "Online payment methods" });
  await expect(payments).toContainText("EcoCash");
  await expect(payments).toContainText("USD · ZWG");
  await expect(payments).not.toContainText("iVeri");
  const modulesTab = studentPage.getByRole("tab", { name: "My Modules", exact: true });
  await modulesTab.click();
  await expect(modulesTab).toHaveAttribute("aria-selected", "true");
  const tabLabel = modulesTab.getByText("My Modules", { exact: true });
  await expect
    .poll(() => tabLabel.evaluate((element) => element.scrollWidth - element.clientWidth))
    .toBeLessThanOrEqual(1);
});
