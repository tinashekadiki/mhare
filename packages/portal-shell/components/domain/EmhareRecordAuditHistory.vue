<script setup lang="ts">
// Author: Tinashe K
import type { RecordAudit } from "../../types/record-audit";

const props = defineProps<{ history: RecordAudit; actorNames?: Record<string, string> }>();
const dates = new Intl.DateTimeFormat("en-ZW", {
  dateStyle: "medium",
  timeStyle: "short",
  timeZone: "Africa/Harare",
});
function actorLabel(actorId: string | null | undefined) {
  if (!actorId) return "Actor not recorded";
  return props.actorNames?.[actorId] ?? actorId;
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
      v-if="props.history.entries.length"
      class="divide-y divide-default"
      aria-label="History, newest first"
    >
      <li
        v-for="(entry, index) in props.history.entries"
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
    <p v-else class="p-4 text-sm text-muted">No revision entries are available for this record.</p>
  </section>
</template>
