<script setup lang="ts">
// Author: Tinashe K
defineOptions({ inheritAttrs: false });
defineProps<{ label: string; icon: string }>();
</script>
<template>
  <UTooltip :text="label" :delay-duration="250">
    <UButton
      :aria-label="label"
      color="neutral"
      size="sm"
      v-bind="$attrs"
      :label="label"
      :icon="icon"
      :ui="{ label: 'sr-only' }"
      variant="ghost"
      square
      class="min-h-8 min-w-8 shrink-0 justify-center"
    />
  </UTooltip>
</template>
