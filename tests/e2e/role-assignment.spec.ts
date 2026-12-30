// Author: Tinashe K
import { expect, test } from "@playwright/test";
import { installStaffSession } from "./support/staff-session-fixture";

test("Manage roles opens the selected user and uses the same published roles as Create user", async ({
  page,
}) => {
  const administrator = "00000000-0000-4000-8000-000000000097";
  const user = {
    id: "00000000-0000-4000-8000-000000000088",
    username: "tariro@example.test",
    email: "tariro@example.test",
    displayName: "Tariro Moyo",
    status: "ACTIVE",
  };
  const role = {
    id: "00000000-0000-4000-8000-000000000023",
    code: "ADMISSIONS_REVIEWER",
    name: "Application reviewer",
    status: "PUBLISHED",
    currentPublishedVersionId: "version-1",
  };
  const version = {
    id: "version-1",
    status: "PUBLISHED",
    versionNumber: 1,
    scopeSlots: [
      { slotKey: "faculty", scopeType: "ACADEMIC_UNIT", description: "Faculty", required: true },
    ],
    grants: [
      {
        capabilityCode: "ADMISSIONS_APPLICATION_REVIEW",
        capabilityName: "Review applications",
        scopeSlotKey: "faculty",
      },
    ],
  };
  await installStaffSession(page, administrator, "registry@example.test");
  const classicRequests: string[] = [];
  await page.route("**/api/core/**", async (route) => {
    const url = new URL(route.request().url());
    const path = url.pathname.split("/api/core/")[1];
    if (path === "me")
      return route.fulfill({
        json: {
          user: { ...user, id: administrator, displayName: "Registry administrator" },
          effectivePermissionCodes: ["CORE_USER_MANAGE", "CORE_AUTHORIZATION_ASSIGN"],
          operationalAccess: true,
          roleAssignments: [],
          realmRoles: [],
        },
      });
    let items: unknown[] = [];
    if (path === "registers/users") items = [user];
    if (path === "lookups/userPrincipals")
      items = [{ id: user.id, code: user.displayName, name: user.email }];
    if (path === "lookups/governedRoles" || path === "registers/governedRoles") items = [role];
    if (path === "registers/governedRoleVersions") items = [version];
    if (
      path === "registers/governedAssignments" &&
      url.searchParams.get("principalReference") === user.id
    )
      items = [
        {
          id: "request-1",
          roleCode: "REGISTRY",
          roleName: "Registry officer",
          status: "PENDING_APPROVAL",
          scopeBindings: { institution: "INSTITUTION" },
          startsAt: "2026-09-01T08:00:00Z",
          versionPolicy: "FLOATING",
        },
      ];
    if (path === "lookups/roles" || path?.includes("role-assignments")) classicRequests.push(path);
    return route.fulfill({ json: { items, totalElements: items.length } });
  });
  await page.route("**/api/academic/lookups/academicUnits?**", (route) =>
    route.fulfill({
      json: {
        items: [{ id: "faculty-1", name: "Faculty of Science", code: "SCI" }],
        totalElements: 1,
      },
    }),
  );
  await page.goto("/operations/core?tab=users");
  await page.getByRole("button", { name: "Create user" }).click();
  const drawer = page.getByRole("region", { name: "Provision user access" });
  await drawer.getByLabel("Email").fill("ruzivo@example.test");
  await drawer.getByLabel("Display name").fill("Ruzivo Dube");
  await drawer.getByRole("button", { name: "Continue to access" }).click();
  await drawer.getByLabel("Role", { exact: true }).first().click();
  await page.getByRole("option", { name: /Application reviewer/ }).click();
  await expect(drawer.getByText(/View permissions/)).toBeVisible();
  await drawer.getByText("Choose an academic unit").click();
  await page.getByRole("option", { name: /Faculty of Science/ }).click();
  await drawer.getByRole("button", { name: "Review profile" }).click();
  await expect(drawer.getByText(/Faculty of Science/)).toBeVisible();
  await drawer.getByRole("button", { name: "Cancel" }).click();
  await page.getByRole("button", { name: "Manage roles" }).click();
  await expect(page.getByRole("heading", { name: "Role assignments" })).toBeVisible();
  await expect(page.getByText("Registry officer")).toBeVisible();
  await expect(page.getByText(/Tariro Moyo/).first()).toBeVisible();
  await page.getByLabel("Role", { exact: true }).first().click();
  await page.getByRole("option", { name: /Application reviewer/ }).click();
  await expect(page.getByText("Choose an academic unit for each required scope.")).toBeVisible();
  expect(classicRequests).toEqual([]);
});
