// Author: Tinashe K
import { flushPromises, mount, type VueWrapper } from "@vue/test-utils";
import { computed, nextTick, onMounted, reactive, ref, watch } from "vue";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import AuthorizationPage from "../../pages/operations/authorization.vue";
import {
  clickButton,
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
  principalType: "USER",
  principalReference: "user-1",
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
    overview: ref({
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
      if (path === "/api/core/authorization/effective-access/simulations") {
        return {
          userId: options.body.userId,
          grants: [
            {
              assignmentId: null,
              roleCode: "FACULTY_ADMISSIONS",
              capabilityCode: "ADMISSIONS_ACADEMIC_UNIT_RECOMMEND",
              scopeType: "ACADEMIC_UNIT",
              scopeId: "unit-1",
            },
          ],
          conflicts: [],
          permissionEpoch: 3,
        };
      }
      return {};
    }
    if (path === "/api/core/authorization/capabilities") {
      return [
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
    }
    if (path === "/api/core/authorization/roles") return [publishedRole];
    if (path === "/api/core/authorization/principals/users") {
      return [
        {
          id: "user-1",
          username: "faculty.officer",
          displayName: "Faculty Officer",
          email: "faculty@example.test",
          status: "ACTIVE",
        },
      ];
    }
    if (path === "/api/core/authorization/approvals") return [pendingApproval];
    if (path === "/api/core/authorization/keycloak-sync") return [failedSyncEvent];
    if (path.startsWith("/api/core/authorization/assignments?")) return [activeAssignment];
    if (path === "/api/core/authorization/effective-access/user-1") {
      return {
        userId: "user-1",
        grants: [
          {
            assignmentId: "assignment-1",
            roleCode: "FACULTY_ADMISSIONS",
            capabilityCode: "ADMISSIONS_ACADEMIC_UNIT_RECOMMEND",
            scopeType: "ACADEMIC_UNIT",
            scopeId: "unit-1",
          },
        ],
        conflicts: [
          {
            severity: "HIGH",
            capabilityACode: "A",
            capabilityBCode: "B",
            message: "Separate maker and checker duties.",
          },
        ],
        permissionEpoch: 4,
      };
    }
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

    expect(wrapper.text()).toContain("Roles and access governance");
    expect(wrapper.text()).toContain("Faculty admissions");
    expect(wrapper.text()).toContain("Institution intake and faculty recommendation work");
    expect(wrapper.text()).toContain("2 capabilities");
    expect(wrapper.text()).toContain("Published");
  });

  it("creates a mixed role from semantic capabilities and named scope slots", async () => {
    await renderPage();
    await clickButton(wrapper, "Create role bundle");
    await setField(wrapper, "Role code", "mixed-reviewer");
    await setField(wrapper, "Role name", "Mixed reviewer");
    await setField(wrapper, "Purpose", "Handles institution and faculty work");
    await setField(wrapper, "Change summary", "Initial least-privilege role");
    await setField(wrapper, "Capability", "ADMISSIONS_APPLICATION_REVIEW");
    await clickButton(wrapper, "Add scope slot");
    await setField(wrapper, "Scope key", "faculty", 1);
    await setField(wrapper, "Scope type", "ACADEMIC_UNIT", 1);
    await clickButton(wrapper, "Add capability");
    await setField(wrapper, "Capability", "ADMISSIONS_ACADEMIC_UNIT_RECOMMEND", 1);
    await setField(wrapper, "Bound scope", "faculty", 1);
    await wrapper.get("#authorization-role-form").trigger("submit");
    await flushPromises();

    expect(request).toHaveBeenCalledWith(
      "/api/core/authorization/roles",
      expect.objectContaining({
        method: "POST",
        body: expect.objectContaining({
          code: "MIXED_REVIEWER",
          scopeSlots: expect.arrayContaining([
            expect.objectContaining({ slotKey: "institution", scopeType: "INSTITUTION" }),
            expect.objectContaining({ slotKey: "faculty", scopeType: "ACADEMIC_UNIT" }),
          ]),
          grants: expect.arrayContaining([
            {
              capabilityCode: "ADMISSIONS_APPLICATION_REVIEW",
              scopeSlotKey: "institution",
            },
            {
              capabilityCode: "ADMISSIONS_ACADEMIC_UNIT_RECOMMEND",
              scopeSlotKey: "faculty",
            },
          ]),
        }),
      }),
    );
    expect(showSuccess).toHaveBeenCalled();
  });

  it("previews the application-owned access result before assignment", async () => {
    await renderPage();
    await clickButton(wrapper, "Assignments");
    await setField(wrapper, "User", "user-1");
    await setField(wrapper, "Role bundle", "role-1");
    await setField(wrapper, "Faculty", "unit-1");
    await clickButton(wrapper, "Preview effective access");

    expect(request).toHaveBeenCalledWith(
      "/api/core/authorization/effective-access/simulations",
      expect.objectContaining({
        method: "POST",
        body: expect.objectContaining({
          userId: "user-1",
          roleBundleId: "role-1",
          scopeBindings: { institution: "INSTITUTION", faculty: "unit-1" },
        }),
      }),
    );
    expect(wrapper.text()).toContain("ADMISSIONS_ACADEMIC_UNIT_RECOMMEND");
  });

  it("creates the next immutable version and submits a draft through maker-checker", async () => {
    await renderPage();
    await clickButton(wrapper, "Create next version");
    expect(wrapper.text()).toContain("Create role version");

    await clickButton(wrapper, "Add scope slot");
    await setField(wrapper, "Scope key", "temporary-scope", 2);
    await clickButton(wrapper, "Remove scope", 2);
    await clickButton(wrapper, "Add capability");
    await clickButton(wrapper, "Remove capability", 2);
    await setField(wrapper, "Change summary", "Clarify the governed scope");
    await wrapper.get("#authorization-role-form").trigger("submit");
    await flushPromises();

    expect(request).toHaveBeenCalledWith(
      "/api/core/authorization/roles/role-1/versions",
      expect.objectContaining({ method: "POST" }),
    );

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
    await clickButton(wrapper, "Capability catalogue");
    expect(wrapper.text()).toContain("Academic reviews");
    await clickButton(wrapper, "Create role bundle");
    await setField(wrapper, "Role code", "applications-reader");
    await setField(wrapper, "Role name", "Applications reader");
    await setField(wrapper, "Change summary", "Grant the applications group");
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
    await clickButton(wrapper, "Create role bundle");
    await wrapper.get("#authorization-role-form").trigger("submit");
    await flushPromises();

    expect(showError).toHaveBeenCalledWith(
      "Complete the role definition",
      expect.stringContaining("required"),
    );
  });

  it("requests pinned group assignments, loads the register, and requests revocation", async () => {
    await renderPage();
    await clickButton(wrapper, "Assignments");

    await clickButton(wrapper, "Review assignments");
    await clickButton(wrapper, "Request assignment");
    expect(showError).toHaveBeenCalledWith("Choose a principal", expect.any(String));
    expect(showError).toHaveBeenCalledWith("Choose a principal and role", expect.any(String));

    await setField(wrapper, "Principal type", "GROUP");
    await setField(wrapper, "Keycloak group path", "/faculties/engineering/admissions");
    await setField(wrapper, "Role bundle", "role-1");
    await setField(wrapper, "Version policy", "PINNED");
    await setField(wrapper, "Published version", "version-1");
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
    expect(wrapper.text()).toContain("Assignment register");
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

  it("decides approvals, inspects effective access, retries drift, and synchronizes manifests", async () => {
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

    await clickButton(wrapper, "Effective access");
    await clickButton(wrapper, "Inspect effective access");
    await setField(wrapper, "User", "user-1");
    await clickButton(wrapper, "Inspect effective access");
    expect(wrapper.text()).toContain("Separate maker and checker duties");
    expect(wrapper.text()).toContain("Permission epoch 4");

    await clickButton(wrapper, "Keycloak sync");
    expect(wrapper.text()).toContain("Keycloak unavailable");
    await clickButton(wrapper, "Retry");
    expect(request).toHaveBeenCalledWith("/api/core/authorization/keycloak-sync/sync-1/retry", {
      method: "POST",
    });

    await clickButton(wrapper, "Capability catalogue");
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

  it("fails closed across role, assignment, inspection, and manifest operations", async () => {
    await renderPage();
    const page = wrapper.vm as unknown as Record<string, any>;

    page.openRoleVersion({ ...publishedRole, currentPublishedVersionId: null, versions: [] });
    expect(page.roleDrawerOpen).toBe(false);
    page.openRoleCreation();
    page.removeScopeSlot(0);
    page.removeCapabilityGrant(0);
    expect(page.roleForm.scopeSlots).toHaveLength(1);
    expect(page.roleForm.grants).toHaveLength(1);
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

    page.assignmentForm.principalType = "GROUP";
    page.assignmentForm.groupPath = "/faculty/review";
    page.assignmentForm.roleBundleId = "role-1";
    await nextTick();
    const callsBeforeInvalidPreview = request.mock.calls.length;
    await page.previewAssignment();
    expect(request).toHaveBeenCalledTimes(callsBeforeInvalidPreview);
    expect(showError).toHaveBeenCalledWith("Choose a user and role", expect.any(String));

    page.assignmentForm.principalType = "USER";
    page.assignmentForm.userId = "user-1";
    request.mockRejectedValueOnce(new Error("preview unavailable"));
    await page.previewAssignment();
    expect(showError).toHaveBeenCalledWith(
      "Effective access could not be previewed",
      "preview unavailable",
    );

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

    page.accessUserId = "user-1";
    request.mockRejectedValueOnce(new Error("access unavailable"));
    await page.inspectEffectiveAccess();
    expect(showError).toHaveBeenCalledWith(
      "Effective access could not be loaded",
      "access unavailable",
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
      if (path === "/api/core/authorization/roles" && !options?.method) {
        return [publishedRole, selfRole];
      }
      return originalRequest(path, options);
    });
    await renderPage();
    const page = wrapper.vm as unknown as Record<string, any>;
    page.assignmentForm.userId = "user-1";
    page.assignmentForm.roleBundleId = "role-self";
    await nextTick();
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
