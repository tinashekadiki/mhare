<script setup lang="ts">
defineProps<{
  title: string;
  href?: string;
  icon: string;
  actionLabel: string;
}>();
</script>

<template>
  <component
    :is="href ? 'a' : 'button'"
    :type="href ? undefined : 'button'"
    :href="href"
    class="emhare-panel group flex w-full items-center gap-3 p-4 text-left transition-colors hover:border-uzazure-300 hover:bg-uzazure-50 focus-visible:outline-2 focus-visible:outline-offset-3 focus-visible:outline-uzazure-600"
  >
    <span class="emhare-icon-tile size-10">
      <UIcon :name="icon" class="size-6" />
    </span>
    <span class="min-w-0 flex-1">
      <span class="block text-lg font-semibold text-emhare-ink">
        {{ title }}
      </span>
      <span class="mt-0.5 block text-sm text-uzazure-700">
        {{ actionLabel }}
      </span>
    </span>
    <UIcon
      name="i-lucide-arrow-right"
      class="size-5 shrink-0 text-uzazure-700 transition group-hover:translate-x-1"
    />
  </component>
</template>
