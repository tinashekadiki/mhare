// Author: Tinashe K
import { shallowMount } from "@vue/test-utils";
import { computed, onMounted, ref, watch } from "vue";
import { afterEach, expect, it, vi } from "vitest";
import EmhareAppShell from "../../components/shell/EmhareAppShell.vue";

function mountShell(hostname: string) {
  vi.spyOn(window.location, "hostname", "get").mockReturnValue(hostname);
  Object.assign(globalThis, { computed, onMounted, ref, watch });
  vi.stubGlobal("useRoute", () => ({ path: "/operations", fullPath: "/operations" }));
  vi.stubGlobal("useState", () => ref());
  vi.stubGlobal("useEmhareAuth", () => ({
    authenticated: ref(true),
    currentUserProfile: ref(null),
    requireUser: vi.fn(),
  }));
  return shallowMount(EmhareAppShell, {
    global: {
      renderStubDefaultSlot: true,
      stubs: {
        UDashboardSidebar: { template: "<aside />" },
        UDashboardGroup: { template: "<div><slot /></div>" },
        UDropdownMenu: { template: "<div><slot /></div>" },
        UButton: { template: "<button />" },
        UBadge: { template: "<button />" },
        UTooltip: { template: `<div @keydown.esc="$emit('update:open', false)"><slot /></div>` },
      },
    },
  });
}

afterEach(() => {
  vi.restoreAllMocks();
  vi.unstubAllGlobals();
});

it.each([
  ["localhost", "Local", "neutral"],
  ["127.0.0.1", "Local", "neutral"],
  ["[::1]", "Local", "neutral"],
  ["events.uz.ac.zw", "DEV", "info"],
  ["dev.uz.ac.zw", "DEV", "info"],
  ["emhare.uz.ac.zw", "LIVE", "error"],
])("identifies the staff environment on %s", async (hostname, name, tone) => {
  const wrapper = mountShell(hostname);
  const badge = wrapper.get(`header [label="${name}"]`);
  expect(badge.attributes("color")).toBe(tone);
  if (name === "LIVE") {
    expect(badge.attributes("variant")).toBe("solid");
    await badge.trigger("click");
    expect(wrapper.get("header [text]").attributes("text")).toContain("You are on LIVE");
    expect(wrapper.get("header [text]").attributes("open")).toBe("true");
    await wrapper.get("header [text]").trigger("keydown.esc");
    expect(wrapper.get("header [text]").attributes("open")).toBe("false");
  } else {
    expect(wrapper.find("header [text]").exists()).toBe(false);
  }
  wrapper.unmount();
});

it("places sign out after notifications and removes the shell search", async () => {
  const wrapper = mountShell("localhost");
  const header = wrapper.get("header");
  expect(header.find('[aria-label="Search"]').exists()).toBe(false);
  const signOut = header.get('[aria-label="Sign out"]');
  expect(signOut.attributes()).toMatchObject({
    icon: "i-lucide-log-out",
    color: "neutral",
    variant: "outline",
  });
  expect(
    header.get('[aria-label="Notifications"]').element.compareDocumentPosition(signOut.element),
  ).toBe(Node.DOCUMENT_POSITION_FOLLOWING);
  await signOut.trigger("click");
  expect(wrapper.emitted("logout")).toHaveLength(1);
  wrapper.unmount();
});

it("preserves the workbench label and hides the staff action on public layouts", async () => {
  const wrapper = mountShell("emhare.uz.ac.zw");
  await wrapper.setProps({
    environment: { name: "Workbench", tone: "info" },
    requireAuthentication: false,
  });
  expect(wrapper.get("header [label='Workbench']").attributes("color")).toBe("info");
  expect(wrapper.find("header [aria-label='Sign out']").exists()).toBe(false);
  wrapper.unmount();
});
