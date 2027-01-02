import "../../../../tests/unit/support/academic-register";
// Author: Tinashe K
import { flushPromises, mount, type VueWrapper } from "@vue/test-utils";
import { computed, nextTick, onMounted, reactive, ref, watch } from "vue";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import AuthorizationPage from "../../pages/operations/authorization.vue";
import {
  clickButton,
  interactiveTableStubs,
  operationalStubs,
  setField,
} from "../../../../tests/unit/support/operational-page";

let wrapper: VueWrapper;
const request = vi.fn();
const showError = vi.fn();
const showSuccess = vi.fn();
const confirmAction = vi.fn(async () => true);

const publishedRole = {
  id: "role-1",
  code: "FACULTY_ADMISSIONS",
  name: "Faculty admissions",
  description: "Institution intake and faculty recommendation work.",
  status: "PUBLISHED",
  systemManaged: false,
  currentPublishedVersionId: "version-1",
  versions: [
    {
      id: "version-1",
      versionNumber: 1,
      status: "PUBLISHED",
      changeSummary: "Initial controlled role",
      scopeSlots: [
        { id: "slot-1", slotKey: "institution", scopeType: "INSTITUTION", required: true },
        {
          id: "slot-2",
          slotKey: "faculty",
          scopeType: "ACADEMIC_UNIT",
          required: true,
        },
      ],
      grants: [
        {
          id: "grant-1",
          capabilityCode: "ADMISSIONS_APPLICATION_REVIEW",
          capabilityName: "Review applications",
          serviceCode: "ADMISSIONS",
          scopeSlotKey: "institution",
        },
        {
          id: "grant-2",
          capabilityCode: "ADMISSIONS_ACADEMIC_UNIT_RECOMMEND",
          capabilityName: "Record academic recommendations",
          scopeSlotKey: "faculty",
        },
      ],
    },
    {
      id: "version-2",
      versionNumber: 2,
      status: "DRAFT",
      changeSummary: "Add selection preparation",
      scopeSlots: [
        { id: "slot-3", slotKey: "institution", scopeType: "INSTITUTION", required: true },
      ],
      grants: [
        {
          id: "grant-3",
          capabilityCode: "ADMISSIONS_SELECTION_APPROVE",
          capabilityName: "Approve selections",
          scopeSlotKey: "institution",
        },
      ],
    },
  ],
};

const pendingApproval = {
  id: "approval-1",
  targetType: "ROLE_ASSIGNMENT",
  targetId: "assignment-1",
  actionCode: "ACTIVATE",
  status: "PENDING",
  requestedByUserId: "maker-1",
  requestedAt: "2026-09-01T08:00:00Z",
  requestSnapshot: { roleCode: "FACULTY_ADMISSIONS", scopeBindings: { faculty: "unit-1" } },
};

const activeAssignment = {
  id: "assignment-1",
  principalType: "GROUP",
  principalReference: "/faculties/engineering/admissions",
  roleCode: "FACULTY_ADMISSIONS",
  roleName: "Faculty admissions",
  versionPolicy: "FLOATING",
  scopeBindings: { institution: "INSTITUTION", faculty: "unit-1" },
  startsAt: "2026-09-01T08:00:00Z",
  status: "ACTIVE",
};

const failedSyncEvent = {
  id: "sync-1",
  aggregateType: "ASSIGNMENT",
  aggregateId: "assignment-1",
  actionCode: "PROJECT_ASSIGNMENT",
  status: "FAILED",
  attemptCount: 2,
  nextAttemptAt: "2026-09-01T08:05:00Z",
  lastError: "Keycloak unavailable",
};

