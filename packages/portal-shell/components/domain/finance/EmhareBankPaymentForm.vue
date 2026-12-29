<script setup lang="ts">
// Author: Tinashe K
import { computed, reactive, onBeforeUnmount } from "vue";
import { applicationPaymentPath, type FeeReference } from "../../../utils/application-payment";

const props = defineProps<{ fee: FeeReference; applicantName?: string }>();
const busy = defineModel<boolean>("busy", { required: true });
const emit = defineEmits<{ confirmed: [payment: FeeReference] }>();
const api = useEmhareApi();
const auth = useEmhareAuth();
const { confirmAction, showError } = useEmhareConfirm();
const canConfirm = computed(() => auth.hasPermission("FINANCE_APPLICATION_PAYMENT_CONFIRM"));
let active = true;
onBeforeUnmount(() => {
  active = false;
});
const bank = reactive({ reference: "", amount: "", currency: "", paidAt: "" });
const matches = computed(
  () =>
    bank.reference.trim().length > 0 &&
    bank.reference.trim().length <= 100 &&
    Number(bank.amount) === Number(props.fee.amountDue) &&
    bank.currency.trim().toUpperCase() === props.fee.currencyCode &&
    !!bank.paidAt,
);

async function confirmBankPayment() {
  const fee = props.fee;
  if (busy.value || !canConfirm.value || fee.status !== "PENDING" || !matches.value) return;
  busy.value = true;
  try {
    const reference = bank.reference.trim();
    const paidAt = new Date(bank.paidAt).toISOString();
    const accepted = await confirmAction({
      title: "Confirm reconciled bank payment?",
      text: `${props.applicantName ?? fee.reference} · ${fee.currencyCode} ${fee.amountDue} · Bank transaction ${reference}`,
      confirmButtonText: "Confirm payment",
    });
    if (!accepted || !active) return;
    const result = await api.request<FeeReference>(
      applicationPaymentPath + "/reconciled-payments",
      {
        method: "POST",
        body: {
          applicationId: fee.applicationId,
          providerCode: "BANK_TRANSFER",
          providerTransactionReference: reference,
          amount: Number(fee.amountDue),
          currencyCode: fee.currencyCode,
          paidAt,
          providerEventFingerprint: "manual-bank-" + reference,
        },
      },
    );
    if (
      result.status !== "PAID" ||
      result.applicationId !== fee.applicationId ||
      result.id !== fee.id
    )
      throw new Error(
        "Finance has not confirmed this payment. Check the reference before retrying.",
      );
    emit("confirmed", result);
  } catch (error) {
    await showError("Application fee payments", api.errorMessage(error));
  } finally {
    busy.value = false;
  }
}
</script>
<template>
  <form
    v-if="fee.status === 'PENDING' && canConfirm"
    class="space-y-3"
    @submit.prevent="confirmBankPayment"
  >
    <h2 class="font-semibold">Reconcile a bank payment</h2>
    <p class="text-sm text-muted">
      Enter the posted transaction from the bank statement. The amount and currency must match the
      fee.
    </p>
    <div class="grid gap-3 sm:grid-cols-2">
      <EmhareFormField
        :disabled="busy"
        v-model="bank.reference"
        label="Bank transaction reference"
        required
      />
      <EmhareFormField :disabled="busy" v-model="bank.amount" label="Amount received" required />
      <EmhareFormField
        :disabled="busy"
        v-model="bank.currency"
        label="Statement currency"
        required
      />
      <UFormField label="Bank payment date and time (local)" required
        ><UInput :disabled="busy" v-model="bank.paidAt" type="datetime-local" required
      /></UFormField>
    </div>
    <UButton label="Confirm bank payment" type="submit" :disabled="busy || !matches" />
  </form>
</template>
