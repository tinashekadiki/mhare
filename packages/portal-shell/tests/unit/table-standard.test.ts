// Author: Tinashe K
import { expect, it } from "vitest";

it("keeps portal tables on the shared sortable, filterable and resizable controls", () => {
  const views = import.meta.glob(
    ["../../../../apps/*/{pages,components}/**/*.vue", "../../components/**/*.vue"],
    { query: "?raw", import: "default", eager: true },
  );
  const bypasses = Object.entries(views)
    .filter(
      ([, source]) =>
        /<(?:table|UTable)\b/.test(String(source)) &&
        !String(source).includes("<EmhareColumnHeader"),
    )
    .map(([path]) => path);
  expect(bypasses).toEqual([]);
});
