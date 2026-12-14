// Author: Tinashe K
import { mount, flushPromises } from "@vue/test-utils";
import { computed, ref, onMounted } from "vue";
import { beforeEach, describe, expect, it, vi } from "vitest";
import Page from "../../pages/operations/catalogue-imports.vue";
let routeQuery: Record<string, string> = {};
const request = vi.fn(),
  confirmAction = vi.fn(),
  hasPermission = vi.fn();
const templates = ["units", "modules"].map((path) => ({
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
        UButton: {
          props: ["label", "disabled"],
          template: "<button :disabled='disabled'>{{label}}</button>",
        },
      },
    },
  });
}
type Wrapper = ReturnType<typeof render>;
function button(w: Wrapper, label: string) {
  return w.findAll("button").find((b) => b.text() === label)!;
}
async function file(w: Wrapper, present = true) {
  const field = w.get("input[type=file]");
  Object.defineProperty(field.element, "files", {
    configurable: true,
    value: present ? [new File(["sample"], "units.csv")] : [],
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
    await file(w, false);
    expect(w.find("[role=alert]").exists()).toBe(false);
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
