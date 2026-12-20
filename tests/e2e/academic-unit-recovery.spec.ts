import { academicPageRoute, fulfillAcademicPage } from "./academic-page-route";
// Author: Tinashe K
import { expect, test } from "@playwright/test";
import { installStaffSession } from "./support/staff-session-fixture";

test("corrects a deleted department's parent, restores it and confirms permanent removal separately", async ({
  page,
}) => {
  const staffId = "00000000-0000-4000-8000-000000000098";
  await installStaffSession(page, staffId, "unit-recovery@example.test");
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
        effectivePermissionCodes: [
          "ACADEMIC_SETUP_UNIT_UPDATE",
          "ACADEMIC_SETUP_UNIT_DELETE",
          "ACADEMIC_SETUP_UNIT_CREATE",
        ],
      },
    }),
  );
  const faculty = {
    id: "science",
    code: "SCI",
    name: "Science",
    parentId: null,
    academicUnitTypeId: "FAC",
    academicUnitTypeCode: "FAC",
    status: "ACTIVE",
    version: 2,
  };
  const department = {
    ...faculty,
    id: "biology",
    code: "BIO",
    name: "Biology",
    parentId: "unused",
    academicUnitTypeId: "DEP",
    academicUnitTypeCode: "DEP",
  };
  let deleted = [department, { ...faculty, id: "unused", code: "UNU", name: "Unused faculty" }];
  await page.route(academicPageRoute, (route) =>
    fulfillAcademicPage(route, {
      json: {
        academicUnitTypes: [
          { id: "FAC", name: "Faculty", levelOrder: 1, status: "ACTIVE" },
          { id: "DEP", name: "Department", levelOrder: 2, status: "ACTIVE" },
        ],
        academicUnits:
          new URL(route.request().url()).searchParams.get("deleted") === "true"
            ? deleted
            : [faculty],
        programmes: [],
        modules: [],
        academicYears: [],
        academicPeriods: [],
      },
    }),
  );
  await page.route("**/api/academic/units?deletedOnly=true", (route) =>
    route.fulfill({ json: deleted }),
  );
  await page.route("**/api/academic/units/biology/deleted", (route) => {
    expect(route.request().postDataJSON()).toMatchObject({
      parentId: "science",
      expectedVersion: 2,
    });
    department.parentId = "science";
    department.version++;
    return route.fulfill({ json: department });
  });
  await page.route("**/api/academic/units/biology/restore?expectedVersion=3", (route) => {
    expect(route.request().method()).toBe("POST");
    deleted = deleted.filter((unit) => unit.id !== "biology");
    return route.fulfill({ status: 204 });
  });
  await page.route("**/api/academic/units/unused/permanent?expectedVersion=2", (route) => {
    expect(route.request().method()).toBe("DELETE");
    deleted = [];
    return route.fulfill({ status: 204 });
  });
  await page.goto("/operations/academic-structure?status=deleted");
  const row = page.getByRole("row").filter({ hasText: "Biology" });
  await row.getByRole("button", { name: "Edit", exact: true }).click();
  const drawer = page.getByRole("region", { name: "Edit academic unit" });
  await expect(drawer.getByRole("combobox", { name: /Parent unit/ })).toContainText(
    "Unused faculty (deleted)",
  );
  await drawer.getByRole("combobox", { name: /Parent unit/ }).click();
  await page.getByRole("option", { name: "SCI · Science" }).click();
  await drawer.getByRole("button", { name: "Save changes" }).click();
  await expect(drawer).toBeHidden();
  await row.getByRole("button", { name: "Restore" }).click();
  await page.locator(".swal2-confirm").click();
  await expect(row).toHaveCount(0);
  await page.getByRole("button", { name: "Permanently delete" }).click();
  await expect(page.locator(".swal2-html-container")).toContainText("cannot be undone");
  await page.locator(".swal2-confirm").click();
  await expect(page.getByText("No deleted records.")).toBeVisible();
  await page.goto("/operations/academic-structure");
  await expect(page.getByRole("link", { name: "Import by parent code" })).toHaveAttribute(
    "href",
    /dataset=units&hierarchy=1/,
  );
});
