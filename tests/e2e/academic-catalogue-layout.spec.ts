import { academicPageRoute, fulfillAcademicPage } from "./academic-page-route";
// Author: Tinashe K
import { expect, test, type Page } from "@playwright/test";
import { installStaffSession } from "./support/staff-session-fixture";

const programmeId = "catalogue-programme";
const ownerId = "catalogue-department";
const approvedVersionId = "catalogue-approved";
const draftVersionId = "catalogue-draft";
const moduleRecord = {
  id: "catalogue-module",
  code: "CSC101",
  name: "Computing Foundations",
  description: "Programming fundamentals",
  owningAcademicUnitId: ownerId,
  owningAcademicUnitName: "Computer Science",
  creditValue: 12,
  academicLevel: 1,
  status: "ACTIVE",
  version: 1,
};
const draftModule = {
  ...moduleRecord,
  id: "catalogue-database",
  code: "CSC201",
  name: "Database Systems",
  status: "DRAFT",
};
const availableModule = {
  ...moduleRecord,
  id: "catalogue-networks",
  code: "CSC301",
  name: "Computer Networks",
};

async function installCatalogueFixture(page: Page) {
  const staffId = "00000000-0000-4000-8000-000000000112";
  const email = "catalogue-layout@example.test";
  await page.route("**/api/**", (route) =>
    route.fulfill({ status: 503, json: { detail: "Outside the academic catalogue fixture" } }),
  );
  await installStaffSession(page, staffId, email);
  await page.route("**/api/core/me", (route) =>
    route.fulfill({
      json: {
        user: { id: staffId, email, displayName: "Catalogue operator", status: "ACTIVE" },
        realmRoles: ["system-admin"],
        roleAssignments: [],
        effectivePermissionCodes: [],
        operationalAccess: true,
      },
    }),
  );
  await page.route(academicPageRoute, (route) =>
    fulfillAcademicPage(route, {
      json: {
        academicUnitTypes: [
          { id: "DEPT", code: "DEPT", name: "Department", leafAllowed: true, status: "ACTIVE" },
        ],
        academicUnits: [
          {
            id: ownerId,
            code: "CS",
            name: "Computer Science",
            academicUnitTypeId: "DEPT",
            status: "ACTIVE",
          },
        ],
        programmeLevels: [
          {
            id: "catalogue-level",
            code: "UG",
            name: "Undergraduate",
            sortOrder: 1,
            status: "ACTIVE",
          },
        ],
        programmeTypes: [
          { id: "catalogue-type", code: "BD", name: "Bachelor's Degrees", status: "ACTIVE" },
        ],
        academicYears: [],
        academicPeriods: [],
        programmes: [
          {
            id: programmeId,
            code: "BSC",
            name: "Computing",
            owningAcademicUnitId: ownerId,
            maximumDurationPeriods: 8,
            status: "ACTIVE",
          },
          {
            id: "catalogue-empty",
            code: "MSC",
            name: "Applied Computing",
            owningAcademicUnitId: ownerId,
            maximumDurationPeriods: 4,
            status: "DRAFT",
          },
        ],
        modules: [moduleRecord, draftModule, availableModule],
      },
    }),
  );
  await page.route("**/api/academic/{registers,lookups}/programmeVersions?*", (route) => {
    const version = {
      programmeId,
      programmeCode: "BSC",
      programmeName: "Computing",
      curriculumModuleCount: 1,
      totalCredits: 12,
      effectiveFrom: "2026-01-01",
      effectiveTo: null,
      version: 1,
    };
    return fulfillAcademicPage(route, {
      json:
        new URL(route.request().url()).searchParams.get("programmeId") !== "catalogue-empty"
          ? [
              {
                ...version,
                id: approvedVersionId,
                versionCode: "2026",
                status: "APPROVED",
                approvedAt: "2026-01-01T08:00:00Z",
              },
              { ...version, id: draftVersionId, versionCode: "2027", status: "DRAFT" },
            ]
          : [],
    });
  });
  await page.route("**/api/academic/{registers,lookups}/curriculumModules?*", (route) =>
    fulfillAcademicPage(route, {
      json: [
        {
          id: "catalogue-placement",
          moduleId: moduleRecord.id,
          moduleCode: moduleRecord.code,
          moduleName: moduleRecord.name,
          periodNumber: 1,
          moduleType: "COMPULSORY",
          creditValue: 12,
          minimumMarkRequired: 50,
          sortOrder: 1,
          version: 1,
        },
      ],
    }),
  );
}

