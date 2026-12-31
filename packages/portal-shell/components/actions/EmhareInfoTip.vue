<script setup lang="ts">
// Author: Tinashe K
import { ref } from "vue";
defineProps<{ label: string; text: string }>();
const open = ref(false);
</script>
<template>
  <UTooltip
    v-model:open="open"
    :text="text"
    :delay-duration="200"
    disable-closing-trigger
    :ui="{ content: 'h-auto max-w-xs whitespace-normal p-2', text: 'whitespace-normal leading-5' }"
  >
    <UButton
      type="button"
      :aria-label="label"
      icon="i-lucide-info"
      size="xs"
      color="neutral"
      variant="ghost"
      @click="open = true"
    />
  </UTooltip>
</template>
