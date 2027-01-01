<script setup lang="ts">
// Author: Tinashe K
import EmhareReportPage from "@emhare/portal-shell/components/reports/EmhareReportPage.vue";
import { type ReportFormat, type ReportPhase } from "@emhare/portal-shell/utils/report-downloads";
import EmhareInfoTip from "@emhare/portal-shell/components/actions/EmhareInfoTip.vue";
import EmhareRowAction from "@emhare/portal-shell/components/actions/EmhareRowAction.vue";
import EmhareRemoteSelect from "@emhare/portal-shell/components/forms/EmhareRemoteSelect.vue";
import { columnParameters, type ColumnQuery } from "@emhare/portal-shell/utils/table-records";
import { notifyTasksChanged } from "@emhare/portal-shell/utils/task-events";
import type {
  AdmissionsOutcomeRow,
  AdmissionsWorkItemRow,
} from "@emhare/portal-shell/types/admissions";

defineOptions({ name: "EmhareAdmissionsWorkItems" });
const { selection = false, outcomes = false } = defineProps<{
  selection?: boolean;
  outcomes?: boolean;
}>();
const specialisedList = selection || outcomes;
const title = outcomes ? "Outcomes report" : selection ? "Faculty selection" : "Admissions";
const listLabel = outcomes ? "Outcomes report" : "Selection list";
const route = useRoute();
const api = useEmhareApi();
const auth = useEmhareAuth();
const intakeId = ref("ALL");
function intakeLabel(intake: { name?: string; code: string }) {
  return intake.name?.trim() || intake.code;
}
type RegisterRow = AdmissionsWorkItemRow | AdmissionsOutcomeRow;
const rows = ref<RegisterRow[]>([]);
const expandedChoices = ref(new Set<string>());
function visibleProgrammes(row: AdmissionsWorkItemRow) {
  const choices = row.selectionChoices?.length ? row.selectionChoices : [row];
  return !selection || expandedChoices.value.has(row.applicationId) ? choices : choices.slice(0, 1);
}
function toggleChoices(applicationId: string) {
  if (expandedChoices.value.has(applicationId)) expandedChoices.value.delete(applicationId);
  else expandedChoices.value.add(applicationId);
}
const selectedForMove = ref<string[]>([]);
const selectedCases = computed(() =>
  rows.value.filter((item) => selectedForMove.value.includes(item.applicationId)),
);
const columnsQuery = ref<ColumnQuery>({ filters: [], sort: [] });
let requestSequence = 0;
const page = ref(0);
const size = ref(25);
const total = ref(0);

