// Author: Tinashe K
import { onBeforeUnmount, onMounted, ref, watch } from "vue";
import {
  importJobsChangedEvent,
  importJobStatus,
  isActiveImport,
  type ImportJob,
} from "../utils/import-jobs";

interface ImportHistory {
  items: ImportJob[];
  totalElements: number;
  activeCount: number;
}

export function useImportActivity() {
  const api = useEmhareApi();
  const toast = useToast();
  const open = ref(false);
  const search = ref("");
  const page = ref(1);
  const pageSize = 10;
  const history = ref<ImportHistory>({ items: [], totalElements: 0, activeCount: 0 });
  const loading = ref(false);
  const error = ref("");
  let timer: ReturnType<typeof setTimeout>;
  let request: AbortController | undefined;

  function announceChanges(next: ImportHistory) {
    const active = new Set(history.value.items.filter(isActiveImport).map((job) => job.id));
    const finished = next.items.filter((job) => active.has(job.id) && !isActiveImport(job));
    if (!finished.length && next.activeCount >= history.value.activeCount) return;
    const job = finished.length === 1 ? finished[0] : undefined;
    const outcome = job && importJobStatus(job);
    toast.add({
      title: outcome ? outcome.label : "Import activity updated",
      description: job
        ? job.label + " · " + job.filename
        : "Open import activity to see the latest results.",
      color: outcome?.color ?? "primary",
      actions: [
        {
          label: "View imports",
          onClick: () => {
            open.value = true;
          },
        },
      ],
    });
  }

  function cancel() {
    clearTimeout(timer);
    request?.abort();
  }

  async function refresh() {
    cancel();
    if (document.hidden) return;
    request = new AbortController();
    const { signal } = request;
    loading.value = true;
    const query = new URLSearchParams({ page: String(page.value - 1), size: String(pageSize) });
    if (search.value.trim()) query.set("search", search.value.trim());
    let retry = true;
    try {
      const next = await api.request<ImportHistory>(
        "/api/academic/catalogue-imports/jobs?" + query,
        { signal },
      );
      if (signal.aborted) return;
      if (
        !Array.isArray(next?.items) ||
        !Number.isFinite(next.totalElements) ||
        !Number.isFinite(next.activeCount)
      ) {
        throw new Error("Unavailable import history");
      }
      if (page.value > 1 && !next.items.length) {
        goToPage(1);
        return;
      }
      announceChanges(next);
      history.value = next;
      error.value = "";
    } catch (reason) {
      if (signal.aborted) return;
      const status = (reason as { status?: number })?.status;
      if (status === 401 || status === 403) {
        history.value = { items: [], totalElements: 0, activeCount: 0 };
        error.value = "You no longer have access to import activity.";
        retry = false;
      } else {
        error.value = "Could not refresh imports. Retrying automatically.";
      }
    } finally {
      if (!signal.aborted) {
        loading.value = false;
        const delay = error.value
          ? 15000
          : history.value.activeCount
            ? 4000
            : open.value
              ? 30000
              : 120000;
        if (retry) timer = setTimeout(refresh, delay);
      }
    }
  }

  function goToPage(target: number) {
    page.value = target;
    void refresh();
  }

  watch(search, () => {
    cancel();
    page.value = 1;
    timer = setTimeout(refresh, 300);
  });
  watch(open, (visible) => {
    if (!visible) {
      if (search.value) {
        search.value = "";
        return;
      }
      if (page.value === 1) return;
      page.value = 1;
    }
    void refresh();
  });

  onMounted(() => {
    window.addEventListener(importJobsChangedEvent, refresh);
    document.addEventListener("visibilitychange", refresh);
    void refresh();
  });
  onBeforeUnmount(() => {
    cancel();
    window.removeEventListener(importJobsChangedEvent, refresh);
    document.removeEventListener("visibilitychange", refresh);
  });

  return { open, search, page, pageSize, history, loading, error, refresh, goToPage };
}
