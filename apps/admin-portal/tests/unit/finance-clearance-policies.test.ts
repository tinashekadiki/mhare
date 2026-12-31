import { lookupPage } from "../../../../tests/unit/support/academic-lookup";
// Author: Tinashe K
import { operationalStubs } from "../../../../tests/unit/support/operational-page";
import { flushPromises, mount } from "@vue/test-utils";
import { computed, defineComponent, onMounted, reactive, ref } from "vue";
import { beforeEach, describe, expect, it, vi } from "vitest";
import FinanceClearancePolicies from "../../pages/operations/finance-clearance-policies.vue";

const { fire } = vi.hoisted(() => ({ fire: vi.fn() }));
vi.mock("sweetalert2", () => ({ default: { fire } }));
const request = vi.fn();
const showError = vi.fn();
const notify = vi.fn();
const hasPermission = vi.fn(() => true);

async function render() {
  const wrapper = mount(FinanceClearancePolicies, {
    global: {
      stubs: {
        UDashboardPanel: defineComponent({
          template: "<main><slot name='header'/><slot name='body'/><slot/></main>",
        }),
        UDashboardNavbar: defineComponent({
          template: "<header><slot name='leading'/><slot name='right'/></header>",
        }),
        UDashboardSidebarCollapse: true,
        UAlert: true,
        USkeleton: true,
        EmharePaginatedTable: operationalStubs.EmharePaginatedTable,
        UTooltip: operationalStubs.UPopover,
        EmhareStatusPill: true,
        UButton: defineComponent({
          props: ["label"],
          emits: ["click"],
          template: "<button @click='$emit(`click`)'>{{label}}</button>",
        }),
        UFormField: defineComponent({ template: "<label><slot/></label>" }),
        UInput: true,
        USelect: true,
        USelectMenu: operationalStubs.USelectMenu,
        EmhareRecordDrawer: defineComponent({
          props: ["open"],
          template: "<aside v-if='open'><slot name='body'/><slot name='footer'/></aside>",
        }),
      },
    },
  });
  await flushPromises();
  return wrapper;
}

