<script setup lang="ts">
// Author: Tinashe K
defineProps<{
  title: string;
  metrics: { label: string; value: number | string }[];
}>();
</script>

<template>
  <section
    :aria-label="title"
    class="emhare-page-banner flex min-w-0 flex-wrap items-center gap-x-6 gap-y-2 px-4 py-3"
  >
    <h2 class="min-w-0 text-base font-semibold [overflow-wrap:anywhere]">{{ title }}</h2>
    <dl
      class="grid min-w-0 basis-full grid-cols-2 gap-x-5 gap-y-1.5 text-sm sm:flex sm:flex-1 sm:flex-wrap"
    >
      <div
        v-for="metric in metrics"
        :key="metric.label"
        class="flex min-w-0 items-baseline gap-1.5"
      >
        <dt class="order-2 text-white/90">{{ metric.label }}</dt>
        <dd class="font-semibold tabular-nums">{{ metric.value }}</dd>
      </div>
    </dl>
  </section>
</template>
