// Author: Tinashe K
import { mount, flushPromises } from "@vue/test-utils";
import { computed, defineComponent, h, ref, useSlots, watch } from "vue";
import { beforeEach, expect, it, vi } from "vitest";
import EmhareCompactRecordLink from "../../components/domain/EmhareCompactRecordLink.vue";
import EmharePaginatedTable from "../../components/tables/EmharePaginatedTable.vue";

const rows = [{ id: "record-1", name: "First programme" }];
const cell = {
  row: { original: rows[0] },
  getContext: () => ({ value: rows[0]!.name }),
  column: { columnDef: { cell: ({ value }: { value: string }) => h("strong", value) } },
};
const Table = defineComponent({
  props: ["data", "columns"],
  setup(props, { slots }) {
    return () =>
      h("div", [
        h("span", { "data-first": "" }, props.data?.[0]?.name),
        slots["name-header"]?.({}),
        slots["code-header"]?.({}),
        slots["name-cell"]?.({ ...cell.getContext(), cell, row: cell.row }) ??
          h("strong", cell.getContext().value),
        slots["actions-cell"]?.({ row: cell.row }),
      ]);
  },
});

beforeEach(() => {
  vi.stubGlobal("computed", computed);
  vi.stubGlobal("ref", ref);
  vi.stubGlobal("useSlots", useSlots);
  vi.stubGlobal("watch", watch);
});

function render(props = {}, customCell = false) {
  return mount(EmharePaginatedTable, {
    props: { data: rows, ...props },
    slots: {
      "actions-cell": () => h("button", "Existing action"),
      ...(customCell ? { "name-cell": () => h("em", "Existing formatted name") } : {}),
    },
    global: {
      stubs: {
        UTable: Table,
        UPagination: true,
        USelect: true,
        UIcon: true,
        UPopover: { template: '<div><slot/><slot name="content"/></div>' },
        EmhareCompactRecordLink,
        NuxtLink: { props: ["to"], template: '<a :href="to"><slot /></a>' },
      },
    },
  });
}

it("adds a link only to explicitly registered tables and keeps the default cell rendering", () => {
  expect(render().find("a").exists()).toBe(false);
  const table = render({ recordKind: "programmes", recordColumn: "name" });
  expect(table.get("a strong").text()).toBe(rows[0]!.name);
  expect(table.get("a").attributes("href")).toBe(
    "/operations/register-records/programmes/record-1",
  );
  expect(table.get("button").text()).toBe("Existing action");
});

it("preserves a customized register cell and adds its record link", () => {
  const table = render({ recordKind: "programmes", recordColumn: "name" }, true);
  expect(table.get("a em").text()).toBe("Existing formatted name");
  expect(table.findAll("a")).toHaveLength(1);
});

it("shows pagination only when the register contains records", async () => {
  const table = render({ data: [] });
  expect(table.find("[data-emhare-pagination]").exists()).toBe(false);
  await table.setProps({ data: rows });
  expect(table.get("[data-emhare-pagination]").text()).toContain("1–1 of 1");
  await table.setProps({ manualPagination: true, data: [], totalRecords: 20, page: 2 });
  expect(table.find("[data-emhare-pagination]").exists()).toBe(true);
});

it("does not create a link without a persisted record ID", () => {
  const link = mount(EmhareCompactRecordLink, { props: { kind: "programmes" } });
  expect(link.find("a").exists()).toBe(false);
});

it("provides an accessible text link when a standalone record has no display slot", () => {
  const link = mount(EmhareCompactRecordLink, {
    props: { kind: "programmes", recordId: "id" },
    global: { stubs: { NuxtLink: { props: ["to"], template: '<a :href="to"><slot /></a>' } } },
  });
  expect(link.get("a").text()).toBe("View record");
});

