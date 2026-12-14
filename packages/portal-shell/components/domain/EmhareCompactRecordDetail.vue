<script setup lang="ts">
// Author: Tinashe K
import type { EmhareRecordNavigation } from "../../types/emhare-ui";

const props = defineProps<{
  title: string;
  reference: string;
  status?: string;
  registerLabel: string;
  registerTo: string;
  tab: "details" | "audit";
  facts: Array<{ label: string; value: string }>;
}>();
const recordPath = useRoute().path;
const recordNavigation = useState<EmhareRecordNavigation | undefined>("emhare-record-navigation");
watch(
  () => ({
    path: recordPath,
    label: props.title || props.reference,
    registerLabel: props.registerLabel,
    registerTo: props.registerTo,
  }),
  (navigation, _previous, onCleanup) => {
    recordNavigation.value = navigation;
    const publishedNavigation = recordNavigation.value;
    onCleanup(() => {
      if (recordNavigation.value === publishedNavigation) recordNavigation.value = undefined;
    });
  },
  { immediate: true },
);

const displayedFacts = computed(() => {
  const headerFacts: Record<string, string | undefined> = {
    Name: props.title,
    Title: props.title,
    Code: props.reference,
    Reference: props.reference,
    Status: props.status,
  };
  return props.facts.filter(({ label, value }) => headerFacts[label] !== value);
});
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
  <div class="mx-auto flex w-full max-w-7xl flex-col gap-3 p-3 sm:p-4">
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
      class="rounded-lg border border-default border-t-2 border-t-uzorange-500 bg-default p-3"
    >
      <div class="flex flex-wrap items-center justify-between gap-2">
        <div class="min-w-0 flex-1 basis-64">
          <h1 class="text-xl font-semibold text-highlighted">{{ props.title }}</h1>
          <div class="mt-1 flex flex-wrap items-center gap-2">
            <p v-if="props.reference !== props.title" class="text-sm font-medium text-muted">
              {{ props.reference }}
            </p>
            <EmhareStatusPill v-if="props.status" :label="props.status" />
            <slot name="status" />
          </div>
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
            v-if="displayedFacts.length"
            aria-label="Record information"
            class="rounded-lg border border-default bg-default p-3"
          >
            <h2 class="mb-2 text-sm font-semibold text-highlighted">Record information</h2>
            <dl class="grid grid-cols-2 gap-x-4 gap-y-2 lg:grid-cols-4">
              <div v-for="fact in displayedFacts" :key="fact.label" class="min-w-0">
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
