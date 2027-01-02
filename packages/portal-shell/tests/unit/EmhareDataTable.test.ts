// Author: Tinashe K
import { mount, type VueWrapper } from "@vue/test-utils";
import { computed, defineComponent, reactive, ref } from "vue";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import EmhareCompactRecordLink from "../../components/domain/EmhareCompactRecordLink.vue";
import EmhareDataTable from "../../components/tables/EmhareDataTable.vue";
import type { EmhareDataTableState } from "../../types/emhare-ui";

const Button = defineComponent({
  props: ["label"],
  template: '<button type="button">{{ label }}<slot /></button>',
});
const Input = defineComponent({
  props: ["modelValue"],
  emits: ["update:modelValue"],
  template:
    '<input :value="modelValue" @input="$emit(\'update:modelValue\', $event.target.value)" />',
});
const Checkbox = defineComponent({
  props: ["modelValue"],
  emits: ["update:modelValue"],
  template:
    '<input type="checkbox" :checked="modelValue" @change="$emit(\'update:modelValue\', $event.target.checked)" />',
});
const Dropdown = defineComponent({
  props: ["items"],
  template:
    '<section class="menu"><slot /><button v-for="item in items" :key="item.label" type="button" @click="item.onSelect()">{{ item.label }}</button></section>',
});
const Select = defineComponent({
  props: ["modelValue", "items"],
  emits: ["update:modelValue"],
  template:
    '<select :value="modelValue" @change="$emit(\'update:modelValue\', $event.target.value)"><option v-for="item in items" :key="item.value" :value="item.value">{{ item.label }}</option></select>',
});
const rows = [
  { id: "first", name: "Alice", credits: 12, notes: "Reviewed" },
  { id: "second", name: "Brian", credits: 18, notes: "Pending" },
];
const columns = [
  { key: "name", label: "Student", sortable: true, frozen: true },
  { key: "credits", label: "Credits", total: true, align: "right" as const },
  { key: "notes", label: "Notes", hidden: true, editable: true, align: "center" as const },
];
let wrapper: VueWrapper;

function render(props: Record<string, unknown> = {}) {
  wrapper = mount(EmhareDataTable, {
    props: {
      columns,
      rows,
      selectable: true,
      total: 26,
      state: { page: 3, pageSize: 10 },
      ...props,
    },
    global: {
      stubs: {
        EmhareTableReport: true,
        UButton: Button,
        UTooltip: { template: "<slot />" },
        EmhareCompactRecordLink,
        NuxtLink: { props: ["to"], template: '<a :href="to"><slot /></a>' },
        EmhareGuidedActionButton: Button,
        UInput: Input,
        UCheckbox: Checkbox,
        UDropdownMenu: Dropdown,
        USelect: Select,
        UPagination: true,
        UIcon: true,
        UPopover: { template: '<div><slot/><slot name="content"/></div>' },
        USkeleton: true,
        UAlert: defineComponent({
          props: ["title", "description"],
          template: '<aside role="alert">{{ title }} {{ description }}</aside>',
        }),
      },
    },
  });
  return wrapper;
}

function latestState() {
  return wrapper.emitted("update:state")!.at(-1)![0] as EmhareDataTableState;
}

function menu(label: string) {
  return wrapper.findAll(".menu").find((item) => item.find("button").text() === label)!;
}

async function choose(menuLabel: string, itemLabel: string) {
  if (menuLabel === "Columns") {
    await wrapper.get('input[aria-label="' + itemLabel + '"]').trigger("change");
    return;
  }
  await menu(menuLabel)
    .findAll("button")
    .find((item) => item.text() === itemLabel)!
    .trigger("click");
}

beforeEach(() => {
  vi.stubGlobal("computed", computed);
  vi.stubGlobal("reactive", reactive);
  vi.stubGlobal("ref", ref);
});
afterEach(() => {
  wrapper?.unmount();
  vi.unstubAllGlobals();
});

