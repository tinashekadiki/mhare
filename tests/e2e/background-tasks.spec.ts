// Author: Tinashe K
import { expect, test } from "@playwright/test";
import { installStaffSession } from "./support/staff-session-fixture";
import { reportRun, reportId, verifyDownload } from "./support/report-run";
test("Finance generates once, opens from Tasks, previews and downloads in all formats", async ({
  page,
}) => {
  const id = "00000000-0000-4000-8000-000000000073";
  await page.route("**/api/**", (route) =>
    route.fulfill({ json: { items: [], totalElements: 0, activeCount: 0 } }),
  );
  await installStaffSession(page, id, "finance@example.test");
  await page.route("**/api/core/me", (route) =>
    route.fulfill({
      json: {
        user: { id, displayName: "Finance", status: "ACTIVE" },
        realmRoles: [],
        roleAssignments: [],
        operationalAccess: true,
        effectivePermissionCodes: ["FINANCE_STUDENT_ACCOUNT_READ"],
      },
    }),
  );
  let running = true;
  const count = await reportRun(page, "balances", "student-balances", "reports", (body) =>
    expect(body).toEqual({ search: "R001" }),
  );
  await page.route("**/api/reports/runs/" + reportId, (route) =>
    running
      ? route.fulfill({
          json: {
            id: reportId,
            code: "balances",
            title: "Student balances",
            createdAt: "2027-01-01T12:00:00Z",
            state: "RUNNING",
            completed: 2,
            total: 4,
          },
        })
      : route.fallback(),
  );
  await page.goto("/operations/module-reports/finance");
  await expect(page.getByRole("button", { name: "Download", exact: true })).toHaveCount(0);
  await page.getByLabel("Search records").fill("R001");
  await page.getByRole("button", { name: "Generate", exact: true }).click();
  await expect(page.getByRole("progressbar", { name: "Report progress" })).toHaveAttribute(
    "value",
    "2",
  );
  running = false;
  await page.getByRole("link", { name: "Run in background" }).click();
  await page.getByRole("button", { name: /Background tasks/ }).click();
  await page.getByRole("dialog").getByRole("link", { name: "Preview", exact: true }).click();
  await expect(page.locator("canvas")).toBeVisible();
  await page.getByRole("button", { name: "Next page", exact: true }).click();
  await expect(page.locator("canvas")).toHaveAttribute("aria-label", "Report page 2");
  await page.getByRole("button", { name: "Zoom in" }).click();
  await expect(page.getByText("125%")).toBeVisible();
  await page.getByRole("button", { name: "Previous page", exact: true }).click();
  for (const format of ["CSV", "Excel", "PDF"])
    await verifyDownload(page, "student-balances", format);
  expect(count()).toBe(1);
});
