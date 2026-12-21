// Author: Tinashe K
import { mount, flushPromises } from "@vue/test-utils";
import PaginatedTable from "../../../../packages/portal-shell/components/tables/EmharePaginatedTable.vue";
import { computed, reactive, ref, onMounted, watch, useSlots } from "vue";

import { beforeEach, describe, expect, it, vi } from "vitest";
import Page from "../../pages/operations/catalogue-imports.vue";
let routeQuery: Record<string, string> = {};
const request = vi.fn(),
  confirmAction = vi.fn(),
  hasPermission = vi.fn();
const templates = ["units", "modules", "programmes"].map((path) => ({
  path,
  label: path,
  columns: ["code", "name"],
  exampleCsv: "code,name\na,b",
  permission: path,
}));
const preview = {
  mode: "PREVIEW",
  digest: "123",
  rowCount: 2,
  sample: [{ code: "A", name: "Alpha" }],
};
const gateway = vi.fn(),
  replace = vi.fn();
const { changed } = vi.hoisted(() => ({ changed: vi.fn() }));
vi.mock("@emhare/portal-shell/utils/import-jobs", async (importOriginal) => ({
  ...(await importOriginal<typeof import("@emhare/portal-shell/utils/import-jobs")>()),
  notifyImportJobsChanged: changed,
}));
const jobsPath = "/api/academic/catalogue-imports/jobs";
const seededId = "aaa5ce9a-c648-4be4-a5fa-275e769a701b";
const jobs = new Map<string, ReturnType<typeof storedJob>>();
function storedJob(result: any, overrides: Record<string, unknown> = {}) {
  const { sample = [], errors = [], skipped = [], ...summary } = result;
  const job = {
    id: seededId,
    dataset: routeQuery.dataset,
    filename: "stored.csv",
    rootOnly: routeQuery.root === "1",
    scopeId: routeQuery.versionId || routeQuery.programmeId || routeQuery.unitId,
    programmeId: routeQuery.programmeId,
    state: "SUCCEEDED",
    completed: result.rowCount,
    total: result.rowCount,
    errorCount: errors.length,
    skippedCount: skipped.length,
    sampleCount: sample.length,
    canSkip: errors.some((item: any) => item.existingCode),
    ...summary,
    ...overrides,
  };
  return { job, sections: { sample, errors, skipped } as Record<string, unknown[]> };
}
async function importApi(path: string, options?: { method?: string }) {
  const url = new URL(path, "http://localhost");
  if (!path.startsWith(jobsPath + "/")) return request(path, options);
  if (options?.method === "POST") {
    const result = await request(path, options);
    const stored = storedJob(result, { id: crypto.randomUUID() });
    jobs.set(stored.job.id, stored);
    return stored.job;
  }
  const [, id, rows] = url.pathname.split(jobsPath)[1]!.split("/");
  const stored = jobs.get(id!);
  if (!stored) throw new Error("Import job unavailable");
  if (!rows) return stored.job;
  const { section, page, size } = Object.fromEntries(url.searchParams);
  const items = stored.sections[section!]!;
  const offset = Number(page) * Number(size);
  return { items: items.slice(offset, offset + Number(size)), totalElements: items.length };
}
function render() {
  routeQuery = reactive(routeQuery);
  return mount(Page, {
    global: {
      stubs: {
        EmhareRemoteSelect: { props: ["resource"], template: "<span>{{resource}}</span>" },
        UDashboardPanel: { template: "<main><slot name='header'/><slot name='body'/></main>" },

        EmharePaginatedTable: PaginatedTable,
        EmhareCompactRecordLink: { template: "<span><slot/></span>" },
        UTable: {
          props: ["data", "columns"],
          template:
            '<table><caption><slot name="caption" /></caption><tbody><tr v-for="row in data"><td v-for="column in columns">{{row[column.accessorKey]}}</td></tr></tbody></table>',
        },
        USelect: {
          props: ["modelValue", "items"],
          template: `<select :value="modelValue" @change="$emit('update:modelValue',Number($event.target.value))"><option v-for="item in items" :value="item.value">{{item.label}}</option></select>`,
        },
        UPagination: { template: `<button @click="$emit('update:page',2)">Page 2</button>` },
        UIcon: true,
        UDashboardNavbar: true,
        UDashboardSidebarCollapse: true,
        NuxtLink: { template: "<a><slot /></a>" },
        UFormField: { template: "<div><slot /></div>" },
        UFileUpload: {
          props: ["modelValue", "label", "disabled"],
          emits: ["update:modelValue"],
          template: `<div>
            <p>{{ label }}</p>
            <input type="file" :disabled="disabled" @change="$emit('update:modelValue', $event.target.files[0] ?? null)" />
          </div>`,
        },
        UButton: {
          props: ["label", "disabled", "loading"],
          template: "<button :disabled='disabled' :aria-busy='loading'>{{label}}</button>",
        },
      },
    },
  });
}
type Wrapper = ReturnType<typeof render>;
function button(w: Wrapper, label: string) {
  return w.findAll("button").find((b) => b.text() === label)!;
}
async function file(w: Wrapper, selectedFile: File | null = new File(["sample"], "units.csv")) {
  const field = w.get("input[type=file]");
  Object.defineProperty(field.element, "files", {
    configurable: true,
    value: selectedFile ? [selectedFile] : [],
  });
  await field.trigger("change");
}
describe("Academic catalogue imports", () => {
  beforeEach(() => {
    vi.resetAllMocks();
    jobs.clear();
    gateway.mockImplementation(importApi);
    replace.mockResolvedValue(undefined);
    routeQuery = {};
    hasPermission.mockReturnValue(true);
    for (const [name, val] of Object.entries({
      ref,
      computed,
      watch,
      useSlots,
      onMounted,
      definePageMeta: vi.fn(),
      useRuntimeConfig: () => ({ app: { baseURL: "/mhare/staff/" } }),
      useRoute: () => ({ query: routeQuery }),
      useRouter: () => ({ replace }),
      useEmhareApi: () => ({ request: gateway, errorMessage: (e: Error) => e.message }),
      useEmhareAuth: () => ({ hasPermission }),
      useEmhareConfirm: () => ({ confirmAction }),
    }))
      vi.stubGlobal(name, val);
  });
  it("resumes a queued preview through its scoped link and confirms it without re-upload", async () => {
    routeQuery = { dataset: "modules", byOwnerCode: "1", from: "modules", job: seededId };
    request.mockResolvedValueOnce(templates).mockResolvedValueOnce({ ...preview, mode: "APPLY" });
    jobs.set(seededId, storedJob(preview, { state: "RUNNING", completed: 1, total: 2 }));
    vi.useFakeTimers();
    try {
      const w = render();
      await flushPromises();
      expect(w.text()).toContain("In progress");
      expect(w.find("table").exists()).toBe(false);
      jobs.set(seededId, storedJob(preview));
      await vi.advanceTimersByTimeAsync(2500);
      await flushPromises();
      expect(w.text()).toContain("Alpha");
      confirmAction.mockResolvedValueOnce(true);
      await button(w, "Import records").trigger("click");
      await flushPromises();
      expect(request.mock.calls[1]![0]).toBe(
        jobsPath + "/" + seededId + "/apply?expectedDigest=123",
      );
      expect(request.mock.calls[1]![1].body).toBeUndefined();
      expect(changed).toHaveBeenCalled();
      expect(replace).toHaveBeenCalledWith(
        expect.objectContaining({
          query: expect.objectContaining({
            dataset: "modules",
            from: "modules",
            byOwnerCode: "1",
            job: expect.not.stringMatching(seededId),
          }),
        }),
      );
      expect(w.text()).toContain("Import complete");
      w.unmount();
    } finally {
      vi.useRealTimers();
    }
  });
  it("opens the applied job instead of offering the same preview for a second import", async () => {
    routeQuery = { dataset: "units", root: "1", job: seededId };
    const appliedJobId = crypto.randomUUID();
    request.mockResolvedValueOnce(templates);
    jobs.set(seededId, storedJob(preview, { appliedJobId }));
    jobs.set(appliedJobId, storedJob({ ...preview, mode: "APPLY" }, { id: appliedJobId }));
    const w = render();
    await flushPromises();
    expect(w.text()).toContain("Import complete");
    expect(w.text()).not.toContain("Import records");
    expect(request).toHaveBeenCalledTimes(1);
  });
  it("rejects an activity from another target before reading its rows", async () => {
    routeQuery = { dataset: "units", root: "1", job: seededId };
    request.mockResolvedValueOnce(templates);
    jobs.set(seededId, storedJob(preview, { scopeId: "new-department" }));
    const w = render();
    await flushPromises();
    expect(w.text()).toContain("destination");
    expect(w.find("table").exists()).toBe(false);
    expect(gateway).toHaveBeenCalledTimes(2);
  });
  it("allows a status retry without another upload", async () => {
    routeQuery = { dataset: "units", root: "1", job: seededId };
    request.mockResolvedValueOnce(templates);
    const w = render();
    await flushPromises();
    expect(w.text()).toContain("Import job unavailable");
    jobs.set(seededId, storedJob(preview));
    await button(w, "Retry").trigger("click");
    await flushPromises();
    expect(w.text()).toContain("Preview complete");
    expect(request).toHaveBeenCalledTimes(1);
  });
  it("forwards the reviewed sample's server pagination, ordering, search and column filter", async () => {
    routeQuery = { dataset: "units", hierarchy: "1", job: seededId };
    request.mockResolvedValueOnce(templates);
    jobs.set(seededId, storedJob(preview));
    const w = render();
    await flushPromises();
    const fetchPage = w.getComponent(PaginatedTable).props("loadPage")!;
    await fetchPage(3, 50, {
      sort: "rowNumber",
      direction: "desc",
      search: "Alpha",
      "filter.code": "A",
    });
    const url = new URL(gateway.mock.calls.at(-1)![0], "https://example.test");
    expect(url.pathname).toBe(jobsPath + "/" + seededId + "/rows");
    expect(Object.fromEntries(url.searchParams)).toEqual({
      page: "3",
      size: "50",
      section: "sample",
      sort: "rowNumber",
      direction: "desc",
      search: "Alpha",
      "filter.code": "A",
    });
  });
  it.each(["status", "rows", "failure"])(
    "ignores a late %s response after closing a saved preview",
    async (stage) => {
      routeQuery = { dataset: "units", hierarchy: "1", job: seededId };
      request.mockResolvedValueOnce(templates);
      const original = storedJob(preview);
      jobs.set(seededId, original);
      let finish!: () => void;
      const pending = new Promise((resolve, reject) => {
        finish = () => {
          if (stage === "failure") reject(new Error("Previous job is unavailable"));
          else
            resolve(
              stage === "status" ? original.job : { items: preview.sample, totalElements: 1 },
            );
        };
      });
      gateway.mockImplementationOnce(importApi);
      if (stage === "rows") gateway.mockImplementationOnce(importApi);
      gateway.mockReturnValueOnce(pending);
      const w = render();
      await flushPromises();
      expect(gateway.mock.calls.at(-1)![0]).toContain(stage === "rows" ? "/rows?" : seededId);
      delete routeQuery.job;
      await flushPromises();
      finish();
      await flushPromises();
      expect(w.text()).not.toContain("Alpha");
      expect(w.text()).not.toContain("Previous job is unavailable");
      expect(w.get('input[type="file"]').attributes("disabled")).toBeUndefined();
    },
  );
  it("does not apply a preview after leaving during confirmation", async () => {
    routeQuery = { dataset: "units", hierarchy: "1", job: seededId };
    request.mockResolvedValueOnce(templates);
    jobs.set(seededId, storedJob(preview));
    let accept!: (value: boolean) => void;
    confirmAction.mockReturnValueOnce(
      new Promise<boolean>((resolve) => {
        accept = resolve;
      }),
    );
    const w = render();
    await flushPromises();
    await button(w, "Import records").trigger("click");
    w.unmount();
    accept(true);
    await flushPromises();
    expect(request).toHaveBeenCalledTimes(1);
    expect(changed).toHaveBeenCalledTimes(1);
  });
  it("notifies the shell about an accepted upload after leaving without navigating back", async () => {
    routeQuery = { dataset: "units", hierarchy: "1" };
    let complete!: (value: typeof preview) => void;
    request.mockResolvedValueOnce(templates).mockReturnValueOnce(
      new Promise((resolve) => {
        complete = resolve;
      }),
    );
    const w = render();
    await flushPromises();
    await file(w);
    await button(w, "Preview file").trigger("click");
    w.unmount();
    complete(preview);
    await flushPromises();
    expect(changed).toHaveBeenCalledOnce();
    expect(replace).not.toHaveBeenCalled();
    expect(gateway.mock.calls.filter(([path]) => path.includes("/rows?"))).toHaveLength(0);
  });
  it("restores the selected job after a template lookup retry", async () => {
    routeQuery = { dataset: "units", hierarchy: "1", job: seededId };
    request.mockRejectedValueOnce(new Error("Unavailable")).mockResolvedValueOnce(templates);
    jobs.set(seededId, storedJob(preview));
    const w = render();
    await flushPromises();
    await button(w, "Reload templates").trigger("click");
    await flushPromises();
    expect(w.text()).toContain("Alpha");
  });
  it("requests only the selected issue page and retries that page on failure", async () => {
    routeQuery = { dataset: "units", hierarchy: "1", job: seededId };
    request.mockResolvedValueOnce(templates);
    const errors = Array.from({ length: 28 }, (_, i) => ({
      row: i + 2,
      code: "E" + i,
      message: "Unknown parent",
    }));
    jobs.set(seededId, storedJob({ ...preview, errors }));
    const w = render();
    await flushPromises();
    expect(w.text()).not.toContain("E27");
    gateway.mockRejectedValueOnce(new Error("Page temporarily unavailable"));
    await button(w, "Page 2").trigger("click");
    await flushPromises();
    expect(w.text()).toContain("Page temporarily unavailable");
    await button(w, "Retry").trigger("click");
    await flushPromises();
    expect(w.text()).toContain("E27");
    expect(w.text()).not.toContain("Row 2 · E0");
    await w.get("select").setValue("50");
    await flushPromises();
    expect(w.text()).toContain("Row 2 · E0");
    expect(w.text()).toContain("E27");
    expect(gateway).toHaveBeenLastCalledWith(
      expect.stringContaining("page=0&size=50&section=errors"),
    );
  });
  it("keeps a failed job terminal and never submits another write as a retry", async () => {
    routeQuery = { dataset: "units", hierarchy: "1", job: seededId };
    request.mockResolvedValueOnce(templates);
    jobs.set(
      seededId,
      storedJob({ ...preview, mode: "APPLY" }, { state: "FAILED", detail: "Duplicate record" }),
    );
    const w = render();
    await flushPromises();
    expect(w.text()).toContain("Duplicate record");
    expect(button(w, "Retry")).toBeUndefined();
    expect(button(w, "Import records")).toBeUndefined();
    expect(request).toHaveBeenCalledTimes(1);
  });
  it("keeps both the programme and draft version attached to the upload", async () => {
    routeQuery = {
      dataset: "curriculum-modules",
      programmeId: "p1",
      versionId: "v1",
      from: "curriculum",
    };
    request
      .mockResolvedValueOnce([{ ...templates[0], path: "curriculum-modules" }])
      .mockResolvedValueOnce({
        items: [{ id: "p1", code: "BIO", name: "Biology" }],
        totalElements: 1,
      })
      .mockResolvedValueOnce({
        items: [{ id: "v1", versionCode: "WORKING", status: "DRAFT" }],
        totalElements: 1,
      })
      .mockResolvedValueOnce(preview);
    const w = render();
    await flushPromises();
    await file(w);
    await button(w, "Preview file").trigger("click");
    await flushPromises();
    const form = request.mock.calls.at(-1)![1].body;
    expect(form.get("scopeId")).toBe("v1");
    expect(form.get("programmeId")).toBe("p1");
    expect(w.text()).toContain("Alpha");
  });
  it("replaces history results when another job opens and clears the link when a new file is chosen", async () => {
    routeQuery = { dataset: "units", hierarchy: "1", job: seededId };
    request.mockResolvedValueOnce(templates);
    const another = crypto.randomUUID();
    jobs.set(seededId, storedJob(preview));
    jobs.set(
      another,
      storedJob({ ...preview, sample: [{ code: "B", name: "Biology" }] }, { id: another }),
    );
    const w = render();
    await flushPromises();
    expect(w.text()).toContain("Alpha");
    routeQuery.job = another;
    await flushPromises();
    expect(w.text()).toContain("Biology");
    expect(w.text()).not.toContain("Alpha");
    await file(w);
    expect(replace).toHaveBeenCalledWith({
      query: { dataset: "units", hierarchy: "1", job: undefined },
    });
    delete routeQuery.job;
    await flushPromises();
    expect(w.text()).not.toContain("Biology");
    expect(button(w, "Preview file").attributes("disabled")).toBeUndefined();
  });
  it("does not repeat a write after an ambiguous apply failure", async () => {
    routeQuery = { dataset: "units", hierarchy: "1", job: seededId };
    request.mockResolvedValueOnce(templates).mockRejectedValueOnce(new Error("Connection lost"));
    confirmAction.mockResolvedValue(true);
    jobs.set(seededId, storedJob(preview));
    const w = render();
    await flushPromises();
    await button(w, "Import records").trigger("click");
    await flushPromises();
    expect(w.text()).toContain("Check your import");
    expect(button(w, "Import records")).toBeUndefined();
    expect(request.mock.calls[1]![1].retry).toBe(0);
    expect(request).toHaveBeenCalledTimes(2);
  });
  it("previews previous and corrected years and asks before applying", async () => {
    routeQuery = { dataset: "programme-duration-corrections" };
    const sample = [{ code: "BIO", previousMinimumYears: "1.5", minimumDurationYears: "3" }];
    request
      .mockResolvedValueOnce(templates)
      .mockResolvedValueOnce({ ...preview, sample })
      .mockResolvedValueOnce({ ...preview, sample, mode: "APPLY" });
    const w = render();
    await flushPromises();
    expect(w.text()).toContain("original");
    expect(w.text()).not.toContain("Download CSV");
    await file(w);
    await button(w, "Preview file").trigger("click");
    await flushPromises();
    expect(w.get("table").text()).toContain("1.5");
    confirmAction.mockResolvedValueOnce(false).mockResolvedValueOnce(true);
    await button(w, "Apply corrections").trigger("click");
    await flushPromises();
    expect(request).toHaveBeenCalledTimes(2);
    await button(w, "Apply corrections").trigger("click");
    await flushPromises();
    expect(request.mock.calls[1]?.[0]).toBe(jobsPath + "/programme-duration-corrections");
    expect(request.mock.calls[2]?.[0]).toContain("/apply?expectedDigest=123");
    expect(w.text()).toContain("Corrections complete");
  });
  it("reviews allocations across drafts and skips only existing allocations", async () => {
    routeQuery = { dataset: "curriculum-modules", byCodes: "1", from: "curriculum" };
    const conflict = {
      row: 3,
      code: "BSBIO / V1 / BIO101",
      message: "Allocation already exists",
      existingCode: true,
    };
    request
      .mockResolvedValueOnce([
        { ...templates[0], path: "curriculum-modules", label: "Curriculum Modules" },
      ])
      .mockResolvedValueOnce({ ...preview, errors: [conflict] })
      .mockResolvedValueOnce({ ...preview, skipped: [conflict] });
    const w = render();
    await flushPromises();
    for (const text of [
      "Back to Curriculum",
      "programmeCode",
      "versionCode",
      "moduleCode",
      "2,000 data rows",
    ])
      expect(w.text()).toContain(text);
    await file(w);
    await button(w, "Preview file").trigger("click");
    await flushPromises();
    expect(w.text()).toContain(conflict.code);
    expect(w.text()).not.toContain("Import records");
    await button(w, "Skip existing allocations").trigger("click");
    await flushPromises();
    expect(w.text()).toContain("1 skipped");
    expect(w.text()).toContain("Existing allocations");
    expect(w.text()).toContain("Import records");
    expect(request.mock.calls[1]![1].body.has("scopeId")).toBe(false);
    expect(request.mock.calls[2]![0]).toMatch(/\/skip$/);
    expect(request.mock.calls[2]![1].body).toBeUndefined();
  });

  it("imports each unit by parentCode without a fixed parent", async () => {
    routeQuery = { dataset: "units", hierarchy: "1" };
    request.mockResolvedValueOnce(templates).mockResolvedValueOnce(preview);
    const w = render();
    await flushPromises();
    expect(w.text()).toContain("parentCode");
    await file(w);
    await button(w, "Preview file").trigger("click");
    await flushPromises();
    const form = request.mock.calls[1]![1].body;
    expect(form.has("scopeId")).toBe(false);
    expect(form.has("rootOnly")).toBe(false);
  });

  it("lists all problems and re-previews before applying only new units", async () => {
    routeQuery = { dataset: "units", hierarchy: "1" };
    const conflicts = Array.from({ length: 7 }, (_, index) => ({
      row: index + 2,
      code: "SCI" + index,
      message: "Code already exists",
      existingCode: true,
    }));
    const valid = {
      ...preview,
      rowCount: 1,
      digest: "skip-preview",
      skipped: conflicts,
      errors: [],
    };
    request
      .mockResolvedValueOnce(templates)
      .mockResolvedValueOnce({ ...preview, errors: conflicts })
      .mockResolvedValueOnce(valid)
      .mockResolvedValueOnce({ ...valid, mode: "APPLY" });
    confirmAction.mockResolvedValue(true);
    const w = render();
    await flushPromises();
    await file(w);
    await button(w, "Preview file").trigger("click");
    await flushPromises();
    expect(w.text()).toContain("SCI6");
    expect(w.text()).toContain("7 errors");
    expect(w.text()).not.toContain("Import records");
    await button(w, "Skip existing codes").trigger("click");
    await flushPromises();
    expect(w.text()).toContain("7 skipped");
    expect(request.mock.calls[2]![0]).toMatch(/\/skip$/);
    await button(w, "Import records").trigger("click");
    await flushPromises();
    expect(request.mock.calls[3]![0]).toContain("/apply?expectedDigest=skip-preview");
    expect(request.mock.calls[3]![1].body).toBeUndefined();
    expect(w.text()).toContain("Import complete");
    expect(w.text()).toContain("7 skipped");
  });
  it("blocks remaining errors and never offers an empty import", async () => {
    routeQuery = { dataset: "units", hierarchy: "1" };
    const existing = { row: 2, code: "SCI", message: "Already exists", existingCode: true };
    const bad = { row: 3, code: "XYZ", message: "Unknown parent", existingCode: false };
    request
      .mockResolvedValueOnce(templates)
      .mockResolvedValueOnce({ ...preview, errors: [existing, bad] })
      .mockResolvedValueOnce({ ...preview, errors: [bad], skipped: [existing] })
      .mockResolvedValueOnce({
        ...preview,
        rowCount: 0,
        sample: [],
        errors: [],
        skipped: [existing],
      });
    const w = render();
    await flushPromises();
    await file(w);
    await button(w, "Preview file").trigger("click");
    await flushPromises();
    await button(w, "Skip existing codes").trigger("click");
    await flushPromises();
    expect(w.text()).toContain("Unknown parent");
    expect(w.text()).not.toContain("Import records");
    expect(w.text()).not.toContain("Skip existing codes");
    await file(w);
    await button(w, "Preview file").trigger("click");
    await flushPromises();
    expect(request.mock.calls[3]![1].body.has("skipExistingCodes")).toBe(false);
    expect(w.text()).not.toContain("Import records");
  });

  const programmeOverview = {
    academicUnitTypes: [{ id: "dept", leafAllowed: true, status: "ACTIVE" }],
    academicUnits: [
      { id: "bio", code: "BIO", academicUnitTypeId: "dept", name: "Biology", status: "ACTIVE" },
    ],
    programmeTypes: [
      { code: "BD", name: "Bachelor", status: "ACTIVE" },
      { code: "OLD", name: "Expired", status: "INACTIVE" },
    ],
    programmeLevels: [
      { code: "UG", name: "Undergraduate", status: "ACTIVE" },
      { code: "OLD", name: "Expired", status: "INACTIVE" },
    ],
  };
  it("pages all validated rows, errors and skipped codes independently and resets for a new preview", async () => {
    routeQuery = { dataset: "units", hierarchy: "1" };
    const sample = Array.from({ length: 27 }, (_, i) => ({
      rowNumber: String(i + 2),
      code: "OK" + i,
      name: "Valid" + i,
    }));
    const errors = sample.map((_, i) => ({
      row: i + 14,
      code: "ERR" + i,
      message: "Invalid",
      existingCode: false,
    }));
    const skipped = sample.map((_, i) => ({
      row: i + 26,
      code: "SKIP" + i,
      message: "Already exists",
      existingCode: true,
    }));
    request
      .mockResolvedValueOnce(templates)
      .mockResolvedValueOnce({ ...preview, rowCount: 27, sample, errors, skipped })
      .mockResolvedValueOnce({ ...preview, rowCount: 27, sample: [...sample] });
    const w = render();
    await flushPromises();
    await file(w);
    await button(w, "Preview file").trigger("click");
    await flushPromises();
    expect(w.text()).not.toContain("OK26");
    expect(w.text()).not.toContain("ERR26");
    expect(w.text()).not.toContain("SKIP26");
    const controls = w.findAll("[data-emhare-pagination]");
    expect(controls).toHaveLength(3);
    await controls[0]!.get("button").trigger("click");
    await flushPromises();
    expect(w.text()).toContain("ERR26");
    expect(w.text()).not.toContain("SKIP26");
    await controls[1]!.get("button").trigger("click");
    await flushPromises();
    expect(w.text()).toContain("SKIP26");
    await controls[2]!.get("button").trigger("click");
    await flushPromises();
    expect(w.get("table").text()).toContain("OK26");
    expect(w.get("table").text()).not.toContain("OK0");
    expect(w.text()).toContain("26–27 of 27 records");
    await button(w, "Preview file").trigger("click");
    await flushPromises();
    expect(w.text()).toContain("OK0");
    expect(w.text()).not.toContain("OK26");
    await w.findAll("select").at(-1)!.setValue("50");
    await flushPromises();
    expect(w.get("table").text()).toContain("OK26");
  });
  it("imports Modules by ownerCode and lets staff skip only existing Module codes", async () => {
    routeQuery = { dataset: "modules", byOwnerCode: "1", from: "modules" };
    const conflict = {
      row: 2,
      code: "BIO101",
      message: "Module code already exists.",
      existingCode: true,
    };
    const bad = {
      row: 5,
      code: "ERR",
      message: "Unknown ownerCode (MISSING)",
      existingCode: false,
    };
    request
      .mockResolvedValueOnce(templates)
      .mockResolvedValueOnce({ ...preview, errors: [conflict, bad] })
      .mockResolvedValueOnce({ ...preview, errors: [bad], skipped: [conflict] })
      .mockResolvedValueOnce({ ...preview, errors: [conflict] })
      .mockResolvedValueOnce({ ...preview, skipped: [conflict] })
      .mockResolvedValueOnce({ ...preview, mode: "APPLY", skipped: [conflict] });
    confirmAction.mockResolvedValue(true);
    const w = render();
    await flushPromises();
    for (const label of [
      "ownerCode",
      "academicUnits",
      "Back to Modules",
      "creditValue",
      "academicLevel",
    ])
      expect(w.text()).toContain(label);
    expect(w.text()).not.toContain("typeCode");
    expect(w.text()).not.toContain("levelCode");
    const click = async (label: string) => {
      await button(w, label).trigger("click");
      await flushPromises();
    };
    await file(w, new File(["mixed"], "modules.xlsx"));
    await click("Preview file");
    expect(w.text()).toContain("2 errors");
    await click("Skip existing codes");
    expect(w.text()).toContain("1 skipped");
    expect(w.text()).toContain("Unknown ownerCode");
    expect(w.text()).not.toContain("Import records");
    await file(w, new File(["corrected"], "modules.csv"));
    await click("Preview file");
    await click("Skip existing codes");
    await click("Import records");
    for (const call of request.mock.calls.slice(1)) {
      expect(call[1].retry).toBe(0);
      if (call[1].body) {
        expect(call[0]).toBe(jobsPath + "/modules");
        expect(call[1].body.has("scopeId")).toBe(false);
        expect(call[1].body.has("skipExistingCodes")).toBe(false);
      }
    }
    expect(request.mock.calls.at(-2)![0]).toMatch(/\/skip$/);
    expect(request.mock.calls.at(-1)![0]).toContain("/apply?expectedDigest=123");
    expect(w.text()).toContain("Import complete");
  });

  it("allows multiple owners, shows configured codes and applies the reviewed selection", async () => {
    routeQuery = { dataset: "programmes", byOwnerCode: "1" };
    const issue = {
      row: 3,
      code: "BSBIO",
      message: "Programme code already exists.",
      existingCode: true,
    };
    request
      .mockResolvedValueOnce(templates)
      .mockResolvedValueOnce({ ...preview, errors: [issue] })
      .mockResolvedValueOnce({ ...preview, skipped: [issue] })
      .mockResolvedValueOnce({ ...preview, mode: "APPLY", skipped: [issue] });
    confirmAction.mockResolvedValue(true);
    const w = render();
    await flushPromises();
    for (const label of [
      "ownerCode",
      "typeCode",
      "levelCode",
      "programmeTypes",
      "programmeLevels",
      "academicUnits",
      "Back to Programmes",
      "legacyProgrammeCode",
      "leave its cells blank",
      "12 characters",
      "5 characters",
    ])
      expect(w.text()).toContain(label);
    expect(w.text()).not.toContain("Expired");
    expect(decodeURIComponent(w.get('a[download="programmes.csv"]').attributes("href")!)).toContain(
      "code,name\r\n,\r\n",
    );
    await file(w);
    for (const label of ["Preview file", "Skip existing codes", "Import records"]) {
      await button(w, label).trigger("click");
      await flushPromises();
    }
    for (const call of request.mock.calls.slice(1)) {
      expect(call[1].retry).toBe(0);
      if (call[1].body) {
        expect(call[0]).toBe(jobsPath + "/programmes");
        expect(call[1].body.has("scopeId")).toBe(false);
        expect(call[1].body.has("skipExistingCodes")).toBe(false);
      }
    }
    expect(request.mock.calls.at(-2)![0]).toMatch(/\/skip$/);
    expect(request.mock.calls.at(-1)![0]).toContain("/apply?expectedDigest=123");
    expect(w.text()).toContain("Import complete");
  });
  it("keeps the selected department fixed even if the owner-code flag is present", async () => {
    routeQuery = { dataset: "programmes", byOwnerCode: "1", unitId: "bio", from: "programmes" };
    request
      .mockResolvedValueOnce(templates)
      .mockResolvedValueOnce({ items: programmeOverview.academicUnits, totalElements: 1 })
      .mockResolvedValueOnce(preview);
    const w = render();
    await flushPromises();
    expect(w.text()).toContain("ownerCode=BIO");
    expect(w.text()).toContain("12 characters");
    expect(w.text()).toContain("programmeTypes");
    await file(w);
    await button(w, "Preview file").trigger("click");
    await flushPromises();
    expect(request.mock.calls[2]![1].body.get("scopeId")).toBe("bio");
  });

  it("keeps direct visits from opening a universal importer", async () => {
    request.mockResolvedValue(templates);
    const w = render();
    await flushPromises();
    expect(w.find("select").exists()).toBe(false);
    expect(w.find("input").exists()).toBe(false);
    expect(request).not.toHaveBeenCalled();
    expect(w.text()).toContain("Open the register");
  });

  it("requires a parent or owner for departmental datasets", async () => {
    routeQuery = { dataset: "modules" };
    request.mockResolvedValue(templates);
    const w = render();
    await flushPromises();
    expect(w.find("input").exists()).toBe(false);
    expect(request).not.toHaveBeenCalled();
  });

  it("previews and applies a top-level unit file with the same root scope and digest", async () => {
    routeQuery = { dataset: "units", root: "1" };
    request
      .mockResolvedValueOnce(templates)
      .mockResolvedValueOnce(preview)
      .mockResolvedValueOnce({ ...preview, mode: "APPLY" });
    const w = render();
    await flushPromises();
    expect(w.get("a[download='units.xlsx']").attributes("href")).toBe(
      "/mhare/staff/academic-import-templates/units.xlsx",
    );
    expect(button(w, "Preview file").attributes("disabled")).toBeDefined();
    await file(w);
    await button(w, "Preview file").trigger("click");
    await flushPromises();
    expect(w.text()).toContain("No records were saved");
    expect(w.text()).toContain("Alpha");
    expect(request.mock.calls[1]?.[0]).toBe(jobsPath + "/units");
    expect(request.mock.calls[1]?.[1]?.body.get("rootOnly")).toBe("true");
    confirmAction.mockResolvedValueOnce(false);
    await button(w, "Import records").trigger("click");
    await flushPromises();
    expect(request).toHaveBeenCalledTimes(2);
    confirmAction.mockResolvedValueOnce(true);
    await button(w, "Import records").trigger("click");
    await flushPromises();
    expect(w.text()).toContain("Import complete");
    expect(request.mock.calls[2]?.[0]).toContain("/apply?expectedDigest=123");
    expect(request.mock.calls[2]?.[1]?.body).toBeUndefined();
    expect(w.findAll("button").some((b) => b.text() === "Import records")).toBe(false);
  });
  it("keeps a scoped import on the requested dataset and sends the same scope to preview and apply", async () => {
    routeQuery = { dataset: "modules", unitId: "computing" };
    request
      .mockResolvedValueOnce(templates)
      .mockResolvedValueOnce({
        totalElements: 1,
        items: [{ id: "computing", code: "COMP", name: "Computing", parentId: null }],
      })
      .mockResolvedValueOnce(preview)
      .mockResolvedValueOnce({ ...preview, mode: "APPLY" });
    const w = render();
    await flushPromises();
    expect(w.text()).toContain("COMP");
    expect(w.find("select").exists()).toBe(false);
    await file(w);
    await button(w, "Preview file").trigger("click");
    await flushPromises();
    expect(request.mock.calls[2]?.[0]).toBe(jobsPath + "/modules");
    expect(request.mock.calls[2]?.[1]?.body.get("scopeId")).toBe("computing");
    confirmAction.mockResolvedValueOnce(true);
    await button(w, "Import records").trigger("click");
    await flushPromises();
    expect(request.mock.calls[3]?.[0]).toContain("/apply?expectedDigest=123");
    expect(request.mock.calls[3]?.[1]?.body).toBeUndefined();
  });
  it("clears stale previews after a changed file or failed validation", async () => {
    routeQuery = { dataset: "units", root: "1" };
    request
      .mockResolvedValueOnce(templates)
      .mockResolvedValueOnce(preview)
      .mockRejectedValueOnce(new Error("Row 2: unknown owner"));
    const w = render();
    await flushPromises();
    await file(w);
    await button(w, "Preview file").trigger("click");
    await flushPromises();
    await file(w);
    expect(w.text()).not.toContain("Preview complete");
    await button(w, "Preview file").trigger("click");
    await flushPromises();
    expect(w.get("[role=alert]").text()).toContain("unknown owner");
    await file(w, null);
    expect(w.find("[role=alert]").exists()).toBe(false);
  });
  it.each([
    { name: "catalogue.pdf", bytes: 4, error: "Choose a CSV or Excel (.xlsx) file." },
    {
      name: "catalogue.xlsx",
      bytes: 512 * 1024 + 1,
      error: "Choose a file no larger than 512 KiB.",
    },
  ])(
    "rejects $name before preview and clears the previous selection",
    async ({ name, bytes, error }) => {
      routeQuery = { dataset: "units", root: "1" };
      request.mockResolvedValueOnce(templates).mockResolvedValueOnce(preview);
      const w = render();
      await flushPromises();
      await file(w);
      await button(w, "Preview file").trigger("click");
      await flushPromises();
      expect(w.text()).toContain("Preview complete");

      await file(w, new File([new Uint8Array(bytes)], name));
      expect(w.get("[role=alert]").text()).toBe(error);
      expect(w.text()).not.toContain("Preview complete");
      expect(button(w, "Preview file").attributes("disabled")).toBeDefined();
      expect(request).toHaveBeenCalledTimes(2);

      await file(w, new File(["sample"], "catalogue.XLSX"));
      expect(w.find("[role=alert]").exists()).toBe(false);
      expect(button(w, "Preview file").attributes("disabled")).toBeUndefined();
    },
  );

  it("shows preview progress and keeps the selected file fixed until preview finishes", async () => {
    routeQuery = { dataset: "units", root: "1" };
    let finishPreview!: (value: typeof preview) => void;
    request.mockResolvedValueOnce(templates).mockImplementationOnce(
      () =>
        new Promise((resolve) => {
          finishPreview = resolve;
        }),
    );
    const w = render();
    await flushPromises();

    await file(w);
    await button(w, "Preview file").trigger("click");
    expect(button(w, "Preview file").attributes("aria-busy")).toBe("true");
    expect(w.get("input[type=file]").attributes("disabled")).toBeDefined();
    await file(w, new File(["replacement"], "replacement.csv"));
    finishPreview(preview);
    await flushPromises();

    expect(button(w, "Preview file").attributes("aria-busy")).toBe("false");
    expect(w.text()).toContain("Preview complete");
    expect(request.mock.calls[1]?.[1]?.body.get("file").name).toBe("units.csv");
  });

  it("recovers from template lookup failure and explains missing permissions", async () => {
    routeQuery = { dataset: "units", root: "1" };
    request
      .mockRejectedValueOnce(new Error("Service unavailable"))
      .mockResolvedValueOnce(templates);
    hasPermission.mockReturnValue(false);
    const w = render();
    await flushPromises();
    expect(w.text()).toContain("Service unavailable");
    await button(w, "Reload templates").trigger("click");
    await flushPromises();
    expect(w.text()).toContain("unavailable for your staff role");
    expect(w.find("input").exists()).toBe(false);
  });
});
