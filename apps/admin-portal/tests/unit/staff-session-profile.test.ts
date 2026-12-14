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
