<script setup lang="ts">
defineProps<{
  title: string;
  description?: string;
  badge?: string;
  icon?: string;
}>();
</script>

<template>
  <div
    class="emhare-panel flex flex-col gap-3 px-4 py-3 sm:flex-row sm:items-center sm:justify-between"
  >
    <div class="min-w-0">
      <div class="flex items-center gap-2">
        <span v-if="icon" class="emhare-icon-tile size-9">
          <UIcon :name="icon" class="size-5" />
        </span>
        <h1 class="min-w-0 text-xl font-semibold text-emhare-ink">
          {{ title }}
        </h1>
        <UBadge v-if="badge" color="primary" variant="soft" :label="badge" />
      </div>
      <p v-if="description" class="mt-1 max-w-3xl text-sm text-muted">
        {{ description }}
      </p>
    </div>
    <div class="flex flex-wrap items-center gap-2">
      <slot name="actions" />
    </div>
  </div>
</template>
