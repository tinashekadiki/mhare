// Author: Tinashe K
import { enableAutoUnmount, flushPromises, mount } from "@vue/test-utils";
import { ref, defineComponent, h } from "vue";
import { it, expect, vi, afterEach, beforeEach } from "vitest";
import Generator from "../../components/reports/EmhareTableReport.vue";
import {
  registerFilters,
  tableReportsKey,
  provideTableReports,
} from "../../composables/useTableReports";

enableAutoUnmount(afterEach);
afterEach(() => vi.unstubAllGlobals());
const request = vi.fn(),
  navigate = vi.fn();
const definition = {
  title: "Payment register",
  home: "/operations/finance-collections",
  columns: { paymentNumber: "Payment", transactionCurrencyCode: "Currency" },
};
const catalogue = ref<Record<string, typeof definition>>({});
const stubs = {
  UIcon: true,
  EmhareRemoteSelect: true,
  EmhareInfoTip: true,
  EmhareRecentReports: true,
  UAlert: true,
  UFormField: { template: "<label><slot/></label>" },
  UButton: { props: ["label"], template: "<button>{{label}}</button>" },
  USelect: {
    props: ["modelValue"],
    template:
      '<select @change="$emit(\'update:modelValue\',$event.target.value)"><option value="paymentNumber">Payment</option><option value="transactionCurrencyCode">Currency</option></select>',
  },
  UInput: {
    props: ["modelValue"],
    template:
      '<input :value="modelValue" @input="$emit(\'update:modelValue\',$event.target.value)"/>',
  },
};
beforeEach(() => {
  request.mockReset();
  navigate.mockReset();
  vi.stubGlobal("useEmhareApi", () => ({ request, errorMessage: () => "Unavailable" }));
  vi.stubGlobal("navigateTo", navigate);
  catalogue.value = { "table-payments": definition };
});
function mountReport(resource = "payments") {
  return mount(Generator, {
    props: { resource, criteria: { queue: "PENDING", search: "initial", size: 2 }, total: 14084 },
    global: {
      provide: {
        [tableReportsKey as symbol]: {
          catalogue,
          returning: ref(),
          drafts: new Map(),
          error: ref(false),
          currentPath: () => "/operations/finance-collections",
        },
      },
      stubs,
    },
  });
}
it("makes one requester run only on explicit Generate with an independent filter copy", async () => {
  const view = mountReport();
  const toggle = view.get("button[aria-expanded]");
  expect(toggle.attributes("aria-expanded")).toBe("false");
  expect(view.find("input").exists()).toBe(false);
  await toggle.trigger("click");
  expect(view.text()).toContain((14084).toLocaleString() + " records");
  expect(view.get('[label="Report scope"]').attributes("text")).toContain("all matching records");
  expect(view.text()).toContain("Preview");
  expect(view.text()).toContain("Download");
  const search = () => view.get('[aria-label="Report search"]');
  await search().setValue("changed");
  await toggle.trigger("click");
  await toggle.trigger("click");
  expect((search().element as HTMLInputElement).value).toBe("changed");
  await view.get("[data-use-table-filters]").trigger("click");
  expect((search().element as HTMLInputElement).value).toBe("initial");
  expect(request).not.toHaveBeenCalled();
  await view.get('[aria-label="Report column"]').setValue("transactionCurrencyCode");
  await view.get('[aria-label="Report value"]').setValue("ZWG");
  request.mockResolvedValue({ id: "job-1" });
  await view
    .findAll("button")
    .find((b) => b.text() === "Generate")!
    .trigger("click");
  await flushPromises();
  expect(request).toHaveBeenCalledExactlyOnceWith("/api/reports/runs/table-payments", {
    method: "POST",
    retry: 0,
    body: {
      queue: "PENDING",
      search: "initial",
      match: "transactionCurrencyCode",
      contains: "ZWG",
    },
  });
  expect(navigate).toHaveBeenCalledWith({
    path: "/operations/report-preview",
    query: { job: "job-1", source: "overview" },
  });
});
it("removes the panel when access is absent", async () => {
  const view = mountReport("users");
  expect(view.find("button").exists()).toBe(false);
});
it("drops pagination and blanks but preserves meaningful false and zero values", () => {
  expect(
    registerFilters({
      page: 3,
      size: 1,
      search: " ",
      status: "OPEN",
      active: false,
      level: 0,
      unused: null,
    }),
  ).toEqual({ status: "OPEN", active: "false", level: "0" });
});
it("loads only permitted register definitions and retries a failed catalogue fetch", async () => {
  vi.stubGlobal("useRoute", () => ({ fullPath: "/operations/admissions?stage=OFFER" }));
  request
    .mockRejectedValueOnce(new Error())
    .mockResolvedValueOnce({ "table-applications": definition })
    .mockResolvedValueOnce({ id: "job" });
  const parent = defineComponent({
    setup() {
      provideTableReports();
      return () =>
        h(Generator, {
          resource: "applications",
          total: 1,
          criteria: { stage: "ALL", "filter.stage": "OFFER", programmeId: "ALL", match: "stage" },
        });
    },
  });
  const view = mount(parent, { global: { stubs } });
  await flushPromises();
  expect(view.text()).toContain("Retry report catalogue");
  await view.get("button").trigger("click");
  await flushPromises();
  await view.get("button").trigger("click");
  expect(view.text()).toContain("1 record");
  await view.get('[aria-label="Report filter stage"]').setValue("RESPONSE");
  await view.get('[aria-label="Report outcome"]').setValue("ACCEPTED");
  await view
    .findAll("button")
    .find((b) => b.text() === "Recent reports")!
    .trigger("click");
  expect(view.findComponent({ name: "EmhareRecentReports" }).exists()).toBe(true);
  await view
    .findAll("button")
    .find((b) => b.text() === "Generate")!
    .trigger("click");
  await flushPromises();
  expect(request).toHaveBeenLastCalledWith(
    "/api/reports/runs/table-applications",
    expect.objectContaining({ body: { "filter.stage": "RESPONSE", outcome: "ACCEPTED" } }),
  );
  view.unmount();
});
it("reopens a saved draft, limits recent state and discards the draft when its parent changes", async () => {
  const returning = ref({ code: "table-payments", filters: { search: "previous" } });
  const drafts = new Map(Array.from({ length: 20 }, (_, i) => [String(i), {}]));
  const view = mount(Generator, {
    props: { resource: "payments" },
    global: {
      stubs,
      provide: {
        [tableReportsKey as symbol]: {
          catalogue,
          returning,
          drafts,
          error: ref(false),
          currentPath: () => "/payments",
        },
      },
    },
  });
  expect(returning.value).toBeUndefined();
  expect((view.get('[aria-label="Report search"]').element as HTMLInputElement).value).toBe(
    "previous",
  );
  await view.get('[aria-label="Paid from"]').setValue("2026-12-31");
  await view.get('[aria-label="Paid until"]').setValue("2026-12-30");
  const generate = () => view.findAll("button").find((b) => b.text() === "Generate")!;
  expect(generate().attributes("disabled")).toBeDefined();
  await view.get('[aria-label="Paid until"]').setValue("2027-01-01");
  request.mockResolvedValueOnce({ id: "next" });
  await generate().trigger("click");
  await flushPromises();
  expect(drafts.size).toBe(20);
  expect(drafts.has("0")).toBe(false);
  expect(drafts.get("next")).toMatchObject({
    filters: { paidFrom: "2026-12-31", paidUntil: "2027-01-01" },
  });
  await view.setProps({ criteria: { recordId: "updated" } });
  expect(view.get("button").attributes("aria-expanded")).toBe("false");
  await view.setProps({ criteria: { search: "current" } });
  await view.get("button").trigger("click");
  expect((view.get('[aria-label="Report search"]').element as HTMLInputElement).value).toBe(
    "current",
  );
});
it("reuses the current Finance scope and exposes requester tasks for granular permissions", async () => {
  const { useFinanceRegister } = await import("../../composables/useFinanceRegister");
  const { permittedTaskSources } = await import("../../utils/background-tasks");
  let queue = "UNRATED";
  const register = useFinanceRegister("payments", undefined, () => ({ queue }));
  expect(register.report).toBe("payments");
  expect(register.reportFilters).toEqual({ queue });
  queue = "PENDING";
  expect(register.reportFilters).toEqual({ queue });
  for (const permission of [
    "CORE_WORKFLOW_TASK",
    "ASSESSMENT_RESULTS_BATCH_READ",
    "FINANCE_BILLING_READ",
  ])
    expect(permittedTaskSources((key) => key === permission)).toContain("overview");
  expect(
    permittedTaskSources((key) =>
      ["ADMISSIONS_CASE_READ", "ADMISSIONS_REPORT_EXPORT"].includes(key),
    ),
  ).toContain("overview");
  expect(permittedTaskSources((key) => key === "ADMISSIONS_CASE_READ")).not.toContain("overview");
});
it("limits the generated report to selected billing events and rejects oversized selections", async () => {
  catalogue.value = { "table-invoiceEvents": definition };
  const view = mountReport("invoiceEvents");
  await view.setProps({
    criteria: { ids: Array.from({ length: 101 }, (_, i) => String(i)).join(",") },
  });
  await view.get("button").trigger("click");
  const generate = () => view.findAll("button").find((b) => b.text() === "Generate")!;
  expect(generate().attributes("disabled")).toBeDefined();
  await view.setProps({ criteria: { ids: "a,b" } });
  await view.get("button").trigger("click");
  request.mockResolvedValueOnce({ id: "invoice" });
  await generate().trigger("click");
  expect(request).toHaveBeenCalledWith(
    "/api/reports/runs/table-invoiceEvents",
    expect.objectContaining({ body: { ids: "a,b" } }),
  );
});

it("copies the applied status, lets staff narrow it and never submits the table page", async () => {
  catalogue.value = { "table-structures": definition };
  const view = mountReport("structures");
  await view.setProps({
    criteria: { application: false, status: "ACTIVE", rating: "RATED", page: 3 },
  });
  await view.get("button").trigger("click");
  const status = view.get('[aria-label="Report filter status"]');
  expect((status.element as HTMLInputElement).value).toBe("ACTIVE");
  await status.setValue("DRAFT");
  request.mockResolvedValueOnce({ id: "draft" });
  await view
    .findAll("button")
    .find((b) => b.text() === "Generate")!
    .trigger("click");
  expect(request).toHaveBeenCalledWith(
    "/api/reports/runs/table-structures",
    expect.objectContaining({ body: { application: "false", status: "DRAFT", rating: "RATED" } }),
  );
});
