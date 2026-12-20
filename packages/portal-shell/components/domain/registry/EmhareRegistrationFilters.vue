<script setup lang="ts">
// Author: Tinashe K
import { ref } from "vue";
defineProps<{ label: string; fields: Record<string, string> }>();
const emit = defineEmits<{ apply: [query: string] }>();
const search = ref("");
const filter = ref("");
const value = ref("");
const sort = ref("");
const direction = ref("asc");
function apply() {
  const query = new URLSearchParams();
  if (search.value.trim()) query.set("search", search.value.trim());
  if (filter.value && value.value.trim()) query.set("filter." + filter.value, value.value.trim());
  if (sort.value) {
    query.set("sort", sort.value);
    query.set("direction", direction.value);
  }
  emit("apply", query.toString());
}
</script>
<template>
  <div
    role="search"
    :aria-label="label"
    class="flex flex-wrap items-center gap-2 py-2 text-sm"
    @keydown.enter.prevent="apply"
  >
    <input
      v-model="search"
      type="search"
      :aria-label="'Search ' + label"
      :placeholder="'Search ' + label"
      class="rounded border border-muted bg-default p-1.5"
    />
    <select
      v-model="filter"
      aria-label="Filter by"
      class="rounded border border-muted bg-default p-1.5"
    >
      <option value="">Filter by</option>
      <option v-for="(title, key) in fields" :key="key" :value="key">{{ title }}</option>
    </select>
    <input
      v-if="filter"
      v-model="value"
      aria-label="Filter value"
      placeholder="Filter value"
      class="rounded border border-muted bg-default p-1.5"
    />
    <select
      v-model="sort"
      aria-label="Sort by"
      class="rounded border border-muted bg-default p-1.5"
    >
      <option value="">Default order</option>
      <option v-for="(title, key) in fields" :key="key" :value="key">{{ title }}</option>
    </select>
    <select
      v-if="sort"
      v-model="direction"
      aria-label="Direction"
      class="rounded border border-muted bg-default p-1.5"
    >
      <option value="asc">Ascending</option>
      <option value="desc">Descending</option>
    </select>
    <UButton label="Apply" type="button" variant="outline" @click="apply" />
  </div>
</template>
