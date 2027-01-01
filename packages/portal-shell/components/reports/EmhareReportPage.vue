<script setup lang="ts">
// Author: Tinashe K
import { computed } from "vue";
import {
  reportFormats,
  reportStages,
  type ReportFormat,
  type ReportPhase,
} from "../../utils/report-downloads";

const props = defineProps<{
  phase: ReportPhase;
  format?: ReportFormat;
  action?: string;
  disabled?: boolean;
  plain?: boolean;
  title?: string;
  actionGroup?: string;
}>();
defineEmits<{
  "update:format": [value: ReportFormat];
  generate: [];
}>();
const stage = computed(() => reportStages[props.phase]);
const busy = computed(() => stage.value[0] < 4 && props.phase !== "failed");
</script>

<template>
  <div class="min-w-0 space-y-3">
    <slot name="filters" />
    <section
      v-if="!plain"
      aria-label="Report preview"
      class="emhare-panel flex flex-wrap items-center gap-x-5 gap-y-3 px-4 py-3"
    >
      <div class="flex min-w-48 flex-1 flex-col gap-1.5">
        <div class="flex flex-wrap items-center justify-between gap-2 text-sm">
          <h2 class="font-semibold text-highlighted">{{ title || "Report preview" }}</h2>
          <span
            role="status"
            aria-live="polite"
            class="text-xs font-medium tabular-nums"
            :class="phase === 'failed' ? 'text-error' : 'text-muted'"
            >{{ stage[1] }}<template v-if="busy"> · {{ stage[0] }}/4</template></span
          >
        </div>
        <progress
          class="h-1 w-full appearance-none overflow-hidden rounded-full bg-elevated text-primary"
          aria-label="Report progress"
          :aria-valuetext="stage[1]"
          :value="stage[0]"
          max="4"
        />
      </div>
      <div
        v-if="action || $slots.actions"
        role="group"
        :aria-label="actionGroup || 'Report downloads'"
        class="flex flex-wrap items-center gap-2"
      >
        <slot name="actions" />
        <template v-if="action">
          <USelect
            :model-value="format"
            :items="reportFormats"
            aria-label="Download format"
            class="w-28"
            :disabled="busy"
            @update:model-value="$emit('update:format', $event)"
          />
          <UButton
            :label="action"
            icon="i-lucide-file-down"
            color="primary"
            :disabled="disabled || busy"
            @click="$emit('generate')"
          />
        </template>
        <slot name="secondary" />
      </div>
    </section>
    <slot name="messages" />
    <div v-if="!plain" class="min-w-0 space-y-3" :aria-busy="busy">
      <slot />
    </div>
    <slot v-else />
    <slot name="history" />
  </div>
</template>

<style scoped>
progress {
  border: 0;
}
progress::-webkit-progress-bar {
  background: var(--ui-bg-elevated);
}
progress::-webkit-progress-value {
  background: currentColor;
}
progress::-moz-progress-bar {
  background: currentColor;
}
</style>
