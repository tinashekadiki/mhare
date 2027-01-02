// Author: Tinashe K
import { expect, test } from "@playwright/test";
import { academicPageRoute, fulfillAcademicPage } from "./academic-page-route";
import { installStaffSession } from "./support/staff-session-fixture";
import { reportRun, verifyDownload } from "./support/report-run";
test("the register copies active filters, generates once and reopens the same preview from Recent reports", async ({
  page,
}) => {
  const id = "00000000-0000-4000-8000-000000000097";
  await installStaffSession(page, id, "reader@example.test");
  await page.route("**/api/core/me", (route) =>
    route.fulfill({
      json: {
        user: { id, keycloakUserId: id, displayName: "Admissions officer", status: "ACTIVE" },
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
  await page.route("**/api/academic/lookups/**", (route) =>
    route.fulfill({ json: { items: [], totalElements: 0 } }),
  );
  await page.route("**/api/admissions/work-items?*", (route) =>
    route.fulfill({
      json: { content: [], totalElements: 14084, totalPages: 564, page: 0, size: 25 },
    }),
  );
  await page.route("**/api/reports/runs/tables/catalogue", (route) =>
    route.fulfill({
      json: {
        "table-applications": {
          title: "Application register",
          home: "/operations/admissions",
          columns: { stage: "Stage" },
        },
      },
    }),
  );
  const runs = await reportRun(
    page,
    "table-applications",
    "application-register",
    "reports",
    (body) => expect(body).toEqual({ stage: "OFFER", search: "Mutasa" }),
  );
  await page.goto("/operations/admissions?stage=OFFER");
  const generator = page.locator("[data-table-report]");
  const toggle = generator.getByRole("button", { name: /Report generator/ });
  await expect(toggle).toHaveAttribute("aria-expanded", "false", { timeout: 30000 });
  await toggle.focus();
  await page.keyboard.press("Enter");
  await expect(generator.getByLabel("Report academic unit")).toBeVisible();
  await expect(generator.getByText(/14,?084 records/)).toBeVisible();
  const field = generator.getByLabel("Report search");
  await field.fill("Other");
  await expect(page.getByLabel("Search applicant cases")).toHaveValue("");
  await generator.getByText("Use table filters").click();
  await expect(field).toHaveValue("");
  await field.fill("Mutasa");
  await toggle.click();
  await toggle.click();
  await expect(field).toHaveValue("Mutasa");
  expect(runs()).toBe(0);
  await generator.getByRole("button", { name: "Generate", exact: true }).click();
  await verifyDownload(page, "application-register");
  await verifyDownload(page, "application-register", "Excel");
  await verifyDownload(page, "application-register", "CSV");
  await page.getByText("Edit filters", { exact: true }).click();
  await expect(field).toHaveValue("Mutasa");
  await generator.getByText("Recent reports", { exact: true }).click();
  await generator.getByText("Preview", { exact: true }).last().click();
  await expect(page.locator("canvas[aria-label='Report page 1']")).toBeVisible();
  expect(runs()).toBe(1);
});
test("Finance keeps the Reports link and generates a separate payment register for a Harare date range", async ({
  page,
}) => {
  const id = "00000000-0000-4000-8000-000000000098";
  await page.route("**/api/**", (route) =>
    route.fulfill({ json: { items: [], totalElements: 0, counts: {}, activeCount: 0 } }),
  );
  await installStaffSession(page, id, "payments@example.test");
  await page.route("**/api/core/me", (route) =>
    route.fulfill({
      json: {
        user: { id, keycloakUserId: id, displayName: "Cashier", status: "ACTIVE" },
        realmRoles: [],
        roleAssignments: [],
        effectivePermissionCodes: ["FINANCE_COLLECTIONS_READ"],
        operationalAccess: true,
      },
    }),
  );
  await page.route("**/api/reports/runs/tables/catalogue", (route) =>
    route.fulfill({
      json: {
        "table-payments": {
          title: "Payment register",
          home: "/operations/finance-collections",
          columns: { paymentNumber: "Payment number", transactionCurrencyCode: "Currency" },
        },
      },
    }),
  );
  const runs = await reportRun(page, "table-payments", "payment-register", "reports", (body) =>
    expect(body).toEqual({
      queue: "UNRATED",
      paidFrom: "2026-12-01",
      paidUntil: "2026-12-31",
      "filter.transactionCurrencyCode": "ZWG",
    }),
  );
  await page.goto("/operations/finance-collections");
  await expect(
    page.locator('a[href*="/operations/module-reports/finance?report=payments"]'),
  ).toBeVisible({ timeout: 30000 });
  await page.getByLabel("Work queue", { exact: true }).click();
  await page.getByRole("option", { name: "Awaiting rate" }).click();
  const generator = page.locator("[data-table-report]");
  await generator.getByRole("button", { name: /Report generator/ }).click();
  await generator.getByLabel("Paid from").fill("2026-12-01");
  await generator.getByLabel("Paid until").fill("2026-12-31");
  await generator.getByLabel("Report currency").click();
  await page.getByRole("option", { name: "ZWG" }).click();
  expect(runs()).toBe(0);
  await generator.getByRole("button", { name: "Generate", exact: true }).click();
  await verifyDownload(page, "payment-register");
  expect(runs()).toBe(1);
});