describe("shared operational data table", () => {
  it("keeps selection accessible when a filter removes all rows", async () => {
    render({ rows: [], total: 0 });
    expect(wrapper.find("[data-emhare-pagination]").exists()).toBe(false);
    await wrapper.setProps({ state: { page: 1, pageSize: 10, selectedKeys: ["first"] } });
    expect(wrapper.get("[data-emhare-pagination]").text()).toContain("1 selected");
  });

  it("passes register scope and active column criteria to the shared report generator", () => {
    const view = render({
      report: "users",
      reportFilters: { active: true },
      state: {
        page: 3,
        pageSize: 10,
        search: "Ada",
        filters: [{ key: "name", value: "Lovelace" }],
      },
    });
    expect(view.getComponent({ name: "EmhareTableReport" }).props()).toMatchObject({
      resource: "users",
      total: 26,
      criteria: { active: true, search: "Ada", "filter.name": "Lovelace" },
    });
  });
  it("shows default columns, totals and server pagination without exposing hidden fields", () => {
    render();
    expect(wrapper.findAll("thead th").map((item) => item.text())).toEqual([
      "",
      "Student",
      "Credits",
    ]);
    expect(wrapper.get("tbody").text()).toContain("Alice");
    expect(wrapper.get("tbody").text()).not.toContain("Reviewed");
    expect(wrapper.get("tfoot").text()).toContain("30");
    expect(wrapper.get("[data-emhare-pagination]").text()).toContain("26 total · Page 3 of 3");
  });

  it("adds record links inside the existing column without changing columns or row identity", () => {
    render({ recordKind: "students", recordColumn: "name" });
    const cells = wrapper.findAll("tbody tr").map((row) => row.findAll("td"));
    expect(cells.map((row) => row.length)).toEqual([3, 3]);
    expect(cells.map((row) => row[1]!.get("a").text())).toEqual(["Alice", "Brian"]);
    expect(cells.map((row) => row[1]!.get("a").attributes("href"))).toEqual([
      "/operations/register-records/students/first",
      "/operations/register-records/students/second",
    ]);
  });

  it("resets pagination for search and page-size changes while preserving filters and selection", async () => {
    const state = {
      page: 3,
      pageSize: 10,
      selectedKeys: ["first"],
      filters: [{ key: "status", value: "ACTIVE" }],
    };
    render({ state });
    await wrapper.get('input[placeholder="Search"]').setValue("Alice");
    expect(latestState()).toEqual({ ...state, search: "Alice", page: 1 });
    await wrapper.get('select[aria-label="Rows per page"]').setValue("25");
    expect(latestState()).toEqual({ ...state, page: 1, pageSize: 25 });
    wrapper.findComponent({ name: "UPagination" }).vm.$emit("update:page", 2);
    expect(latestState()).toEqual({ ...state, page: 2 });
    wrapper.findAllComponents(Input)[0]!.vm.$emit("update:modelValue", null);
    expect(latestState().search).toBe("");
  });

  it("toggles sortable columns in both directions and ignores non-sortable headers", async () => {
    render();
    const headers = wrapper.findAll("thead button:first-child");
    await headers[1]!.trigger("click");
    expect(wrapper.emitted("update:state")).toBeUndefined();
    await headers[0]!.trigger("click");
    expect(latestState().sort).toEqual([{ key: "name", direction: "asc" }]);
    await wrapper.setProps({ state: latestState() });
    expect(wrapper.get("thead").findComponent({ name: "UIcon" }).attributes("name")).toBe(
      "i-lucide-arrow-up",
    );
    await headers[0]!.trigger("click");
    expect(latestState().sort).toEqual([{ key: "name", direction: "desc" }]);
    await wrapper.setProps({ state: latestState() });
    expect(wrapper.get("thead").findComponent({ name: "UIcon" }).attributes("name")).toBe(
      "i-lucide-arrow-down",
    );
    await headers[0]!.trigger("click");
    expect(latestState().sort).toEqual([{ key: "name", direction: "asc" }]);
  });

  it("changes column visibility and emits independent draft cell edits", async () => {
    render();
    await choose("Columns", "Notes");
    expect(latestState().visibleColumns).toEqual(["name", "credits", "notes"]);
    await wrapper.setProps({ state: latestState() });
    const edits = wrapper.findAll("tbody input:not([type=checkbox])");
    await edits[0]!.setValue("Evidence verified");
    await edits[1]!.setValue("Awaiting transcript");
    await edits[0]!.setValue("");
    expect(wrapper.emitted("inline-edit")).toEqual([
      [{ row: rows[0], key: "notes", value: "Evidence verified" }],
      [{ row: rows[1], key: "notes", value: "Awaiting transcript" }],
      [{ row: rows[0], key: "notes", value: "" }],
    ]);
    expect((edits[0]!.element as HTMLInputElement).value).toBe("");
    expect(rows[0]!.notes).toBe("Reviewed");
    await choose("Columns", "Credits");
    await wrapper.setProps({ state: latestState() });
    expect(wrapper.find("tfoot").exists()).toBe(false);
  });

  it("selects and deselects individual rows without dropping off-page selection", async () => {
    render({ state: { page: 1, pageSize: 10, selectedKeys: ["off-page"] } });
    const first = wrapper.findAll('input[aria-label="Select row"]')[0]!;
    await first.setValue(true);
    expect(latestState().selectedKeys).toEqual(["off-page", "first"]);
    await wrapper.setProps({ state: latestState() });
    await first.setValue(false);
    expect(latestState().selectedKeys).toEqual(["off-page"]);
  });

  it("selects only the current page and sends only loaded selected rows to bulk actions", async () => {
    const action = { id: "review", label: "Review selected" };
    render({
      state: { page: 1, pageSize: 10, selectedKeys: ["off-page", "first"] },
      bulkActions: [action],
    });
    await wrapper.get('input[aria-label="Select all rows"]').setValue(true);
    expect(latestState().selectedKeys).toEqual(["off-page", "first", "second"]);
    await wrapper.setProps({ state: latestState() });
    await choose("Bulk actions", "Review selected");
    expect(wrapper.emitted("bulk-action")).toEqual([[{ action, selectedRows: rows }]]);
    await wrapper.get('input[aria-label="Select all rows"]').setValue(false);
    expect(latestState().selectedKeys).toEqual(["off-page"]);
  });

  it("emits saved views, current view, all export formats and the chosen row action", async () => {
    const view = { id: "active", label: "Active students", state: { page: 1, pageSize: 25 } };
    const action = { id: "open", label: "Open student", tone: "primary" };
    render({
      savedViews: [view],
      rowActions: [action],
      exportOptions: [
        { id: "csv", label: "CSV", icon: "i-lucide-file-down" },
        { id: "excel", label: "Excel", icon: "i-lucide-file-spreadsheet" },
        { id: "pdf", label: "PDF", icon: "i-lucide-file-text" },
        { id: "print", label: "Print", icon: "i-lucide-printer" },
      ],
    });
    await choose("Views", "Active students");
    await choose("Views", "Save current view");
    expect(wrapper.emitted("saved-view-apply")).toEqual([[view]]);
    expect(wrapper.emitted("saved-view-create")).toEqual([[{ page: 3, pageSize: 10 }]]);
    for (const label of ["CSV", "Excel", "PDF", "Print"]) await choose("Export", label);
    expect(wrapper.emitted("export")!.map((event) => (event[0] as { id: string }).id)).toEqual([
      "csv",
      "excel",
      "pdf",
      "print",
    ]);
    await wrapper.findAll('tbody button[aria-label="Open student"]')[1]!.trigger("click");
    expect(wrapper.emitted("row-action")).toEqual([[{ action, row: rows[1] }]]);
  });

  it("expands and collapses the chosen custom-key row", async () => {
    render({ expandable: true, rowKey: "name" });
    await wrapper.findAll('button[aria-label="Expand row"]')[1]!.trigger("click");
    expect(wrapper.get("pre").text()).toContain("Brian");
    expect(wrapper.get("pre").text()).not.toContain("Alice");
    await wrapper.get('button[aria-label="Collapse row"]').trigger("click");
    expect(wrapper.find("pre").exists()).toBe(false);
  });

  it("ignores missing and nonnumeric totals and displays loading, error and empty states", async () => {
    render({
      rows: [...rows, { id: "missing" }, { id: "invalid", credits: "not rated" }],
      loading: true,
      error: "Service unavailable",
    });
    expect(wrapper.findAllComponents({ name: "USkeleton" })).toHaveLength(5);
    expect(wrapper.get('[role="alert"]').text()).toContain("Service unavailable");
    expect(wrapper.get("tfoot").text()).toContain("30");
    await wrapper.setProps({
      rows: [],
      total: 0,
      loading: false,
      error: undefined,
      state: { page: 1, pageSize: 10, visibleColumns: [] },
    });
    expect(wrapper.text()).toContain("No records found");
    expect(wrapper.find("[data-emhare-pagination]").exists()).toBe(false);
    expect(
      (wrapper.get('input[aria-label="Select all rows"]').element as HTMLInputElement).checked,
    ).toBe(false);
    expect(wrapper.find('[role="alert"]').exists()).toBe(false);
  });
});

