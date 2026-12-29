<script setup lang="ts">
// Author: Tinashe K
import { computed, onMounted, ref } from "vue";
import type { FeeReference, ApplicationPaymentRow } from "../../../utils/application-payment";
import type { RecordAudit } from "../../../types/record-audit";
import { requestRegisterPage } from "../../../utils/register-page";
import EmhareRecordAuditHistory from "../EmhareRecordAuditHistory.vue";

type AuditPage = { history: RecordAudit; actorNames: Record<string, string> };
const props = defineProps<{
  fee: FeeReference;
  row?: ApplicationPaymentRow;
  loadAudit: (id: string, cursor: string) => Promise<AuditPage | null>;
}>();
const api = useEmhareApi();
const activity = ref(props.row);
const activityError = ref(false);
const audit = ref<AuditPage | null>(null);
const auditLoading = ref(true);
const dates = new Intl.DateTimeFormat("en-ZW", {
  dateStyle: "medium",
  timeStyle: "short",
  timeZone: "Africa/Harare",
});
const amounts = new Intl.NumberFormat("en-ZW", {
  minimumFractionDigits: 2,
  maximumFractionDigits: 2,
});
const date = (value: string | null) => (value ? dates.format(new Date(value)) : "—");
const money = (currency: string, value: number | null) =>
  value == null ? "Unrated" : currency + " " + amounts.format(value);
const label = (value: string) => value.replaceAll("_", " ").toLowerCase();

interface DetailSection {
  title: string;
  status: string;
  facts: [string, string | null][];
}

const sections = computed(() => {
  const fee = props.fee;
  const details: DetailSection[] = [
    {
      title: fee.reference,
      status: fee.status,
      facts: [
        ["Amount due", money(fee.currencyCode, fee.amountDue)],
        ["Base amount due", money(fee.baseCurrencyCode, fee.baseAmountDue)],
        ["Rating status", fee.ratingStatus],
        ["Required for submission", fee.requiredForSubmission ? "Yes" : "No"],
        ["Workflow cleared", fee.workflowCleared ? "Yes" : "No"],
        ["Expires at", date(fee.expiresAt)],
        ["Paid at", date(fee.paidAt)],
        ["Application ID", fee.applicationId],
      ],
    },
  ];
  const row = activity.value;
  if (row && row.kind !== "Reference") {
    details.push({
      title: row.kind === "Payment" ? "Payment" : "Provider attempt",
      status: row.status,
      facts: [
        ["Provider", row.provider],
        ["Amount", money(row.currency, row.amount)],
        ["Provider reference", row.providerReference],
        ["Receipt", row.receiptNumber],
        ["Recorded", date(row.createdAt)],
        ["USD amount", money("USD", row.baseAmount)],
        ["Attempt reference", row.attemptReference],
        ["Correlator", row.correlator],
        ["Mobile ending", row.phoneEnding],
      ],
    });
  }
  return details;
});

const loadAuditPage = (cursor: string) => props.loadAudit(props.fee.id, cursor);
async function refreshAudit() {
  auditLoading.value = true;
  try {
    audit.value = await loadAuditPage("");
  } catch {
    audit.value = null;
  } finally {
    auditLoading.value = false;
  }
}
// Deep links and newly confirmed bank payments have no selected register row.
async function loadActivity() {
  activityError.value = false;
  try {
    const { items } = await requestRegisterPage<ApplicationPaymentRow>(api, "applicationPayments", {
      "filter.reference": props.fee.reference,
      queue: props.fee.status === "PAID" ? "PAYMENTS" : "ALL",
    });
    activity.value = items.find((item) => item.reference === props.fee.reference);
  } catch {
    activityError.value = true;
  }
}
onMounted(() => {
  void refreshAudit();
  if (!activity.value) void loadActivity();
});
</script>

<template>
  <section
    aria-label="Fee details"
    class="divide-y divide-default rounded-lg border border-default bg-default"
  >
    <div v-for="section in sections" :key="section.title" class="space-y-3 p-4">
      <header class="flex flex-wrap items-center justify-between gap-2">
        <h2 class="break-words font-semibold text-highlighted">{{ section.title }}</h2>
        <EmhareStatusPill
          :label="label(section.status)"
          :tone="['PAID', 'CONFIRMED'].includes(section.status) ? 'success' : 'neutral'"
          class="capitalize"
        />
      </header>
      <dl class="grid grid-cols-1 gap-x-4 gap-y-3 sm:grid-cols-2">
        <template v-for="[name, value] in section.facts" :key="name">
          <div v-if="value != null" class="min-w-0">
            <dt class="text-xs text-muted">{{ name }}</dt>
            <dd class="mt-0.5 wrap-anywhere text-sm font-medium text-highlighted">{{ value }}</dd>
          </div>
        </template>
      </dl>
    </div>
    <p v-if="fee.ratingStatus === 'UNRATED'" class="p-4 text-sm text-muted">
      Awaiting an effective exchange rate.
    </p>
    <div v-if="activityError" class="space-y-2 p-4">
      <p role="alert">Payment activity unavailable.</p>
      <UButton
        label="Retry payment activity"
        color="neutral"
        variant="outline"
        @click="loadActivity"
      />
    </div>
  </section>
  <EmhareRecordAuditHistory v-if="audit" v-bind="audit" :load-page="loadAuditPage" />
  <USkeleton v-else-if="auditLoading" class="h-28 w-full" aria-label="Loading audit history" />
  <div v-else class="space-y-2">
    <UAlert title="Audit history unavailable" color="neutral" variant="soft" />
    <UButton label="Retry audit history" color="neutral" variant="outline" @click="refreshAudit" />
  </div>
</template>
