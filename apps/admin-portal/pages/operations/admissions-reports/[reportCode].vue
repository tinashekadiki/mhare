<script setup lang="ts">
import EmhareRemoteSelect from "@emhare/portal-shell/components/forms/EmhareRemoteSelect.vue";
import { watch } from "vue";
import { columnParameters, type ColumnQuery } from "@emhare/portal-shell/utils/table-records";
import type {
  AdmissionsOperationalReport,
  AdmissionsReportDefinition,
} from "@emhare/portal-shell/types/admissions";

defineOptions({ name: "AdmissionsOperationalReportPage" });
definePageMeta({ layout: "dashboard" });

const api = useEmhareApi();
const auth = useEmhareAuth();
const route = useRoute();
const toast = useToast();
const ALL_FILTER_OPTION_VALUE = "__ALL__";
const loading = ref(true);
const exportingFormat = ref<"xlsx" | "pdf" | null>(null);
const errorMessage = ref("");
const exportErrorMessage = ref("");
const report = ref<AdmissionsOperationalReport | null>(null);

const filters = ref({
  intakeId: ALL_FILTER_OPTION_VALUE,
  programmeId: ALL_FILTER_OPTION_VALUE,
  applicationTypeId: ALL_FILTER_OPTION_VALUE,
  categoryCode: ALL_FILTER_OPTION_VALUE,
  genderCode: ALL_FILTER_OPTION_VALUE,
});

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
onMounted(loadReport);
watch(search, (_, __, onCleanup) => {
  searchTimer = setTimeout(resetReport, 250);
  onCleanup(() => clearTimeout(searchTimer));
});
function resetReport() {
  page.value = 1;
  void loadReport();
}
async function loadReport() {
  const ticket = ++requestId;
  loading.value = true;
  errorMessage.value = "";
  try {
    const query = reportQueryParameters();
    query.set("page", String(page.value - 1));
    query.set("size", String(size.value));
    if (search.value.trim()) query.set("search", search.value.trim());
    for (const [key, value] of Object.entries(columnParameters(columns.value)))
      query.set(key, value);
    const response = await api.request<AdmissionsOperationalReport & { totalElements: number }>(
      `/api/admissions/reports/${reportCode.value}/page?${query}`,
    );
    if (ticket !== requestId) return;
    report.value = response;
    total.value = response.totalElements;
  } catch (error) {
    if (ticket !== requestId) return;
    errorMessage.value = api.errorMessage(
      error,
      "The requested admissions report could not be loaded.",
    );
  } finally {
    if (ticket !== requestId) return;
    loading.value = false;
  }
}

async function exportReport(format: "xlsx" | "pdf") {
  if (!report.value) return;
  exportingFormat.value = format;
  exportErrorMessage.value = "";
  try {
    const query = reportQueryParameters();
    query.set("format", format);
    const reportBlob = await api.request<Blob>(
      `/api/admissions/reports/${report.value.definition.code}/export?${query}`,
      { responseType: "blob" },
    );
    downloadBlob(reportBlob, exportFileName(report.value.definition.code, format));
    toast.add({
      title: "Report download started",
      description: `${format === "xlsx" ? "Excel workbook" : "PDF"} export is being downloaded.`,
      color: "success",
      icon: "i-lucide-download",
    });
  } catch (error) {
    exportErrorMessage.value = api.errorMessage(
      error,
      "The selected report could not be exported.",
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

function exportFileName(code: AdmissionsReportDefinition["code"], format: "xlsx" | "pdf") {
  const timestamp = new Date()
    .toISOString()
    .replace(/[-:]/g, "")
    .replace(/\.\d{3}Z$/, "Z");
  return `${code.toLowerCase().replaceAll("_", "-")}-${timestamp}.${format}`;
}

function reportQueryParameters() {
  const query = new URLSearchParams();
  for (const [key, value] of Object.entries(filters.value)) {
    if (value !== ALL_FILTER_OPTION_VALUE) query.set(key, value);
  }
  return query;
}

function clearFilters() {
  filters.value = {
    intakeId: ALL_FILTER_OPTION_VALUE,
    programmeId: ALL_FILTER_OPTION_VALUE,
    applicationTypeId: ALL_FILTER_OPTION_VALUE,
    categoryCode: ALL_FILTER_OPTION_VALUE,
    genderCode: ALL_FILTER_OPTION_VALUE,
  };
  resetReport();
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
            v-for="format in availableExportFormats"
            :key="format"
            :label="exportLabel(format)"
            :icon="exportIcon(format)"
            color="primary"
            :variant="format === 'PDF' ? 'solid' : 'soft'"
            :loading="exportingFormat === format.toLowerCase()"
            :disabled="Boolean(exportingFormat) || !report?.rows.length"
            @click="exportReport(format.toLowerCase() as 'xlsx' | 'pdf')"
          />
          <UButton
            label="Refresh"
            icon="i-lucide-refresh-cw"
            color="neutral"
            variant="outline"
            :loading="loading"
            @click="resetReport"
          />
        </template>
      </UDashboardNavbar>
      <UDashboardToolbar v-if="report">
        <template #left>
          <span class="text-sm text-muted">{{ report.definition.formats.join(" · ") }}</span>
        </template>
      </UDashboardToolbar>
    </template>

    <template #body>
      <div class="min-w-0 space-y-3">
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

          <section
            aria-label="Report filters"
            class="emhare-panel grid gap-3 p-4 sm:grid-cols-2 xl:grid-cols-6"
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
            <UFormField label="Programme">
              <EmhareRemoteSelect
                v-model="filters.programmeId"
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
            <div class="flex items-end gap-2">
              <UButton
                label="Apply filters"
                icon="i-lucide-filter"
                class="flex-1 justify-center"
                :loading="loading"
                @click="resetReport"
              />
              <UButton
                icon="i-lucide-rotate-ccw"
                aria-label="Clear report filters"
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
