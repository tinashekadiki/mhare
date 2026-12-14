// Author: Tinashe K
import { mount } from "@vue/test-utils";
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
  setup(_, { slots }) {
    return () =>
      h("div", [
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
