// Author: Tinashe K
import { shallowMount } from "@vue/test-utils";
import { computed, defineComponent, h, nextTick, onMounted, ref, watch } from "vue";
import { expect, it, vi } from "vitest";
import EmhareAppShell from "../../components/shell/EmhareAppShell.vue";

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

function mountShellAt(path: string) {
  Object.assign(globalThis, { computed, nextTick, onMounted, ref, watch });
  vi.stubGlobal("useState", () => ref());
  vi.stubGlobal("navigateTo", vi.fn());
  vi.stubGlobal("useRoute", () => ({ path, fullPath: path }));
  vi.stubGlobal("useEmhareAuth", () => ({
    authenticated: ref(true),
    currentUserProfile: ref({ user: { displayName: "Operator" }, roleAssignments: [] }),
    requireUser: vi.fn(),
    loadUser: vi.fn(),
    syncCoreUser: vi.fn(),
  }));
  return shallowMount(EmhareAppShell, {
    global: { stubs: { UDashboardSidebar: SidebarStub } },
    props: {
      requireAuthentication: false,
      navigationGroups: [
        {
          label: "Core and Identity",
          items: [
            { label: "Core Identity", to: "/operations/core" },
            {
              label: "Access",
              to: "/operations/access",
              children: [{ label: "Roles and access", to: "/operations/authorization" }],
            },
          ],
        },
      ],
    },
  });
}

it("keeps the register tabs on a direct load with a trailing slash", async () => {
  const wrapper = mountShellAt("/operations/admissions/");
  const items = [
    { label: "Applications", workspace: "Applications", to: "/operations/admissions" },
    { label: "Applicant register", workspace: "Applications", to: "/operations/applicants" },
  ];
  await wrapper.setProps({ navigationGroups: [{ label: "Admissions", items }] });
  expect((wrapper.vm as any).workspaceLinks).toEqual(items);
  wrapper.unmount();
  vi.unstubAllGlobals();
});

it("groups permitted register links once and keeps direct navigation and search", async () => {
  const wrapper = mountShellAt("/operations/applicants");
  const items = [
    { label: "Applications", workspace: "Applications", to: "/operations/admissions" },
    { label: "Applicant register", workspace: "Applications", to: "/operations/applicants" },
    { label: "Defaults", workspace: "Admissions setup", to: "/operations/admissions-defaults" },
    { label: "Overview", to: "/operations/admissions-dashboard" },
  ];
  await wrapper.setProps({ navigationGroups: [{ label: "Admissions", items }] });
  const shell = wrapper.vm as any;
  expect(shell.navigationItems[0].children.map((item: any) => item.label)).toEqual([
    "Applications",
    "Admissions setup",
    "Overview",
  ]);
  expect(shell.navigationItems[0].children[0].active).toBe(true);
  expect(shell.navigationItems[0].children[1].active).toBe(false);
  expect(shell.searchableItems).toHaveLength(4);
  expect(shell.workspaceLinks).toEqual(items.slice(0, 2));
  await wrapper.setProps({ navigationGroups: [{ label: "Admissions", items: items.slice(1) }] });
  expect(shell.workspaceLinks).toEqual([]);
  expect(shell.navigationItems[0].children[0].to).toBe("/operations/applicants");
  wrapper.unmount();
  vi.unstubAllGlobals();
});
