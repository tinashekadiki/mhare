<script setup lang="ts">
// Author: Tinashe K
const props = defineProps<{
  title: string;
  reference: string;
  registerLabel: string;
  registerTo: string;
  tab: "details" | "audit";
  facts: Array<{ label: string; value: string }>;
}>();
const emit = defineEmits<{ "update:tab": [tab: "details" | "audit"] }>();
const tabs = [
  { label: "Details", value: "details" },
  { label: "Audit", value: "audit" },
];
function selectTab(value: string | number) {
  if (value === "details" || value === "audit") emit("update:tab", value);
}
</script>

<template>
  <div class="mx-auto flex w-full max-w-7xl flex-col gap-3 p-4 sm:p-6">
    <nav aria-label="Record navigation">
      <UButton
        :to="props.registerTo"
        :label="'Back to ' + props.registerLabel"
        color="neutral"
        variant="ghost"
        icon="i-lucide-arrow-left"
      />
    </nav>
    <header
      class="rounded-lg border border-default border-t-2 border-t-uzorange-500 bg-default p-4"
    >
      <div class="flex flex-wrap items-start justify-between gap-3">
        <div class="min-w-0 flex-1 basis-64">
          <p class="text-sm font-medium text-muted">{{ props.reference }}</p>
          <h1 class="mt-1 text-2xl font-bold text-highlighted">{{ props.title }}</h1>
          <div class="mt-2 flex flex-wrap items-center gap-2"><slot name="status" /></div>
        </div>
        <div class="flex flex-wrap items-center gap-2"><slot name="actions" /></div>
      </div>
    </header>

    <UTabs
      :model-value="props.tab"
      :items="tabs"
      :unmount-on-hide="true"
      variant="link"
      aria-label="Record sections"
      @update:model-value="selectTab"
    >
      <template #content="{ item }">
        <div v-if="item.value === 'details'" class="space-y-3">
          <section
            aria-label="Record information"
            class="rounded-lg border border-default bg-default p-4"
          >
            <h2 class="mb-3 font-semibold text-highlighted">Record information</h2>
            <dl class="grid grid-cols-2 gap-x-4 gap-y-3 lg:grid-cols-4">
              <div v-for="fact in props.facts" :key="fact.label" class="min-w-0">
                <dt class="text-xs text-muted">{{ fact.label }}</dt>
                <dd class="mt-1 break-words text-sm font-medium text-highlighted">
                  {{ fact.value }}
                </dd>
              </div>
            </dl>
          </section>
          <slot />
        </div>
        <slot v-else name="audit" />
      </template>
    </UTabs>
  </div>
</template>
