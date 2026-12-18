<script setup lang="ts">
import EmhareColumnHeader from "@emhare/portal-shell/components/tables/EmhareColumnHeader.vue";
import {
  columnParameters,
  columnSize,
  nextColumnFilters,
  nextColumnSort,
  type ColumnQuery,
} from "@emhare/portal-shell/utils/table-records";
import { mountedPublicPath } from "@emhare/portal-shell/utils/public-path";
import type {
  AdmissionsWorkItemPage,
  AdmissionsWorkItemRow,
} from "@emhare/portal-shell/types/admissions";

defineOptions({ name: "AdmissionsWorkItemsPage" });
definePageMeta({ layout: "dashboard" });
const route = useRoute();
const api = useEmhareApi();
const auth = useEmhareAuth();
const academicPeriodContext = useAcademicPeriodContext();
const rows = ref<AdmissionsWorkItemRow[]>([]);
const selectedForMove = ref<string[]>([]);
const selectedCases = computed(() =>
  rows.value.filter((item) => selectedForMove.value.includes(item.applicationId)),
);
const headers = [
  { key: "applicantName", label: "Applicant" },
  { key: "applicationNumber", label: "Application" },
  { key: "intakeCode", label: "Intake / type" },
  { key: "programmeName", label: "Programme" },
  { key: "points", label: "Points" },
  { key: "paymentState", label: "Payment" },
  { key: "stage", label: "Stage" },
  { key: "lastActivityAt", label: "Updated" },
];
const columnsQuery = ref<ColumnQuery>({ filters: [], sort: [] });
const widths = ref<Record<string, number | undefined>>({});
let requestSequence = 0;
function setColumnFilter(key: string, value: string) {
  columnsQuery.value = {
    ...columnsQuery.value,
    filters: nextColumnFilters(columnsQuery.value, key, value),
  };
}
function sortBy(key: string) {
  columnsQuery.value = { ...columnsQuery.value, sort: nextColumnSort(columnsQuery.value, key) };
}
const page = ref(0);
const size = ref(25);
const total = ref(0);
const totalPages = ref(0);
const loading = ref(false);
const errorMessage = ref("");
const search = ref("");
const stage = ref(typeof route.query.stage === "string" ? route.query.stage.toUpperCase() : "ALL");
const outcome = ref("");
const printOpen = ref(false);
const printIntakeId = ref("");
const printProgrammeId = ref("");
const printCount = ref<number | null>(null);
const printLoading = ref(false);

const stageOptions = [
  { label: "All stages", value: "ALL" },
  { label: "Verification", value: "VERIFICATION" },
  { label: "Eligibility", value: "ELIGIBILITY" },
  { label: "Academic review", value: "ACADEMIC_REVIEW" },
  { label: "Admission decision", value: "ADMISSION_DECISION" },
  { label: "Offer", value: "OFFER" },
  { label: "Response", value: "RESPONSE" },
];
const intakeOptions = computed(() =>
  Array.from(
    new Map(
      rows.value.map((row) => [row.intakeId, { label: row.intakeCode, value: row.intakeId }]),
    ).values(),
  ),
);
const programmeOptions = computed(() =>
  Array.from(
    new Map(
      rows.value
        .filter((row) => row.programmeId)
        .map((row) => [
          row.programmeId!,
          { label: `${row.programmeCode} · ${row.programmeName}`, value: row.programmeId! },
        ]),
    ).values(),
  ),
);

onMounted(async () => {
  await academicPeriodContext.ensureAcademicPeriods();
  await load();
});
watch([stage, outcome, size, columnsQuery], () => {
  page.value = 0;
  void load();
});
watch(academicPeriodContext.selectedAcademicPeriodId, () => {
  page.value = 0;
  void load();
});
let searchTimer: ReturnType<typeof setTimeout> | undefined;
watch(search, () => {
  clearTimeout(searchTimer);
  searchTimer = setTimeout(() => {
    page.value = 0;
    void load();
  }, 300);
});

async function load() {
  const requestId = ++requestSequence;
  loading.value = true;
  errorMessage.value = "";
  try {
    const query = new URLSearchParams({
      page: String(page.value),
      size: String(size.value),
      ...columnParameters(columnsQuery.value),
    });
    if (search.value.trim()) query.set("search", search.value.trim());
    if (stage.value !== "ALL") query.set("stage", stage.value);
    if (outcome.value) query.set("outcome", outcome.value);
    if (academicPeriodContext.selectedAcademicYearId.value) {
      query.set("academicYearId", academicPeriodContext.selectedAcademicYearId.value);
    }
    const response = await api.request<AdmissionsWorkItemPage>(
      `/api/admissions/work-items?${query}`,
    );
    if (requestId !== requestSequence) return;
    rows.value = response.content;
    selectedForMove.value = selectedForMove.value.filter((id) =>
      response.content.some((item) => item.applicationId === id),
    );
    total.value = response.totalElements;
    totalPages.value = response.totalPages;
  } catch (error) {
    if (requestId !== requestSequence) return;
    rows.value = [];
    selectedForMove.value = [];
    total.value = totalPages.value = 0;
    errorMessage.value = api.errorMessage(error, "Admissions work items could not be loaded.");
  } finally {
    if (requestId === requestSequence) loading.value = false;
  }
}