async function expectNoHorizontalPageOverflow(page: Page) {
  await expect
    .poll(() => page.evaluate(() => document.documentElement.scrollWidth - innerWidth))
    .toBeLessThanOrEqual(1);
}

test("Programme catalogue shows only the selected register", async ({ page }) => {
  await installCatalogueFixture(page);
  await page.goto("./operations/programmes");

  const currentProgrammes = page
    .getByRole("columnheader")
    .filter({ has: page.getByRole("button", { name: "Sort by Programme code", exact: true }) });
  const levels = page.getByRole("region", { name: "Programme levels", exact: true });
  const types = page.getByRole("region", { name: "Programme types", exact: true });
  await expect(currentProgrammes).toBeVisible({ timeout: 20_000 });
  await expect(levels).toHaveCount(0);
  await expect(types).toHaveCount(0);

  await page.getByRole("tab", { name: "Programme levels" }).click();
  await expect(levels.getByRole("button", { name: "Sort by Name" })).toBeVisible();
  await expect(levels.getByRole("separator", { name: "Resize Code" })).toBeVisible();
  await levels.getByRole("button", { name: "Filter Code" }).click();
  await levels.getByRole("searchbox", { name: "Filter Code" }).fill("no match");
  await expect(levels.getByText("No programme levels match this view.")).toBeVisible();
  await levels.getByRole("button", { name: "Clear filter for Code" }).click();
  await expect(levels.getByText("Undergraduate", { exact: true })).toBeVisible();
  await expect(currentProgrammes).toHaveCount(0);
  await expect(types).toHaveCount(0);

  await page.getByRole("tab", { name: "Programme types" }).click();
  await expect(types.getByRole("button", { name: "Sort by Name" })).toBeVisible();
  await expect(types.getByRole("separator", { name: "Resize Code" })).toBeVisible();
  await types.getByRole("button", { name: "Filter Code" }).click();
  await types.getByRole("searchbox", { name: "Filter Code" }).fill("no match");
  await expect(types.getByText("No programme types match this view.")).toBeVisible();
  await types.getByRole("button", { name: "Clear filter for Code" }).click();
  await expect(types.getByText("Bachelor's Degrees", { exact: true })).toBeVisible();
  await expect(currentProgrammes).toHaveCount(0);
  await expect(levels).toHaveCount(0);

  await page.getByRole("tab", { name: /^Programmes/ }).click();
  await expect(currentProgrammes).toBeVisible();
  await expect(types).toHaveCount(0);
});

test("Modules uses the Programme register toolbar and keeps search, filters and forms usable", async ({
  page,
}, testInfo) => {
  await installCatalogueFixture(page);
  await page.goto("./operations/modules");
  const toolbar = page.getByRole("region", { name: "Module catalogue controls" });
  const search = toolbar.getByRole("searchbox", { name: "Search Modules" });
  await expect(page.getByRole("row", { name: /CSC101 Computing Foundations/ })).toBeVisible();
  await page.screenshot({ path: testInfo.outputPath("module-catalogue.png") });
  await expect(page.getByText("1 draft", { exact: false })).toBeVisible();
  await expect(toolbar.getByRole("button", { name: "Refresh" })).toBeVisible();
  await expect(toolbar.getByRole("button", { name: "Import Modules" })).toBeVisible();
  await search.fill("Database");
  await expect(page.getByRole("row", { name: /CSC201 Database Systems/ })).toBeVisible();
  await expect(page.getByRole("row", { name: /CSC101/ })).toHaveCount(0);
  await search.clear();
  await page.getByRole("combobox", { name: "Module status" }).click();
  await page.getByRole("option", { name: "Draft", exact: true }).click();
  await expect(page.getByRole("row", { name: /CSC201 Database Systems/ })).toBeVisible();
  await expect(page.getByRole("row", { name: /CSC101/ })).toHaveCount(0);
  await page
    .getByRole("row", { name: /CSC201/ })
    .getByRole("button", { name: "Edit" })
    .click();
  const editor = page.getByRole("region", { name: "Edit Module", exact: true });
  await expect(editor.getByLabel(/Module name/)).toHaveValue(draftModule.name);
  await editor.getByRole("button", { name: "Cancel", exact: true }).click();
  await toolbar.getByRole("button", { name: "New Module", exact: true }).click();
  const create = page.getByRole("region", { name: "Create Module", exact: true });
  await expect(create.getByLabel(/Module code/)).toHaveValue("");
  await expectNoHorizontalPageOverflow(page);
  await page.screenshot({ path: testInfo.outputPath("create-module.png") });
  await create.getByRole("button", { name: "Cancel", exact: true }).click();
  await expectNoHorizontalPageOverflow(page);
});

