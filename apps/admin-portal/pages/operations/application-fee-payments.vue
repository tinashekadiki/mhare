<script setup lang="ts">
// Author: Tinashe K
import EmhareApplicationFeeDetails from "@emhare/portal-shell/components/domain/finance/EmhareApplicationFeeDetails.vue";
import type { RecordAudit } from "@emhare/portal-shell/types/record-audit";
import { resolveAuditActorNames } from "../../utils/compact-audit-actors";
import { compactRegisters } from "../../utils/compact-registers";
import EmhareRowAction from "@emhare/portal-shell/components/actions/EmhareRowAction.vue";
import EmhareBankPaymentForm from "@emhare/portal-shell/components/domain/finance/EmhareBankPaymentForm.vue";
import { useServerRegister } from "@emhare/portal-shell/composables/useServerRegister";
import {
  applicationPaymentPath,
  checkEcoCashPayment,
  type FeeReference,
  type ApplicationPaymentRow,
} from "@emhare/portal-shell/utils/application-payment";
import type { EmhareStatusTone } from "@emhare/portal-shell/types/emhare-ui";

definePageMeta({ layout: "dashboard" });
const api = useEmhareApi();
const route = useRoute();
const auth = useEmhareAuth();
const { showError } = useEmhareConfirm();
const canConfirm = computed(() => auth.hasPermission("FINANCE_APPLICATION_PAYMENT_CONFIRM"));
const selected = ref<FeeReference>();
const selectedRow = ref<ApplicationPaymentRow>();
const busy = ref(false);
const message = ref("");
const search = ref("");
const provider = ref("ALL");
const activity = ref("ALL");
const providers = [
  { label: "All providers", value: "ALL" },
  { label: "Bank transfer", value: "BANK_TRANSFER" },
  { label: "CBZ iVeri", value: "CBZ_IVERI_LITE" },
  { label: "EcoCash", value: "ECOCASH" },
  { label: "ZimSwitch", value: "ZIMSWITCH" },
  { label: "Unassigned", value: "UNASSIGNED" },
];
const activities = [
  { label: "All activity", value: "ALL" },
  { label: "Payments only", value: "PAYMENTS" },
  { label: "Unsettled attempts", value: "ATTEMPTS" },
  { label: "EcoCash to reconcile", value: "RECONCILIATION" },
];
const payments = useServerRegister(
  "applicationPayments",
  () => ({
    "filter.providerCode": provider.value === "ALL" ? undefined : provider.value,
    queue: activity.value === "ALL" ? undefined : activity.value,
  }),
  search,
);
const columns = [
  { accessorKey: "reference", header: "Reference" },
  { accessorKey: "kind", header: "Type" },
  { accessorKey: "provider", header: "Provider" },
  { accessorKey: "amount", header: "Amount" },
  { accessorKey: "status", header: "Status" },
  { accessorKey: "providerReference", header: "Provider reference" },
  { accessorKey: "receiptNumber", header: "Receipt" },
  { accessorKey: "createdAt", header: "Recorded" },
  { accessorKey: "paidAt", header: "Paid at", hidden: true },
  { accessorKey: "feeStatus", header: "Fee status", hidden: true },
  { accessorKey: "currency", header: "Currency", hidden: true },
  { accessorKey: "baseAmount", header: "USD amount", hidden: true },
  { accessorKey: "ratingStatus", header: "Rating status", hidden: true },
  { accessorKey: "attemptReference", header: "Attempt reference", hidden: true },
  { accessorKey: "correlator", header: "Correlator", hidden: true },
  { accessorKey: "phoneEnding", header: "Mobile ending", hidden: true },
  { id: "actions", header: "Actions", enableSorting: false, enableColumnFilter: false },
];
const statusTones: Record<string, EmhareStatusTone> = {
  CONFIRMED: "success",
  PAID: "success",
  FAILED: "error",
  REVERSED: "error",
  PENDING: "warning",
  PENDING_CONFIRMATION: "warning",
  RECONCILIATION_REQUIRED: "warning",
};
const dateTime = new Intl.DateTimeFormat("en-ZW", { dateStyle: "medium", timeStyle: "short" });
const amountFormat = new Intl.NumberFormat("en-ZW", {
  minimumFractionDigits: 2,
  maximumFractionDigits: 2,
});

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
  await payments.refresh();
  const reference = route.query.reference;
  if (typeof reference === "string" && reference.trim()) await lookup(reference.trim());
});
async function loadReferenceAudit(id: string, cursor = "") {
  const endpoint = compactRegisters.get("application-payment-references")!.api;
  const { audit: history } = await api.request<{ audit: RecordAudit | null }>(
    endpoint +
      "/" +
      encodeURIComponent(id) +
      "?audit=true" +
      (cursor ? "&auditCursor=" + encodeURIComponent(cursor) : ""),
  );
  if (!history) return null;
  const actorNames = await resolveAuditActorNames(history, {
    currentUser: auth.currentUserProfile?.value?.user,
    canReadDirectory: auth.hasPermission("CORE_AUDIT_READ"),
    lookup: (ids) =>
      api.request<Record<string, string>>(
        "/api/core/audit-actors?ids=" + encodeURIComponent(ids.join(",")),
      ),
  });
  return { history, actorNames };
}
function lookup(reference: string, row?: ApplicationPaymentRow) {
  return run(async () => {
    const fee = await api.request<FeeReference>(
      applicationPaymentPath + "/lookup?reference=" + encodeURIComponent(reference),
    );
    selectedRow.value = row;
    selected.value = fee;
  });
}
function bankPaymentConfirmed(payment: FeeReference) {
  selectedRow.value = undefined;
  selected.value = payment;
  message.value = "Bank payment confirmed.";
  void payments.refresh();
}
function checkAttempt(row: ApplicationPaymentRow) {
  const attemptId = row.ecoCashAttemptId;
  if (!canConfirm.value || !attemptId) return;
  return run(async () => {
    const state = await checkEcoCashPayment(api.request, attemptId);
    message.value = row.reference + " · " + state;
    await payments.refresh();
  });
}
</script>
<template>
  <UDashboardPanel>
    <template #header>
      <EmhareRegisterToolbar title="Application fee payments">
        <template #summary>
          <span class="text-sm text-muted"
            >{{ payments.total }} {{ payments.total === 1 ? "record" : "records" }}</span
          >
        </template>
        <UInput
          v-model="search"
          icon="i-lucide-search"
          aria-label="Search payments"
          placeholder="Search reference, receipt or provider"
          class="min-w-0 grow basis-full sm:basis-48"
        />
        <USelect
          v-model="provider"
          aria-label="Payment provider"
          :items="providers"
          class="min-w-0 flex-1 sm:w-44 sm:flex-none"
        />
        <USelect
          v-model="activity"
          aria-label="Payment activity"
          :items="activities"
          class="min-w-0 flex-1 sm:w-52 sm:flex-none"
        />
        <template #actions>
          <UButton
            label="Refresh"
            icon="i-lucide-refresh-cw"
            variant="outline"
            color="neutral"
            :loading="payments.loading"
            :disabled="busy"
            @click="payments.refresh"
          />
        </template>
      </EmhareRegisterToolbar>
    </template>
    <template #body>
      <div class="min-w-0 space-y-3">
        <UAlert
          v-if="payments.error"
          color="error"
          variant="soft"
          title="Payments could not be loaded"
          :description="payments.error"
        />
        <p v-if="message && !selected" role="status" class="text-sm">{{ message }}</p>
        <UCard :ui="{ body: 'p-0' }">
          <EmharePaginatedTable
            v-bind="payments.table"
            :data="payments.items"
            :columns="columns"
            :loading="payments.loading"
            :ui="{ th: 'px-3 py-2', td: 'px-3 py-2' }"
            sticky
          >
            <template #empty>
              <span v-if="!payments.error && !payments.loading"
                >No matching payments, attempts or fee references.</span
              >
            </template>
            <template #reference-cell="{ row: { original } }">
              <button
                type="button"
                class="font-medium text-primary underline underline-offset-4"
                :disabled="busy"
                @click="lookup(original.reference, original)"
              >
                {{ original.reference }}
              </button>
            </template>
            <template #kind-cell="{ row: { original } }">
              <EmhareCompactRecordLink
                v-if="original.ecoCashAttemptId"
                kind="ecocash-attempts"
                :record-id="original.ecoCashAttemptId"
                >{{ original.kind }}</EmhareCompactRecordLink
              >
              <span v-else>{{ original.kind }}</span>
            </template>
            <template #amount-cell="{ row: { original } }"
              ><span class="whitespace-nowrap tabular-nums"
                >{{ original.currency }} {{ amountFormat.format(original.amount) }}</span
              ></template
            >
            <template #baseAmount-cell="{ row: { original } }">{{
              original.baseAmount == null ? "Unrated" : amountFormat.format(original.baseAmount)
            }}</template>
            <template #status-cell="{ row: { original } }">
              <EmhareStatusPill
                :label="original.status.replaceAll('_', ' ').toLowerCase()"
                :tone="statusTones[original.status] ?? 'neutral'"
                class="capitalize"
              />
            </template>
            <template #createdAt-cell="{ row: { original } }">{{
              dateTime.format(new Date(original.createdAt))
            }}</template>
            <template #paidAt-cell="{ row: { original } }">{{
              original.paidAt ? dateTime.format(new Date(original.paidAt)) : "—"
            }}</template>
            <template #receiptNumber-cell="{ row: { original } }">{{
              original.receiptNumber ?? "—"
            }}</template>
            <template #providerReference-cell="{ row: { original } }">{{
              original.providerReference ?? "—"
            }}</template>
            <template #actions-cell="{ row: { original } }">
              <div class="flex items-center">
                <EmhareRowAction
                  label="View reference"
                  icon="i-lucide-eye"
                  :disabled="busy"
                  @click="lookup(original.reference, original)"
                />
                <EmhareRowAction
                  v-if="canConfirm && original.ecoCashAttemptId"
                  label="Check with EcoCash"
                  icon="i-lucide-refresh-cw"
                  :disabled="busy"
                  @click="checkAttempt(original)"
                />
              </div>
            </template>
          </EmharePaginatedTable>
        </UCard>
      </div>
      <EmhareRecordDrawer
        v-if="selected"
        :open="true"
        :busy="busy"
        title="Application fee reference"
        @update:open="selected = undefined"
      >
        <template #body>
          <EmhareApplicationFeeDetails
            :key="selected.id + selected.status"
            :fee="selected"
            :row="selectedRow"
            :load-audit="loadReferenceAudit"
          />
          <p v-if="message" role="status">{{ message }}</p>
          <EmhareBankPaymentForm
            v-model:busy="busy"
            :fee="selected"
            @confirmed="bankPaymentConfirmed"
          />
        </template>
        <template #footer>
          <UButton
            label="Close"
            color="neutral"
            variant="outline"
            :disabled="busy"
            @click="selected = undefined"
          />
        </template>
      </EmhareRecordDrawer>
    </template>
  </UDashboardPanel>
</template>
