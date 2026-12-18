// Author: Tinashe K
import { expect, it } from "vitest";
import { tableRecords } from "../../utils/table-records";
it("sorts numbers numerically without mutating the source and combines filters", () => {
  const data = [
    { n: 10, label: "Biology", status: "INACTIVE" },
    { n: 1.5, label: "Biology", status: "ACTIVE" },
    { n: 2, label: null, status: "ACTIVE" },
  ];
  expect(
    tableRecords(data, { sort: [{ key: "n", direction: "asc" }] }).map((row) => row.n),
  ).toEqual([1.5, 2, 10]);
  expect(
    tableRecords(data, { sort: [{ key: "label", direction: "desc" }] }).at(-1)?.label,
  ).toBeNull();
  expect(
    tableRecords(data, {
      search: "  bio ",
      filters: [
        { key: "status", value: "active" },
        { key: "n", value: 1.5 },
      ],
    }),
  ).toEqual([data[1]]);
  expect(tableRecords(data, { filters: [{ key: "status", value: "ACTIVE" }] })).toHaveLength(2);
  expect(data[0]?.n).toBe(10);
});

it("uses the visible parts of compound columns for filtering and sorting while preserving the original records", () => {
  const rows = [
    { rule: { amount: 10 }, name: "Alpha" },
    { rule: { amount: 2 }, name: "Beta" },
    { rule: null, name: "Other" },
  ];
  const fields = { charge: ["rule.amount", "name"] };
  expect(tableRecords(rows, { filters: [{ key: "charge", value: "beta" }] }, fields)).toEqual([
    rows[1],
  ]);
  expect(tableRecords(rows, { sort: [{ key: "charge", direction: "asc" }] }, fields)).toEqual([
    rows[1],
    rows[0],
    rows[2],
  ]);
});

it("matches displayed labels, including nested venue lists and active states", () => {
  const rows = [
    { venues: [{ code: "LAB" }, { code: "Hall 9" }], active: false },
    { venues: [], active: true },
  ];
  const fields = {
    venues: ["venues.code"],
    active: (row: { active: boolean }) => (row.active ? "Active" : "Inactive"),
  };
  expect(tableRecords(rows, { filters: [{ key: "venues", value: "hall" }] }, fields)).toEqual([
    rows[0],
  ]);
  expect(tableRecords(rows, { filters: [{ key: "active", value: "active" }] }, fields)).toEqual([
    rows[1],
  ]);
});
