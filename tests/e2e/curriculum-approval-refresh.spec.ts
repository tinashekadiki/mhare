import { academicPageRoute, fulfillAcademicPage } from "./academic-page-route";
// Author: Tinashe K
import { expect, test } from "@playwright/test";
import { installStaffSession } from "./support/staff-session-fixture";

test("an existing Academic Structure tab shows a curriculum as soon as it is approved", async ({
  page,
  context,
}) => {
  const userId = "00000000-0000-4000-8000-000000000098";
  const programmeId = "refresh-programme";
  const versionId = "refresh-version";
  const unitId = "refresh-unit";
  const version = {
    id: versionId,
    programmeId,
    programmeCode: "RFSH",
    versionCode: "Refresh test",
    status: "DRAFT",
    effectiveFrom: "2000-01-01",
    effectiveTo: null,
    approvedAt: null as string | null,
    version: 4,
    curriculumModuleCount: 1,
    totalCredits: 12,
  };

  await context.route("**/api/**", (route) =>
    route.fulfill({ status: 503, json: { detail: "Outside the curriculum test fixture" } }),
  );
  await context.route("**/api/core/me", (route) =>
    route.fulfill({
      json: {
        user: {
          id: userId,
          displayName: "Curriculum approver",
          email: "curriculum-refresh@example.test",
          status: "ACTIVE",
        },
        realmRoles: ["system-admin"],
        roleAssignments: [],
        effectivePermissionCodes: [
          "ACADEMIC_SETUP_PROGRAMME_READ",
          "ACADEMIC_SETUP_PROGRAMME_VERSION_APPROVE",
        ],
        operationalAccess: true,
      },
    }),
  );
  await context.route(academicPageRoute, (route) =>
    fulfillAcademicPage(route, {
      json: {
        academicUnitTypes: [{ id: "DEPT", code: "DEPT", name: "Department", levelOrder: 1 }],
        academicUnits: [
          {
            id: unitId,
            code: "TEST",
            name: "Test Department",
            academicUnitTypeId: "DEPT",
            status: "ACTIVE",
          },
        ],
        programmes: [
          {
            id: programmeId,
            code: version.programmeCode,
            name: "Test Programme",
            owningAcademicUnitId: unitId,
            status: "ACTIVE",
            maximumDurationPeriods: 8,
          },
        ],
        modules: [],
        academicYears: [],
        academicPeriods: [],
      },
    }),
  );
  await context.route("**/api/academic/{registers,lookups}/programmeVersions?*", (route) =>
    fulfillAcademicPage(route, { json: [version] }),
  );
  await context.route("**/api/academic/{registers,lookups}/curriculumModules?*", (route) =>
    fulfillAcademicPage(route, {
      json: [
        {
          id: "test-placement",
          moduleCode: "TST101",
          moduleName: "Test Module",
          periodNumber: 1,
          moduleType: "COMPULSORY",
          creditValue: 12,
          minimumMarkRequired: 50,
        },
      ],
    }),
  );
  await context.route(`**/api/academic/programme-versions/${versionId}/approve`, (route) => {
    expect(route.request().method()).toBe("POST");
    expect(route.request().postDataJSON()).toEqual({ expectedVersion: 4 });
    version.status = "APPROVED";
    version.approvedAt = new Date().toISOString();
    version.version++;
    return route.fulfill({ json: version });
  });

  await installStaffSession(page, userId, "curriculum-refresh@example.test");
  await page.goto(`./operations/academic-structure?unitId=${unitId}&programmeId=${programmeId}`);
  const versions = page.getByRole("region", { name: "Curriculum versions" });
  await expect(versions.getByText("No active curriculum versions.")).toBeVisible();
  const structureUrl = page.url();
  let structureNavigated = false;
  page.on("framenavigated", (frame) => {
    if (frame === page.mainFrame()) structureNavigated = true;
  });

  const approval = await context.newPage();
  await installStaffSession(approval, userId, "curriculum-refresh@example.test");
  await approval.goto(`./operations/curriculum?programmeId=${programmeId}`);
  await expect(approval.getByRole("cell", { name: "Test Module", exact: true })).toBeVisible();
  await approval.getByRole("button", { name: "Approve curriculum", exact: true }).click();
  await approval
    .getByRole("dialog")
    .getByRole("button", { name: "Approve curriculum", exact: true })
    .click();
  await expect(approval.getByText("Approved curriculum is immutable")).toBeVisible();

  await expect(versions.getByRole("row", { name: /Refresh test APPROVED/ })).toBeVisible();
  await expect(versions.getByRole("tab", { name: "Active", exact: true })).toHaveAttribute(
    "aria-selected",
    "true",
  );
  await expect(page).toHaveURL(structureUrl);
  expect(structureNavigated).toBe(false);
});
