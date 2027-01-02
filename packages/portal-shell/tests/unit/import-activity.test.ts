// Author: Tinashe K
import { flushPromises, mount } from "@vue/test-utils";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { backgroundTask } from "../../utils/background-tasks";
import { notifyTasksChanged } from "../../utils/task-events";
import Activity from "../../components/shell/EmhareTaskActivity.vue";
import { importJobDestination, type ImportJob } from "../../utils/import-jobs";

const job: ImportJob = {
  id: "job1",
  dataset: "programmes",
  label: "Programmes",
  filename: "degrees.csv",
  rootOnly: false,
  skipExistingCodes: false,
  mode: "PREVIEW",
  state: "RUNNING",
  total: 40,
  completed: 12,
  createdAt: "2026-12-01T10:10:00Z",
  updatedAt: "2026-12-01T10:11:00Z",
  rowCount: 40,
  errorCount: 0,
  skippedCount: 0,
  sampleCount: 0,
  canSkip: false,
};
const result = (items: ImportJob[] = [], activeCount = 0, totalElements = items.length) => ({
  items,
  totalElements,
  activeCount,
});
const request = vi.fn();
const add = vi.fn();
function render(permissions = ["ACADEMIC_SETUP_PROGRAMME_CREATE"]) {
  vi.stubGlobal("useEmhareAuth", () => ({
    hasPermission: (key: string) => permissions.includes(key),
  }));
  return mount(Activity, {
    global: {
      stubs: {
        UIcon: true,
        USlideover: {
          props: ["open"],
          template:
            '<aside><div @click="$emit(\'update:open\',!open)"><slot /></div><section v-if="open"><slot name="body"/><slot name="footer"/></section></aside>',
        },
        UButton: { props: ["label"], template: "<button>{{label}}<slot/></button>" },
        UInput: {
          props: ["modelValue"],
          template:
            '<input :value="modelValue" @input="$emit(\'update:modelValue\',$event.target.value)"/>',
        },
        NuxtLink: {
          props: ["to"],
          template: '<a :href="to.query?.job ?? to.path ?? to"><slot/></a>',
        },
      },
    },
  });
}
let view: ReturnType<typeof render>;
const open = async () => {
  await view.get("button[title]").trigger("click");
  await flushPromises();
};

