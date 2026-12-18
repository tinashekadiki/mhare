// Author: Tinashe K
import { mount, flushPromises } from "@vue/test-utils";
import { computed, ref, onMounted } from "vue";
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
        UDashboardPanel: { template: "<main><slot name='header'/><slot name='body'/></main>" },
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
      .mockResolvedValueOnce(programmeOverview)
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
      "BD",
      "Bachelor",
      "UG",
      "Undergraduate",
      "BIO",
      "Biology",
      "Back to Programmes",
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
    for (const call of request.mock.calls.slice(2)) {
      expect(call[0]).toBe("/api/academic/catalogue-imports/programmes");
      expect(call[1].body.has("scopeId")).toBe(false);
    }
    expect(request.mock.calls[4]![1].body.get("skipExistingCodes")).toBe("true");
    expect(w.text()).toContain("Import complete");
  });
  it("keeps the selected department fixed even if the owner-code flag is present", async () => {
    routeQuery = { dataset: "programmes", byOwnerCode: "1", unitId: "bio", from: "programmes" };
    request
      .mockResolvedValueOnce(templates)
      .mockResolvedValueOnce(programmeOverview)
      .mockResolvedValueOnce(preview);
    const w = render();
    await flushPromises();
    expect(w.text()).toContain("ownerCode=BIO");
    expect(w.text()).toContain("BD");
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
        academicUnits: [{ id: "computing", code: "COMP", name: "Computing", parentId: null }],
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
