<script setup lang="ts">
import { notifyTasksChanged } from "@emhare/portal-shell/utils/task-events";
import { onBeforeUnmount } from "vue";
import EmhareRegistrationFilters from "@emhare/portal-shell/components/domain/registry/EmhareRegistrationFilters.vue";
import EmhareRemoteSelect from "@emhare/portal-shell/components/forms/EmhareRemoteSelect.vue";

// Author: Tinashe K
import type { OfficialDocumentDownload } from "@emhare/portal-shell/types/documents";
import type {
  PageSummary,
  RegistrationOperationalReportPage,
  RegistrationReportOutputFormat,
  RegistrationReportRequestSummary,
  RegistrationReportType,
} from "@emhare/portal-shell/types/student-records";

defineOptions({ name: "RegistrationReportsPage" });
definePageMeta({ layout: "dashboard", requiredPermissions: ["STUDENT_RECORDS_REPORT_READ"] });

const api = useEmhareApi();
const { showError } = useEmhareConfirm();
const toast = useToast();
const loading = ref(false);
const exporting = ref(false);
const downloadingId = ref<string | null>(null);
const loadError = ref("");
const pageSize = 25;

const requestPage = ref(0);
const report = ref<RegistrationOperationalReportPage>(emptyReport());
const requests = ref<PageSummary<RegistrationReportRequestSummary>>(emptyPage());
const ALL_FILTER_OPTION_VALUE = "__ALL__";
const filters = reactive({
  reportType: "REGISTRATION_PROGRESS" as RegistrationReportType,
  academicPeriodId: ALL_FILTER_OPTION_VALUE,
  programmeId: ALL_FILTER_OPTION_VALUE,
  academicUnitId: ALL_FILTER_OPTION_VALUE,
  moduleId: ALL_FILTER_OPTION_VALUE,
  outputFormat: "PDF" as RegistrationReportOutputFormat,
});
const reportTypeItems = [
  { label: "Enrolment register", value: "ENROLMENT" },
  { label: "Class lists", value: "CLASS_LIST" },
  { label: "Registration progress", value: "REGISTRATION_PROGRESS" },
  { label: "Student lifecycle changes", value: "LIFECYCLE_CHANGES" },
  { label: "Late registrations", value: "LATE_REGISTRATIONS" },
  { label: "Registration amendments", value: "AMENDMENTS" },
  { label: "Capacity exceptions", value: "CAPACITY_EXCEPTIONS" },
  { label: "Override usage", value: "OVERRIDE_USAGE" },
];
const formatItems = [
  { label: "PDF", value: "PDF" },
  { label: "CSV", value: "CSV" },
  { label: "Excel workbook", value: "XLSX" },
];
onMounted(async () => {
  try {
    await Promise.all([loadReport(), loadRequests()]);
  } catch (error) {
    loadError.value = api.errorMessage(error, "Registration reports could not be loaded.");
  }
});

const appliedScope = ref("");
async function loadReport() {
  loading.value = true;
  loadError.value = "";
  try {
    const scope = query(0, pageSize).toString();
    report.value = await api.request<RegistrationOperationalReportPage>(
      `/api/student-records/registration-reports/register?${scope}`,
    );
    appliedScope.value = scope;
  } catch (error) {
    loadError.value = api.errorMessage(
      error,
      "The selected registration report could not be loaded.",
    );
  } finally {
    loading.value = false;
  }
}

const exportQuery = ref("");
async function applyExportQuery(query: string) {
  exportQuery.value = query ? "&" + query : "";
  await changeRequestPage(0);
}
const pendingRequests = new Set<string>();
let detached = false;
onBeforeUnmount(() => {
  detached = true;
});
async function loadRequests() {
  const result = await api.request<PageSummary<RegistrationReportRequestSummary>>(
    `/api/student-records/registration-reports/requests?page=${requestPage.value}&size=${pageSize}${exportQuery.value}`,
  );
  let completed = false;
  for (const request of result.content) {
    if (request.status === "REQUESTED" || request.status === "GENERATING")
      pendingRequests.add(request.id);
    else if (pendingRequests.delete(request.id)) completed = true;
  }
  if (completed) notifyTasksChanged();
  requests.value = result;
}

async function applyFilters() {
  await loadReport();
}