describe("Staff background tasks", () => {
  beforeEach(() => {
    vi.useFakeTimers({ toFake: ["clearTimeout", "setTimeout"] });
    request.mockReset().mockResolvedValue(result());
    add.mockClear();
    vi.stubGlobal("useEmhareApi", () => ({ request }));
    vi.stubGlobal("useToast", () => ({ add }));
  });
  afterEach(() => {
    view?.unmount();
    vi.restoreAllMocks();
    vi.unstubAllGlobals();
    vi.useRealTimers();
  });
  it("lists decisions without job permissions and searches and pages each queue", async () => {
    const role = {
      id: "1",
      title: "Remove role",
      reference: "Applicant · Tariro",
      destination: "/operations/authorization?tab=approvals&approvalId=1",
      requestedAt: job.createdAt,
    };
    request.mockImplementation((path: string) => {
      const matches = !path.includes("search=other");
      return {
        items: matches
          ? [{ ...role, title: path.includes("page=1") ? "Publish role" : role.title }]
          : [],
        totalElements: matches ? 6 : 0,
        pendingCount: 6,
      };
    });
    view = render(["CORE_AUTHORIZATION_APPROVE"]);
    await flushPromises();
    expect(request.mock.calls.map(([url]) => url)).toEqual([
      "/api/core/approval-tasks?page=0&size=5",
    ]);
    await view.get("button").trigger("click");
    await flushPromises();
    expect(view.get("a").attributes("href")).toBe(role.destination);
    expect(view.text()).toContain("Applicant · Tariro");
    await view.get('[aria-label="Next Core and Identity approvals"]').trigger("click");
    await flushPromises();
    expect(view.text()).toContain("Publish role");
    await view.get('[aria-label="Previous Core and Identity approvals"]').trigger("click");
    await flushPromises();
    await view.get("input").setValue("other");
    await vi.advanceTimersByTimeAsync(350);
    expect(view.text()).toContain("No matching approvals");
    expect(view.get("button").text()).toContain("6");
    await view.get("input").setValue("");
    await vi.advanceTimersByTimeAsync(350);
    await view.get("a").trigger("click");
    expect(view.find("section").exists()).toBe(false);
  });
  it("keeps jobs available while a checker queue is offline and refreshes after decisions", async () => {
    const role = {
      id: "1",
      title: "Remove role",
      reference: "Applicant",
      destination: "/operations/authorization",
      requestedAt: job.createdAt,
    };
    let pending = true;
    request.mockImplementation((path: string) => {
      if (path.includes("/finance/approval-tasks")) throw Error("Unavailable");
      if (path.includes("/core/approval-tasks"))
        return {
          items: pending ? [role] : [],
          pendingCount: Number(pending),
          totalElements: Number(pending),
        };
      return result([job], 1);
    });
    view = render([
      "CORE_AUTHORIZATION_APPROVE",
      "FINANCE_BILLING_EVENT_APPROVE",
      "ACADEMIC_SETUP_PROGRAMME_CREATE",
    ]);
    await flushPromises();
    expect(view.get("button").text()).toContain("2");
    await view.get("button").trigger("click");
    await flushPromises();
    expect(view.text()).toContain("Remove role");
    expect(view.text()).toContain("Finance");
    await view.get('[aria-label="Background tasks"]').trigger("click");
    expect(view.text()).toContain(job.filename);
    await view.get('[aria-label="Approvals"]').trigger("click");
    pending = false;
    window.dispatchEvent(new CustomEvent("emhare:approvals-changed", { detail: "core" }));
    await vi.advanceTimersByTimeAsync(350);
    expect(view.text()).not.toContain("Remove role");
    await view.get('[aria-label="Refresh approvals"]').trigger("click");
    await flushPromises();
    expect(view.get("button").text()).toContain("1");
  });
  it("clears invalid and revoked responses, ignores stale results and resumes on visibility", async () => {
    const role = {
      id: "1",
      title: "Assign role",
      reference: "Officer",
      destination: "/operations/authorization",
      requestedAt: job.createdAt,
    };
    const page = { items: [role], pendingCount: 6, totalElements: 6 };
    let finish!: (response: unknown) => void;
    request
      .mockImplementationOnce(
        () =>
          new Promise((resolve) => {
            finish = resolve;
          }),
      )
      .mockResolvedValue(page);
    view = render(["CORE_AUTHORIZATION_APPROVE"]);
    await view.get("button").trigger("click");
    finish({ ...page, items: [{ ...role, title: "Stale" }] });
    await flushPromises();
    expect(view.text()).toContain(role.title);
    expect(view.text()).not.toContain("Stale");
    request.mockResolvedValueOnce({ items: [], totalElements: 2, pendingCount: 2 });
    await view.get('[aria-label="Next Core and Identity approvals"]').trigger("click");
    await flushPromises();
    expect(request.mock.calls.at(-1)?.[0]).toContain("page=0");
    for (const data of [
      null,
      { items: [] },
      { items: [], pendingCount: 3 },
      { ...page, items: [{ ...role, destination: "https://example.test/" }] },
    ]) {
      request.mockResolvedValueOnce(data);
      await view.get('[aria-label="Refresh approvals"]').trigger("click");
      await flushPromises();
      expect(view.text()).toContain("Could not refresh Core and Identity.");
      expect(view.find("a").exists()).toBe(false);
    }
    await vi.advanceTimersByTimeAsync(60000);
    expect(view.text()).toContain("Assign role");
    const hidden = vi.spyOn(document, "hidden", "get").mockReturnValue(true);
    request.mockClear();
    document.dispatchEvent(new Event("visibilitychange"));
    window.dispatchEvent(new CustomEvent("emhare:approvals-changed", { detail: "core" }));
    expect(request).not.toHaveBeenCalled();
    hidden.mockReturnValue(false);
    request.mockRejectedValueOnce({ status: 403 });
    document.dispatchEvent(new Event("visibilitychange"));
    await flushPromises();
    expect(view.find("a").exists()).toBe(false);
    window.dispatchEvent(new CustomEvent("emhare:approvals-changed", { detail: "finance" }));
    expect(request).toHaveBeenCalledOnce();
    request.mockResolvedValue({ items: [], totalElements: 0, pendingCount: 0 });
    document.dispatchEvent(new Event("visibilitychange"));
    await flushPromises();
    expect(view.text()).toContain("No pending approvals");
  });
  it("opens the completed run from its notification", async () => {
    vi.stubGlobal("navigateTo", vi.fn());
    const run = {
      id: "run",
      code: "balances",
      title: "Student balances",
      createdAt: job.createdAt,
      total: 4,
    };
    request.mockResolvedValue({
      items: [{ ...run, state: "RUNNING", completed: 1 }],
      totalElements: 1,
      activeCount: 1,
    });
    view = render(["FINANCE_STUDENT_ACCOUNT_READ"]);
    await open();
    request.mockResolvedValue({
      items: [{ ...run, state: "SUCCEEDED", completed: 4 }],
      totalElements: 1,
      activeCount: 0,
    });
    notifyTasksChanged();
    await flushPromises();
    const action = add.mock.calls.at(-1)?.[0].actions[0];
    expect(action.label).toBe("Preview");
    action.onClick();
    expect(navigateTo).toHaveBeenCalledWith({
      path: "/operations/report-preview",
      query: { source: "overview", job: "run" },
    });
  });
  it.each(["SUCCEEDED", "RUNNING", "FAILED"])(
    "opens one report run from Tasks for %s",
    async (state) => {
      const run = {
        id: "report1",
        title: "Intake demand",
        code: "APPLICATION_DEMAND",
        state,
        createdAt: job.createdAt,
        total: 4,
        completed: 1,
      };
      request.mockImplementation((url: string) =>
        url.startsWith("/api/reports/runs?")
          ? result()
          : {
              items: [run],
              totalElements: 1,
              activeCount: state === "RUNNING" ? 1 : 0,
            },
      );
      view = render(["ADMISSIONS_APPLICATION_REVIEW"]);
      await open();
      expect(view.text()).toContain("Intake demand");
      expect(view.get("a").attributes("href")).toBe("report1");
      expect(view.text()).not.toContain("Download");
      expect(view.text()).toContain(
        state === "SUCCEEDED" ? "Preview" : state === "FAILED" ? "Review failure" : "View progress",
      );
      expect(new Set(request.mock.calls.map(([url]) => url.split("?")[0]))).toEqual(
        new Set([
          "/api/admissions/reports/runs",
          "/api/reports/runs",
          "/api/admissions/approval-tasks",
          "/api/documents/approval-tasks",
        ]),
      );
    },
  );
  it("reopens registration snapshot through the same preview", async () => {
    request.mockImplementation((url: string) =>
      url.startsWith("/api/reports/runs?")
        ? result()
        : {
            items: [
              {
                id: "request",
                reportType: "ENROLMENT",
                status: "COMPLETED",
                requestedAt: job.createdAt,
                generatedDocumentId: "doc",
              },
            ],
            totalElements: 1,
            activeCount: 0,
          },
    );
    view = render(["STUDENT_RECORDS_REPORT_READ"]);
    await open();
    expect(view.get("a").attributes("href")).toBe("request");
    expect(view.text()).toContain("Preview");
    expect(view.text()).not.toContain("Download");
  });
  it("keeps successful histories usable and refuses to save an HTML failure as an archive", async () => {
    const file = {
      id: "one",
      createdAt: job.createdAt,
      state: "SUCCEEDED",
      format: "ZIP",
      filename: "letters.zip",
    };
    const click = vi.spyOn(HTMLAnchorElement.prototype, "click").mockImplementation(() => {});
    const files = {
      items: [
        file,
        { ...file, id: "two", format: "MERGED_PDF", state: "RUNNING", completed: 3, total: 9 },
      ],
      totalElements: 2,
      activeCount: 1,
    };
    request.mockImplementation((url: string) => {
      if (url.includes("calculation-jobs")) throw new Error("down");
      if (url.includes("/download")) return new Blob(["failure"], { type: "text/html" });
      return files;
    });
    view = render(["DOCUMENTS_OFFER_LETTER_EXPORT_READ", "ASSESSMENT_RESULTS_CALCULATION_READ"]);
    await open();
    expect(view.text()).toContain("Could not refresh Calculations");
    expect(view.text()).toContain("Merged offer letters");
    expect(view.get("progress").attributes("value")).toBe("3");
    await view.get('[aria-label="Download letters.zip"]').trigger("click");
    await flushPromises();
    expect(request).toHaveBeenCalledWith("/api/documents/offer-letters/jobs/one/download", {
      responseType: "blob",
      retry: 0,
    });
    expect(click).not.toHaveBeenCalled();
    expect(add).toHaveBeenCalledWith(expect.objectContaining({ color: "error" }));
  });

  it("pages interleaved histories using bounded server windows without losing records", async () => {
    request.mockImplementation((url: string) => {
      if (url.startsWith("/api/reports/runs?")) return result();
      const isImport = url.includes("catalogue-imports");
      const page = Number(new URL(url, "https://example.test").searchParams.get("page"));
      const items = Array.from({ length: 10 }, (_, i) => {
        const index = page * 20 + i * 2 + (isImport ? 0 : 1);
        const createdAt = new Date(1760000000000 - index * 60000).toISOString();
        const id = "item-" + index;
        return isImport
          ? { ...job, id, createdAt, filename: id }
          : {
              id,
              initiatedAt: createdAt,
              status: "COMPLETED",
              moduleCode: id,
              moduleName: "Algebra",
              academicPeriodCode: "2026",
              moduleOfferingId: "math",
              rosterCount: 5,
            };
      });
      return { items, activeCount: 0, totalElements: 20 };
    });
    view = render([
      "ACADEMIC_SETUP_UNIT_CREATE",
      "ASSESSMENT_RESULTS_CALCULATION_READ",
      "ASSESSMENT_RESULTS_COMPONENT_ROSTER_READ",
    ]);
    await open();
    const all: string[] = [];
    for (let i = 0; i < 4; i++) {
      if (i) await view.get('[aria-label="Next page"]').trigger("click");
      await flushPromises();
      all.push(...view.findAll("a").map((a) => a.attributes("href")!));
    }
    expect(all).toEqual(Array.from({ length: 40 }, (_, i) => "item-" + i));
    expect(request.mock.calls.every(([url]) => url.endsWith("size=10"))).toBe(true);
  });

  it("polls only active sources between full refreshes and rechecks all sources on open", async () => {
    request.mockImplementation((url: string) =>
      url.includes("catalogue-imports") ? result([job], 1) : result(),
    );
    view = render(["ACADEMIC_SETUP_UNIT_CREATE", "ADMISSIONS_APPLICATION_REVIEW"]);
    await flushPromises();
    expect(request).toHaveBeenCalledTimes(5);
    request.mockClear();
    await vi.advanceTimersByTimeAsync(4500);
    expect(request).toHaveBeenCalledOnce();
    expect(request.mock.calls[0]?.[0]).toContain("catalogue-imports");
    await open();
    expect(request).toHaveBeenCalledTimes(6);
  });
  it("recovers active jobs on login, notifies once on transition and follows the scoped result", async () => {
    request.mockResolvedValue(result([job], 1));
    view = render();
    await flushPromises();
    expect(request.mock.calls[0]?.[0]).toBe("/api/academic/catalogue-imports/jobs?page=0&size=10");
    expect(view.text()).toContain("1");
    await open();
    expect(view.get("progress").attributes("value")).toBe("12");
    expect(view.text()).toContain("degrees.csv");
    request.mockResolvedValue(result([{ ...job, state: "SUCCEEDED", errorCount: 3 }]));
    await vi.advanceTimersByTimeAsync(5000);
    expect(view.text()).toContain("3 errors");
    expect(add).toHaveBeenCalledOnce();
    expect(add).toHaveBeenCalledWith(expect.objectContaining({ color: "warning" }));
    notifyTasksChanged();
    await flushPromises();
    expect(add).toHaveBeenCalledOnce();
    const link = view.get("a");
    expect(link.attributes("href")).toBe("job1");
    await link.trigger("click");
    expect(view.find("section").exists()).toBe(false);
  });
  it("renders recent job outcomes, no toast on initial load, and supports server paging and debounced search", async () => {
    request.mockResolvedValue(
      result(
        [
          { ...job, state: "SUCCEEDED", skippedCount: 2 },
          { ...job, id: "two", state: "SUCCEEDED", mode: "APPLY" },
          { ...job, id: "three", state: "FAILED", detail: "Invalid header" },
          { ...job, id: "four", state: "QUEUED", total: 0, rowCount: 0 },
          { ...job, id: "five", state: "SUCCEEDED", appliedJobId: "two" },
        ],
        1,
        22,
      ),
    );
    view = render();
    await open();
    expect(add).not.toHaveBeenCalled();
    expect(view.text()).toContain("Preview ready");
    expect(view.text()).toContain("Imported");
    expect(view.text()).toContain("Invalid header");
    expect(view.text()).toContain("2 skipped");
    expect(view.text()).toContain("Queued");
    expect(view.get("progress").attributes("value")).toBeUndefined();
    await view.get('[aria-label="Next page"]').trigger("click");
    await flushPromises();
    expect(request.mock.calls.at(-1)?.[0]).toContain("page=1&size=10");
    await view.get('[aria-label="Previous page"]').trigger("click");
    await flushPromises();
    expect(request.mock.calls.at(-1)?.[0]).toContain("page=0&size=10");
    request.mockClear().mockResolvedValue(result());
    await view.get("input").setValue(" bio");
    await view.get("input").setValue(" bio & law ");
    await vi.advanceTimersByTimeAsync(400);
    expect(request).toHaveBeenCalledOnce();
    expect(request.mock.calls[0]?.[0]).toContain("page=0&size=10&search=bio+%26+law");
    expect(view.text()).toContain("No matching tasks");
    await view.get("input").setValue("");
    await vi.advanceTimersByTimeAsync(400);
    expect(view.text()).toContain("No recent tasks");
  });
  it("returns to the first page after retention expires older results and reopens from a notification", async () => {
    request.mockResolvedValue(result([job], 1, 11));
    view = render();
    await open();
    request
      .mockResolvedValueOnce(result())
      .mockResolvedValue(result([{ ...job, state: "SUCCEEDED", rowCount: 1, errorCount: 1 }]));
    await view.get('[aria-label="Next page"]').trigger("click");
    await flushPromises();
    expect(view.text()).toContain("Page 1 of 1");
    expect(view.text()).toContain("1 row");
    expect(view.text()).toContain("1 error");
    await view.get("a").trigger("click");
    expect(view.find("section").exists()).toBe(false);
    add.mock.calls[0]?.[0].actions[0].onClick();
    await flushPromises();
    expect(view.find("section").exists()).toBe(true);
  });
  it("keeps the launcher usable when an older server does not return paged history", async () => {
    request.mockResolvedValue([]);
    view = render();
    await open();
    expect(view.get('[role="alert"]').text()).toContain("refresh");
    expect(view.get("button[title]").attributes("aria-label")).not.toContain("undefined");
    request.mockResolvedValue(result([job], 1));
    await vi.advanceTimersByTimeAsync(15000);
    expect(view.text()).toContain(job.filename);
    expect(add).not.toHaveBeenCalled();
  });
  it("returns to the latest unfiltered page after closing and ignores superseded request failures", async () => {
    request.mockResolvedValue(result([job], 1, 21));
    view = render();
    await open();
    await view.get('[aria-label="Next page"]').trigger("click");
    await flushPromises();
    await view.get("a").trigger("click");
    await flushPromises();
    expect(request.mock.calls.at(-1)?.[0]).toContain("page=0&size=10");
    await open();
    request.mockImplementationOnce(
      (_, { signal }) =>
        new Promise((_, reject) => {
          signal.addEventListener("abort", () => reject(new Error("aborted")));
        }),
    );
    await view.get("input").setValue("degrees");
    await vi.advanceTimersByTimeAsync(400);
    expect(request.mock.calls.at(-1)?.[0]).toContain("search=degrees");
    await view.get("a").trigger("click");
    await vi.advanceTimersByTimeAsync(400);
    expect(request.mock.calls.at(-1)?.[0]).toBe(
      "/api/academic/catalogue-imports/jobs?page=0&size=10",
    );
    await open();
    expect(view.get("input").element.value).toBe("");
    expect(view.find('[role="alert"]').exists()).toBe(false);
  });
  it("survives transient failures and aborts stale requests without losing live data", async () => {
    request.mockResolvedValue(result([job], 1));
    view = render();
    await open();
    request.mockRejectedValueOnce(new Error("gateway"));
    notifyTasksChanged();
    await flushPromises();
    expect(view.text()).toContain("degrees.csv");
    expect(view.get('[role="alert"]').text()).toContain("refresh");
    let resolveOld!: (value: unknown) => void;
    request.mockImplementationOnce(
      () =>
        new Promise((resolve) => {
          resolveOld = resolve;
        }),
    );
    await view.get('[aria-label="Refresh tasks"]').trigger("click");
    const signal = request.mock.calls.at(-1)?.[1].signal;
    request.mockResolvedValue(result([{ ...job, state: "FAILED" }]));
    notifyTasksChanged();
    await flushPromises();
    expect(signal.aborted).toBe(true);
    resolveOld(result());
    await flushPromises();
    expect(view.text()).toContain("Failed");
    expect(add).toHaveBeenCalledWith(expect.objectContaining({ color: "error" }));
    expect(view.find('[role="alert"]').exists()).toBe(false);
    request.mockRejectedValueOnce({ status: 403 });
    notifyTasksChanged();
    await flushPromises();
    expect(view.text()).not.toContain("degrees.csv");
  });
  it("pauses while hidden, resumes on return, backs off when idle and ends on unmount", async () => {
    const hidden = vi.spyOn(document, "hidden", "get").mockReturnValue(true);
    view = render();
    expect(request).not.toHaveBeenCalled();
    hidden.mockReturnValue(false);
    document.dispatchEvent(new Event("visibilitychange"));
    await flushPromises();
    await vi.advanceTimersByTimeAsync(20000);
    expect(request).toHaveBeenCalledOnce();
    request.mockResolvedValue(result([job], 1));
    notifyTasksChanged();
    await flushPromises();
    request.mockResolvedValue(result([{ ...job, state: "SUCCEEDED" }]));
    await vi.advanceTimersByTimeAsync(5000);
    expect(add).toHaveBeenCalledWith(expect.objectContaining({ color: "success" }));
    view.unmount();
    request.mockClear();
    notifyTasksChanged();
    window.dispatchEvent(new Event("focus"));
    await vi.advanceTimersByTimeAsync(150000);
    expect(request).not.toHaveBeenCalled();
  });
});
it.each([
  ["units", {}, { hierarchy: "1" }],
  ["units", { rootOnly: true }, { root: "1" }],
  ["units", { scopeId: "u" }, { unitId: "u" }],
  ["modules", {}, { byOwnerCode: "1" }],
  ["programmes", { scopeId: "u" }, { unitId: "u" }],
  ["programme-versions", { scopeId: "p" }, { programmeId: "p" }],
  ["curriculum-modules", { scopeId: "v", programmeId: "p" }, { versionId: "v", programmeId: "p" }],
  ["curriculum-modules", {}, { byCodes: "1" }],
  ["programme-types", {}, {}],
] as const)("opens the correct %s import context", (dataset, scope, query) => {
  expect(importJobDestination({ ...job, dataset, ...scope })).toMatchObject({
    path: "/operations/catalogue-imports",
    query: { job: "job1", dataset, ...query },
  });
});

it("maps detailed exports, incomplete calculation outcomes and requests still awaiting documents", () => {
  expect(backgroundTask("calculations", { status: "RUNNING" }, false, false).to).toBeUndefined();
  expect(
    backgroundTask(
      "registration",
      { status: "COMPLETED", reportType: "CAPACITY_EXCEPTIONS" },
      false,
      false,
    ).file,
  ).toBeUndefined();
  const detailed = {
    code: "detailed",
    id: "app",
    state: "SUCCEEDED",
    title: "Detailed register",
    filename: "all",
  };
  expect(backgroundTask("reports", detailed, true, false)).toMatchObject({
    label: "Admissions report",
    to: { path: "/operations/report-preview", query: { source: "reports", job: "app" } },
  });
  expect(backgroundTask("reports", detailed, true, false).file).toBeUndefined();
});
