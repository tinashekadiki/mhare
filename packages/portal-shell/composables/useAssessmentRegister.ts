// Author: Tinashe K
import { ref, shallowRef, type Ref } from "vue";
import {
  requestRegisterPage,
  collectionQuery,
  collectionParams,
  type CollectionQuery,
} from "../utils/register-page";

type Api = Pick<ReturnType<typeof useEmhareApi>, "request">;
type ResultPage<T> = { items: T[]; totalElements: number; metrics?: Record<string, number> };

export function useAssessmentRegister<T>(
  api: Api,
  resource: string,
  rows: Ref<T[]>,
  order: string,
  period?: Ref<string | null | undefined>,
  kind?: string,
) {
  const route = useRoute();
  const query = ref(collectionQuery(order));
  const total = ref(0);
  const metrics = shallowRef<Record<string, number>>({});
  const linked = shallowRef<T[]>([]);
  const count = (key: string) => metrics.value[key] ?? 0;
  let requestId = 0;
  async function load(next: CollectionQuery = query.value) {
    const ticket = ++requestId;
    const params = { ...collectionParams(next), academicPeriodId: period?.value };
    const id = route.query.recordId;
    try {
      const [response, record] = await Promise.all([
        requestRegisterPage<T>(api, resource, params) as Promise<ResultPage<T>>,
        kind && route.query.recordKind === kind && typeof id === "string"
          ? requestRegisterPage<T>(api, resource, { id, size: 1 })
          : undefined,
      ]);
      if (ticket !== requestId) return;
      if (next.page > 0 && response.items.length === 0) return await load({ ...next, page: 0 });
      linked.value = record?.items ?? [];
      rows.value = response.items;
      metrics.value = response.metrics ?? {};
      total.value = response.totalElements;
      query.value = next;
    } catch (error) {
      if (ticket === requestId) {
        rows.value = [];
        total.value = 0;
        metrics.value = {};
        throw error;
      }
    }
  }
  return {
    query,
    total,
    count,
    load,
    records: () => (linked.value.length ? linked.value : rows.value),
  };
}

export function useAssessmentEvidence(
  api: Api,
  resource: string,
  onError: (error: unknown) => void,
) {
  const visibleId = ref("");
  const page = shallowRef<ResultPage<any>>({ items: [], totalElements: 0 });
  let ticket = 0;
  function loadPage(page: number, size: number, params: Record<string, string>) {
    return requestRegisterPage<any>(api, resource, {
      ...params,
      page,
      size,
      parentId: visibleId.value,
    });
  }
  async function toggle(parentId: string) {
    const sequence = ++ticket;
    const close = visibleId.value === parentId;
    visibleId.value = "";
    if (close) return;
    try {
      const response = await requestRegisterPage<any>(api, resource, { parentId });
      if (sequence === ticket) {
        page.value = response;
        visibleId.value = parentId;
      }
    } catch (error) {
      if (sequence === ticket) onError(error);
    }
  }
  return { visibleId, page, loadPage, toggle };
}
