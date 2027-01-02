<script setup lang="ts">
import { notifyTasksChanged } from "@emhare/portal-shell/utils/task-events";
import EmhareReportPage from "@emhare/portal-shell/components/reports/EmhareReportPage.vue";
import { useReportRuns } from "@emhare/portal-shell/composables/useReportRuns";
import EmhareRecentReports from "@emhare/portal-shell/components/reports/EmhareRecentReports.vue";

import EmhareRemoteSelect from "@emhare/portal-shell/components/forms/EmhareRemoteSelect.vue";
import { watch, onBeforeUnmount } from "vue";
import { columnParameters, type ColumnQuery } from "@emhare/portal-shell/utils/table-records";
import type {
  AdmissionsOperationalReport,
  AdmissionsReportDefinition,
} from "@emhare/portal-shell/types/admissions";

defineOptions({ name: "AdmissionsOperationalReportPage" });
definePageMeta({ layout: "dashboard", key: (route) => route.fullPath });

const api = useEmhareApi();
const auth = useEmhareAuth();
const route = useRoute();

const ALL_FILTER_OPTION_VALUE = "__ALL__";
const loading = ref(false);
const { generate, starting, startError } = useReportRuns();
const errorMessage = ref("");
const report = ref<AdmissionsOperationalReport | null>(null);

const initialFilters = {
  intakeId: ALL_FILTER_OPTION_VALUE,
  programmeId: ALL_FILTER_OPTION_VALUE,
  applicationTypeId: ALL_FILTER_OPTION_VALUE,
  categoryCode: ALL_FILTER_OPTION_VALUE,
  genderCode: ALL_FILTER_OPTION_VALUE,
  applicationStatus: ALL_FILTER_OPTION_VALUE,
  paidFrom: ALL_FILTER_OPTION_VALUE,
  paidTo: ALL_FILTER_OPTION_VALUE,
};
const filters = ref({ ...initialFilters });
function dateFilter(key: "paidFrom" | "paidTo") {
  const value = filters.value[key];
  return value === ALL_FILTER_OPTION_VALUE ? "" : value;
}
function setDateFilter(key: "paidFrom" | "paidTo", value: string | number | null | undefined) {
  filters.value[key] = value ? String(value) : ALL_FILTER_OPTION_VALUE;
}
const invalidPaidRange = computed(
  () =>
    filters.value.paidFrom !== ALL_FILTER_OPTION_VALUE &&
    filters.value.paidTo !== ALL_FILTER_OPTION_VALUE &&
    filters.value.paidFrom > filters.value.paidTo,
);
type ReportUnit = { id: string; hasChildren: boolean };
const units = ref<ReportUnit[]>([]);
const academicUnitId = computed(() => units.value.at(-1)?.id);
const unitLevels = computed(
  () => units.value.length + (units.value.at(-1)?.hasChildren === false ? 0 : 1),
);
function selectUnit(index: number, unit?: ReportUnit) {
  units.value = units.value.slice(0, index);
  if (unit) units.value.push(unit);
  filters.value.programmeId = ALL_FILTER_OPTION_VALUE;
}
function statusLabel(row: { name: string }) {
  return row.name;
}

const reportCode = computed(
  () =>
    String(route.params.reportCode ?? "")
      .replaceAll("-", "_")
      .toUpperCase() as AdmissionsReportDefinition["code"],
);
/** Reports that narrow by the 1st-choice academic unit (ADR-0037). */
const unitScoped = computed(
  () => reportCode.value === "APPLICANT_REGISTERS" || reportCode.value === "PAYMENTS_RECEIVED",
);
const canExport = computed(
  () =>
    auth.hasPermission("ADMISSIONS_APPLICATION_REVIEW") ||
    auth.hasPermission("ADMISSIONS_REPORT_EXPORT"),
);
const maximumChartValue = computed(() =>
  Math.max(1, ...(report.value?.chart.map((point) => point.value) ?? [1])),
);

const page = ref(1),
  size = ref(25),
  search = ref(""),
  total = ref(0);