it("filters and sorts before paging, restores source order and supports resizing", async () => {
  const data = Array.from({ length: 30 }, (_, i) => ({
    id: String(i),
    name: "Unit " + (i + 1),
    code: i,
  }));
  const table = render({
    columns: [
      { accessorKey: "name", header: "Unit" },
      { accessorKey: "code", header: "Code" },
      { id: "actions", header: "Actions" },
    ],
    data,
  });
  expect(table.text()).toContain("1–25 of 30");
  await table.get('[aria-label="Sort by Unit"]').trigger("click");
  expect(table.get("[data-first]").text()).toBe("Unit 1");
  await table.get('[aria-label="Sort by Unit"]').trigger("click");
  expect(table.get("[data-first]").text()).toBe("Unit 30");
  await table.get('[aria-label="Sort by Unit"]').trigger("click");
  expect(table.get("[data-first]").text()).toBe("Unit 1");
  await table.get('[aria-label="Filter Unit"]').trigger("click");
  await table.get('input[aria-label="Filter Unit"]').setValue("UNIT 29");
  expect(table.text()).toContain("1–1 of 1");
  expect(table.get("[data-first]").text()).toBe("Unit 29");
  await table.get('input[aria-label="Filter Unit"]').trigger("keydown.esc");
  expect(table.text()).toContain("1–25 of 30");
  const handle = table.get('[aria-label="Resize Unit"]');
  await handle.trigger("keydown.right");
  expect(handle.attributes("aria-valuenow")).toBe("176");
  await handle.trigger("keydown.left");
  await handle.trigger("dblclick");
  expect(handle.attributes("aria-valuenow")).toBe("152");
  await table.setProps({ manualPagination: true, totalRecords: 30 });
  expect(table.find('[aria-label="Sort by Unit"]').exists()).toBe(false);
});

it("emits column queries without filtering just the server page", async () => {
  const table = render({
    columns: [{ accessorKey: "name", header: "Name" }],
    manualPagination: true,
    serverColumns: true,
    page: 2,
    totalRecords: 52,
  });
  await table.get('[aria-label="Sort by Name"]').trigger("click");
  await table.get('[aria-label="Filter Name"]').trigger("click");
  await table.get('input[aria-label="Filter Name"]').setValue("other page");
  expect(table.emitted("update:columnsQuery")?.at(-1)).toEqual([
    { filters: [{ key: "name", value: "other page" }], sort: [{ key: "name", direction: "asc" }] },
  ]);
  expect(table.emitted("update:page")?.at(-1)).toEqual([1]);
  expect(table.get("[data-first]").text()).toBe("First programme");
});

it("issues a single bounded request per query, including on a short first page", async () => {
  vi.useFakeTimers();
  try {
    const loadPage = vi
      .fn()
      .mockResolvedValueOnce({ items: [{ name: "Unit 26" }], totalElements: 104 })
      .mockResolvedValueOnce({ items: [{ name: "Unit 104" }], totalElements: 1 })
      .mockResolvedValueOnce({ items: [], totalElements: 0 })
      .mockRejectedValueOnce(new Error("offline"))
      .mockResolvedValueOnce({ items: [{ name: "Unit 103" }], totalElements: 1 });
    const table = render({
      columns: [{ accessorKey: "name", header: "Name" }],
      totalRecords: 104,
      loadPage,
    });
    expect(loadPage).not.toHaveBeenCalled();
    table.findComponent({ name: "UPagination" }).vm.$emit("update:page", 2);
    await flushPromises();
    expect(table.get("[data-first]").text()).toBe("Unit 26");
    expect(loadPage).toHaveBeenCalledWith(1, 25, {});
    await table.get('[aria-label="Filter Name"]').trigger("click");
    const filter = table.get('[aria-label="Filter Name"]:is(input)');
    await filter.setValue("unit 10");
    await filter.setValue("unit 104");
    await vi.advanceTimersByTimeAsync(300);
    expect(loadPage).toHaveBeenCalledTimes(2);
    expect(loadPage).toHaveBeenLastCalledWith(0, 25, { "filter.name": "unit 104" });
    expect(table.text()).toContain("1–1 of 1");
    expect(table.get("[data-first]").text()).toBe("Unit 104");
    await table.get('[aria-label="Search register"]').setValue("abc");
    await vi.advanceTimersByTimeAsync(300);
    expect(loadPage).toHaveBeenLastCalledWith(0, 25, { "filter.name": "unit 104", search: "abc" });
    expect(table.find("[data-emhare-pagination]").exists()).toBe(false);
    await table.get('[aria-label="Sort by Name"]').trigger("click");
    await flushPromises();
    expect(table.get('[role="alert"]').text()).toContain("could not be loaded");
    await table.get('[role="alert"] button').trigger("click");
    await flushPromises();
    expect(loadPage).toHaveBeenLastCalledWith(0, 25, {
      "filter.name": "unit 104",
      search: "abc",
      sort: "name",
      direction: "asc",
    });
    expect(table.get("[data-first]").text()).toBe("Unit 103");
  } finally {
    vi.useRealTimers();
  }
});

