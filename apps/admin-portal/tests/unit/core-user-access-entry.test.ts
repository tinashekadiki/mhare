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
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

const navigateTo = vi.fn();
const selectedUser = {
  id: "user-1",
  email: "tendai@example.test",
  displayName: "Tendai Moyo",
  status: "ACTIVE",
};
const request = vi.fn(async (path: string) => {
  if (path.startsWith("/api/core/registers/users?")) {
    return { totalElements: 1, items: [selectedUser] };
  }
  return [];
});

function stubPage(options: { query?: Record<string, string>; permissions?: string[] }) {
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
  vi.stubGlobal("useCompactRegisterAction", () => ({ bind: vi.fn() }));
  vi.stubGlobal("useHead", vi.fn());
  vi.stubGlobal("definePageMeta", vi.fn());
  vi.stubGlobal("navigateTo", navigateTo);
  vi.stubGlobal("useRoute", () => ({ query: options.query ?? {} }));
  vi.stubGlobal("useEmhareApi", () => ({ request, errorMessage: vi.fn() }));
  vi.stubGlobal("useEmhareAuth", () => ({
    hasPermission: (permission: string) => (options.permissions ?? []).includes(permission),
  }));
  vi.stubGlobal("useEmhareConfirm", () => ({
    confirmAction: vi.fn(),
    showError: vi.fn(),
    showSuccess: vi.fn(),
  }));
  vi.stubGlobal("useAcademicSetup", () => ({
    overview: ref({ academicUnits: [] }),
    ensureOverview: vi.fn(),
  }));
}

async function mountCorePage() {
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
  return wrapper.vm as unknown as {
    activeTab: string;
    canInspectAccess: boolean;
    userPanel: string;
    userPanels: Array<{ value: string }>;
    editUser: (row: Record<string, unknown>) => void;
  };
}

describe("Core Identity user access entry point", () => {
  beforeEach(() => {
    vi.resetModules();
    navigateTo.mockReset();
  });

  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it("opens the tab named in the address and opens Roles in the selected profile for assigners", async () => {
    stubPage({
      query: { tab: "users" },
      permissions: ["CORE_INSTITUTION_MANAGE", "CORE_USER_MANAGE", "CORE_AUTHORIZATION_ASSIGN"],
    });
    const page = await mountCorePage();

    expect(page.activeTab).toBe("users");
    expect(request).toHaveBeenCalledWith(
      expect.stringMatching(/^\/api\/core\/registers\/users\?page=0&size=\d+/),
    );
    page.editUser(selectedUser);
    expect(page.canInspectAccess).toBe(true);
    expect(page.userPanel).toBe("roles");
    expect(page.userPanels.map((panel) => panel.value)).toEqual(["roles", "effective", "audit"]);
    expect(navigateTo).not.toHaveBeenCalled();
  });

  it("falls back to the first permitted tab and hides access inspection without role permissions", async () => {
    stubPage({
      query: { tab: "audit" },
      permissions: ["CORE_INSTITUTION_MANAGE", "CORE_USER_MANAGE"],
    });
    const page = await mountCorePage();

    expect(page.activeTab).toBe("profile");
    page.editUser(selectedUser);
    expect(page.canInspectAccess).toBe(false);
    expect(page.userPanel).not.toBe("roles");
    expect(page.userPanel).not.toBe("effective");
  });
});