beforeEach(() => {
  vi.resetAllMocks();
  vi.stubGlobal("useRoute", () => ({ query: {} }));
  for (const [name, value] of Object.entries({
    computed,
    nextTick,
    onMounted,
    reactive,
    ref,
    watch,
  }))
    vi.stubGlobal(name, value);
  vi.stubGlobal("definePageMeta", vi.fn());
  vi.stubGlobal("useEmhareApi", () => ({
    request,
    errorMessage: (error: Error) => error.message,
  }));
  vi.stubGlobal("useEmhareAuth", () => ({
    hasPermission: () => true,
    canCheckRecord: () => true,
    isCurrentActor: () => false,
  }));
  vi.stubGlobal("useEmhareConfirm", () => ({ showError, showSuccess, confirmAction }));
  vi.stubGlobal("useAcademicSetup", () => ({
    remember: vi.fn(),
    overview: ref({
      governedRoles: [publishedRole],
      "/api/core/lookups/governedRoleVersions": [
        { id: "version-1", name: "Version 1", roleId: "role-1" },
      ],
      authorisationCapabilities: [
        "ADMISSIONS_APPLICATION_REVIEW",
        "ADMISSIONS_ACADEMIC_UNIT_RECOMMEND",
        "ADMISSIONS_SELECTION_APPROVE",
      ].map((code) => ({ id: code, code, name: code })),
      "/api/core/lookups/permissionServices": [{ id: "ADMISSIONS", name: "Admissions" }],
      "/api/core/lookups/permissionGroups": [
        { id: "ADMISSIONS_APPLICATIONS", name: "Applications · 2 permissions" },
      ],
      userPrincipals: [
        { id: "user-1", code: "Faculty Officer", name: "faculty@example.test", status: "ACTIVE" },
      ],
      academicUnits: [
        {
          id: "unit-1",
          code: "CMP",
          name: "Faculty of Computer Engineering",
          status: "ACTIVE",
        },
      ],
    }),
    ensureOverview: vi.fn(),
  }));
  request.mockImplementation(async (path: string, options?: { method?: string; body?: any }) => {
    if (options?.method === "POST") {
      if (path === "/api/core/authorization/roles") return publishedRole;
      if (path === "/api/core/authorization/roles/role-1/versions") return { id: "draft-3" };
      return {};
    }
    if (path.startsWith("/api/core/registers/authorisationCapabilities?")) {
      const values = [
        {
          id: "cap-1",
          code: "ADMISSIONS_APPLICATION_REVIEW",
          serviceCode: "ADMISSIONS",
          name: "Review applications",
          description: "Review institution applications.",
          riskLevel: "ELEVATED",
          allowedScopeTypes: ["INSTITUTION"],
          groups: [{ code: "ADMISSIONS_APPLICATIONS", name: "Applications" }],
          manifestVersion: "2026.09.01",
          assignable: true,
        },
        {
          id: "cap-2",
          code: "ADMISSIONS_ACADEMIC_UNIT_RECOMMEND",
          serviceCode: "ADMISSIONS",
          name: "Record academic recommendations",
          description: "Recommend within the bound academic unit.",
          riskLevel: "ELEVATED",
          allowedScopeTypes: ["ACADEMIC_UNIT"],
          groups: [
            { code: "ADMISSIONS_APPLICATIONS", name: "Applications" },
            { code: "ADMISSIONS_ACADEMIC_REVIEWS", name: "Academic reviews" },
          ],
          manifestVersion: "2026.09.01",
          assignable: true,
        },
        {
          id: "cap-3",
          code: "ADMISSIONS_SELECTION_APPROVE",
          serviceCode: "ADMISSIONS",
          name: "Approve selections",
          description: "Approve final selection outcomes.",
          riskLevel: "CRITICAL",
          allowedScopeTypes: ["INSTITUTION"],
          groups: [{ code: "ADMISSIONS_ACADEMIC_REVIEWS", name: "Academic reviews" }],
          manifestVersion: "2026.09.01",
          assignable: true,
        },
        {
          id: "cap-4",
          code: "ADMISSIONS_LEGACY_REVIEW",
          serviceCode: "ADMISSIONS",
          name: "Legacy review",
          description: "Retired legacy capability.",
          riskLevel: "STANDARD",
          allowedScopeTypes: ["INSTITUTION"],
          manifestVersion: "2026.08.01",
          assignable: false,
        },
      ];
      const items = path.includes("groupCode=ADMISSIONS_APPLICATIONS")
        ? values.slice(0, 2)
        : values;
      return { items, totalElements: items.length, counts: { assignable: 3, services: 1 } };
    }
    if (path.startsWith("/api/core/registers/governedRoles?"))
      return { items: [{ ...publishedRole, versions: [] }], totalElements: 1 };
    if (path.startsWith("/api/core/registers/governedRoleVersions?")) {
      const params = new URL(path, "https://example.org").searchParams;
      const id = params.get("ids");
      const items = publishedRole.versions.filter((version) => !id || version.id === id);
      return { items, totalElements: items.length };
    }
    if (path.startsWith("/api/core/registers/authorisationApprovals?"))
      return { items: [pendingApproval], totalElements: 1 };
    if (path.startsWith("/api/core/registers/keycloakSync?"))
      return { items: [failedSyncEvent], totalElements: 1, counts: { failed: 1, pending: 1 } };
    if (path.startsWith("/api/core/registers/governedAssignments?"))
      return { items: [activeAssignment], totalElements: 1 };
    if (path.startsWith("/api/core/lookups/permissionServices?"))
      return { items: [{ id: "ADMISSIONS" }], totalElements: 1 };
    throw new Error(`Unexpected request: ${path}`);
  });
});

afterEach(() => {
  wrapper?.unmount();
  vi.unstubAllGlobals();
});

async function renderPage() {
  wrapper = mount(AuthorizationPage, { global: { stubs: operationalStubs } });
  await flushPromises();
}

