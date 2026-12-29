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

test("Admissions tabs align the two register tables and toolbars", async ({ page, isMobile }) => {
  test.skip(isMobile, "Desktop register alignment");
  await openStaffSession(page);
  await page.route("**/api/admissions/applicants?*", (route) =>
    route.fulfill({ json: { content: [], totalElements: 0, totalPages: 0 } }),
  );
  await page.goto("/operations/admissions/");
  const tabs = page.getByRole("navigation", { name: "Workspace pages" });
  const table = page.locator("[data-emhare-paginated-table]");
  const measureRegister = async () => {
    await expect(table).toBeVisible({ timeout: 30_000 });
    return table.evaluate((element) => {
      const { x, y, width } = element.getBoundingClientRect();
      return { x, y, width };
    });
  };
  const applications = await measureRegister();
  await tabs.getByRole("link", { name: "Applicant register" }).click();
  await expect(page.getByRole("heading", { name: "Applicants", exact: true })).toBeVisible();
  expect(await measureRegister()).toEqual(applications);
  await page.goto("/operations/applicants/");
  await expect(tabs.getByRole("link", { name: "Applicant register" })).toBeVisible();
  expect(await measureRegister()).toEqual(applications);
  const controls = page.getByRole("region", { name: "Applicants controls" });
  await expect(controls.getByRole("textbox", { name: "Search applicants" })).toBeVisible();
  await expect(controls.getByRole("combobox", { name: "Applicant category" })).toBeVisible();
  await expect(controls.getByRole("combobox", { name: "Application status" })).toBeVisible();
  await expect(controls.getByRole("button", { name: "Refresh" })).toBeVisible();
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

test("Admissions uses page filters and configurable programme requirement columns", async ({
  page,
}) => {
  await openStaffSession(page);
  await page.addInitScript(() => {
    document.cookie = "emhare-academic-period-id=previous; path=/";
  });
  await page.route(academicPageRoute, (route) =>
    fulfillAcademicPage(route, {
      json: {
        academicYears: [{ id: "year", name: "2027" }],
        programmes: [
          { id: "programme", code: "BACC", name: "Bachelor of Accountancy", status: "ACTIVE" },
        ],
        intakes: [],
      },
    }),
  );
  await page.route("**/api/admissions/lookups/applicationTypes?*", (route) =>
    route.fulfill({
      json: {
        items: [{ id: "route", code: "UG", name: "Undergraduate", active: true }],
        totalElements: 1,
      },
    }),
  );
  const requests: URLSearchParams[] = [];
  await page.route("**/api/admissions/registers/requirementSets?*", (route) => {
    requests.push(new URL(route.request().url()).searchParams);
    return route.fulfill({
      json: {
        items: [
          {
            id: "version",
            programmeId: "programme",
            applicationTypeId: "route",
            intakeId: null,
            effectiveFrom: "2027-01-01",
            effectiveTo: null,
            versionCode: "BACC-27",
            status: "DRAFT",
            requiresEnglish: true,
            minimumTotalPoints: 0,
            subjectRequirements: [{}],
          },
        ],
        totalElements: 1,
      },
    });
  });
  await page.goto("/operations/programme-requirements");
  const register = page.getByTestId("programme-requirements-workspace");
  await expect(register.getByRole("row", { name: /BACC-27/ })).toContainText(
    "Bachelor of Accountancy",
    { timeout: 30000 },
  );
  await expect(register.getByRole("link", { name: /Bachelor of Accountancy/ })).toHaveAttribute(
    "href",
    "/operations/programme-requirements/version",
  );
  await expect(register.getByRole("link", { name: "Audit history" })).toHaveAttribute(
    "href",
    "/operations/register-records/admission-requirement-sets/version?tab=audit",
  );
  expect(requests[0]?.has("academicYearId")).toBe(false);
  await expect(page.getByTestId("academic-period-switcher")).toHaveCount(0);
  await expect(
    page.getByRole("navigation", { name: "Workspace pages" }).getByRole("link"),
  ).toHaveCount(3);
  await expect(register.getByRole("button", { name: "Add programme requirement" })).toHaveCount(1);
  await expect(register.getByRole("button", { name: "Approve requirements" })).toBeVisible();
  await expect(register.getByRole("link", { name: "View full details" })).toHaveAttribute(
    "href",
    /programme-requirements\/version$/,
  );
  await register.getByRole("button", { name: "Columns", exact: true }).click();
  await page.getByRole("checkbox", { name: "English required", exact: true }).check();
  await page.keyboard.press("Escape");
  await expect(register.getByRole("columnheader", { name: /English required/ })).toBeVisible();
  await expect(register.getByRole("cell", { name: "Yes", exact: true })).toBeVisible();
  await register.getByRole("button", { name: "Sort by Version", exact: true }).click();
  await expect.poll(() => requests.at(-1)?.get("sort")).toBe("versionCode");
  await register.getByLabel("Academic year", { exact: true }).click();
  await page.getByRole("option", { name: "2027", exact: true }).click();
  await expect.poll(() => requests.at(-1)?.get("academicYearId")).toBe("year");
  await page.reload();
  await expect(register.getByRole("columnheader", { name: /English required/ })).toBeVisible();
  await expect(register.getByLabel("Academic year", { exact: true })).toContainText(
    "All academic years",
  );
});