const columns = ref<ColumnQuery>({});
let requestId = 0;
let searchTimer: ReturnType<typeof setTimeout>;
type ReportJob = {
  id: string;
  state: string;
  detail?: string;
  format?: string | null;
  filters?:
    | (Partial<typeof filters.value> & {
        academicUnit?: { path: string[]; hasChildren: boolean } | null;
      })
    | null;
};
const linkedJob = route.query?.job;
const openingLink = linkedJob !== undefined;
const unknownFilters = ref(false);
const canDownloadRegister = computed(
  () =>
    reportCode.value === "APPLICANT_REGISTERS" &&
    auth.hasPermission("ADMISSIONS_APPLICATION_REVIEW") &&
    !unknownFilters.value,
);
const snapshot = ref("");
const readStep = ref(0);
const pendingJob = ref("");
const jobsPath = computed(() => "/api/admissions/reports/" + reportCode.value + "/jobs");
let detached = false;
onBeforeUnmount(() => {
  detached = true;
  requestId++;
});
const definition = ref<AdmissionsReportDefinition>();
const reportTitle = computed(
  () =>
    definition.value?.title ||
    reportCode.value
      .toLowerCase()
      .replaceAll("_", " ")
      .replace(/^./, (c) => c.toUpperCase()),
);
onMounted(async () => {
  if (openingLink) {
    if (
      typeof linkedJob !== "string" ||
      !/^[a-f0-9]{8}(-[a-f0-9]{4}){3}-[a-f0-9]{12}$/i.test(linkedJob)
    ) {
      errorMessage.value = "Invalid report link.";
      return;
    }
    return readSnapshot(linkedJob);
  }
  try {
    const catalogue = await api.request<AdmissionsReportDefinition[]>(
      "/api/admissions/reports/catalogue",
    );
    definition.value = catalogue.find((item) => item.code === reportCode.value);
  } catch (error) {
    errorMessage.value = api.errorMessage(error);
  }
});
async function generateReport() {
  if (invalidPaidRange.value) {
    errorMessage.value = "The paid-to date must be on or after the paid-from date.";
    return;
  }
  if (canExport.value)
    return generate("reports", reportCode.value, Object.fromEntries(reportQueryParameters()));
  return readSnapshot(pendingJob.value || undefined);
}
async function readSnapshot(id?: string) {
  loading.value = true;
  errorMessage.value = "";
  try {
    const query = reportQueryParameters().toString();
    let job = await api.request<ReportJob>(
      id ? jobsPath.value + "/" + id : jobsPath.value + (query ? "?" + query : ""),
      id ? {} : { method: "POST", retry: 0 },
    );
    readStep.value = 1;
    if (!id) notifyTasksChanged();
    if ((id && job.id !== id) || (job.format && job.format !== "RUN"))
      throw Error("Invalid report");
    if (id) {
      unknownFilters.value = !job.filters;
      if (job.filters) {
        const unit = job.filters.academicUnit;
        if (unit)
          units.value = unit.path.map((id, i) => ({
            id,
            hasChildren: i < unit.path.length - 1 || unit.hasChildren,
          }));
        for (const key of Object.keys(filters.value) as (keyof typeof filters.value)[])
          filters.value[key] = job.filters[key] || ALL_FILTER_OPTION_VALUE;
      }
    }
    pendingJob.value = job.id;
    while (!detached && (job.state === "QUEUED" || job.state === "RUNNING")) {
      readStep.value = job.state === "RUNNING" ? 2 : 1;
      await new Promise((resolve) => setTimeout(resolve, 1200));
      if (detached) return;
      job = await api.request<ReportJob>(jobsPath.value + "/" + job.id);
    }
    if (detached) return;
    notifyTasksChanged();
    pendingJob.value = "";
    if (job.state !== "SUCCEEDED") throw Error("Report unavailable");
    readStep.value = 3;
    snapshot.value = job.id;
    await loadReport();
  } catch (error) {
    errorMessage.value = api.errorMessage(error, "Report unavailable.");
  } finally {
    loading.value = false;
  }
}
watch(search, (_, __, onCleanup) => {
  searchTimer = setTimeout(resetReport, 250);
  onCleanup(() => clearTimeout(searchTimer));
});
function resetReport() {
  page.value = 1;
  void loadReport();
}
async function loadReport() {
  if (!snapshot.value || detached) return;

  const ticket = ++requestId;
  loading.value = true;
  errorMessage.value = "";
  try {
    const query = new URLSearchParams();
    query.set("page", String(page.value - 1));
    query.set("size", String(size.value));
    if (search.value.trim()) query.set("search", search.value.trim());
    for (const [key, value] of Object.entries(columnParameters(columns.value)))
      query.set(key, value);
    const response = await api.request<AdmissionsOperationalReport & { totalElements: number }>(
      `${jobsPath.value}/${snapshot.value}/page?${query}`,
    );
    if (ticket !== requestId) return;
    report.value = response;
    readStep.value = 4;

    total.value = response.totalElements;
  } catch (error) {
    if (ticket !== requestId) return;
    snapshot.value = "";
    report.value = null;
    errorMessage.value = api.errorMessage(error);
  } finally {
    if (ticket !== requestId) return;
    loading.value = false;
  }
}