describe("Authorization governance workspace", () => {
  it("explains and displays mixed-scope, versioned roles", async () => {
    await renderPage();

    expect(wrapper.text()).toContain("Roles & Permissions");
    expect(wrapper.text()).toContain("Faculty admissions");
    expect(wrapper.text()).not.toContain("Institution intake and faculty recommendation work");
    expect(request).not.toHaveBeenCalledWith(
      expect.stringContaining("registers/governedRoleVersions"),
    );
    expect(wrapper.text()).not.toContain("Initial controlled role");
    await clickButton(wrapper, "Faculty admissions");
    expect(request).toHaveBeenCalledWith(
      "/api/core/registers/governedRoleVersions?page=0&size=25&roleId=role-1",
    );
    expect(wrapper.text()).toContain("Initial controlled role");
    await clickButton(wrapper, "View permissions");
    expect(wrapper.text()).toContain("2 permissions");
    await clickButton(wrapper, "Hide permissions");
    await clickButton(wrapper, "Faculty admissions");
    expect(wrapper.text()).not.toContain("Initial controlled role");
    expect(wrapper.text()).toContain("Active");
  });

  it("creates a mixed role by selecting compatible permissions then submits exactly its new draft", async () => {
    await renderPage();
    await clickButton(wrapper, "New role");
    await setField(wrapper, "Role name", "Mixed reviewer");
    await setField(wrapper, "Reason for change", "Faculty admissions");
    const checks = () => wrapper.findAll('input[type="checkbox"]');
    expect(checks()[1]!.attributes("disabled")).toBeDefined();
    await checks()[0]!.setValue(true);
    await checks()[0]!.setValue(false);
    await checks()[0]!.setValue(true);
    await setField(wrapper, "Access scope", "ACADEMIC_UNIT");
    await checks()[1]!.setValue(true);
    await setField(wrapper, "Access scope", "INSTITUTION");
    expect((checks()[0]!.element as HTMLInputElement).checked).toBe(true);
    await wrapper.get("#authorization-role-form").trigger("submit");
    await flushPromises();
    expect(request).toHaveBeenCalledWith("/api/core/authorization/roles", {
      method: "POST",
      body: expect.objectContaining({
        code: "MIXED_REVIEWER",
        grants: [
          { capabilityCode: "ADMISSIONS_APPLICATION_REVIEW", scopeSlotKey: "institution" },
          { capabilityCode: "ADMISSIONS_ACADEMIC_UNIT_RECOMMEND", scopeSlotKey: "academicUnit" },
        ],
      }),
    });
    expect(request).toHaveBeenCalledWith("/api/core/authorization/role-versions/version-1/submit", {
      method: "POST",
    });
  });

  it("routes former individual assignment links to the user profile", async () => {
    const navigate = vi.fn();
    vi.stubGlobal("navigateTo", navigate);
    vi.stubGlobal("useRoute", () => ({ query: { tab: "assignments", userId: "user-1" } }));
    await renderPage();
    expect(navigate).toHaveBeenCalledWith(
      {
        path: "/operations/core",
        query: {
          tab: "users",
          recordKind: "platform-users",
          recordId: "user-1",
          recordAction: "edit",
        },
      },
      { replace: true },
    );
  });
  it("allows only groups in the assignment form, checking scopes, dates and duplicates", async () => {
    await renderPage();
    const page = wrapper.vm as any;
    await clickButton(wrapper, "Access settings");
    expect(wrapper.text()).not.toContain("Assign to");
    expect(wrapper.find('[data-label="User"]').exists()).toBe(false);
    await setField(wrapper, "Keycloak group path", "/faculty");
    await setField(wrapper, "Role", "role-1");
    await page.requestAssignment();
    expect(wrapper.text()).toContain("Choose an academic unit");
    await setField(wrapper, "Faculty", "unit-1");
    page.assignments = [{ ...activeAssignment, roleBundleId: "role-1" }];
    expect(page.assignmentIssue).toContain("already active");
    page.assignmentForm.startsAt = "2027-12-01T08:30";
    page.assignmentForm.endsAt = "2027-11-01T08:30";
    expect(page.assignmentIssue).toContain("after the start");
    expect(confirmAction).not.toHaveBeenCalled();
  });
  it("creates the next immutable version and submits a draft through maker-checker", async () => {
    await renderPage();
    await clickButton(wrapper, "Edit");
    expect(wrapper.text()).toContain("Edit role");

    expect(
      wrapper
        .findAll("input[type=checkbox]")
        .filter((input) => (input.element as HTMLInputElement).checked),
    ).toHaveLength(1);
    await setField(wrapper, "Reason for change", "Clarify the governed scope");
    await wrapper.get("#authorization-role-form").trigger("submit");
    await flushPromises();

    expect(request).toHaveBeenCalledWith(
      "/api/core/authorization/roles/role-1/versions",
      expect.objectContaining({ method: "POST" }),
    );

    await clickButton(wrapper, "Faculty admissions");
    confirmAction.mockResolvedValueOnce(false);
    await clickButton(wrapper, "Submit for approval");
    expect(request).not.toHaveBeenCalledWith(
      "/api/core/authorization/role-versions/version-2/submit",
      expect.anything(),
    );
    confirmAction.mockResolvedValueOnce(true);
    await clickButton(wrapper, "Submit for approval");
    expect(request).toHaveBeenCalledWith("/api/core/authorization/role-versions/version-2/submit", {
      method: "POST",
    });
  });

  it("adds a whole permission group to a draft role, skipping incompatible scopes", async () => {
    await renderPage();
    await clickButton(wrapper, "Access settings");
    await clickButton(wrapper, "Permission catalogue");
    expect(wrapper.text()).toContain("Academic reviews");
    await clickButton(wrapper, "Back to roles");
    await clickButton(wrapper, "New role");

    await setField(wrapper, "Role name", "Applications reader");
    await setField(wrapper, "Reason for change", "Grant the applications group");
    await clickButton(wrapper, "Add group permissions");
    expect(showError).toHaveBeenCalledWith("Choose what to add", expect.any(String));

    await setField(wrapper, "Service", "ADMISSIONS");
    expect(wrapper.text()).toContain("Applications · 2 permissions");
    await setField(wrapper, "Permission group", "ADMISSIONS_APPLICATIONS");
    await setField(wrapper, "Scope for added permissions", "institution");
    await clickButton(wrapper, "Add group permissions");
    expect(showSuccess).toHaveBeenCalledWith(
      "1 permission added",
      expect.stringContaining("cannot be bound to a institution scope"),
    );

    await clickButton(wrapper, "Add group permissions");
    expect(showSuccess).toHaveBeenLastCalledWith(
      "0 permissions added",
      expect.stringContaining("1 were already in this role."),
    );
    await wrapper.get("#authorization-role-form").trigger("submit");
    await flushPromises();
    expect(request).toHaveBeenCalledWith(
      "/api/core/authorization/roles",
      expect.objectContaining({
        method: "POST",
        body: expect.objectContaining({
          grants: [
            { capabilityCode: "ADMISSIONS_APPLICATION_REVIEW", scopeSlotKey: "institution" },
          ],
        }),
      }),
    );
  });

  it("validates incomplete role definitions before calling the API", async () => {
    await renderPage();
    await clickButton(wrapper, "New role");
    await wrapper.get("#authorization-role-form").trigger("submit");
    await flushPromises();

    expect(showError).toHaveBeenCalledWith(
      "Complete the role definition",
      expect.stringContaining("required"),
    );
  });

  it("requests pinned group assignments, loads the register, and requests revocation", async () => {
    await renderPage();
    await clickButton(wrapper, "Access settings");

    await (wrapper.vm as any).loadAssignments();
    await clickButton(wrapper, "Request assignment");
    expect(showError).toHaveBeenCalledWith("Choose a principal", expect.any(String));
    expect(showError).toHaveBeenCalledWith("Choose a principal and role", expect.any(String));

    await setField(wrapper, "Keycloak group path", "/faculties/engineering/admissions");
    await setField(wrapper, "Role", "role-1");
    await setField(wrapper, "Version policy", "PINNED");
    await setField(wrapper, "Published version", "version-1");
    expect(
      wrapper
        .findAllComponents({ name: "AcademicSelectStub" })
        .find((item) => item.props("resource") === "/api/core/lookups/governedRoleVersions")
        ?.props("params"),
    ).toEqual({ roleId: publishedRole.id });
    await setField(wrapper, "Faculty", "unit-1");
    await setField(wrapper, "Starts at", "2026-09-01T08:00");
    await setField(wrapper, "Ends at", "2026-12-01T08:00");

    confirmAction.mockResolvedValueOnce(false);
    await clickButton(wrapper, "Request assignment");
    confirmAction.mockResolvedValueOnce(true);
    await clickButton(wrapper, "Request assignment");
    expect(request).toHaveBeenCalledWith(
      "/api/core/authorization/assignments",
      expect.objectContaining({
        method: "POST",
        body: expect.objectContaining({
          principalType: "GROUP",
          principalReference: "/faculties/engineering/admissions",
          versionPolicy: "PINNED",
          roleVersionId: "version-1",
          scopeBindings: { institution: "INSTITUTION", faculty: "unit-1" },
        }),
      }),
    );

    await clickButton(wrapper, "Review assignments");
    expect(wrapper.text()).toContain("Role assignments");
    expect(wrapper.text()).toContain("Faculty admissions");
    confirmAction.mockResolvedValueOnce(false);
    await clickButton(wrapper, "Request revocation");
    confirmAction.mockResolvedValueOnce(true);
    await clickButton(wrapper, "Request revocation");
    expect(request).toHaveBeenCalledWith(
      "/api/core/authorization/assignments/assignment-1/revocation",
      { method: "POST" },
    );
  });

  it("decides approvals, retries drift, and synchronizes manifests", async () => {
    await renderPage();

    await clickButton(wrapper, "Approvals");
    expect(wrapper.text()).toContain("Approval queue");
    confirmAction.mockResolvedValueOnce(false);
    await clickButton(wrapper, "Approve");
    confirmAction.mockResolvedValueOnce(true);
    await clickButton(wrapper, "Approve");
    expect(request).toHaveBeenCalledWith(
      "/api/core/authorization/approvals/approval-1/decision",
      expect.objectContaining({
        method: "POST",
        body: expect.objectContaining({ approved: true }),
      }),
    );
    await clickButton(wrapper, "Reject");
    expect(request).toHaveBeenCalledWith(
      "/api/core/authorization/approvals/approval-1/decision",
      expect.objectContaining({
        method: "POST",
        body: expect.objectContaining({ approved: false }),
      }),
    );

    await clickButton(wrapper, "Access settings");
    await clickButton(wrapper, "Keycloak sync");
    expect(wrapper.text()).toContain("Keycloak unavailable");
    await clickButton(wrapper, "Retry");
    expect(request).toHaveBeenCalledWith("/api/core/authorization/keycloak-sync/sync-1/retry", {
      method: "POST",
    });

    await clickButton(wrapper, "Permission catalogue");
    expect(wrapper.text()).toContain("Retired");
    await clickButton(wrapper, "Sync service manifests");
    // ADR-0023: services publish their permissions; Core collects every manifest.
    expect(request).toHaveBeenCalledWith("/api/core/authorization/capability-manifests/collect", {
      method: "POST",
    });
  });

  it("surfaces load and action failures without leaving busy state behind", async () => {
    request.mockRejectedValueOnce(new Error("catalogue offline"));
    await renderPage();
    expect(showError).toHaveBeenCalledWith(
      "Authorization governance could not be loaded",
      "catalogue offline",
    );

    wrapper.unmount();
    const normalRequest = request.getMockImplementation();
    request.mockImplementation(async (path: string, options?: { method?: string; body?: any }) => {
      if (path === "/api/core/authorization/role-versions/version-2/submit") {
        throw new Error("submit failed");
      }
      return normalRequest?.(path, options);
    });
    await renderPage();
    await clickButton(wrapper, "Faculty admissions");
    await clickButton(wrapper, "Submit for approval");
    expect(showError).toHaveBeenCalledWith(
      "Authorization operation could not be completed",
      "submit failed",
    );
  });

  it.each([true, false])("records a Sysadmin self-decision with approved=%s", async (approved) => {
    vi.stubGlobal("useEmhareAuth", () => ({
      hasPermission: () => true,
      canCheckRecord: () => true,
      isCurrentActor: () => true,
    }));
    await renderPage();
    await clickButton(wrapper, "Approvals");
    await clickButton(wrapper, approved ? "Approve" : "Reject");
    expect(confirmAction).toHaveBeenCalledWith(
      expect.objectContaining({
        text: expect.stringContaining("Sysadmin override"),
      }),
    );
    expect(request).toHaveBeenCalledWith("/api/core/authorization/approvals/approval-1/decision", {
      method: "POST",
      body: { approved, comment: "Sysadmin decision on own authorization request." },
    });
  });

  it("keeps an ordinary maker from opening the self-decision dialog", async () => {
    vi.stubGlobal("useEmhareAuth", () => ({
      hasPermission: () => true,
      canCheckRecord: () => false,
      isCurrentActor: () => true,
    }));
    await renderPage();
    await clickButton(wrapper, "Approvals");
    expect(
      wrapper
        .findAll("button")
        .filter((button) => ["Approve", "Reject"].includes(button.text()))
        .every((button) => button.element.disabled),
    ).toBe(true);
    await (
      wrapper.vm as unknown as {
        decideApproval: (request: typeof pendingApproval, approved: boolean) => Promise<void>;
      }
    ).decideApproval(pendingApproval, true);
    expect(confirmAction).not.toHaveBeenCalled();
  });

  it("loads only datasets permitted to a restricted administrator", async () => {
    vi.stubGlobal("useEmhareAuth", () => ({ hasPermission: () => false }));
    await renderPage();

    expect(request).not.toHaveBeenCalled();
    expect(wrapper.findAll("nav button")).toHaveLength(0);
    expect(wrapper.find('button[aria-busy="true"]').exists()).toBe(false);
  });

  it("fails closed across role, assignment and manifest operations", async () => {
    await renderPage();
    const page = wrapper.vm as unknown as Record<string, any>;

    page.openRoleVersion({ ...publishedRole, currentPublishedVersionId: null, versions: [] });
    expect(page.roleDrawerOpen).toBe(false);
    page.openRoleCreation();
    await flushPromises();
    expect(page.roleForm.scopeSlots).toHaveLength(1);
    expect(page.roleForm.grants).toHaveLength(0);
    Object.assign(page.roleForm, {
      code: "ERROR_ROLE",
      name: "Error role",
      changeSummary: "Exercise failure",
      grants: [{ capabilityCode: "ADMISSIONS_APPLICATION_REVIEW", scopeSlotKey: "institution" }],
    });
    request.mockRejectedValueOnce(new Error("role unavailable"));
    await page.saveRole();
    expect(showError).toHaveBeenCalledWith(
      "Role definition could not be saved",
      "role unavailable",
    );
    expect(page.saving).toBe(false);

    page.assignmentForm.groupPath = "/faculty/review";
    page.assignmentForm.roleBundleId = "role-1";
    await nextTick();
    await flushPromises();
    page.assignmentForm.scopeBindings.faculty = "unit-1";
    confirmAction.mockResolvedValueOnce(true);
    request.mockRejectedValueOnce(new Error("assignment unavailable"));
    await page.requestAssignment();
    expect(showError).toHaveBeenCalledWith(
      "Role assignment could not be requested",
      "assignment unavailable",
    );

    request.mockRejectedValueOnce(new Error("register unavailable"));
    await page.loadAssignments();
    expect(showError).toHaveBeenCalledWith(
      "Assignments could not be loaded",
      "register unavailable",
    );

    request.mockRejectedValueOnce(new Error("manifest unavailable"));
    await page.synchronizeServiceManifests();
    expect(showError).toHaveBeenCalledWith(
      "Capability catalogue could not be synchronized",
      "manifest unavailable",
    );
    expect(page.operatingId).toBeNull();
  });

  it("resolves floating self and institution scopes without optional dates", async () => {
    const selfRole = {
      ...publishedRole,
      id: "role-self",
      currentPublishedVersionId: "version-self",
      versions: [
        {
          ...publishedRole.versions[0],
          id: "version-self",
          scopeSlots: [
            {
              id: "scope-institution",
              slotKey: "institution",
              scopeType: "INSTITUTION",
              required: true,
            },
            { id: "scope-self", slotKey: "owner", scopeType: "SELF", required: true },
          ],
        },
      ],
    };
    const originalRequest = request.getMockImplementation()!;
    request.mockImplementation(async (path: string, options?: { method?: string; body?: any }) => {
      if (path.startsWith("/api/core/registers/governedRoles?") && !options?.method) {
        return { items: [publishedRole, selfRole], totalElements: 2 };
      }
      if (path.startsWith("/api/core/registers/governedRoleVersions?"))
        return { items: selfRole.versions, totalElements: 1 };
      return originalRequest(path, options);
    });
    await renderPage();
    const page = wrapper.vm as unknown as Record<string, any>;
    page.assignmentForm.groupPath = "/review";
    page.assignmentForm.roleBundleId = "role-self";
    await flushPromises();
    expect(page.assignmentForm.scopeBindings).toEqual({
      institution: "INSTITUTION",
      owner: "SELF",
    });
    confirmAction.mockResolvedValueOnce(true);
    await page.requestAssignment();
    expect(request).toHaveBeenCalledWith(
      "/api/core/authorization/assignments",
      expect.objectContaining({
        body: expect.objectContaining({
          roleVersionId: null,
          startsAt: null,
          endsAt: null,
          scopeBindings: { institution: "INSTITUTION", owner: "SELF" },
        }),
      }),
    );
  });
});

