import { notifyTasksChanged } from "@emhare/portal-shell/utils/task-events";
vi.mock("@emhare/portal-shell/utils/task-events", () => ({ notifyTasksChanged: vi.fn() }));
// Author: Tinashe K
import { interactiveTableStubs } from "../../../../tests/unit/support/operational-page";

import { computed, defineComponent, onMounted, ref, type Component } from "vue";
import { flushPromises, mount } from "@vue/test-utils";
import { beforeEach, describe, expect, it, vi } from "vitest";

Object.assign(globalThis, { computed, onMounted, ref });
vi.stubGlobal("definePageMeta", vi.fn());

describe("Admissions operational report page", () => {
  const FilterSelectStub = defineComponent({
    name: "FilterSelectStub",
    props: ["items", "modelValue", "params", "resource", "formatLabel"],
    emits: ["update:modelValue", "selected"],
    template: '<div class="filter-select-stub" />',
  });
  const DashboardPanelStub = defineComponent({
    template: '<div><slot name="header" /><slot name="body" /></div>',
  });
  const DefaultSlotStub = defineComponent({
    template: "<div><slot /></div>",
  });
  const DashboardNavbarStub = defineComponent({
    props: ["title"],
    template: '<header><slot name="leading" /><h1>{{ title }}</h1><slot name="right" /></header>',
  });
  const NamedSlotsStub = defineComponent({
    template:
      '<section><slot name="leading" /><slot name="left" /><slot name="right" /><slot /></section>',
  });
  const ButtonStub = defineComponent({
    inheritAttrs: false,
    props: ["label", "to"],
    emits: ["click"],
    template:
      '<a v-if="to" :href="to">{{ label }}</a><button v-else :aria-label="$attrs[\'aria-label\']" @click="$emit(\'click\')">{{ label }}</button>',
  });
  const AlertStub = defineComponent({
    props: ["title", "description"],
    template: '<div class="alert-stub">{{ title }} {{ description }}</div>',
  });
  const SkeletonStub = defineComponent({ template: '<div class="skeleton-stub" />' });

  const request = vi.fn();
  function operationalReportResponse() {
    return {
      definition: {
        code: "APPLICATION_DEMAND",
        family: "Application demand",
        title: "Programme and academic-unit demand",
        description: "Compare Programme demand and outcomes.",
        formats: ["SCREEN", "BAR_CHART", "CSV", "XLSX", "PDF"],
        variants: ["Programme application report"],
      },
      generatedAt: "2026-08-14T09:00:00Z",
      metrics: [
        { label: "Applications", value: "2" },
        { label: "Applicants", value: "2" },
      ],
      columns: [
        { key: "programme", label: "Programme" },
        { key: "choices", label: "Choices" },
      ],
      rows: [["HCS · Computer Science", "3"]],
      totalElements: 1,
      chart: [{ label: "HCS", value: 3, series: "Programme choices" }],
      notes: ["Applications and applicants are distinct."],
    };
  }

  function mountReportPage(ReportPage: Component) {
    return mount(ReportPage, {
      global: {
        stubs: {
          ...interactiveTableStubs,
          EmhareRecentReports: true,
          EmhareJobProgress: {
            props: ["state", "detail"],
            template: `<small>{{state}} {{detail}}<button aria-label="Retry" @click="$emit('retry')">Retry</button><button aria-label="Dismiss" @click="$emit('dismiss')">Dismiss</button></small>`,
          },
          UDashboardPanel: DashboardPanelStub,
          UDashboardNavbar: DashboardNavbarStub,
          UDashboardToolbar: NamedSlotsStub,
          UFormField: DefaultSlotStub,
          UButton: ButtonStub,
          UAlert: AlertStub,
          UBadge: DefaultSlotStub,
          USelect: {
            props: ["modelValue", "items"],
            emits: ["update:modelValue"],
            template: "<select />",
          },
          USelectMenu: FilterSelectStub,
          EmhareRemoteSelect: FilterSelectStub,
          USkeleton: SkeletonStub,
        },
      },
    });
  }

  beforeEach(() => {
    vi.clearAllMocks();
    sessionStorage.clear();
    vi.stubGlobal("useEmhareAuth", () => ({ hasPermission: () => true }));
    request.mockReset();

    vi.stubGlobal("navigateTo", vi.fn());
    request.mockImplementation(async (path: string) => {
      if (path.endsWith("/catalogue")) return [operationalReportResponse().definition];
      if (path.includes("/page?")) return operationalReportResponse();
      return { id: "report", state: "SUCCEEDED" };
    });
    vi.stubGlobal("useRoute", () => ({ params: { reportCode: "application-demand" } }));
    vi.stubGlobal("useEmhareApi", () => ({ request, errorMessage: (e: Error) => e.message }));
  });
  const job = "00000000-0000-4000-8000-000000000012";
  async function open(reportCode = "application-demand", linked?: string) {
    vi.stubGlobal("useRoute", () => ({ params: { reportCode }, query: { job: linked } }));
    const view = mountReportPage(
      (await import("../../pages/operations/admissions-reports/[reportCode].vue")).default,
    );
    await flushPromises();
    return view;
  }
  it("loads only the definition before Generate, then navigates to the scoped run", async () => {
    const view = await open(),
      vm = view.vm as any;
    expect(request).toHaveBeenCalledTimes(1);
    expect(view.text()).toContain("Programme and academic-unit demand");
    Object.assign(vm.filters, {
      intakeId: "aug",
      genderCode: "F",
      categoryCode: "LOCAL",
      applicationTypeId: "type",
    });
    await vm.generateReport();
    expect(request).toHaveBeenLastCalledWith("/api/admissions/reports/runs/APPLICATION_DEMAND", {
      method: "POST",
      retry: 0,
      body: { intakeId: "aug", genderCode: "F", categoryCode: "LOCAL", applicationTypeId: "type" },
    });
    expect(navigateTo).toHaveBeenCalledWith({
      path: "/operations/report-preview",
      query: { source: "reports", job: "report" },
    });
    expect(notifyTasksChanged).toHaveBeenCalled();
    view.unmount();
  });
  it("restricts the detailed register to the selected unit branch, programme and status", async () => {
    const view = await open("applicant-registers"),
      vm = view.vm as any;
    vm.selectUnit(0, { id: "faculty", hasChildren: true });
    vm.filters.programmeId = "old";
    vm.selectUnit(1, { id: "department", hasChildren: false });
    expect(vm.filters.programmeId).toBe("__ALL__");
    expect(vm.unitLevels).toBe(2);
    Object.assign(vm.filters, { programmeId: "new", applicationStatus: "CONVERTED" });
    await view
      .findAll("button")
      .find((b) => b.text() === "Generate detailed register")!
      .trigger("click");
    expect(request).toHaveBeenCalledWith(
      "/api/admissions/reports/runs/detailed",
      expect.objectContaining({
        body: { programmeId: "new", applicationStatus: "CONVERTED", academicUnitId: "department" },
      }),
    );
    vm.selectUnit(0);
    expect(vm.unitLevels).toBe(1);
    vm.clearFilters();
    expect(vm.reportQueryParameters().toString()).toBe("");
    view.unmount();
  });
  it("sends paid dates and the 1st-choice unit for payments received", async () => {
    const view = await open("payments-received"),
      vm = view.vm as any;
    expect(view.find('[aria-label="Application status"]').exists()).toBe(false);
    vm.selectUnit(0, { id: "science", hasChildren: false });
    vm.setDateFilter("paidFrom", "2027-01-10");
    vm.setDateFilter("paidTo", "2027-01-01");
    await vm.generateReport();
    expect(request).toHaveBeenCalledTimes(1);
    expect(vm.errorMessage).toBe("The paid-to date must be on or after the paid-from date.");
    vm.setDateFilter("paidTo", "2027-01-31");
    expect(vm.dateFilter("paidTo")).toBe("2027-01-31");
    await vm.generateReport();
    expect(request).toHaveBeenLastCalledWith("/api/admissions/reports/runs/PAYMENTS_RECEIVED", {
      method: "POST",
      retry: 0,
      body: { paidFrom: "2027-01-10", paidTo: "2027-01-31", academicUnitId: "science" },
    });
    vm.setDateFilter("paidFrom", "");
    expect(vm.dateFilter("paidFrom")).toBe("");
    view.unmount();
  });
  it("retains read-only summary pagination and charts without an export route", async () => {
    vi.stubGlobal("useEmhareAuth", () => ({ hasPermission: () => false }));
    const view = await open(),
      vm = view.vm as any;
    await vm.generateReport();
    await flushPromises();
    expect(request).toHaveBeenCalledWith("/api/admissions/reports/APPLICATION_DEMAND/jobs", {
      method: "POST",
      retry: 0,
    });
    expect(view.text()).toContain("HCS · Computer Science");
    expect(vm.maximumChartValue).toBe(3);
    expect(vm.readStep).toBe(4);
    expect(vm.canDownloadRegister).toBe(false);
    expect(navigateTo).not.toHaveBeenCalled();
    vm.page = 2;
    vm.search = " HCS ";
    await vm.loadReport();
    expect(request).toHaveBeenLastCalledWith(
      expect.stringContaining("/jobs/report/page?page=1&size=25&search=HCS"),
    );
    vm.resetReport();
    await flushPromises();
    expect(vm.page).toBe(1);
    request.mockRejectedValueOnce(Error("Expired"));
    await vm.loadReport();
    expect(vm.errorMessage).toBe("Expired");
    expect(vm.report).toBeNull();
    view.unmount();
  });
  it("reopens the saved scope without creating another job", async () => {
    request.mockResolvedValueOnce({
      id: job,
      state: "SUCCEEDED",
      format: "RUN",
      filters: {
        academicUnit: { path: ["faculty", "department"], hasChildren: false },
        programmeId: "HCS",
      },
    });
    const view = await open("applicant-registers", job),
      vm = view.vm as any;
    expect(vm.filters.programmeId).toBe("HCS");
    expect(vm.academicUnitId).toBe("department");
    expect(vm.canDownloadRegister).toBe(true);
    expect(request.mock.calls.every(([, options]) => !options?.method)).toBe(true);
    view.unmount();
  });
  it.each(["mismatch", "failure", "file", "invalid link", "offline"])(
    "blocks %s on a linked report",
    async (kind) => {
      if (kind === "offline") request.mockRejectedValueOnce(Error("Offline"));
      else
        request.mockResolvedValueOnce({
          id: kind === "mismatch" ? "different" : job,
          state: kind === "failure" ? "FAILED" : "SUCCEEDED",
          format: kind === "file" ? "PDF" : undefined,
        });
      const view = await open("applicant-registers", kind === "invalid link" ? "bad" : job),
        vm = view.vm as any;
      expect(vm.errorMessage).toBeTruthy();
      expect(vm.snapshot).toBe("");
      expect(vm.report).toBeNull();
      view.unmount();
    },
  );
  it("does not navigate away from another page when a delayed submission returns", async () => {
    const view = await open(),
      vm = view.vm as any;
    const deferred = Promise.withResolvers<{ id: string }>();
    request.mockReturnValueOnce(deferred.promise);
    const generation = vm.generateReport();
    await vm.generateReport();
    view.unmount();
    deferred.resolve({ id: job });
    await generation;
    expect(navigateTo).not.toHaveBeenCalled();
    expect(notifyTasksChanged).toHaveBeenCalledTimes(1);
  });
  it("polls queued summary jobs and stops on unmount", async () => {
    vi.useFakeTimers({ toFake: ["setTimeout", "clearTimeout"] });
    try {
      const view = await open(),
        vm = view.vm as any;
      request
        .mockResolvedValueOnce({ id: job, state: "QUEUED" })
        .mockResolvedValueOnce({ id: job, state: "RUNNING" });
      const generation = vm.readSnapshot();
      await vi.advanceTimersByTimeAsync(1200);
      expect(vm.readStep).toBe(2);
      view.unmount();
      await vi.advanceTimersByTimeAsync(1200);
      await generation;
      expect(vm.snapshot).toBe("");
    } finally {
      vi.useRealTimers();
    }
  });
});
