<!-- Author: Tinashe K -->
<script setup lang="ts">
import { useImportActivity } from "../../composables/useImportActivity";
import { importJobDestination, importJobStatus, isActiveImport } from "../../utils/import-jobs";

const { open, search, page, pageSize, history, loading, error, refresh, goToPage } =
  useImportActivity();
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
    title="Import activity"
    description="Open a preview or import to review its results. Results are available for 24 hours after completion."
    :ui="{
      content: 'w-screen max-w-full sm:max-w-[30rem]',
      body: 'p-0 sm:p-0',
      footer: 'justify-between py-3 sm:py-3',
    }"
  >
    <UButton
      icon="i-lucide-file-spreadsheet"
      title="Import activity"
      :aria-label="'Import activity, ' + history.activeCount + ' active'"
      :color="history.activeCount ? 'primary' : 'neutral'"
      :variant="history.activeCount ? 'soft' : 'ghost'"
    >
      <span class="hidden xl:inline">Imports</span>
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
            placeholder="Search imports"
            aria-label="Search imports"
          />
          <UButton
            icon="i-lucide-refresh-cw"
            variant="outline"
            color="neutral"
            :loading="loading"
            aria-label="Refresh imports"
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
        {{
          loading ? "Loading imports…" : search.trim() ? "No matching imports" : "No recent imports"
        }}
      </p>
      <ul class="divide-y divide-emhare-border" :aria-busy="loading">
        <li v-for="job in history.items" :key="job.id">
          <NuxtLink
            :to="importJobDestination(job)"
            class="group flex items-center gap-3 px-4 py-4 text-sm hover:bg-emhare-canvas focus-visible:outline-2 focus-visible:-outline-offset-2 focus-visible:outline-primary"
            @click="open = false"
          >
            <div class="min-w-0 flex-1 space-y-1">
              <div class="flex flex-wrap items-center justify-between gap-1.5">
                <span class="break-words text-xs text-muted"
                  >{{ job.label }} · {{ job.mode === "PREVIEW" ? "Preview" : "Import" }}</span
                >
                <span
                  class="rounded-md px-2 py-0.5 text-xs font-medium"
                  :class="badgeTone[importJobStatus(job).color]"
                  >{{ importJobStatus(job).label }}</span
                >
              </div>
              <p
                class="font-semibold text-emhare-ink [overflow-wrap:anywhere] group-hover:text-primary"
              >
                {{ job.filename }}
              </p>
              <progress
                v-if="isActiveImport(job)"
                class="block h-1.5 w-full overflow-hidden rounded-full accent-primary"
                :max="job.total || 1"
                :value="job.total ? job.completed : undefined"
                :aria-label="'Progress for ' + job.filename"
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
                <span v-if="isActiveImport(job) && job.total"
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
            <UIcon
              name="i-lucide-chevron-right"
              class="size-4 shrink-0 text-muted group-hover:text-primary"
              aria-hidden="true"
            />
          </NuxtLink>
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
          :disabled="loading || page * pageSize >= history.totalElements"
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
