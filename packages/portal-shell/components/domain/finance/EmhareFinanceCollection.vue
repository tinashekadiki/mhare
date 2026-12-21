<script setup lang="ts">
// Author: Tinashe K
import { ref, computed, watch } from "vue";
const props = defineProps<{
  register: {
    items: any[];
    total: number;
    loadPage: (
      page: number,
      size: number,
      params: Record<string, string>,
    ) => Promise<{ items: any[]; totalElements: number }>;
  };
  fields: string[];
}>();
const page = ref(1);
const size = ref(25);
const search = ref("");
const sort = ref("");
const direction = ref("asc");
const remote = ref<{ items: any[]; totalElements: number }>();
const failed = ref(false);
const pending = ref(false);
const items = computed(() => remote.value?.items ?? props.register.items);
const total = computed(() => remote.value?.totalElements ?? props.register.total);
watch([search, sort, direction, size, () => props.register.items], () => {
  page.value = 1;
});
watch(
  [search, sort, direction, size, page, () => props.register.items],
  (_, previous, onCleanup) => {
    remote.value = undefined;
    pending.value = false;
    failed.value = false;
    if (page.value === 1 && size.value === 25 && !search.value && !sort.value) return;
    pending.value = true;
    let stale = false;
    const run = async () => {
      try {
        const result = await props.register.loadPage(page.value - 1, size.value, {
          search: search.value.trim(),
          sort: sort.value,
          direction: direction.value,
        });
        if (!stale) remote.value = result;
      } catch {
        if (!stale) failed.value = true;
      } finally {
        if (!stale) pending.value = false;
      }
    };
    const timer = search.value !== previous[0] ? setTimeout(run, 250) : undefined;
    if (!timer) void run();
    onCleanup(() => {
      stale = true;
      clearTimeout(timer);
    });
  },
);
</script>
<template>
  <div class="min-w-0">
    <div class="flex flex-wrap gap-2 p-2">
      <input
        type="search"
        v-model="search"
        aria-label="Search register"
        placeholder="Search register…"
        class="rounded border border-muted bg-default px-2 py-1 text-sm"
      />
      <select
        v-model="sort"
        aria-label="Sort by"
        class="rounded border border-muted bg-default text-sm"
      >
        <option value="">Default order</option>
        <option v-for="field in fields" :key="field" :value="field">
          {{ field.replace(/([A-Z])/g, " $1") }}
        </option>
      </select>
      <button
        v-if="sort"
        class="text-sm text-primary"
        @click="direction = direction === 'asc' ? 'desc' : 'asc'"
      >
        {{ direction === "asc" ? "Ascending" : "Descending" }}
      </button>
    </div>
    <p v-if="failed" role="alert" class="p-4 text-error">
      Unable to load this page. Retry the search.
    </p>
    <p v-else-if="pending" class="p-4 text-muted">Loading…</p>
    <p v-else-if="remote && !items.length" class="p-4 text-muted">No matches.</p>
    <slot v-else :items="items" />
    <div v-if="total" class="flex flex-wrap items-center justify-end gap-3 p-2 text-sm text-muted">
      <span>{{ total }} {{ total === 1 ? "record" : "records" }}</span>
      <select
        v-if="total > 10"
        v-model.number="size"
        aria-label="Records per page"
        class="rounded border border-muted bg-default text-sm"
      >
        <option v-for="n in [10, 25, 50, 100]" :key="n" :value="n">{{ n }} per page</option>
      </select>
      <UPagination v-if="total > size" v-model:page="page" :items-per-page="size" :total="total" />
    </div>
  </div>
</template>
