<!-- Author: Tinashe K -->
<script setup lang="ts">
import { useTaskActivity } from "../../composables/useTaskActivity";
import { reportStages, reportPhase } from "../../utils/report-downloads";
import { isActiveTask } from "../../utils/background-tasks";

const {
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
    title="Background tasks"
    description="Reports open in preview. Admissions and module previews are available for 30 minutes."
    :ui="{
      content: 'w-screen max-w-full sm:max-w-[32rem]',
      body: 'p-0 sm:p-0',
      footer: 'justify-between py-3 sm:py-3',
    }"
  >
    <UButton
      icon="i-lucide-list-checks"
      title="Background tasks"
      :aria-label="'Background tasks, ' + history.activeCount + ' active'"
      :color="history.activeCount ? 'primary' : 'neutral'"
      :variant="history.activeCount ? 'soft' : 'ghost'"
    >
      <span class="hidden xl:inline">Tasks</span>
      <span
        v-if="history.activeCount"
        class="min-w-5 rounded-full bg-primary px-1 text-center text-xs font-bold leading-5 text-white"
      >
        {{ history.activeCount }}
      </span>
    </UButton>
    <template #body>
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
    <template #footer>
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
