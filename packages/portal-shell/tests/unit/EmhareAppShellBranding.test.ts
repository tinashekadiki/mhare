// Author: Tinashe K

import { config, flushPromises, shallowMount } from "@vue/test-utils";
import { computed, defineComponent, h, nextTick, onMounted, reactive, ref, watch } from "vue";
import { afterEach, describe, expect, it, vi } from "vitest";
import EmhareProductBrand from "../../components/brand/EmhareProductBrand.vue";
import EmhareAppShell from "../../components/shell/EmhareAppShell.vue";
import type { EmhareRecordNavigation } from "../../types/emhare-ui";

Object.assign(globalThis, { computed, nextTick, onMounted, reactive, ref, watch });
vi.stubGlobal("useState", () => ref());
vi.stubGlobal("navigateTo", vi.fn());
vi.stubGlobal("useRoute", () => ({ path: "/operations", fullPath: "/operations" }));
config.global.renderStubDefaultSlot = true;

describe("EmhareAppShell institution branding", () => {
  afterEach(() => {
    const propertyNames = Array.from(
      { length: document.documentElement.style.length },
      (_, index) => document.documentElement.style.item(index),
    );
    for (const propertyName of propertyNames) {
      if (
        propertyName.startsWith("--color-uzazure-") ||
        propertyName.startsWith("--color-uzorange-")
      ) {
        document.documentElement.style.removeProperty(propertyName);
      }
    }
    vi.unstubAllGlobals();
    Object.assign(globalThis, { computed, nextTick, onMounted, reactive, ref, watch });
    vi.stubGlobal("useState", () => ref());
    vi.stubGlobal("navigateTo", vi.fn());
    vi.stubGlobal("useRoute", () => ({ path: "/operations", fullPath: "/operations" }));
  });

  it("shows both logos until the sidebar collapses to the emblem", async () => {
    const collapsed = ref(false);
    vi.stubGlobal("useEmhareAuth", () => ({
      authenticated: ref(false),
      loadUser: vi.fn(),
      currentUserProfile: ref(null),
    }));
    const sidebar = defineComponent({
      setup(_, { slots }) {
        return () => h("header", slots.header?.({ collapsed: collapsed.value }));
      },
    });
    const wrapper = shallowMount(EmhareAppShell, {
      props: { requireAuthentication: false },
      global: { stubs: { UDashboardSidebar: sidebar, EmhareProductBrand } },
    });
    try {
      const logos = () => wrapper.findAll("header img").map((image) => image.attributes("src"));
      expect(logos()).toEqual([
        "/images/brand/emhare-wordmark-blue-gold.png",
        "/images/brand/university-of-zimbabwe-logo.png",
      ]);
      expect(wrapper.text()).not.toContain("University operations");
      collapsed.value = true;
      await nextTick();
      expect(logos()).toEqual(["/images/brand/emhare-emblem-blue.png"]);
      expect(wrapper.get("header img").attributes("alt")).toBe("eMhare");
    } finally {
      wrapper.unmount();
    }
  });

  it("applies and reacts to institution colours from the authenticated profile", async () => {
    const currentUserProfile = ref({
      user: { displayName: "Operator" },
      roleAssignments: [],
      institutionBrandingJson: '{"primaryColor":"#040345","secondaryColor":"#f8b334"}',
    });
    vi.stubGlobal("useEmhareAuth", () => ({
      authenticated: ref(true),
      currentUserProfile,
      requireUser: vi.fn().mockResolvedValue(currentUserProfile.value),
      loadUser: vi.fn(),
      syncCoreUser: vi.fn(),
    }));

    const SlotStub = defineComponent({
      setup(_, { slots }) {
        return () => h("div", [slots.default?.(), slots.header?.(), slots.footer?.()]);
      },
    });
    const SidebarStub = defineComponent({
      setup(_, { slots }) {
        return () =>
          h("div", [
            slots.header?.({ collapsed: false }),
            slots.default?.({ collapsed: false }),
            slots.footer?.({ collapsed: false }),
          ]);
      },
    });

    shallowMount(EmhareAppShell, {
      global: {
        stubs: {
          UDashboardGroup: SlotStub,
          UDashboardSidebar: SidebarStub,
          UDashboardPanel: SlotStub,
          UDashboardNavbar: SlotStub,
          UDashboardPanelContent: SlotStub,
        },
      },
    });
    await flushPromises();

    expect(document.documentElement.style.getPropertyValue("--color-uzazure-600")).toBe("#040345");
    expect(document.documentElement.style.getPropertyValue("--color-uzorange-500")).toBe("#f8b334");

    currentUserProfile.value = {
      ...currentUserProfile.value,
      institutionBrandingJson: '{"primaryColor":"#112266","secondaryColor":"#cc9900"}',
    };
    await nextTick();

    expect(document.documentElement.style.getPropertyValue("--color-uzazure-600")).toBe("#112266");
    expect(document.documentElement.style.getPropertyValue("--color-uzorange-500")).toBe("#cc9900");
  });

  it("falls back to the governed UZ palette when branding is invalid", async () => {
    const currentUserProfile = ref({
      user: { displayName: "Operator" },
      roleAssignments: [],
      institutionBrandingJson: "invalid-json",
    });
    vi.stubGlobal("useEmhareAuth", () => ({
      authenticated: ref(true),
      currentUserProfile,
      requireUser: vi.fn().mockResolvedValue(currentUserProfile.value),
      loadUser: vi.fn(),
      syncCoreUser: vi.fn(),
    }));
    const SlotStub = defineComponent({
      setup(_, { slots }) {
        return () => h("div", [slots.default?.(), slots.header?.(), slots.footer?.()]);
      },
    });
    const SidebarStub = defineComponent({
      setup(_, { slots }) {
        return () =>
          h("div", [
            slots.header?.({ collapsed: false }),
            slots.default?.({ collapsed: false }),
            slots.footer?.({ collapsed: false }),
          ]);
      },
    });

    shallowMount(EmhareAppShell, {
      global: {
        stubs: {
          UDashboardGroup: SlotStub,
          UDashboardSidebar: SidebarStub,
          UDashboardPanel: SlotStub,
          UDashboardNavbar: SlotStub,
          UDashboardPanelContent: SlotStub,
        },
      },
    });
    await flushPromises();

    expect(document.documentElement.style.getPropertyValue("--color-uzazure-600")).toBe("#001f6e");
    expect(document.documentElement.style.getPropertyValue("--color-uzorange-500")).toBe("#cb920e");

    currentUserProfile.value = {
      ...currentUserProfile.value,
      institutionBrandingJson: '{"primaryColor":"navy","secondaryColor":"gold"}',
    };
    await nextTick();

    expect(document.documentElement.style.getPropertyValue("--color-uzazure-600")).toBe("#001f6e");
    expect(document.documentElement.style.getPropertyValue("--color-uzorange-500")).toBe("#cb920e");
  });

  it("keeps activity through staff navigation and discards it on account or permission changes", async () => {
    const route = reactive({
      path: "/operations",
      fullPath: "/operations",
      meta: { helpAudience: "" },
    });
    const authenticated = ref(true);
    const currentUserProfile = ref({ user: { id: "one" } });
    const allowed = ref(false);
    const operationalAccess = ref(true);
    vi.stubGlobal("useRoute", () => route);
    vi.stubGlobal("useEmhareAuth", () => ({
      authenticated,
      operationalAccess,
      currentUserProfile,
      hasPermission: (permission: string) =>
        allowed.value && permission === "ACADEMIC_SETUP_MODULE_CREATE",
      requireUser: vi.fn(),
    }));
    const wrapper = shallowMount(EmhareAppShell, {
      global: {
        stubs: {
          UDashboardSidebar: true,
          EmhareTaskActivity: { template: "<div data-monitor />" },
        },
      },
    });
    try {
      const monitor = () => wrapper.find("[data-monitor]");
      expect(monitor().exists()).toBe(false);
      allowed.value = true;
      await nextTick();
      const initial = monitor().element;
      expect(initial).toBeDefined();
      route.path = "/operations/finance";
      await nextTick();
      expect(monitor().element).toBe(initial);
      route.path = "/help";
      route.meta.helpAudience = "staff";
      await nextTick();
      expect(monitor().element).toBe(initial);
      route.meta.helpAudience = "";
      route.path = "/operations";
      currentUserProfile.value = { user: { id: "two" } };
      await nextTick();
      expect(monitor().element).not.toBe(initial);
      authenticated.value = false;
      await nextTick();
      expect(monitor().exists()).toBe(false);
      authenticated.value = true;
      operationalAccess.value = false;
      await nextTick();
      expect(monitor().exists()).toBe(false);
      operationalAccess.value = true;
      route.path = "/workbench";
      await nextTick();
      expect(monitor().exists()).toBe(false);
    } finally {
      wrapper.unmount();
    }
  });

  it("opens the staff workspace group and remembers manually expanded groups", async () => {
    const stayOpenKey = "emhare:staff-open-navigation";
    localStorage.setItem(stayOpenKey, "Finance");
    const route = reactive({
      path: "/operations/programmes",
      fullPath: "/operations/programmes",
      meta: {} as Record<string, string>,
    });
    const navigation = ref<EmhareRecordNavigation>();
    vi.stubGlobal("useRoute", () => route);
    vi.stubGlobal("useState", () => navigation);
    vi.stubGlobal("useEmhareAuth", () => ({
      authenticated: ref(true),
      currentUserProfile: ref(null),
      loadUser: vi.fn(),
      syncCoreUser: vi.fn(),
    }));

    const menu = defineComponent({
      props: ["modelValue", "items"],
      emits: ["update:modelValue"],
      template: "<nav />",
    });
    const breadcrumb = defineComponent({ props: ["items"], template: "<nav />" });
    const sidebar = defineComponent({
      setup(_, { slots }) {
        return () => h("div", slots.default?.({ collapsed: true }));
      },
    });
    const wrapper = shallowMount(EmhareAppShell, {
      props: {
        requireAuthentication: false,
        compactNavigation: true,
        navigationGroups: [
          {
            label: "Academic Setup",
            items: [{ label: "Programmes", to: "/operations/programmes?tab=types" }],
          },
          { label: "Finance", items: [{ label: "Finance", to: "/operations/finance" }] },
          { label: "Admissions", items: [{ label: "Admissions", to: "/operations/admissions" }] },
          { items: [{ label: "Operations", to: "/operations" }, { label: "Other" }] },
        ],
      },
      global: {
        stubs: { UDashboardSidebar: sidebar, UNavigationMenu: menu, UBreadcrumb: breadcrumb },
      },
    });
    try {
      await nextTick();
      const navigationMenu = wrapper.getComponent(menu);
      const crumbs = wrapper.getComponent(breadcrumb);
      expect(navigationMenu.props("modelValue")).toEqual(["Finance", "Academic Setup"]);
      navigationMenu.vm.$emit("update:modelValue", "Academic Setup");
      expect(localStorage.getItem(stayOpenKey)).toBe("Finance");
      navigationMenu.vm.$emit("update:modelValue", ["Finance", "Admissions", "Academic Setup"]);
      expect(localStorage.getItem(stayOpenKey)).toBe("Finance\nAdmissions");

      const recordPath = "/operations/records/programmes/record";
      Object.assign(route, {
        path: recordPath,
        fullPath: recordPath,
        meta: { breadcrumbLabel: "Record details" },
      });
      await nextTick();
      expect(crumbs.props("items")).toEqual([
        { label: "Operations", to: "/operations" },
        { label: "Record details" },
      ]);
      navigation.value = {
        path: recordPath,
        label: "Example programme",
        registerLabel: "Programmes",
        registerTo: "/operations/programmes",
      };
      await nextTick();
      expect(crumbs.props("items").at(-1)).toEqual({ label: "Example programme" });
      expect(navigationMenu.props("modelValue")).toContain("Academic Setup");

      Object.assign(route, {
        path: "/operations/catalogue-imports",
        fullPath: "/operations/catalogue-imports",
        meta: { navigationSection: "/operations/programmes" },
      });
      await nextTick();
      expect(navigationMenu.props("modelValue")).toContain("Academic Setup");
      navigationMenu.vm.$emit("update:modelValue", ["Finance", "Admissions"]);
      navigationMenu.vm.$emit("update:modelValue", ["Finance", "Admissions", "Academic Setup"]);
      expect(localStorage.getItem(stayOpenKey)).toBe("Finance\nAdmissions\nAcademic Setup");
    } finally {
      wrapper.unmount();
      localStorage.removeItem(stayOpenKey);
    }
  });
});
