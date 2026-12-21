import { installCatalogueJobs } from "./support/catalogue-import-jobs";
import { academicPageRoute, fulfillAcademicPage } from "./academic-page-route";
// Author: Tinashe K
import { expect, test } from "@playwright/test";
import { installStaffSession } from "./support/staff-session-fixture";

test("reviews an original year file and confirms only duration changes", async ({ page }) => {
  const id = "00000000-0000-4000-8000-000000000089";
  await installStaffSession(page, id, "durations@example.test");
  await page.route("**/api/core/me", (route) =>
    route.fulfill({
      json: {
        user: { id, keycloakUserId: id, displayName: "Academic Staff", status: "ACTIVE" },
        realmRoles: [],
        roleAssignments: [],
        operationalAccess: true,
        effectivePermissionCodes: [
          "ACADEMIC_SETUP_PROGRAMME_UPDATE",
          "ACADEMIC_SETUP_PROGRAMME_READ",
        ],
      },
    }),
  );
  await page.route(academicPageRoute, (route) =>
    fulfillAcademicPage(route, {
      json: {
        academicUnits: [],
        academicUnitTypes: [],
        programmes: [],
        modules: [],
        programmeLevels: [],
        programmeTypes: [],
      },
    }),
  );
  await page.route("**/api/academic/catalogue-imports/templates", (route) =>
    route.fulfill({ json: [] }),
  );
  const requests = await installCatalogueJobs(page, "programme-duration-corrections", () => ({
    digest: "match-original",
    sample: [
      {
        rowNumber: "2",
        code: "BIO",
        name: "Biology",
        ownerCode: "SCI",
        previousMinimumYears: "1.5",
        previousMaximumYears: "2.0",
        minimumDurationYears: "3",
        maximumDurationYears: "4",
      },
    ],
  }));
  await page.goto("/operations/programmes");
  await expect(page.getByRole("button", { name: "New programme", exact: true })).toBeVisible({
    timeout: 15000,
  });
  await expect(page.getByText("Correct imported durations", { exact: true })).toHaveCount(0);
  await page.goto("/operations/catalogue-imports?dataset=programme-duration-corrections");
  await page.getByLabel("Catalogue file").setInputFiles({
    name: "original.csv",
    mimeType: "text/csv",
    buffer: Buffer.from(
      "code,name,ownerCode,typeCode,levelCode,awardName,minimumDurationPeriods,maximumDurationPeriods,legacyProgrammeCode\nBIO,Biology,SCI,BSC,UG,Biology,3,4,",
    ),
  });
  await page.getByRole("button", { name: "Preview file" }).click();
  await expect(page.getByRole("row", { name: /BIO Biology SCI 1.5 2.0 3 4/ })).toBeVisible();
  await page.getByRole("button", { name: "Apply corrections" }).click();
  expect(requests).toHaveLength(1);
  await page.getByRole("dialog").getByRole("button", { name: "Apply corrections" }).click();
  await expect(page.getByText("Corrections complete")).toBeVisible();
  expect(requests[1]!.path).toContain("match-original");
});
