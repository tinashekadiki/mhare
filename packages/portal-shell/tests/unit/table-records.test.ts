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
