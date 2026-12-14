<script setup lang="ts">
// Author: Tinashe K
const props = defineProps<{
  title: string;
  kind: string;
  recordColumn?: string;
  rows: object[];
  columns: object[];
  loading: boolean;
  error: string;
}>();
</script>

<template>
  <EmhareRegisterPanel :title="props.title" :record-count="props.rows.length">
    <UAlert v-if="props.error" color="error" :title="props.error" />
    <EmharePaginatedTable
      v-else
      :data="props.rows"
      :columns="props.columns"
      :loading="props.loading"
      :record-kind="props.kind"
      :record-column="props.recordColumn ?? 'name'"
    >
      <template #status-cell><EmhareStatusPill label="Deleted" /></template>
      <template #empty>
        <div class="py-8 text-center text-sm text-muted">No deleted records.</div>
      </template>
    </EmharePaginatedTable>
  </EmhareRegisterPanel>
</template>
