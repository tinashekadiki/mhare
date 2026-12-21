import { academicPageRoute, fulfillAcademicPage } from "./academic-page-route";
// Author: Tinashe K
import { expect, test } from "@playwright/test";
import { installStaffSession } from "./support/staff-session-fixture";

const calendarPath = "./operations/academic-calendar";
const navy = "rgb(8, 47, 102)";

test("Academic Calendar keeps every register and creation flow usable", async ({ page }) => {
  const userId = "00000000-0000-4000-8000-000000000099";
  const year = {
    id: "year",
    name: "2026 academic year",
    startDate: "2026-01-01",
    endDate: "2026-12-31",
    status: "OPEN",
  };
  const periodType = { id: "semester", code: "SEM", name: "Semester", status: "ACTIVE" };
  const period = {
    id: "period",
    code: "2026-S1",
    name: "Semester one",
    academicYearId: year.id,
    academicYearName: year.name,
    academicPeriodTypeId: periodType.id,
    academicPeriodTypeName: periodType.name,
    startDate: year.startDate,
    endDate: "2026-06-30",
    status: "DRAFT",
  };
  const level = { id: "level", code: "UG", name: "Undergraduate", status: "ACTIVE" };
  let populated = false;

  await page.route("**/api/**", (route) =>
    route.fulfill({ status: 503, json: { detail: "Outside the calendar layout fixture" } }),
  );
  await installStaffSession(page, userId, "calendar-layout@example.test");
  await page.route("**/api/core/me", (route) =>
    route.fulfill({
      json: {
        user: {
          id: userId,
          displayName: "Calendar operator",
          email: "calendar-layout@example.test",
          status: "ACTIVE",
        },
        realmRoles: ["system-admin"],
        roleAssignments: [],
        effectivePermissionCodes: ["ADMISSIONS_SETUP_MANAGE"],
        operationalAccess: true,
      },
    }),
  );
  await page.route(academicPageRoute, (route) =>
    fulfillAcademicPage(route, {
      json: {
        academicYears: populated ? [year] : [],
        academicPeriodTypes: populated ? [periodType] : [],
        academicPeriods: populated ? [period] : [],
        programmeLevels: [level],
        intakes: [],
        programmes: [],
      },
    }),
  );
  await page.route("**/api/admissions/application-types", (route) => route.fulfill({ json: [] }));
  await page.route("**/api/admissions/application-fee-structures?**", (route) =>
    route.fulfill({ json: { items: [], totalElements: 0 } }),
  );

  await page.goto(calendarPath);
  const overview = page.getByRole("region", { name: "Calendar overview" });
  await expect(overview).toHaveCSS("background-color", navy, { timeout: 18_000 });
  const years = page.getByRole("region", { name: "Academic years", exact: true });
  await expect(years.getByText("Create an academic year to begin calendar setup.")).toBeVisible();
  await expect(years.getByLabel("Rows per page")).toHaveCount(0);

  populated = true;
  await page.getByRole("button", { name: "Refresh", exact: true }).click();
  await expect(years.getByRole("link", { name: year.name })).toBeVisible();
  await expect(years.getByLabel("Rows per page")).toHaveCount(0);
  const registers = [
    {
      tab: "Academic years",
      region: "Academic years",
      action: "Create academic year",
      dialog: "Create academic year",
      field: "Start date",
    },
    {
      tab: "Period types",
      region: "Academic period types",
      action: "Create period type",
      dialog: "Create academic period type",
      field: "Sort order",
    },
    {
      tab: "Academic periods",
      region: "Academic periods",
      action: "Create academic period",
      dialog: "Create academic period",
      field: "End date",
    },
  ];
  for (const register of registers) {
    const tab = page.getByRole("tab", { name: register.tab, exact: true });
    await tab.click();
    await expect(tab).toHaveAttribute("aria-selected", "true");
    const panel = page.getByRole("region", { name: register.region, exact: true });
    await expect(panel).toHaveClass(/emhare-panel/);
    await panel.getByRole("button", { name: register.action, exact: true }).click();
    const drawer = page
      .getByRole("dialog", { name: register.dialog, exact: true })
      .or(page.getByRole("region", { name: register.dialog, exact: true }));
    await expect(drawer.getByLabel(new RegExp(`^${register.field}\\*?$`))).toBeVisible();
    await drawer.getByRole("button", { name: "Cancel", exact: true }).click();
    await expect(drawer).toBeHidden();
  }
  const intakeTab = page.getByRole("tab", { name: "Intakes", exact: true });
  await intakeTab.click();
  await expect(intakeTab).toHaveAttribute("aria-selected", "true");
  await expect(page.getByRole("region", { name: "Intakes", exact: true })).toContainText(
    "No intakes configured.",
  );
  await expect
    .poll(() => page.evaluate(() => document.documentElement.scrollWidth - innerWidth))
    .toBeLessThanOrEqual(1);
  await page.getByRole("button", { name: "Create intake", exact: true }).click();
  await expect(page.getByRole("region", { name: "Create and open an intake" })).toHaveCSS(
    "background-color",
    navy,
  );
  await expect(page.getByRole("navigation", { name: "Intake setup progress" })).toBeVisible();
  await expect(page.getByRole("link", { name: "Return to calendar", exact: true })).toBeVisible();

  await page.goto("./operations/registration-reports");
  await expect(page.getByRole("button", { name: "Generate export", exact: true })).toBeVisible();
  await expect(page.getByRole("button", { name: "Apply filters", exact: true })).toBeVisible();
  await expect
    .poll(() =>
      page
        .locator('[data-slot="body"].overflow-y-auto')
        .first()
        .evaluate((panel) => panel.scrollWidth - panel.clientWidth),
    )
    .toBeLessThanOrEqual(1);
});
