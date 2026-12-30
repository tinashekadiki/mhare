<script setup lang="ts">
// Author: Tinashe K
import { computed, ref, watch, onBeforeUnmount } from "vue";
import {
  registerRecordsById,
  requestRegisterPage,
  type RegisterParams,
} from "../../utils/register-page";
defineOptions({ inheritAttrs: false });
type Choice = { label: string; value: string };
type RecordChoice = {
  id: string;
  name?: string;
  code?: string;
  versionCode?: string;
  status?: string;
  moduleCode?: string;
  moduleName?: string;
};
type Selection = string | string[] | null | undefined;
const props = withDefaults(
  defineProps<{
    resource: string;
    params?: RegisterParams;
    modelValue?: Selection;
    multiple?: boolean;
    closeOnSelect?: boolean;
    items?: Choice[];
    lookup?: boolean;
    placeholder?: string;
    formatLabel?: (item: any) => string;
  }>(),
  { lookup: true },
);
const emit = defineEmits<{
  "update:modelValue": [value: any];
  selected: [record: any];
}>();
const api = useEmhareApi();
const open = ref(false);
const term = ref("");
const matches = ref<RecordChoice[]>([]);
const selected = ref<RecordChoice[]>([]);
const loading = ref(false);
const error = ref(false);
const page = ref(0);
const total = ref(0);
const scope = computed(() => JSON.stringify([props.resource, props.params, props.lookup]));
const rows = computed(() => [...matches.value, ...selected.value]);
const options = computed(() => {
  const entries = new Map<string, Choice>();
  for (const item of props.items ?? []) entries.set(item.value, item);
  for (const row of rows.value)
    entries.set(row.id, {
      label:
        props.formatLabel?.(row) ??
        (row.versionCode
          ? [row.versionCode, row.status]
          : [row.code ?? row.moduleCode, row.name ?? row.moduleName]
        )
          .filter(Boolean)
          .join(" · "),
      value: row.id,
    });
  return [...entries.values()];
});
const visibleOptions = computed(() => {
  if (!open.value) return options.value;
  const ids = new Set(matches.value.map((row) => row.id));
  for (const item of props.items ?? []) ids.add(item.value);
  return options.value.filter((item) => ids.has(item.value));
});
const selectedLabel = computed(() => {
  const ids = Array.isArray(props.modelValue) ? props.modelValue : [props.modelValue];
  const labels = new Map(options.value.map((item) => [item.value, item.label]));
  return ids
    .map((id) => labels.get(id ?? ""))
    .filter(Boolean)
    .join(", ");
});
function recordsFor(value: Selection) {
  const ids = Array.isArray(value) ? value : [value];
  return rows.value.filter(
    (row, index, rows) =>
      ids.includes(row.id) && rows.findIndex((item) => item.id === row.id) === index,
  );
}
function choose(value: Selection) {
  const records = recordsFor(value);
  selected.value = records;
  if (props.closeOnSelect) open.value = false;
  emit("update:modelValue", value ?? (props.multiple ? [] : ""));
  emit("selected", props.multiple ? records : records[0]);
}
let hydration = 0;
watch(
  [scope, () => props.modelValue],
  async ([current, value], [previous]) => {
    const ticket = ++hydration;
    if (current !== previous) selected.value = [];
    const ids = Array.isArray(value) ? value : [value];
    const known = current === previous ? recordsFor(value) : [];
    selected.value = known;
    const missing = ids.filter(
      (id) =>
        id &&
        !known.some((row) => row.id === id) &&
        !props.items?.some((item) => item.value === id),
    );
    if (!missing.length) return;
    try {
      const found = await registerRecordsById<RecordChoice>(
        api,
        props.resource,
        missing,
        props.lookup,
        props.params,
      );
      if (ticket === hydration) selected.value = [...known, ...found];
    } catch {
      if (ticket === hydration) error.value = true;
    }
  },
  { immediate: true, deep: true },
);
let timer: ReturnType<typeof setTimeout>;
let generation = 0;
async function load(index: number) {
  const ticket = ++generation;
  loading.value = true;
  error.value = false;
  try {
    const response = await requestRegisterPage<RecordChoice>(
      api,
      props.resource,
      { ...props.params, page: index, search: term.value.trim() },
      props.lookup,
    );
    if (ticket !== generation) return;
    matches.value = response.items;
    total.value = response.totalElements;
    page.value = index;
  } catch {
    if (ticket === generation) error.value = true;
  } finally {
    if (ticket === generation) loading.value = false;
  }
}
watch(
  [open, term, scope],
  ([visible, search, currentScope], [wasOpen, oldSearch, previousScope]) => {
    clearTimeout(timer);
    generation++;
    // A menu can close before it emits the chosen ID. Keep that page until the
    // next search or scope change so the selection still includes its record.
    if (visible || currentScope !== previousScope) matches.value = [];
    total.value = 0;
    loading.value = false;
    if (!visible) {
      term.value = "";
      return;
    }
    if (wasOpen && oldSearch !== search) timer = setTimeout(() => load(0), 250);
    else void load(0);
  },
);
onBeforeUnmount(() => {
  generation++;
  hydration++;
  clearTimeout(timer);
});
</script>
<template>
  <USelectMenu
    v-bind="$attrs"
    v-model:open="open"
    v-model:search-term="term"
    :model-value="modelValue ?? undefined"
    :multiple="multiple"
    :placeholder="placeholder"
    :items="visibleOptions"
    value-key="value"
    ignore-filter
    :loading="loading"
    @update:model-value="choose"
  >
    <template #default="slotProps">
      <span v-if="selectedLabel" data-slot="value" :class="slotProps?.ui?.value()">{{
        selectedLabel
      }}</span>
      <span v-else data-slot="placeholder" :class="slotProps?.ui?.placeholder()">{{
        placeholder || " "
      }}</span>
    </template>
    <template #content-bottom>
      <div v-if="error" class="p-2 text-error" role="alert">
        Could not load options. <button type="button" @click.stop="load(0)">Retry</button>
      </div>
      <div v-else-if="total > 25" class="flex items-center justify-between gap-2 p-2 text-xs">
        <button v-if="page" type="button" :disabled="loading" @click.stop="load(page - 1)">
          Previous
        </button>
        <span>{{ page * 25 + 1 }}–{{ page * 25 + matches.length }} of {{ total }}</span>
        <button
          v-if="(page + 1) * 25 < total"
          type="button"
          :disabled="loading"
          @click.stop="load(page + 1)"
        >
          Next
        </button>
      </div>
    </template>
  </USelectMenu>
</template>
