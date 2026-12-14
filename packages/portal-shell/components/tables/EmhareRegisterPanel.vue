<script setup lang="ts">
withDefaults(
  defineProps<{
    title: string;
    description?: string;
    recordCount?: number;
    framed?: boolean;
  }>(),
  {
    description: undefined,
    recordCount: undefined,
    framed: false,
  },
);
</script>

<template>
  <section
    class="min-w-0"
    :class="framed ? 'emhare-panel overflow-hidden' : 'space-y-2'"
    :aria-label="title"
  >
    <header
      class="flex flex-wrap items-start justify-between gap-x-4 gap-y-2 sm:items-center"
      :class="framed ? 'border-b border-emhare-border px-4 py-3' : undefined"
    >
      <div class="min-w-0">
        <div class="flex flex-wrap items-center gap-2">
          <h2 class="text-base font-semibold text-emhare-ink">
            {{ title }}
          </h2>
          <UBadge
            v-if="recordCount !== undefined"
            :label="String(recordCount)"
            color="neutral"
            variant="subtle"
            size="sm"
          />
        </div>
        <p v-if="description" class="mt-1 text-sm text-muted">
          {{ description }}
        </p>
      </div>
      <div class="flex min-w-0 max-w-full flex-wrap items-center gap-2">
        <slot name="actions" />
      </div>
    </header>

    <slot />
  </section>
</template>
