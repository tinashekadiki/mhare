// Author: Tinashe K
import { expect, test } from "@playwright/test";
import { installStaffSession } from "./support/staff-session-fixture";

test("Edit user stages direct assignments and saves once using the published role catalogue", async ({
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
  const writes: Array<{ path?: string; body: unknown }> = [];
  const detailRequests: string[] = [];
  const classicRequests: string[] = [];
  await page.route("**/api/core/**", async (route) => {
    const url = new URL(route.request().url());
    const path = url.pathname.split("/api/core/")[1];
    if (route.request().method() !== "GET") {
      writes.push({ path, body: route.request().postDataJSON() });
      return route.fulfill({ json: user });
    }
    if (path?.startsWith("compact-records/platform-users/")) detailRequests.push(path);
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
          id: "existing",
          roleBundleId: "other-role",
          roleName: "Operations officer",
          roleCode: "OPERATIONS",
          status: "ACTIVE",
          startsAt: "2026-05-01T00:00:00Z",
          scopeBindings: { institution: "INSTITUTION" },
        },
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
  const edit = page.getByRole("button", { name: "Edit profile" });
  const userName = page.getByRole("link", { name: user.displayName, exact: true });
  const userRecordUrl = await userName.getAttribute("href");
  await userName.click();
  const editor = page.getByRole("region", { name: "Edit user" });
  await expect(editor.getByLabel("Display name")).toHaveValue(user.displayName);
  expect(detailRequests).toEqual([]);
  await expect(editor.getByRole("link", { name: "Audit history" })).toHaveAttribute(
    "href",
    new RegExp("/operations/register-records/platform-users/" + user.id + "[?]tab=audit$"),
  );
  const add = editor.getByRole("button", { name: "Add Roles" });
  await add.click();
  await editor.getByRole("button", { name: "Save changes" }).click();
  await expect(page.locator(".swal2-confirm")).toBeVisible();
  await page.locator(".swal2-confirm").click();
  expect(writes).toEqual([]);
  await add.click();
  const drafts = editor.getByRole("row").filter({ hasText: "Unsaved" });
  await expect(drafts).toHaveCount(2);
  await expect(drafts.last().getByRole("button", { name: "Role", exact: true })).toBeFocused();
  await drafts.last().getByRole("button", { name: "Discard" }).click();
  await editor.getByRole("button", { name: "Discard" }).click();
  await editor.getByRole("button", { name: "Edit", exact: true }).click();
  await expect(editor.getByLabel("Ends at (optional)")).toBeVisible();
  await editor.getByRole("button", { name: "Undo" }).click();
  await editor.getByRole("button", { name: "Remove", exact: true }).click();
  await editor.getByRole("button", { name: "Undo" }).click();
  await editor.getByRole("button", { name: "Cancel" }).click();
  await page.goto(userRecordUrl!);
  await expect(editor.getByLabel("Display name")).toHaveValue(user.displayName);
  expect(detailRequests).toEqual([]);
  await editor.getByRole("button", { name: "Cancel" }).click();
  await edit.click();
  await expect(editor.getByText("Operations officer")).toBeVisible();
  await add.click();
  await editor.getByText("Select role").click();
  await page.getByRole("option", { name: /Application reviewer/ }).click();
  await editor.getByText("Select academic unit").click();
  await page.getByRole("option", { name: /Faculty of Science/ }).click();
  await editor.getByRole("button", { name: "Remove", exact: true }).click();
  await expect(page.getByRole("listbox")).toHaveCount(0);
  await editor.getByLabel("Display name").click();
  await editor.getByLabel("Display name").fill("Tariro Example");
  await expect(editor.getByLabel("Display name")).toHaveValue("Tariro Example");
  expect(writes).toEqual([]);
  const table = editor.getByRole("table", { name: "Assignments" });
  for (const width of [1442, 1050, 850]) {
    await page.setViewportSize({ width, height: 870 });
    await expect
      .poll(() =>
        table.evaluate(
          (el) =>
            el.scrollWidth <= el.clientWidth &&
            Array.from(el.querySelectorAll('[role="cell"]')).every(
              (cell) => cell.scrollWidth <= cell.clientWidth + 1,
            ),
        ),
      )
      .toBe(true);
  }
  await page.setViewportSize({ width: 1442, height: 870 });
  await editor.getByRole("button", { name: "Save changes" }).click();
  await expect.poll(() => writes.length).toBe(1);
  expect(writes[0]).toMatchObject({
    path: "users/" + user.id + "/access-changes",
    body: {
      profile: { displayName: "Tariro Example" },
      changes: {
        selections: [{ roleBundleId: role.id, scopeBindings: { faculty: "faculty-1" } }],
        removals: ["existing"],
      },
    },
  });
  await page.locator(".swal2-confirm").click();
  await page.getByRole("button", { name: "Manage roles" }).click();
  await expect(page.getByRole("heading", { name: "Role assignments" })).toBeVisible();
  await expect(page.getByText("Registry officer")).toBeVisible();
  await expect(page.getByText(/Tariro Moyo/).first()).toBeVisible();
  await page.getByLabel("Role", { exact: true }).first().click();
  await page.getByRole("option", { name: /Application reviewer/ }).click();
  await expect(page.getByText("Choose an academic unit for each required scope.")).toBeVisible();
  expect(classicRequests).toEqual([]);
});