function reportQueryParameters() {
  const query = new URLSearchParams();
  for (const [key, value] of Object.entries(filters.value)) {
    if (value !== ALL_FILTER_OPTION_VALUE) query.set(key, value);
  }
  if (academicUnitId.value) query.set("academicUnitId", academicUnitId.value);
  return query;
}

function clearFilters() {
  filters.value = { ...initialFilters };
  units.value = [];
  report.value = null;
  snapshot.value = "";
  unknownFilters.value = false;
  pendingJob.value = "";
  readStep.value = 0;
}
</script>
<template>
  <UDashboardPanel
    ><template #header
      ><UDashboardNavbar :title="report?.definition.title || reportTitle"
        ><template #leading
          ><UButton
            to="/operations/admissions-reports"
            icon="i-lucide-arrow-left"
            label="Reports"
            variant="ghost" /></template></UDashboardNavbar
    ></template>
    <template #body>
      <EmhareReportPage
        :action="pendingJob && errorMessage ? 'Retry preview' : 'Generate'"
        :loading="loading || starting"
        :error="startError || errorMessage"
        @generate="generateReport"
      >
        <template v-if="!canExport && readStep && !errorMessage" #messages
          ><progress
            aria-label="Report progress"
            class="h-1 w-full accent-primary"
            max="4"
            :value="readStep"
        /></template>
        <template #secondary
          ><UButton
            v-if="canDownloadRegister"
            label="Generate detailed register"
            variant="outline"
            :disabled="loading || starting"
            @click="generate('reports', 'detailed', Object.fromEntries(reportQueryParameters()))"
        /></template>
        <template #filters>
          <section
            aria-label="Report filters"
            class="emhare-panel grid gap-3 p-4 sm:grid-cols-2"
            :class="
              unitScoped
                ? unitLevels > 1
                  ? 'lg:grid-cols-3 xl:grid-cols-5'
                  : 'lg:grid-cols-3 xl:grid-cols-4'
                : 'xl:grid-cols-6'
            "
          >
            <UFormField label="Intake">
              <EmhareRemoteSelect
                role="combobox"
                aria-label="Intake"
                v-model="filters.intakeId"
                resource="/api/admissions/reports/lookups/intakes"
                :items="[{ label: 'All intakes', value: ALL_FILTER_OPTION_VALUE }]"
                value-key="value"
                class="w-full"
              />
            </UFormField>
            <UFormField label="Application route">
              <EmhareRemoteSelect
                role="combobox"
                aria-label="Application route"
                v-model="filters.applicationTypeId"
                resource="/api/admissions/reports/lookups/applicationTypes"
                :items="[{ label: 'All routes', value: ALL_FILTER_OPTION_VALUE }]"
                value-key="value"
                class="w-full"
              />
            </UFormField>
            <template v-if="reportCode === 'PAYMENTS_RECEIVED'">
              <UFormField label="Paid from">
                <UInput
                  type="date"
                  aria-label="Paid from"
                  :model-value="dateFilter('paidFrom')"
                  :max="dateFilter('paidTo') || undefined"
                  class="w-full"
                  @update:model-value="setDateFilter('paidFrom', $event)"
                />
              </UFormField>
              <UFormField
                label="Paid to"
                :error="invalidPaidRange ? 'Must be on or after the paid-from date' : undefined"
              >
                <UInput
                  type="date"
                  aria-label="Paid to"
                  :model-value="dateFilter('paidTo')"
                  :min="dateFilter('paidFrom') || undefined"
                  class="w-full"
                  @update:model-value="setDateFilter('paidTo', $event)"
                />
              </UFormField>
            </template>
            <template v-if="unitScoped">
              <UFormField
                v-for="level in unitLevels"
                :key="units[level - 2]?.id ?? 'root'"
                :label="level === 1 ? 'Academic unit' : 'Subunit ' + (level - 1)"
              >
                <EmhareRemoteSelect
                  :aria-label="'Academic unit ' + level"
                  :model-value="units[level - 1]?.id ?? ALL_FILTER_OPTION_VALUE"
                  resource="/api/admissions/reports/lookups/academicUnits"
                  :params="{ parentId: units[level - 2]?.id }"
                  :items="[
                    {
                      label: level === 1 ? 'All academic units' : 'All subunits',
                      value: ALL_FILTER_OPTION_VALUE,
                    },
                  ]"
                  class="w-full min-w-0"
                  @selected="selectUnit(level - 1, $event)"
                />
              </UFormField>
            </template>
            <UFormField label="Programme">
              <EmhareRemoteSelect
                v-model="filters.programmeId"
                aria-label="Programme"
                :params="{ academicUnitId }"
                resource="/api/admissions/reports/lookups/programmes"
                :items="[{ label: 'All Programmes', value: ALL_FILTER_OPTION_VALUE }]"
                value-key="value"
                searchable
                class="w-full"
              />
            </UFormField>
            <UFormField label="Applicant category">
              <EmhareRemoteSelect
                role="combobox"
                aria-label="Applicant category"
                v-model="filters.categoryCode"
                resource="/api/admissions/reports/lookups/categories"
                :items="[{ label: 'All categories', value: ALL_FILTER_OPTION_VALUE }]"
                value-key="value"
                class="w-full"
              />
            </UFormField>
            <UFormField label="Gender">
              <EmhareRemoteSelect
                role="combobox"
                aria-label="Gender"
                v-model="filters.genderCode"
                resource="/api/admissions/reports/lookups/genders"
                :items="[{ label: 'All genders', value: ALL_FILTER_OPTION_VALUE }]"
                value-key="value"
                class="w-full"
              />
            </UFormField>
            <UFormField v-if="reportCode === 'APPLICANT_REGISTERS'" label="Application status">
              <EmhareRemoteSelect
                v-model="filters.applicationStatus"
                aria-label="Application status"
                resource="/api/admissions/reports/lookups/statuses"
                :format-label="statusLabel"
                :items="[{ label: 'All statuses', value: ALL_FILTER_OPTION_VALUE }]"
                class="w-full"
              />
            </UFormField>
            <UButton
              label="Clear filters"
              color="neutral"
              variant="ghost"
              icon="i-lucide-rotate-ccw"
              @click="clearFilters"
            /></section
        ></template>
        <EmhareRecentReports
          v-if="canExport && !snapshot"
          source="reports"
          :codes="canDownloadRegister ? [reportCode, 'detailed'] : [reportCode]"
        />
        <template v-if="report && snapshot">
          <div class="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
            <div
              v-for="metric in report.metrics"
              :key="metric.label"
              class="emhare-panel px-4 py-2.5"
            >
              <p class="text-xs text-muted">{{ metric.label }}</p>
              <p class="mt-1 text-2xl font-semibold tabular-nums text-highlighted">
                {{ metric.value }}
              </p>
            </div>
          </div>

          <UAlert
            v-for="note in report.notes"
            :key="note"
            color="info"
            variant="soft"
            :description="note"
          />

          <section
            v-if="report.chart.length"
            aria-labelledby="visual-summary-heading"
            class="emhare-panel p-4"
          >
            <h2 id="visual-summary-heading" class="font-semibold text-highlighted">
              Visual summary
            </h2>
            <div class="mt-4 space-y-3">
              <div
                v-for="point in report.chart"
                :key="`${point.series}-${point.label}`"
                class="grid grid-cols-[minmax(8rem,14rem)_1fr_auto] items-center gap-3 text-sm"
              >
                <span class="truncate text-muted" :title="point.label">{{ point.label }}</span>
                <div class="h-3 overflow-hidden rounded-full bg-elevated">
                  <div
                    class="h-full rounded-full bg-primary"
                    :style="{ width: `${Math.max(2, (point.value / maximumChartValue) * 100)}%` }"
                  />
                </div>
                <span class="font-semibold tabular-nums text-highlighted">{{ point.value }}</span>
              </div>
            </div>
          </section>

          <section aria-labelledby="report-results-heading" class="space-y-2">
            <div class="flex items-center justify-between gap-3">
              <h2 id="report-results-heading" class="font-semibold text-highlighted">
                Report results
              </h2>
              <UInput
                v-model="search"
                type="search"
                aria-label="Search report"
                placeholder="Search report"
              />
              <span class="text-xs text-muted">{{ total }} rows</span>
            </div>
            <div
              class="overflow-x-auto rounded-xl border border-muted bg-default"
              aria-label="Admissions report results table"
              tabindex="0"
            >
              <EmharePaginatedTable
                :data="report.rows"
                manual-pagination
                server-columns
                :page="page"
                :page-size="size"
                :total-records="total"
                @update:page="
                  page = $event;
                  loadReport();
                "
                @update:page-size="
                  size = $event;
                  resetReport();
                "
                @update:columns-query="
                  columns = $event;
                  resetReport();
                "
                :columns="
                  report.columns.map((column, index) => ({
                    accessorKey: String(index),
                    header: column.label,
                  }))
                "
                ><template #empty>
                  No records match the selected filters.
                </template></EmharePaginatedTable
              >
            </div>
          </section>

          <p class="text-right text-xs text-muted">
            Generated {{ new Date(report.generatedAt).toLocaleString() }}
          </p>
        </template>
      </EmhareReportPage>
    </template>
  </UDashboardPanel>
</template>
