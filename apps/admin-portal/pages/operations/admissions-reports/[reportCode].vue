<script setup lang="ts">
import { notifyTasksChanged } from "@emhare/portal-shell/utils/task-events";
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
const toast = useToast();
const ALL_FILTER_OPTION_VALUE = "__ALL__";
const loading = ref(true);
type ExportFormat = "xlsx" | "pdf" | "register";
const exportingFormat = ref<ExportFormat | null>(null);
const errorMessage = ref("");
const exportErrorMessage = ref("");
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
/** Reports that narrow by the 1st-choice academic unit (ADR-0036). */
const unitScoped = computed(
  () => reportCode.value === "APPLICANT_REGISTERS" || reportCode.value === "PAYMENTS_RECEIVED",
);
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
const canExport = computed(
  () =>
    auth.hasPermission("ADMISSIONS_APPLICATION_REVIEW") ||
    auth.hasPermission("ADMISSIONS_REPORT_EXPORT"),
);
const availableExportFormats = computed(
  () =>
    (canExport.value && reportCode.value !== "OFFER_LETTERS"
      ? (report.value?.definition.formats ?? [])
      : []
    ).filter((format) => format === "XLSX" || format === "PDF") as Array<"XLSX" | "PDF">,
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
let openingLink = linkedJob !== undefined;
const unknownFilters = ref(false);
const canDownloadRegister = computed(
  () =>
    reportCode.value === "APPLICANT_REGISTERS" &&
    auth.hasPermission("ADMISSIONS_APPLICATION_REVIEW") &&
    !unknownFilters.value,
);
const preparedExport = ref<{ id: string; format: ExportFormat }>();
const jobState = ref(""),
  jobDetail = ref(""),
  snapshot = ref("");
const jobsPath = computed(() => `/api/admissions/reports/${reportCode.value}/jobs`);
const storageKey = () =>
  `admissions-report:${auth.currentUserProfile?.value?.user?.id ?? "session"}:${reportCode.value}`;
let detached = false;
let appliedFilters = "";
let preparing = false;
let failedFormat: ExportFormat | undefined;
let interruptedPoll = false;
async function retryJob() {
  if (openingLink || interruptedPoll) {
    interruptedPoll = false;
    loading.value = true;
    jobState.value = "RUNNING";
    jobDetail.value = "Checking the existing task.";
    errorMessage.value = "";
    exportErrorMessage.value = "";
    return resumeReport();
  }
  const format = failedFormat;
  if (!format || !snapshot.value) await refreshReport();
  if (format && snapshot.value && !detached) await exportReport(format);
}
function keepTask(reportId: string, exportId?: string, format?: ExportFormat) {
  sessionStorage.setItem(
    storageKey(),
    JSON.stringify({ reportId, exportId, format, appliedFilters }),
  );
}
async function waitForTask(initial: ReportJob) {
  let task = initial;
  while (!detached) {
    interruptedPoll = false;
    jobState.value = task.state;
    jobDetail.value =
      task.detail ??
      (task.state === "SUCCEEDED"
        ? "Ready."
        : "You can leave this page and return while processing continues.");
    if (task.state === "SUCCEEDED" || task.state === "FAILED") notifyTasksChanged();
    if (task.state === "SUCCEEDED") return task;
    if (task.state === "FAILED") throw Error(jobDetail.value);
    await new Promise((resolve) => setTimeout(resolve, 1000));
    if (detached) return;
    try {
      task = await api.request<ReportJob>(jobsPath.value + "/" + encodeURIComponent(task.id));
    } catch (error) {
      interruptedPoll = true;
      throw error;
    }
  }
}
onBeforeUnmount(() => {
  detached = true;
  requestId++;
});
onMounted(resumeReport);
async function resumeReport() {
  const stored = sessionStorage.getItem(storageKey());
  if (!openingLink && !stored) return refreshReport();
  try {
    if (
      openingLink &&
      (typeof linkedJob !== "string" ||
        !/^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i.test(linkedJob))
    ) {
      throw Error("Invalid task reference");
    }
    const saved = openingLink ? { reportId: linkedJob } : JSON.parse(stored!);
    const query = new URLSearchParams(saved.appliedFilters);
    const filterKeys = Object.keys(filters.value) as (keyof typeof filters.value)[];
    for (const key of filterKeys) filters.value[key] = query.get(key) ?? ALL_FILTER_OPTION_VALUE;
    const task = await api.request<ReportJob>(
      jobsPath.value + "/" + encodeURIComponent(saved.reportId),
    );
    if (openingLink && (task.id !== saved.reportId || task.format))
      throw Error("Not the requested report.");
    const completed = await waitForTask(task);
    if (!completed || detached) return;
    unknownFilters.value = openingLink && !completed.filters;
    if (completed.filters) {
      const unit = completed.filters.academicUnit;
      if (unit)
        units.value = unit.path.map((id, index) => ({
          id,
          hasChildren: index < unit.path.length - 1 || unit.hasChildren,
        }));
      for (const key of filterKeys)
        filters.value[key] = completed.filters[key] || ALL_FILTER_OPTION_VALUE;
    }
    appliedFilters = reportQueryParameters().toString();
    snapshot.value = completed.id;
    await loadReport();
    if (openingLink || detached) return;
    if (
      saved.exportId &&
      canExport.value &&
      (saved.format === "pdf" ||
        saved.format === "xlsx" ||
        (saved.format === "register" && canDownloadRegister.value))
    )
      await exportReport(saved.format, saved.exportId);
    else sessionStorage.removeItem(storageKey());
  } catch (error) {
    if (!detached) reportFailure(error);
  }
}
function reportFailure(error: unknown) {
  if (!openingLink && !interruptedPoll) sessionStorage.removeItem(storageKey());
  jobDetail.value = interruptedPoll
    ? "Status temporarily unavailable. Retry to check the existing task."
    : jobState.value === "FAILED"
      ? jobDetail.value
      : api.errorMessage(
          error,
          "This report expired or could not be loaded. Refresh to run it again.",
        );
  jobState.value = "FAILED";
  errorMessage.value = jobDetail.value;
  loading.value = false;
}
async function refreshReport() {
  if (preparing) return;
  interruptedPoll = false;
  openingLink = false;
  unknownFilters.value = false;
  preparedExport.value = undefined;
  preparing = true;
  requestId++;
  jobState.value = "QUEUED";
  jobDetail.value = "Preparing a new snapshot.";
  exportErrorMessage.value = "";
  failedFormat = undefined;
  loading.value = true;
  errorMessage.value = "";
  snapshot.value = "";
  page.value = 1;
  try {
    appliedFilters = reportQueryParameters().toString();
    const task = await api.request<ReportJob>(
      jobsPath.value + (appliedFilters ? "?" + appliedFilters : ""),
      { method: "POST" },
    );
    notifyTasksChanged();
    keepTask(task.id);
    await waitForTask(task);
    if (detached) return;
    snapshot.value = task.id;
    sessionStorage.removeItem(storageKey());
    await loadReport();
  } catch (error) {
    if (!detached) reportFailure(error);
  } finally {
    preparing = false;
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
    total.value = response.totalElements;
  } catch (error) {
    if (ticket !== requestId) return;
    snapshot.value = "";
    report.value = null;
    reportFailure(error);
  } finally {
    if (ticket !== requestId) return;
    loading.value = false;
  }
}

async function exportReport(format: ExportFormat, resumeId?: string) {
  if (!report.value || !canExport.value || (format === "register" && !canDownloadRegister.value))
    return;
  openingLink = false;
  preparedExport.value = undefined;
  exportingFormat.value = format;
  failedFormat = undefined;
  jobState.value = "QUEUED";
  jobDetail.value = "Preparing the export.";
  exportErrorMessage.value = "";
  try {
    if (reportQueryParameters().toString() !== appliedFilters) await refreshReport();
    if (!snapshot.value || detached) return;
    const task = resumeId
      ? await api.request<ReportJob>(jobsPath.value + "/" + encodeURIComponent(resumeId))
      : await api.request<ReportJob>(
          format === "register"
            ? "/api/admissions/reports/detailed-export/jobs?format=pdf" +
                (appliedFilters ? "&" + appliedFilters : "")
            : `${jobsPath.value}/${snapshot.value}/exports?format=${format}`,
          { method: "POST" },
        );
    if (!resumeId) notifyTasksChanged();
    keepTask(snapshot.value, task.id, format);
    await waitForTask(task);
    if (detached) return;
    preparedExport.value = { id: task.id, format };
    if (!resumeId) await downloadPrepared();
  } catch (error) {
    if (detached) return;
    if (!interruptedPoll) sessionStorage.removeItem(storageKey());
    failedFormat = format;
    exportErrorMessage.value = interruptedPoll
      ? "Status temporarily unavailable. Retry to check the existing task."
      : jobState.value === "FAILED"
        ? jobDetail.value
        : api.errorMessage(error, "The selected report could not be exported.");
    jobDetail.value = exportErrorMessage.value;
    jobState.value = "FAILED";
  } finally {
    exportingFormat.value = null;
  }
}

async function downloadPrepared() {
  if (!preparedExport.value || !canExport.value) return;
  const { id, format } = preparedExport.value;
  exportingFormat.value = format;
  exportErrorMessage.value = "";
  try {
    const reportBlob = await api.request<Blob>(`${jobsPath.value}/${id}/file`, {
      responseType: "blob",
    });
    if (detached) return;
    preparedExport.value = undefined;
    sessionStorage.removeItem(storageKey());
    downloadBlob(reportBlob, exportFileName(reportCode.value, format));
    toast.add({
      title: "Report download started",
      description: `${format === "xlsx" ? "Excel workbook" : "PDF"} export is being downloaded.`,
      color: "success",
      icon: "i-lucide-download",
    });
  } catch (error) {
    exportErrorMessage.value = api.errorMessage(
      error,
      "Download unavailable. Retry the prepared file from Tasks.",
    );
  } finally {
    exportingFormat.value = null;
  }
}

function downloadBlob(reportBlob: Blob, fileName: string) {
  const downloadUrl = URL.createObjectURL(reportBlob);
  const link = document.createElement("a");
  link.href = downloadUrl;
  link.download = fileName;
  document.body.appendChild(link);
  link.click();
  link.remove();
  URL.revokeObjectURL(downloadUrl);
}

function exportFileName(code: AdmissionsReportDefinition["code"], format: ExportFormat) {
  const timestamp = new Date()
    .toISOString()
    .replace(/[-:]/g, "")
    .replace(/\.\d{3}Z$/, "Z");
  if (format === "register") return `admissions-application-register-${timestamp}.pdf`;
  return `${code.toLowerCase().replaceAll("_", "-")}-${timestamp}.${format}`;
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
  void refreshReport();
}

function exportLabel(format: "XLSX" | "PDF") {
  return format === "XLSX" ? "Export Excel workbook" : "Export PDF";
}

function exportIcon(format: "XLSX" | "PDF") {
  return format === "XLSX" ? "i-lucide-file-spreadsheet" : "i-lucide-file-down";
}
</script>

<template>
  <UDashboardPanel>
    <template #header>
      <UDashboardNavbar :title="report?.definition.title ?? 'Admissions report'">
        <template #leading>
          <UButton
            to="/operations/admissions-reports"
            icon="i-lucide-arrow-left"
            label="Reports"
            color="neutral"
            variant="ghost"
          />
        </template>
        <template #right>
          <UButton
            v-if="preparedExport && canExport"
            :label="'Download prepared ' + preparedExport.format.toUpperCase()"
            icon="i-lucide-download"
            :disabled="Boolean(exportingFormat)"
            @click="downloadPrepared"
          />
          <UButton
            v-for="format in availableExportFormats"
            :key="format"
            :label="exportLabel(format)"
            :icon="exportIcon(format)"
            color="primary"
            :variant="format === 'PDF' ? 'solid' : 'soft'"
            :loading="exportingFormat === format.toLowerCase()"
            :disabled="loading || Boolean(exportingFormat) || !snapshot || !report?.rows.length"
            @click="exportReport(format.toLowerCase() as 'xlsx' | 'pdf')"
          />
          <UButton
            label="Refresh"
            icon="i-lucide-refresh-cw"
            color="neutral"
            variant="outline"
            :loading="loading"
            @click="refreshReport"
            :disabled="Boolean(exportingFormat)"
          />
        </template>
      </UDashboardNavbar>
      <UDashboardToolbar v-if="report">
        <template #left>
          <span class="text-sm text-muted">{{ report.definition.formats.join(" · ") }}</span>
          <span v-if="availableExportFormats.length" class="text-xs text-muted"
            >Exports include the full report for the applied filters. Up to 5,000 rows for PDF or
            50,000 for Excel, with a 16 MiB file limit. Results expire after 30 minutes.</span
          >
        </template>
        <template #right>
          <UButton
            v-if="canDownloadRegister"
            label="Detailed register PDF"
            icon="i-lucide-file-down"
            variant="outline"
            :loading="exportingFormat === 'register'"
            :disabled="loading || Boolean(exportingFormat) || !snapshot"
            @click="exportReport('register')"
          />
        </template>
      </UDashboardToolbar>
    </template>

    <template #body>
      <div class="min-w-0 space-y-3">
        <EmhareJobProgress
          :state="jobState"
          :title="
            exportingFormat
              ? 'Preparing ' + exportingFormat.toUpperCase() + ' export'
              : 'Preparing admissions report'
          "
          :detail="jobDetail"
          @retry="retryJob"
          @dismiss="jobState = ''"
        />
        <div v-if="loading && !report" class="space-y-3">
          <USkeleton class="h-24" />
          <USkeleton class="h-72" />
        </div>

        <UAlert
          v-if="errorMessage"
          color="error"
          variant="soft"
          title="Report unavailable"
          :description="errorMessage"
        />
        <UAlert
          v-if="exportErrorMessage"
          color="error"
          variant="soft"
          title="Export unavailable"
          :description="exportErrorMessage"
        />

        <template v-if="report">
          <section
            aria-labelledby="report-description-heading"
            class="emhare-page-banner space-y-1 px-4 py-3"
          >
            <h2 id="report-description-heading" class="text-base font-semibold">
              {{ report.definition.family }}
            </h2>
            <p class="max-w-4xl text-sm text-white/90">{{ report.definition.description }}</p>
          </section>

          <UAlert
            v-if="unknownFilters"
            title="Filters unavailable"
            description="This saved snapshot predates filter history. Refresh to prepare a new report using all records you can access."
            color="warning"
          />
          <section
            v-else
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
            <div class="flex items-end gap-2">
              <UButton
                label="Apply filters"
                icon="i-lucide-filter"
                class="flex-1 justify-center"
                :loading="loading"
                @click="refreshReport"
                :disabled="Boolean(exportingFormat) || invalidPaidRange"
              />
              <UButton
                icon="i-lucide-rotate-ccw"
                aria-label="Clear report filters"
                :disabled="loading || Boolean(exportingFormat)"
                color="neutral"
                variant="outline"
                @click="clearFilters"
              />
            </div>
          </section>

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
      </div>
    </template>
  </UDashboardPanel>
</template>
