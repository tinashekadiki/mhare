// Author: Tinashe K
import { test, expect } from "@playwright/test";
import { installStaffSession } from "./support/staff-session-fixture";
import { academicPageRoute, fulfillAcademicPage } from "./academic-page-route";

test("Admissions staff can add related intake columns, reload and restore the default list", async ({
  page,
}) => {
  const uid = "00000000-0000-4000-8000-000000000095";
  const intake = "00000000-0000-4000-8000-000000000041";
  await installStaffSession(page, uid, "staff@example.test");
  await page.route("**/api/core/me", (route) =>
    route.fulfill({
      json: {
        user: { id: uid, keycloakUserId: uid, displayName: "Staff", status: "ACTIVE" },
        realmRoles: [],
        roleAssignments: [],
        effectivePermissionCodes: ["ADMISSIONS_APPLICATION_REVIEW"],
        operationalAccess: true,
      },
    }),
  );
  await page.route(academicPageRoute, (route) =>
    fulfillAcademicPage(route, { json: { academicYears: [], academicPeriods: [], intakes: [] } }),
  );
  const lookups: string[] = [];
  await page.route("**/api/academic/lookups/intakes?*", (route) => {
    const ids = new URL(route.request().url()).searchParams.get("ids");
    if (ids) lookups.push(ids);
    return route.fulfill({
      json: {
        items: ids ? [{ id: intake, name: "August 2027", status: "OPEN" }] : [],
        totalElements: ids ? 1 : 0,
      },
    });
  });
  const content = [1, 2].map((index) => ({
    applicationId: String(index),
    applicantName: "Candidate " + index,
    applicationNumber: "A270000" + index,
    applicantNumber: "A1000" + index,
    stage: "VERIFICATION",
    blockers: [],
    outcome: "SUBMITTED",
    paymentState: "NOT_REQUIRED",
    lastActivityAt: "2026-01-01",
    intakeCode: "AUG27",
    intakeId: intake,
  }));
  await page.route("**/api/admissions/work-items?*", (route) =>
    route.fulfill({ json: { content, totalElements: 2, totalPages: 1, page: 0, size: 25 } }),
  );
  await page.goto(
    (process.env.ADMIN_PORTAL_URL ?? "http://localhost:3100") + "/operations/admissions",
  );
  const table = page.locator("table").filter({ hasText: "Candidate 1" }).first();
  const picker = page.getByRole("button", { name: "Columns", exact: true });
  await expect(table).toBeVisible();
  expect(lookups).toHaveLength(0);
  await picker.click();
  await page.getByRole("searchbox", { name: "Find columns" }).fill("Intake name");
  await page.getByRole("checkbox", { name: "Intake name", exact: true }).check();
  await page.keyboard.press("Escape");
  await expect(table.getByText("August 2027", { exact: true })).toHaveCount(2);
  expect(lookups).toEqual([intake]);
  await page.reload();
  await expect(table.getByText("August 2027", { exact: true })).toHaveCount(2);
  await picker.click();
  await page.getByRole("button", { name: "Reset to defaults" }).click();
  await page.keyboard.press("Escape");
  await expect(table.getByText("August 2027", { exact: true })).toHaveCount(0);
  await expect(table.getByText("Candidate 2", { exact: true })).toBeVisible();
});
