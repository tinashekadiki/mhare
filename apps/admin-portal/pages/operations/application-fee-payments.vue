<script setup lang="ts">
// Author: Tinashe K
import { checkEcoCashPayment } from "../../utils/check-ecocash-payment";
definePageMeta({ layout: "dashboard" });
type FeeReference = {
  id: string;
  applicationId: string;
  reference: string;
  status: string;
  amountDue: number;
  currencyCode: string;
  workflowCleared: boolean;
  ratingStatus: string;
};
type MobileAttempt = {
  id: string;
  reference: string;
  correlator: string;
  providerReference: string | null;
  phoneEnding: string;
  amount: number;
  currency: string;
  state: string;
};
const api = useEmhareApi();
const route = useRoute();
const auth = useEmhareAuth();
const { confirmAction, showError } = useEmhareConfirm();
const canConfirm = computed(() => auth.hasPermission("FINANCE_APPLICATION_PAYMENT_CONFIRM"));
const path = "/api/finance/application-payment-references";
const referenceCode = ref("");
const selected = ref<FeeReference | null>(null);
const queue = ref<MobileAttempt[]>([]);
const page = ref(0);
const busy = ref(false);
const message = ref("");
const bank = reactive({ reference: "", amount: "", currency: "", paidAt: "" });
const matches = computed(
  () =>
    !!selected.value &&
    bank.reference.trim().length > 0 &&
    bank.reference.trim().length <= 100 &&
    Number(bank.amount) === Number(selected.value.amountDue) &&
    bank.currency.trim().toUpperCase() === selected.value.currencyCode &&
    !!bank.paidAt,
);
async function loadPage(next: number) {
  const rows = await api.request<MobileAttempt[]>(path + "/ecocash-reconciliation?page=" + next);
  page.value = next;
  queue.value = rows;
}
async function run(action: () => Promise<void>) {
  if (busy.value) return;
  busy.value = true;
  message.value = "";
  try {
    await action();
  } catch (error) {
    await showError("Application fee payments", api.errorMessage(error));
  } finally {
    busy.value = false;
  }
}
onMounted(async () => {
  await run(() => loadPage(0));
  const reference = route.query.reference;
  if (typeof reference === "string" && reference.trim()) {
    referenceCode.value = reference;
    await lookup();
  }
});
function lookup() {
  return run(async () => {
    selected.value = null;
    Object.assign(bank, { reference: "", amount: "", currency: "", paidAt: "" });
    selected.value = await api.request<FeeReference>(
      path + "/lookup?reference=" + encodeURIComponent(referenceCode.value.trim()),
    );
  });
}
function confirmBankPayment() {
  return run(async () => {
    const fee = selected.value;
    if (!canConfirm.value || !fee || fee.status !== "PENDING" || !matches.value) return;
    if (
      !(await confirmAction({
        title: "Confirm reconciled bank payment?",
        text:
          fee.reference +
          " · " +
          fee.currencyCode +
          " " +
          fee.amountDue +
          " · " +
          bank.reference.trim(),
        confirmButtonText: "Confirm payment",
      }))
    )
      return;
    selected.value = await api.request<FeeReference>(path + "/reconciled-payments", {
      method: "POST",
      body: {
        applicationId: fee.applicationId,
        providerCode: "BANK_TRANSFER",
        providerTransactionReference: bank.reference.trim(),
        amount: Number(bank.amount),
        currencyCode: bank.currency.trim().toUpperCase(),
        paidAt: new Date(bank.paidAt).toISOString(),
        providerEventFingerprint: "manual-bank-" + bank.reference.trim(),
      },
    });
    message.value = "Bank payment confirmed.";
  });
}
function checkAttempt(attempt: MobileAttempt) {
  return run(async () => {
    if (!canConfirm.value) return;
    const state = await checkEcoCashPayment(api.request, attempt.id);
    await loadPage(page.value);
    message.value = attempt.reference + " · " + state;
  });
}
</script>
<template>
  <main class="min-w-0 flex-1 space-y-4 overflow-y-auto p-3 sm:p-4">
    <h1
      class="emhare-workspace-masthead rounded-lg px-4 py-3 text-xl font-semibold text-emhare-ink"
    >
      Application fee payments
    </h1>
    <section class="emhare-panel space-y-3 p-4">
      <form class="flex flex-wrap items-end gap-3" @submit.prevent="lookup">
        <EmhareFormField
          v-model="referenceCode"
          label="Application fee reference"
          placeholder="EMH-PAY-…"
          required
        />
        <UButton type="submit" label="Find reference" :disabled="!referenceCode.trim() || busy" />
      </form>
      <div v-if="selected" class="space-y-2">
        <p class="font-medium">
          <EmhareCompactRecordLink kind="application-payment-references" :record-id="selected.id">
            {{ selected.reference }} · {{ selected.currencyCode }} {{ selected.amountDue }} ·
            {{ selected.status }}
          </EmhareCompactRecordLink>
        </p>
        <p v-if="selected.ratingStatus === 'UNRATED'">Awaiting an effective exchange rate.</p>
        <form
          v-if="selected.status === 'PENDING' && canConfirm"
          class="space-y-3"
          @submit.prevent="confirmBankPayment"
        >
          <h2 class="font-semibold">Reconcile a bank payment</h2>
          <p class="text-sm text-muted">
            Enter the posted transaction from the bank statement. The amount and currency must match
            the fee.
          </p>
          <div class="grid gap-3 sm:grid-cols-2">
            <EmhareFormField v-model="bank.reference" label="Bank transaction reference" required />
            <EmhareFormField v-model="bank.amount" label="Amount received" required />
            <EmhareFormField v-model="bank.currency" label="Statement currency" required />
            <UFormField label="Bank payment date and time (local)" required
              ><UInput v-model="bank.paidAt" type="datetime-local" required
            /></UFormField>
          </div>
          <UButton label="Confirm bank payment" type="submit" :disabled="busy || !matches" />
        </form>
      </div>
    </section>
    <section class="emhare-panel space-y-3 p-4">
      <div class="flex items-center justify-between">
        <h2 class="font-semibold">EcoCash payments awaiting reconciliation</h2>
        <UButton label="Refresh" variant="ghost" :disabled="busy" @click="run(() => loadPage(0))" />
      </div>
      <p v-if="!queue.length && !busy" class="text-sm text-muted">
        No pending attempts on this page.
      </p>
      <article v-for="attempt in queue" :key="attempt.id" class="border-t border-default py-2">
        <p>
          <EmhareCompactRecordLink kind="ecocash-attempts" :record-id="attempt.id">
            {{ attempt.reference }} · {{ attempt.currency }} {{ attempt.amount }} · mobile ending
            {{ attempt.phoneEnding }}
          </EmhareCompactRecordLink>
        </p>
        <p class="text-sm text-muted">
          {{ attempt.state.replaceAll("_", " ").toLowerCase() }} · {{ attempt.correlator }}
          <span v-if="attempt.providerReference">· {{ attempt.providerReference }}</span>
        </p>
        <UButton
          v-if="canConfirm"
          label="Check with EcoCash"
          variant="outline"
          :disabled="busy"
          @click="checkAttempt(attempt)"
        />
      </article>
      <div v-if="page || queue.length === 25" class="flex gap-2">
        <UButton
          v-if="page"
          label="Previous"
          variant="ghost"
          :disabled="busy"
          @click="run(() => loadPage(page - 1))"
        />
        <UButton
          v-if="queue.length === 25"
          label="Next"
          variant="ghost"
          :disabled="busy"
          @click="run(() => loadPage(page + 1))"
        />
      </div>
    </section>
    <p role="status">{{ message }}</p>
  </main>
</template>
