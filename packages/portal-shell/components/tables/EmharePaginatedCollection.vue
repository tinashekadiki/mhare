<script setup lang="ts">
const props = withDefaults(
  defineProps<{
    showPagination?: boolean;
    items: any[];
    initialPageSize?: number;
    pageSizeOptions?: number[];
  }>(),
  {
    showPagination: true,
    initialPageSize: 25,
    pageSizeOptions: () => [10, 25, 50, 100],
  },
);

const page = ref(1);
const pageSize = ref(props.initialPageSize);
const pageCount = computed(() => Math.max(1, Math.ceil(props.items.length / pageSize.value)));
const paginatedItems = computed(() => {
  const start = (page.value - 1) * pageSize.value;
  return props.items.slice(start, start + pageSize.value);
});
const pageSizeItems = computed(() =>
  props.pageSizeOptions.map((value) => ({
    label: `${value} per page`,
    value,
  })),
);

watch(
  () => props.items,
  () => {
    page.value = 1;
  },
);

watch(pageSize, () => {
  page.value = 1;
});
</script>

<template>
  <div class="min-w-0" data-emhare-paginated-collection>
    <slot :items="paginatedItems" :page="page" :page-size="pageSize" :total="items.length" />
    <div
      v-if="showPagination && items.length"
      class="mt-3 flex flex-wrap items-center justify-between gap-3 border-t border-muted pt-3 text-sm text-muted"
      data-emhare-pagination
    >
      <span>
        {{ (page - 1) * pageSize + 1 }}–{{ Math.min(page * pageSize, items.length) }} of
        {{ items.length }} {{ items.length === 1 ? "record" : "records"
        }}<template v-if="pageCount > 1"> · Page {{ page }} of {{ pageCount }}</template>
      </span>
      <div class="flex flex-wrap items-center justify-end gap-2">
        <select
          v-if="pageCount > 1 || items.length > Math.min(...pageSizeOptions)"
          v-model.number="pageSize"
          aria-label="Records per page"
          class="min-h-8 w-36 rounded-md border border-muted bg-default px-2.5 py-1.5 text-sm text-highlighted outline-none focus-visible:ring-2 focus-visible:ring-primary"
        >
          <option v-for="item in pageSizeItems" :key="item.value" :value="item.value">
            {{ item.label }}
          </option>
        </select>
        <UPagination
          v-if="pageCount > 1"
          :page="page"
          :items-per-page="pageSize"
          :total="items.length"
          @update:page="page = $event"
        />
      </div>
    </div>
  </div>
</template>
