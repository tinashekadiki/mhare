<script setup lang="ts">
import EmhareRowAction from "@emhare/portal-shell/components/actions/EmhareRowAction.vue";
// Author: Tinashe K
import { requestRegisterPage } from "@emhare/portal-shell/utils/register-page";
import EmhareBankPaymentForm from "@emhare/portal-shell/components/domain/finance/EmhareBankPaymentForm.vue";
import {
  applicationPaymentPath as path,
  checkEcoCashPayment,
  type FeeReference,
  type MobileAttempt,
} from "@emhare/portal-shell/utils/application-payment";
definePageMeta({ layout: "dashboard" });
const api = useEmhareApi();
const route = useRoute();
const auth = useEmhareAuth();
const { showError } = useEmhareConfirm();
const canConfirm = computed(() => auth.hasPermission("FINANCE_APPLICATION_PAYMENT_CONFIRM"));
const referenceCode = ref("");
const selected = ref<FeeReference | null>(null);
const queue = ref<MobileAttempt[]>([]);
const total = ref(0);
const busy = ref(false);
const message = ref("");
const columns = computed(() => [
  { accessorKey: "reference", header: "Reference" },
  { accessorKey: "amount", header: "Amount" },
  { accessorKey: "phoneEnding", header: "Mobile" },
  { accessorKey: "state", header: "State" },
  { accessorKey: "correlator", header: "Correlator" },
  { accessorKey: "providerReference", header: "Provider reference" },
  ...(canConfirm.value
    ? [{ id: "actions", header: "Actions", enableSorting: false, enableColumnFilter: false }]
    : []),
]);
function loadPage(page: number, size: number, params: Record<string, string>) {
  return requestRegisterPage<MobileAttempt>(api, path + "/ecocash-reconciliation", {
    page,
    size,
    ...params,
  });
}
async function refresh() {
  const result = await loadPage(0, 25, {});
  queue.value = result.items;
  total.value = result.totalElements;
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
  await run(refresh);
  const reference = route.query.reference;
  if (typeof reference === "string" && reference.trim()) {
    referenceCode.value = reference;
    await lookup();
  }
});
function lookup() {
  return run(async () => {
    selected.value = null;
    selected.value = await api.request<FeeReference>(
      path + "/lookup?reference=" + encodeURIComponent(referenceCode.value.trim()),
    );
  });
}
function bankPaymentConfirmed(payment: FeeReference) {
  selected.value = payment;
  message.value = "Bank payment confirmed.";
}
function checkAttempt(attempt: MobileAttempt) {
  return run(async () => {
    if (!canConfirm.value) return;
    const state = await checkEcoCashPayment(api.request, attempt.id);
    await refresh();
    message.value = attempt.reference + " · " + state;
  });
}
</script>
<template>
  <UDashboardPanel>
    <template #header><UDashboardNavbar title="Application fee payments" /></template>
    <template #body>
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
          <EmhareBankPaymentForm
            v-model:busy="busy"
            :fee="selected"
            @confirmed="bankPaymentConfirmed"
          />
        </div>
      </section>
      <section class="emhare-panel space-y-3 p-4">
        <div class="flex items-center justify-between">
          <h2 class="font-semibold">EcoCash payments awaiting reconciliation</h2>
          <UButton label="Refresh" variant="ghost" :disabled="busy" @click="run(refresh)" />
        </div>
        <EmharePaginatedTable
          :columns="columns"
          :loading="busy"
          :data="queue"
          :load-page="loadPage"
          :total-records="total"
        >
          <template #empty>No pending attempts on this page.</template>
          <template #reference-cell="{ row: { original: attempt } }"
            ><EmhareCompactRecordLink kind="ecocash-attempts" :record-id="attempt.id">{{
              attempt.reference
            }}</EmhareCompactRecordLink></template
          >
          <template #amount-cell="{ row: { original: attempt } }"
            >{{ attempt.currency }} {{ attempt.amount }}</template
          >
          <template #phoneEnding-cell="{ row: { original: attempt } }"
            >mobile ending {{ attempt.phoneEnding }}</template
          >
          <template #state-cell="{ row: { original: attempt } }">{{
            attempt.state.replaceAll("_", " ").toLowerCase()
          }}</template>
          <template #actions-cell="{ row: { original: attempt } }">
            <EmhareRowAction
              icon="i-lucide-refresh-cw"
              label="Check with EcoCash"
              :disabled="busy"
              @click="checkAttempt(attempt)"
            />
          </template>
        </EmharePaginatedTable>
      </section>
      <p role="status">{{ message }}</p>
    </template>
  </UDashboardPanel>
</template>
