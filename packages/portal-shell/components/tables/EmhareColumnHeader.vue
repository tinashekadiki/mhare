<script setup lang="ts">
// Author: Tinashe K
import { ref, nextTick } from "vue";
const props = defineProps<{
  label: string;
  direction?: "asc" | "desc";
  sortable: boolean;
  filterable: boolean;
  filter: string;
  width?: number;
}>();
const emit = defineEmits<{ sort: []; filter: [value: string]; resize: [width?: number] }>();
const open = ref(false);
const input = ref<HTMLInputElement>();
let drag: { x: number; width: number } | undefined;
function resize(width: number) {
  emit("resize", Math.max(104, Math.min(1200, Math.round(width))));
}
function step(event: KeyboardEvent, delta: number) {
  const current = (event.currentTarget as HTMLElement).closest("th")?.getBoundingClientRect().width;
  resize((props.width ?? (current || 152)) + delta);
}
function start(event: PointerEvent) {
  const element = event.currentTarget as HTMLElement;
  element.setPointerCapture(event.pointerId);
  drag = { x: event.clientX, width: element.closest("th")!.getBoundingClientRect().width };
}
function move(event: PointerEvent) {
  if (drag) resize(drag.width + event.clientX - drag.x);
}
function toggle() {
  if (open.value || props.filter) {
    emit("filter", "");
    open.value = false;
  } else {
    open.value = true;
    void nextTick(() => input.value?.focus());
  }
}
</script>
<template>
  <div class="relative min-w-min pr-2">
    <div class="flex items-center gap-1">
      <button
        type="button"
        :aria-label="sortable ? 'Sort by ' + label : undefined"
        :disabled="!sortable"
        :class="[
          'inline-flex items-center gap-1 whitespace-normal text-left',
          sortable && 'cursor-pointer hover:text-primary',
        ]"
        @click="emit('sort')"
      >
        {{ label }}
        <UIcon
          v-if="sortable"
          class="size-3.5 shrink-0"
          :class="direction ? 'text-primary' : 'text-muted'"
          :name="
            direction === 'asc'
              ? 'i-lucide-arrow-up'
              : direction === 'desc'
                ? 'i-lucide-arrow-down'
                : 'i-lucide-arrow-up-down'
          "
        />
      </button>
      <button
        v-if="filterable"
        type="button"
        class="inline-flex shrink-0 cursor-pointer rounded p-1 hover:bg-accented"
        :class="filter ? 'text-primary' : 'text-muted'"
        :aria-expanded="open || Boolean(filter)"
        :aria-label="(open || filter ? 'Clear filter for ' : 'Filter ') + label"
        @click="toggle"
      >
        <UIcon :name="open || filter ? 'i-lucide-x' : 'i-lucide-list-filter'" class="size-3.5" />
      </button>
    </div>
    <input
      v-if="open || filter"
      ref="input"
      type="search"
      :aria-label="'Filter ' + label"
      placeholder="Filter…"
      :value="filter"
      class="mt-1 block w-full min-w-0 rounded border border-muted bg-default px-2 py-1 text-xs font-normal focus:border-primary"
      @input="emit('filter', ($event.target as HTMLInputElement).value)"
      @keydown.esc.prevent="toggle"
      @keydown.enter.prevent
    />
    <span
      role="separator"
      tabindex="0"
      aria-orientation="vertical"
      :aria-label="'Resize ' + label"
      aria-valuemin="104"
      aria-valuemax="1200"
      :aria-valuenow="width ?? 152"
      title="Drag or use arrow keys to resize. Double-click or press Home to reset."
      class="absolute -inset-y-1 -right-3 flex w-3 cursor-col-resize touch-none select-none justify-center text-muted hover:text-primary focus:text-primary"
      @pointerdown.prevent="start"
      @pointermove="move"
      @lostpointercapture="drag = undefined"
      @dblclick.prevent="emit('resize')"
      @keydown.home.prevent="emit('resize')"
      @keydown.left.prevent="step($event, -24)"
      @keydown.right.prevent="step($event, 24)"
    >
      <span class="w-px bg-current opacity-60" />
    </span>
  </div>
</template>
