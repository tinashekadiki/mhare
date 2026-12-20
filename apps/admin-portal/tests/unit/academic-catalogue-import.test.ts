// Author: Tinashe K
import { mount, flushPromises } from "@vue/test-utils";
import PaginatedTable from "../../../../packages/portal-shell/components/tables/EmharePaginatedTable.vue";
import { computed, ref, onMounted, watch, useSlots } from "vue";
import Collection from "../../../../packages/portal-shell/components/tables/EmharePaginatedCollection.vue";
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
function render() {
  return mount(Page, {
    global: {
      stubs: {
        EmhareRemoteSelect: { props: ["resource"], template: "<span>{{resource}}</span>" },
        UDashboardPanel: { template: "<main><slot name='header'/><slot name='body'/></main>" },
        EmharePaginatedCollection: Collection,
        EmharePaginatedTable: PaginatedTable,
        EmhareCompactRecordLink: { template: "<slot/>" },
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
      useEmhareApi: () => ({ request, errorMessage: (e: Error) => e.message }),
      useEmhareAuth: () => ({ hasPermission }),
      useEmhareConfirm: () => ({ confirmAction }),
    }))
      vi.stubGlobal(name, val);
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
    expect(request.mock.calls[2]?.[0]).toContain("programme-duration-corrections");
    expect(request.mock.calls[2]?.[1].body.get("expectedDigest")).toBe("123");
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
    const form = request.mock.calls[2]![1].body;
    expect(form.has("scopeId")).toBe(false);
    expect(form.get("skipExistingCodes")).toBe("true");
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
    expect(request.mock.calls[2]![1].body.get("skipExistingCodes")).toBe("true");
    await button(w, "Import records").trigger("click");
    await flushPromises();
    expect(request.mock.calls[3]![1].body.get("skipExistingCodes")).toBe("true");
    expect(request.mock.calls[3]![1].body.get("expectedDigest")).toBe("skip-preview");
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
    expect(w.text()).toContain("ERR26");
    expect(w.text()).not.toContain("SKIP26");
    await controls[1]!.get("button").trigger("click");
    expect(w.text()).toContain("SKIP26");
    await controls[2]!.get("button").trigger("click");
    expect(w.get("table").text()).toContain("OK26");
    expect(w.get("table").text()).not.toContain("OK0");
    expect(w.text()).toContain("26–27 of 27 records");
    await button(w, "Preview file").trigger("click");
    await flushPromises();
    expect(w.text()).toContain("OK0");
    expect(w.text()).not.toContain("OK26");
    await w.get("select").setValue("50");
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
      expect(call[0]).toBe("/api/academic/catalogue-imports/modules");
      expect(call[1].body.has("scopeId")).toBe(false);
    }
    expect(request.mock.calls[3]![1].body.has("skipExistingCodes")).toBe(false);
    expect(request.mock.calls[5]![1].body.get("skipExistingCodes")).toBe("true");
    expect(request.mock.calls[5]![1].body.get("expectedDigest")).toBe("123");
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
      expect(call[0]).toBe("/api/academic/catalogue-imports/programmes");
      expect(call[1].body.has("scopeId")).toBe(false);
    }
    expect(request.mock.calls[3]![1].body.get("skipExistingCodes")).toBe("true");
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
    expect(request.mock.calls[1]?.[1]?.body.get("mode")).toBe("PREVIEW");
    expect(request.mock.calls[1]?.[1]?.body.get("rootOnly")).toBe("true");
    confirmAction.mockResolvedValueOnce(false);
    await button(w, "Import records").trigger("click");
    await flushPromises();
    expect(request).toHaveBeenCalledTimes(2);
    confirmAction.mockResolvedValueOnce(true);
    await button(w, "Import records").trigger("click");
    await flushPromises();
    expect(w.text()).toContain("Import complete");
    expect(request.mock.calls[2]?.[1]?.body.get("expectedDigest")).toBe("123");
    expect(request.mock.calls[2]?.[1]?.body.get("rootOnly")).toBe("true");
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
    expect(request.mock.calls[2]?.[0]).toBe("/api/academic/catalogue-imports/modules");
    expect(request.mock.calls[2]?.[1]?.body.get("scopeId")).toBe("computing");
    confirmAction.mockResolvedValueOnce(true);
    await button(w, "Import records").trigger("click");
    await flushPromises();
    expect(request.mock.calls[3]?.[1]?.body.get("scopeId")).toBe("computing");
    expect(request.mock.calls[3]?.[1]?.body.get("expectedDigest")).toBe("123");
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
