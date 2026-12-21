<script setup lang="ts">
// Author: Tinashe K
import { computed, ref, watch } from "vue";
import type { RecordAudit } from "../../types/record-audit";

type AuditPage = { history: RecordAudit; actorNames?: Record<string, string> };
const props = defineProps<
  AuditPage & { loadPage?: (cursor: string) => Promise<AuditPage | null> }
>();
const cursors = ref<string[]>([]);
const olderPage = ref<AuditPage>();
const history = computed(() => olderPage.value?.history ?? props.history);
const loading = ref(false);
const failed = ref(false);
let generation = 0;
watch(
  () => props.history,
  () => {
    generation++;
    cursors.value = [];
    olderPage.value = undefined;
    failed.value = false;
    loading.value = false;
  },
);
async function move(older: boolean) {
  if (loading.value || !props.loadPage) return;
  const next = older ? [...cursors.value, history.value.nextCursor!] : cursors.value.slice(0, -1);
  const ticket = ++generation;
  loading.value = true;
  failed.value = false;
  try {
    const result = next.length ? await props.loadPage(next[next.length - 1]!) : props;
    if (ticket !== generation) return;
    if (!result) {
      failed.value = true;
      return;
    }
    cursors.value = next;
    olderPage.value = next.length ? result : undefined;
  } catch {
    if (ticket === generation) failed.value = true;
  } finally {
    if (ticket === generation) loading.value = false;
  }
}

const dates = new Intl.DateTimeFormat("en-ZW", {
  dateStyle: "medium",
  timeStyle: "short",
  timeZone: "Africa/Harare",
});
function actorLabel(actorId: string | null | undefined) {
  if (!actorId) return "Actor not recorded";
  return olderPage.value?.actorNames?.[actorId] ?? props.actorNames?.[actorId] ?? actorId;
}
function actionLabel(action: string) {
  const names: Record<string, string> = {
    CORRECTION_CREATED: "Correction draft created",
    PUBLICATION_REINSTATED: "Publication reinstated",
    APPROVED: "Approved",
    REJECTED: "Rejected",
    SUBMITTED: "Submitted for review",
  };
  return names[action] ?? action;
}
</script>

<template>
  <section aria-label="Audit history" class="rounded-lg border border-default bg-default">
    <div class="border-b border-default p-4">
      <h2 class="font-semibold text-highlighted">Audit history</h2>
      <p class="mt-1 text-xs text-muted">Times in Africa/Harare</p>
    </div>
    <dl class="grid gap-4 border-b border-default p-4 sm:grid-cols-2">
      <div>
        <dt class="text-xs text-muted">Created</dt>
        <dd class="text-sm font-semibold">
          <time :datetime="props.history.createdAt">{{
            dates.format(new Date(props.history.createdAt))
          }}</time>
        </dd>
        <dd class="break-all text-xs text-muted">
          <span class="font-medium">Actor</span> · {{ actorLabel(props.history.createdBy) }}
        </dd>
      </div>
      <div>
        <dt class="text-xs text-muted">Last updated</dt>
        <dd class="text-sm font-semibold">
          <time :datetime="props.history.updatedAt">{{
            dates.format(new Date(props.history.updatedAt))
          }}</time>
        </dd>
        <dd class="break-all text-xs text-muted">
          <span class="font-medium">Actor</span> · {{ actorLabel(props.history.updatedBy) }}
        </dd>
      </div>
    </dl>
    <ol
      v-if="history.entries.length"
      class="divide-y divide-default"
      aria-label="History, newest first"
    >
      <li
        v-for="(entry, index) in history.entries"
        :key="index"
        class="grid gap-2 p-4 sm:grid-cols-[10rem_minmax(0,1fr)]"
      >
        <time :datetime="entry.occurredAt" class="text-xs text-muted">{{
          dates.format(new Date(entry.occurredAt))
        }}</time>
        <div class="min-w-0">
          <h3 class="font-semibold text-highlighted">{{ actionLabel(entry.action) }}</h3>
          <p class="break-all text-xs text-muted">
            <span class="font-medium">Actor</span> · {{ actorLabel(entry.actor) }}
          </p>
          <p v-if="entry.reason" class="mt-1 text-sm">{{ entry.reason }}</p>
          <ul v-if="entry.changes.length" class="mt-1 space-y-2">
            <li
              v-for="change in entry.changes"
              :key="change.field"
              class="break-words text-sm text-muted"
            >
              <strong>{{ change.field }}</strong> · {{ change.previous ?? "Empty" }}
              <span aria-hidden="true"> → </span><span class="sr-only"> changed to </span>
              <strong>{{ change.current ?? "Empty" }}</strong>
            </li>
          </ul>
        </div>
      </li>
    </ol>
    <p v-else class="p-4 text-sm text-muted">No revision entries to display on this page.</p>
    <p v-if="failed" role="alert" class="p-3 text-sm text-error">
      Could not load audit history. Please try again.
    </p>
    <nav
      v-if="loadPage && (cursors.length || history.nextCursor)"
      aria-label="Audit history pages"
      class="flex flex-wrap items-center justify-between gap-2 border-t border-muted p-3"
    >
      <UButton
        label="Newer revisions"
        icon="i-lucide-chevron-left"
        color="neutral"
        variant="outline"
        :disabled="loading || !cursors.length"
        @click="move(false)"
      />
      <span class="text-xs text-muted" aria-live="polite">Page {{ cursors.length + 1 }}</span>
      <UButton
        label="Older revisions"
        trailing-icon="i-lucide-chevron-right"
        color="neutral"
        variant="outline"
        :disabled="loading || !history.nextCursor"
        @click="move(true)"
      />
    </nav>
  </section>
</template>