it("filters and sorts governed roles on the server and recovers from a disappearing last page", async () => {
  await renderPage();
  const page = wrapper.vm as unknown as Record<string, any>;
  request.mockClear();
  Object.assign(page.roleRegister.query, {
    search: "Research",
    sort: "code",
    direction: "desc",
    filter: "status",
    value: "ACTIVE",
  });
  await page.roleRegister.change(3);
  expect(request).toHaveBeenCalledWith(
    "/api/core/registers/governedRoles?page=2&size=25&summary=true&search=Research&sort=code&direction=desc&filter.status=ACTIVE",
  );
  expect(page.roleRegister.query.page).toBe(1);
  expect(page.roleRegister.busy).toBe(false);
  expect(page.roleRegister.total).toBe(1);
  request.mockRejectedValueOnce(Error("Unavailable"));
  await page.roleRegister.change();
  expect(showError).toHaveBeenCalledWith("Register unavailable", "Unavailable");
  expect(page.roles).toEqual([]);
});
it("hydrates a published role outside the current page and ignores stale page responses", async () => {
  await renderPage();
  const page = wrapper.vm as unknown as Record<string, any>;
  let release!: (value: unknown) => void;
  request.mockImplementationOnce(
    () =>
      new Promise((resolve) => {
        release = resolve;
      }),
  );
  const stale = page.roleRegister.load();
  await page.roleRegister.load();
  release({ items: [], totalElements: 0 });
  await stale;
  expect(page.roles).toHaveLength(1);
  request.mockResolvedValueOnce({ items: [{ ...publishedRole, id: "outside" }], totalElements: 1 });
  page.assignmentForm.roleBundleId = "outside";
  await flushPromises();
  expect(request).toHaveBeenCalledWith(
    "/api/core/registers/governedRoles?page=0&size=1&summary=true&ids=outside",
  );
  expect(page.selectedRole.id).toBe("outside");
  request.mockRejectedValueOnce(Error("No longer assigned"));
  page.assignmentForm.roleBundleId = "unavailable";
  await flushPromises();
  expect(showError).toHaveBeenCalledWith("Role unavailable", "No longer assigned");
});

