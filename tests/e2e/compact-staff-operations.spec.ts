import { academicPageRoute, fulfillAcademicPage } from "./academic-page-route";
// Author: Tinashe K
import { expect, test, type Page } from "@playwright/test";
import { installStaffSession } from "./support/staff-session-fixture";

async function openStaffSession(page: Page) {
  const staffId = "compact-operations-staff";
  await page.route("**/api/**", (route) => route.fulfill({ json: [] }));
  await page.route("**/api/core/me", (route) =>
    route.fulfill({
      json: {
        user: { id: staffId, displayName: "Compact Operations Staff" },
        realmRoles: ["system-admin"],
        roleAssignments: [],
        effectivePermissionCodes: [],
        operationalAccess: true,
      },
    }),
  );
  await installStaffSession(page, staffId, "compact-operations@example.test");
  await page.route(academicPageRoute, (route) =>
    fulfillAcademicPage(route, {
      json: {
        academicUnitTypes: [
          { id: "faculty-type", name: "Faculty", status: "ACTIVE", levelOrder: 1 },
        ],
        academicUnits: [
          {
            id: "science",
            code: "SCI",
            name: "Faculty of Science",
            parentId: null,
            academicUnitTypeId: "faculty-type",
            academicUnitTypeCode: "FACULTY",
            status: "ACTIVE",
          },
        ],
        programmes: [],
        programmeLevels: [],
        programmeTypes: [
          { id: "degree", code: "DEG", name: "Degree", status: "ACTIVE" },
          { id: "diploma", code: "DIP", name: "Diploma", status: "ACTIVE" },
        ],
        modules: [],
        academicYears: [],
        academicPeriods: [],
      },
    }),
  );
  await page.route("**/api/admissions/work-items?**", (route) =>
    route.fulfill({ json: { content: [], totalElements: 0, totalPages: 0 } }),
  );
}

test("staff can search a programme register and keep useful sidebar groups open", async ({
  page,
  isMobile,
}) => {
  await openStaffSession(page);
  await page.goto("/operations/programmes?tab=types");
  const toolbar = page.getByRole("region", { name: "Programme catalogue controls" });
  await expect(toolbar.getByRole("button", { name: "Refresh", exact: true })).toBeVisible({
    timeout: 15_000,
  });
  await expect(
    toolbar.getByRole("button", { name: "New programme type", exact: true }),
  ).toBeVisible();
  await expect(
    toolbar.getByRole("link", { name: "Import programme types", exact: true }),
  ).toBeVisible();
  await toolbar.getByRole("textbox", { name: "Search the current register" }).fill("Diploma");
  await expect(page.getByRole("row", { name: /DIP.*Diploma/ })).toBeVisible();
  await expect(page.getByRole("row", { name: /DEG.*Degree/ })).toHaveCount(0);
  if (isMobile) await page.getByRole("button", { name: "Open sidebar" }).click();
  const academic = page.getByRole("button", { name: "Academic Setup", exact: true });
  const finance = page.getByRole("button", { name: "Finance", exact: true });
  await expect(academic).toHaveAttribute("aria-expanded", "true");
  await expect(finance).toHaveAttribute("aria-expanded", "false");
  await finance.click();
  await expect(finance).toHaveAttribute("aria-expanded", "true");
  await page.reload();
  if (isMobile) await page.getByRole("button", { name: "Open sidebar" }).click();
  await expect(finance).toHaveAttribute("aria-expanded", "true");
});

test("Admissions filters and counts share one toolbar", async ({ page }) => {
  await openStaffSession(page);
  await page.goto("/operations/admissions");
  const toolbar = page.getByRole("region", { name: "Admissions controls" });
  await expect(toolbar.getByText("0 cases", { exact: true })).toBeVisible({ timeout: 15_000 });
  await expect(toolbar.getByRole("button", { name: "Print offer letters" })).toBeVisible();
  const response = page.waitForResponse((reply) => {
    const url = new URL(reply.url());
    return (
      url.pathname.endsWith("/admissions/work-items") &&
      url.searchParams.get("search") === "sample search"
    );
  });
  await toolbar.getByRole("textbox", { name: "Search applicant cases" }).fill("sample search");
  expect((await response).ok()).toBe(true);
  await toolbar.getByRole("combobox", { name: "Stage" }).click();
  const filtered = page.waitForResponse(
    (reply) => new URL(reply.url()).searchParams.get("stage") === "VERIFICATION",
  );
  await page.getByRole("option", { name: "Verification", exact: true }).click();
  expect((await filtered).ok()).toBe(true);
  await expect(page.getByRole("button", { name: "Sort by Payment", exact: true })).toBeVisible();
  await expect(page.getByRole("button", { name: "Sort by Stage", exact: true })).toBeVisible();
});

test("Operations groups service figures into rows and links to their workspaces", async ({
  page,
}) => {
  await openStaffSession(page);
  await page.route("**/api/finance/fee-catalogues/counts", (route) =>
    route.fulfill({ json: { activeDefinitions: 0, pricingAttention: 0 } }),
  );
  await page.route("**/api/finance/billing/counts", (route) =>
    route.fulfill({ json: { postedInvoices: 0, pendingApproval: 0 } }),
  );
  await page.route("**/api/finance/collections/counts", (route) =>
    route.fulfill({
      json: { pending: 0, reconciled: 0, rejected: 0, unratedPayments: 0, draftCreditNotes: 0 },
    }),
  );
  await page.goto("/operations");
  const summaries = page.getByRole("region", { name: "Service summaries" });
  await expect(page.getByRole("heading", { name: "Institution pulse" })).toBeVisible();
  const finance = summaries.getByTestId("operations-module-finance");
  await expect(finance.getByText("Active fee definitions")).toBeVisible();
  await expect(finance.getByRole("link", { name: "Open Finance dashboard" })).toHaveAttribute(
    "href",
    /operations\/dashboard\/finance$/,
  );
});
