// Author: Tinashe K

import { flushPromises, shallowMount } from "@vue/test-utils";
import { computed, onBeforeUnmount, onMounted, ref, watch } from "vue";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import Dashboard from "../../layouts/dashboard.vue";

const syncCoreUser = vi.fn();
const requireUser = vi.fn();
const redirectToAssignedPortal = vi.fn();
const operationalAccess = ref(true);

beforeEach(() => {
  vi.clearAllMocks();
  vi.useFakeTimers();
  vi.spyOn(document, "visibilityState", "get").mockReturnValue("visible");
  for (const [name, value] of Object.entries({
    computed,
    onBeforeUnmount,
    onMounted,
    ref,
    watch,
  })) {
    vi.stubGlobal(name, value);
  }
  vi.stubGlobal("useEmhareAuth", () => ({
    syncCoreUser,
    requireUser,
    redirectToAssignedPortal,
    operationalAccess,
    displayName: ref("Staff member"),
    currentUserProfile: ref(null),
    hasPermission: () => true,
  }));
  vi.stubGlobal("useEmhareApi", () => ({ request: async () => [] }));
  vi.stubGlobal("useAcademicSetup", () => ({
    overview: ref(null),
    loading: ref(false),
    loadError: ref(null),
    ensureOverview: async () => {},
  }));
  vi.stubGlobal("useAcademicPeriodContext", () => ({ selectedAcademicPeriodId: ref(null) }));
  vi.stubGlobal("useRoute", () => ({ path: "/operations" }));
  vi.stubGlobal("useOperationsAccess", () => ({
    canAccessNavigationGroup: () => true,
    canAccessNavigationItem: () => true,
    visibleItems: (_group: string, items: unknown[]) => items,
  }));
});

afterEach(() => {
  vi.useRealTimers();
  vi.restoreAllMocks();
  vi.unstubAllGlobals();
});

describe("staff profile refresh", () => {
  it.each([
    { profile: null, recoverSession: true, redirectPortal: false },
    { profile: undefined, recoverSession: false, redirectPortal: false },
    { profile: { operationalAccess: false }, recoverSession: false, redirectPortal: true },
    { profile: { operationalAccess: true }, recoverSession: false, redirectPortal: false },
  ])(
    "handles a periodic profile response of $profile",
    async ({ profile, recoverSession, redirectPortal }) => {
      operationalAccess.value = Boolean(profile?.operationalAccess);
      if (profile === undefined) {
        syncCoreUser.mockRejectedValueOnce(new Error("Core unavailable"));
      } else {
        syncCoreUser.mockResolvedValueOnce(profile);
      }
      const wrapper = shallowMount(Dashboard, { global: { stubs: { EmhareAppShell: true } } });
      try {
        await vi.advanceTimersByTimeAsync(120_000);
        await flushPromises();
        expect(syncCoreUser).toHaveBeenCalledOnce();
        expect(requireUser).toHaveBeenCalledTimes(Number(recoverSession));
        expect(redirectToAssignedPortal).toHaveBeenCalledTimes(Number(redirectPortal));
      } finally {
        wrapper.unmount();
      }
    },
  );
});

it("lists governed assignments once per role with all scopes alongside older grants", async () => {
  vi.stubGlobal("definePageMeta", vi.fn());
  const legacy = { id: "one", roleCode: "REGISTRY", roleName: "Registry officer" };
  const profile = {
    user: { displayName: "Tariro Moyo" },
    roleAssignments: [legacy],
    authorizationAccess: {
      grants: [
        { assignmentId: "one", roleCode: "REGISTRY", scopeType: "INSTITUTION" },
        { assignmentId: "two", roleCode: "FACULTY_REVIEW", scopeType: "ACADEMIC_UNIT" },
        { assignmentId: "two", roleCode: "FACULTY_REVIEW", scopeType: "ACADEMIC_UNIT" },
        { assignmentId: "two", roleCode: "FACULTY_REVIEW", scopeType: "SELF" },
      ],
    },
  };
  vi.stubGlobal("useEmhareApi", () => ({ request: async () => profile }));
  const Profile = (await import("../../pages/operations/profile.vue")).default;
  const wrapper = shallowMount(Profile, {
    global: {
      stubs: [
        "UButton",
        "UIcon",
        "UCard",
        "UDashboardPanel",
        "UDashboardToolbar",
        "UAlert",
        "USkeleton",
        "UBadge",
        "EmhareDescriptionList",
      ],
    },
  });
  await flushPromises();
  const page = wrapper.vm as any;
  expect(page.roles.map((row: any) => row.roleName)).toEqual([
    "Faculty review",
    "Registry officer",
  ]);
  expect(page.roleScope(page.roles[0])).toBe("Academic unit · Own records");
  expect(page.roleScope(page.roles[1])).toBe("Institution-wide");
  page.profile = { ...profile, authorizationAccess: undefined };
  expect(page.roles).toEqual([legacy]);
  expect(page.roleScope({ academicUnitId: "faculty" })).toBe("Scoped to an academic unit");
  wrapper.unmount();
});