it("searches the roles register after typing and skips unscoped assignment requests", async () => {
  await renderPage();
  await wrapper.get('[aria-label="Search roles"]').setValue("Main & Admin");
  await vi.waitFor(() =>
    expect(request).toHaveBeenCalledWith(
      "/api/core/registers/governedRoles?page=0&size=25&summary=true&search=Main+%26+Admin",
    ),
  );
  request.mockClear();
  await (wrapper.vm as any).assignmentRegister.load();
  expect(request).not.toHaveBeenCalled();
});

it("offers subsequent permissions only on request, and reports group fetch errors", async () => {
  await renderPage();
  const vm = wrapper.vm as unknown as Record<string, any>;
  vm.openRoleCreation();
  Object.assign(vm.groupSelection, {
    serviceCode: "ADMISSIONS",
    groupCode: "ALL",
    scopeSlotKey: "institution",
  });
  await flushPromises();
  request.mockResolvedValueOnce({
    items: [{ code: "VIEW", allowedScopeTypes: ["INSTITUTION"] }],
    totalElements: 102,
  });
  await clickButton(wrapper, "Add group permissions");
  expect(wrapper.text()).toContain("Add next permissions");
  expect(request).toHaveBeenCalledWith(
    "/api/core/registers/authorisationCapabilities?page=0&size=100&assignable=true&serviceCode=ADMISSIONS",
  );
  request.mockRejectedValueOnce(Error("Network unavailable"));
  await clickButton(wrapper, "Add next permissions");
  expect(showError).toHaveBeenCalledWith("Permissions unavailable", "Network unavailable");
  request.mockResolvedValueOnce({
    items: [{ code: "REVIEW", allowedScopeTypes: ["INSTITUTION"] }],
    totalElements: 102,
  });
  await clickButton(wrapper, "Add next permissions");
  expect(
    vm.roleForm.grants.map((grant: { capabilityCode: string }) => grant.capabilityCode),
  ).toEqual(["VIEW", "REVIEW"]);
  expect(request).toHaveBeenCalledWith(
    "/api/core/registers/authorisationCapabilities?page=1&size=100&assignable=true&serviceCode=ADMISSIONS",
  );
  expect(vm.grantPage).toBe(0);
});

