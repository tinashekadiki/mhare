<script setup lang="ts">
// Author: Tinashe K
import { ref, useId, watch } from "vue";
import EmhareReportPage from "./EmhareReportPage.vue";
import EmhareRecentReports from "./EmhareRecentReports.vue";
defineProps<{
  title: string;
  source: "reports" | "overview";
  code: string;
  readOnly?: boolean;
  disabled?: boolean;
  loading?: boolean;
  error?: string;
}>();
defineEmits<{ generate: [] }>();
const history = ref(false);
const open = defineModel<boolean>("open", { default: false });
const id = useId();
watch(open, () => {
  history.value = false;
});
</script>
<template>
  <div
    class="mx-2 my-2 min-w-0 overflow-hidden rounded-lg border border-primary/20"
    data-table-report
  >
    <button
      type="button"
      class="flex w-full items-center gap-2 border-l-4 border-[#CB920E] bg-primary/5 px-3 py-2.5 text-left text-sm font-semibold text-primary hover:bg-primary/10 focus-visible:ring-2 focus-visible:ring-inset"
      :aria-expanded="open"
      :aria-controls="id"
      @click="open = !open"
    >
      <UIcon name="i-lucide-file-chart-column" class="size-4 shrink-0" />
      Report generator
      <span
        class="hidden min-w-0 truncate border-l border-accented pl-3 text-xs font-normal text-muted sm:block"
        >{{ title }}</span
      >
      <UIcon
        class="ml-auto size-4 shrink-0"
        :name="open ? 'i-lucide-chevron-up' : 'i-lucide-chevron-down'"
      />
    </button>
    <div :id="id" v-show="open">
      <EmhareReportPage
        v-if="open"
        :action="readOnly ? undefined : 'Generate'"
        :loading="loading"
        :disabled="disabled"
        :error="error"
        @generate="$emit('generate')"
      >
        <template #filters><slot name="filters" /></template>
        <template #actions>
          <slot name="actions" />
          <UButton
            v-if="!readOnly"
            type="button"
            label="Recent reports"
            size="sm"
            variant="link"
            :aria-expanded="history"
            @click="history = !history"
          />
        </template>
        <template #secondary><slot name="secondary" /></template>
        <template #history>
          <EmhareRecentReports v-if="history" :source="source" :codes="[code]" />
        </template>
      </EmhareReportPage>
    </div>
  </div>
</template>
