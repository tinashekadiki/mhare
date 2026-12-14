<script setup lang="ts">
// Author: Tinashe K
defineProps<{ title: string }>();
</script>

<template>
  <section
    :aria-label="title + ' controls'"
    class="flex flex-wrap items-center gap-x-4 gap-y-2 border-b border-emhare-border bg-default px-4 py-2.5 sm:px-6"
  >
    <div class="flex w-full min-w-0 flex-wrap items-baseline sm:w-auto gap-x-2 gap-y-1">
      <h1 class="text-base font-semibold text-emhare-ink">{{ title }}</h1>
      <slot name="summary" />
    </div>
    <div class="flex w-full min-w-0 flex-wrap items-center gap-2 sm:w-auto sm:flex-1">
      <slot />
    </div>
    <div class="flex flex-wrap items-center gap-2">
      <slot name="actions" />
    </div>
  </section>
</template>