beforeEach(() => {
  vi.stubGlobal("useCompactRegisterAction", () => ({ bind: vi.fn(), bindWorkflow: vi.fn() }));
  vi.resetAllMocks();
  for (const [name, value] of Object.entries({ computed, onMounted, reactive, ref }))
    vi.stubGlobal(name, value);
  vi.stubGlobal("defineOptions", vi.fn());
  vi.stubGlobal("definePageMeta", vi.fn());
  vi.stubGlobal("useEmhareApi", () => ({ request, errorMessage: (error: Error) => error.message }));
  vi.stubGlobal("useEmhareAuth", () => ({ hasPermission }));
  vi.stubGlobal("useEmhareConfirm", () => ({ showError }));
  vi.stubGlobal("useToast", () => ({ add: notify }));
  request.mockImplementation(async (url: string, options?: { method?: string }) => {
    if (options?.method === "POST") return {};
    if (url.startsWith("/api/finance/registers/clearancePolicies?"))
      return { items: [], totalElements: 0 };
    if (/^\/api\/academic\/(registers|lookups)\//.test(url))
      return lookupPage(url, { academicPeriods: [] });
    throw new Error(`Unexpected URL: ${url}`);
  });
});

describe("Finance registration clearance policies", () => {
  it("renders draft, active, and retired policy evidence with period precedence", async () => {
    request.mockImplementation(async (url: string) => {
      if (url.startsWith("/api/finance/registers/clearancePolicies?"))
        return {
          items: [
            {
              id: "draft",
              code: "DEFAULT",
              name: "Institution default",
              status: "DRAFT",
              maximumOutstandingBaseAmount: 0,
              academicPeriodId: null,
              validFrom: "2027-01-01T00:00:00Z",
              validUntil: null,
            },
            {
              id: "active",
              code: "SEMESTER",
              name: "Semester policy",
              status: "ACTIVE",
              maximumOutstandingBaseAmount: 25,
              academicPeriodId: "period-1",
              validFrom: "2027-02-01T00:00:00Z",
              validUntil: "2027-03-01T00:00:00Z",
            },
            {
              id: "retired",
              code: "UNKNOWN",
              name: "Historical policy",
              status: "RETIRED",
              maximumOutstandingBaseAmount: 50,
              academicPeriodId: "unknown-period",
              validFrom: "2026-01-01T00:00:00Z",
              validUntil: null,
            },
          ],
          totalElements: 3,
        };
      if (/^\/api\/academic\/(registers|lookups)\//.test(url))
        return lookupPage(url, {
          academicPeriods: [{ id: "period-1", code: "2027-S1", name: "Semester 1" }],
        });
      throw new Error(`Unexpected URL: ${url}`);
    });

    const wrapper = await render();

    const view = wrapper.vm as unknown as Record<string, any>;
    view.openDrawer();
    await flushPromises();
    await wrapper.get('[aria-label="Academic period"]').setValue("period-1");
    expect(view.form.academicPeriodId).toBe("period-1");
    view.drawerOpen = false;
    await flushPromises();
    expect(wrapper.text()).toContain("Institution default");
    expect(wrapper.text()).toContain("2027-S1 · Semester 1");
    expect(wrapper.text()).toContain("unknown-period");
    expect(wrapper.text()).toContain("Open ended");
    expect(wrapper.findAll("button").map((button) => button.text())).toEqual(
      expect.arrayContaining(["New policy", "Activate", "Retire"]),
    );

    fire.mockResolvedValue({ isConfirmed: false });
    for (const button of wrapper
      .findAll("button")
      .filter((candidate) => ["Activate", "Retire"].includes(candidate.text()))) {
      await button.trigger("click");
    }
    await flushPromises();
  });

  it("hides maker and checker actions when the operator lacks those capabilities", async () => {
    hasPermission.mockReturnValue(false);
    request.mockImplementation(async (url: string) => {
      if (url.startsWith("/api/finance/registers/clearancePolicies?"))
        return {
          items: [
            {
              id: "draft",
              code: "DEFAULT",
              name: "Institution default",
              status: "DRAFT",
              maximumOutstandingBaseAmount: 0,
              academicPeriodId: null,
              validFrom: "2027-01-01T00:00:00Z",
              validUntil: null,
            },
          ],
          totalElements: 3,
        };
      if (/^\/api\/academic\/(registers|lookups)\//.test(url))
        return lookupPage(url, { academicPeriods: [] });
      throw new Error(`Unexpected URL: ${url}`);
    });

    const wrapper = await render();
    const labels = wrapper.findAll("button").map((button) => button.text());

    expect(labels).not.toContain("New policy");
    expect(labels).not.toContain("Activate");
  });

  it("surfaces load failures and clears the loading state", async () => {
    request.mockRejectedValueOnce(new Error("Finance is unavailable."));

    const wrapper = await render();
    const vm = wrapper.vm as unknown as Record<string, any>;

    expect(vm.loadError).toBe("Finance is unavailable.");
    expect(vm.loading).toBe(false);
  });

  it("initialises the drawer and rejects incomplete or negative policies", async () => {
    const wrapper = await render();
    const vm = wrapper.vm as unknown as Record<string, any>;
    request.mockClear();

    vm.openDrawer();
    expect(vm.drawerOpen).toBe(true);
    expect(vm.form.validFrom).toMatch(/^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}$/);
    await vm.createPolicy();
    vm.form.code = "CODE";
    vm.form.name = "Name";
    vm.form.maximumOutstandingBaseAmount = -1;
    await vm.createPolicy();

    expect(request.mock.calls.filter(([, options]) => options?.method)).toHaveLength(0);
  });

  it("creates a USD threshold policy as a draft", async () => {
    const wrapper = await render();
    const vm = wrapper.vm as unknown as Record<string, any>;
    vm.openDrawer();
    Object.assign(vm.form, {
      code: "REG-CLR-2026",
      name: "Registration clearance",
      maximumOutstandingBaseAmount: 25,
      validFrom: "2026-09-02T08:00",
    });
    await vm.createPolicy();
    expect(request).toHaveBeenCalledWith(
      "/api/finance/registration-clearance-policies",
      expect.objectContaining({
        method: "POST",
        body: expect.objectContaining({ maximumOutstandingBaseAmount: 25 }),
      }),
    );
    expect(notify).toHaveBeenCalledWith(
      expect.objectContaining({ title: "Clearance policy created" }),
    );
    expect(vm.drawerOpen).toBe(false);
    expect(vm.saving).toBe(false);
  });

  it("normalises optional policy scope and validity while preserving USD amounts", async () => {
    const wrapper = await render();
    const vm = wrapper.vm as unknown as Record<string, any>;
    Object.assign(vm.form, {
      code: " period-policy ",
      name: " Semester policy ",
      academicPeriodId: "period-1",
      maximumOutstandingBaseAmount: 12.5,
      validFrom: "2027-02-01T08:00",
      validUntil: "2027-03-01T08:00",
    });

    await vm.createPolicy();

    expect(request).toHaveBeenCalledWith(
      "/api/finance/registration-clearance-policies",
      expect.objectContaining({
        body: expect.objectContaining({
          code: "PERIOD-POLICY",
          name: "Semester policy",
          academicPeriodId: "period-1",
          maximumOutstandingBaseAmount: 12.5,
          validUntil: expect.stringContaining("2027-03-01"),
        }),
      }),
    );
  });

  it("reports policy creation failures without leaving the form busy", async () => {
    const wrapper = await render();
    const vm = wrapper.vm as unknown as Record<string, any>;
    Object.assign(vm.form, {
      code: "CODE",
      name: "Policy",
      maximumOutstandingBaseAmount: 0,
      validFrom: "2027-02-01T08:00",
    });
    request.mockRejectedValueOnce(new Error("Duplicate policy."));

    await vm.createPolicy();

    expect(showError).toHaveBeenCalledWith(
      "Clearance policy could not be created",
      "Duplicate policy.",
    );
    expect(vm.saving).toBe(false);
  });

  it("records independent activation evidence with SweetAlert", async () => {
    const wrapper = await render();
    const vm = wrapper.vm as unknown as Record<string, any>;
    fire.mockResolvedValue({ isConfirmed: true, value: "Threshold independently verified." });
    await vm.decide({ id: "policy-1" }, "activate");
    expect(request).toHaveBeenCalledWith(
      "/api/finance/registration-clearance-policies/policy-1/activate",
      { method: "POST", body: { reason: "Threshold independently verified." } },
    );
    expect(notify).toHaveBeenCalledWith(expect.objectContaining({ title: "Policy activated" }));
    const options = fire.mock.calls[0]?.[0];
    expect(options.inputValidator(" ")).toBe("A decision reason is required.");
    expect(options.inputValidator("Evidence")).toBeUndefined();
  });

  it("records retirement evidence and reports decision failures", async () => {
    const wrapper = await render();
    const vm = wrapper.vm as unknown as Record<string, any>;
    fire.mockResolvedValueOnce({ isConfirmed: true, value: " Policy superseded. " });
    await vm.decide({ id: "policy-1" }, "retire");
    expect(request).toHaveBeenCalledWith(
      "/api/finance/registration-clearance-policies/policy-1/retire",
      { method: "POST", body: { reason: "Policy superseded." } },
    );
    expect(notify).toHaveBeenCalledWith(expect.objectContaining({ title: "Policy retired" }));

    fire.mockResolvedValueOnce({ isConfirmed: true, value: "Retire now." });
    request.mockRejectedValueOnce(new Error("Concurrent policy update."));
    await vm.decide({ id: "policy-1" }, "retire");
    expect(showError).toHaveBeenCalledWith(
      "Policy could not be retired",
      "Concurrent policy update.",
    );
    expect(vm.saving).toBe(false);
  });

  it("cancels dismissed and blank policy decisions", async () => {
    const wrapper = await render();
    const vm = wrapper.vm as unknown as Record<string, any>;
    request.mockClear();
    fire.mockResolvedValueOnce({ isConfirmed: false, value: "Ignored" });
    await vm.decide({ id: "policy-1" }, "activate");
    fire.mockResolvedValueOnce({ isConfirmed: true, value: "   " });
    await vm.decide({ id: "policy-1" }, "activate");
    expect(request).not.toHaveBeenCalled();
  });

  it("formats policy helper values and closes the drawer from the UI", async () => {
    const wrapper = await render();
    const vm = wrapper.vm as unknown as Record<string, any>;
    vm.academicSetup.overview.value = {
      academicPeriods: [{ id: "period-1", code: "2027-S1", name: "Semester 1" }],
    };

    expect(vm.periodLabel(null)).toBe("Institution default");
    expect(vm.periodLabel("period-1")).toBe("2027-S1 · Semester 1");
    expect(vm.periodLabel("missing")).toBe("missing");
    expect(vm.money(25)).toContain("25");
    expect(vm.statusTone("ACTIVE")).toBe("success");
    expect(vm.statusTone("DRAFT")).toBe("info");
    expect(vm.statusTone("RETIRED")).toBe("neutral");
    expect(vm.localDateTime(new Date("2027-02-01T08:30:00Z"))).toHaveLength(16);

    vm.openDrawer();
    await flushPromises();
    const cancel = wrapper.findAll("button").find((button) => button.text() === "Cancel");
    await cancel?.trigger("click");
    expect(vm.drawerOpen).toBe(false);
  });
});

it("keeps the policy register visible when empty and can refresh it", async () => {
  const wrapper = await render();
  expect(wrapper.find("table").exists()).toBe(true);
  request.mockClear();
  await wrapper
    .findAll("button")
    .find((button) => button.text() === "Refresh")!
    .trigger("click");
  await flushPromises();
  expect(request).toHaveBeenCalledWith(expect.stringContaining("registers/clearancePolicies"));
});
it("blocks invalid dates and empty thresholds before saving clearance policy", async () => {
  const wrapper = await render();
  const vm = wrapper.vm as unknown as Record<string, any>;
  vm.openDrawer();
  Object.assign(vm.form, {
    code: "CLEAR",
    name: "Policy",
    validFrom: "2027-01-02T12:00",
    validUntil: "2027-01-01T12:00",
  });
  await vm.createPolicy();
  await flushPromises();
  expect(wrapper.text()).toContain("End date must be after the start");
  vm.form.validUntil = "";
  vm.form.maximumOutstandingBaseAmount = "";
  await vm.createPolicy();
  expect(request.mock.calls.filter(([, options]) => options?.method)).toHaveLength(0);
});
