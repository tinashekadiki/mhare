<!-- Author: Tinashe K -->
<script setup lang="ts">
import { computed, ref, watch } from "vue";
import { collectionParams, type CollectionQuery } from "../../utils/register-page";
const props = defineProps<{
  label: string;
  total: number;
  query: CollectionQuery;
  fields: Record<string, string>;
  statuses: string[];
}>();
const emit = defineEmits<{ change: [query: CollectionQuery] }>();
const search = ref(props.query.search);
function change(patch: Partial<CollectionQuery>) {
  emit("change", { ...props.query, page: 0, ...patch });
}
const table = computed(() => {
  // EmharePaginatedTable emits the new size followed by page 1. Send one combined query.
  let size = props.query.size;
  return {
    manualPagination: true,
    page: props.query.page + 1,
    pageSize: size,
    totalRecords: props.total,
    reportFilters: collectionParams(props.query),
    "onUpdate:page": (page: number) => change({ page: page - 1, size }),
    "onUpdate:pageSize": (next: number) => {
      size = next;
    },
  };
});
watch(search, (value, _, onCleanup) => {
  const timer = setTimeout(() => change({ search: value.trim() }), 250);
  onCleanup(() => clearTimeout(timer));
});
</script>
<template>
  <div class="flex flex-wrap items-center gap-2 py-2">
    <UInput
      type="search"
      :aria-label="'Search ' + label"
      v-model="search"
      :placeholder="'Search ' + label"
      icon="i-lucide-search"
    />
    <USelect
      v-if="statuses.length"
      :aria-label="'Filter ' + label + ' by status'"
      :items="[
        { label: 'All statuses', value: 'ALL' },
        ...statuses.map((value) => ({ label: value.replaceAll('_', ' '), value })),
      ]"
      :model-value="query.status"
      @update:model-value="change({ status: $event })"
    />
    <USelect
      :aria-label="'Sort ' + label"
      :items="
        Object.entries(fields).map(([value, label]) => ({ label: 'Sort by ' + label, value }))
      "
      :model-value="query.sort"
      @update:model-value="change({ sort: $event })"
    />
    <UButton
      :aria-label="'Reverse ' + label + ' order'"
      variant="outline"
      color="neutral"
      :icon="query.direction === 'desc' ? 'i-lucide-arrow-down' : 'i-lucide-arrow-up'"
      @click="change({ direction: query.direction === 'asc' ? 'desc' : 'asc' })"
    />
    <template v-if="!$slots.default"
      ><span class="ml-auto text-xs text-muted"
        >{{ total }} {{ total === 1 ? "record" : "records" }}</span
      >
      <USelect
        v-if="total > 25"
        :aria-label="label + ' per page'"
        :items="[25, 50, 100]"
        :model-value="query.size"
        @update:model-value="change({ size: $event })"
      />
      <UPagination
        v-if="total > query.size"
        :page="query.page + 1"
        :total="total"
        :items-per-page="query.size"
        @update:page="change({ page: $event - 1 })"
      />
    </template>
  </div>
  <slot :table="table" />
</template>
