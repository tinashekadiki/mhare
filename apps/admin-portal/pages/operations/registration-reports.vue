<script setup lang="ts">
// Author: Tinashe K
import type { AcademicSetupOverview } from "@emhare/portal-shell/types/academic";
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
const page = ref(0);
const requestPage = ref(0);
const report = ref<RegistrationOperationalReportPage>(emptyReport());
const requests = ref<PageSummary<RegistrationReportRequestSummary>>(emptyPage());
const academic = ref<AcademicSetupOverview | null>(null);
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
const periodItems = computed(() =>
  selectable(academic.value?.academicPeriods, "All academic periods"),
);
const programmeItems = computed(() => selectable(academic.value?.programmes, "All programmes"));
const unitItems = computed(() => selectable(academic.value?.academicUnits, "All academic units"));
const moduleItems = computed(() => selectable(academic.value?.modules, "All Modules"));
const totalPages = computed(() => Math.max(1, Math.ceil(report.value.totalElements / pageSize)));

onMounted(async () => {
  try {
    academic.value = await api.request<AcademicSetupOverview>("/api/academic/overview");
    await Promise.all([loadReport(), loadRequests()]);
  } catch (error) {
    loadError.value = api.errorMessage(error, "Registration reports could not be loaded.");
  }
});

async function loadReport() {
  loading.value = true;
  loadError.value = "";
  try {
    report.value = await api.request<RegistrationOperationalReportPage>(
      `/api/student-records/registration-reports/register?${query(page.value, pageSize)}`,
    );
  } catch (error) {
    loadError.value = api.errorMessage(
      error,
      "The selected registration report could not be loaded.",
    );
  } finally {
    loading.value = false;
  }
}

async function loadRequests() {
  requests.value = await api.request<PageSummary<RegistrationReportRequestSummary>>(
    `/api/student-records/registration-reports/requests?page=${requestPage.value}&size=${pageSize}`,
  );
}

async function applyFilters() {
  page.value = 0;
  await loadReport();
}

async function exportReport() {
  exporting.value = true;
  try {
    await api.request("/api/student-records/registration-reports/requests", {
      method: "POST",
      body: {
        reportType: filters.reportType,
        outputFormat: filters.outputFormat,
        ...reportScopes(),
      },
    });
    toast.add({
      title: "Report queued",
      description: "Documents and Reporting is generating the immutable export snapshot.",
      color: "success",
    });
    requestPage.value = 0;
    await loadRequests();
  } catch (error) {
    await showError("Report could not be queued", api.errorMessage(error));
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

async function changePage(next: number) {
  page.value = next;
  await loadReport();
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

function selectable(
  items: { id: string; code: string; name: string }[] | undefined,
  allLabel: string,
) {
  return [
    { label: allLabel, value: ALL_FILTER_OPTION_VALUE },
    ...(items ?? []).map((item) => ({ label: `${item.code} · ${item.name}`, value: item.id })),
  ];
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
              ><USelectMenu
                role="combobox"
                value-key="value"
                aria-label="Academic period"
                v-model="filters.academicPeriodId"
                class="w-full"
                :items="periodItems"
            /></UFormField>
            <UFormField label="Programme"
              ><USelectMenu
                role="combobox"
                value-key="value"
                aria-label="Programme"
                v-model="filters.programmeId"
                class="w-full"
                :items="programmeItems"
            /></UFormField>
            <UFormField label="Academic unit"
              ><USelectMenu
                role="combobox"
                value-key="value"
                aria-label="Academic unit"
                v-model="filters.academicUnitId"
                class="w-full"
                :items="unitItems"
            /></UFormField>
            <UFormField v-if="filters.reportType === 'CLASS_LIST'" label="Module"
              ><USelectMenu
                role="combobox"
                value-key="value"
                aria-label="Module"
                v-model="filters.moduleId"
                class="w-full"
                :items="moduleItems"
            /></UFormField>
          </div>
          <div
            class="mt-4 flex flex-wrap items-end justify-between gap-3 border-t border-default pt-4"
          >
            <p class="text-sm text-muted">
              {{ report.totalElements.toLocaleString() }} matching records · page {{ page + 1 }} of
              {{ totalPages }}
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
            <table class="w-full min-w-max border-collapse text-left text-sm">
              <thead class="bg-emhare-canvas text-emhare-ink">
                <tr>
                  <th
                    v-for="column in report.columns"
                    :key="column"
                    class="whitespace-nowrap px-4 py-3 font-semibold"
                  >
                    {{ column }}
                  </th>
                </tr>
              </thead>
              <tbody>
                <tr
                  v-for="(row, rowIndex) in report.rows"
                  :key="rowIndex"
                  class="border-t border-default odd:bg-muted/20"
                >
                  <td
                    v-for="column in report.columns"
                    :key="column"
                    class="max-w-80 whitespace-nowrap px-4 py-3 text-highlighted"
                  >
                    {{ row[column] || "—" }}
                  </td>
                </tr>
                <tr v-if="!loading && !report.rows.length">
                  <td
                    :colspan="Math.max(1, report.columns.length)"
                    class="px-4 py-12 text-center text-muted"
                  >
                    No records match the selected scope.
                  </td>
                </tr>
              </tbody>
            </table>
          </div>
          <div class="flex justify-end gap-2 border-t border-default p-3">
            <UButton
              label="Previous"
              color="neutral"
              variant="outline"
              size="sm"
              :disabled="page === 0"
              @click="changePage(page - 1)"
            />
            <UButton
              label="Next"
              color="neutral"
              variant="outline"
              size="sm"
              :disabled="page + 1 >= totalPages"
              @click="changePage(page + 1)"
            />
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
