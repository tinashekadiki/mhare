<script setup lang="ts">
// Author: Tinashe K
import { computed, ref, watch } from "vue";
import {
  requestRegisterPage,
  registerRecordsById,
  type RegisterParams,
} from "../../utils/register-page";
import type { ProgrammeSummary } from "../../types/academic";
type Programme = Pick<ProgrammeSummary, "id" | "name" | "code" | "programmeLevelId" | "status">;
const emit = defineEmits<{ selected: [rows: Programme[]] }>();

type ProgrammeOption = { value: string; label: string; description?: string };
const props = defineProps<{
  label: string;
  items?: ProgrammeOption[];
  params?: RegisterParams;
  disabled?: boolean;
}>();
const selectedIds = defineModel<string[]>({ required: true });
// Both the intake and application route APIs accept up to 500 explicit mappings.
const maximumSelections = 500;
const pageSize = 25;
const searchQuery = ref("");
const selectedOnly = ref(false);
const requestedPage = ref(1);
const selected = computed(() => new Set(selectedIds.value));
const api = props.params ? useEmhareApi() : null;
const remotePage = ref<Programme[]>([]);
const selectedRows = ref<Programme[]>([]);
const bulkRows = ref<Programme[]>([]);
const remoteTotal = ref(0);
const busy = ref(false);
const failed = ref(false);
const remote = computed(() => Boolean(api) && !selectedOnly.value);
const parameters = computed(() => JSON.stringify(props.params));
function option(record: Programme): ProgrammeOption {
  return { label: record.code + " · " + record.name, value: record.id };
}
let revision = 0;
let selectionRevision = 0;
async function fetchPage(size: number, index: number) {
  const ticket = ++revision;
  busy.value = true;
  failed.value = false;
  try {
    const result = await requestRegisterPage<Programme>(
      api!,
      "programmes",
      { ...props.params, page: index, size, search: searchQuery.value.trim() },
      true,
    );
    if (ticket !== revision) return;
    remoteTotal.value = result.totalElements;
    return result.items;
  } catch {
    if (ticket === revision) failed.value = true;
  } finally {
    if (ticket === revision) busy.value = false;
  }
}
async function refresh() {
  const rows = await fetchPage(pageSize, requestedPage.value - 1);
  if (!rows) return;
  remotePage.value = rows;
  // After a new search the visible page alone cannot tell whether every match is selected.
  const total = remoteTotal.value;
  if (total > pageSize && total <= 100 && selected.value.size >= total) {
    const matches = await fetchPage(100, 0);
    if (matches?.length === total) bulkRows.value = matches;
  }
}
if (api) {
  watch(
    [searchQuery, parameters, selectedOnly, () => props.disabled],
    () => {
      requestedPage.value = 1;
    },
    { flush: "sync" },
  );
  watch(
    [searchQuery, parameters, requestedPage, remote, () => props.disabled],
    ([search], [previous], cleanup) => {
      revision++;
      remotePage.value = [];
      bulkRows.value = [];
      remoteTotal.value = 0;
      busy.value = false;
      if (props.disabled || !remote.value) return;
      if (search === previous || previous === undefined) {
        void refresh();
        return;
      }
      const timer = setTimeout(refresh, 250);
      cleanup(() => clearTimeout(timer));
    },
    { immediate: true },
  );
  watch(
    selectedIds,
    async (ids) => {
      const ticket = ++selectionRevision;
      const cached = new Map(
        [...selectedRows.value, ...remotePage.value, ...bulkRows.value].map((row) => [row.id, row]),
      );
      const missing = ids.filter((id) => !cached.has(id));
      try {
        if (missing.length)
          for (const row of await registerRecordsById<Programme>(api, "programmes", missing))
            cached.set(row.id, row);
        if (ticket !== selectionRevision) return;
        selectedRows.value = ids.flatMap((id) => cached.get(id) ?? []);
        emit("selected", selectedRows.value);
      } catch {
        if (ticket === selectionRevision) failed.value = true;
      }
    },
    { immediate: true, deep: true },
  );
}
const matching = computed(() => {
  if (remote.value) return remotePage.value.map(option);
  const words = searchQuery.value.toLowerCase().trim().split(/\s+/).filter(Boolean);
  return (props.items ?? selectedRows.value.map(option)).filter(
    (item) =>
      (!selectedOnly.value || selected.value.has(item.value)) &&
      words.every((word) => item.label.toLowerCase().includes(word)),
  );
});
const count = computed(() => (remote.value ? remoteTotal.value : matching.value.length));
const pageCount = computed(() => Math.max(1, Math.ceil(count.value / pageSize)));
const page = computed(() => Math.min(requestedPage.value, pageCount.value));
const offset = computed(() => (page.value - 1) * pageSize);
const visible = computed(() =>
  remote.value ? matching.value : matching.value.slice(offset.value, offset.value + pageSize),
);
function selectionGroup(items: ProgrammeOption[]) {
  const additions = items
    .filter((item) => !selected.value.has(item.value))
    .map((item) => item.value);
  return {
    items,
    additions,
    allSelected: items.length > 0 && additions.length === 0,
    exceedsLimit: selected.value.size + additions.length > maximumSelections,
  };
}
const pageGroup = computed(() => selectionGroup(visible.value));
const matchingGroup = computed(() =>
  selectionGroup(remote.value ? bulkRows.value.map(option) : matching.value),
);
async function toggleMatches() {
  if (!remote.value || bulkRows.value.length) {
    toggleGroup(matchingGroup.value);
    return;
  }
  const rows = await fetchPage(100, 0);
  if (!rows || rows.length !== remoteTotal.value) return;
  bulkRows.value = rows;
  toggleGroup(matchingGroup.value);
}
watch([searchQuery, selectedOnly], () => {
  requestedPage.value = 1;
});
function toggleProgramme(id: string) {
  if (selected.value.has(id))
    selectedIds.value = selectedIds.value.filter((existing) => existing !== id);
  else if (selectedIds.value.length < maximumSelections)
    selectedIds.value = [...selectedIds.value, id];
}
function toggleGroup(group: ReturnType<typeof selectionGroup>) {
  if (group.allSelected) {
    const removals = new Set(group.items.map((item) => item.value));
    selectedIds.value = selectedIds.value.filter((id) => !removals.has(id));
  } else if (!group.exceedsLimit) {
    selectedIds.value = [...selectedIds.value, ...group.additions];
  }
}
</script>