it.each([true, false])(
  "ignores stale selected-role lookups and superseded page errors, reject=%s",
  async (reject) => {
    await renderPage();
    const vm = wrapper.vm as unknown as Record<string, any>;
    let settle!: () => void;
    request.mockImplementationOnce(
      () =>
        new Promise((resolve, fail) => {
          settle = () =>
            reject ? fail(Error("Stale")) : resolve({ ...publishedRole, id: "stale" });
        }),
    );
    vm.assignmentForm.roleBundleId = "stale";
    await nextTick();
    vm.assignmentForm.roleBundleId = publishedRole.id;
    await nextTick();
    settle();
    await flushPromises();
    expect(vm.selectedRole.id).toBe(publishedRole.id);
    request.mockImplementationOnce(
      () =>
        new Promise((_, fail) => {
          settle = () => fail(Error("Stale register"));
        }),
    );
    const oldPage = vm.roleRegister.change(2);
    await vm.roleRegister.change(1);
    settle();
    await oldPage;
    expect(showError).not.toHaveBeenCalled();
    expect(vm.roleRegister.total).toBe(1);
  },
);

it("renders an incomplete role catalogue and empty approvals and sync queues under restricted access", async () => {
  vi.stubGlobal("useEmhareAuth", () => ({
    hasPermission: (code: string) => code !== "CORE_AUTHORIZATION_ROLE_MANAGE",
    canCheckRecord: () => true,
    isCurrentActor: () => false,
  }));
  await renderPage();
  const vm = wrapper.vm as unknown as Record<string, any>;
  vm.roles = [
    {
      ...publishedRole,
      currentPublishedVersionId: null,
      description: null,
      systemManaged: true,
      versions: [
        {
          ...publishedRole.versions[0],
          grants: [{ capabilityCode: "READ", scopeSlotKey: "institution", capabilityName: null }],
        },
      ],
    },
  ];
  await nextTick();
  expect(wrapper.text()).toContain("Faculty admissions");
  expect(wrapper.text()).not.toContain("Edit");
  vm.activeDataset = "approvals";
  vm.approvals = [];
  await nextTick();
  expect(wrapper.findAll("article")).toHaveLength(0);
  vm.syncEvents = [{ ...failedSyncEvent, nextAttemptAt: null, lastError: null }];
  vm.activeDataset = "sync";
  await nextTick();
  expect(wrapper.text()).not.toContain("Keycloak unavailable");
  vm.syncEvents = [];
  await nextTick();
  expect(wrapper.findAll("article")).toHaveLength(0);
});

it("requests only the next 25 published role entries when paging", async () => {
  const original = request.getMockImplementation()!;
  request.mockImplementation(async (path: string, options?: { method?: string; body?: any }) => {
    if (path.startsWith("/api/core/registers/governedRoles?")) {
      return {
        items: [
          {
            ...publishedRole,
            name: path.includes("page=1") ? "Second-page role" : "First-page role",
          },
        ],
        totalElements: 26,
      };
    }
    return original(path, options);
  });
  wrapper = mount(AuthorizationPage, {
    global: { stubs: { ...operationalStubs, UPagination: interactiveTableStubs.UPagination } },
  });
  await flushPromises();
  expect(wrapper.text()).toContain("First-page role");
  expect(request).not.toHaveBeenCalledWith(
    "/api/core/registers/governedRoles?page=1&size=25&summary=true",
  );
  await clickButton(wrapper, "Next");
  expect(request).toHaveBeenCalledWith(
    "/api/core/registers/governedRoles?page=1&size=25&summary=true",
  );
  expect(wrapper.text()).toContain("Second-page role");
  expect(wrapper.text()).not.toContain("First-page role");
});

