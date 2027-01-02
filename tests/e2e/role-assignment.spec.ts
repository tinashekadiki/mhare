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
    permissionCount: 1,
    userCount: 3,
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
        serviceCode: "ADMISSIONS",
        capabilityName: "Review applications",
        scopeSlotKey: "faculty",
      },
    ],
  };
  await installStaffSession(page, administrator, "registry@example.test");
  await page.route("**/api/reports/runs/tables/catalogue", (route) =>
    route.fulfill({
      json: { "table-activeRoles": { title: "Active roles", columns: { roleName: "Role" } } },
    }),
  );
  let directOnly = true;
  let removalRequested = false;
  const writes: Array<{ path?: string; body: unknown }> = [];
  const detailRequests: string[] = [];
  const classicRequests: string[] = [];
  const sessionUsers: (string | null)[] = [];
  const approvalId = "00000000-0000-4000-8000-000000000025";
  let pending = true;
  const approvalPath = "/operations/authorization?tab=approvals&approvalId=" + approvalId;
  const requestedAt = "2026-12-01T12:00:00Z";
  await page.route("**/api/core/**", async (route) => {
    const url = new URL(route.request().url());
    const path = url.pathname.split("/api/core/")[1];
    if (path === "approval-tasks") {
      const items = pending
        ? [
            {
              id: approvalId,
              title: "Remove role",
              reference: "Applicant · Tariro Moyo",
              destination: approvalPath,
              requestedAt,
            },
          ]
        : [];
      return route.fulfill({
        json: { items, totalElements: items.length, pendingCount: items.length },
      });
    }
    if (path === "registers/authorisationApprovals") {
      const items =
        pending && url.searchParams.get("id") === approvalId
          ? [
              {
                id: approvalId,
                targetType: "REVOCATION",
                targetId: role.id,
                actionCode: "REVOKE_DIRECT_ASSIGNMENT",
                status: "PENDING",
                requestedByUserId: user.id,
                requestedAt,
                requestSnapshot: { roleName: "Applicant", reason: "Fixture removal request" },
              },
            ]
          : [];
      return route.fulfill({ json: { items, totalElements: items.length } });
    }
    if (route.request().method() !== "GET") {
      if (path === "authorization/approvals/" + approvalId + "/decision") pending = false;
      writes.push({ path, body: route.request().postDataJSON() });
      if (path === "authorization/roles")
        return route.fulfill({ json: { ...role, versions: [{ ...version, id: "new-draft" }] } });
      return route.fulfill({ json: user });
    }
    if (path?.startsWith("compact-records/platform-users/")) {
      detailRequests.push(path);
      if (url.searchParams.get("audit") === "true")
        return route.fulfill({
          json: {
            audit: {
              createdAt: "2026-08-01T00:00:00Z",
              updatedAt: "2026-08-02T00:00:00Z",
              createdBy: administrator,
              updatedBy: administrator,
              entries: [],
            },
          },
        });
    }
    if (path === "reports/overview")
      return route.fulfill({
        json: {
          inventory: { userCount: 1, roleCount: 2 },
          auditEventsLast24Hours: 2,
          loginSessionsLast24Hours: 1,
        },
      });
    if (path === "registers/countries")
      return route.fulfill({
        json: {
          items: [
            {
              id: "country",
              name: "Zimbabwe",
              iso2Code: "ZW",
              iso3Code: "ZWE",
              nationalityName: "Zimbabwean",
            },
          ],
          totalElements: 1,
        },
      });
    const failure = {
      id: "failed-login",
      occurredAt: "2026-08-01T00:01:00Z",
      ipAddress: "192.0.2.11",
      outcome: "FAILURE",
    };
    if (path === "registers/userLoginEvents") {
      sessionUsers.push(url.searchParams.get("userId"));
      return route.fulfill({
        json: {
          items: [
            {
              id: "session",
              occurredAt: "2026-08-01T00:00:00Z",
              ipAddress: "192.0.2.10",
              userAgent: "Mozilla/5.0 (Macintosh) Chrome/130.0 Safari/537.36",
              outcome: "SUCCESS",
            },
            failure,
          ],
          totalElements: 2,
        },
      });
    }
    if (path === "registers/lookupSets") {
      const items = [
        { id: "set", code: "TITLES", name: "Titles" },
        { id: "categories", code: "APPLICANT_CATEGORIES", name: "Applicant categories" },
        { id: "statuses", code: "DISABILITY_STATUSES", name: "Disability statuses" },
        { id: "docs", code: "DOCUMENT_TYPES", name: "Document types" },
        { id: "gender", code: "GENDERS", name: "Genders" },
        { id: "marital", code: "MARITAL_STATUSES", name: "Marital statuses" },
        { id: "relations", code: "NEXT_OF_KIN_RELATIONSHIPS", name: "Next of kin relationships" },
      ];
      return route.fulfill({ json: { items, totalElements: items.length } });
    }
    if (path === "registers/lookupValues")
      return route.fulfill({
        json: {
          items: [{ id: "value", name: "Doctor", code: "DR", active: true }],
          totalElements: 1,
        },
      });
    if (path === "me")
      return route.fulfill({
        json: {
          user: { ...user, id: administrator, displayName: "Registry administrator" },
          effectivePermissionCodes: [
            "CORE_USER_MANAGE",
            "CORE_AUTHORIZATION_ASSIGN",
            "CORE_AUTHORIZATION_ROLE_MANAGE",
            "CORE_AUTHORIZATION_APPROVE",
            "CORE_WORKFLOW_MANAGE",
            "CORE_REFERENCE_MANAGE",
            "CORE_AUDIT_READ",
            "ADMISSIONS_SETUP_MANAGE",
            "ADMISSIONS_APPLICATION_REVIEW",
          ],
          operationalAccess: true,
          roleAssignments: [],
          realmRoles: [],
        },
      });
    if (path === "users/" + user.id + "/effective-access")
      return route.fulfill({
        json: {
          grants: [
            {
              permissionName: "Approve admission offers",
              roleName: "Admissions Officer",
              scopeType: "INSTITUTION",
              groupPath: null,
            },
            ...(directOnly
              ? []
              : [
                  {
                    permissionName: "Review applications",
                    roleName: "Application reviewer",
                    scopeType: "INSTITUTION",
                    groupPath: "/staff/registry",
                  },
                ]),
          ],
          conflicts: [],
        },
      });
    let items: unknown[] = [];
    if (path === "lookups/permissionServices") items = [{ id: "ADMISSIONS", name: "Admissions" }];
    if (path === "registers/authorisationCapabilities")
      items = [
        {
          code: "ADMISSIONS_APPLICATION_REVIEW",
          name: "Review applications",
          assignable: true,
          allowedScopeTypes: ["INSTITUTION", "ACADEMIC_UNIT"],
        },
      ];
    if (path === "registers/users") items = [user];
    if (path === "registers/loginEvents")
      items = [
        { ...failure, username: user.username, email: user.email },
        { ...failure, id: "unknown-login", username: "Unrecognised account" },
      ];
    if (path === "registers/workflowTasks")
      items = [
        {
          id: "task",
          taskReference: "TASK-123",
          workflowCode: "USER_ACCESS",
          title: "Review access request",
          subjectReference: "Tariro Moyo",
          assigneeType: "ROLE",
          assignedRoleName: "Registry officer",
          scopeType: "INSTITUTION",
          status: "OPEN",
          dueAt: "2026-08-01T00:00:00Z",
        },
      ];
    if (path === "registers/auditEvents")
      items = [
        {
          id: "activity",
          occurredAt: "2026-08-01T00:00:00Z",
          summary: "Updated user profile.",
          subjectType: "PLATFORM_USER",
          eventType: "CORE_USER_UPDATED",
          actorUserId: administrator,
        },
      ];
    if (path === "lookups/userPrincipals")
      items = [{ id: user.id, code: user.displayName, name: user.email }];
    if (path === "lookups/governedRoles" || path === "registers/governedRoles") items = [role];
    if (path === "registers/governedRoleVersions") items = [version];
    if (path === "registers/directAssignments" && url.searchParams.get("userId") === user.id)
      items = directOnly
        ? [
            {
              id: "officer",
              pendingAction: removalRequested ? "REVOKE_ASSIGNMENT" : null,
              originalOnly: true,
              roleBundleId: "admissions",
              roleCode: "ADMISSIONS_OFFICER",
              roleName: "Admissions Officer",
              status: "ACTIVE",
              startsAt: "2025-01-01T00:00:00Z",
              scopeBindings: { scope: "INSTITUTION" },
            },
          ]
        : [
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
              id: "additional",
              roleBundleId: "admissions",
              originalOnly: true,
              roleCode: "ADMISSIONS_OFFICER",
              roleName: "Admissions Officer",
              status: "ACTIVE",
              startsAt: "2025-01-01T00:00:00Z",
              scopeBindings: { scope: "INSTITUTION" },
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
  await page.route("**/api/admissions/workflow-tasks?**", (route) =>
    route.fulfill({ json: { content: [], totalElements: 0 } }),
  );
  await page.route("**/api/admissions/registers/**", (route) =>
    route.fulfill({ json: { items: [], totalElements: 0 } }),
  );
  await page.goto("/operations/core?tab=users");
  await expect(page.getByRole("button", { name: "Legacy access" })).toHaveCount(0);
  await expect(page.getByRole("button", { name: "Manage roles" })).toHaveCount(0);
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
  await expect(editor.getByRole("tab", { name: "Roles" })).toHaveAttribute("aria-selected", "true");
  await expect(editor.getByRole("button", { name: /Report generator Active roles/ })).toBeVisible();
  const officer = editor.getByRole("row").filter({ hasText: "Admissions Officer" });
  await expect(officer).toHaveCount(1);
  await expect(officer).toContainText("Active");
  await expect(officer).toContainText("Institution-wide");
  await expect(editor.getByText(/No direct/)).toHaveCount(0);
  await editor.getByRole("tab", { name: "Effective access" }).click();
  await expect(officer).toContainText("Approve admission offers");
  await expect(officer).toContainText("Direct");
  await expect(editor.getByText("Legacy", { exact: true })).toHaveCount(0);
  await editor.getByRole("tab", { name: "Roles", exact: true }).click();
  const directGrant = editor
    .getByRole("table", { name: "Assignments" })
    .getByRole("row")
    .filter({ hasText: "Admissions Officer" });
  await expect(directGrant).toContainText("Institution-wide");
  await expect(directGrant.getByRole("button", { name: "Edit" })).toHaveCount(0);
  const removeOfficer = directGrant.getByRole("button", { name: "Remove" });
  await removeOfficer.click();
  await expect(directGrant).toContainText("To remove");
  await directGrant.getByRole("button", { name: "Undo" }).click();
  await removeOfficer.click();
  expect(writes).toEqual([]);
  await editor.getByRole("button", { name: "Save changes" }).click();
  await expect.poll(() => writes.length).toBe(1);
  expect(writes[0]).toEqual({
    path: "users/" + user.id + "/access-changes",
    body: {
      profile: null,
      changes: { selections: [], removals: [], originalRemovals: ["officer"] },
    },
  });
  await page.locator(".swal2-confirm").click();
  writes.length = 0;
  removalRequested = true;
  await edit.click();
  await expect(officer).toHaveCount(1);
  await expect(officer).toContainText("Active");
  await expect(officer).toContainText("Removal awaiting approval");
  await expect(officer.getByRole("button", { name: "Remove", exact: true })).toHaveCount(0);
  await officer.getByRole("button", { name: "About role approval" }).focus();
  await expect(
    page.getByText(/A reviewer must approve the change in Roles & Permissions/).first(),
  ).toBeVisible();
  await editor.getByRole("button", { name: "Cancel" }).click();
  directOnly = false;
  await edit.click();
  await expect(editor.getByText("Group · /staff/registry")).toBeVisible();
  await expect(editor.getByRole("link", { name: "Audit history" })).toHaveCount(0);
  await editor.getByRole("tab", { name: "Effective access" }).click();
  await expect(editor.getByRole("cell", { name: "Review applications" })).toBeVisible();
  await expect(editor.getByText("Group · /staff/registry")).toBeVisible();
  await expect(editor.getByRole("tab", { name: "Effective access" })).toHaveAttribute(
    "aria-selected",
    "true",
  );
  await editor.getByPlaceholder("Search permissions").fill("Review");
  await expect(editor.getByRole("cell", { name: "Review applications" })).toBeVisible();
  await editor.getByRole("tab", { name: "Roles", exact: true }).click();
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
  const editorUrl = page.url();
  await editor.getByRole("tab", { name: "Audit" }).click();
  await expect(editor.getByRole("region", { name: "Audit history" })).toBeVisible();
  await expect(add).toBeHidden();
  expect(sessionUsers).toEqual([]);
  await editor.getByRole("tab", { name: "Login sessions" }).click();
  await expect(editor.getByText("192.0.2.10")).toBeVisible();
  await expect(editor.getByText("macOS · Chrome")).toBeVisible();
  await expect(editor.getByText("FAILURE", { exact: true })).toBeVisible();
  await expect(editor.getByText("Unrecognised account")).toHaveCount(0);
  expect(sessionUsers).toEqual([user.id]);
  await editor.getByRole("tab", { name: "Activity history" }).click();
  await expect(editor.getByRole("region", { name: "Audit history" })).toBeVisible();
  expect(page.url()).toBe(editorUrl);
  await editor.getByRole("tab", { name: "Roles" }).click();
  await expect(drafts).toHaveCount(2);
  expect(detailRequests).toEqual(["compact-records/platform-users/" + user.id]);
  detailRequests.length = 0;
  await drafts.last().getByRole("button", { name: "Discard" }).click();
  await editor.getByRole("button", { name: "Discard" }).click();
  await editor.getByRole("button", { name: "Edit", exact: true }).click();
  await expect(editor.getByLabel("Ends at (optional)")).toBeVisible();
  await editor.getByRole("button", { name: "Undo" }).click();
  await editor.getByRole("button", { name: "Remove all", exact: true }).click();
  await page.getByRole("button", { name: "Mark for removal" }).click();
  await expect(editor.getByText("To remove", { exact: true })).toHaveCount(2);
  await expect(editor.getByText("Pending approval", { exact: true })).toBeVisible();
  await editor.getByRole("button", { name: "Undo" }).first().click();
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
  await editor
    .getByRole("row")
    .filter({ hasText: "Operations officer" })
    .getByRole("button", { name: "Remove", exact: true })
    .click();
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
  await page.goto(userRecordUrl + "?tab=audit");
  await expect(editor.getByRole("region", { name: "Audit history" })).toBeVisible();
  await editor.getByRole("button", { name: "Cancel" }).click();
  await page.getByRole("button", { name: "Audit & Reports" }).click();
  await expect(page.getByRole("region", { name: "Core activity" })).toBeVisible();
  await page.getByRole("tab", { name: "Login sessions" }).click();
  await expect(page.getByRole("region", { name: "Core activity" })).toHaveCount(0);
  await expect(page.getByRole("region", { name: "Login sessions" })).toBeVisible();
  const sessions = page.getByRole("region", { name: "Login sessions" });
  await expect(sessions.getByText("FAILURE", { exact: true })).toHaveCount(2);
  await expect(sessions.getByText("Unrecognised account")).toBeVisible();
  await page.getByRole("button", { name: "Workflow Tasks" }).click();
  await expect(page.getByRole("region", { name: "Workflow tasks" })).toBeVisible();
  await expect(page.getByText("Review access request")).toBeVisible();
  await page.getByRole("tab", { name: "Admissions tasks" }).click();
  await expect(page.getByTestId("admissions-workflow-tasks")).toBeVisible();
  await expect(page.getByRole("region", { name: "Workflow tasks" })).toHaveCount(0);
  await page.getByRole("button", { name: "Reference Data" }).click();
  await expect(page.getByText("Zimbabwe", { exact: true })).toBeVisible();
  const reference = page.getByLabel("Reference data", { exact: true });
  await reference.click();
  await expect(page.getByRole("option")).toHaveCount(13);
  await expect(page.getByRole("option", { name: /lookup/i })).toHaveCount(0);
  await page.getByPlaceholder("Search reference data").fill("Titl");
  await expect(page.getByRole("option")).toHaveCount(1);
  await page.getByRole("option", { name: "Titles", exact: true }).click();
  await expect(page.getByText("Doctor", { exact: true })).toBeVisible();
  await page.getByRole("button", { name: "Create title", exact: true }).click();
  const titleEditor = page.getByRole("dialog");
  await expect(titleEditor.getByText("Create title", { exact: true })).toBeVisible();
  await expect(titleEditor.getByLabel("Lookup set")).toHaveCount(0);
  await titleEditor.getByRole("button", { name: "Cancel" }).click();
  for (const name of [
    "Applicant categories",
    "Disability statuses",
    "Document types",
    "Genders",
    "Marital statuses",
    "Next of kin relationships",
    "Examination bodies",
    "O Level subjects",
    "A Level subjects",
    "O Level grades",
    "A Level grades",
  ]) {
    await reference.click();
    await page.getByRole("option", { name, exact: true }).click();
    await expect(page.getByRole("region", { name, exact: true })).toBeVisible();
  }
  await page.getByRole("link", { name: "Roles & Permissions" }).click();
  await expect(page.getByRole("tab", { name: "Effective access" })).toHaveCount(0);
  await expect(page.getByRole("tab", { name: /Group assignments/ })).toHaveCount(0);
  await expect(page.getByRole("button", { name: "Edit", exact: true }).first()).toBeVisible();
  await page.getByRole("button", { name: "Edit", exact: true }).first().click();
  const roleEditor = page.getByRole("region", { name: "Edit role" });
  await expect(roleEditor.getByRole("checkbox", { name: "Review applications" })).toBeChecked();
  await roleEditor.getByRole("button", { name: "Cancel" }).click();
  await page.getByRole("button", { name: "New role" }).click();
  const create = page.getByRole("region", { name: "New role" });
  await create.getByLabel("Role name").fill("Demo Reviewer");
  await create.getByRole("checkbox", { name: "Review applications" }).click();
  await create.getByLabel("Reason for change").fill("Mocked browser check");
  await create.getByRole("button", { name: "Submit for approval" }).click();
  await expect
    .poll(() => writes.map((w) => w.path))
    .toContain("authorization/role-versions/new-draft/submit");
  expect(writes.at(-2)?.body).toMatchObject({
    code: "DEMO_REVIEWER",
    name: "Demo Reviewer",
    scopeSlots: [{ scopeType: "INSTITUTION" }],
    grants: [{ capabilityCode: "ADMISSIONS_APPLICATION_REVIEW" }],
  });
  await expect(page.getByText("Role submitted for approval", { exact: true })).toBeVisible();
  await page.keyboard.press("Escape");
  await page.getByRole("button", { name: "Access settings" }).click();
  await expect(page.getByRole("tab", { name: /Group assignments/ })).toHaveAttribute(
    "aria-selected",
    "true",
  );
  await expect(page.getByLabel("Keycloak group path")).toBeVisible();
  await expect(page.getByLabel("User", { exact: true })).toHaveCount(0);
  await page.getByLabel("Keycloak group path").fill("/staff");
  await page.getByLabel("Role", { exact: true }).first().click();
  await page.getByRole("option", { name: /Application reviewer/ }).click();
  await expect(page.getByText("Choose an academic unit for each required scope.")).toBeVisible();
  expect(classicRequests).toEqual([]);
  await page.getByRole("button", { name: /Tasks, 1 pending approval/ }).click();
  const task = page.getByRole("link", { name: /Remove role.*Tariro Moyo/ });
  await expect(task).toBeVisible();
  await task.click();
  await expect(page).toHaveURL(new RegExp("approvalId=" + approvalId));
  await expect(page.getByText("Fixture removal request", { exact: true }).first()).toBeVisible();
  await page.getByRole("button", { name: "Approve", exact: true }).click();
  await page.getByRole("button", { name: "Approve change", exact: true }).click();
  await page
    .getByRole("dialog", { name: "Authorization change approved" })
    .getByRole("button", { name: "OK" })
    .click();
  await expect(page.getByRole("button", { name: /Tasks, 0 pending approvals/ })).toBeVisible();
  expect(writes.at(-1)?.path).toBe("authorization/approvals/" + approvalId + "/decision");
});
