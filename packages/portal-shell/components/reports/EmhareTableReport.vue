<script setup lang="ts">
// Author: Tinashe K
import { ref, computed, useId, watch } from "vue";
import EmhareReportPage from "./EmhareReportPage.vue";
import EmhareRecentReports from "./EmhareRecentReports.vue";
import EmhareInfoTip from "../actions/EmhareInfoTip.vue";
import EmhareRemoteSelect from "../forms/EmhareRemoteSelect.vue";
import { registerFilters, useTableReports } from "../../composables/useTableReports";
import { useReportRuns } from "../../composables/useReportRuns";
import type { RegisterParams } from "../../utils/register-page";
const props = defineProps<{ resource: string; criteria?: RegisterParams; total?: number }>();
const reports = useTableReports();
const code = computed(() => "table-" + props.resource);
const definition = computed(() => reports?.catalogue.value[code.value]);
const id = useId();
const open = ref(false),
  history = ref(false);
const draft = ref<Record<string, string>>({});
const columns = computed(() =>
  Object.entries(definition.value?.columns ?? {}).map(([value, label]) => ({ value, label })),
);
const source = computed(() => registerFilters(props.criteria ?? {}));
const scopeLabel = computed(() =>
  props.total != null &&
  JSON.stringify(source.value) === JSON.stringify(registerFilters(draft.value))
    ? props.total.toLocaleString() + " " + (props.total === 1 ? "record" : "records")
    : "All matching records",
);
const filterLabels: Record<string, string> = {
  status: "Status",
  priceStatus: "Price status",
  rating: "Rating",
  studentNumber: "Student number",
  category: "Category",
  applicationStatus: "Application status",
  kind: "Kind",
  workflowStatus: "Workflow status",
  publicationStatus: "Publication status",
  verificationStatus: "Verification status",
  queue: "Queue",
};
const inherited = computed(() =>
  Object.keys(draft.value)
    .filter(
      (k) =>
        (k.startsWith("filter.") || Object.hasOwn(filterLabels, k)) &&
        !(
          props.resource === "payments" &&
          (k === "filter.transactionCurrencyCode" || k === "queue")
        ),
    )
    .map((key) => {
      const field = key.replace(/^filter[.]/, "");
      return {
        key,
        field,
        label: filterLabels[field] ?? definition.value?.columns[field] ?? field,
      };
    }),
);
const { generate, starting, startError } = useReportRuns();
const choices = (items: string[], label: string) => [
  { value: "ALL", label },
  ...items.map((value) => ({
    value,
    label: value[0] + value.slice(1).toLowerCase().replaceAll("_", " "),
  })),
];
const channels = choices(
  ["CASH", "BANK_TRANSFER", "CARD", "MOBILE_MONEY", "ONLINE", "OTHER"],
  "All channels",
);
const currencies = [
  { value: "ALL", label: "All currencies" },
  { value: "USD", label: "USD" },
  { value: "ZWG", label: "ZWG" },
];
const selectionError = computed(() =>
  props.resource === "invoiceEvents" &&
  (!draft.value.ids || draft.value.ids.split(",").length > 100)
    ? "Select between 1 and 100 saved billing events."
    : "",
);
const dateError = computed(() =>
  draft.value.paidFrom && draft.value.paidUntil && draft.value.paidFrom > draft.value.paidUntil
    ? "Select an end date on or after the start date."
    : "",
);
const stages = choices(
  ["VERIFICATION", "ACADEMIC_REVIEW", "ADMISSION_DECISION", "OFFER", "RESPONSE"],
  "All stages",
);
const queues = choices(
  ["PENDING", "UNRATED", "SUSPENSE", "RECONCILED", "REVERSED"],
  "All payments",
);
function sync() {
  draft.value = { ...source.value };
  startError.value = "";
}
function toggle() {
  if (!open.value && !Object.keys(draft.value).length) sync();
  open.value = !open.value;
}
watch(
  code,
  () => {
    open.value = false;
    history.value = false;
    draft.value = {};
    if (reports?.returning.value?.code === code.value) {
      draft.value = { ...reports.returning.value.filters };
      reports.returning.value = undefined;
      open.value = true;
    }
  },
  { immediate: true },
);
watch(source, (next, old) => {
  if (
    [
      "ids",
      "recordId",
      "sittingId",
      "structureId",
      "userId",
      "lookupSetId",
      "programmeVersionId",
    ].some((key) => next[key] !== old[key])
  ) {
    open.value = false;
    history.value = false;
  }
  if (!open.value && JSON.stringify(next) !== JSON.stringify(old)) draft.value = {};
});
function start() {
  const filters = registerFilters(draft.value);
  if (!filters.contains) delete filters.match;
  for (const key of [
    "stage",
    "intakeId",
    "programmeId",
    "academicUnitId",
    "queue",
    "paymentChannel",
    "filter.transactionCurrencyCode",
  ])
    if (filters[key] === "ALL") delete filters[key];
  const report = code.value;
  const home = reports!.currentPath();
  return generate("overview", report, filters, (job) => {
    reports!.drafts.set(job, { code: report, home, filters });
    if (reports!.drafts.size > 20) reports!.drafts.delete(reports!.drafts.keys().next().value!);
  });
}
</script>
<template>
  <div
    v-if="definition"
    class="mx-2 my-2 min-w-0 overflow-hidden rounded-lg border border-primary/20"
    data-table-report
  >
    <button
      type="button"
      class="flex w-full items-center gap-2 border-l-4 border-[#CB920E] bg-primary/5 px-3 py-2.5 text-left text-sm font-semibold text-primary hover:bg-primary/10 focus-visible:ring-2 focus-visible:ring-inset"
      :aria-expanded="open"
      :aria-controls="id"
      @click="toggle"
    >
      <UIcon name="i-lucide-file-chart-column" class="size-4 shrink-0" />
      Report generator
      <span
        class="hidden min-w-0 truncate border-l border-accented pl-3 text-xs font-normal text-muted sm:block"
        >{{ definition.title }}</span
      >
      <UIcon
        class="ml-auto size-4 shrink-0"
        :name="open ? 'i-lucide-chevron-up' : 'i-lucide-chevron-down'"
      />
    </button>
    <div :id="id" v-show="open">
      <EmhareReportPage
        v-if="open"
        action="Generate"
        :loading="starting"
        :disabled="!!(dateError || selectionError)"
        :error="selectionError || dateError || startError"
        @generate="start"
      >
        <template #filters>
          <div class="grid gap-3 sm:grid-cols-2 lg:grid-cols-[repeat(auto-fit,minmax(11rem,1fr))]">
            <UFormField label="Search"
              ><UInput
                v-model="draft.search"
                aria-label="Report search"
                placeholder="All records"
                icon="i-lucide-search"
                class="w-full"
            /></UFormField>
            <template v-if="resource === 'applications'">
              <UFormField label="Intake"
                ><EmhareRemoteSelect
                  v-model="draft.intakeId"
                  resource="intakes"
                  aria-label="Report intake"
                  placeholder="All intakes"
                  :items="[{ label: 'All intakes', value: 'ALL' }]"
                  class="w-full"
              /></UFormField>
              <UFormField label="Academic unit"
                ><EmhareRemoteSelect
                  v-model="draft.academicUnitId"
                  resource="academicUnits"
                  aria-label="Report academic unit"
                  placeholder="All academic units"
                  :items="[{ label: 'All academic units', value: 'ALL' }]"
                  class="w-full"
                  @selected="draft.programmeId = 'ALL'"
              /></UFormField>
              <UFormField label="Programme"
                ><EmhareRemoteSelect
                  v-model="draft.programmeId"
                  resource="programmes"
                  :params="{
                    ownerId: draft.academicUnitId === 'ALL' ? undefined : draft.academicUnitId,
                  }"
                  aria-label="Report programme"
                  placeholder="All programmes"
                  :items="[{ label: 'All programmes', value: 'ALL' }]"
                  class="w-full"
              /></UFormField>
              <UFormField label="Stage"
                ><USelect
                  v-model="draft.stage"
                  aria-label="Report stage"
                  :items="stages"
                  placeholder="All stages"
                  class="w-full"
              /></UFormField>
              <UFormField label="Outcome"
                ><UInput
                  v-model="draft.outcome"
                  aria-label="Report outcome"
                  placeholder="All outcomes"
                  class="w-full"
              /></UFormField>
            </template>
            <template v-if="resource === 'payments'">
              <UFormField label="Paid from"
                ><UInput type="date" aria-label="Paid from" v-model="draft.paidFrom" class="w-full"
              /></UFormField>
              <UFormField label="Paid until"
                ><UInput
                  type="date"
                  aria-label="Paid until"
                  v-model="draft.paidUntil"
                  class="w-full"
              /></UFormField>
              <UFormField label="Payment channel"
                ><USelect
                  aria-label="Report channel"
                  v-model="draft.paymentChannel"
                  :items="channels"
                  placeholder="All channels"
                  class="w-full"
              /></UFormField>
              <UFormField label="Currency"
                ><USelect
                  aria-label="Report currency"
                  v-model="draft['filter.transactionCurrencyCode']"
                  :items="currencies"
                  placeholder="All currencies"
                  class="w-full"
              /></UFormField>
              <UFormField label="Payment status"
                ><USelect
                  v-model="draft.queue"
                  aria-label="Payment status"
                  :items="queues"
                  placeholder="All payments"
                  class="w-full"
              /></UFormField>
            </template>
            <template v-if="resource !== 'applications'">
              <UFormField label="Report column"
                ><USelect
                  v-model="draft.match"
                  aria-label="Report column"
                  :items="columns"
                  placeholder="Choose column"
                  class="w-full"
              /></UFormField>
              <UFormField label="Contains"
                ><UInput
                  v-model="draft.contains"
                  :disabled="!draft.match"
                  aria-label="Report value"
                  placeholder="Any value"
                  class="w-full"
              /></UFormField>
            </template>
            <UFormField v-for="{ key, field, label } in inherited" :key="key" :label="label"
              ><UInput v-model="draft[key]" :aria-label="'Report filter ' + field" class="w-full"
            /></UFormField>
          </div>
        </template>
        <template #actions>
          <span class="inline-flex items-center text-xs text-muted"
            >{{ scopeLabel
            }}<EmhareInfoTip
              label="Report scope"
              text="Reports use up to 5,000 saved records across all pages. Changes here leave the table unchanged."
          /></span>
          <UButton
            type="button"
            label="Recent reports"
            size="sm"
            variant="link"
            :aria-expanded="history"
            @click="history = !history"
          />
        </template>
        <template #secondary
          ><UButton
            type="button"
            data-use-table-filters
            label="Use table filters"
            icon="i-lucide-list-filter"
            variant="ghost"
            @click="sync"
        /></template>
        <template #history
          ><EmhareRecentReports v-if="history" source="overview" :codes="[code]"
        /></template>
      </EmhareReportPage>
    </div>
  </div>
  <UButton
    v-else-if="reports?.error.value"
    type="button"
    label="Retry report catalogue"
    icon="i-lucide-refresh-cw"
    variant="ghost"
    @click="reports.load()"
  />
</template>