async function exportReport() {
  exporting.value = true;
  try {
    const submitted = await api.request<RegistrationReportRequestSummary>(
      "/api/student-records/registration-reports/requests",
      {
        method: "POST",
        body: {
          reportType: filters.reportType,
          outputFormat: filters.outputFormat,
          ...reportScopes(),
        },
      },
    );
    notifyTasksChanged();
    if (detached) return;
    pendingRequests.add(submitted.id);
    toast.add({
      title: "Report queued",
      description: "Documents and Reporting is generating the immutable export snapshot.",
      color: "success",
    });
    requestPage.value = 0;
    try {
      await loadRequests();
    } catch (error) {
      loadError.value = api.errorMessage(error, "Report queued. Open Tasks to check its progress.");
    }
  } catch (error) {
    if (!detached) await showError("Report could not be queued", api.errorMessage(error));
  } finally {
    exporting.value = false;
  }
}

async function download(request: RegistrationReportRequestSummary) {
  if (!request.generatedDocumentId || request.status !== "COMPLETED") return;
  downloadingId.value = request.id;
  try {
    const result = await api.request<OfficialDocumentDownload>(
      `/api/documents/${request.generatedDocumentId}/registration-report-download?disposition=attachment`,
    );
    const link = document.createElement("a");
    link.href = result.downloadUrl;
    link.download = result.documentNumber;
    link.rel = "noopener";
    link.click();
  } catch (error) {
    await showError("Report could not be downloaded", api.errorMessage(error));
  } finally {
    downloadingId.value = null;
  }
}

async function loadReportPage(page: number, size: number, parameters: Record<string, string>) {
  const params = new URLSearchParams(appliedScope.value);
  params.set("page", String(page));
  params.set("size", String(size));
  for (const [key, value] of Object.entries(parameters)) params.set(key, value);
  const result = await api.request<RegistrationOperationalReportPage>(
    `/api/student-records/registration-reports/register?${params}`,
  );
  return { items: result.rows, totalElements: result.totalElements };
}

async function changeRequestPage(next: number) {
  requestPage.value = next;
  await loadRequests();
}

async function refreshWorkspace() {
  await Promise.all([loadReport(), loadRequests()]);
}

function reportScopes() {
  const selectedId = (value: string) => (value === ALL_FILTER_OPTION_VALUE ? null : value || null);
  return {
    academicPeriodId: selectedId(filters.academicPeriodId),
    programmeId: selectedId(filters.programmeId),
    academicUnitId: selectedId(filters.academicUnitId),
    moduleId: filters.reportType === "CLASS_LIST" ? selectedId(filters.moduleId) : null,
  };
}

function query(selectedPage: number, selectedSize: number) {
  const values = new URLSearchParams({
    reportType: filters.reportType,
    page: String(selectedPage),
    size: String(selectedSize),
  });
  for (const [key, id] of Object.entries(reportScopes())) {
    if (id) values.set(key, id);
  }
  return values.toString();
}

function emptyReport(): RegistrationOperationalReportPage {
  return { columns: [], rows: [], totalElements: 0, page: 0, size: pageSize };
}

function emptyPage<T>(): PageSummary<T> {
  return {
    content: [],
    totalElements: 0,
    totalPages: 0,
    number: 0,
    size: 25,
    first: true,
    last: true,
  };
}

function statusTone(status: string) {
  if (status === "COMPLETED") return "success" as const;
  if (status === "FAILED") return "error" as const;
  return "info" as const;
}
</script>

