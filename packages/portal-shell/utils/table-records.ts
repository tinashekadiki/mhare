// Author: Tinashe K
import type { EmhareDataTableState } from "../types/emhare-ui";
const collator = new Intl.Collator("en", { numeric: true, sensitivity: "base" });
function fieldValue(value: unknown, path: string[]): unknown {
  if (!path.length || value == null) return value;
  if (Array.isArray(value) && path[0] !== "length")
    return value.map((item) => fieldValue(item, path)).join(" ");
  return fieldValue((value as Record<string, unknown>)[path[0]!], path.slice(1));
}

export function tableRecords<T extends Record<string, unknown>>(
  rows: T[],
  state: Pick<EmhareDataTableState, "search" | "filters" | "sort">,
  queryFields: Record<string, string[] | ((row: T) => unknown)> = {},
) {
  const read = (row: T, key: string) => {
    const fields = queryFields[key];
    if (!Object.hasOwn(queryFields, key)) return row[key];
    if (typeof fields === "function") return fields(row);
    if (!fields) return row[key];
    return fields
      .map((field) => fieldValue(row, field.split(".")))
      .join(" ")
      .trim();
  };
  const search = state.search?.trim().toLowerCase();
  const filters = state.filters ?? [];
  const matches = (value: unknown, term: string) =>
    String(value ?? "")
      .toLowerCase()
      .includes(term);
  const result =
    search || filters.length
      ? rows.filter(
          (row) =>
            (!search || Object.values(row).some((value) => matches(value, search))) &&
            filters.every(({ key, value }) => {
              const term = String(value).trim().toLowerCase();
              return /status$|^active$/i.test(key)
                ? String(read(row, key)).toLowerCase().startsWith(term)
                : matches(read(row, key), term);
            }),
        )
      : rows;
  const sort = state.sort?.[0];
  if (!sort) return result;
  return [...result].sort((left, right) => {
    const a = read(left, sort.key),
      b = read(right, sort.key);
    const order =
      typeof a === "number" && typeof b === "number"
        ? a - b
        : collator.compare(String(a ?? ""), String(b ?? ""));
    return sort.direction === "asc" ? order : -order;
  });
}
export function columnSize(width?: number) {
  if (!width)
    return { maxWidth: "24rem", whiteSpace: "normal", overflowWrap: "break-word" } as const;
  const size = width + "px";
  return {
    width: size,
    minWidth: size,
    maxWidth: size,
    whiteSpace: "normal",
    overflowWrap: "anywhere",
  } as const;
}

export type ColumnQuery = Pick<EmhareDataTableState, "filters" | "sort">;
export function columnParameters(state: ColumnQuery) {
  const order = state.sort?.[0];
  const params: Record<string, string> = {};
  if (order) {
    params.sort = order.key;
    params.direction = order.direction;
  }
  for (const filter of state.filters ?? []) {
    params["filter." + filter.key] = String(filter.value).trim();
  }
  return params;
}
export function nextColumnSort(
  state: ColumnQuery,
  key: string,
): NonNullable<EmhareDataTableState["sort"]> {
  const current = state.sort?.find((item) => item.key === key);
  return current?.direction === "desc" ? [] : [{ key, direction: current ? "desc" : "asc" }];
}
export function nextColumnFilters(state: ColumnQuery, key: string, value: string) {
  const filters = (state.filters ?? []).filter((item) => item.key !== key);
  if (value) filters.push({ key, value });
  return filters;
}
