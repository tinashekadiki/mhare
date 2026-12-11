<script setup lang="ts">
// Author: Tinashe K
const props = defineProps<{ kind: string; recordId?: unknown }>();
</script>

<template>
  <NuxtLink
    v-if="typeof props.recordId === 'string' && props.recordId"
    :to="`/operations/register-records/${props.kind}/${encodeURIComponent(props.recordId)}`"
    class="ml-1 inline-flex align-middle text-primary hover:text-primary/75 focus-visible:outline"
    aria-label="View record details and audit"
    title="View record details and audit"
    @click.stop
  >
    <UIcon name="i-lucide-file-search" class="size-4" aria-hidden="true" />
  </NuxtLink>
</template>
