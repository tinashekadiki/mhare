// Author: Tinashe K

import {
  computed,
  nextTick,
  onBeforeUnmount,
  onMounted,
  reactive,
  ref,
  shallowRef,
  watch,
} from "vue";
import { flushPromises, shallowMount } from "@vue/test-utils";
import { beforeEach, describe, expect, it, vi } from "vitest";

Object.assign(globalThis, {
  computed,
  nextTick,
  onBeforeUnmount,
  onMounted,
  reactive,
  ref,
  shallowRef,
  watch,
});
vi.stubGlobal("definePageMeta", vi.fn());
vi.stubGlobal("useHead", vi.fn());

describe("Core user edit access assignments", () => {
  const confirmAction = vi.fn();
  const navigate = vi.fn();
  const administrator = ref(false);
  beforeEach(() => {
    vi.stubGlobal("navigateTo", navigate);
    vi.stubGlobal("useRoute", () => ({ query: {} }));
    vi.stubGlobal("useCompactRegisterAction", () => ({ bind: vi.fn() }));
    vi.clearAllMocks();
    vi.resetModules();
    vi.stubGlobal("useEmhareAuth", () => ({
      hasPermission: vi.fn(() => true),
      hasRole: vi.fn(() => true),
      isSystemAdministrator: administrator,
    }));
    vi.stubGlobal("useEmhareConfirm", () => ({
      confirmAction,
      showError: vi.fn(),
      showSuccess: vi.fn(),
    }));
  });

  it("edits identity without fetching or mutating classic role assignments", async () => {
    const userId = "33333333-3333-4333-8333-333333333333";
    const request = vi.fn(async (path: string) => {
      if (path === "/api/core/institution-profile") return null;
      if (path === "/api/core/countries") return [];
      if (path === "/api/core/statistics") {
        return { userCount: 1, roleCount: 1, permissionCount: 1, lookupSetCount: 1 };
      }
      if (path.startsWith("/api/core/registers/users?")) return { items: [], totalElements: 26 };
      return undefined;
    });
    vi.stubGlobal("useEmhareApi", () => ({ request, errorMessage: vi.fn() }));
    vi.stubGlobal("useAcademicSetup", () => ({
      overview: ref({}),
      ensureOverview: vi.fn(async () => undefined),
    }));

    const CorePage = (await import("../../pages/operations/core.vue")).default;
    const wrapper = shallowMount(CorePage, {
      global: {
        stubs: {
          EmhareRecordDrawer: true,
          EmhareDataTable: true,
          EmhareRegisterPanel: true,
          EmhareKpiCard: true,
          EmhareStatusPill: true,
        },
      },
    });
    await flushPromises();

    const viewModel = wrapper.vm as unknown as {
      editUser: (row: Record<string, unknown>) => Promise<void>;
      saveUser: () => Promise<void>;
      pendingRoles: {
        invalid: boolean;
        selections: unknown[];
        removals: string[];
        originalRemovals?: string[];
      };
      userForm: { displayName: string };
      drawerSubmitDisabled: boolean;
    };
    await viewModel.editUser({
      id: userId,
      username: "academic.reviewer",
      email: "academic.reviewer@example.test",
      displayName: "Academic Reviewer",
      status: "ACTIVE",
    });

    await viewModel.saveUser();
    expect(request).toHaveBeenCalledWith(
      `/api/core/users/${userId}`,
      expect.objectContaining({ method: "PUT" }),
    );
    expect(
      request.mock.calls
        .map(([path]) => path)
        .filter((path) => /userAssignments|role-assignments|lookups\/roles/.test(path)),
    ).toEqual([]);

    const row = {
      id: userId,
      displayName: "Review Clerk",
      email: "clerk@example.test",
      status: "ACTIVE",
    };
    await viewModel.editUser(row);
    viewModel.pendingRoles = { invalid: true, selections: [], removals: [] };
    expect(viewModel.drawerSubmitDisabled).toBe(true);
    viewModel.pendingRoles = { invalid: false, selections: [], removals: ["assignment"] };
    expect(viewModel.drawerSubmitDisabled).toBe(false);
    await viewModel.saveUser();
    expect(request).toHaveBeenCalledWith(`/api/core/users/${userId}/access-changes`, {
      method: "POST",
      body: { profile: null, changes: { selections: [], removals: ["assignment"] } },
    });
    await viewModel.editUser(row);
    viewModel.pendingRoles = {
      invalid: false,
      selections: [],
      removals: [],
      originalRemovals: ["officer"],
    };
    await viewModel.saveUser();
    expect(request).toHaveBeenCalledWith(`/api/core/users/${userId}/access-changes`, {
      method: "POST",
      body: {
        profile: null,
        changes: { selections: [], removals: [], originalRemovals: ["officer"] },
      },
    });
    await viewModel.editUser(row);
    expect(confirmAction).not.toHaveBeenCalled();
    administrator.value = true;
    confirmAction.mockResolvedValueOnce(true);
    viewModel.userForm.displayName = "New name";
    const selections = [
      { roleBundleId: "role", scopeBindings: { institution: "INSTITUTION" }, endsAt: null },
    ];
    viewModel.pendingRoles = { invalid: false, selections, removals: [] };
    await viewModel.saveUser();
    expect(request).toHaveBeenCalledWith(`/api/core/users/${userId}/access-changes`, {
      method: "POST",
      body: {
        profile: { displayName: "New name", phoneNumber: "", status: "ACTIVE" },
        changes: { selections, removals: [] },
      },
    });
    expect(confirmAction).toHaveBeenCalledWith(
      expect.objectContaining({ confirmButtonText: "Review requests" }),
    );
    expect(navigate).toHaveBeenCalledWith("/operations/authorization?tab=approvals");
    await viewModel.editUser(row);
    viewModel.pendingRoles = { invalid: false, selections, removals: [] };
    confirmAction.mockResolvedValueOnce(false);
    await viewModel.saveUser();
    expect(navigate).toHaveBeenCalledTimes(1);
  });
});
