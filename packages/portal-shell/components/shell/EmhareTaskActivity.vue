<!-- Author: Tinashe K -->
<script setup lang="ts">
import { computed, reactive, ref, watch } from "vue";
import { useApprovalTasks } from "../../composables/useApprovalTasks";
import { useTaskActivity } from "../../composables/useTaskActivity";
import { reportStages, reportPhase } from "../../utils/report-downloads";
import { isActiveTask } from "../../utils/background-tasks";

const {
  hasBackground,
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
} = useTaskActivity();
const approvals = reactive(useApprovalTasks(open));
const selected = ref<"jobs" | "approvals">();
const showingApprovals = computed(
  () =>
    approvals.available &&
    (selected.value ? selected.value === "approvals" : !hasBackground || approvals.count > 0),
);
const total = computed(() => history.value.activeCount + approvals.count);
watch(open, (visible) => {
  if (!visible) selected.value = undefined;
});
const timestamp = new Intl.DateTimeFormat("en-ZW", { dateStyle: "medium", timeStyle: "short" });
const badgeTone = {
  primary: "bg-primary/10 text-primary",
  neutral: "bg-muted text-default",
  success: "bg-success/10 text-success",
  warning: "bg-uzorange-50 text-uzorange-900",
  error: "bg-error/10 text-error",
};
</script>

