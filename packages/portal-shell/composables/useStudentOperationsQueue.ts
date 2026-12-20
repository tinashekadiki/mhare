// Author: Tinashe K
import { computed, onMounted, ref, shallowRef, watch } from "vue";

type QueuePage<T> = {
  items: T[];
  totalElements: number;
  counts: Record<string, number>;
};

export function useStudentOperationsQueue<T>(
  api: Pick<ReturnType<typeof useEmhareApi>, "request" | "errorMessage">,
  resource: "registrations" | "conversions",
  scope: () => Record<string, string>,
) {
  const loading = ref(false);
  const loadError = ref("");
  const first = shallowRef<QueuePage<T>>({ items: [], totalElements: 0, counts: {} });
  const items = computed(() => first.value.items);
  const totalElements = computed(() => first.value.totalElements);
  const counts = computed(() => first.value.counts);
  const total = computed(() => Object.values(counts.value).reduce((sum, n) => sum + n, 0));
  const parameters = computed(scope);

  function loadPage(page: number, size: number, query: Record<string, string>) {
    const params = new URLSearchParams({
      page: String(page),
      size: String(size),
      ...query,
      ...parameters.value,
    });
    return api.request<QueuePage<T>>(`/api/student-records/${resource}/register?${params}`);
  }

  let sequence = 0;
  async function refresh() {
    const request = ++sequence;
    loading.value = true;
    loadError.value = "";
    try {
      const response = await loadPage(0, 25, {});
      if (request === sequence) first.value = response;
    } catch (error) {
      if (request !== sequence) return;
      first.value = { items: [], totalElements: 0, counts: {} };
      loadError.value = api.errorMessage(error, "Student records could not be loaded.");
    } finally {
      if (request === sequence) loading.value = false;
    }
  }
  onMounted(refresh);
  watch(parameters, refresh);
  return { items, totalElements, counts, total, loading, loadError, refresh, loadPage };
}
