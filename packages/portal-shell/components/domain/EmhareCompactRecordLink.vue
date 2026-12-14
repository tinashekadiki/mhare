<script setup lang="ts">
// Author: Tinashe K
const props = defineProps<{ kind?: string; recordId?: unknown; deleted?: boolean }>();
</script>

<template>
  <NuxtLink
    v-if="props.kind && typeof props.recordId === 'string' && props.recordId"
    :to="`/operations/register-records/${props.kind}/${encodeURIComponent(props.recordId)}${props.deleted ? '?includeDeleted=true' : ''}`"
    class="font-medium text-primary underline decoration-primary/40 underline-offset-4 hover:decoration-current focus-visible:outline"
    @click.stop
  >
    <slot>View record</slot>
  </NuxtLink>
  <slot v-else />
</template>