async function previewPrintCount() {
  if (!printIntakeId.value || !printProgrammeId.value) return;
  printLoading.value = true;
  try {
    const query = new URLSearchParams({
      intakeId: printIntakeId.value,
      programmeId: printProgrammeId.value,
    });
    const response = await api.request<{ count: number }>(
      `/api/documents/offer-letters/preview-count?${query}`,
    );
    printCount.value = response.count;
  } finally {
    printLoading.value = false;
  }
}

async function exportLetters(format: "MERGED_PDF" | "ZIP") {
  if (!printIntakeId.value || !printProgrammeId.value) return;
  const query = new URLSearchParams({
    intakeId: printIntakeId.value,
    programmeId: printProgrammeId.value,
    format,
  });
  window.open(
    mountedPublicPath(`/api/documents/offer-letters/export?${query}`),
    "_blank",
    "noopener",
  );
}
function format(value: string | null | undefined) {
  return value
    ? value
        .toLowerCase()
        .replaceAll("_", " ")
        .replace(/\b\w/g, (letter) => letter.toUpperCase())
    : "—";
}
function tone(value: string) {
  if (["ACCEPTED", "ADMITTED", "CONVERTED"].includes(value)) return "success" as const;
  if (["REJECTED", "DECLINED", "FAILED"].includes(value)) return "error" as const;
  if (value.includes("PENDING")) return "warning" as const;
  return "info" as const;
}
</script>

