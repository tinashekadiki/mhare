// Author: Tinashe K
import { shallowReactive } from "vue";
import { requestRegisterPage, type RegisterParams } from "../utils/register-page";

export function useFinanceRegister<Row extends { id: string }>(
  resource: string,
  kind?: string,
  scope: () => RegisterParams = () => ({}),
  transform?: (row: any) => Row,
  prepare?: (items: Row[]) => Promise<void>,
) {
  const api = useEmhareApi();
  const path = "/api/finance/registers/" + resource;
  const state = shallowReactive({
    report: resource,
    get reportFilters() {
      return scope();
    },
    items: [] as Row[],
    total: 0,
    counts: {} as Record<string, number>,
    action: [] as Row[],
    loadPage,
    refresh,
  });
  let sequence = 0;
  async function loadPage(page: number, size: number, parameters: Record<string, string> = {}) {
    const result = await requestRegisterPage<Row>(api, path, {
      ...scope(),
      page,
      size,
      ...parameters,
    });
    const items = transform ? result.items.map(transform) : result.items;
    if (prepare) await prepare(items);
    return { ...result, items };
  }
  async function refresh() {
    const token = ++sequence;
    const result = await loadPage(0, 25);
    if (token !== sequence) return;
    state.items = result.items;
    state.total = result.totalElements;
    state.counts = result.counts ?? {};
    state.action = result.items;
    const query = new URLSearchParams(window.location.search);
    const id = query.get("recordId");
    if (
      kind &&
      id &&
      query.get("recordKind") === kind &&
      !state.items.some((item) => item.id === id)
    ) {
      const details = await loadPage(0, 1, { id });
      if (token === sequence) state.action = details.items;
    }
  }
  return state;
}
