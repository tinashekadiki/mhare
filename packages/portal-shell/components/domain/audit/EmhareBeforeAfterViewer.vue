<script setup lang="ts">
defineProps<{
  changes: Array<{
    field: string;
    before?: string | number | null;
    after?: string | number | null;
  }>;
}>();
</script>

<template>
  <EmharePaginatedTable
    :data="changes"
    :columns="[
      { accessorKey: 'field', header: 'Field' },
      { accessorKey: 'before', header: 'Before' },
      { accessorKey: 'after', header: 'After' },
    ]"
    ><template #field-cell="{ row: { original: change } }"
      ><div class="font-medium text-highlighted">{{ change.field }}</div></template
    >
    <template #before-cell="{ row: { original: change } }"
      ><div class="text-muted">{{ change.before ?? "Blank" }}</div></template
    >
    <template #after-cell="{ row: { original: change } }"
      ><div class="text-highlighted">{{ change.after ?? "Blank" }}</div></template
    >
  </EmharePaginatedTable>
</template>