<template>
  <UDashboardPanel class="min-w-0">
    <template #header>
      <UDashboardNavbar title="Registration reports">
        <template #leading><UDashboardSidebarCollapse /></template>
        <template #right>
          <UButton
            label="Refresh"
            icon="i-lucide-refresh-cw"
            color="neutral"
            variant="outline"
            :loading="loading"
            @click="refreshWorkspace"
          />
        </template>
      </UDashboardNavbar>
    </template>
    <template #body>
      <div class="min-w-0 space-y-3">
        <section class="emhare-panel min-w-0 p-4">
          <div class="grid gap-3 md:grid-cols-2 xl:grid-cols-5">
            <UFormField label="Report"
              ><USelect v-model="filters.reportType" class="w-full" :items="reportTypeItems"
            /></UFormField>
            <UFormField label="Academic period"
              ><EmhareRemoteSelect
                role="combobox"
                aria-label="Academic period"
                v-model="filters.academicPeriodId"
                class="w-full"
                resource="academicPeriods"
                :items="[{ label: 'All academic periods', value: ALL_FILTER_OPTION_VALUE }]"
            /></UFormField>
            <UFormField label="Programme"
              ><EmhareRemoteSelect
                role="combobox"
                aria-label="Programme"
                v-model="filters.programmeId"
                class="w-full"
                resource="programmes"
                :items="[{ label: 'All programmes', value: ALL_FILTER_OPTION_VALUE }]"
            /></UFormField>
            <UFormField label="Academic unit"
              ><EmhareRemoteSelect
                role="combobox"
                aria-label="Academic unit"
                v-model="filters.academicUnitId"
                class="w-full"
                resource="academicUnits"
                :items="[{ label: 'All academic units', value: ALL_FILTER_OPTION_VALUE }]"
            /></UFormField>
            <UFormField v-if="filters.reportType === 'CLASS_LIST'" label="Module"
              ><EmhareRemoteSelect
                role="combobox"
                aria-label="Module"
                v-model="filters.moduleId"
                class="w-full"
                resource="modules"
                :items="[{ label: 'All Modules', value: ALL_FILTER_OPTION_VALUE }]"
            /></UFormField>
          </div>
          <div
            class="mt-4 flex flex-wrap items-end justify-between gap-3 border-t border-default pt-4"
          >
            <p class="text-sm text-muted">
              {{ report.totalElements.toLocaleString() }} matching records
            </p>
            <div class="flex min-w-0 flex-wrap items-end gap-2">
              <UFormField label="Export format" class="w-full sm:w-44"
                ><USelect v-model="filters.outputFormat" class="w-full" :items="formatItems"
              /></UFormField>
              <UButton
                label="Apply filters"
                color="neutral"
                variant="outline"
                icon="i-lucide-list-filter"
                @click="applyFilters"
              />
              <UButton
                label="Generate export"
                color="primary"
                icon="i-lucide-file-down"
                :loading="exporting"
                @click="exportReport"
              />
            </div>
          </div>
        </section>

        <UAlert
          v-if="loadError"
          color="error"
          icon="i-lucide-triangle-alert"
          :description="loadError"
        />
        <section class="emhare-panel min-w-0 overflow-hidden">
          <div class="overflow-x-auto">
            <EmharePaginatedTable
              :data="report.rows"
              :columns="report.columns.map((column) => ({ accessorKey: column, header: column }))"
              :total-records="report.totalElements"
              :load-page="loadReportPage"
              :loading="loading"
              :key="report.columns.join()"
              ><template v-for="column in report.columns" #[`${column}-cell`]="{ row }">{{
                row.original[column] || "—"
              }}</template
              ><template #empty>
                No records match the selected scope.
              </template></EmharePaginatedTable
            >
          </div>
        </section>

        <section class="emhare-panel min-w-0 p-4">
          <div class="flex flex-wrap items-center justify-between gap-3">
            <div>
              <h2 class="text-base font-semibold text-highlighted">Generated exports</h2>
              <p class="text-sm text-muted">
                Immutable report snapshots generated by Documents and Reporting.
              </p>
            </div>
            <UButton
              label="Refresh status"
              icon="i-lucide-refresh-cw"
              color="neutral"
              variant="outline"
              size="sm"
              @click="loadRequests"
            />
          </div>
          <EmhareRegistrationFilters
            label="exports"
            :fields="{
              reportType: 'Report',
              outputFormat: 'Format',
              requestedAt: 'Requested',
              status: 'Status',
            }"
            @apply="applyExportQuery"
          />
          <div class="mt-4 divide-y divide-default rounded-lg border border-default">
            <div
              v-for="request in requests.content"
              :key="request.id"
              class="flex flex-wrap items-center justify-between gap-3 p-3"
            >
              <div>
                <p class="font-medium text-highlighted">
                  <EmhareCompactRecordLink
                    kind="registration-report-requests"
                    :record-id="request.id"
                  >
                    {{ request.reportType.replaceAll("_", " ") }} · {{ request.outputFormat }}
                  </EmhareCompactRecordLink>
                </p>
                <p class="text-xs text-muted">
                  Requested {{ new Date(request.requestedAt).toLocaleString()
                  }}<span v-if="request.failureReason"> · {{ request.failureReason }}</span>
                </p>
              </div>
              <div class="flex items-center gap-2">
                <EmhareStatusPill
                  :label="request.status"
                  :tone="statusTone(request.status)"
                /><UButton
                  v-if="request.status === 'COMPLETED'"
                  label="Download"
                  icon="i-lucide-download"
                  size="sm"
                  color="primary"
                  :loading="downloadingId === request.id"
                  @click="download(request)"
                />
              </div>
            </div>
            <p v-if="!requests.content.length" class="p-6 text-center text-sm text-muted">
              No report exports have been requested.
            </p>
          </div>
          <div class="mt-3 flex justify-end gap-2">
            <UButton
              label="Previous"
              size="sm"
              color="neutral"
              variant="outline"
              :disabled="requests.first"
              @click="changeRequestPage(requestPage - 1)"
            /><UButton
              label="Next"
              size="sm"
              color="neutral"
              variant="outline"
              :disabled="requests.last"
              @click="changeRequestPage(requestPage + 1)"
            />
          </div>
        </section>
      </div>
    </template>
  </UDashboardPanel>
</template>
