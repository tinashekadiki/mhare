// Author: Tinashe K
import { inject, onMounted, provide, shallowRef, type InjectionKey, type ShallowRef } from "vue";
import type { RegisterParams } from "../utils/register-page";
import { reportEndpoints } from "../utils/report-downloads";

type TableOption = { title: string; home: string; columns: Record<string, string> };
type Draft = { code: string; home: string; filters: Record<string, string> };
type TableReports = {
  catalogue: ShallowRef<Record<string, TableOption>>;
  returning: ShallowRef<Draft | undefined>;
  drafts: Map<string, Draft>;
  currentPath: () => string;
  error: ShallowRef<boolean>;
  load: () => Promise<void>;
};
export const tableReportsKey: InjectionKey<TableReports> = Symbol("staff-table-reports");

export function provideTableReports() {
  const api = useEmhareApi();
  const route = useRoute();
  const catalogue = shallowRef<Record<string, TableOption>>({});
  const error = shallowRef(false);
  async function load() {
    error.value = false;
    try {
      catalogue.value = await api.request<Record<string, TableOption>>(
        reportEndpoints.overview + "/tables/catalogue",
      );
    } catch {
      error.value = true;
    }
  }
  provide(tableReportsKey, {
    catalogue,
    returning: shallowRef<Draft>(),
    drafts: new Map(),
    currentPath: () => route.fullPath,
    error,
    load,
  });
  onMounted(load);
}
export const useTableReports = () => inject(tableReportsKey, null);

export function registerFilters(criteria: RegisterParams) {
  const filters: Record<string, string> = {};
  for (const [key, value] of Object.entries(criteria)) {
    if (key === "page" || key === "size" || value == null) continue;
    const clean = String(value).trim();
    if (clean) filters[key] = clean;
  }
  return filters;
}
