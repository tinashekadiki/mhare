<script setup lang="ts">
// Author: Tinashe K
import type { useAcademicPeriodContext } from "../../../composables/useAcademicPeriodContext";
import EmhareRemoteSelect from "../../forms/EmhareRemoteSelect.vue";

defineProps<{ context: ReturnType<typeof useAcademicPeriodContext> }>();
</script>

<template>
  <div class="flex flex-wrap items-center gap-2 text-sm">
    <span class="font-medium text-highlighted">Academic period</span>
    <EmhareRemoteSelect
      aria-label="Filter by academic period"
      class="w-full sm:w-72"
      placeholder="All periods"
      resource="academicPeriods"
      :model-value="context.selectedAcademicPeriodId.value"
      @update:model-value="context.selectAcademicPeriod"
    />
    <UButton
      v-if="context.selectedAcademicPeriodId.value"
      aria-label="Clear academic period"
      icon="i-lucide-x"
      color="neutral"
      variant="ghost"
      @click="context.selectAcademicPeriod(null)"
    />
  </div>
</template>
