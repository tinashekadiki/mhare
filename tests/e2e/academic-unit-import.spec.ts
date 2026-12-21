import { installCatalogueJobs } from "./support/catalogue-import-jobs";
// Author: Tinashe K
import { expect, test } from "@playwright/test";
import { installStaffSession } from "./support/staff-session-fixture";

test("staff review existing codes and import only the new child", async ({ page }) => {
  const staffId = "00000000-0000-4000-8000-000000000098";
  const permission = "ACADEMIC_SETUP_UNIT_CREATE";
  await installStaffSession(page, staffId, "hierarchy@example.test");
  await page.route("**/api/core/me", (route) =>
    route.fulfill({
      json: {
        user: {
          id: staffId,
          keycloakUserId: staffId,
          displayName: "Academic Staff",
          status: "ACTIVE",
        },
        realmRoles: [],
        roleAssignments: [],
        operationalAccess: true,
        effectivePermissionCodes: [permission],
      },
    }),
  );
  const columns = [
    "code",
    "name",
    "unitTypeCode",
    "parentCode",
    "legacyFacultyCode",
    "legacyDepartmentCode",
  ];
  const exampleCsv = columns.join(",") + "\nSCI,Science,FACULTY,,,\nBIO,Biology,DEPARTMENT,SCI,,";
  await page.route("**/api/academic/catalogue-imports/templates", (route) =>
    route.fulfill({
      json: [
        {
          path: "units",
          label: "Academic units",
          permission,
          columns,
          exampleCsv,
        },
      ],
    }),
  );
  const conflicts = [
    { row: 2, code: "SCI", message: "Academic unit code already exists.", existingCode: true },
  ];
  const requests = await installCatalogueJobs(page, "units", ({ skip }) => ({
    digest: skip ? "confirmed-selection" : "",
    errors: skip ? [] : conflicts,
    skipped: skip ? conflicts : [],
    sample: [{ code: "BIO", name: "Biology", unitTypeCode: "DEPARTMENT", parentCode: "SCI" }],
  }));
  await page.goto("/operations/catalogue-imports?dataset=units&hierarchy=1");
  await page
    .getByLabel("Catalogue file")
    .setInputFiles({ name: "units.csv", mimeType: "text/csv", buffer: Buffer.from(exampleCsv) });
  await page.getByRole("button", { name: "Preview file" }).click();
  await expect(page.getByText(/Academic unit code already exists/)).toBeVisible();
  await expect(page.getByRole("button", { name: "Import records" })).toHaveCount(0);
  await page.getByRole("button", { name: "Skip existing codes" }).click();
  await page.getByText(/1 skipped/).click();
  await expect(page.getByText("Row 2 · SCI")).toBeVisible();
  await page.getByRole("button", { name: "Import records" }).click();
  await page.getByRole("dialog").getByRole("button", { name: "Import records" }).click();
  await expect(page.getByRole("heading", { name: "Import complete" })).toBeVisible();
  expect(requests[2]!.path).toContain("expectedDigest=confirmed-selection");
  expect(requests[2]!.skip).toBe(true);
});
