<script setup lang="ts">
import EmhareRowAction from "@emhare/portal-shell/components/actions/EmhareRowAction.vue";
import { useFinanceRegister } from "@emhare/portal-shell/composables/useFinanceRegister";
import EmhareFinanceSelect from "@emhare/portal-shell/components/domain/finance/EmhareFinanceSelect.vue";
import EmhareRemoteSelect from "@emhare/portal-shell/components/forms/EmhareRemoteSelect.vue";
import Swal from "sweetalert2";
import type {
  FinanceExchangeRateSummary,
  FinancePaymentAllocationSummary,
  FinancePaymentChannel,
  FinanceStudentPaymentSummary,
} from "@emhare/portal-shell/types/finance";

definePageMeta({ layout: "dashboard" });
const api = useEmhareApi();
const toast = useToast();
const { showError } = useEmhareConfirm();

const loading = ref(false);
const operatingId = ref<string | null>(null);
const queueFilter = ref<"ALL" | "UNRATED" | "PENDING" | "SUSPENSE" | "RECONCILED" | "REVERSED">(
  "ALL",
);
const payments = useFinanceRegister<FinanceStudentPaymentSummary>(
  "payments",
  "student-payments",
  () => ({ queue: queueFilter.value }),
);
const rates = useFinanceRegister<FinanceExchangeRateSummary>("exchangeRates", "exchange-rates");
const allocations = useFinanceRegister<FinancePaymentAllocationSummary>(
  "allocations",
  "payment-allocations",
);
watch(queueFilter, () =>
  payments
    .refresh()
    .catch((error) => showError("Payments could not be loaded", api.errorMessage(error))),
);
const activeDataset = ref<"payments" | "rates" | "allocations">("payments");
const rateModalOpen = ref(false);
const paymentModalOpen = ref(false);
const suspenseModalOpen = ref(false);
const allocationModalOpen = ref(false);
const selectedPayment = ref<FinanceStudentPaymentSummary | null>(null);
const rateForm = reactive({
  sourceCurrencyCode: "ZWG",
  rateToBase: 0,
  effectiveFrom: "",
  effectiveTo: "",
  sourceName: "Reserve Bank of Zimbabwe",
  sourceReference: "",
});
const paymentForm = reactive({
  studentFinanceAccountId: "",
  payerName: "",
  providerCode: "",
  providerTransactionReference: "",
  paymentChannel: "BANK_TRANSFER" as FinancePaymentChannel,
  transactionCurrencyCode: "USD",
  transactionAmount: 0,
  paidAt: "",
  providerEventFingerprint: "",
});
const suspenseForm = reactive({ studentFinanceAccountId: "", reason: "" });
const allocationForm = reactive({
  invoiceId: "",
  transactionAmount: 0,
  reason: "",
});
const channelItems = ["CASH", "BANK_TRANSFER", "CARD", "MOBILE_MONEY", "ONLINE", "OTHER"].map(
  (value) => ({ label: title(value), value }),
);
const currencyItems = [
  { label: "USD · base currency", value: "USD" },
  { label: "ZWG · effective rate required", value: "ZWG" },
];
const filterItems = [
  { label: "All payments", value: "ALL" },
  { label: "Awaiting rate", value: "UNRATED" },
  { label: "Awaiting reconciliation", value: "PENDING" },
  { label: "In suspense", value: "SUSPENSE" },
  { label: "Reconciled", value: "RECONCILED" },
  { label: "Reversed", value: "REVERSED" },
];
const datasetTabs = computed(() => [
  {
    label: "Payments",
    value: "payments",
    icon: "i-lucide-banknote",
  },
  {
    label: "Exchange rates",
    value: "rates",
    icon: "i-lucide-arrow-left-right",
  },
  {
    label: "Allocations",
    value: "allocations",
    icon: "i-lucide-link",
  },
]);
onMounted(load);
async function load() {
  loading.value = true;
  try {
    await Promise.all([payments.refresh(), rates.refresh(), allocations.refresh()]);
  } catch (error) {
    await showError("Collections workspace could not be loaded", api.errorMessage(error));
  } finally {
    loading.value = false;
  }
}
function openRate() {
  Object.assign(rateForm, {
    sourceCurrencyCode: "ZWG",
    rateToBase: 0,
    effectiveFrom: "",
    effectiveTo: "",
    sourceName: "Reserve Bank of Zimbabwe",
    sourceReference: "",
  });
  rateModalOpen.value = true;
}
async function createRate() {
  if (rateForm.rateToBase <= 0 || !rateForm.effectiveFrom || !rateForm.sourceName.trim()) return;
  await perform(
    "rate",
    async () => {
      await api.request("/api/finance/collections/exchange-rates", {
        method: "POST",
        body: {
          ...rateForm,
          sourceName: rateForm.sourceName.trim(),
          sourceReference: rateForm.sourceReference.trim() || null,
          effectiveFrom: new Date(rateForm.effectiveFrom).toISOString(),
          effectiveTo: rateForm.effectiveTo ? new Date(rateForm.effectiveTo).toISOString() : null,
        },
      });
      rateModalOpen.value = false;
    },
    "Draft exchange rate created",
  );
}
async function moveRate(rate: FinanceExchangeRateSummary, action: "approve" | "retire") {
  const result = await Swal.fire({
    title: action === "approve" ? "Approve exchange rate?" : "Retire exchange rate?",
    text:
      action === "approve"
        ? "Confirm the published source, conversion factor, and complete non-overlapping effective window."
        : "The rate remains attached to historical transactions but cannot rate new ones.",
    input: "textarea",
    inputLabel: action === "approve" ? "Treasury approval evidence" : "Retirement reason",
    showCancelButton: true,
    confirmButtonText: action === "approve" ? "Approve rate" : "Retire rate",
    confirmButtonColor: "#006633",
    inputValidator: (value) => (value.trim() ? undefined : "A complete reason is required."),
  });
  if (!result.isConfirmed || !result.value?.trim()) return;
  await perform(
    rate.id,
    () =>
      api.request(`/api/finance/collections/exchange-rates/${rate.id}/${action}`, {
        method: "POST",
        body: { reason: result.value.trim(), expectedVersion: rate.version },
      }),
    action === "approve" ? "Exchange rate approved" : "Exchange rate retired",
  );
}
function openPayment() {
  Object.assign(paymentForm, {
    studentFinanceAccountId: "",
    payerName: "",
    providerCode: "",
    providerTransactionReference: "",
    paymentChannel: "BANK_TRANSFER",
    transactionCurrencyCode: "USD",
    transactionAmount: 0,
    paidAt: "",
    providerEventFingerprint: "",
  });
  paymentModalOpen.value = true;
}
async function capturePayment() {
  if (
    !paymentForm.payerName.trim() ||
    !paymentForm.providerCode.trim() ||
    !paymentForm.providerTransactionReference.trim() ||
    paymentForm.transactionAmount <= 0 ||
    !paymentForm.paidAt ||
    !paymentForm.providerEventFingerprint.trim()
  )
    return;
  await perform(
    "payment",
    async () => {
      await api.request("/api/finance/collections/payments", {
        method: "POST",
        body: {
          ...paymentForm,
          studentFinanceAccountId: paymentForm.studentFinanceAccountId || null,
          paidAt: new Date(paymentForm.paidAt).toISOString(),
        },
      });
      paymentModalOpen.value = false;
    },
    "Payment evidence captured",
  );
}
async function applyRate(payment: FinanceStudentPaymentSummary) {
  const result = await Swal.fire({
    title: "Apply effective exchange rate?",
    text: "Finance will select the single approved rate effective when the provider recorded payment. The original provider evidence remains unchanged.",
    icon: "question",
    showCancelButton: true,
    confirmButtonText: "Apply effective rate",
    confirmButtonColor: "#006633",
  });
  if (!result.isConfirmed) return;
  await perform(
    payment.id,
    () =>
      api.request(
        `/api/finance/collections/payments/${payment.id}/apply-rate?expectedVersion=${payment.version}`,
        { method: "POST" },
      ),
    "Payment rated in USD",
  );
}
async function decidePayment(
  payment: FinanceStudentPaymentSummary,
  action: "reconcile" | "reject",
) {
  const reconciling = action === "reconcile";
  const result = await Swal.fire({
    title: reconciling ? "Reconcile payment?" : "Reject payment evidence?",
    text: reconciling
      ? "Verify the provider transaction against the bank or settlement statement. A receipt is issued only after a student account is known."
      : "The captured evidence remains immutable and cannot return to the pending queue.",
    input: "textarea",
    inputLabel: reconciling ? "Reconciliation evidence" : "Rejection reason",
    showCancelButton: true,
    confirmButtonText: reconciling ? "Reconcile payment" : "Reject payment",
    confirmButtonColor: reconciling ? "#006633" : "#b42318",
    inputValidator: (value) => (value.trim() ? undefined : "A complete reason is required."),
  });
  if (!result.isConfirmed || !result.value?.trim()) return;
  await perform(
    payment.id,
    () =>
      api.request(`/api/finance/collections/payments/${payment.id}/${action}`, {
        method: "POST",
        body: { reason: result.value.trim(), expectedVersion: payment.version },
      }),
    reconciling ? "Payment reconciled" : "Payment rejected",
  );
}
function openSuspense(payment: FinanceStudentPaymentSummary) {
  selectedPayment.value = payment;
  Object.assign(suspenseForm, { studentFinanceAccountId: "", reason: "" });
  suspenseModalOpen.value = true;
}
async function resolveSuspense() {
  if (
    !selectedPayment.value ||
    !suspenseForm.studentFinanceAccountId ||
    !suspenseForm.reason.trim()
  )
    return;
  await perform(
    selectedPayment.value.id,
    async () => {
      await api.request(
        `/api/finance/collections/payments/${selectedPayment.value!.id}/resolve-suspense`,
        {
          method: "POST",
          body: {
            ...suspenseForm,
            reason: suspenseForm.reason.trim(),
            expectedPaymentVersion: selectedPayment.value!.version,
          },
        },
      );
      suspenseModalOpen.value = false;
    },
    "Suspense payment assigned and receipted",
  );
}
const maximumAllocation = ref(0);
function selectInvoice(invoice?: { outstandingAmount: number }) {
  maximumAllocation.value = Math.min(
    selectedPayment.value?.availableAmount ?? 0,
    invoice?.outstandingAmount ?? 0,
  );
  allocationForm.transactionAmount = maximumAllocation.value;
}
function openAllocation(payment: FinanceStudentPaymentSummary) {
  if (!payment.availableAmount) return;
  maximumAllocation.value = 0;
  selectedPayment.value = payment;
  Object.assign(allocationForm, {
    invoiceId: "",
    transactionAmount: 0,
    reason: "",
  });
  allocationModalOpen.value = true;
}
async function allocate() {
  if (
    !selectedPayment.value ||
    !allocationForm.invoiceId ||
    !Number.isFinite(allocationForm.transactionAmount) ||
    allocationForm.transactionAmount <= 0 ||
    allocationForm.transactionAmount > maximumAllocation.value ||
    !allocationForm.reason.trim()
  )
    return;
  await perform(
    selectedPayment.value.id,
    async () => {
      await api.request(
        `/api/finance/collections/payments/${selectedPayment.value!.id}/allocations`,
        {
          method: "POST",
          body: {
            ...allocationForm,
            reason: allocationForm.reason.trim(),
            expectedPaymentVersion: selectedPayment.value!.version,
          },
        },
      );
      allocationModalOpen.value = false;
    },
    "Payment allocated to invoice",
  );
}
async function reverseAllocation(allocation: FinancePaymentAllocationSummary) {
  const reason = await reversalReason(
    "Reverse allocation?",
    "The original allocation remains in the audit trail. This action restores both payment and invoice balances.",
  );
  if (!reason) return;
  await perform(
    allocation.id,
    () =>
      api.request(`/api/finance/collections/allocations/${allocation.id}/reverse`, {
        method: "POST",
        body: { reason, expectedVersion: allocation.version },
      }),
    "Allocation reversed",
  );
}
async function reversePayment(payment: FinanceStudentPaymentSummary) {
  if (payment.availableAmount !== payment.transactionAmount) return;
  const reason = await reversalReason(
    "Reverse reconciled payment?",
    "Every active allocation must be reversed first. The receipt and original payment remain visible as historical evidence.",
  );
  if (!reason) return;
  await perform(
    payment.id,
    () =>
      api.request(`/api/finance/collections/payments/${payment.id}/reverse`, {
        method: "POST",
        body: { reason, expectedVersion: payment.version },
      }),
    "Payment reversal recorded",
  );
}
async function reversalReason(titleText: string, text: string) {
  const result = await Swal.fire({
    title: titleText,
    text,
    input: "textarea",
    inputLabel: "Independent reversal authority",
    icon: "warning",
    showCancelButton: true,
    confirmButtonText: "Record reversal",
    confirmButtonColor: "#b42318",
    inputValidator: (value) => (value.trim() ? undefined : "A complete reason is required."),
  });
  return result.isConfirmed && result.value?.trim() ? result.value.trim() : null;
}
async function perform(id: string, action: () => Promise<unknown>, successTitle: string) {
  operatingId.value = id;
  try {
    await action();
    await load();
    toast.add({ title: successTitle, color: "success" });
  } catch (error) {
    await showError("Collections operation could not be completed", api.errorMessage(error));
  } finally {
    operatingId.value = null;
  }
}
function money(value: number | null | undefined, currency = "USD") {
  return value == null
    ? "Unrated"
    : new Intl.NumberFormat("en-ZW", { style: "currency", currency }).format(value);
}
function date(value: string | null | undefined) {
  return value
    ? new Intl.DateTimeFormat("en-ZW", {
        dateStyle: "medium",
        timeStyle: "short",
      }).format(new Date(value))
    : "Open ended";
}
function title(value: string) {
  return value
    .toLowerCase()
    .split("_")
    .map((word) => word.charAt(0).toUpperCase() + word.slice(1))
    .join(" ");
}
function statusColour(value: string) {
  return value === "RECONCILED" || value === "ACTIVE"
    ? "success"
    : value === "REJECTED" || value === "UNRATED" || value === "REVERSED"
      ? "error"
      : value === "PENDING" || value === "DRAFT"
        ? "warning"
        : "neutral";
}

