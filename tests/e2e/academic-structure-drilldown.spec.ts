// Author: Tinashe K
import { expect, test } from "@playwright/test";
import { installStaffSession } from "./support/staff-session-fixture";

test("Academic Structure paginates each level and opens active and inactive curricula", async ({
  page,
}) => {
  test.setTimeout(60_000);
  const staffId = "00000000-0000-4000-8000-000000000097";
  const catalogueRows = <T>(buildRow: (number: string) => T) =>
    Array.from({ length: 12 }, (_, index) => buildRow(String(index + 1).padStart(2, "0")));
  const unit = (id: string, name: string, parentId: string | null = null) => {
    const type = parentId ? "DEPARTMENT" : "FACULTY";
    return {
      id,
      code: id,
      name,
      parentId,
      academicUnitTypeId: type,
      academicUnitTypeCode: type,
      status: "ACTIVE",
    };
  };
  const programme = (id: string, name: string, departmentId: string) => ({
    id,
    code: id,
    name,
    owningAcademicUnitId: departmentId,
    programmeLevelName: "Undergraduate",
    status: "ACTIVE",
  });
  const version = (code: string, status: string) => ({
    id: code.toLowerCase().replace(" ", "-"),
    versionCode: code,
    status,
    effectiveFrom: "2000-01-01",
    effectiveTo: null,
    curriculumModuleCount: 1,
    totalCredits: 12,
  });

  await installStaffSession(page, staffId, "academic-structure@example.test");
  await page.route("**/api/core/me", (route) =>
    route.fulfill({
      json: {
        user: {
          id: staffId,
          keycloakUserId: staffId,
          displayName: "Academic Setup Staff",
          status: "ACTIVE",
        },
        realmRoles: [],
        roleAssignments: [],
        effectivePermissionCodes: ["ACADEMIC_SETUP_UNIT_UPDATE"],
        operationalAccess: true,
      },
    }),
  );
  await page.route("**/api/academic/overview", (route) =>
    route.fulfill({
      json: {
        academicUnitTypes: [
          { id: "FACULTY", name: "Faculty", leafAllowed: false },
          { id: "DEPARTMENT", name: "Department", leafAllowed: true },
        ],
        academicUnits: [
          unit("science", "Faculty of Science"),
          unit("arts", "Other Faculty"),
          unit("history", "History Department", "arts"),
          ...catalogueRows((number) =>
            unit(`department-${number}`, `Science Department ${number}`, "science"),
          ),
        ],
        programmes: [
          programme("other-programme", "Unrelated Programme", "department-01"),
          ...catalogueRows((number) =>
            programme(`programme-${number}`, `Science Programme ${number}`, "department-12"),
          ),
        ],
        academicYears: [],
        academicPeriods: [],
      },
    }),
  );
  await page.route("**/api/academic/programmes/programme-12/versions", (route) =>
    route.fulfill({
      json: [
        ...catalogueRows((number) => version(`Approved ${number}`, "APPROVED")),
        ...catalogueRows((number) => version(`Historic ${number}`, "RETIRED")),
      ],
    }),
  );
  await page.route("**/api/academic/programme-versions/*/curriculum", (route) => {
    const versionId = new URL(route.request().url()).pathname.split("/").at(-2);
    return route.fulfill({
      json: [
        {
          id: "placement",
          moduleCode: "SCI101",
          moduleName:
            versionId === "approved-12" ? "Current Science Module" : "Historic Science Module",
          periodNumber: 2,
          moduleType: "COMPULSORY",
          creditValue: 12,
          minimumMarkRequired: 50,
        },
      ],
    });
  });

  await page.goto("/operations/academic-structure");
  await page.getByRole("button", { name: "Open Faculty of Science", exact: true }).click();
  const departments = page.getByRole("region", { name: "Child academic units" });
  await expect(departments.getByText("Page 1 of 2")).toBeVisible();
  await expect(departments.getByText("History Department")).toHaveCount(0);
  await departments.getByRole("button", { name: "Page 2", exact: true }).click();
  await departments
    .getByRole("button", { name: "Open Science Department 12", exact: true })
    .click();

  const programmes = page.getByRole("region", { name: "Programmes" });
  await expect(programmes.getByText("Page 1 of 2")).toBeVisible();
  await expect(programmes.getByText("Unrelated Programme")).toHaveCount(0);
  await programmes.getByRole("button", { name: "Page 2", exact: true }).click();
  await programmes.getByRole("button", { name: "Open Science Programme 12", exact: true }).click();

  const versions = page.getByRole("region", { name: "Curriculum versions" });
  await expect(versions.getByText("Page 1 of 2")).toBeVisible();
  await expect(versions.getByText("Historic 01", { exact: true })).toHaveCount(0);
  await versions.getByRole("button", { name: "Page 2", exact: true }).click();
  await versions.getByRole("button", { name: "Open version Approved 12", exact: true }).click();
  const activeVersion = page.getByRole("dialog", { name: "Curriculum version Approved 12" });
  await expect(activeVersion.getByText("Current Science Module")).toBeVisible();
  await activeVersion.getByRole("button", { name: "Back to versions" }).click();

  await versions.getByRole("tab", { name: "Inactive", exact: true }).click();
  await expect(versions.getByText("Page 1 of 2")).toBeVisible();
  await expect(versions.getByText("Approved 01", { exact: true })).toHaveCount(0);
  await versions.getByRole("button", { name: "Page 2", exact: true }).click();
  await versions.getByRole("button", { name: "Open version Historic 12", exact: true }).click();
  const inactiveVersion = page.getByRole("dialog", { name: "Curriculum version Historic 12" });
  await expect(inactiveVersion.getByText("Historic Science Module")).toBeVisible();
  await inactiveVersion.getByRole("button", { name: "Back to versions" }).click();
  await page.getByRole("button", { name: "Science Department 12", exact: true }).click();
  await expect(programmes.getByText("Page 1 of 2")).toBeVisible();
});
