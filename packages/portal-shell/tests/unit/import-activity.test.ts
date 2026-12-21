// Author: Tinashe K
import { flushPromises, mount } from "@vue/test-utils";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import Activity from "../../components/shell/EmhareImportActivity.vue";
import {
  importJobDestination,
  notifyImportJobsChanged,
  type ImportJob,
} from "../../utils/import-jobs";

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
function render() {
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
        NuxtLink: { props: ["to"], template: '<a :href="to.query.job"><slot/></a>' },
      },
    },
  });
}
let view: ReturnType<typeof render>;
const open = async () => {
  await view.get("button[aria-label^='Import activity']").trigger("click");
  await flushPromises();
};

describe("Staff import activity", () => {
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
    notifyImportJobsChanged();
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
    expect(view.text()).toContain("No matching imports");
    await view.get("input").setValue("");
    await vi.advanceTimersByTimeAsync(400);
    expect(view.text()).toContain("No recent imports");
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
    expect(
      view.get("button[aria-label^='Import activity']").attributes("aria-label"),
    ).not.toContain("undefined");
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
    notifyImportJobsChanged();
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
    await view.get('[aria-label="Refresh imports"]').trigger("click");
    const signal = request.mock.calls.at(-1)?.[1].signal;
    request.mockResolvedValue(result([{ ...job, state: "FAILED" }]));
    notifyImportJobsChanged();
    await flushPromises();
    expect(signal.aborted).toBe(true);
    resolveOld(result());
    await flushPromises();
    expect(view.text()).toContain("Failed");
    expect(add).toHaveBeenCalledWith(expect.objectContaining({ color: "error" }));
    expect(view.find('[role="alert"]').exists()).toBe(false);
    request.mockRejectedValueOnce({ status: 403 });
    notifyImportJobsChanged();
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
    notifyImportJobsChanged();
    await flushPromises();
    request.mockResolvedValue(result([{ ...job, state: "SUCCEEDED" }]));
    await vi.advanceTimersByTimeAsync(5000);
    expect(add).toHaveBeenCalledWith(expect.objectContaining({ color: "success" }));
    view.unmount();
    request.mockClear();
    notifyImportJobsChanged();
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