test("Curriculum opens on all versions with one collapsed generator and links to the exact version", async ({
  page,
}) => {
  await installCatalogueFixture(page);
  await page.route("**/api/reports/runs/tables/catalogue", (route) =>
    route.fulfill({
      json: {
        "table-programmeVersions": {
          title: "Curriculum versions",
          home: "/operations/curriculum",
          columns: { versionCode: "Version" },
        },
      },
    }),
  );
  await page.goto("./operations/curriculum");
  const generator = page.getByRole("button", { name: "Report generator Curriculum versions" });
  await expect(generator).toHaveAttribute("aria-expanded", "false");
  const row = page.getByRole("row").filter({ hasText: "2027" });
  await expect(row).toContainText("Computing");
  await expect(page.getByRole("row").filter({ hasText: "2026", hasNotText: "2027" })).toContainText(
    "BSC",
  );
  await page.getByRole("searchbox", { name: "Search curriculum versions" }).fill("2027");
  await expect(page.getByRole("row").filter({ hasText: "2026", hasNotText: "2027" })).toHaveCount(
    0,
  );
  await generator.click();
  await expect(page.getByLabel("Report search")).toHaveValue("2027");
  await row.getByRole("link", { name: "Open", exact: true }).click();
  await expect(page.getByRole("region", { name: "Selected curriculum version" })).toContainText(
    "2027",
  );
  await page.getByRole("link", { name: "All curriculum versions" }).click();
  await expect(generator).toHaveAttribute("aria-expanded", "false");
});

test("Curriculum integrates Module search and draft actions in the version register", async ({
  page,
}, testInfo) => {
  await installCatalogueFixture(page);
  await page.goto(
    `./operations/curriculum?programmeId=${programmeId}&versionId=${approvedVersionId}`,
  );
  const toolbar = page.getByRole("region", { name: "Curriculum versions controls" });
  const selectedVersion = page.getByRole("region", { name: "Selected curriculum version" });
  const search = selectedVersion.getByRole("searchbox", { name: "Search curriculum Modules" });
  await expect(
    selectedVersion.getByRole("heading", { name: "Version 2026", exact: true }),
  ).toBeVisible();
  await expect(
    selectedVersion.getByText("Approved curriculum is immutable.", { exact: true }),
  ).toBeVisible();
  await expect(selectedVersion.getByRole("columnheader", { name: "Actions" })).toHaveCount(0);
  await expect(
    selectedVersion.getByRole("row", { name: /CSC101 Computing Foundations/ }),
  ).toBeVisible();
  await page.screenshot({ path: testInfo.outputPath("approved-curriculum.png") });
  await expect(toolbar.getByRole("link", { name: "Import versions" })).toHaveAttribute(
    "href",
    /dataset=programme-versions/,
  );
  await search.fill("No matching code");
  await expect(selectedVersion.getByText("No Modules match your search")).toBeVisible();
  await expect(selectedVersion.getByText(/Total credits: 12\.00/)).toBeVisible();
  await toolbar.getByRole("combobox", { name: "Curriculum version" }).click();
  await page.getByRole("option", { name: "2027 · DRAFT" }).click();
  await expect(search).toHaveValue("");
  await expect(
    selectedVersion.getByRole("row", { name: /CSC101 Computing Foundations/ }),
  ).toBeVisible();
  await expect(selectedVersion.getByRole("columnheader", { name: "Actions" })).toBeVisible();
  await selectedVersion.getByRole("button", { name: "Add Module", exact: true }).click();
  const create = page.getByRole("region", { name: "Add Module to curriculum", exact: true });
  await expect(create.getByLabel(/Year of study/)).toBeVisible();
  await expectNoHorizontalPageOverflow(page);
  await page.screenshot({ path: testInfo.outputPath("add-curriculum-module.png") });
  await create.getByRole("button", { name: "Cancel", exact: true }).click();
  await expectNoHorizontalPageOverflow(page);
  await page.goto("./operations/curriculum?programmeId=catalogue-empty");
  await expect(page.getByRole("heading", { name: "No curriculum versions" })).toBeVisible();
  await expect(page.getByRole("heading", { name: "Curriculum Module placement" })).toHaveCount(0);
});
