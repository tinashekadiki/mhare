// Author: Tinashe K
import { expect, test } from "@playwright/test";
import { installStaffSession } from "./support/staff-session-fixture";
import { academicPageRoute, fulfillAcademicPage } from "./academic-page-route";

test("export a saved report and download it after leaving the workspace", async ({ page }) => {
  const account = "00000000-0000-4000-8000-000000000073";
  await page.route("**/api/**", (route) => route.fulfill({ json: [] }));
  await installStaffSession(page, account, "report-officer@example.test");
  await page.route("**/api/core/me", (route) =>
    route.fulfill({
      json: {
        user: { id: account, displayName: "Report officer", status: "ACTIVE" },
        realmRoles: [],
        roleAssignments: [],
        operationalAccess: true,
        effectivePermissionCodes: [
          "ADMISSIONS_REPORT_APPLICATION_DEMAND_READ",
          "ADMISSIONS_REPORT_EXPORT",
          "ACADEMIC_SETUP_UNIT_READ",
        ],
      },
    }),
  );
  await page.route(academicPageRoute, (route) =>
    fulfillAcademicPage(route, {
      json: { academicUnits: [], academicUnitTypes: [], academicPeriods: [] },
    }),
  );
  await page.route("**/api/admissions/reports/catalogue", (route) => route.fulfill({ json: [] }));
  const id = "00000000-0000-4000-8000-000000000011";
  const fileId = "00000000-0000-4000-8000-000000000012";
  const report = {
    id,
    reportCode: "APPLICATION_DEMAND",
    label: "Programme demand",
    state: "SUCCEEDED",
    createdAt: "2026-12-20T11:30:00Z",
  };
  const reportBase = "**/api/admissions/reports/APPLICATION_DEMAND/jobs/";
  let queued = 0,
    downloads = 0,
    complete = false;
  await page.route("**/api/admissions/reports/jobs?**", (route) => {
    const items = [report];
    if (queued)
      items.unshift({
        ...report,
        id: fileId,
        state: complete ? "SUCCEEDED" : "RUNNING",
        createdAt: "2026-12-20T11:31:00Z",
        ...{ format: "PDF", filename: complete ? "demand.pdf" : null },
      });
    return route.fulfill({
      json: { items, totalElements: items.length, activeCount: queued && !complete ? 1 : 0 },
    });
  });
  await page.route(reportBase + id + "/exports?format=pdf", (route) => {
    expect(route.request().method()).toBe("POST");
    queued++;
    return route.fulfill({ status: 202, json: { id: fileId, state: "QUEUED" } });
  });
  await page.route(reportBase + fileId + "/file", (route) => {
    downloads++;
    return route.fulfill({ contentType: "application/pdf", body: "%PDF-1.4\n%%EOF" });
  });
  await page.goto("/operations/admissions-reports");
  const tasks = page.getByRole("button", { name: /Background tasks,/ });
  await tasks.click({ timeout: 30000 });
  const panel = page.getByRole("dialog", { name: "Background tasks" });
  await panel.getByRole("button", { name: "Export Programme demand as PDF" }).click();
  await expect(
    panel.getByRole("progressbar", { name: "Progress for Programme demand" }),
  ).toBeVisible();
  await page.goto("/operations/academic-structure");
  await expect(page.getByRole("button", { name: "Background tasks, 1 active" })).toBeVisible();
  complete = true;
  await page.reload();
  await tasks.click();
  const download = panel.getByRole("button", { name: "Download demand.pdf" });
  await expect(download).toBeVisible();
  expect(downloads).toBe(0);
  const file = page.waitForEvent("download");
  await download.click();
  expect((await file).suggestedFilename()).toBe("demand.pdf");
  expect(queued).toBe(1);
  expect(downloads).toBe(1);
});
