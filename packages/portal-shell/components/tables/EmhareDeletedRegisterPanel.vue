<script setup lang="ts">
// Author: Tinashe K
const props = defineProps<{
  title: string;
  kind: string;
  recordColumn?: string;
  table?: { totalRecords: number };
  rows: object[];
  columns: object[];
  loading: boolean;
  error: string;
}>();
</script>

<template>
  <EmhareRegisterPanel
    :title="props.title"
    :record-count="props.table?.totalRecords ?? props.rows.length"
  >
    <UAlert v-if="props.error" color="error" :title="props.error" />
    <EmharePaginatedTable
      v-else
      v-bind="props.table"
      :data="props.rows"
      :columns="props.columns"
      :loading="props.loading"
      :record-kind="props.kind"
      :record-column="props.recordColumn ?? 'name'"
    >
      <template #status-cell><EmhareStatusPill label="Deleted" /></template>
      <template v-if="$slots.actions" #actions-cell="{ row }">
        <slot name="actions" :record="row.original" />
      </template>
      <template #empty>
        <div class="py-8 text-center text-sm text-muted">No deleted records.</div>
      </template>
    </EmharePaginatedTable>
  </EmhareRegisterPanel>
</template>
