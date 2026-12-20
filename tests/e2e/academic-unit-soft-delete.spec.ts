import { academicPageRoute, fulfillAcademicPage } from "./academic-page-route";
// Author: Tinashe K
import { expect, test } from "@playwright/test";
import { installStaffSession } from "./support/staff-session-fixture";

test("staff review a cascade before deleting and can find deleted units for audit", async ({
  page,
}) => {
  const staffId = "00000000-0000-4000-8000-000000000097";
  const name = "Test faculty";
  const unit = {
    id: "test-faculty",
    name,
    code: "TESTFAC",
    parentId: null,
    academicUnitTypeId: "faculty",
    academicUnitTypeCode: "FACULTY",
    status: "ACTIVE",
    version: 2,
  };
  const child = {
    ...unit,
    id: "test-department",
    name: "Test department",
    code: "TESTDEP",
    parentId: unit.id,
  };
  let deleted = false;
  const confirmedRevisions: string[] = [];

  await page.route("**/api/**", (route) => route.fulfill({ status: 503 }));
  await installStaffSession(page, staffId, "deletion-operator@example.test");
  await page.route("**/api/core/me", (route) =>
    route.fulfill({
      json: {
        user: { id: staffId, keycloakUserId: staffId, displayName: "Deletion operator" },
        realmRoles: [],
        roleAssignments: [],
        effectivePermissionCodes: ["ACADEMIC_SETUP_UNIT_UPDATE", "ACADEMIC_SETUP_UNIT_DELETE"],
        operationalAccess: true,
      },
    }),
  );
  await page.route(academicPageRoute, (route) =>
    fulfillAcademicPage(route, {
      json: {
        academicUnitTypes: [
          { id: "faculty", name: "Faculty", levelOrder: 1, status: "ACTIVE", leafAllowed: false },
        ],
        academicUnits:
          deleted === (new URL(route.request().url()).searchParams.get("deleted") === "true")
            ? [unit, child]
            : [],
        programmes: [],
        modules: [],
        academicYears: [],
        academicPeriods: [],
      },
    }),
  );
  await page.route("**/api/academic/units?deletedOnly=true", (route) =>
    route.fulfill({ json: deleted ? [unit, child] : [] }),
  );
  await page.route("**/api/academic/units/test-faculty/deletion-preview", (route) =>
    route.fulfill({
      json: { childUnits: 1, programmes: 2, modules: 3, revision: "reviewed-revision" },
    }),
  );
  await page.route("**/api/academic/units/test-faculty?expectedRevision=*", (route) => {
    expect(route.request().method()).toBe("DELETE");
    confirmedRevisions.push(new URL(route.request().url()).searchParams.get("expectedRevision")!);
    deleted = true;
    return route.fulfill({ status: 204 });
  });
  await page.route("**/api/academic/compact-records/academic-units/test-faculty*", (route) => {
    const query = new URL(route.request().url()).searchParams;
    if (deleted && query.get("includeDeleted") !== "true") return route.fulfill({ status: 404 });
    return route.fulfill({
      json: {
        details: {
          title: name,
          reference: unit.code,
          deleted,
          facts: [{ label: "Status", value: "ACTIVE" }],
        },
        audit: query.has("audit")
          ? {
              createdAt: "2026-12-01T08:00:00Z",
              updatedAt: "2026-12-12T08:00:00Z",
              createdBy: staffId,
              updatedBy: staffId,
              entries: [
                {
                  occurredAt: "2026-12-12T08:00:00Z",
                  actor: staffId,
                  action: "Academic unit deleted",
                  reason: null,
                  changes: [],
                },
              ],
            }
          : null,
      },
    });
  });

  await page.goto("./operations/register-records/academic-units/test-faculty");
  await page.getByRole("link", { name: "Delete", exact: true }).click();
  const dialog = page.getByRole("dialog", { name: `Delete ${name}?` });
  await expect(dialog).toContainText("6 related records (1 child unit, 2 programmes, 3 Modules)");
  await dialog.getByRole("button", { name: "Cancel", exact: true }).click();
  expect(confirmedRevisions).toEqual([]);

  await page.goto("./operations/register-records/academic-units/test-faculty");
  await page.getByRole("link", { name: "Delete", exact: true }).click();
  await dialog.getByRole("button", { name: "Delete academic unit" }).click();
  await expect(page.getByRole("link", { name, exact: true })).toHaveCount(0);
  expect(confirmedRevisions).toEqual(["reviewed-revision"]);

  await page.getByRole("combobox", { name: "Status", exact: true }).click();
  await page.getByRole("option", { name: "Deleted", exact: true }).click();
  await expect(page.getByRole("link", { name: child.name, exact: true })).toBeVisible();
  await page.getByRole("link", { name, exact: true }).click();
  await expect(page.getByRole("heading", { name, exact: true })).toBeVisible();
  await expect(page.getByRole("link", { name: "Delete", exact: true })).toHaveCount(0);
  await page.getByRole("tab", { name: "Audit", exact: true }).click();
  await expect(page.getByRole("heading", { name: "Academic unit deleted" })).toBeVisible();
});
