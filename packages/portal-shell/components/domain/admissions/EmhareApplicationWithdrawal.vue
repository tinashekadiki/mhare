<script setup lang="ts">
// Author: Tinashe K
import Swal from "sweetalert2";
import type { AdmissionsApplicationSummary } from "../../../types/admissions";
const props = defineProps<{
  application: AdmissionsApplicationSummary;
  applicant?: boolean;
  canRecord?: boolean;
}>();
const emit = defineEmits<{ saved: [] }>();
const busy = ref(false);
const api = useEmhareApi();
const { showError } = useEmhareConfirm();
const closed = computed(() => ["WITHDRAWN", "CONVERTED"].includes(props.application.status));
async function withdraw() {
  if (
    closed.value ||
    busy.value ||
    (!props.applicant && !props.canRecord) ||
    (props.applicant && props.application.withdrawalRequestedAt)
  )
    return;
  const input = await Swal.fire({
    title: props.applicant ? "Request application withdrawal" : "Record application withdrawal",
    input: "textarea",
    inputLabel: props.applicant ? "Reason for your request" : "Reason and supporting authority",
    text: props.applicant
      ? "Admissions will review your request."
      : "This closes the application, ends its active reviews and withdraws any current offer.",
    inputAttributes: { maxlength: "1000" },
    inputValidator: (value) =>
      value.trim().length >= 10 ? undefined : "Enter at least 10 characters.",
    showCancelButton: true,
    confirmButtonText: props.applicant ? "Send request" : "Record withdrawal",
  });
  if (!input.isConfirmed || !input.value) return;
  busy.value = true;
  try {
    await api.request(
      `/api/admissions/applications/${props.application.id}/withdrawal/${props.applicant ? "request" : "decision"}`,
      { method: "POST", body: { reason: input.value.trim() } },
    );
    emit("saved");
  } catch (error) {
    await showError("Withdrawal could not be recorded", api.errorMessage(error));
  } finally {
    busy.value = false;
  }
}
</script>
<template>
  <section
    v-if="
      application.withdrawalRequestedAt ||
      application.withdrawnAt ||
      (!closed && (applicant || canRecord))
    "
    class="mb-4 space-y-2 text-sm"
  >
    <p v-if="application.withdrawnAt">
      Application withdrawn · {{ new Date(application.withdrawnAt).toLocaleDateString() }}
    </p>
    <p v-else-if="application.withdrawalRequestedAt">
      Withdrawal requested · {{ application.withdrawalRequestReason }}
    </p>
    <UButton
      v-if="!closed && (canRecord || (applicant && !application.withdrawalRequestedAt))"
      :label="applicant ? 'Request withdrawal' : 'Record withdrawal'"
      color="neutral"
      variant="outline"
      :loading="busy"
      @click="withdraw"
    />
  </section>
</template>