const { bindWorkflow } = useCompactRegisterAction();
bindWorkflow(
  "exchange-rates",
  () => rates.action,
  {
    approve: (record) => moveRate(record, "approve"),
    retire: (record) => moveRate(record, "retire"),
  },
  undefined,
  () => {
    activeDataset.value = "rates";
  },
);
bindWorkflow(
  "student-payments",
  () => payments.action,
  {
    rate: applyRate,
    reconcile: (record) => decidePayment(record, "reconcile"),
    reject: (record) => decidePayment(record, "reject"),
    "resolve-suspense": openSuspense,
    allocate: openAllocation,
    reverse: reversePayment,
  },
  (record) => ({
    "Reconciliation status": record.reconciliationStatus,
    "Rating status": record.ratingStatus,
    "In suspense": String(record.inSuspense),
    Reversed: String(record.reversed),
  }),
  () => {
    activeDataset.value = "payments";
  },
);
bindWorkflow(
  "payment-allocations",
  () => allocations.action,
  {
    reverse: reverseAllocation,
  },
  (record) => ({ Reversed: String(record.reversed) }),
  () => {
    activeDataset.value = "allocations";
  },
);
</script>

<template>
  <UDashboardPanel
    ><template #header
      ><UDashboardNavbar title="Cash collection and reconciliation"
        ><template #right
          ><UButton
            label="Reports"
            variant="outline"
            icon="i-lucide-file-chart-column"
            to="/operations/module-reports/finance?report=payments"
          /><UButton
            label="Refresh"
            icon="i-lucide-refresh-cw"
            color="neutral"
            variant="outline"
            :loading="loading"
            @click="load"
          />
          <UButton
            v-if="activeDataset === 'payments'"
            label="Capture payment"
            icon="i-lucide-banknote-arrow-down"
            @click="openPayment"
          />
          <UButton
            v-else-if="activeDataset === 'rates'"
            label="New exchange rate"
            icon="i-lucide-arrow-left-right"
            @click="openRate"
          /> </template></UDashboardNavbar></template
    ><template #body
      ><div class="min-w-0 space-y-3">
        <UTabs
          :content="false"
          v-model="activeDataset"
          :items="datasetTabs"
          value-key="value"
          class="min-w-0 flex-1"
        />
        <UCard v-if="activeDataset === 'payments'" :ui="{ body: 'p-0' }">
          <EmharePaginatedTable
            :data="payments.items"
            :total-records="payments.total"
            :load-page="payments.loadPage"
            :report="payments.report"
            :report-filters="payments.reportFilters"
            :columns="[
              { accessorKey: 'paymentNumber', header: 'Payment' },
              { accessorKey: 'payerName', header: 'Payer and provider' },
              { accessorKey: 'accountNumber', header: 'Student account' },
              { accessorKey: 'transactionAmount', header: 'Transaction' },
              { accessorKey: 'baseAmount', header: 'USD base' },
              { accessorKey: 'reconciliationStatus', header: 'Control state' },
              { accessorKey: 'receiptNumber', header: 'Receipt' },
              { id: 'actions', header: 'Action' },
            ]"
            :query-fields="{
              paymentNumber: ['paymentNumber', 'paidAt'],
              payerName: ['payerName', 'providerCode', 'providerTransactionReference'],
              accountNumber: ['accountNumber', 'studentNumber'],
              baseAmount: ['baseAmount', 'ratingStatus'],
            }"
            ><template #toolbar>
              <USelect
                aria-label="Work queue"
                v-model="queueFilter"
                :items="filterItems"
                class="w-full sm:w-60"
              /> </template
            ><template #paymentNumber-cell="{ row: { original: payment } }">
              <p class="font-mono text-xs text-primary">
                {{ payment.paymentNumber }}
              </p>
              <p class="mt-1 text-xs text-muted">
                <EmhareCompactRecordLink kind="student-payments" :record-id="payment.id">
                  {{ date(payment.paidAt) }}
                </EmhareCompactRecordLink>
              </p>
            </template>
            <template #payerName-cell="{ row: { original: payment } }">
              <p class="font-medium">{{ payment.payerName }}</p>
              <p class="text-xs text-muted">
                {{ payment.providerCode }} ·
                {{ payment.providerTransactionReference }}
              </p>
            </template>
            <template #accountNumber-cell="{ row: { original: payment } }">
              <p :class="payment.inSuspense ? 'font-medium text-warning' : 'font-medium'">
                {{ payment.inSuspense ? "Suspense" : payment.accountNumber }}
              </p>
              <p class="text-xs text-muted">
                {{ title(payment.paymentChannel) }}
              </p>
            </template>
            <template #transactionAmount-cell="{ row: { original: payment } }"
              ><div class="font-medium">
                {{ money(payment.transactionAmount, payment.transactionCurrencyCode) }}
                <p
                  v-if="
                    payment.reconciliationStatus === 'RECONCILED' &&
                    !payment.inSuspense &&
                    !payment.reversed
                  "
                  class="text-xs text-muted tabular-nums"
                >
                  Available {{ money(payment.availableAmount, payment.transactionCurrencyCode) }}
                </p>
              </div></template
            >
            <template #baseAmount-cell="{ row: { original: payment } }">
              <p
                :class="
                  payment.ratingStatus === 'RATED'
                    ? 'font-medium text-success'
                    : 'font-medium text-error'
                "
              >
                {{ money(payment.baseAmount) }}
              </p>
              <p class="text-xs text-muted">
                {{ title(payment.ratingStatus) }}
              </p>
            </template>
            <template #reconciliationStatus-cell="{ row: { original: payment } }">
              <div class="flex flex-wrap gap-1">
                <UBadge
                  :label="title(payment.reconciliationStatus)"
                  :color="statusColour(payment.reconciliationStatus)"
                  variant="subtle"
                /><UBadge v-if="payment.reversed" label="Reversed" color="error" variant="subtle" />
              </div>
            </template>
            <template #receiptNumber-cell="{ row: { original: payment } }">
              <p class="font-mono text-xs">
                {{ payment.receiptNumber || "Not issued"
                }}<EmhareCompactRecordLink kind="payment-receipts" :record-id="payment.receiptId" />
              </p>
            </template>
            <template #actions-cell="{ row: { original: payment } }">
              <div class="flex justify-end gap-2">
                <EmhareRowAction
                  icon="i-lucide-percent"
                  v-if="
                    payment.ratingStatus === 'UNRATED' && payment.reconciliationStatus === 'PENDING'
                  "
                  label="Apply rate"
                  :loading="operatingId === payment.id"
                  @click="applyRate(payment)"
                /><UDropdownMenu
                  v-if="
                    !payment.reversed &&
                    (payment.reconciliationStatus === 'RECONCILED'
                      ? payment.inSuspense || !!payment.availableAmount
                      : payment.reconciliationStatus === 'PENDING')
                  "
                  :items="[
                    [
                      ...(payment.reconciliationStatus === 'PENDING' &&
                      payment.ratingStatus === 'RATED'
                        ? [
                            {
                              label: 'Reconcile payment',
                              icon: 'i-lucide-badge-check',
                              onSelect: () => decidePayment(payment, 'reconcile'),
                            },
                            {
                              label: 'Reject evidence',
                              icon: 'i-lucide-circle-x',
                              onSelect: () => decidePayment(payment, 'reject'),
                            },
                          ]
                        : []),
                      ...(payment.reconciliationStatus === 'RECONCILED' && payment.inSuspense
                        ? [
                            {
                              label: 'Resolve suspense',
                              icon: 'i-lucide-user-round-search',
                              onSelect: () => openSuspense(payment),
                            },
                          ]
                        : []),
                      ...(payment.reconciliationStatus === 'RECONCILED' && !payment.inSuspense
                        ? [
                            {
                              label: 'Allocate to invoice',
                              icon: 'i-lucide-link',
                              onSelect: () => openAllocation(payment),
                            },
                            ...(payment.availableAmount === payment.transactionAmount
                              ? [
                                  {
                                    label: 'Reverse payment',
                                    icon: 'i-lucide-rotate-ccw',
                                    onSelect: () => reversePayment(payment),
                                  },
                                ]
                              : []),
                          ]
                        : []),
                    ],
                  ]"
                  ><UButton
                    icon="i-lucide-ellipsis"
                    size="xs"
                    color="neutral"
                    variant="outline"
                    aria-label="Payment actions"
                /></UDropdownMenu>
              </div>
            </template>
            <template #empty> No payments match this work queue. </template></EmharePaginatedTable
          ></UCard
        >
        <EmharePaginatedTable
          v-else-if="activeDataset === 'rates'"
          class="rounded-lg border border-default"
          :data="rates.items"
          :total-records="rates.total"
          :load-page="rates.loadPage"
          :report="rates.report"
          :report-filters="rates.reportFilters"
          :loading="loading"
          :columns="[
            { accessorKey: 'sourceCurrencyCode', header: 'Currency' },
            { accessorKey: 'rateToBase', header: 'Rate' },
            { accessorKey: 'sourceName', header: 'Source' },
            { accessorKey: 'effectiveFrom', header: 'Effective dates' },
            { accessorKey: 'status', header: 'Status' },
            { id: 'actions', header: 'Actions' },
          ]"
          ><template #sourceCurrencyCode-cell="{ row: { original: rate } }"
            ><EmhareCompactRecordLink kind="exchange-rates" :record-id="rate.id">{{
              rate.sourceCurrencyCode
            }}</EmhareCompactRecordLink>
            → USD</template
          ><template #rateToBase-cell="{ row: { original: rate } }"
            ><span class="font-medium tabular-nums">{{ rate.rateToBase }}</span></template
          ><template #sourceName-cell="{ row: { original: rate } }"
            >{{ rate.sourceName }}
            <p class="text-xs text-muted">{{ rate.sourceReference }}</p></template
          ><template #effectiveFrom-cell="{ row: { original: rate } }"
            >{{ date(rate.effectiveFrom) }}
            <p class="text-xs text-muted">{{ date(rate.effectiveTo) }}</p></template
          ><template #status-cell="{ row: { original: rate } }"
            ><UBadge
              :label="rate.status"
              :color="statusColour(rate.status)"
              variant="subtle" /></template
          ><template #actions-cell="{ row: { original: rate } }"
            ><div class="flex justify-end gap-1">
              <EmhareRowAction
                v-if="rate.status === 'DRAFT'"
                label="Approve"
                icon="i-lucide-circle-check"
                :loading="operatingId === rate.id"
                @click="moveRate(rate, 'approve')"
              /><EmhareRowAction
                v-if="rate.status === 'ACTIVE'"
                label="Retire"
                icon="i-lucide-archive"
                :loading="operatingId === rate.id"
                @click="moveRate(rate, 'retire')"
              /></div></template
          ><template #empty>No foreign-currency rates captured.</template></EmharePaginatedTable
        ><EmharePaginatedTable
          v-else
          class="rounded-lg border border-default"
          :data="allocations.items"
          :total-records="allocations.total"
          :load-page="allocations.loadPage"
          :report="allocations.report"
          :report-filters="allocations.reportFilters"
          :loading="loading"
          :columns="[
            { accessorKey: 'allocationNumber', header: 'Allocation' },
            { accessorKey: 'paymentNumber', header: 'Payment' },
            { accessorKey: 'invoiceNumber', header: 'Invoice' },
            { accessorKey: 'transactionAmount', header: 'Amount' },
            { id: 'basis', header: 'USD basis' },
            { id: 'difference', header: 'Realised FX' },
            { id: 'actions', header: 'Actions' },
          ]"
          ><template #allocationNumber-cell="{ row: { original: allocation } }"
            ><EmhareCompactRecordLink kind="payment-allocations" :record-id="allocation.id">{{
              allocation.allocationNumber
            }}</EmhareCompactRecordLink
            ><UBadge
              v-if="allocation.reversed"
              label="Reversed"
              color="error"
              variant="subtle" /></template
          ><template #transactionAmount-cell="{ row: { original: allocation } }"
            ><div class="text-right font-medium tabular-nums">
              {{ money(allocation.transactionAmount, allocation.transactionCurrencyCode) }}
            </div></template
          ><template #basis-cell="{ row: { original: allocation } }"
            >Payment {{ money(allocation.paymentBaseAmount) }}
            <p class="text-xs text-muted">
              Invoice {{ money(allocation.invoiceBaseAmount) }}
            </p></template
          ><template #difference-cell="{ row: { original: allocation } }">{{
            money(allocation.realisedExchangeDifference)
          }}</template
          ><template #actions-cell="{ row: { original: allocation } }"
            ><div class="flex justify-end gap-1">
              <EmhareRowAction
                v-if="!allocation.reversed"
                icon="i-lucide-undo-2"
                label="Reverse"
                color="error"
                @click="reverseAllocation(allocation)"
              /></div></template
          ><template #empty>No payment allocations recorded.</template></EmharePaginatedTable
        >
      </div></template
    ></UDashboardPanel
  >

  <EmhareRecordDrawer v-model:open="rateModalOpen" title="Capture exchange rate"
    ><template #body
      ><div class="space-y-4">
        <div class="grid gap-4 sm:grid-cols-2">
          <UFormField label="Source currency" required
            ><UInput
              v-model="rateForm.sourceCurrencyCode"
              maxlength="3"
              class="w-full" /></UFormField
          ><UFormField label="USD per source unit" required
            ><UInput
              v-model.number="rateForm.rateToBase"
              type="number"
              min="0.00000001"
              step="0.00000001"
              class="w-full" /></UFormField
          ><UFormField label="Effective from" required
            ><UInput
              v-model="rateForm.effectiveFrom"
              type="datetime-local"
              class="w-full" /></UFormField
          ><UFormField label="Effective until"
            ><UInput v-model="rateForm.effectiveTo" type="datetime-local" class="w-full"
          /></UFormField>
        </div>
        <UFormField label="Published source" required
          ><UInput v-model="rateForm.sourceName" class="w-full" /></UFormField
        ><UFormField label="Source reference"
          ><UInput
            v-model="rateForm.sourceReference"
            class="w-full"
            placeholder="Circular, bulletin, or statement reference"
        /></UFormField></div></template
    ><template #footer
      ><div class="flex w-full justify-end gap-2">
        <UButton
          label="Cancel"
          color="neutral"
          variant="outline"
          @click="rateModalOpen = false"
        /><UButton
          label="Create draft rate"
          :loading="operatingId === 'rate'"
          @click="createRate"
        /></div></template
  ></EmhareRecordDrawer>
  <EmhareRecordDrawer
    v-model:open="paymentModalOpen"
    presentation="page"
    title="Capture payment evidence"
    ><template #body
      ><div class="space-y-4">
        <UFormField label="Student finance account"
          ><EmhareRemoteSelect
            resource="studentFinanceAccounts"
            role="combobox"
            aria-label="Student finance account"
            v-model="paymentForm.studentFinanceAccountId"
            class="w-full"
            clear
            placeholder="Leave empty for suspense"
        /></UFormField>
        <div class="grid gap-4 sm:grid-cols-2">
          <UFormField label="Payer name" required
            ><UInput v-model="paymentForm.payerName" class="w-full" /></UFormField
          ><UFormField label="Payment channel" required
            ><USelect
              v-model="paymentForm.paymentChannel"
              :items="channelItems"
              class="w-full" /></UFormField
          ><UFormField label="Provider code" required
            ><UInput
              v-model="paymentForm.providerCode"
              class="w-full"
              placeholder="BANK, PAYNOW, ECOCASH" /></UFormField
          ><UFormField label="Provider transaction reference" required
            ><UInput
              v-model="paymentForm.providerTransactionReference"
              class="w-full" /></UFormField
          ><UFormField label="Transaction currency" required
            ><USelect
              v-model="paymentForm.transactionCurrencyCode"
              :items="currencyItems"
              class="w-full" /></UFormField
          ><UFormField label="Transaction amount" required
            ><UInput
              v-model.number="paymentForm.transactionAmount"
              type="number"
              min="0.01"
              step="0.01"
              class="w-full" /></UFormField
          ><UFormField label="Provider paid timestamp" required
            ><UInput
              v-model="paymentForm.paidAt"
              type="datetime-local"
              class="w-full" /></UFormField
          ><UFormField label="Provider event fingerprint" required
            ><UInput v-model="paymentForm.providerEventFingerprint" class="w-full"
          /></UFormField>
        </div>
        <UAlert
          v-if="paymentForm.transactionCurrencyCode !== 'USD'"
          color="warning"
          variant="soft"
          title="No fallback exchange rate"
          description="If no approved rate covers the provider paid timestamp, Finance stores this payment as unrated and blocks reconciliation."
        /></div></template
    ><template #footer
      ><div class="flex w-full justify-end gap-2">
        <UButton
          label="Cancel"
          color="neutral"
          variant="outline"
          @click="paymentModalOpen = false"
        /><UButton
          label="Capture immutable evidence"
          :loading="operatingId === 'payment'"
          @click="capturePayment"
        /></div></template
  ></EmhareRecordDrawer>
  <EmhareRecordDrawer v-model:open="suspenseModalOpen" title="Resolve suspense payment"
    ><template #body
      ><div class="space-y-4">
        <UFormField label="Student finance account" required
          ><EmhareRemoteSelect
            resource="studentFinanceAccounts"
            role="combobox"
            aria-label="Student finance account"
            v-model="suspenseForm.studentFinanceAccountId"
            class="w-full" /></UFormField
        ><UFormField label="Matching evidence" required
          ><UTextarea v-model="suspenseForm.reason" :rows="4" class="w-full" /></UFormField
        ><UAlert
          color="primary"
          variant="soft"
          title="Receipt issuance"
          description="A receipt is issued from the original reconciled payment immediately after the account assignment succeeds."
        /></div></template
    ><template #footer
      ><div class="flex w-full justify-end gap-2">
        <UButton
          label="Cancel"
          color="neutral"
          variant="outline"
          @click="suspenseModalOpen = false"
        /><UButton
          label="Assign and issue receipt"
          :loading="operatingId === selectedPayment?.id"
          @click="resolveSuspense"
        /></div></template
  ></EmhareRecordDrawer>
  <EmhareRecordDrawer v-model:open="allocationModalOpen" title="Allocate payment to invoice"
    ><template #body
      ><div class="space-y-4">
        <div class="flex flex-wrap justify-between gap-2 font-medium">
          <span>{{ selectedPayment?.paymentNumber }} · {{ selectedPayment?.accountNumber }}</span>
          <span class="tabular-nums"
            >Available
            {{
              money(selectedPayment?.availableAmount, selectedPayment?.transactionCurrencyCode)
            }}</span
          >
        </div>
        <UFormField label="Matching posted invoice" required
          ><EmhareFinanceSelect
            role="combobox"
            value-key="value"
            aria-label="Matching posted invoice"
            v-model="allocationForm.invoiceId"
            :close-on-select="true"
            @selected="selectInvoice"
            v-if="selectedPayment?.studentFinanceAccountId"
            resource="invoices"
            :params="{
              openOnly: true,
              accountId: selectedPayment.studentFinanceAccountId,
              currency: selectedPayment.transactionCurrencyCode,
            }"
            class="w-full" /></UFormField
        ><UFormField label="Transaction amount" required
          ><UInput
            v-model.number="allocationForm.transactionAmount"
            :max="maximumAllocation"
            type="number"
            min="0.01"
            step="0.01"
            class="w-full"
        /></UFormField>
        <p
          v-if="allocationForm.transactionAmount > maximumAllocation"
          role="alert"
          class="text-sm text-error"
        >
          Maximum allocation
          {{ money(maximumAllocation, selectedPayment?.transactionCurrencyCode) }}
        </p>
        <UFormField label="Allocation evidence" required
          ><UTextarea v-model="allocationForm.reason" :rows="4" class="w-full"
        /></UFormField></div></template
    ><template #footer
      ><div class="flex w-full justify-end gap-2">
        <UButton
          label="Cancel"
          color="neutral"
          variant="outline"
          @click="allocationModalOpen = false"
        /><UButton
          label="Allocate payment"
          :disabled="
            !allocationForm.invoiceId ||
            !allocationForm.reason.trim() ||
            !(
              allocationForm.transactionAmount > 0 &&
              allocationForm.transactionAmount <= maximumAllocation
            )
          "
          :loading="operatingId === selectedPayment?.id"
          @click="allocate"
        /></div></template
  ></EmhareRecordDrawer>
</template>
