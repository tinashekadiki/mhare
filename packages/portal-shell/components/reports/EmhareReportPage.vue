<script setup lang="ts">
// Author: Tinashe K
import EmhareReportSteps from "./EmhareReportSteps.vue";
defineProps<{
  plain?: boolean;
  disabled?: boolean;
  loading?: boolean;
  error?: string;
  action?: string;
}>();
defineEmits<{ generate: [] }>();
</script>
<template>
  <div class="min-w-0 space-y-3">
    <section v-if="!plain" aria-label="Generate report" class="emhare-panel space-y-4 p-4">
      <EmhareReportSteps :step="0" />
      <slot name="filters" />
      <div class="flex flex-wrap items-center gap-2">
        <slot name="actions" />
        <div class="flex-1" />
        <slot name="secondary" />
        <UButton
          v-if="action"
          icon="i-lucide-file-chart-column"
          :label="action"
          :loading="loading"
          :disabled="disabled || loading"
          @click="$emit('generate')"
        />
      </div>
      <UAlert v-if="error" color="error" :description="error" title="Report unavailable" />
    </section>
    <slot name="messages" /><slot /><slot name="history" />
  </div>
</template>
