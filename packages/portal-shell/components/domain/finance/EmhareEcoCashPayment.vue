<script setup lang="ts">
// Author: Tinashe K
import type { EcoCashPaymentStatus } from "../../../types/finance";
const props = defineProps<{
  applicationId: string;
  initialStatus: EcoCashPaymentStatus;
  amountLabel: string;
  logoDocumentId?: string;
}>();
const emit = defineEmits<{ confirmed: [] }>();
const api = useEmhareApi();
const { showError } = useEmhareConfirm();
const status = ref(props.initialStatus);
watch(
  () => props.initialStatus,
  (value) => {
    status.value = value;
  },
);
const mobile = ref("");
const requestId = ref("");
const busy = ref(false);
const awaiting = computed(
  () => status.value.state === "PENDING" || status.value.state === "RECONCILIATION_REQUIRED",
);
async function submit(check: boolean) {
  if (busy.value) return;
  busy.value = true;
  try {
    if (!check && !requestId.value) requestId.value = crypto.randomUUID();
    const path =
      "/api/finance/application-payment-references/by-application/" +
      props.applicationId +
      "/ecocash";
    const current = await api.request<EcoCashPaymentStatus>(
      check ? path + "/check" : path,
      check
        ? { method: "POST" }
        : { method: "POST", body: { requestId: requestId.value, mobileNumber: mobile.value } },
    );
    status.value = current;
    if (current.state === "FAILED") requestId.value = "";
    if (current.state === "CONFIRMED" || current.state === "PAID_ELSEWHERE") emit("confirmed");
  } catch (error) {
    await showError("EcoCash request could not be completed", api.errorMessage(error));
  } finally {
    busy.value = false;
  }
}
</script>
<template>
  <section
    class="space-y-3 rounded-lg border border-default bg-default p-5"
    aria-label="EcoCash payment"
  >
    <div class="flex items-center gap-3">
      <EmharePaymentMethodLogo v-if="logoDocumentId" :document-id="logoDocumentId" name="EcoCash" />
      <h2 class="text-lg font-semibold">Pay with EcoCash</h2>
    </div>
    <p v-if="status.state === 'PENDING'">
      Awaiting confirmation for the number ending in {{ status.phoneEnding }}. Approve the payment
      on your phone.
    </p>
    <p v-else-if="status.state === 'RECONCILIATION_REQUIRED'">
      Finance needs to reconcile this payment. You can check its status again.
    </p>
    <p v-else-if="status.state === 'PAID_ELSEWHERE'">
      This fee was paid by another method. Do not approve the EcoCash prompt. If you were debited,
      contact Finance.
    </p>
    <p v-else-if="status.state === 'CONFIRMED'">Finance has confirmed your payment.</p>
    <p v-else-if="status.state === 'FAILED'">EcoCash declined the payment. You can try again.</p>
    <UButton
      v-if="awaiting"
      label="Check EcoCash payment"
      variant="outline"
      :loading="busy"
      @click="submit(true)"
    />
    <form
      v-else-if="
        status.available && status.state !== 'CONFIRMED' && status.state !== 'PAID_ELSEWHERE'
      "
      class="flex flex-wrap items-end gap-3"
      @submit.prevent="submit(false)"
    >
      <EmhareFormField v-model="mobile" label="EcoCash mobile number" type="phone" required />
      <UButton
        type="submit"
        :label="'Pay ' + amountLabel + ' with EcoCash'"
        :disabled="!mobile.trim()"
        :loading="busy"
      />
    </form>
  </section>
</template>
