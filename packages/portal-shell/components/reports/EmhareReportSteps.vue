<script setup lang="ts">
// Author: Tinashe K
defineProps<{ step: number }>();
</script>
<template>
  <ol aria-label="Report steps" class="flex items-center gap-2 text-xs font-semibold">
    <li
      v-for="(item, index) in ['Generate', 'Preview', 'Download']"
      :key="item"
      :aria-current="step === index ? 'step' : undefined"
      class="flex items-center gap-1.5"
      :class="step >= index ? 'text-primary' : 'text-muted'"
    >
      <span v-if="index" class="hidden h-px w-8 bg-accented sm:block" />
      <span
        class="grid size-6 place-items-center rounded-full"
        :class="
          step > index
            ? 'bg-success/10 text-success'
            : step === index
              ? 'bg-primary text-inverted'
              : 'border border-accented'
        "
        ><UIcon v-if="step > index" name="i-lucide-check" /><template v-else>{{
          index + 1
        }}</template></span
      >{{ item }}
    </li>
  </ol>
</template>
