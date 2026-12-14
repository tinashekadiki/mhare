<script setup lang="ts">
// Author: Tinashe K
const status = defineModel<"current" | "deleted" | "all">({ required: true });
const items = [
  { label: "Current records", value: "current" },
  { label: "Deleted", value: "deleted" },
  { label: "All including deleted", value: "all" },
];
</script>

<template>
  <USelect v-model="status" :items="items" aria-label="Status" />
</template>