it("keeps active assignments and editor usable across a rolling Core upgrade", async () => {
  await renderPage();
  const vm = wrapper.vm as unknown as Record<string, any>;
  vm.roles = [publishedRole];
  await flushPromises();
  request.mockClear();
  await clickButton(wrapper, "Faculty admissions");
  expect(wrapper.text()).toContain("Initial controlled role");
  await clickButton(wrapper, "View permissions");
  expect(wrapper.text()).toContain("2 permissions");
  vm.assignmentForm.roleBundleId = publishedRole.id;
  await flushPromises();
  expect(vm.selectedAssignmentVersion.id).toBe("version-1");
  await vm.openRoleVersion(publishedRole);
  expect(vm.roleForm.grants).toHaveLength(2);
  expect(request).not.toHaveBeenCalledWith(expect.stringContaining("governedRoleVersions"));
});
it("sends version filters and pagination to the selected role only", async () => {
  await renderPage();
  await clickButton(wrapper, "Faculty admissions");
  await wrapper.get('[aria-label="Search role versions"]').setValue("old");
  await wrapper.get('[aria-label="Version status"]').setValue("SUPERSEDED");
  await wrapper.get('[aria-label="Version order"]').setValue("asc");
  await flushPromises();
  expect(request).toHaveBeenCalledWith(
    "/api/core/registers/governedRoleVersions?page=0&size=25&roleId=role-1&search=old&sort=versionNumber&direction=asc&filter.status=SUPERSEDED",
  );
  request.mockRejectedValueOnce(Error("Offline"));
  await clickButton(wrapper, "View permissions");
  expect(showError).toHaveBeenCalledWith("Permissions unavailable", "Offline");
  request.mockRejectedValueOnce(Error("Offline"));
  await clickButton(wrapper, "Edit");
  expect(showError).toHaveBeenCalledWith("Role version unavailable", "Offline");
});
it("clears published scope bindings when a stale or missing version is selected", async () => {
  await renderPage();
  const vm = wrapper.vm as unknown as Record<string, any>;
  vm.assignmentForm.roleBundleId = "role-1";
  await flushPromises();
  vm.assignmentForm.versionPolicy = "PINNED";
  vm.assignmentForm.roleVersionId = "gone";
  await flushPromises();
  expect(vm.assignmentForm.scopeBindings).toEqual({});
  expect(vm.selectedAssignmentVersion).toBeUndefined();
  expect(showError).toHaveBeenCalledWith(
    "Published role unavailable",
    "The selected role version is no longer published.",
  );
});

it.each([true, false])(
  "cancels a superseded permission expansion when history closes, rejected=%s",
  async (rejected) => {
    await renderPage();
    await clickButton(wrapper, "Faculty admissions");
    const pending = Promise.withResolvers<unknown>();
    request.mockReturnValueOnce(pending.promise);
    await clickButton(wrapper, "View permissions");
    await clickButton(wrapper, "Faculty admissions");
    if (rejected) pending.reject(Error("Obsolete permissions"));
    else pending.resolve({ items: publishedRole.versions, totalElements: 1 });
    await flushPromises();
    expect(showError).not.toHaveBeenCalled();
    expect((wrapper.vm as unknown as { permissions?: unknown }).permissions).toBeUndefined();
  },
);
it.each([true, false])(
  "discards late published bindings after the assignment role is cleared, rejected=%s",
  async (rejected) => {
    await renderPage();
    const vm = wrapper.vm as unknown as {
      assignmentForm: {
        roleBundleId: string;
        roleVersionId: string;
        scopeBindings: Record<string, string>;
      };
    };
    const pending = Promise.withResolvers<unknown>();
    request.mockReturnValueOnce(pending.promise);
    vm.assignmentForm.roleBundleId = publishedRole.id;
    await flushPromises();
    vm.assignmentForm.roleBundleId = "";
    await flushPromises();
    if (rejected) pending.reject(Error("Obsolete role"));
    else pending.resolve({ items: publishedRole.versions, totalElements: 1 });
    await flushPromises();
    expect(showError).not.toHaveBeenCalled();
    expect(vm.assignmentForm.scopeBindings).toEqual({});
    expect(vm.assignmentForm.roleVersionId).toBe("");
  },
);
it("does not overwrite a newly opened role editor when the previous version request fails", async () => {
  await renderPage();
  const pending = Promise.withResolvers<unknown>();
  request.mockReturnValueOnce(pending.promise);
  await clickButton(wrapper, "Edit");
  await clickButton(wrapper, "New role");
  pending.reject(Error("Superseded version"));
  await flushPromises();
  expect(showError).not.toHaveBeenCalled();
  expect(wrapper.find("#authorization-role-form").exists()).toBe(true);
});
it("pages version history independently and resets to the first page on search", async () => {
  wrapper = mount(AuthorizationPage, {
    global: { stubs: { ...operationalStubs, UPagination: interactiveTableStubs.UPagination } },
  });
  await flushPromises();
  request.mockResolvedValueOnce({ items: publishedRole.versions, totalElements: 26 });
  await clickButton(wrapper, "Faculty admissions");
  request.mockResolvedValueOnce({
    items: [{ ...publishedRole.versions[0], changeSummary: "From earlier page" }],
    totalElements: 26,
  });
  await clickButton(wrapper, "Next");
  expect(request).toHaveBeenCalledWith(
    "/api/core/registers/governedRoleVersions?page=1&size=25&roleId=role-1",
  );
  expect(wrapper.text()).toContain("From earlier page");
  request.mockResolvedValueOnce({ items: [], totalElements: 0 });
  await wrapper.get('[aria-label="Search role versions"]').setValue("missing");
  await wrapper.get('section[aria-label="Faculty admissions versions"] form').trigger("submit");
  await flushPromises();
  expect(request).toHaveBeenCalledWith(
    "/api/core/registers/governedRoleVersions?page=0&size=25&roleId=role-1&search=missing",
  );
  expect(wrapper.text()).toContain("No versions match.");
});

it("rejects partial group paths and shows the actual scope and expiry when reviewing a group", async () => {
  await renderPage();
  await clickButton(wrapper, "Access settings");

  await setField(wrapper, "Keycloak group path", "staff");
  await setField(wrapper, "Role", "role-1");
  expect(wrapper.text()).toContain("Enter the full group path");
  await setField(wrapper, "Keycloak group path", "/staff");
  const page = wrapper.vm as any;
  page.assignments = [
    { ...activeAssignment, scopeBindings: { owner: "SELF" }, endsAt: "2027-08-01T00:00:00Z" },
  ];
  await flushPromises();
  expect(wrapper.text()).toContain("Own records");
  expect(wrapper.text()).toContain("ends");
});

it("keeps role administration focused on roles and approvals", async () => {
  await renderPage();
  expect(wrapper.get("nav").text()).toBe("RolesApprovals");
  expect(wrapper.text()).not.toMatch(
    /Effective access|Role bundles|Group assignments|Capability catalogue/i,
  );
  expect(wrapper.get("table").text()).toContain("Faculty admissions");
  await clickButton(wrapper, "New role");
  expect(wrapper.text()).toContain("Review applications");
  expect(wrapper.text()).not.toContain("Legacy review");
});

