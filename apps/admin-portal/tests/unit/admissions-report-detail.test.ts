import { notifyTasksChanged } from "@emhare/portal-shell/utils/task-events";
vi.mock("@emhare/portal-shell/utils/task-events", () => ({ notifyTasksChanged: vi.fn() }));
// Author: Tinashe K
import { interactiveTableStubs } from "../../../../tests/unit/support/operational-page";

import { computed, defineComponent, nextTick, onMounted, ref, type Component } from "vue";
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
  const toastAdd = vi.fn();
  const objectUrl = "blob:operational-report-export";
  let anchorClick: ReturnType<typeof vi.spyOn>;

  function pipelineResponse() {
    return {
      generatedAt: "2026-08-14T09:00:00Z",
      totalApplications: 2,
      totalApplicants: 2,
      statusCounts: [],
      paymentCounts: [],
      categoryCounts: [],
      genderCounts: [],
      rankedChoiceCounts: [],
      intakeStatistics: [],
      programmeStatistics: [],
      filterOptions: {
        intakes: [{ value: "intake-1", code: "AUG-2026", label: "August 2026" }],
        applicationTypes: [{ value: "type-1", code: "UNDERGRAD", label: "Undergraduate" }],
        programmes: [{ value: "programme-1", code: "HCS", label: "Computer Science" }],
        categories: [{ value: "LOCAL", code: "LOCAL", label: "Local" }],
        genders: [{ value: "FEMALE", code: "FEMALE", label: "Female" }],
      },
    };
  }

  function operationalReportResponse() {
    return {
      definition: {
        code: "APPLICATION_DEMAND",
        family: "Application demand",
        title: "Programme and academic-unit demand",
        description: "Compare Programme demand and outcomes.",
        formats: ["SCREEN", "BAR_CHART", "XLSX", "PDF"],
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
          USelect: FilterSelectStub,
          USelectMenu: FilterSelectStub,
          EmhareRemoteSelect: FilterSelectStub,
          USkeleton: SkeletonStub,
          UInput: {
            props: ["modelValue", "min", "max"],
            emits: ["update:modelValue"],
            template: `<input :value="modelValue" :min="min" :max="max" @input="$emit('update:modelValue', $event.target.value)" />`,
          },
        },
      },
    });
  }

  beforeEach(() => {
    vi.clearAllMocks();
    sessionStorage.clear();
    vi.stubGlobal("useEmhareAuth", () => ({ hasPermission: () => true }));
    request.mockReset();
    request.mockImplementation((path: string) => {
      if (path.includes("/exports?")) return Promise.resolve({ id: "export", state: "SUCCEEDED" });
      if (path.endsWith("/file")) return Promise.resolve(new Blob(["export"]));
      if (!path.includes("/page?")) return Promise.resolve({ id: "report", state: "SUCCEEDED" });
      if (path.includes("/filter-options"))
        return Promise.resolve(pipelineResponse().filterOptions);
      return Promise.resolve(operationalReportResponse());
    });
    vi.stubGlobal("useRoute", () => ({ params: { reportCode: "application-demand" } }));
    vi.stubGlobal("useToast", () => ({ add: toastAdd }));
    vi.stubGlobal("useEmhareApi", () => ({
      request,
      errorMessage: vi.fn((_error, fallback) => fallback),
    }));
    Object.assign(URL, {
      createObjectURL: vi.fn(() => objectUrl),
      revokeObjectURL: vi.fn(),
    });
    anchorClick = vi
      .spyOn(HTMLAnchorElement.prototype, "click")
      .mockImplementation(() => undefined);
  });

  it("loads the route report as a complete dedicated workspace", async () => {
    const ReportPage = (await import("../../pages/operations/admissions-reports/[reportCode].vue"))
      .default;
    const wrapper = mountReportPage(ReportPage);
    await flushPromises();

    expect(request).not.toHaveBeenCalledWith("/api/admissions/reports/filter-options");
    expect(request).toHaveBeenCalledWith(
      "/api/admissions/reports/APPLICATION_DEMAND/jobs/report/page?page=0&size=25",
    );
    expect(wrapper.findAll("h1").map((heading) => heading.text())).toEqual([
      "Programme and academic-unit demand",
    ]);
    expect(wrapper.text()).toContain("HCS · Computer Science");
    expect(wrapper.text()).toContain("Visual summary");
    expect(wrapper.get("a").attributes("href")).toBe("/operations/admissions-reports");
  });

  it("applies selected filters to the visible report", async () => {
    const ReportPage = (await import("../../pages/operations/admissions-reports/[reportCode].vue"))
      .default;
    const wrapper = mountReportPage(ReportPage);
    await flushPromises();
    const selects = wrapper.findAllComponents(FilterSelectStub);

    selects[0]!.vm.$emit("update:modelValue", "intake-1");
    selects[2]!.vm.$emit("update:modelValue", "programme-1");
    await nextTick();
    await wrapper
      .findAll("button")
      .find((button) => button.text() === "Apply filters")!
      .trigger("click");
    await flushPromises();

    expect(request).toHaveBeenCalledWith(
      "/api/admissions/reports/APPLICATION_DEMAND/jobs?intakeId=intake-1&programmeId=programme-1",
      { method: "POST" },
    );
  });

  it.each([
    ["Export Excel workbook", "xlsx"],
    ["Export PDF", "pdf"],
  ])("downloads %s using the active filters", async (label, format) => {
    const ReportPage = (await import("../../pages/operations/admissions-reports/[reportCode].vue"))
      .default;
    const wrapper = mountReportPage(ReportPage);
    await flushPromises();
    const selects = wrapper.findAllComponents(FilterSelectStub);
    selects[0]!.vm.$emit("update:modelValue", "intake-1");
    selects[3]!.vm.$emit("update:modelValue", "LOCAL");
    await nextTick();

    await wrapper
      .findAll("button")
      .find((button) => button.text() === label)!
      .trigger("click");
    await flushPromises();

    expect(request).toHaveBeenCalledWith(
      "/api/admissions/reports/APPLICATION_DEMAND/jobs?intakeId=intake-1&categoryCode=LOCAL",
      { method: "POST" },
    );
    expect(request).toHaveBeenCalledWith(
      `/api/admissions/reports/APPLICATION_DEMAND/jobs/report/exports?format=${format}`,
      { method: "POST" },
    );
    expect(request).toHaveBeenLastCalledWith(
      "/api/admissions/reports/APPLICATION_DEMAND/jobs/export/file",
      { responseType: "blob" },
    );
    expect(URL.createObjectURL).toHaveBeenCalledWith(expect.any(Blob));
    expect(anchorClick).toHaveBeenCalledOnce();
    expect(URL.revokeObjectURL).toHaveBeenCalledWith(objectUrl);
    expect(toastAdd).toHaveBeenCalledWith(
      expect.objectContaining({ title: "Report download started" }),
    );
  });

  it("cascades academic units, clears stale programmes and sends the deepest unit and status to both jobs", async () => {
    vi.stubGlobal("useRoute", () => ({ params: { reportCode: "applicant-registers" } }));
    const Page = (await import("../../pages/operations/admissions-reports/[reportCode].vue"))
      .default;
    const view = mountReportPage(Page);
    await flushPromises();
    const field = (name: string) =>
      view.findAllComponents(FilterSelectStub).find((c) => c.attributes("aria-label") === name)!;
    const select = async (level: number, id?: string, hasChildren = false) => {
      field("Academic unit " + level).vm.$emit("selected", id ? { id, hasChildren } : undefined);
      await nextTick();
    };
    expect(field("Academic unit 1").props("params")).toEqual({ parentId: undefined });
    await select(1, "faculty", true);
    expect(field("Academic unit 2").props("params")).toEqual({ parentId: "faculty" });
    await select(2, "department", true);
    await select(3, "section");
    expect(field("Academic unit 4")).toBeUndefined();
    expect(field("Programme").props("params")).toEqual({ academicUnitId: "section" });
    field("Programme").vm.$emit("update:modelValue", "p1");
    expect(field("Application status").props("formatLabel")({ name: "Under review" })).toBe(
      "Under review",
    );
    field("Application status").vm.$emit("update:modelValue", "UNDER_REVIEW");
    await view
      .findAll("button")
      .find((b) => b.text() === "Detailed register PDF")!
      .trigger("click");
    await flushPromises();
    const query = "programmeId=p1&applicationStatus=UNDER_REVIEW&academicUnitId=section";
    for (const url of ["APPLICANT_REGISTERS/jobs?", "detailed-export/jobs?format=pdf&"])
      expect(request).toHaveBeenCalledWith("/api/admissions/reports/" + url + query, {
        method: "POST",
      });
    await select(2);
    expect(field("Academic unit 3")).toBeUndefined();
    expect(field("Programme").props("modelValue")).toBe("__ALL__");
    await select(1, "law");
    expect(field("Academic unit 2")).toBeUndefined();
    await view.get('[aria-label="Clear report filters"]').trigger("click");
    await flushPromises();
    expect(field("Academic unit 1").props("modelValue")).toBe("__ALL__");
    expect(field("Application status").props("modelValue")).toBe("__ALL__");
    expect(request).toHaveBeenCalledWith("/api/admissions/reports/APPLICANT_REGISTERS/jobs", {
      method: "POST",
    });
  });

  it("filters payments received by paid dates and 1st-choice academic unit", async () => {
    vi.stubGlobal("useRoute", () => ({ params: { reportCode: "payments-received" } }));
    const Page = (await import("../../pages/operations/admissions-reports/[reportCode].vue"))
      .default;
    const view = mountReportPage(Page);
    await flushPromises();
    const field = (name: string) =>
      view.findAllComponents(FilterSelectStub).find((c) => c.attributes("aria-label") === name);
    expect(field("Application status")).toBeUndefined();
    field("Academic unit 1")!.vm.$emit("selected", { id: "science", hasChildren: false });
    await view.get('[aria-label="Paid from"]').setValue("2026-08-10");
    await view.get('[aria-label="Paid to"]').setValue("2026-08-01");
    const apply = () => view.findAll("button").find((b) => b.text() === "Apply filters")!;
    expect(apply().attributes("disabled")).toBeDefined();
    await view.get('[aria-label="Paid to"]').setValue("2026-08-31");
    expect(view.get('[aria-label="Paid to"]').attributes("min")).toBe("2026-08-10");
    await apply().trigger("click");
    await flushPromises();
    expect(request).toHaveBeenCalledWith(
      "/api/admissions/reports/PAYMENTS_RECEIVED/jobs?paidFrom=2026-08-10&paidTo=2026-08-31&academicUnitId=science",
      { method: "POST" },
    );
    await view.get('[aria-label="Paid from"]').setValue("");
    expect((view.get('[aria-label="Paid from"]').element as HTMLInputElement).value).toBe("");
  });

  it("restores the full unit path and status when reopening a saved register", async () => {
    vi.stubGlobal("useRoute", () => ({
      params: { reportCode: "applicant-registers" },
      query: { job: linkedId },
    }));
    request.mockResolvedValueOnce({
      id: linkedId,
      state: "SUCCEEDED",
      filters: {
        applicationStatus: "DRAFT",
        academicUnit: { path: ["f", "d"], hasChildren: false },
      },
    });
    const Page = (await import("../../pages/operations/admissions-reports/[reportCode].vue"))
      .default;
    const view = mountReportPage(Page);
    await flushPromises();
    const values = view.findAllComponents(FilterSelectStub).map((c) => c.props("modelValue"));
    expect(values).toEqual(expect.arrayContaining(["f", "d", "DRAFT"]));
    expect((view.vm as any).reportQueryParameters().toString()).toBe(
      "applicationStatus=DRAFT&academicUnitId=d",
    );
  });

  it("downloads the detailed register for the selected intake with review access", async () => {
    vi.stubGlobal("useRoute", () => ({ params: { reportCode: "applicant-registers" } }));
    const ReportPage = (await import("../../pages/operations/admissions-reports/[reportCode].vue"))
      .default;
    const wrapper = mountReportPage(ReportPage);
    await flushPromises();
    wrapper.findAllComponents(FilterSelectStub)[0]!.vm.$emit("update:modelValue", "intake-1");
    await nextTick();
    await wrapper
      .findAll("button")
      .find((button) => button.text() === "Detailed register PDF")!
      .trigger("click");
    await flushPromises();
    expect(request).toHaveBeenCalledWith(
      "/api/admissions/reports/detailed-export/jobs?format=pdf&intakeId=intake-1",
      { method: "POST" },
    );
    expect(request).toHaveBeenLastCalledWith(
      "/api/admissions/reports/APPLICANT_REGISTERS/jobs/report/file",
      { responseType: "blob" },
    );
    expect(anchorClick).toHaveBeenCalledOnce();
  });

  it("keeps detailed application data restricted to reviewers", async () => {
    vi.stubGlobal("useRoute", () => ({ params: { reportCode: "applicant-registers" } }));
    vi.stubGlobal("useEmhareAuth", () => ({
      hasPermission: (code: string) => code === "ADMISSIONS_REPORT_EXPORT",
    }));
    const ReportPage = (await import("../../pages/operations/admissions-reports/[reportCode].vue"))
      .default;
    const wrapper = mountReportPage(ReportPage);
    await flushPromises();
    expect(wrapper.text()).toContain("Export PDF");
    expect(wrapper.text()).not.toContain("Detailed register PDF");
  });

  it("clears filters and reloads the report", async () => {
    const ReportPage = (await import("../../pages/operations/admissions-reports/[reportCode].vue"))
      .default;
    const wrapper = mountReportPage(ReportPage);
    await flushPromises();
    wrapper.findAllComponents(FilterSelectStub)[0]!.vm.$emit("update:modelValue", "intake-1");
    await nextTick();

    await wrapper.get('[aria-label="Clear report filters"]').trigger("click");
    await flushPromises();

    expect(request).toHaveBeenLastCalledWith(
      "/api/admissions/reports/APPLICATION_DEMAND/jobs/report/page?page=0&size=25",
    );
    const optionValues = wrapper
      .findAllComponents(FilterSelectStub)
      .flatMap((select) =>
        (select.props("items") as Array<{ value: string }>).map((item) => item.value),
      );
    expect(optionValues).not.toContain("");
  });

  it("shows an actionable error when an export fails", async () => {
    request.mockImplementation((path: string) => {
      if (path.includes("/exports?")) return Promise.reject(new Error("unavailable"));
      if (!path.includes("/page?")) return Promise.resolve({ id: "report", state: "SUCCEEDED" });
      if (path.includes("/filter-options"))
        return Promise.resolve(pipelineResponse().filterOptions);
      return Promise.resolve(operationalReportResponse());
    });
    const ReportPage = (await import("../../pages/operations/admissions-reports/[reportCode].vue"))
      .default;
    const wrapper = mountReportPage(ReportPage);
    await flushPromises();

    await wrapper
      .findAll("button")
      .find((button) => button.text() === "Export PDF")!
      .trigger("click");
    await flushPromises();

    expect(wrapper.text()).toContain("Export unavailable");
    expect(wrapper.text()).toContain("The selected report could not be exported.");
    expect(anchorClick).not.toHaveBeenCalled();
  });

  it("rechecks a saved job after a status outage without submitting another report", async () => {
    vi.useFakeTimers({ toFake: ["setTimeout", "clearTimeout"] });
    try {
      const Page = (await import("../../pages/operations/admissions-reports/[reportCode].vue"))
        .default;
      request
        .mockResolvedValueOnce({ id: "original", state: "QUEUED" })
        .mockRejectedValueOnce(Error("offline"));
      const view = mountReportPage(Page);
      await flushPromises();
      await vi.advanceTimersByTimeAsync(1100);
      expect(view.text()).toContain("FAILED");
      await view.get('[aria-label="Retry"]').trigger("click");
      await flushPromises();
      expect(view.text()).toContain("HCS · Computer Science");
      expect(request.mock.calls.filter(([, options]) => options?.method === "POST")).toHaveLength(
        1,
      );
      expect(request.mock.calls[2]?.[0]).toMatch(/jobs\/original$/);
      view.unmount();
    } finally {
      vi.useRealTimers();
    }
  });
  it("resumes a queued snapshot after navigation without resubmitting it", async () => {
    vi.useFakeTimers({ toFake: ["setTimeout", "clearTimeout"] });
    try {
      const Page = (await import("../../pages/operations/admissions-reports/[reportCode].vue"))
        .default;
      request.mockResolvedValueOnce({ id: "resume", state: "QUEUED" });
      const initial = mountReportPage(Page);
      await flushPromises();
      expect(initial.text()).toContain("QUEUED");
      initial.unmount();
      request
        .mockResolvedValueOnce({ id: "resume", state: "RUNNING" })
        .mockResolvedValueOnce({ id: "resume", state: "SUCCEEDED" });
      const resumed = mountReportPage(Page);
      await flushPromises();
      await vi.advanceTimersByTimeAsync(2100);
      await flushPromises();
      expect(resumed.text()).toContain("HCS · Computer Science");
      expect(request.mock.calls.filter(([, options]) => options?.method === "POST")).toHaveLength(
        1,
      );
      resumed.unmount();
    } finally {
      vi.useRealTimers();
    }
  });
  it("explains a failed report without presenting any partial data", async () => {
    request.mockResolvedValueOnce({
      id: "error",
      state: "FAILED",
      detail: "Please select an intake",
    });
    const Page = (await import("../../pages/operations/admissions-reports/[reportCode].vue"))
      .default;
    const view = mountReportPage(Page);
    await flushPromises();
    expect(view.text()).toContain("Please select an intake");
    expect(view.text()).not.toContain("HCS");
  });

  it("retries expired results using fresh source data and announces export limits", async () => {
    sessionStorage.setItem(
      "admissions-report:session:APPLICATION_DEMAND",
      JSON.stringify({ reportId: "expired", appliedFilters: "intakeId=old" }),
    );
    request.mockRejectedValueOnce(Error("expired"));
    const Page = (await import("../../pages/operations/admissions-reports/[reportCode].vue"))
      .default;
    const view = mountReportPage(Page);
    await flushPromises();
    expect(view.text()).toContain("expired");
    await view.get('[aria-label="Retry"]').trigger("click");
    await flushPromises();
    expect(view.text()).toContain("HCS · Computer Science");
    expect(view.text()).toContain("16 MiB");
    expect(request).toHaveBeenCalledWith(
      "/api/admissions/reports/APPLICATION_DEMAND/jobs?intakeId=old",
      { method: "POST" },
    );
    await view.get('[aria-label="Dismiss"]').trigger("click");
    expect(view.text()).not.toContain("SUCCEEDED");
    view.unmount();
  });
  const linkedId = "fd140baa-e705-4599-b6fa-a1cf02fa9193";
  const linkReport = (job: unknown = linkedId) =>
    vi.stubGlobal("useRoute", () => ({
      params: { reportCode: "application-demand" },
      query: { job, genderCode: "IGNORE" },
    }));
  it("opens the exact linked snapshot with authoritative filters and no resubmission", async () => {
    const Page = (await import("../../pages/operations/admissions-reports/[reportCode].vue"))
      .default;
    const key = "admissions-report:session:APPLICATION_DEMAND";
    const pending = JSON.stringify({ reportId: "another", exportId: "other", format: "pdf" });
    sessionStorage.setItem(key, pending);
    linkReport();
    request.mockResolvedValueOnce({
      id: linkedId,
      state: "SUCCEEDED",
      filters: { intakeId: "saved", categoryCode: "LOCAL", unexpected: "x" },
    });
    const view = mountReportPage(Page);
    await flushPromises();
    expect(request.mock.calls.map(([path]) => path)).toEqual([
      "/api/admissions/reports/APPLICATION_DEMAND/jobs/" + linkedId,
      "/api/admissions/reports/APPLICATION_DEMAND/jobs/" + linkedId + "/page?page=0&size=25",
    ]);
    expect((view.vm as any).filters).toEqual({
      intakeId: "saved",
      categoryCode: "LOCAL",
      programmeId: "__ALL__",
      applicationTypeId: "__ALL__",
      genderCode: "__ALL__",
      applicationStatus: "__ALL__",
    });
    expect(sessionStorage.getItem(key)).toBe(pending);
    expect(anchorClick).not.toHaveBeenCalled();
    await (view.vm as any).exportReport("xlsx");
    expect(request.mock.calls.filter(([, o]) => o?.method === "POST")).toEqual([
      [expect.stringContaining(linkedId + "/exports?format=xlsx"), { method: "POST" }],
    ]);
    expect(notifyTasksChanged).toHaveBeenCalled();
    view.unmount();
  });
  it("retries an unavailable linked task without guessing missing historical filters", async () => {
    const Page = (await import("../../pages/operations/admissions-reports/[reportCode].vue"))
      .default;
    linkReport();
    request
      .mockRejectedValueOnce(Error("offline"))
      .mockResolvedValueOnce({ id: linkedId, state: "SUCCEEDED", filters: null });
    const view = mountReportPage(Page);
    await flushPromises();
    await view.get('[aria-label="Retry"]').trigger("click");
    await flushPromises();
    expect(view.text()).toContain("HCS · Computer Science");
    expect(view.text()).toContain("Filters unavailable");
    expect(view.find('[aria-label="Report filters"]').exists()).toBe(false);
    expect(request.mock.calls.some(([, o]) => o?.method === "POST")).toBe(false);
    view.unmount();
  });
  it.each(["../invalid", null, [linkedId, linkedId]])(
    "rejects malformed task references %s",
    async (job) => {
      const Page = (await import("../../pages/operations/admissions-reports/[reportCode].vue"))
        .default;
      linkReport(job);
      const view = mountReportPage(Page);
      await flushPromises();
      expect(view.text()).toContain("Report unavailable");
      expect(request).not.toHaveBeenCalled();
      view.unmount();
    },
  );
  it.each([{ id: "other" }, { id: linkedId, format: "PDF" }])(
    "does not display another job or a file as a snapshot",
    async (job) => {
      const Page = (await import("../../pages/operations/admissions-reports/[reportCode].vue"))
        .default;
      linkReport();
      request.mockResolvedValueOnce({ ...job, state: "SUCCEEDED" });
      const view = mountReportPage(Page);
      await flushPromises();
      expect(view.text()).toContain("Report unavailable");
      expect(request).toHaveBeenCalledOnce();
      view.unmount();
    },
  );
  it("recovers the file when a user returns during export", async () => {
    sessionStorage.setItem(
      "admissions-report:session:APPLICATION_DEMAND",
      JSON.stringify({
        reportId: "report",
        appliedFilters: "",
        exportId: "pdf-file",
        format: "pdf",
      }),
    );
    request
      .mockResolvedValueOnce({ id: "report", state: "SUCCEEDED" })
      .mockResolvedValueOnce(operationalReportResponse())
      .mockResolvedValueOnce({ id: "pdf-file", state: "SUCCEEDED" });
    const Page = (await import("../../pages/operations/admissions-reports/[reportCode].vue"))
      .default;
    const view = mountReportPage(Page);
    await flushPromises();
    expect(anchorClick).not.toHaveBeenCalled();
    expect(request.mock.calls.some(([path]) => path.endsWith("/file"))).toBe(false);
    await view
      .findAll("button")
      .find((button) => button.text() === "Download prepared PDF")!
      .trigger("click");
    await flushPromises();
    expect(request).toHaveBeenLastCalledWith(
      "/api/admissions/reports/APPLICATION_DEMAND/jobs/pdf-file/file",
      { responseType: "blob" },
    );
    expect(anchorClick).toHaveBeenCalledOnce();
    view.unmount();
  });
  it("allows a failed download to retry the exact file without another export", async () => {
    const Page = (await import("../../pages/operations/admissions-reports/[reportCode].vue"))
      .default;
    const view = mountReportPage(Page);
    await flushPromises();
    request
      .mockResolvedValueOnce({ id: "existing", state: "SUCCEEDED" })
      .mockRejectedValueOnce(Error("offline"));
    await (view.vm as any).exportReport("pdf");
    expect(view.text()).toContain("Download unavailable");
    await (view.vm as any).downloadPrepared();
    expect(anchorClick).toHaveBeenCalledOnce();
    expect(request.mock.calls.filter(([path]) => path.endsWith("/existing/file"))).toHaveLength(2);
    expect(request.mock.calls.filter(([path]) => path.includes("/exports?"))).toHaveLength(1);
    view.unmount();
  });
  it("respects revoked permissions for saved exports", async () => {
    vi.stubGlobal("useEmhareAuth", () => ({ hasPermission: () => false }));
    sessionStorage.setItem(
      "admissions-report:session:APPLICATION_DEMAND",
      JSON.stringify({
        reportId: "report",
        exportId: "existing",
        format: "pdf",
        appliedFilters: "",
      }),
    );
    const Page = (await import("../../pages/operations/admissions-reports/[reportCode].vue"))
      .default;
    const view = mountReportPage(Page);
    await flushPromises();
    await (view.vm as any).exportReport("pdf");
    await (view.vm as any).downloadPrepared();
    expect(request).toHaveBeenCalledTimes(2);
    expect(anchorClick).not.toHaveBeenCalled();
    view.unmount();
  });
  it("refreshes Tasks when a submission finishes after leaving the page", async () => {
    const Page = (await import("../../pages/operations/admissions-reports/[reportCode].vue"))
      .default;
    request.mockResolvedValueOnce({ id: "queued", state: "QUEUED" });
    const view = mountReportPage(Page);
    view.unmount();
    await flushPromises();
    expect(notifyTasksChanged).toHaveBeenCalledOnce();
    expect(request).toHaveBeenCalledOnce();
  });
  it("does not load snapshot data when navigation interrupted the status request", async () => {
    const Page = (await import("../../pages/operations/admissions-reports/[reportCode].vue"))
      .default;
    linkReport();
    request.mockResolvedValueOnce({ id: linkedId, state: "SUCCEEDED" });
    const view = mountReportPage(Page);
    view.unmount();
    await flushPromises();
    expect(request).toHaveBeenCalledOnce();
  });
  it("reports server-side size errors and permits retrying a failed export", async () => {
    const Page = (await import("../../pages/operations/admissions-reports/[reportCode].vue"))
      .default;
    const view = mountReportPage(Page);
    await flushPromises();
    request.mockResolvedValueOnce({ id: "file", state: "FAILED", detail: "Narrow the intake" });
    await view
      .findAll("button")
      .find((b) => b.text() === "Export PDF")!
      .trigger("click");
    await flushPromises();
    expect(view.text()).toContain("Narrow the intake");
    await view.get('[aria-label="Retry"]').trigger("click");
    await flushPromises();
    expect(anchorClick).toHaveBeenCalledOnce();
    expect(
      request.mock.calls.filter(
        ([path, options]) => options?.method === "POST" && path.endsWith("/jobs"),
      ),
    ).toHaveLength(1);
    view.unmount();
  });

  it("keeps the expiry message actionable for readers without export access", async () => {
    vi.stubGlobal("useEmhareAuth", () => ({ hasPermission: () => false }));
    const Page = (await import("../../pages/operations/admissions-reports/[reportCode].vue"))
      .default;
    const view = mountReportPage(Page);
    await flushPromises();
    expect(view.text()).not.toContain("Export Excel workbook");
    expect(view.text()).not.toContain("16 MiB");
    request
      .mockResolvedValueOnce({ id: "expired", state: "SUCCEEDED" })
      .mockRejectedValueOnce(Error("expired"));
    await view
      .findAll("button")
      .find((button) => button.text() === "Refresh")!
      .trigger("click");
    await flushPromises();
    expect(view.text()).toContain("expired");
    expect(view.text()).not.toContain("HCS");
    view.unmount();
  });
  it.each([true, false])(
    "stops waiting after navigation without accepting a late response (resume %s)",
    async (resume) => {
      if (resume)
        sessionStorage.setItem(
          "admissions-report:session:APPLICATION_DEMAND",
          JSON.stringify({ reportId: "unfinished", appliedFilters: "" }),
        );
      const Page = (await import("../../pages/operations/admissions-reports/[reportCode].vue"))
        .default;
      let reject!: (error: Error) => void;
      request.mockImplementationOnce(
        () =>
          new Promise((_, fail) => {
            reject = fail;
          }),
      );
      const view = mountReportPage(Page);
      if (!resume)
        await view
          .findAll("button")
          .find((button) => button.text() === "Refresh")!
          .trigger("click");
      view.unmount();
      reject(Error("network failure"));
      await flushPromises();
      expect(request).toHaveBeenCalledTimes(1);
    },
  );
  it("does not start a stale download if the user leaves the report", async () => {
    const Page = (await import("../../pages/operations/admissions-reports/[reportCode].vue"))
      .default;
    const view = mountReportPage(Page);
    await flushPromises();
    let finish!: (blob: Blob) => void;
    request.mockResolvedValueOnce({ id: "export", state: "SUCCEEDED" }).mockImplementationOnce(
      () =>
        new Promise((resolve) => {
          finish = resolve;
        }),
    );
    await view
      .findAll("button")
      .find((button) => button.text() === "Export PDF")!
      .trigger("click");
    await flushPromises();
    view.unmount();
    finish(new Blob(["pdf"]));
    await flushPromises();
    expect(anchorClick).not.toHaveBeenCalled();
    expect(sessionStorage.getItem("admissions-report:session:APPLICATION_DEMAND")).toContain(
      "export",
    );
  });
});
