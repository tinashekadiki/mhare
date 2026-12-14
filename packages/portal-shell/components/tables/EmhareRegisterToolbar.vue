<script setup lang="ts">
// Author: Tinashe K
defineProps<{ title: string }>();
</script>

<template>
  <section
    :aria-label="title + ' controls'"
    class="flex flex-wrap items-center gap-x-4 gap-y-2 border-b border-default bg-default px-4 py-2.5 sm:px-6"
  >
    <div class="flex min-w-0 flex-wrap items-baseline gap-x-2 gap-y-1">
      <h1 class="text-base font-semibold text-highlighted">{{ title }}</h1>
      <slot name="summary" />
    </div>
    <div class="flex min-w-0 flex-1 flex-wrap items-center gap-2">
      <slot />
    </div>
    <div class="flex flex-wrap items-center gap-2">
      <slot name="actions" />
    </div>
  </section>
</template>