it("searches permissions across services, handles paging and ignores stale results", async () => {
  wrapper = mount(AuthorizationPage, {
    global: { stubs: { ...operationalStubs, UPagination: interactiveTableStubs.UPagination } },
  });
  await flushPromises();
  await clickButton(wrapper, "New role");
  const vm = wrapper.vm as any;
  const pending = Promise.withResolvers<unknown>();
  request.mockReturnValueOnce(pending.promise);
  const first = vm.loadChoices("ADMISSIONS");
  const search = wrapper.get('[aria-label="Search permissions"]');
  await search.setValue("review");
  await vi.waitFor(() =>
    expect(request).toHaveBeenCalledWith(
      "/api/core/registers/authorisationCapabilities?page=0&size=50&assignable=true&search=review",
    ),
  );
  pending.resolve({ items: [], totalElements: 0 });
  await first;
  expect(wrapper.text()).toContain("Review applications");
  await search.setValue("");
  await vi.waitFor(() => expect(vm.selectedService).toBe("ADMISSIONS"));
  await wrapper.get('button[aria-expanded="true"]').trigger("click");
  expect(wrapper.text()).not.toContain("Review applications");
  request.mockResolvedValueOnce({ items: [], totalElements: 51 });
  await wrapper.get('#authorization-role-form button[aria-expanded="false"]').trigger("click");
  await flushPromises();
  expect(wrapper.text()).toContain("No matching permissions");
  await clickButton(wrapper, "Next");
  expect(request).toHaveBeenCalledWith(
    expect.stringContaining("page=1&size=50&assignable=true&serviceCode=ADMISSIONS"),
  );
  request.mockRejectedValueOnce(Error("Unavailable"));
  await vm.loadChoices("FINANCE");
  expect(showError).toHaveBeenCalledWith("Permissions unavailable", "Unavailable");
});
it("leaves a recoverable draft on submission failure without saving a second copy", async () => {
  await renderPage();
  await clickButton(wrapper, "Edit");
  await clickButton(wrapper, "Faculty (1)");
  await clickButton(wrapper, "Remove");
  await setField(wrapper, "Reason for change", "Correction");
  request.mockResolvedValueOnce({ id: "saved" }).mockRejectedValueOnce(Error("Offline"));
  await wrapper.get("#authorization-role-form").trigger("submit");
  await flushPromises();
  expect(request).toHaveBeenCalledWith("/api/core/authorization/role-versions/saved/submit", {
    method: "POST",
  });
  expect(showError).toHaveBeenCalledWith("Draft saved, submission failed", expect.any(String));
});
it("does not mix permission responses between editor sessions", async () => {
  await renderPage();
  const vm = wrapper.vm as any;
  const pending = Promise.withResolvers<unknown>();
  request.mockReturnValueOnce(pending.promise);
  vm.openRoleCreation();
  request.mockRejectedValueOnce(Error("Offline"));
  vm.openRoleCreation();
  pending.resolve({ items: [{ id: "STALE" }] });
  await flushPromises();
  expect(vm.services).toEqual([]);
  expect(wrapper.text()).toContain("Permissions unavailable");
  request.mockResolvedValueOnce({ items: [] });
  vm.openRoleCreation();
  await flushPromises();
  expect(vm.services).toEqual([]);
});
it("shows pending publication permissions in plain language", async () => {
  await renderPage();
  const vm = wrapper.vm as any;
  vm.approvals = [
    { ...pendingApproval, requestSnapshot: { capabilities: ["REVIEW_APPLICATIONS"] } },
  ];
  await clickButton(wrapper, "Approvals");
  expect(wrapper.text()).toContain("Review Applications");
});

it("sorts and filters all roles on the server and resizes columns", async () => {
  await renderPage();
  await wrapper.get('[aria-label="Sort by Role"]').trigger("click");
  await wrapper.get('[aria-label="Filter Status"]').trigger("click");
  await wrapper.get('input[aria-label="Filter Status"]').setValue("Active");
  await wrapper.get('[aria-label="Resize Users"]').trigger("keydown", { key: "ArrowRight" });
  expect(wrapper.get('[aria-label="Resize Users"]').attributes("aria-valuenow")).toBe("176");
  await vi.waitFor(() =>
    expect(request).toHaveBeenCalledWith(
      expect.stringContaining("sort=name&direction=asc&filter.status=PUBLISHED"),
    ),
  );
  await wrapper.get('[aria-label="Clear filter for Status"]').trigger("click");
  await wrapper.get('button[aria-label="Filter Role"]').trigger("click");
  await wrapper.get('input[aria-label="Filter Role"]').setValue("Faculty");
  await vi.waitFor(() =>
    expect(request).toHaveBeenCalledWith(expect.stringContaining("filter.name=Faculty")),
  );
});

it("opens a task at the requested approval and returns to the full queue", async () => {
  const linked = reactive({ query: { tab: "approvals", approvalId: "approval-1" } });
  vi.stubGlobal("useRoute", () => linked);
  const navigate = vi.fn();
  vi.stubGlobal("navigateTo", navigate);
  await renderPage();
  expect(request).toHaveBeenCalledWith(expect.stringContaining("&id=approval-1"));
  await clickButton(wrapper, "All approvals");
  expect(navigate).toHaveBeenCalledWith("/operations/authorization?tab=approvals", {
    replace: true,
  });
  linked.query.approvalId = "";
  await flushPromises();
  expect(wrapper.text()).not.toContain("All approvals");
  linked.query.approvalId = "approval-2";
  await flushPromises();
  expect(request).toHaveBeenCalledWith(expect.stringContaining("&id=approval-2"));
});

it("clears the linked request after the checker submits a decision", async () => {
  const linked = reactive({ query: { tab: "approvals", approvalId: "approval-1" } });
  vi.stubGlobal("useRoute", () => linked);
  const navigate = vi.fn();
  vi.stubGlobal("navigateTo", navigate);
  await renderPage();
  confirmAction.mockResolvedValueOnce(true);
  await clickButton(wrapper, "Approve");
  expect(navigate).toHaveBeenCalledWith("/operations/authorization?tab=approvals", {
    replace: true,
  });
});
