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
  for (const [name, value] of Object.entries({ computed, onMounted, reactive, ref }))
    vi.stubGlobal(name, value);
  vi.stubGlobal("useRoute", () => ({ query: {} }));
  vi.stubGlobal("defineOptions", vi.fn());
  vi.stubGlobal("definePageMeta", vi.fn());
  vi.stubGlobal("useEmhareApi", () => ({ request, errorMessage: (error: Error) => error.message }));
  vi.stubGlobal("useEmhareConfirm", () => ({ showError }));
  vi.stubGlobal("useToast", () => ({ add: notify }));
  request.mockImplementation(async (url: string, options?: { method?: string }) => {
    if (options?.method === "POST") return {};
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
  it("tracks the submitted registration export by id through rendering and completion", async () => {
    vi.useFakeTimers({ toFake: ["setTimeout", "clearTimeout"] });
    try {
      const view = await render();
      const vm = view.vm as any;
      const task = {
        id: "reg-one",
        status: "REQUESTED",
        reportType: "ENROLMENT",
        outputFormat: "XLSX",
      };
      request
        .mockResolvedValueOnce(task)
        .mockResolvedValueOnce(emptyRequests)
        .mockResolvedValueOnce({ ...task, status: "GENERATING" })
        .mockResolvedValueOnce({ ...task, status: "COMPLETED", generatedDocumentId: "ready" });
      await vm.exportReport();
      await flushPromises();
      expect(view.get("progress").attributes("value")).toBe("1");
      await vi.advanceTimersByTimeAsync(1500);
      expect(request).toHaveBeenCalledWith(
        "/api/student-records/registration-reports/jobs/reg-one",
      );
      expect(view.get("progress").attributes("value")).toBe("2");
      await vi.advanceTimersByTimeAsync(1500);
      await flushPromises();
      expect(view.get("progress").attributes("value")).toBe("4");
      expect(view.text()).toContain("Download Excel");
      view.unmount();
    } finally {
      vi.useRealTimers();
    }
  });

  it("restores a scoped export from Tasks, tracks failure and retries interrupted polling without a second POST", async () => {
    vi.useFakeTimers({ toFake: ["setTimeout", "clearTimeout"] });
    try {
      vi.stubGlobal("useRoute", () => ({ query: { job: "mine" } }));
      const task = {
        id: "mine",
        status: "GENERATING",
        scopeJson: JSON.stringify({ moduleId: "M1" }),
        reportType: "CLASS_LIST",
        outputFormat: "CSV",
      };
      const original = request.getMockImplementation()!;
      request.mockImplementation((path: string, options) =>
        path.endsWith("/jobs/mine") ? Promise.resolve(task) : original(path, options),
      );
      const view = await render();
      const vm = view.vm as any;
      expect(vm.filters.moduleId).toBe("M1");
      expect(vm.filters.programmeId).toBe("__ALL__");
      expect(vm.format).toBe("csv");
      expect(vm.phase).toBe("running");
      request.mockRejectedValueOnce(new Error("offline"));
      await vi.advanceTimersByTimeAsync(1500);
      expect(vm.phase).toBe("failed");
      await vm.exportReport();
      request.mockResolvedValueOnce({ ...task, status: "FAILED", failureReason: "No data" });
      await vm.refreshWorkspace();
      expect(vm.currentRequest.failureReason).toBe("No data");
      expect(request.mock.calls.some(([, options]) => options?.method === "POST")).toBe(false);
      await vm.applyFilters();
      vm.format = "pdf";
      expect(vm.filters.outputFormat).toBe("PDF");
      expect(vm.phase).toBe("ready");
      view.unmount();
    } finally {
      vi.useRealTimers();
    }
  });

  it("prevents delayed polling from overwriting a completed export and distinguishes failed previews", async () => {
    const view = await render();
    const vm = view.vm as any;
    const task = { id: "mine", status: "GENERATING" };
    vm.track(task);
    const late = Promise.withResolvers<unknown>();
    request
      .mockReturnValueOnce(late.promise)
      .mockResolvedValueOnce({ ...task, status: "COMPLETED", generatedDocumentId: "ready" });
    const delayed = vm.checkStatus("mine");
    await vm.refreshWorkspace();
    late.resolve(task);
    await delayed;
    expect(vm.phase).toBe("complete");
    request.mockRejectedValueOnce(new Error("Report unavailable"));
    await vm.loadReport();
    expect(vm.phase).toBe("failed");
    view.unmount();
  });

  it("does not replace a newer preview with a late response or late failure", async () => {
    const view = await render();
    const vm = view.vm as any;
    const first = Promise.withResolvers<unknown>();
    const second = Promise.withResolvers<unknown>();
    request.mockReturnValueOnce(first.promise).mockReturnValueOnce(second.promise);
    const stale = vm.loadReport();
    const failed = vm.loadReport();
    await vm.loadReport();
    first.resolve({ columns: [], rows: [], totalElements: 50 });
    second.reject(new Error("old error"));
    await Promise.all([stale, failed]);
    expect(vm.report.totalElements).toBe(1);
    expect(vm.phase).toBe("ready");
    view.unmount();
  });

  it("ignores status responses after navigation and handles download phases", async () => {
    const view = await render();
    const vm = view.vm as any;
    vm.downloadingId = "file";
    expect(vm.phase).toBe("downloading");
    vm.downloadingId = null;
    vm.track({ id: "mine", status: "REQUESTED" });
    request.mockResolvedValueOnce({ id: "other", status: "COMPLETED" });
    await vm.checkStatus("other");
    expect(vm.currentRequest.id).toBe("mine");
    request.mockRejectedValueOnce(Error("away"));
    const pending = vm.checkStatus("mine");
    view.unmount();
    await pending;
    expect(vm.loadError).toBe("");
  });

  it("applies search and sort across the entire request queue", async () => {
    const wrapper = await render();
    const vm = wrapper.vm as unknown as Record<string, any>;
    await vm.applyExportQuery("search=Ada&sort=status&direction=asc");
    expect(request).toHaveBeenCalledWith(
      "/api/student-records/registration-reports/requests?page=0&size=25&search=Ada&sort=status&direction=asc",
    );

    vm.requestPage = 2;
    await vm.applyExportQuery("");
    expect(request).toHaveBeenLastCalledWith(
      "/api/student-records/registration-reports/requests?page=0&size=25",
    );
    wrapper.unmount();
  });
  it("renders scoped report rows and generated export lifecycle states", async () => {
    request.mockImplementation(async (url: string) => {
      if (/^\/api\/academic\/(registers|lookups)\//.test(url))
        return lookupPage(url, {
          academicPeriods: [{ id: "period-1", code: "2027-S1", name: "Semester 1" }],
          programmes: [{ id: "programme-1", code: "BCS", name: "Computer Science" }],
          academicUnits: [{ id: "unit-1", code: "COMP", name: "Computer Engineering" }],
          modules: [{ id: "module-1", code: "CSC101", name: "Programming" }],
        });
      if (url.includes("/register"))
        return {
          columns: ["Student number", "Student name"],
          rows: [
            { "Student number": "R270001A", "Student name": "Ada Lovelace" },
            { "Student number": "R270002B", "Student name": "" },
          ],
          totalElements: 26,
          page: 0,
          size: 25,
        };
      if (url.includes("/requests"))
        return {
          ...emptyRequests,
          first: false,
          last: false,
          totalElements: 3,
          totalPages: 2,
          content: [
            {
              id: "completed",
              reportType: "CLASS_LIST",
              outputFormat: "PDF",
              requestedAt: "2027-02-10T08:30:00Z",
              status: "COMPLETED",
              generatedDocumentId: "document-1",
              failureReason: null,
            },
            {
              id: "failed",
              reportType: "ENROLMENT",
              outputFormat: "CSV",
              requestedAt: "2027-02-10T08:30:00Z",
              status: "FAILED",
              generatedDocumentId: null,
              failureReason: "Rendering failed.",
            },
            {
              id: "requested",
              reportType: "OVERRIDE_USAGE",
              outputFormat: "XLSX",
              requestedAt: "2027-02-10T08:30:00Z",
              status: "REQUESTED",
              generatedDocumentId: null,
              failureReason: null,
            },
          ],
        };
      if (url.includes("/registration-report-download"))
        return { downloadUrl: "https://documents.example/report", documentNumber: "REG-001.pdf" };
      throw new Error(`Unexpected URL: ${url}`);
    });
    const click = vi.spyOn(HTMLAnchorElement.prototype, "click").mockImplementation(() => {});

    const wrapper = await render();

    await wrapper.get("select").setValue("CLASS_LIST");
    await wrapper.get('[aria-label="Academic period"]').setValue("period-1");
    await wrapper.get('[aria-label="Programme"]').setValue("programme-1");
    await wrapper.get('[aria-label="Academic unit"]').setValue("unit-1");
    await wrapper.get('[aria-label="Module"]').setValue("module-1");
    expect(wrapper.vm).toMatchObject({
      filters: {
        academicPeriodId: "period-1",
        programmeId: "programme-1",
        academicUnitId: "unit-1",
        moduleId: "module-1",
      },
    });
    expect(wrapper.text()).toContain("Ada Lovelace");
    expect(wrapper.text()).toContain("—");
    expect(wrapper.text()).toContain("Rendering failed.");
    expect(wrapper.text()).toContain("Page 1 of 2");
    expect(wrapper.findAll("button").map((button) => button.text())).toContain("Download");

    await wrapper
      .findAll("button")
      .find((button) => button.text() === "Download")
      ?.trigger("click");
    await flushPromises();
    expect(click).toHaveBeenCalled();
  });

  it("surfaces initial workspace and focused report failures", async () => {
    request.mockImplementation(async (url: string) => {
      if (url.includes("/requests")) throw new Error("Reports unavailable.");
      return { items: [], rows: [], columns: [], totalElements: 0 };
    });
    let wrapper = await render();
    let vm = wrapper.vm as unknown as Record<string, any>;
    expect(vm.loadError).toBe("Reports unavailable.");
    wrapper.unmount();

    request.mockImplementation(async (url: string) => {
      if (/^\/api\/academic\/(registers|lookups)\//.test(url))
        return lookupPage(url, { academicPeriods: [] });
      if (url.includes("/register")) throw new Error("Report query failed.");
      if (url.includes("/requests")) return emptyRequests;
      throw new Error(`Unexpected URL: ${url}`);
    });
    wrapper = await render();
    vm = wrapper.vm as unknown as Record<string, any>;
    expect(vm.loadError).toBe("Report query failed.");
    expect(vm.loading).toBe(false);
  });

  it("loads a paginated service-owned operational register", async () => {
    await render();
    expect(request).toHaveBeenCalledWith(
      expect.stringContaining(
        "/api/student-records/registration-reports/register?reportType=REGISTRATION_PROGRESS",
      ),
    );
  });

  it.each(["COMPLETED", "FAILED"])(
    "refreshes Tasks when a registered export becomes %s",
    async (status) => {
      const wrapper = await render();
      const vm = wrapper.vm as any;
      request.mockResolvedValueOnce({ id: "mine", status: "REQUESTED" }).mockResolvedValueOnce({
        ...emptyRequests,
        content: [{ id: "mine", reportType: "ENROLMENT", status: "GENERATING" }],
      });
      await vm.exportReport();
      expect(notifyTasksChanged).toHaveBeenCalledOnce();
      request.mockResolvedValueOnce({
        ...emptyRequests,
        content: [{ id: "mine", reportType: "ENROLMENT", status }],
      });
      await vm.loadRequests();
      expect(notifyTasksChanged).toHaveBeenCalledTimes(2);
      wrapper.unmount();
    },
  );
  it("keeps a queued report successful when its queue cannot refresh", async () => {
    const wrapper = await render();
    request.mockResolvedValueOnce({ id: "mine" }).mockRejectedValueOnce(new Error("offline"));
    await (wrapper.vm as any).exportReport();
    expect(notifyTasksChanged).toHaveBeenCalledOnce();
    expect(showError).not.toHaveBeenCalled();
    expect((wrapper.vm as any).loadError).toContain("offline");
  });
  it("notifies Tasks after navigation without refreshing the old page", async () => {
    const wrapper = await render();
    request.mockClear();
    const queued = (wrapper.vm as any).exportReport();
    wrapper.unmount();
    await queued;
    expect(notifyTasksChanged).toHaveBeenCalledOnce();
    expect(request).toHaveBeenCalledOnce();
  });
  it("suppresses a late queue error on a different page", async () => {
    const wrapper = await render();
    request.mockRejectedValueOnce(new Error("offline"));
    const queued = (wrapper.vm as any).exportReport();
    wrapper.unmount();
    await queued;
    expect(notifyTasksChanged).not.toHaveBeenCalled();
    expect(showError).not.toHaveBeenCalled();
  });
  it("queues an immutable XLSX snapshot with the selected scope", async () => {
    const wrapper = await render();
    const vm = wrapper.vm as unknown as Record<string, any>;
    Object.assign(vm.filters, {
      reportType: "CLASS_LIST",
      outputFormat: "XLSX",
      academicPeriodId: "period-1",
      moduleId: "module-1",
    });
    await vm.exportReport();
    expect(request).toHaveBeenCalledWith("/api/student-records/registration-reports/requests", {
      method: "POST",
      body: expect.objectContaining({
        reportType: "CLASS_LIST",
        outputFormat: "XLSX",
        academicPeriodId: "period-1",
        moduleId: "module-1",
      }),
    });
    expect(notify).toHaveBeenCalledWith(expect.objectContaining({ title: "Report queued" }));
    expect(vm.requestPage).toBe(0);
    expect(vm.exporting).toBe(false);
  });

  it("removes Module scope from non-class-list exports and reports queue failures", async () => {
    const wrapper = await render();
    const vm = wrapper.vm as unknown as Record<string, any>;
    Object.assign(vm.filters, {
      reportType: "ENROLMENT",
      outputFormat: "CSV",
      academicPeriodId: "",
      programmeId: "",
      academicUnitId: "",
      moduleId: "module-1",
    });

    await vm.exportReport();
    expect(request).toHaveBeenCalledWith("/api/student-records/registration-reports/requests", {
      method: "POST",
      body: {
        reportType: "ENROLMENT",
        outputFormat: "CSV",
        academicPeriodId: null,
        programmeId: null,
        academicUnitId: null,
        moduleId: null,
      },
    });

    request.mockRejectedValueOnce(new Error("Export too large."));
    await vm.exportReport();
    expect(showError).toHaveBeenCalledWith("Report could not be queued", "Export too large.");
    expect(vm.exporting).toBe(false);
  });

  it("downloads only completed generated documents and clears transient state", async () => {
    const wrapper = await render();
    const vm = wrapper.vm as unknown as Record<string, any>;
    request.mockClear();
    await vm.download({ id: "pending", status: "REQUESTED", generatedDocumentId: null });
    expect(request).not.toHaveBeenCalled();

    const click = vi.spyOn(HTMLAnchorElement.prototype, "click").mockImplementation(() => {});
    request.mockResolvedValueOnce({
      downloadUrl: "https://documents.example/report",
      documentNumber: "REG-001.pdf",
    });
    await vm.download({ id: "completed", status: "COMPLETED", generatedDocumentId: "doc-1" });
    expect(request).toHaveBeenCalledWith(
      "/api/documents/doc-1/registration-report-download?disposition=attachment",
    );
    expect(click).toHaveBeenCalled();
    expect(vm.downloadingId).toBeNull();

    request.mockRejectedValueOnce(new Error("Document unavailable."));
    await vm.download({ id: "completed", status: "COMPLETED", generatedDocumentId: "doc-1" });
    expect(showError).toHaveBeenCalledWith(
      "Report could not be downloaded",
      "Document unavailable.",
    );
    expect(vm.downloadingId).toBeNull();
  });

  it("applies filters, paginates both lists, and refreshes them together", async () => {
    const wrapper = await render();
    const vm = wrapper.vm as unknown as Record<string, any>;
    expect(wrapper.find("[data-emhare-pagination] nav").exists()).toBe(false);
    request.mockResolvedValueOnce({
      columns: ["Registration number"],
      rows: [{ "Registration number": "R260001A" }],
      totalElements: 26,
      page: 0,
      size: 25,
    });
    await vm.applyFilters();
    await flushPromises();
    expect(wrapper.get("[data-emhare-pagination]").text()).toContain("Page 1 of 2");
    request.mockResolvedValueOnce({ ...vm.report, page: 1 });

    await wrapper.get("[data-emhare-pagination] nav button:last-child").trigger("click");
    await vm.changeRequestPage(2);
    expect(wrapper.get("[data-emhare-pagination]").text()).toContain("Page 2 of 2");
    expect(vm.requestPage).toBe(2);

    request.mockClear();
    await vm.refreshWorkspace();
    expect(request).toHaveBeenCalledTimes(2);
  });

  it("offers selectable unfiltered scopes without sending their UI values to the report API", async () => {
    const wrapper = await render();
    const vm = wrapper.vm as unknown as Record<string, any>;
    vm.filters.reportType = "CLASS_LIST";
    await flushPromises();
    for (const field of ["academicPeriodId", "programmeId", "academicUnitId", "moduleId"]) {
      expect(vm.filters[field]).toBe("__ALL__");
    }
    expect(wrapper.text()).toContain("All Modules");
    expect(Object.fromEntries(new URLSearchParams(vm.query(0, 50)))).toEqual({
      reportType: "CLASS_LIST",
      page: "0",
      size: "50",
    });
    await vm.exportReport();
    expect(request).toHaveBeenCalledWith("/api/student-records/registration-reports/requests", {
      method: "POST",
      body: {
        reportType: "CLASS_LIST",
        outputFormat: "PDF",
        academicPeriodId: null,
        programmeId: null,
        academicUnitId: null,
        moduleId: null,
      },
    });
  });

  it("builds bounded report queries for every optional scope", async () => {
    const wrapper = await render();
    const vm = wrapper.vm as unknown as Record<string, any>;
    Object.assign(vm.filters, {
      reportType: "CLASS_LIST",
      academicPeriodId: "period-1",
      programmeId: "programme-1",
      academicUnitId: "unit-1",
      moduleId: "module-1",
    });
    const scoped = new URLSearchParams(vm.query(2, 50));
    expect(Object.fromEntries(scoped)).toEqual({
      reportType: "CLASS_LIST",
      page: "2",
      size: "50",
      academicPeriodId: "period-1",
      programmeId: "programme-1",
      academicUnitId: "unit-1",
      moduleId: "module-1",
    });

    vm.filters.reportType = "ENROLMENT";
    expect(new URLSearchParams(vm.query(0, 10)).has("moduleId")).toBe(false);
  });

  it("maps selectors, empty states, totals, and report status tones", async () => {
    const wrapper = await render();
    const vm = wrapper.vm as unknown as Record<string, any>;
    vm.report.totalElements = 101;
    expect(wrapper.text()).toContain("All academic periods");
    await flushPromises();
    expect(wrapper.get("[data-emhare-pagination]").text()).toContain("Page 1 of 5");
    vm.report.totalElements = 0;
    await flushPromises();
    expect(wrapper.find("[data-emhare-pagination]").exists()).toBe(false);
    expect(vm.statusTone("COMPLETED")).toBe("success");
    expect(vm.statusTone("FAILED")).toBe("error");
    expect(vm.statusTone("REQUESTED")).toBe("info");
    expect(vm.emptyReport()).toEqual({
      columns: [],
      rows: [],
      totalElements: 0,
      page: 0,
      size: 25,
    });
    expect(vm.emptyPage().content).toEqual([]);
  });

  it("wires report and export pagination buttons to their actions", async () => {
    const wrapper = await render();
    const vm = wrapper.vm as unknown as Record<string, any>;
    vm.report.totalElements = 100;
    vm.requests = { ...emptyRequests, first: false, last: false };
    await flushPromises();

    for (const button of wrapper
      .findAll("button")
      .filter((candidate) =>
        ["Refresh", "Apply filters", "Refresh status", "Previous", "Next"].includes(
          candidate.text(),
        ),
      )) {
      await button.trigger("click");
    }
    await flushPromises();
    expect(request).toHaveBeenCalled();
  });
});
