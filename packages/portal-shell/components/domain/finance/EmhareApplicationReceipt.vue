<script setup lang="ts">
// Author: Tinashe K
const props = defineProps<{ applicationId: string }>();
const api = useEmhareApi();
const { showError } = useEmhareConfirm();
const busy = ref(false);
const status = ref("");
async function download() {
  if (busy.value) return;
  busy.value = true;
  try {
    const receipt = await api.request<{
      receiptNumber: string;
      status: string;
      documentId: string | null;
    }>(
      "/api/finance/application-payment-references/by-application/" +
        props.applicationId +
        "/receipt",
      { method: "POST" },
    );
    if (!receipt.documentId) {
      status.value =
        receipt.status === "VOIDED"
          ? "Finance has voided this receipt."
          : "Preparing receipt " + receipt.receiptNumber + ". Check again shortly.";
      return;
    }
    const document = await api.request<{ downloadUrl: string }>(
      "/api/documents/" + receipt.documentId + "/applicant-download?disposition=attachment",
    );
    const link = window.document.createElement("a");
    link.href = document.downloadUrl;
    link.download = receipt.receiptNumber + ".pdf";
    link.rel = "noopener";
    link.click();
    status.value = "";
  } catch (error) {
    await showError("Receipt could not be opened", api.errorMessage(error));
  } finally {
    busy.value = false;
  }
}
</script>
<template>
  <div class="space-y-2">
    <UButton
      label="Download fee receipt"
      icon="i-lucide-receipt"
      variant="outline"
      :loading="busy"
      @click="download"
    />
    <p v-if="status" role="status" class="text-sm">{{ status }}</p>
  </div>
</template>
