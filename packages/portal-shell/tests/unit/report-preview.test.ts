// Author: Tinashe K
import { mount, flushPromises } from "@vue/test-utils";
import { it, expect, vi, beforeEach, afterEach } from "vitest";
import Preview from "../../components/reports/EmhareReportPreview.vue";
import type { ReportSource } from "../../utils/report-downloads";
import { effectScope, ref } from "vue";
import { tableReportsKey } from "../../composables/useTableReports";
import { useReportRuns } from "../../composables/useReportRuns";

const { getDocument } = vi.hoisted(() => ({ getDocument: vi.fn() }));
vi.mock("pdfjs-dist", () => ({ getDocument, GlobalWorkerOptions: {} }));
vi.mock("pdfjs-dist/build/pdf.worker.min.mjs?url", () => ({ default: "worker.js" }));
const request = vi.fn(),
  replace = vi.fn(),
  click = vi.fn(),
  destroy = vi.fn(),
  cancel = vi.fn(),
  getPage = vi.fn();
const run = {
  id: "mine",
  code: "APPLICATION_DEMAND",
  state: "SUCCEEDED",
  filename: "demand",
  completed: 4,
  createdAt: "2027-01-01T07:23:20Z",
};
const pdf = { size: 40, type: "application/pdf", arrayBuffer: async () => new ArrayBuffer(40) };
const registration = {
  id: "mine",
  status: "COMPLETED",
  reportType: "CLASS_LIST",
  generatedDocumentId: "doc",
  scopeJson: '{"moduleId":"m1"}',
};
beforeEach(() => {
  vi.useFakeTimers({ toFake: ["setTimeout", "clearTimeout"] });
  vi.stubGlobal("useRouter", () => ({ replace }));
  vi.stubGlobal("navigateTo", vi.fn());
  vi.stubGlobal("useEmhareApi", () => ({
    request,
    errorMessage: (_: unknown, fallback: string) => fallback,
  }));
  Object.assign(URL, { createObjectURL: vi.fn(() => "blob:pdf"), revokeObjectURL: vi.fn() });
  HTMLElement.prototype.scrollTo = vi.fn();
  vi.spyOn(HTMLAnchorElement.prototype, "click").mockImplementation(click);
  getPage.mockResolvedValue({
    getViewport: () => ({ width: 800, height: 600 }),
    render: () => ({ promise: Promise.resolve(), cancel }),
  });
  getDocument.mockReturnValue({ promise: Promise.resolve({ numPages: 3, getPage }), destroy });
  request.mockImplementation(async (path: string) => (path.endsWith("mine") ? run : pdf));
});
afterEach(() => {
  vi.useRealTimers();
  vi.restoreAllMocks();
  vi.resetAllMocks();
  vi.unstubAllGlobals();
});
async function open(source: ReportSource = "reports", tables?: object) {
  const view = mount(Preview, {
    props: { source, job: "mine" },
    global: {
      provide: tables ? { [tableReportsKey as symbol]: tables } : {},
      stubs: {
        UDashboardPanel: { template: '<main><slot name="body"/></main>' },
        UDashboardNavbar: true,
        UButton: { props: ["label"], template: "<button>{{label}}</button>" },
        UModal: {
          props: ["open"],
          template: '<aside v-if="open"><slot name="body"/><slot name="footer"/></aside>',
        },
      },
    },
  });
  await flushPromises();
  await flushPromises();
  return { view, vm: view.vm as any };
}
it("polls until the PDF is drawn, reuses its bytes and never regenerates for other formats", async () => {
  request.mockResolvedValueOnce({ ...run, state: "RUNNING", completed: 2 });
  const { view, vm } = await open();
  expect(vm.step).toBe(2);
  expect(view.text()).not.toContain("Download");
  await vm.download();
  expect(click).not.toHaveBeenCalled();
  await vi.advanceTimersByTimeAsync(1500);
  await flushPromises();
  await flushPromises();
  expect(vm.ready).toBe(true);
  expect(vm.step).toBe(5);
  expect(vm.pages).toBe(3);
  expect(view.text()).toContain("View rows");
  vm.page = 2;
  await flushPromises();
  vm.zoom = 150;
  await flushPromises();
  expect(getPage).toHaveBeenLastCalledWith(2);
  expect(cancel).toHaveBeenCalled();
  for (const format of ["pdf", "csv", "xlsx"]) {
    vm.dialog = true;
    vm.format = format;
    await vm.download();
    expect(vm.dialog).toBe(false);
  }
  expect(click).toHaveBeenCalledTimes(3);
  expect(request.mock.calls.filter(([url]) => url.endsWith("/pdf"))).toHaveLength(1);
  expect(request.mock.calls.every(([, options]) => !options.method)).toBe(true);
  await vi.advanceTimersByTimeAsync(60000);
  expect(URL.revokeObjectURL).toHaveBeenCalledTimes(3);
  view.unmount();
  expect(destroy).toHaveBeenCalled();
});
it("uses the registration snapshot for every format", async () => {
  request.mockResolvedValueOnce(registration);
  const { view, vm } = await open("registration");
  expect(vm.ready).toBe(true);
  expect(vm.home).toBe("/operations/registration-reports");
  vm.format = "xlsx";
  await vm.download();
  expect(request).toHaveBeenLastCalledWith(
    "/api/documents/doc/registration-report/xlsx",
    expect.anything(),
  );
  view.unmount();
});
it.each(["reports", "registration"] as const)(
  "retries a failed %s run only on explicit action",
  async (source) => {
    request
      .mockResolvedValueOnce(
        source === "reports"
          ? { ...run, state: "FAILED", detail: "Retry later" }
          : { ...registration, status: "FAILED" },
      )
      .mockResolvedValueOnce({ id: "new" });
    const { view, vm } = await open(source);
    expect(vm.failure).toBeTruthy();
    expect(request).toHaveBeenCalledTimes(1);
    await vm.retry();
    expect(replace).toHaveBeenCalledWith({
      path: "/operations/report-preview",
      query: { source, job: "new" },
    });
    if (source === "registration")
      expect(request.mock.calls[1]?.[1].body).toMatchObject({
        moduleId: "m1",
        reportType: "CLASS_LIST",
        outputFormat: "PDF",
      });
    else expect(request.mock.calls[1]?.[0]).toMatch(/mine\/retry$/);
    view.unmount();
  },
);
it.each(["wrong owner", "network", "empty", "html", "paint"])(
  "blocks download on %s and reopens the same job",
  async (kind) => {
    if (kind === "network") request.mockRejectedValueOnce(Error("offline"));
    if (kind === "wrong owner") request.mockResolvedValueOnce({ ...run, id: "other" });
    if (kind === "empty" || kind === "html")
      request
        .mockResolvedValueOnce(run)
        .mockResolvedValueOnce(kind === "empty" ? { size: 0 } : { size: 100, type: "text/html" });
    if (kind === "paint") getPage.mockRejectedValueOnce(Error("broken"));
    const { view, vm } = await open("overview");
    expect(vm.failure).toBeTruthy();
    expect(vm.ready).toBe(false);
    await vm.retry();
    expect(vm.ready).toBe(true);
    expect(replace).not.toHaveBeenCalled();
    expect(request.mock.calls.every(([, options]) => !options.method)).toBe(true);
    request.mockRejectedValueOnce(Error("offline"));
    vm.format = "csv";
    await vm.download();
    expect(vm.downloadError).toBeTruthy();
    expect(click).not.toHaveBeenCalled();
    view.unmount();
  },
);
it("stops polling on exit", async () => {
  request.mockResolvedValueOnce({ ...registration, status: "GENERATING" });
  const { view, vm } = await open("registration");
  expect(vm.step).toBe(2);
  view.unmount();
  await vi.advanceTimersByTimeAsync(2000);
  expect(request).toHaveBeenCalledTimes(1);
});
it("catches submission failures and releases the Generate button", async () => {
  const scope = effectScope();
  const state = scope.run(() => useReportRuns())!;
  request.mockRejectedValueOnce(Error("offline"));
  await state.generate("overview", "finance");
  expect(state.startError.value).toContain("Check Tasks");
  expect(state.starting.value).toBe(false);
  expect(navigateTo).not.toHaveBeenCalled();
  scope.stop();
});

