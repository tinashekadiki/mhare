<script setup lang="ts">
defineProps<{
  title: string;
  description?: string;
  icon?: string;
}>();
</script>

<template>
  <section class="emhare-panel space-y-4 p-4">
    <div class="flex items-start gap-3">
      <span v-if="icon" class="emhare-icon-tile size-9">
        <UIcon :name="icon" class="size-4" />
      </span>
      <div>
        <h2 class="text-base font-semibold text-emhare-ink">
          {{ title }}
        </h2>
        <p v-if="description" class="mt-1 text-sm text-muted">
          {{ description }}
        </p>
      </div>
    </div>
    <div class="grid gap-4 md:grid-cols-2">
      <slot />
    </div>
  </section>
</template>