<template>
  <USlideover
    v-model:open="open"
    side="right"
    :title="approvals.available ? 'Tasks' : 'Background tasks'"
    :description="
      showingApprovals
        ? 'Pending approvals'
        : 'Import previews expire after 24 hours. Admissions and module report previews expire after 30 minutes.'
    "
    :ui="{
      content: 'w-screen max-w-full sm:max-w-[32rem]',
      body: 'p-0 sm:p-0',
      footer: 'justify-between py-3 sm:py-3',
    }"
  >
    <UButton
      icon="i-lucide-list-checks"
      :title="approvals.available ? 'Tasks' : 'Background tasks'"
      :aria-label="
        approvals.available
          ? 'Tasks, ' +
            approvals.count +
            (approvals.count === 1 ? ' pending approval, ' : ' pending approvals, ') +
            history.activeCount +
            (history.activeCount === 1 ? ' active job' : ' active jobs')
          : 'Background tasks, ' + history.activeCount + ' active'
      "
      :color="total ? 'primary' : 'neutral'"
      :variant="total ? 'soft' : 'ghost'"
    >
      <span class="hidden xl:inline">Tasks</span>
      <span
        v-if="total"
        class="min-w-5 rounded-full bg-primary px-1 text-center text-xs font-bold leading-5 text-white"
      >
        {{ total }}
      </span>
    </UButton>
    <template #body>
      <div
        v-if="approvals.available && hasBackground"
        class="flex gap-2 border-b border-emhare-border px-4 py-2"
      >
        <UButton
          :label="approvals.count ? 'Approvals (' + approvals.count + ')' : 'Approvals'"
          aria-label="Approvals"
          :aria-pressed="showingApprovals"
          :variant="showingApprovals ? 'soft' : 'ghost'"
          @click="selected = 'approvals'"
        />
        <UButton
          label="Background tasks"
          aria-label="Background tasks"
          :aria-pressed="!showingApprovals"
          :variant="showingApprovals ? 'ghost' : 'soft'"
          @click="selected = 'jobs'"
        />
      </div>
      <template v-if="showingApprovals">
        <div class="sticky top-0 z-10 border-b border-emhare-border bg-default px-4 py-3">
          <div class="flex items-center gap-2">
            <UInput
              v-model="approvals.search"
              type="search"
              :maxlength="200"
              class="min-w-0 flex-1"
              icon="i-lucide-search"
              placeholder="Search approvals"
              aria-label="Search approvals"
            />
            <UButton
              icon="i-lucide-refresh-cw"
              variant="outline"
              color="neutral"
              :loading="approvals.loading"
              aria-label="Refresh approvals"
              @click="approvals.refresh"
            />
          </div>
          <p v-if="approvals.unavailable" role="alert" class="mt-2 text-sm text-error">
            Could not refresh {{ approvals.unavailable }}.
          </p>
        </div>
        <p
          v-if="!approvals.visible.length && !approvals.unavailable"
          role="status"
          class="p-8 text-center text-sm text-muted"
        >
          {{
            approvals.loading
              ? "Loading approvals…"
              : approvals.search.trim()
                ? "No matching approvals"
                : "No pending approvals"
          }}
        </p>
        <section v-for="queue in approvals.visible" :key="queue.source" :aria-busy="queue.loading">
          <div
            class="flex items-center justify-between gap-2 border-b border-emhare-border bg-muted px-4 py-2"
          >
            <h3 class="text-sm font-semibold">
              {{ queue.label }} · {{ queue.data.totalElements }}
            </h3>
            <div
              v-if="queue.data.totalElements > approvals.pageSize"
              class="flex items-center gap-1 text-xs"
            >
              <UButton
                icon="i-lucide-chevron-left"
                size="xs"
                variant="outline"
                :aria-label="'Previous ' + queue.label + ' approvals'"
                :disabled="queue.loading || queue.page === 1"
                @click="approvals.load(queue, queue.page - 1)"
              />
              {{ queue.page }} / {{ Math.ceil(queue.data.totalElements / approvals.pageSize) }}
              <UButton
                icon="i-lucide-chevron-right"
                size="xs"
                variant="outline"
                :aria-label="'Next ' + queue.label + ' approvals'"
                :disabled="
                  queue.loading || queue.page * approvals.pageSize >= queue.data.totalElements
                "
                @click="approvals.load(queue, queue.page + 1)"
              />
            </div>
          </div>
          <ul class="divide-y divide-emhare-border">
            <li v-for="task in queue.data.items" :key="task.id">
              <NuxtLink
                :to="task.destination"
                class="flex items-center gap-3 px-4 py-3 text-sm hover:bg-muted"
                @click="open = false"
              >
                <span class="min-w-0 flex-1 [overflow-wrap:anywhere]">
                  <span class="block font-semibold text-primary">{{ task.title }}</span>
                  <span class="block">{{ task.reference }}</span>
                  <time class="text-xs text-muted" :datetime="task.requestedAt">{{
                    timestamp.format(new Date(task.requestedAt))
                  }}</time>
                </span>
                <UIcon
                  name="i-lucide-chevron-right"
                  class="size-4 text-primary"
                  aria-hidden="true"
                />
              </NuxtLink>
            </li>
          </ul>
        </section>
      </template>
      <template v-else>
        <div class="sticky top-0 z-10 border-b border-emhare-border bg-default px-4 py-3">
          <div class="flex items-center gap-2">
            <UInput
              v-model="search"
              type="search"
              class="min-w-0 flex-1"
              icon="i-lucide-search"
              placeholder="Search tasks"
              aria-label="Search tasks"
            />
            <UButton
              icon="i-lucide-refresh-cw"
              variant="outline"
              color="neutral"
              :loading="loading"
              aria-label="Refresh tasks"
              @click="refresh"
            />
          </div>
          <p v-if="error" role="alert" class="mt-2 text-sm text-error">{{ error }}</p>
          <p v-else role="status" class="mt-2 text-xs text-muted">
            {{ history.activeCount }} active · {{ history.totalElements }}
            {{ search.trim() ? "matching" : "recent" }}
          </p>
        </div>
        <p
          v-if="!history.items.length && !error"
          role="status"
          class="p-8 text-center text-sm text-muted"
        >
          {{ loading ? "Loading tasks…" : search.trim() ? "No matching tasks" : "No recent tasks" }}
        </p>
        <ul class="divide-y divide-emhare-border" :aria-busy="loading">
          <li v-for="job in history.items" :key="job.source + job.id" class="px-4 py-3">
            <div class="flex items-center gap-3 text-sm">
              <div class="min-w-0 flex-1 space-y-1">
                <div class="flex flex-wrap items-center justify-between gap-1.5">
                  <span class="break-words text-xs text-muted">{{ job.label }}</span>
                  <span
                    class="rounded-md px-2 py-0.5 text-xs font-medium"
                    :class="badgeTone[job.status.color]"
                    >{{ job.status.label }}</span
                  >
                </div>
                <NuxtLink
                  v-if="job.to"
                  :to="job.to"
                  class="block font-semibold text-primary hover:underline [overflow-wrap:anywhere]"
                  @click="open = false"
                  >{{ job.title }}
                  <UIcon
                    name="i-lucide-arrow-up-right"
                    class="inline-block size-3.5"
                    aria-hidden="true"
                /></NuxtLink>
                <p v-else class="font-semibold text-emhare-ink [overflow-wrap:anywhere]">
                  {{ job.title }}
                </p>
                <progress
                  v-if="isActiveTask(job)"
                  class="block h-1.5 w-full overflow-hidden rounded-full accent-primary"
                  :max="job.total || 4"
                  :value="
                    job.total
                      ? job.completed
                      : job.source === 'summaries'
                        ? reportStages[reportPhase(job.state)][0]
                        : undefined
                  "
                  :aria-label="'Progress for ' + job.title"
                />
                <p
                  v-if="job.detail && job.state !== 'SUCCEEDED'"
                  class="text-sm text-muted [overflow-wrap:anywhere]"
                >
                  {{ job.detail }}
                </p>
                <div class="flex flex-wrap items-center gap-x-2 gap-y-1 text-xs text-muted">
                  <time :datetime="job.createdAt">{{
                    timestamp.format(new Date(job.createdAt))
                  }}</time>
                  <span v-if="job.expiresAt && job.state === 'SUCCEEDED'"
                    >Expires {{ timestamp.format(new Date(job.expiresAt)) }}</span
                  >
                  <span v-if="isActiveTask(job) && job.total"
                    >{{ job.completed }} / {{ job.total }}</span
                  >
                  <span v-else-if="job.rowCount"
                    >{{ job.rowCount }} {{ job.rowCount === 1 ? "row" : "rows" }}</span
                  >
                  <span v-if="job.skippedCount">{{ job.skippedCount }} skipped</span>
                  <span v-if="job.errorCount" class="font-medium text-error"
                    >{{ job.errorCount }} {{ job.errorCount === 1 ? "error" : "errors" }}</span
                  >
                </div>
              </div>
              <UButton
                v-if="job.to?.path === '/operations/report-preview'"
                :to="job.to"
                :label="
                  isActiveTask(job)
                    ? 'View progress'
                    : job.state === 'FAILED'
                      ? 'Review failure'
                      : 'Preview'
                "
                :icon="
                  isActiveTask(job)
                    ? 'i-lucide-clock'
                    : job.state === 'FAILED'
                      ? 'i-lucide-rotate-ccw'
                      : 'i-lucide-eye'
                "
                variant="outline"
                size="sm"
                @click="open = false"
              />
              <UButton
                v-if="job.file"
                label="Download"
                icon="i-lucide-download"
                :aria-label="'Download ' + job.file.name"
                size="sm"
                variant="soft"
                class="shrink-0"
                :loading="pending === job.id"
                :disabled="!!pending"
                @click="perform(job)"
              />
            </div>
          </li>
        </ul>
      </template>
    </template>
    <template v-if="!showingApprovals" #footer>
      <span class="text-sm text-muted"
        >Page {{ page }} of {{ Math.max(1, Math.ceil(history.totalElements / pageSize)) }}</span
      >
      <div class="flex gap-2">
        <UButton
          color="neutral"
          variant="outline"
          label="Previous"
          aria-label="Previous page"
          :disabled="loading || page === 1"
          @click="goToPage(page - 1)"
        />
        <UButton
          color="neutral"
          variant="outline"
          label="Next"
          aria-label="Next page"
          :disabled="loading || !!error || page * pageSize >= history.totalElements"
          @click="goToPage(page + 1)"
        />
      </div>
    </template>
  </USlideover>
</template>

<style scoped>
progress:not(:indeterminate) {
  appearance: none;
  background: var(--color-uzazure-100);
}
progress::-webkit-progress-bar {
  background: var(--color-uzazure-100);
}
progress::-webkit-progress-value {
  background: var(--ui-primary);
  border-radius: inherit;
}
progress::-moz-progress-bar {
  background: var(--ui-primary);
  border-radius: inherit;
}
</style>