const loading = ref(false);
const errorMessage = ref("");
const search = ref("");
const stage = ref(
  !specialisedList && typeof route.query.stage === "string"
    ? route.query.stage.toUpperCase()
    : "ALL",
);
if (stage.value === "ELIGIBILITY") stage.value = "VERIFICATION";
const outcome = ref("");
const workItems = "/api/admissions/work-items";
const listResource = outcomes ? workItems + "/outcomes" : workItems;
const selectionResource = outcomes ? listResource : workItems + "/selection";
const canDownload = computed(
  () =>
    !outcomes ||
    auth.hasPermission("ADMISSIONS_APPLICATION_REVIEW") ||
    auth.hasPermission("ADMISSIONS_REPORT_EXPORT"),
);
const programmeId = ref("");
type UnitOption = { id: string; hasChildren: boolean };
const units = ref<UnitOption[]>([]);
const unitLevels = computed(
  () => units.value.length + (units.value.at(-1)?.hasChildren === false ? 0 : 1),
);
const academicUnitId = computed(() => units.value.at(-1)?.id);
const downloading = ref(false);
const downloadFormat = ref<ReportFormat>("pdf");
const previewPhase = ref<ReportPhase>("starting");
const previewFilters = ref("");
const outcomeOptions = [
  { label: "All outcomes", value: "ALL" },
  { label: "Accepted", value: "ACCEPTED" },
  { label: "Rejected", value: "REJECTED" },
];
function selectUnit(index: number, unit?: UnitOption) {
  units.value = units.value.slice(0, index);
  if (unit) units.value.push(unit);
  programmeId.value = "";
}
type ChoiceOption = { value: number; label: string; applications: number };
/** Preference ranks present in the current selection list; they filter the list and the downloads. */
const choiceOptions = ref<ChoiceOption[]>([]);
const choiceRanks = ref<number[]>([]);
const choiceItems = computed(() =>
  choiceOptions.value.map((option) => ({
    value: option.value,
    label: `${option.label} (${option.applications})`,
  })),
);
let choiceSequence = 0;
async function loadChoices() {
  if (!selection) return;
  const requestId = ++choiceSequence;
  const query = new URLSearchParams();
  if (academicUnitId.value) query.set("academicUnitId", academicUnitId.value);
  if (programmeId.value) query.set("programmeId", programmeId.value);
  if (intakeId.value !== "ALL") query.set("intakeId", intakeId.value);
  try {
    const options = await api.request<ChoiceOption[]>(`${selectionResource}/choices?${query}`);
    if (requestId !== choiceSequence) return;
    choiceOptions.value = Array.isArray(options) ? options : [];
  } catch {
    if (requestId !== choiceSequence) return;
    choiceOptions.value = [];
  }
  const available = new Set(choiceOptions.value.map((option) => option.value));
  const kept = choiceRanks.value.filter((rank) => available.has(rank));
  if (kept.length !== choiceRanks.value.length) choiceRanks.value = kept;
}
/** The server names the file after its programme, department and faculty. */
function attachmentName(disposition: string | null | undefined) {
  if (!disposition) return "";
  const encoded = /filename\*=UTF-8''([^;]+)/i.exec(disposition)?.[1];
  if (encoded) {
    try {
      return decodeURIComponent(encoded);
    } catch {
      return "";
    }
  }
  return /filename="?([^";]+)"?/i.exec(disposition)?.[1] ?? "";
}
function filters() {
  const query = new URLSearchParams(columnParameters(columnsQuery.value));
  if (search.value.trim()) query.set("search", search.value.trim());
  if (stage.value !== "ALL") query.set("stage", stage.value);
  if (outcome.value) query.set("outcome", outcome.value);
  if (intakeId.value !== "ALL") query.set("intakeId", intakeId.value);
  if (selection) query.set("selection", "true");
  if (academicUnitId.value) query.set("academicUnitId", academicUnitId.value);
  if (programmeId.value) query.set("programmeId", programmeId.value);
  if (selection && choiceRanks.value.length) query.set("choiceRanks", choiceRanks.value.join(","));
  return query;
}
async function downloadSelection() {
  if (downloading.value) return;
  downloading.value = true;
  previewPhase.value = "running";
  try {
    let fileName = "";
    const format = downloadFormat.value;
    const file = await api.request<Blob>(selectionResource + "/" + format + "?" + filters(), {
      method: "POST",
      responseType: "blob",
      retry: 0,
      onResponse({ response }) {
        fileName = attachmentName(response.headers?.get?.("content-disposition"));
      },
    });
    previewPhase.value = "complete";
    const link = document.createElement("a");
    link.href = URL.createObjectURL(file);
    link.download = fileName || (outcomes ? "outcomes-report." : "faculty-selection.") + format;
    link.click();
    setTimeout(() => URL.revokeObjectURL(link.href), 1000);
  } catch (error) {
    previewPhase.value = "failed";
    toast.add({
      title: listLabel + " unavailable",
      description: api.errorMessage(error, "Check the filters and retry."),
      color: "error",
    });
  } finally {
    downloading.value = false;
  }
}
const printOpen = ref(false);
const printIntakeId = ref("");
const printProgrammeId = ref("");
const printCount = ref<number | null>(null);
const printLoading = ref(false);
const queuingLetters = ref(false);
const toast = useToast();

const stageOptions = [
  { label: "All stages", value: "ALL" },
  { label: "Verification", value: "VERIFICATION" },
  { label: "Academic review", value: "ACADEMIC_REVIEW" },
  { label: "Admission decision", value: "ADMISSION_DECISION" },
  { label: "Offer", value: "OFFER" },
  { label: "Response", value: "RESPONSE" },
];
onMounted(load);
onMounted(loadChoices);
watch([academicUnitId, programmeId, intakeId], loadChoices);
watch(
  [academicUnitId, programmeId, choiceRanks, stage, outcome, intakeId, size, columnsQuery],
  () => {
    page.value = 0;
  },
  { flush: "sync" },
);
watch(
  [academicUnitId, programmeId, choiceRanks, stage, outcome, intakeId, size, columnsQuery, page],
  load,
);
let searchTimer: ReturnType<typeof setTimeout> | undefined;
onBeforeUnmount(() => clearTimeout(searchTimer));
watch(search, () => {
  clearTimeout(searchTimer);
  searchTimer = setTimeout(() => {
    if (page.value) page.value = 0;
    else void load();
  }, 300);
});