<template>
  <fieldset :aria-label="label" :disabled="disabled" class="min-w-0 space-y-2">
    <label class="block">
      <span class="sr-only">Search programmes by code or name</span>
      <input
        v-model="searchQuery"
        type="search"
        placeholder="Search programmes by code or name"
        autocomplete="off"
        class="w-full rounded-md border border-accented bg-default px-3 py-2 text-sm text-highlighted placeholder:text-muted focus-visible:outline-2 focus-visible:outline-primary disabled:opacity-50"
      />
    </label>
    <div class="flex flex-wrap items-center justify-between gap-2 text-sm">
      <label class="inline-flex items-center gap-2">
        <input
          v-model="selectedOnly"
          type="checkbox"
          aria-label="Show selected programmes only"
          class="size-4 accent-primary"
        />
        Show selected only
      </label>
      <span class="font-medium text-primary" aria-live="polite"
        >{{ selectedIds.length }} selected</span
      >
    </div>
    <p v-if="failed" role="alert">
      Programmes could not be loaded. <button type="button" @click="refresh">Retry</button>
    </p>
    <p v-else-if="busy" role="status">Loading programmes…</p>
    <template v-else-if="visible.length">
      <div class="flex flex-wrap items-center justify-between gap-2 text-xs">
        <span aria-live="polite"
          >{{ offset + 1 }}–{{ offset + visible.length }} of {{ count }}</span
        >
        <button
          type="button"
          class="rounded px-1 py-1 font-semibold text-primary underline disabled:text-muted disabled:no-underline"
          :aria-label="
            pageGroup.allSelected
              ? 'Remove programmes on this page'
              : 'Select programmes on this page'
          "
          :disabled="pageGroup.exceedsLimit"
          @click="toggleGroup(pageGroup)"
        >
          {{ pageGroup.allSelected ? "Remove this page" : "Select this page" }}
        </button>
      </div>
      <button
        v-if="count > pageSize && (!remote || count <= 100)"
        type="button"
        :aria-label="
          matchingGroup.allSelected
            ? 'Remove all matching programmes'
            : 'Select all matching programmes'
        "
        :disabled="busy || matchingGroup.exceedsLimit"
        @click="toggleMatches"
        class="rounded border border-muted px-2 py-1.5 text-xs font-semibold text-primary disabled:text-muted disabled:opacity-60"
      >
        {{ matchingGroup.allSelected ? "Remove" : "Select" }} all {{ count }} matches
      </button>
      <ul class="max-h-64 divide-y divide-muted overflow-y-auto rounded-md border border-muted">
        <li v-for="item in visible" :key="item.value" data-programme-option>
          <label
            class="flex min-h-11 cursor-pointer items-start gap-2 px-3 py-2 text-sm hover:bg-elevated"
          >
            <input
              type="checkbox"
              :value="item.value"
              :aria-label="item.label"
              :checked="selected.has(item.value)"
              :disabled="!selected.has(item.value) && selectedIds.length >= maximumSelections"
              class="mt-0.5 size-4 shrink-0 accent-primary"
              @change="toggleProgramme(item.value)"
            />
            <span class="min-w-0 break-words"
              ><span class="font-medium">{{ item.label }}</span>
              <span v-if="item.description" class="block text-xs text-muted">{{
                item.description
              }}</span>
            </span>
          </label>
        </li>
      </ul>
      <div v-if="pageCount > 1" class="flex items-center justify-between gap-2 text-sm">
        <button
          type="button"
          aria-label="Previous programme page"
          :disabled="page === 1"
          class="rounded border border-muted px-3 py-2 disabled:opacity-45"
          @click="requestedPage = page - 1"
        >
          Previous
        </button>
        <span class="text-xs text-muted">Page {{ page }} of {{ pageCount }}</span>
        <button
          type="button"
          aria-label="Next programme page"
          :disabled="page === pageCount"
          class="rounded border border-muted px-3 py-2 disabled:opacity-45"
          @click="requestedPage = page + 1"
        >
          Next
        </button>
      </div>
    </template>
    <p v-else role="status" class="rounded-md border border-muted px-3 py-3 text-sm text-muted">
      {{
        searchQuery.trim()
          ? "No matching programmes. Try another code or name."
          : selectedOnly
            ? "No selected programmes."
            : "No eligible programmes."
      }}
    </p>
    <p
      v-if="matchingGroup.exceedsLimit || selectedIds.length >= maximumSelections"
      class="text-xs text-muted"
    >
      Up to 500 programmes can be selected. Narrow the search for bulk selection, or remove existing
      selections to make room.
    </p>
  </fieldset>
</template>