it("shows only relevant recent runs and replaces stale responses", async () => {
  const Recent = (await import("../../components/reports/EmhareRecentReports.vue")).default;
  const initial = Promise.withResolvers<unknown>();
  request.mockReturnValueOnce(initial.promise);
  const view = mount(Recent, {
    props: { source: "reports", codes: ["other"] },
    global: {
      stubs: {
        UIcon: true,
        UBadge: { template: "<span><slot/></span>" },
        UButton: { props: ["label"], template: "<button>{{label}}</button>" },
      },
    },
  });
  const jobs = ["QUEUED", "FAILED", "RUNNING", "SUCCEEDED"].map((state, index) => ({
    ...run,
    title: "Report " + index,
    id: String(index),
    state,
    total: 4,
    completed: index === 3 ? 4 : 0,
  }));
  request.mockResolvedValueOnce({
    items: [...jobs, { ...jobs[0], code: "other", title: "Hidden" }],
  });
  await view.setProps({ codes: [run.code] });
  await flushPromises();
  initial.resolve({ items: [] });
  await flushPromises();
  expect(view.findAll("li")).toHaveLength(4);
  expect(view.text()).not.toContain("Hidden");
  for (const label of [
    "Generating",
    "Queued",
    "Failed",
    "Ready",
    "View progress",
    "Review failure",
    "Preview",
  ])
    expect(view.text()).toContain(label);
  expect(view.findAll("progress")).toHaveLength(2);
  request.mockRejectedValueOnce(Error("unavailable"));
  await vi.advanceTimersByTimeAsync(4000);
  await flushPromises();
  expect(view.text()).toContain("Report history unavailable");
  request.mockResolvedValueOnce({ items: [] });
  await view.get("button").trigger("click");
  await flushPromises();
  expect(view.text()).toContain("No recent reports");
  view.unmount();
});
it("navigates, zooms and cancels file selection in the preview toolbar", async () => {
  const { view, vm } = await open();
  for (const name of ["Next page", "Zoom in", "Previous page", "Zoom out"])
    await view.get('[aria-label="' + name + '"]').trigger("click");
  expect(vm.page).toBe(1);
  expect(vm.zoom).toBe(100);
  await view
    .findAll("button")
    .find((b) => b.text() === "Download")!
    .trigger("click");
  expect(view.findAll("input")).toHaveLength(3);
  await view.get('input[value="csv"]').setValue(true);
  expect(vm.format).toBe("csv");
  await view
    .findAll("button")
    .find((b) => b.text() === "Cancel")!
    .trigger("click");
  expect(vm.dialog).toBe(false);
  view.unmount();
});
it("handles an incomplete registration and retry failure", async () => {
  request.mockResolvedValueOnce({ ...registration, generatedDocumentId: null });
  const { view, vm } = await open("registration");
  expect(vm.failure).toBeTruthy();
  expect(vm.ready).toBe(false);
  request.mockResolvedValueOnce({
    ...registration,
    status: "FAILED",
    failureReason: "Not generated",
  });
  await vm.retry();
  expect(vm.failure).toBe("Not generated");
  request.mockRejectedValueOnce(Error("offline"));
  await vm.retry();
  expect(vm.failure).toContain("Check Tasks");
  view.unmount();
});
it("aborts a loading document and a delayed file on exit", async () => {
  const wait = Promise.withResolvers<unknown>();
  request.mockReturnValueOnce(wait.promise);
  const first = await open();
  first.view.unmount();
  wait.resolve(run);
  await flushPromises();
  expect(getDocument).not.toHaveBeenCalled();
  const second = await open();
  second.vm.format = "csv";
  const data = Promise.withResolvers<unknown>();
  request.mockReturnValueOnce(data.promise);
  const pending = second.vm.download();
  second.view.unmount();
  data.resolve(pdf);
  await pending;
  expect(click).not.toHaveBeenCalled();
});

it("returns to the source register, with the requester draft when available", async () => {
  for (const saved of [true, false]) {
    const draft = {
      code: "table-payments",
      home: "/operations/finance-collections?queue=PENDING",
      filters: { queue: "PENDING" },
    };
    const tables = {
      drafts: new Map(saved ? [["mine", draft]] : []),
      returning: ref(),
      catalogue: ref({ "table-payments": { home: "/operations/finance-collections" } }),
    };
    request.mockResolvedValueOnce({ ...run, code: draft.code });
    const { vm, view } = await open("overview", tables);
    expect(vm.home).toBe(saved ? draft.home : "/operations/finance-collections");
    await view
      .findAll("button")
      .find((b) => b.text() === "Edit filters")!
      .trigger("click");
    expect(tables.returning.value).toEqual(saved ? draft : undefined);
    view.unmount();
  }
});
