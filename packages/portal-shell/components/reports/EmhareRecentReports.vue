<script setup lang="ts">
// Author: Tinashe K
import { ref, onMounted, onBeforeUnmount, watch } from "vue";
import { reportEndpoints, reportPreview, type ReportRun } from "../../utils/report-downloads";
import { tasksChangedEvent } from "../../utils/task-events";
const props = defineProps<{ source: "overview" | "reports"; codes: string[] }>();
const api = useEmhareApi();
const items = ref<ReportRun[]>([]),
  error = ref(false);
let timer: ReturnType<typeof setTimeout>, controller: AbortController | undefined;
function stop() {
  controller?.abort();
  clearTimeout(timer);
}
async function reload() {
  stop();
  const signal = (controller = new AbortController()).signal;
  try {
    const page = await api.request<{ items: ReportRun[] }>(
      reportEndpoints[props.source] + "?page=0&size=50",
      { signal },
    );
    if (signal.aborted) return;
    items.value = page.items.filter((item) => props.codes.includes(item.code)).slice(0, 5);
    error.value = false;
    if (items.value.some((item) => ["RUNNING", "QUEUED"].includes(item.state)))
      timer = setTimeout(reload, 4000);
  } catch {
    if (!signal.aborted) error.value = true;
  }
}
onMounted(() => {
  void reload();
  window.addEventListener(tasksChangedEvent, reload);
});
watch(() => props.codes.join(","), reload);
onBeforeUnmount(() => {
  stop();
  window.removeEventListener(tasksChangedEvent, reload);
});
</script>
<template>
  <section class="emhare-panel p-4">
    <header class="flex items-center justify-between">
      <h2 class="font-semibold">Recent reports</h2>
      <UButton
        aria-label="Refresh recent reports"
        icon="i-lucide-refresh-cw"
        variant="ghost"
        color="neutral"
        @click="reload"
      />
    </header>
    <p v-if="error" class="text-sm text-error">Report history unavailable.</p>
    <p v-else-if="!items.length" class="py-3 text-sm text-muted">No recent reports.</p>
    <ul class="divide-y divide-default">
      <li
        v-for="item in items"
        :key="item.id"
        class="flex flex-wrap items-center gap-3 py-3 text-sm"
      >
        <UIcon name="i-lucide-file-text" class="size-5 text-primary" />
        <div class="flex-1">
          <div class="font-medium">{{ item.title }}</div>
          <time class="text-xs text-muted"
            >{{
              new Date(item.createdAt).toLocaleString("en-GB", {
                dateStyle: "medium",
                timeStyle: "short",
                timeZone: "Africa/Harare",
              })
            }}
            CAT</time
          >
        </div>
        <progress
          v-if="item.completed < item.total && item.state !== 'FAILED'"
          class="h-1.5 w-32 accent-primary"
          :value="item.completed"
          :max="item.total"
        />
        <UBadge
          :color="
            item.state === 'SUCCEEDED' ? 'success' : item.state === 'FAILED' ? 'error' : 'primary'
          "
          variant="subtle"
          >{{
            item.state === "SUCCEEDED"
              ? "Ready"
              : item.state === "FAILED"
                ? "Failed"
                : item.state === "QUEUED"
                  ? "Queued"
                  : "Generating"
          }}</UBadge
        >
        <UButton
          :label="
            item.state === 'SUCCEEDED'
              ? 'Preview'
              : item.state === 'FAILED'
                ? 'Review failure'
                : 'View progress'
          "
          variant="outline"
          :to="reportPreview(source, item.id)"
        />
      </li>
    </ul>
  </section>
</template>
