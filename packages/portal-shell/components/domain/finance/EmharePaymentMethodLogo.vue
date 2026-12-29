<script setup lang="ts">
// Author: Tinashe K
import { ref, watch } from "vue";
const props = defineProps<{ documentId: string; name: string }>();
const api = useEmhareApi();
const src = ref("");
watch(
  () => props.documentId,
  async (id) => {
    src.value = "";
    try {
      const result = await api.request<{ downloadUrl: string; mimeType: string }>(
        `/api/documents/uploads/${id}/download?disposition=inline`,
      );
      if (id === props.documentId && ["image/png", "image/jpeg"].includes(result.mimeType))
        src.value = result.downloadUrl;
    } catch {
      /* A missing logo must never prevent payment. */
    }
  },
  { immediate: true },
);
</script>
<template>
  <img
    v-if="src"
    :src="src"
    :alt="name + ' logo'"
    class="h-9 w-16 shrink-0 object-contain"
    @error="src = ''"
  />
</template>