async function load() {
  const requestId = ++requestSequence;
  loading.value = true;
  previewPhase.value = "running";
  errorMessage.value = "";
  try {
    const query = filters();
    const requestedFilters = query.toString();
    query.set("page", String(page.value));
    query.set("size", String(size.value));
    const response = await api.request<{ content: RegisterRow[]; totalElements: number }>(
      `${listResource}?${query}`,
    );
    if (requestId !== requestSequence) return;
    previewFilters.value = requestedFilters;
    previewPhase.value = "ready";
    expandedChoices.value.clear();
    rows.value = response.content;
    selectedForMove.value = selectedForMove.value.filter((id) =>
      response.content.some((item) => item.applicationId === id),
    );
    total.value = response.totalElements;
  } catch (error) {
    if (requestId !== requestSequence) return;
    previewPhase.value = "failed";
    rows.value = [];
    selectedForMove.value = [];
    total.value = 0;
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
  if (queuingLetters.value || !printIntakeId.value || !printProgrammeId.value || !printCount.value)
    return;
  queuingLetters.value = true;
  const query = new URLSearchParams({
    intakeId: printIntakeId.value,
    programmeId: printProgrammeId.value,
    format,
  });
  try {
    await api.request(`/api/documents/offer-letters/jobs?${query}`, { method: "POST", retry: 0 });
    printOpen.value = false;
    toast.add({
      title: "Offer letters queued",
      description: "Open Tasks to track progress and download the file.",
      color: "success",
    });
  } catch (error) {
    toast.add({
      title: "Could not confirm the export",
      description: api.errorMessage(error) + " Check Tasks before submitting again.",
      color: "error",
    });
  } finally {
    queuingLetters.value = false;
    notifyTasksChanged();
  }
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
      <EmhareRegisterToolbar :title="title">
        <template #summary>
          <span role="status" class="whitespace-nowrap text-sm text-muted">
            {{ total }}
            {{
              outcomes
                ? total === 1
                  ? "application"
                  : "applications"
                : total === 1
                  ? "case"
                  : "cases"
            }}
          </span>
        </template>
        <UInput
          v-model="search"
          icon="i-lucide-search"
          aria-label="Search applicant cases"
          :placeholder="
            outcomes
              ? 'Name, application or registration number…'
              : 'Name, application number, email…'
          "
          class="min-w-0 grow basis-full sm:basis-40"
        />
        <EmhareRemoteSelect
          v-if="!specialisedList"
          v-model="intakeId"
          aria-label="Filter by intake"
          resource="intakes"
          :format-label="intakeLabel"
          :items="[{ label: 'All intakes', value: 'ALL' }]"
          class="w-full sm:w-44"
        />
        <USelect
          v-if="!specialisedList"
          v-model="stage"
          :items="stageOptions"
          aria-label="Stage"
          placeholder="All stages"
          class="min-w-0 flex-1 sm:min-w-32 sm:flex-none"
        />
        <UInput
          v-if="!specialisedList"
          v-model="outcome"
          aria-label="Outcome filter"
          placeholder="Outcome filter"
          class="min-w-0 flex-1 sm:w-36 sm:min-w-32 sm:flex-none"
        />
        <template #actions>
          <UButton
            v-if="!specialisedList && auth.hasPermission('DOCUMENTS_OFFER_LETTER_EXPORT_READ')"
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
      <EmhareReportPage
        :plain="!specialisedList"
        :phase="previewPhase"
        :action-group="listLabel + ' download'"
        :action="
          specialisedList && canDownload
            ? outcomes
              ? 'Download outcomes'
              : 'Download selection list'
            : undefined
        "
        v-model:format="downloadFormat"
        :disabled="
          loading ||
          downloading ||
          !total ||
          total > 5000 ||
          previewFilters !== filters().toString()
        "
        @generate="downloadSelection"
      >
        <template #filters>
          <div v-if="specialisedList" class="flex flex-wrap items-center gap-2">
            <EmhareRemoteSelect
              v-for="level in unitLevels"
              :key="units[level - 2]?.id ?? 'root'"
              :model-value="units[level - 1]?.id ?? 'ALL'"
              :resource="selectionResource + '/units'"
              :params="{ parentId: units[level - 2]?.id }"
              :items="[
                { label: level === 1 ? 'All academic units' : 'All subunits', value: 'ALL' },
              ]"
              :aria-label="'Academic unit ' + level"
              class="w-full sm:w-52"
              @selected="selectUnit(level - 1, $event)"
            />
            <EmhareRemoteSelect
              :model-value="programmeId || 'ALL'"
              :resource="selectionResource + '/programmes'"
              :params="{ parentId: academicUnitId }"
              :items="[{ label: 'All programmes', value: 'ALL' }]"
              aria-label="Programme"
              class="min-w-0 grow basis-52"
              @update:model-value="programmeId = $event === 'ALL' ? '' : $event"
            />
            <span v-if="canDownload && total > 5000" class="text-sm text-warning"
              >Narrow the list to 5,000 applications per download.</span
            >
          </div>
        </template>
        <template v-if="specialisedList" #actions>
          <EmhareRemoteSelect
            v-model="intakeId"
            :aria-label="listLabel + ' intake'"
            resource="intakes"
            :format-label="intakeLabel"
            :items="[{ label: 'All intakes', value: 'ALL' }]"
            class="w-full sm:w-44"
          />
          <USelectMenu
            v-if="selection"
            v-model="choiceRanks"
            :items="choiceItems"
            value-key="value"
            label-key="label"
            multiple
            aria-label="Choices"
            :placeholder="choiceItems.length ? 'All choices' : 'No choices'"
            :disabled="!choiceItems.length"
            class="w-full sm:w-44"
          />
          <USelect
            v-else
            :model-value="outcome || 'ALL'"
            :items="outcomeOptions"
            aria-label="Outcome"
            class="w-full sm:w-40"
            @update:model-value="outcome = $event === 'ALL' ? '' : $event"
          />
          <EmhareInfoTip
            v-if="outcomes"
            label="How outcomes are counted"
            text="Select a programme to see its decision. All programmes shows the overall application outcome. Accepted includes converted students."
          />
        </template>
        <UAlert
          v-if="errorMessage"
          color="error"
          variant="soft"
          title="Admissions unavailable"
          :description="errorMessage"
        />
        <EmhareIntakeMove
          v-if="
            !specialisedList && auth.hasPermission('ADMISSIONS_INTAKE_MOVE') && selectedCases.length
          "
          :cases="selectedCases"
          @saved="load"
        />
        <UCard :ui="{ body: 'p-0' }">
          <EmharePaginatedTable
            :data="rows"
            :columns="[
              ...(!specialisedList && auth.hasPermission('ADMISSIONS_INTAKE_MOVE')
                ? [{ id: 'select', header: 'Select' }]
                : []),
              { accessorKey: 'applicantName', header: 'Applicant' },
              { accessorKey: 'applicationNumber', header: 'Application number' },
              ...(outcomes
                ? [{ accessorKey: 'registrationNumber', header: 'Registration number' }]
                : []),
              { accessorKey: 'intakeCode', header: 'Intake / type' },
              { accessorKey: 'programmeName', header: 'Programme' },
              ...(outcomes
                ? [{ accessorKey: 'outcomeDate', header: 'Outcome date' }]
                : [
                    { accessorKey: 'points', header: 'Points' },
                    { accessorKey: 'paymentState', header: 'Payment' },
                    { accessorKey: 'stage', header: 'Stage' },
                    { accessorKey: 'lastActivityAt', header: 'Updated' },
                  ]),
              { id: 'actions', header: 'Open' },
            ]"
            :ui="{ th: 'px-3 py-2', td: 'px-3 py-2' }"
            :page-size-options="[5, 10, 25, 50, 100]"
            manual-pagination
            server-columns
            :page="page + 1"
            :page-size="size"
            :total-records="total"
            @update:columns-query="columnsQuery = $event"
            @update:page-size="size = $event"
            @update:page="page = $event - 1"
            sticky
            :loading="loading"
            ><template #select-cell="{ row: { original: row } }">
              <input
                v-model="selectedForMove"
                type="checkbox"
                :value="row.applicationId"
                :aria-label="'Select ' + row.applicationNumber + ' for intake move'"
              />
            </template>
            <template #applicantName-cell="{ row: { original: row } }">
              <p class="font-medium text-highlighted">{{ row.applicantName }}</p>
            </template>
            <template #applicationNumber-cell="{ row: { original: row } }">
              <p class="font-mono text-highlighted">
                <NuxtLink
                  :to="`/operations/admissions/${row.applicationId}`"
                  class="font-medium text-primary underline underline-offset-4"
                >
                  {{ row.applicationNumber }}
                </NuxtLink>
              </p>
              <EmhareStatusPill :label="format(row.outcome)" :tone="tone(row.outcome)" />
            </template>
            <template #registrationNumber-cell="{ row: { original: row } }">
              <span class="font-mono">{{ row.registrationNumber ?? "—" }}</span>
            </template>
            <template #outcomeDate-cell="{ row: { original: row } }">
              <span class="whitespace-nowrap">{{ row.outcomeDate ?? "—" }}</span>
            </template>
            <template #intakeCode-cell="{ row: { original: row } }">
              <p>{{ row.intakeCode }}</p>
              <p class="text-xs text-muted">{{ row.applicationTypeName }}</p>
            </template>
            <template #programmeName-cell="{ row: { original: row } }">
              <div v-if="outcomes" class="whitespace-pre-line text-sm">{{ row.programmes }}</div>
              <div
                v-else
                v-for="(choice, index) in visibleProgrammes(row)"
                :key="choice.choiceRank ?? index"
                class="mt-1 first:mt-0"
              >
                <div class="flex items-center gap-1">
                  {{ choice.programmeCode ?? "—" }}
                  <UBadge v-if="choice.choiceRank" color="neutral" variant="subtle" size="sm">
                    Choice {{ choice.choiceRank }}
                  </UBadge>
                  <UButton
                    v-if="selection && index === 0 && row.selectionChoices?.length > 1"
                    type="button"
                    size="xs"
                    color="primary"
                    variant="subtle"
                    square
                    :icon="
                      expandedChoices.has(row.applicationId) ? 'i-lucide-minus' : 'i-lucide-plus'
                    "
                    :aria-expanded="expandedChoices.has(row.applicationId)"
                    :aria-label="`${expandedChoices.has(row.applicationId) ? 'Collapse choices' : 'Show all choices'} for ${row.applicationNumber}`"
                    @click.stop="toggleChoices(row.applicationId)"
                  />
                </div>
                <p class="text-xs text-muted">{{ choice.programmeName }}</p>
              </div>
            </template>
            <template #points-cell="{ row: { original: row } }"
              ><div class="tabular-nums">
                {{ row.points ?? "—" }}
              </div></template
            >
            <template #paymentState-cell="{ row: { original: row } }">
              <EmhareStatusPill :label="format(row.paymentState)" :tone="tone(row.paymentState)" />
            </template>
            <template #stage-cell="{ row: { original: row } }">
              <p class="font-medium">{{ format(row.stage) }}</p>
              <p v-if="row.blockers.length" class="text-xs text-warning">
                {{ row.blockers[0] }}
              </p>
            </template>
            <template #lastActivityAt-cell="{ row: { original: row } }"
              ><div class="whitespace-nowrap text-muted">
                {{ new Date(row.lastActivityAt).toLocaleDateString() }}
              </div></template
            >
            <template #actions-cell="{ row: { original: row } }">
              <div class="flex items-center">
                <EmhareRowAction
                  label="Open"
                  icon="i-lucide-arrow-right"
                  trailing
                  color="neutral"
                  :to="`/operations/admissions/${row.applicationId}`"
                />
                <EmhareRowAction
                  label="Audit history"
                  icon="i-lucide-history"
                  :to="`/operations/register-records/applications/${row.applicationId}?tab=audit`"
                />
              </div>
            </template>
            <template #empty>
              No applicant cases match these filters.
            </template></EmharePaginatedTable
          >
        </UCard>
      </EmhareReportPage>
    </template>
  </UDashboardPanel>

  <UModal
    v-if="!specialisedList"
    v-model:open="printOpen"
    title="Print offer letters"
    description="Only current published letters are included. Up to 2,000 letters and 64 MiB per bundle. Download the completed file from Tasks."
  >
    <template #body>
      <div class="space-y-4">
        <UFormField label="Intake" required
          ><EmhareRemoteSelect
            role="combobox"
            value-key="value"
            aria-label="Intake"
            v-model="printIntakeId"
            resource="/api/admissions/reports/lookups/intakes"
            class="w-full"
            @update:model-value="
              printCount = null;
              printProgrammeId = '';
            "
        /></UFormField>
        <UFormField label="Programme" required
          ><EmhareRemoteSelect
            role="combobox"
            value-key="value"
            aria-label="Programme"
            v-model="printProgrammeId"
            resource="/api/admissions/reports/lookups/programmes"
            :params="{ intakeId: printIntakeId }"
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
            :disabled="queuingLetters || !printCount"
            :loading="queuingLetters"
            @click="exportLetters('MERGED_PDF')"
          /><UButton
            label="ZIP"
            icon="i-lucide-file-archive"
            color="neutral"
            :disabled="queuingLetters || !printCount"
            :loading="queuingLetters"
            @click="exportLetters('ZIP')"
          />
        </div>
      </div>
    </template>
  </UModal>
</template>
