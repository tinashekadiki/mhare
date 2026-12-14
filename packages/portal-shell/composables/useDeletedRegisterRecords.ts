// Author: Tinashe K
import { ref, shallowRef, toValue, watch, type MaybeRefOrGetter } from "vue";

export function useDeletedRegisterRecords<RecordType extends object>(
  endpoint: MaybeRefOrGetter<string>,
  request: (path: string) => Promise<RecordType[]>,
  errorMessage: (error: unknown) => string,
) {
  const status = ref<"current" | "deleted" | "all">("current");
  const rows = shallowRef<Array<RecordType & { deleted: true }>>([]);
  const loading = ref(false);
  const error = ref("");
  const revision = ref(0);

  watch(
    [() => toValue(endpoint), status, revision],
    async ([path, selectedStatus], _, onCleanup) => {
      let superseded = false;
      onCleanup(() => (superseded = true));
      rows.value = [];
      error.value = "";
      loading.value = Boolean(path && selectedStatus !== "current");
      if (!loading.value) return;
      try {
        const records = await request(path);
        if (!superseded) rows.value = records.map((record) => ({ ...record, deleted: true }));
      } catch (cause) {
        if (!superseded) error.value = errorMessage(cause);
      } finally {
        if (!superseded) loading.value = false;
      }
    },
    { immediate: true },
  );

  return { status, rows, loading, error, refresh: () => revision.value++ };
}
