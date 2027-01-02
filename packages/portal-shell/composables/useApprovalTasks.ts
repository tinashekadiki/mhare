// Author: Tinashe K
import { computed, onBeforeUnmount, onMounted, reactive, ref, watch, type Ref } from "vue";
import { approvalSources, permittedApprovalSources } from "../utils/approval-tasks";
import { approvalsChangedEvent } from "../utils/task-events";

interface ApprovalPage {
  items: {
    id: string;
    title: string;
    reference: string;
    destination: string;
    requestedAt: string;
  }[];
  totalElements: number;
  pendingCount: number;
}
const emptyPage = (): ApprovalPage => ({ items: [], totalElements: 0, pendingCount: 0 });
const pageSize = 5;

export function useApprovalTasks(open: Ref<boolean>) {
  const api = useEmhareApi();
  const search = ref("");
  const queues = reactive(
    permittedApprovalSources(useEmhareAuth().hasPermission).map((source) => ({
      source,
      label: approvalSources[source]!.label,
      page: 1,
      data: emptyPage(),
      loading: false,
      failed: false,
    })),
  );
  type Queue = (typeof queues)[number];
  const count = computed(() => queues.reduce((sum, queue) => sum + queue.data.pendingCount, 0));
  const loading = computed(() => queues.some((queue) => queue.loading));
  const unavailable = computed(() =>
    queues
      .filter((queue) => queue.failed)
      .map((queue) => queue.label)
      .join(", "),
  );
  const visible = computed(() => queues.filter((queue) => queue.data.totalElements > 0));
  const requests = new Map<string, AbortController>();
  let poll: ReturnType<typeof setTimeout>;
  let debounce: ReturnType<typeof setTimeout>;

  async function load(queue: Queue, page: number): Promise<void> {
    requests.get(queue.source)?.abort();
    const controller = new AbortController();
    requests.set(queue.source, controller);
    const { signal } = controller;
    queue.loading = true;
    const query = new URLSearchParams({ page: String(page - 1), size: String(pageSize) });
    if (search.value.trim()) query.set("search", search.value.trim());
    try {
      const data = await api.request<ApprovalPage>(
        "/api/" + queue.source + "/approval-tasks?" + query,
        { signal, retry: 0, timeout: 15000 },
      );
      if (signal.aborted) return;
      if (
        !Array.isArray(data?.items) ||
        !Number.isFinite(data.pendingCount) ||
        !Number.isFinite(data.totalElements) ||
        data.items.some((item) => !item.destination.startsWith("/operations/"))
      )
        throw Error("Invalid approval queue");
      if (page > 1 && !data.items.length) return load(queue, 1);
      queue.data = data;
      queue.page = page;
      queue.failed = false;
    } catch {
      if (signal.aborted) return;
      queue.data = emptyPage();
      queue.failed = true;
    } finally {
      if (!signal.aborted) queue.loading = false;
    }
  }
  function refresh() {
    clearTimeout(poll);
    if (document.hidden) return;
    for (const queue of queues) void load(queue, queue.page);
    poll = setTimeout(refresh, open.value ? 60000 : 120000);
  }
  function changed(event: Event) {
    const source = (event as CustomEvent<string>).detail;
    const queue = queues.find((queue) => queue.source === source);
    if (queue && !document.hidden) void load(queue, queue.page);
  }
  function reset() {
    for (const queue of queues) queue.page = 1;
  }
  if (queues.length) {
    watch(search, () => {
      clearTimeout(debounce);
      reset();
      debounce = setTimeout(refresh, 300);
    });
    watch(open, (visible) => {
      if (visible) refresh();
      else {
        search.value = "";
        reset();
      }
    });
    onMounted(() => {
      document.addEventListener("visibilitychange", refresh);
      window.addEventListener(approvalsChangedEvent, changed);
      refresh();
    });
    onBeforeUnmount(() => {
      clearTimeout(poll);
      clearTimeout(debounce);
      requests.forEach((controller) => controller.abort());
      document.removeEventListener("visibilitychange", refresh);
      window.removeEventListener(approvalsChangedEvent, changed);
    });
  }
  return {
    available: queues.length > 0,
    search,
    count,
    visible,
    unavailable,
    loading,
    refresh,
    load,
    pageSize,
  };
}
