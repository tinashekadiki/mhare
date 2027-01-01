import { notifyTasksChanged } from "@emhare/portal-shell/utils/task-events";
vi.mock("@emhare/portal-shell/utils/task-events", () => ({ notifyTasksChanged: vi.fn() }));
import { lookupPage } from "../../../../tests/unit/support/academic-lookup";
// Author: Tinashe K
import { interactiveTableStubs } from "../../../../tests/unit/support/operational-page";
import { operationalStubs } from "../../../../tests/unit/support/operational-page";
import { flushPromises, mount } from "@vue/test-utils";
import { computed, defineComponent, onMounted, reactive, ref } from "vue";
import { beforeEach, describe, expect, it, vi } from "vitest";
import RegistrationReports from "../../pages/operations/registration-reports.vue";

const request = vi.fn();
const showError = vi.fn();
const notify = vi.fn();
const emptyRequests = {
  content: [],
  totalElements: 0,
  totalPages: 0,
  number: 0,
  size: 25,
  first: true,
  last: true,
};

async function render() {
  const wrapper = mount(RegistrationReports, {
    global: {
      stubs: {
        ...interactiveTableStubs,
        UDashboardPanel: defineComponent({
          template: "<main><slot name='header'/><slot name='body'/><slot/></main>",
        }),
        UDashboardNavbar: defineComponent({
          template: "<header><slot name='leading'/><slot name='right'/></header>",
        }),
        UDashboardSidebarCollapse: true,
        UAlert: true,
        EmhareStatusPill: true,
        UButton: defineComponent({
          props: ["label"],
          emits: ["click"],
          template: "<button @click='$emit(`click`)'>{{label}}</button>",
        }),
        UFormField: defineComponent({ template: "<label><slot/></label>" }),
        USelect: operationalStubs.USelect,
        USelectMenu: operationalStubs.USelectMenu,
      },
    },
  });
  await flushPromises();
  return wrapper;
}

beforeEach(() => {
  vi.resetAllMocks();
  vi.stubGlobal("navigateTo", vi.fn());
  for (const [name, value] of Object.entries({ computed, onMounted, reactive, ref }))
    vi.stubGlobal(name, value);
  vi.stubGlobal("useRoute", () => ({ query: {} }));
  vi.stubGlobal("defineOptions", vi.fn());
  vi.stubGlobal("definePageMeta", vi.fn());
  vi.stubGlobal("useEmhareApi", () => ({ request, errorMessage: (error: Error) => error.message }));
  vi.stubGlobal("useEmhareConfirm", () => ({ showError }));
  vi.stubGlobal("useToast", () => ({ add: notify }));
  request.mockImplementation(async (url: string, options?: { method?: string }) => {
    if (options?.method === "POST") return { id: "run" };
    if (/^\/api\/academic\/(registers|lookups)\//.test(url))
      return lookupPage(url, {
        academicPeriods: [],
        programmes: [],
        academicUnits: [],
        modules: [],
      });
    if (url.includes("/register"))
      return {
        columns: ["Registration number"],
        rows: [{ "Registration number": "R260001A" }],
        totalElements: 1,
        page: 0,
        size: 25,
      };
    if (url.includes("/requests")) return emptyRequests;
    throw new Error(`Unexpected URL: ${url}`);
  });
});

describe("registration reports workspace", () => {
  it.each([
    "ENROLMENT",
    "CLASS_LIST",
    "REGISTRATION_PROGRESS",
    "LIFECYCLE_CHANGES",
    "LATE_REGISTRATIONS",
    "AMENDMENTS",
    "CAPACITY_EXCEPTIONS",
    "OVERRIDE_USAGE",
  ])("generates %s once and opens its preview", async (reportType) => {
    const view = await render(),
      vm = view.vm as any;
    expect(request.mock.calls.every(([, options]) => !options?.method)).toBe(true);
    expect(vm.reportTypeItems.map((option: { value: string }) => option.value)).toContain(
      reportType,
    );
    Object.assign(vm.filters, {
      reportType,
      academicUnitId: "faculty",
      programmeId: "BSc",
      moduleId: "M1",
    });
    await view
      .findAll("button")
      .find((button) => button.text() === "Generate")!
      .trigger("click");
    await flushPromises();
    expect(request).toHaveBeenCalledWith("/api/student-records/registration-reports/requests", {
      method: "POST",
      retry: 0,
      body: {
        reportType,
        outputFormat: "PDF",
        academicPeriodId: null,
        academicUnitId: "faculty",
        programmeId: "BSc",
        moduleId: reportType === "CLASS_LIST" ? "M1" : null,
      },
    });
    expect(notifyTasksChanged).toHaveBeenCalledTimes(1);
    expect(navigateTo).toHaveBeenCalledWith({
      path: "/operations/report-preview",
      query: { source: "registration", job: "run" },
    });
    view.unmount();
  });
  it("keeps history filtering and pagination independent of generation", async () => {
    const view = await render(),
      vm = view.vm as any;
    expect(vm.reportScopes()).toEqual({
      programmeId: null,
      moduleId: null,
      academicPeriodId: null,
      academicUnitId: null,
    });
    await vm.applyExportQuery("search=class");
    await vm.changeRequestPage(1);
    expect(request).toHaveBeenLastCalledWith(
      "/api/student-records/registration-reports/requests?page=1&size=25&search=class",
    );
    await vm.applyExportQuery("");
    expect(vm.requestPage).toBe(0);
    expect(["COMPLETED", "FAILED", "GENERATING"].map(vm.statusTone)).toEqual([
      "success",
      "error",
      "info",
    ]);
    request.mockRejectedValueOnce(new Error("Offline"));
    await vm.loadRequests();
    expect(vm.loadError).toBe("Offline");
    await vm.loadRequests();
    expect(vm.loadError).toBe("");
    view.unmount();
  });
  it("redirects a saved link without submitting again", async () => {
    vi.stubGlobal("useRoute", () => ({ query: { job: "mine" } }));
    const view = await render();
    expect(navigateTo).toHaveBeenCalledWith(
      { path: "/operations/report-preview", query: { job: "mine", source: "registration" } },
      { replace: true },
    );
    expect(notifyTasksChanged).not.toHaveBeenCalled();
    view.unmount();
  });
});