<template>
  <UDashboardPanel>
    <template #header>
      <EmhareRegisterToolbar title="Admissions">
        <template #summary>
          <span role="status" class="whitespace-nowrap text-sm text-muted">
            {{ total }} {{ total === 1 ? "case" : "cases" }}
          </span>
        </template>
        <UInput
          v-model="search"
          icon="i-lucide-search"
          aria-label="Search applicant cases"
          placeholder="Applicant, application number, email…"
          class="min-w-0 grow basis-full sm:min-w-48 sm:basis-auto"
        />
        <USelect
          v-model="stage"
          :items="stageOptions"
          aria-label="Stage"
          placeholder="All stages"
          class="min-w-0 flex-1 sm:min-w-32 sm:flex-none"
        />
        <UInput
          v-model="outcome"
          aria-label="Outcome filter"
          placeholder="Outcome filter"
          class="min-w-0 flex-1 sm:w-36 sm:min-w-32 sm:flex-none"
        />
        <template #actions>
          <UButton
            v-if="auth.hasPermission('DOCUMENTS_OFFER_LETTER_EXPORT_READ')"
            label="Print offer letters"
            icon="i-lucide-printer"
            color="primary"
            @click="printOpen = true"
          />
          <UButton
            icon="i-lucide-refresh-cw"
            aria-label="Refresh"
            color="neutral"
            variant="outline"
            :loading="loading"
            @click="load"
          />
        </template>
      </EmhareRegisterToolbar>
    </template>
    <template #body>
      <div class="space-y-3 px-3 py-2 sm:px-6">
        <UAlert
          v-if="errorMessage"
          color="error"
          variant="soft"
          title="Admissions unavailable"
          :description="errorMessage"
        />
        <EmhareIntakeMove
          v-if="auth.hasPermission('ADMISSIONS_INTAKE_MOVE')"
          :cases="selectedCases"
          @saved="load"
        />
        <div class="max-h-[65vh] overflow-auto rounded-lg border border-muted bg-default">
          <table class="min-w-full divide-y divide-muted text-sm">
            <thead
              class="sticky top-0 z-10 bg-elevated text-left text-xs uppercase tracking-wide text-muted"
            >
              <tr>
                <th
                  v-if="auth.hasPermission('ADMISSIONS_INTAKE_MOVE')"
                  scope="col"
                  class="px-3 py-2"
                >
                  Select
                </th>
                <th
                  v-for="column in headers"
                  :key="column.key"
                  class="px-3 py-2"
                  scope="col"
                  :style="columnSize(widths[column.key])"
                >
                  <EmhareColumnHeader
                    :label="column.label"
                    sortable
                    filterable
                    :direction="
                      columnsQuery.sort?.find((item) => item.key === column.key)?.direction
                    "
                    :filter="
                      String(
                        columnsQuery.filters?.find((item) => item.key === column.key)?.value ?? '',
                      )
                    "
                    :width="widths[column.key]"
                    @sort="sortBy(column.key)"
                    @filter="setColumnFilter(column.key, $event)"
                    @resize="widths[column.key] = $event"
                  />
                </th>
                <th class="px-3 py-2"><span class="sr-only">Open</span></th>
              </tr>
            </thead>
            <tbody class="divide-y divide-muted">
              <tr v-for="row in rows" :key="row.applicationId" class="hover:bg-elevated/40">
                <td v-if="auth.hasPermission('ADMISSIONS_INTAKE_MOVE')" class="px-3 py-2">
                  <input
                    v-model="selectedForMove"
                    type="checkbox"
                    :value="row.applicationId"
                    :aria-label="'Select ' + row.applicationNumber + ' for intake move'"
                  />
                </td>
                <td :style="columnSize(widths.applicantName)" class="px-3 py-2">
                  <p class="font-medium text-highlighted">{{ row.applicantName }}</p>
                  <p class="font-mono text-xs text-muted">{{ row.applicantNumber }}</p>
                </td>
                <td :style="columnSize(widths.applicationNumber)" class="px-3 py-2">
                  <p class="font-mono text-highlighted">
                    <EmhareCompactRecordLink kind="applications" :record-id="row.applicationId">
                      {{ row.applicationNumber }}
                    </EmhareCompactRecordLink>
                  </p>
                  <EmhareStatusPill :label="format(row.outcome)" :tone="tone(row.outcome)" />
                </td>
                <td :style="columnSize(widths.intakeCode)" class="px-3 py-2">
                  <p>{{ row.intakeCode }}</p>
                  <p class="text-xs text-muted">{{ row.applicationTypeName }}</p>
                </td>
                <td :style="columnSize(widths.programmeName)" class="px-3 py-2">
                  <p>{{ row.programmeCode ?? "—" }}</p>
                  <p class="text-xs text-muted">{{ row.programmeName }}</p>
                </td>
                <td :style="columnSize(widths.points)" class="px-3 py-2 tabular-nums">
                  {{ row.points ?? "—" }}
                </td>
                <td :style="columnSize(widths.paymentState)" class="px-3 py-2">
                  <EmhareStatusPill
                    :label="format(row.paymentState)"
                    :tone="tone(row.paymentState)"
                  />
                </td>
                <td :style="columnSize(widths.stage)" class="px-3 py-2">
                  <p class="font-medium">{{ format(row.stage) }}</p>
                  <p v-if="row.blockers.length" class="text-xs text-warning">
                    {{ row.blockers[0] }}
                  </p>
                </td>
                <td
                  :style="columnSize(widths.lastActivityAt)"
                  class="whitespace-nowrap px-3 py-2 text-muted"
                >
                  {{ new Date(row.lastActivityAt).toLocaleDateString() }}
                </td>
                <td class="px-3 py-2">
                  <UButton
                    label="Open"
                    icon="i-lucide-arrow-right"
                    trailing
                    color="neutral"
                    variant="outline"
                    :to="`/operations/admissions/${row.applicationId}`"
                  />
                </td>
              </tr>
              <tr v-if="!loading && !rows.length">
                <td
                  :colspan="auth.hasPermission('ADMISSIONS_INTAKE_MOVE') ? 10 : 9"
                  class="px-4 py-8 text-left text-muted lg:text-center"
                >
                  No applicant cases match these filters.
                </td>
              </tr>
            </tbody>
          </table>
          <div v-if="loading" class="p-6"><USkeleton class="h-40" /></div>
        </div>
        <div class="flex items-center justify-between">
          <span class="text-sm text-muted"
            >Page {{ totalPages ? page + 1 : 0 }} of {{ totalPages }}</span
          >
          <div class="flex gap-2">
            <UButton
              label="Previous"
              color="neutral"
              variant="outline"
              :disabled="page === 0"
              @click="
                page--;
                load();
              "
            /><UButton
              label="Next"
              color="neutral"
              variant="outline"
              :disabled="page + 1 >= totalPages"
              @click="
                page++;
                load();
              "
            />
          </div>
        </div>
      </div>
    </template>
  </UDashboardPanel>

  <UModal
    v-model:open="printOpen"
    title="Print offer letters"
    description="Only current portal-published letters are included."
  >
    <template #body>
      <div class="space-y-4">
        <UFormField label="Intake" required
          ><USelectMenu
            role="combobox"
            value-key="value"
            aria-label="Intake"
            v-model="printIntakeId"
            :items="intakeOptions"
            class="w-full"
            @update:model-value="printCount = null"
        /></UFormField>
        <UFormField label="Programme" required
          ><USelectMenu
            role="combobox"
            value-key="value"
            aria-label="Programme"
            v-model="printProgrammeId"
            :items="programmeOptions"
            class="w-full"
            @update:model-value="printCount = null"
        /></UFormField>
        <UAlert
          v-if="printCount !== null"
          color="info"
          variant="soft"
          :title="`${printCount} current published letter${printCount === 1 ? '' : 's'}`"
          description="Drafts, failed generations, superseded versions and withdrawn offers are excluded."
        />
        <div class="flex flex-wrap justify-end gap-2">
          <UButton
            label="Preview count"
            color="neutral"
            variant="outline"
            :disabled="!printIntakeId || !printProgrammeId"
            :loading="printLoading"
            @click="previewPrintCount"
          /><UButton
            label="Merged PDF"
            icon="i-lucide-files"
            :disabled="printCount === 0 || printCount === null"
            @click="exportLetters('MERGED_PDF')"
          /><UButton
            label="ZIP"
            icon="i-lucide-file-archive"
            color="neutral"
            :disabled="printCount === 0 || printCount === null"
            @click="exportLetters('ZIP')"
          />
        </div>
      </div>
    </template>
  </UModal>
</template>
