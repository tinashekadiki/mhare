<script setup lang="ts">
// Author: Tinashe K
import { computed } from "vue";
const props = defineProps<{
  title: string;
  state: string;
  detail?: string;
  completed?: number;
  total?: number;
  onDismiss?: () => void;
  onRetry?: () => void;
}>();
const phase = computed(() => {
  switch (props.state.toLowerCase()) {
    case "":
    case "idle":
      return null;
    case "queued":
    case "pending":
      return { label: "Queued", icon: "i-lucide-clock", tone: "text-primary", working: true };
    case "succeeded":
    case "completed":
    case "success":
      return {
        label: "Complete",
        icon: "i-lucide-circle-check",
        tone: "text-success",
        working: false,
      };
    case "failed":
    case "error":
    case "expired":
      return { label: "Failed", icon: "i-lucide-circle-alert", tone: "text-error", working: false };
    default:
      return {
        label: "In progress",
        icon: "i-lucide-loader-circle",
        tone: "text-primary",
        working: true,
      };
  }
});
const failed = computed(() => phase.value?.label === "Failed");
const percent = computed(() => {
  const { total, completed } = props;
  if (
    !total ||
    total < 0 ||
    !Number.isFinite(total) ||
    completed === undefined ||
    !Number.isFinite(completed)
  )
    return undefined;
  return Math.min(100, Math.max(0, Math.floor((100 * completed) / total)));
});
</script>

<template>
  <section
    v-if="phase"
    class="rounded-lg border border-default bg-default p-3 shadow-xs"
    :aria-label="title"
  >
    <div class="flex items-start gap-3">
      <div
        class="grid size-9 shrink-0 place-items-center rounded-lg bg-elevated"
        :class="phase.tone"
      >
        <UIcon
          :name="phase.icon"
          class="size-5"
          :class="{ 'motion-safe:animate-spin': phase.label === 'In progress' }"
          aria-hidden="true"
        />
      </div>
      <div class="min-w-0 flex-1" :role="failed ? 'alert' : 'status'" aria-atomic="true">
        <div class="flex flex-wrap items-baseline justify-between gap-x-3 gap-y-1">
          <h3 class="text-sm font-semibold text-highlighted">{{ title }}</h3>
          <span class="text-xs font-medium tabular-nums" :class="phase.tone"
            >{{ phase.label
            }}<span v-if="phase.working && percent !== undefined"> · {{ percent }}%</span></span
          >
        </div>
        <p v-if="detail" class="mt-0.5 text-xs text-muted">{{ detail }}</p>
        <div
          v-if="phase.working"
          role="progressbar"
          :aria-label="title"
          :aria-valuenow="percent"
          aria-valuemin="0"
          aria-valuemax="100"
          class="mt-2 h-1.5 overflow-hidden rounded-full bg-elevated"
        >
          <div
            class="h-full rounded-full bg-primary motion-safe:transition-[width]"
            :class="{ 'job-pulse': percent === undefined }"
            :style="percent === undefined ? undefined : { width: percent + '%' }"
          />
        </div>
      </div>
      <button
        v-if="failed && onRetry"
        type="button"
        class="rounded-md border border-default px-2 py-1 text-xs font-medium text-primary hover:bg-elevated"
        @click="onRetry()"
      >
        Retry
      </button>
      <button
        v-if="!phase.working && onDismiss"
        type="button"
        class="rounded-md p-1 text-muted hover:bg-elevated"
        aria-label="Dismiss"
        @click="onDismiss()"
      >
        <UIcon name="i-lucide-x" class="size-4" />
      </button>
    </div>
  </section>
</template>
<style scoped>
.job-pulse {
  width: 38%;
}
@media (prefers-reduced-motion: no-preference) {
  .job-pulse {
    animation: job-progress 1.6s ease-in-out infinite alternate;
  }
  @keyframes job-progress {
    to {
      transform: translateX(163%);
    }
  }
}
</style>
