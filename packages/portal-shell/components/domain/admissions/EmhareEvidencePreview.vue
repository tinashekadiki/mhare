<script setup lang="ts">
// Author: Tinashe K
import { ref, watch } from "vue";
import type { UploadedDocumentDownload } from "../../../types/documents";

const props = defineProps<{ documentId: string; label: string }>();
const api = useEmhareApi();
const preview = ref<UploadedDocumentDownload | null>(null);
const failed = ref(false);
const retry = ref(0);

watch(
  [() => props.documentId, retry],
  async ([documentId], _, onCleanup) => {
    let current = true;
    onCleanup(() => {
      current = false;
    });
    failed.value = false;
    preview.value = null;
    try {
      const download = await api.request<UploadedDocumentDownload>(
        `/api/documents/uploads/${documentId}/download?disposition=inline`,
      );
      if (current) preview.value = download;
    } catch {
      if (current) failed.value = true;
    }
  },
  { immediate: true },
);
</script>

<template>
  <div class="space-y-2">
    <div v-if="failed" class="flex flex-wrap items-center gap-3 text-sm text-muted">
      Preview unavailable
      <button type="button" class="font-semibold text-primary underline" @click="retry++">
        Retry preview
      </button>
    </div>
    <template v-else-if="preview">
      <iframe
        v-if="preview.mimeType === 'application/pdf'"
        :src="preview.downloadUrl + '#view=FitH'"
        :title="label + ' preview'"
        class="h-80 w-full rounded-lg border border-default bg-muted"
      />
      <img
        v-else
        :src="preview.downloadUrl"
        :alt="label + ' preview'"
        class="max-h-80 w-full rounded-lg bg-muted object-contain"
        @error="failed = true"
      />
      <a
        :href="preview.downloadUrl"
        target="_blank"
        rel="noopener noreferrer"
        class="block truncate text-sm font-medium text-primary underline"
        >Open {{ preview.originalFileName }} in a new tab</a
      >
    </template>
    <p v-else role="status" class="text-sm text-muted">Loading preview…</p>
  </div>
</template>
