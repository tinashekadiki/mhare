// Author: Tinashe K
import { flushPromises, mount } from "@vue/test-utils";
import { computed, defineComponent, h, ref, Suspense } from "vue";
import { beforeEach, describe, expect, it, vi } from "vitest";
import Page from "../../pages/operations/register-records/[kind]/[recordId].vue";
import { compactRegisters } from "../../utils/compact-registers";
import Layout from "../../../../packages/portal-shell/components/domain/EmhareCompactRecordDetail.vue";

const request = vi.fn();
const navigateTo = vi.fn();
const refresh = vi.fn();
let route: { params: { kind: string; recordId: string }; path: string; query: { tab?: string } };
let allowed: boolean;
let loading: boolean;
const endpoint = "/api/academic/compact-records/intakes/id";
const details = {
  title: "January intake",
  reference: "JAN",
  facts: [
    { label: "Name", value: "January intake" },
    { label: "Ends", value: null },
  ],
};
const audit = {
  createdAt: "2026-12-01T08:30:00Z",
  createdBy: "creator",
  updatedAt: "2026-12-01T09:00:00Z",
  updatedBy: "editor",
  entries: [],
};

const stubs = {
  UDashboardPanel: { template: '<div><slot name="header"/><slot name="body"/></div>' },
  UDashboardNavbar: true,
  UDashboardSidebarCollapse: true,
  UButton: {
    props: ["label", "to"],
    template: '<a v-if="to" :href="to">{{ label }}</a><button v-else>{{ label }}</button>',
  },
  USkeleton: { template: '<div aria-label="Loading record" />' },
  UAlert: { props: ["title"], template: "<p>{{ title }}</p>" },
  EmhareCompactRecordDetail: Layout,
  EmhareRecordAuditHistory: {
    props: ["history"],
    template: "<p>History by {{ history.createdBy }}</p>",
  },
  UTabs: defineComponent({
    props: ["modelValue"],
    emits: ["update:modelValue"],
    template: `<div><button @click="$emit('update:modelValue', 'details')">Details</button>
      <button @click="$emit('update:modelValue', 'audit')">Audit</button>
      <slot name="content" :item="{ value: modelValue }" /></div>`,
  }),
};

async function open() {
  const wrapper = mount(defineComponent({ setup: () => () => h(Suspense, () => h(Page)) }), {
    global: { stubs },
  });
  await flushPromises();
  return wrapper;
}

beforeEach(() => {
  vi.resetAllMocks();
  route = {
    path: "/operations/register-records/intakes/id",
    params: { kind: "intakes", recordId: "id" },
    query: {},
  };
  allowed = true;
  loading = false;
  request.mockResolvedValue({ details, audit });
  vi.stubGlobal("computed", computed);
  vi.stubGlobal("definePageMeta", vi.fn());
  vi.stubGlobal("useRoute", () => route);
  vi.stubGlobal("useEmhareApi", () => ({ request }));
  vi.stubGlobal("useOperationsAccess", () => ({ canAccessNavigationItem: () => allowed }));
  vi.stubGlobal("navigateTo", navigateTo);
  vi.stubGlobal("useAsyncData", async (_key: unknown, fetchResult: () => Promise<unknown>) => {
    if (loading) return { data: ref(null), pending: ref(true), error: ref(null), refresh };
    try {
      return { data: ref(await fetchResult()), pending: ref(false), error: ref(null), refresh };
    } catch (error) {
      return { data: ref(null), pending: ref(false), error: ref(error), refresh };
    }
  });
});

describe("Compact register details", () => {
  it("opens one record with its existing workspace and loads revisions only on Audit", async () => {
    const wrapper = await open();
    expect(wrapper.get("h1").text()).toBe("January intake");
    expect(wrapper.text()).toContain("—");
    expect(wrapper.get('a[href="/operations/academic-calendar/intakes/id"]').text()).toBe(
      "Open record workspace",
    );
    expect(request.mock.calls).toEqual([[endpoint]]);
    await wrapper.get("button:last-of-type").trigger("click");
    expect(navigateTo).toHaveBeenCalledWith(
      { path: route.path, query: { tab: "audit" } },
      { replace: true },
    );
  });

  it("loads a bookmarked audit tab and retains its record heading", async () => {
    route.query.tab = "audit";
    const wrapper = await open();
    expect(wrapper.get("h1").text()).toBe(details.title);
    expect(wrapper.text()).toContain("History by creator");
    expect(request.mock.calls).toEqual([[endpoint], [endpoint + "?audit=true"]]);
    await wrapper.get("button:first-of-type").trigger("click");
    expect(navigateTo).toHaveBeenCalledWith({ path: route.path, query: {} }, { replace: true });
  });

  it.each(["unsupported", "restricted"])("never requests %s records", async (scenario) => {
    if (scenario === "unsupported") route.params.kind = "some-table";
    else allowed = false;
    expect((await open()).text()).toContain("Record unavailable");
    expect(request).not.toHaveBeenCalled();
  });

  it("offers a retry for a failed record or audit request", async () => {
    request.mockRejectedValueOnce(new Error("Record failed"));
    const failedRecord = await open();
    expect(failedRecord.text()).toContain("Record unavailable");
    await failedRecord.get("button").trigger("click");
    expect(refresh).toHaveBeenCalledOnce();

    route.query.tab = "audit";
    request.mockReset();
    request
      .mockResolvedValueOnce({ details, audit: null })
      .mockRejectedValueOnce(new Error("Audit failed"));
    const failedAudit = await open();
    expect(failedAudit.text()).toContain("Audit history unavailable");
    await failedAudit
      .findAll("button")
      .find((button) => button.text() === "Retry audit history")!
      .trigger("click");
    expect(refresh).toHaveBeenCalledTimes(2);
  });

  it("renders an empty loading placeholder until the record responds", async () => {
    loading = true;
    const wrapper = await open();
    expect(wrapper.find('[aria-label="Loading record"]').exists()).toBe(true);
    expect(wrapper.find("h1").exists()).toBe(false);
  });

  it("uses service-owned endpoints for each enrolled register", () => {
    for (const [kind, register] of compactRegisters) {
      expect(register.api).toMatch(new RegExp("/compact-records/" + kind + "$"));
      expect(register.path).toMatch(/^\/operations\//);
    }
  });
});
