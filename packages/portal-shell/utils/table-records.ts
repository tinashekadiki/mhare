// Author: Tinashe K
import type { EmhareDataTableState } from "../types/emhare-ui";
const collator = new Intl.Collator("en", { numeric: true, sensitivity: "base" });
export function tableRecords<T extends Record<string, unknown>>(
  rows: T[],
  state: Pick<EmhareDataTableState, "search" | "filters" | "sort">,
) {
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
              return /status$/i.test(key)
                ? String(row[key]).toLowerCase().startsWith(term)
                : matches(row[key], term);
            }),
        )
      : rows;
  const sort = state.sort?.[0];
  if (!sort) return result;
  return [...result].sort((left, right) => {
    const a = left[sort.key],
      b = right[sort.key];
    const order =
      typeof a === "number" && typeof b === "number"
        ? a - b
        : collator.compare(String(a ?? ""), String(b ?? ""));
    return sort.direction === "asc" ? order : -order;
  });
}
export function columnSize(width?: number) {
  if (!width) return { maxWidth: "24rem", whiteSpace: "normal", overflowWrap: "anywhere" } as const;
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
