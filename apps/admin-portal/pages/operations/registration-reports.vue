<script setup lang="ts">
// Author: Tinashe K
import EmhareReportPage from "@emhare/portal-shell/components/reports/EmhareReportPage.vue";
import { useReportRuns } from "@emhare/portal-shell/composables/useReportRuns";
import { reportPreview } from "@emhare/portal-shell/utils/report-downloads";
import EmhareRegistrationFilters from "@emhare/portal-shell/components/domain/registry/EmhareRegistrationFilters.vue";
import EmhareRemoteSelect from "@emhare/portal-shell/components/forms/EmhareRemoteSelect.vue";

// Author: Tinashe K
import type {
  PageSummary,
  RegistrationReportRequestSummary,
  RegistrationReportType,
} from "@emhare/portal-shell/types/student-records";

defineOptions({ name: "RegistrationReportsPage" });
definePageMeta({
  key: (route) => route.fullPath,
  layout: "dashboard",
  requiredPermissions: ["STUDENT_RECORDS_REPORT_READ"],
});

const api = useEmhareApi();
const { generate, starting, startError } = useReportRuns();
const loading = ref(false),
  loadError = ref("");
const pageSize = 25;
const requestPage = ref(0);

const requests = ref<PageSummary<RegistrationReportRequestSummary>>(emptyPage());
const ALL_FILTER_OPTION_VALUE = "__ALL__";
const filters = reactive({
  reportType: "REGISTRATION_PROGRESS" as RegistrationReportType,
  academicPeriodId: ALL_FILTER_OPTION_VALUE,
  programmeId: ALL_FILTER_OPTION_VALUE,
  academicUnitId: ALL_FILTER_OPTION_VALUE,
  moduleId: ALL_FILTER_OPTION_VALUE,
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
const exportQuery = ref("");
async function applyExportQuery(query: string) {
  exportQuery.value = query ? "&" + query : "";
  await changeRequestPage(0);
}
async function loadRequests() {
  loading.value = true;
  loadError.value = "";
  try {
    const result = await api.request<PageSummary<RegistrationReportRequestSummary>>(
      `/api/student-records/registration-reports/requests?page=${requestPage.value}&size=${pageSize}${exportQuery.value}`,
    );
    requests.value = result;
  } catch (error) {
    loadError.value = api.errorMessage(error, "Report history unavailable.");
  } finally {
    loading.value = false;
  }
}
const route = useRoute();
onMounted(() => {
  if (typeof route.query.job === "string")
    return navigateTo(reportPreview("registration", route.query.job), { replace: true });
  return loadRequests();
});
async function changeRequestPage(next: number) {
  requestPage.value = next;
  await loadRequests();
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
        <template #right>
          <UButton
            label="Refresh"
            icon="i-lucide-refresh-cw"
            color="neutral"
            variant="outline"
            :loading="loading"
            @click="loadRequests"
          />
        </template>
      </UDashboardNavbar>
    </template>
    <template #body>
      <EmhareReportPage
        action="Generate"
        :loading="starting"
        :error="startError || loadError"
        @generate="generate('registration', filters.reportType, reportScopes())"
      >
        <template #filters>
          <section class="emhare-panel min-w-0 p-4">
            <div
              class="grid items-end gap-3 md:grid-cols-2"
              :class="filters.reportType === 'CLASS_LIST' ? 'xl:grid-cols-5' : 'xl:grid-cols-4'"
            >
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
            </div></section
        ></template>
        <template #history>
          <section class="emhare-panel min-w-0 p-4">
            <div class="flex flex-wrap items-center justify-between gap-3">
              <div>
                <h2 class="text-base font-semibold text-highlighted">Recent reports</h2>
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
              label="reports"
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
                      {{ request.reportType.replaceAll("_", " ") }}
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
                    :label="
                      request.status === 'COMPLETED'
                        ? 'Preview'
                        : request.status === 'FAILED'
                          ? 'Review failure'
                          : 'View progress'
                    "
                    icon="i-lucide-eye"
                    size="sm"
                    color="primary"
                    :to="reportPreview('registration', request.id)"
                  />
                </div>
              </div>
              <p v-if="!requests.content.length" class="p-6 text-center text-sm text-muted">
                No recent reports.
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
        </template>
      </EmhareReportPage>
    </template>
  </UDashboardPanel>
</template>
