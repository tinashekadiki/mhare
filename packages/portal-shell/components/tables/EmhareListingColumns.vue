<script setup lang="ts">
// Author: Tinashe K
import { computed, ref } from "vue";
import type { ListingField } from "../../utils/listing-columns";
const props = defineProps<{
  fields: ListingField[];
  visible: string[];
  loading: boolean;
  failed: boolean;
}>();
const emit = defineEmits<{ select: [keys: string[]]; retry: [] }>();
const query = ref("");
const groups = computed(() => {
  const results = new Map<string, ListingField[]>();
  for (const field of props.fields) {
    if (!field.label.toLowerCase().includes(query.value.trim().toLowerCase())) continue;
    const entries = results.get(field.group) ?? [];
    entries.push(field);
    results.set(field.group, entries);
  }
  return Array.from(results, ([name, items]) => ({ name, items }));
});
function toggle(key: string) {
  emit(
    "select",
    props.visible.includes(key) ? props.visible.filter((k) => k !== key) : [...props.visible, key],
  );
}
</script>
<template>
  <UPopover
    v-if="fields.length"
    :content="{ align: 'end', sideOffset: 6 }"
    @update:open="query = ''"
  >
    <button
      type="button"
      class="inline-flex h-8 items-center gap-2 rounded-md border border-emhare-border bg-default px-3 text-sm font-medium text-emhare-ink hover:bg-elevated focus-visible:outline-primary"
    >
      <UIcon
        :name="loading ? 'i-lucide-loader-circle' : 'i-lucide-columns-3'"
        :class="loading ? 'animate-spin' : ''"
        class="size-4 text-primary"
      />Columns
    </button>
    <template #content>
      <section aria-label="Choose columns" class="w-80 max-w-[90vw] text-sm">
        <div class="space-y-2 border-b border-emhare-border p-3">
          <div class="flex items-center justify-between">
            <strong class="text-emhare-ink">Choose columns</strong>
            <button
              type="button"
              data-reset
              class="text-xs font-semibold text-primary hover:underline"
              @click="emit('select', [])"
            >
              Reset to defaults
            </button>
          </div>
          <input
            v-model="query"
            type="search"
            aria-label="Find columns"
            placeholder="Find columns…"
            class="w-full rounded-md border border-emhare-border bg-default px-2 py-1.5 focus:border-primary"
          />
        </div>
        <div class="max-h-[min(23rem,50vh)] overflow-auto p-2">
          <p v-if="!groups.length" class="p-2 text-muted">No matching columns</p>
          <fieldset v-for="group in groups" :key="group.name" class="mb-2">
            <legend class="flex items-center gap-1 px-2 py-1 text-xs font-semibold text-muted">
              <UIcon v-if="group.items[0]?.property" name="i-lucide-link-2" class="size-3.5" />
              {{ group.name }}
            </legend>
            <label
              v-for="field in group.items"
              :key="field.key"
              class="flex cursor-pointer items-center gap-2 rounded px-2 py-1.5 hover:bg-elevated"
            >
              <input
                type="checkbox"
                :aria-label="field.label"
                class="size-4 accent-primary"
                :disabled="visible.length === 1 && visible.includes(field.key)"
                :checked="visible.includes(field.key)"
                @change="toggle(field.key)"
              />
              {{ field.label }}
            </label>
          </fieldset>
        </div>
      </section>
    </template>
  </UPopover>
  <span v-if="failed" role="alert" class="text-xs text-error"
    >Some related fields could not be loaded.
    <button type="button" class="underline" @click="emit('retry')">Retry</button></span
  >
</template>
