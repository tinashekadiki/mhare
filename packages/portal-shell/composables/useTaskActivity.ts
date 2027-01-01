// Author: Tinashe K
import { onBeforeUnmount, onMounted, ref, watch } from "vue";
import { tasksChangedEvent, notifyTasksChanged } from "../utils/task-events";
import {
  backgroundTask,
  isActiveTask,
  permittedTaskSources,
  taskSources,
  type TaskSource,
  type BackgroundTask,
} from "../utils/background-tasks";
import type { OfficialDocumentDownload } from "../types/documents";

interface TaskPage {
  items: BackgroundTask[];
  totalElements: number;
  activeCount: number;
}
type Offsets = Partial<Record<TaskSource, number>>;
const pageSize = 10;

export function useTaskActivity() {
  const api = useEmhareApi(),
    toast = useToast(),
    auth = useEmhareAuth();
  const sources = permittedTaskSources(auth.hasPermission);
  const canExport =
    auth.hasPermission("ADMISSIONS_APPLICATION_REVIEW") ||
    auth.hasPermission("ADMISSIONS_REPORT_EXPORT");
  const canViewRoster = auth.hasPermission("ASSESSMENT_RESULTS_COMPONENT_ROSTER_READ");
  const open = ref(false),
    search = ref(""),
    page = ref(1),
    loading = ref(false),
    error = ref("");
  const history = ref<TaskPage>({ items: [], totalElements: 0, activeCount: 0 });
  const pending = ref("");
  let timer: ReturnType<typeof setTimeout>;
  let request: AbortController | undefined;
  let previous = new Map<TaskSource, TaskPage>();
  let previousQuery = "";
  let offsets: Offsets[] = [{}];
  let disposed = false;

  function announceChanges(next: TaskPage) {
    const active = history.value.items.filter(isActiveTask);
    const finished = next.items.filter(
      (task) =>
        !isActiveTask(task) &&
        active.some((old) => old.source === task.source && old.id === task.id),
    );
    if (!finished.length && next.activeCount >= history.value.activeCount) return;
    const job = finished.length === 1 ? finished[0] : undefined;
    toast.add({
      title: job?.status.label ?? "Background tasks updated",
      description: job ? job.label + " · " + job.title : "Open Tasks to see the latest results.",
      color: job?.status.color ?? "primary",
      actions: [
        {
          label: "View tasks",
          onClick: () => {
            open.value = true;
          },
        },
      ],
    });
  }

  // Merge the next window from each service. At most two adjacent pages per
  // service are needed, even when a page ends part-way through a source.
  async function readWindow(
    source: TaskSource,
    offset: number,
    term: string,
    signal: AbortSignal,
  ): Promise<TaskPage> {
    const index = Math.floor(offset / pageSize);
    const skip = offset % pageSize;
    async function read(number: number) {
      const query = new URLSearchParams({ page: String(number), size: String(pageSize) });
      if (term) query.set("search", term);
      const data = await api.request<TaskPage>(taskSources[source].path + "?" + query, { signal });
      if (
        !Array.isArray(data?.items) ||
        !Number.isFinite(data.totalElements) ||
        !Number.isFinite(data.activeCount)
      )
        throw new Error("Task history unavailable");
      return data;
    }
    const first = await read(index);
    const rows = first.items.slice(skip);
    if (skip && first.totalElements > (index + 1) * pageSize)
      rows.push(...(await read(index + 1)).items.slice(0, skip));
    return {
      ...first,
      items: rows.map((item) => backgroundTask(source, item, canExport, canViewRoster)),
    };
  }

  function cancel() {
    clearTimeout(timer);
    request?.abort();
  }

  function refresh() {
    return loadHistory(false);
  }

  async function loadHistory(activeOnly: boolean) {
    cancel();
    if (document.hidden || disposed) return;
    request = new AbortController();
    const { signal } = request;
    loading.value = true;
    const term = search.value.trim();
    const query = JSON.stringify([page.value, term]);
    const start = offsets[page.value - 1]!;
    const results = await Promise.allSettled(
      sources.map((source) => {
        const last = previous.get(source);
        if (activeOnly && previousQuery === query && last?.activeCount === 0) return last;
        return readWindow(source, start[source] ?? 0, term, signal);
      }),
    );
    if (signal.aborted) return;
    const pages = new Map<TaskSource, TaskPage>();
    const missing: string[] = [];
    let denied = 0;
    results.forEach((result, index) => {
      const source = sources[index]!;
      if (result.status === "fulfilled") pages.set(source, result.value);
      else {
        missing.push(taskSources[source].label);
        if ([401, 403].includes(result.reason?.status)) denied++;
        else if (previousQuery === query && previous.has(source))
          pages.set(source, previous.get(source)!);
      }
    });
    previousQuery = query;
    previous = pages;
    const next: TaskPage = { items: [], totalElements: 0, activeCount: 0 };
    for (const data of pages.values()) {
      next.activeCount += data.activeCount;
      next.totalElements += data.totalElements;
      next.items.push(...data.items);
    }
    next.items.sort((a, b) => Date.parse(b.createdAt) - Date.parse(a.createdAt));
    next.items = next.items.slice(0, pageSize);
    loading.value = false;
    error.value = missing.length ? "Could not refresh " + missing.join(", ") + "." : "";
    if (!missing.length) {
      if (page.value > 1 && !next.items.length) {
        goToPage(1);
        return;
      }
      announceChanges(next);
    }
    history.value = next;
    if (denied !== sources.length) {
      const delay = missing.length ? 15000 : next.activeCount ? 4000 : open.value ? 30000 : 120000;
      timer = setTimeout(
        () => loadHistory(!missing.length && next.activeCount > 0 && !open.value),
        delay,
      );
    }
  }

  function goToPage(target: number) {
    if (target > page.value) {
      const start = { ...offsets[page.value - 1] };
      for (const item of history.value.items) start[item.source] = (start[item.source] ?? 0) + 1;
      offsets.push(start);
    } else offsets = offsets.slice(0, target);
    page.value = target;
    void refresh();
  }
  watch(search, () => {
    cancel();
    page.value = 1;
    offsets = [{}];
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
      offsets = [{}];
    }
    void refresh();
  });

  async function perform(task: BackgroundTask, format?: "PDF" | "XLSX" | "CSV") {
    if (pending.value) return;
    pending.value = task.id;
    try {
      if (format && task.exportPath) {
        await api.request(task.exportPath + "?format=" + format.toLowerCase(), {
          method: "POST",
          retry: 0,
        });
        if (disposed) return;
        toast.add({ title: format + " export queued", description: task.title, color: "success" });
        search.value = "";
        goToPage(1);
      } else if (task.file) {
        const file = task.file;
        const anchor = document.createElement("a");
        anchor.rel = "noopener";
        anchor.download = file.name;
        if (file.signed) {
          const documentLink = await api.request<OfficialDocumentDownload>(file.path, { retry: 0 });
          anchor.href = documentLink.downloadUrl;
          if (!["https:", "http:"].includes(anchor.protocol))
            throw new Error("Invalid download address");
        } else {
          const blob = await api.request<Blob>(file.path, { responseType: "blob", retry: 0 });
          if (!blob.size || blob.type.includes("html") || blob.type.includes("json"))
            throw new Error("File unavailable");
          anchor.href = URL.createObjectURL(blob);
          setTimeout(() => URL.revokeObjectURL(anchor.href), 60000);
        }
        if (!disposed) anchor.click();
      }
    } catch {
      if (!disposed) {
        toast.add({
          title: format ? "Check Tasks before submitting again" : "Download unavailable",
          description: "Refresh Tasks to check the file and your access.",
          color: "error",
        });
        notifyTasksChanged();
      }
    } finally {
      pending.value = "";
    }
  }
  onMounted(() => {
    window.addEventListener(tasksChangedEvent, refresh);
    document.addEventListener("visibilitychange", refresh);
    void refresh();
  });
  onBeforeUnmount(() => {
    disposed = true;
    cancel();
    window.removeEventListener(tasksChangedEvent, refresh);
    document.removeEventListener("visibilitychange", refresh);
  });
  return {
    open,
    search,
    page,
    pageSize,
    history,
    loading,
    error,
    refresh,
    goToPage,
    pending,
    perform,
  };
}