it("clears column filters on removal, keeps other filters, and resizes only the selected column", async () => {
  const table = render({
    state: { page: 2, pageSize: 25, filters: [{ key: "credits", value: 18 }] },
  });
  await table.get('[aria-label="Filter Student"]').trigger("click");
  await table.get('input[aria-label="Filter Student"]').setValue("Alice");
  expect(latestState()).toMatchObject({
    page: 1,
    filters: [
      { key: "credits", value: 18 },
      { key: "name", value: "Alice" },
    ],
  });
  await table.setProps({ state: latestState() });
  await table.get('[aria-label="Clear filter for Student"]').trigger("click");
  expect(latestState().filters).toEqual([{ key: "credits", value: 18 }]);
  await choose("Columns", "Student");
  expect(latestState().filters).toEqual([{ key: "credits", value: 18 }]);
  await table.setProps({ state: latestState() });
  expect(table.find('[aria-label="Resize Student"]').exists()).toBe(false);
  await choose("Columns", "Student");
  await table.setProps({ state: latestState() });
  const handle = table.get('[aria-label="Resize Student"]');
  const element = handle.element as HTMLElement;
  element.setPointerCapture = vi.fn();
  const header = element.closest("th")!;
  vi.spyOn(header, "getBoundingClientRect").mockReturnValue({ width: 180 } as DOMRect);
  await handle.trigger("pointermove", { clientX: 190 });
  await handle.trigger("pointerdown", { clientX: 180, pointerId: 1 });
  await handle.trigger("pointermove", { clientX: 260 });
  expect(header.style.width).toBe("260px");
  expect(table.findAll("tbody td")[1]?.attributes("style")).toContain("260px");
  await handle.trigger("pointermove", { clientX: 1400 });
  expect(header.style.width).toBe("1200px");
  await handle.trigger("lostpointercapture");
  await handle.trigger("pointermove", { clientX: 200 });
  expect(header.style.width).toBe("1200px");
  await handle.trigger("keydown.home");
  expect(header.style.width).toBe("");
});