it("discards a superseded sort response", async () => {
  let finish!: (rows: unknown) => void;
  const loadPage = vi
    .fn()
    .mockReturnValueOnce(
      new Promise((resolve) => {
        finish = resolve;
      }),
    )
    .mockResolvedValueOnce({ items: [{ name: "Latest" }], totalElements: 1 });
  const table = render({
    columns: [{ accessorKey: "name", header: "Name" }],
    loadPage,
    totalRecords: 1,
  });
  const sort = table.get('[aria-label="Sort by Name"]');
  await sort.trigger("click");
  await sort.trigger("click");
  await flushPromises();
  finish({ items: [], totalElements: 0 });
  await flushPromises();
  expect(table.get("[data-first]").text()).toBe("Latest");
  await sort.trigger("click");
  expect(table.get("[data-first]").text()).toBe("First programme");
});

it("keeps a short register free of redundant paging controls", async () => {
  const table = render();
  expect(table.text()).not.toContain("Page 1 of 1");
  expect(table.find("u-pagination-stub").exists()).toBe(false);
  expect(table.find('[aria-label="Rows per page"]').exists()).toBe(false);
  await table.setProps({ manualPagination: true, totalRecords: 901 });
  expect(table.find("u-pagination-stub").exists()).toBe(true);
  expect(table.find('[aria-label="Rows per page"]').exists()).toBe(true);
});

it("keeps header words intact while allowing long record values to wrap", () => {
  const table = render({ columns: [{ accessorKey: "name", header: "Status" }] });
  const [column] = table.getComponent(Table).props("columns");
  expect(column.meta.style.th.overflowWrap).toBe("normal");
  expect(column.meta.style.td.overflowWrap).toBe("break-word");
});

it("adds related fields and keeps action columns when hiding a regular column", async () => {
  const table = render({
    columns: [
      { accessorKey: "name", header: "Name" },
      { accessorKey: "code", header: "Code" },
      { id: "actions", header: "Actions" },
    ],
    data: [{ name: "One", code: "1", intake: { name: "August" } }],
  });
  await table.get('input[aria-label="Intake name"]').setValue(true);
  await table.get('input[aria-label="Code"]').setValue(false);
  const cols = table.getComponent(Table).props("columns");
  expect(cols.map((column: any) => column.header)).toEqual(["Name", "Intake name", "Actions"]);
  expect(cols[1].cell({ row: { original: { intake: { name: "August" } } } })).toBe("August");
});

it("clears sorting and filters only when their fields are removed", async () => {
  const table = render({
    columns: [
      { accessorKey: "name", header: "Name" },
      { accessorKey: "code", header: "Code" },
    ],
    manualPagination: true,
    serverColumns: true,
  });
  await table.get('[aria-label="Sort by Name"]').trigger("click");
  await table.get('[aria-label="Filter Code"]').trigger("click");
  await table.get('input[aria-label="Filter Code"]').setValue("B");
  await table.get('input[aria-label="Name"]').setValue(false);
  expect(table.emitted("update:columnsQuery")?.at(-1)).toEqual([
    { sort: [], filters: [{ key: "code", value: "B" }] },
  ]);
  await table.get('input[aria-label="Name"]').setValue(true);
  await table.get('input[aria-label="Code"]').setValue(false);
  expect(table.emitted("update:columnsQuery")?.at(-1)).toEqual([{ sort: [], filters: [] }]);
});