it("only offers configured actions and useful paging controls on a short list", () => {
  render({ selectable: false, total: 2, state: { page: 1, pageSize: 25 } });
  expect(wrapper.text()).toContain("Columns");
  expect(wrapper.text()).not.toMatch(/Bulk actions|Views|Export|0 selected|Page 1 of 1/);
  expect(wrapper.find('table input[type="checkbox"]').exists()).toBe(false);
  expect(wrapper.find('select[aria-label="Rows per page"]').exists()).toBe(false);
  expect(wrapper.find("u-pagination-stub").exists()).toBe(false);
  expect(wrapper.get("tfoot").text()).toContain("30");
});

it("leaves three actions inline and moves extras into a labelled menu", async () => {
  const actions = ["Edit", "Review", "Archive", "Delete"].map((label) => ({
    id: label,
    label,
    icon: "i-lucide-pencil",
  }));
  const table = render({ rowActions: actions.slice(0, 3) });
  expect(table.findAll("tbody .menu")).toHaveLength(0);
  expect(table.findAll("tbody button[aria-label=Archive]")).toHaveLength(2);
  await table.setProps({ rowActions: actions });
  const more = table.findAll("tbody .menu")[0]!;
  expect(more.get("button").attributes("aria-label")).toBe("More actions");
  expect(
    more
      .findAll("button")
      .slice(1)
      .map((button) => button.text()),
  ).toEqual(["Archive", "Delete"]);
  await more.findAll("button")[2]!.trigger("click");
  expect(table.emitted("row-action")).toEqual([[{ action: actions[3], row: rows[0] }]]);
});

it("can show a field from a linked programme without a second register or extra rows", async () => {
  const table = render({ rows: [{ id: "x", name: "Student", programme: { code: "BSc" } }] });
  await choose("Columns", "Programme code");
  await table.setProps({ state: latestState() });
  expect(table.get("tbody").text()).toContain("BSc");
  expect(table.findAll("tbody tr")).toHaveLength(1);
});
