<script setup lang="ts">
import { notifyTasksChanged } from "@emhare/portal-shell/utils/task-events";
import EmhareJobProgress from "@emhare/portal-shell/components/feedback/EmhareJobProgress.vue";
import EmhareRemoteSelect from "@emhare/portal-shell/components/forms/EmhareRemoteSelect.vue";
import { columnParameters, type ColumnQuery } from "@emhare/portal-shell/utils/table-records";
import { requestRegisterPage } from "@emhare/portal-shell/utils/register-page";
import { onUnmounted, onMounted } from "vue";
import Swal from "sweetalert2";
import type {
  AssessmentCalculationRun,
  AssessmentRosterMark,
  AssessmentComponentSummary,
} from "@emhare/portal-shell/types/assessment";

definePageMeta({ layout: "dashboard", key: (route) => route.fullPath });
const api = useEmhareApi();
const toast = useToast();
const { showError } = useEmhareConfirm();
const academicPeriodContext = useAcademicPeriodContext();

const roster = ref<AssessmentRosterMark[]>([]);
const offeringId = ref("");
const componentId = ref("");
const draftScores = reactive<Record<string, number | undefined>>({});
const loading = ref(false);
const saving = ref(false);
const activeMarkId = ref<string | null>(null);
const calculation = ref<AssessmentCalculationRun | null>(null);
const activeComponent = ref<AssessmentComponentSummary>();
const selectedPeriod = academicPeriodContext.selectedAcademicPeriodId;
const page = ref(1);
const size = ref(25);
const columns = ref<ColumnQuery>({});
const search = ref("");
const total = ref(0);
const submittedCount = ref(0);
const capturedCount = ref(0);
let revision = 0;
function resetRoster() {
  revision++;
  page.value = 1;
  total.value = 0;
  capturedCount.value = 0;
  submittedCount.value = 0;
  roster.value = [];
  loading.value = false;
}
function loadOfferings() {
  offeringId.value = "";
  componentId.value = "";
  activeComponent.value = undefined;
  calculation.value = null;
  resetRoster();
}
const linkedTask = useRoute().query;
let linkedRunId = "";
onMounted(() => {
  if (
    typeof linkedTask.job === "string" &&
    /^[a-z0-9-]+$/i.test(linkedTask.job) &&
    typeof linkedTask.offeringId === "string" &&
    /^[a-z0-9-]+$/i.test(linkedTask.offeringId)
  ) {
    linkedRunId = linkedTask.job;
    offeringId.value = linkedTask.offeringId;
  }
});
watch(selectedPeriod, loadOfferings);
watch(offeringId, () => {
  if (offeringId.value !== linkedTask.offeringId) linkedRunId = "";
  componentId.value = "";
  activeComponent.value = undefined;
  const ticket = stopWatchingCalculation();
  resetRoster();
  if (offeringId.value) void readCalculation(ticket);
});
watch(componentId, () => {
  resetRoster();
  search.value = "";
  columns.value = {};
  if (componentId.value) void loadRoster();
});
const unsaved = computed(() =>
  roster.value.some((row) => draftScores[row.rosterEntryId] !== (row.score ?? undefined)),
);
watch(
  [search, columns, page, size],
  ([term, filters, number, limit], [oldTerm, oldFilters, , oldLimit], onCleanup) => {
    if (!componentId.value) return;
    if ((term !== oldTerm || filters !== oldFilters || limit !== oldLimit) && number !== 1) {
      page.value = 1;
      return;
    }
    if (
      loading.value &&
      !roster.value.length &&
      number === 1 &&
      !term &&
      !Object.keys(filters).length
    )
      return;
    if (unsaved.value) return;
    const timer = setTimeout(
      () => {
        if (!unsaved.value) void loadRoster();
      },
      term !== oldTerm || filters !== oldFilters ? 250 : 0,
    );
    onCleanup(() => clearTimeout(timer));
  },
);
async function loadRoster() {
  if (!componentId.value) return;
  const ticket = ++revision;
  loading.value = true;
  try {
    const response = await requestRegisterPage<AssessmentRosterMark>(
      api,
      "/api/assessment-results/registers/roster",
      {
        ...columnParameters(columns.value),
        search: search.value.trim(),
        page: page.value - 1,
        size: size.value,
        parentId: componentId.value,
      },
    );
    if (ticket !== revision) return;
    const metrics = (response as { metrics?: Record<string, number> }).metrics;
    total.value = response.totalElements;
    submittedCount.value = metrics?.submitted ?? 0;
    capturedCount.value = metrics?.captured ?? 0;
    roster.value = response.items;
    for (const row of roster.value) draftScores[row.rosterEntryId] = row.score ?? undefined;
  } catch (error) {
    if (ticket === revision)
      await showError("Mark capture roster could not be loaded", api.errorMessage(error));
  } finally {
    if (ticket === revision) loading.value = false;
  }
}

async function saveMarks() {
  if (!activeComponent.value) return;
  const marks = roster.value
    .filter((row) => row.status !== "SUBMITTED" && draftScores[row.rosterEntryId] !== undefined)
    .map((row) => ({
      rosterEntryId: row.rosterEntryId,
      score: Number(draftScores[row.rosterEntryId]),
      expectedVersion: row.markVersion,
    }));
  if (!marks.length)
    return showError(
      "No marks to save",
      "Enter at least one score that has not already been submitted.",
    );
  saving.value = true;
  try {
    await api.request(`/api/assessment-results/components/${activeComponent.value.id}/marks`, {
      method: "POST",
      body: { captureMethod: "MANUAL", marks },
    });
    await loadRoster();
    toast.add({
      title: "Marks saved as captured",
      description: `${marks.length} mark${marks.length === 1 ? "" : "s"} remain editable until submission.`,
      color: "success",
    });
  } catch (error) {
    await showError("Marks could not be saved", api.errorMessage(error));
  } finally {
    saving.value = false;
  }
}

async function submitMark(row: AssessmentRosterMark) {
  if (!row.markId) return;
  const result = await Swal.fire({
    title: `Submit ${row.studentNumber}'s mark?`,
    text: "The score becomes immutable. Any later correction must use the amendment workflow.",
    icon: "question",
    showCancelButton: true,
    confirmButtonText: "Submit mark",
    confirmButtonColor: "#006633",
  });
  if (!result.isConfirmed) return;
  activeMarkId.value = row.markId;
  try {
    await api.request(
      `/api/assessment-results/marks/${row.markId}/submit?expectedVersion=${row.markVersion}`,
      { method: "POST" },
    );
    await loadRoster();
    toast.add({
      title: "Mark submitted",
      description: `${row.studentNumber} is locked as assessment evidence.`,
      color: "success",
    });
  } catch (error) {
    await showError("Mark could not be submitted", api.errorMessage(error));
  } finally {
    activeMarkId.value = null;
  }
}

async function requestAmendment(row: AssessmentRosterMark) {
  if (!row.markId || !activeComponent.value) return;
  const result = await Swal.fire({
    title: `Request correction for ${row.studentNumber}?`,
    html: `<p class="mb-3 text-sm">Current submitted score: <strong>${row.score}</strong> / ${activeComponent.value.maximumMark}</p>`,
    icon: "warning",
    input: "number",
    inputLabel: "Proposed replacement score",
    inputAttributes: { min: "0", max: String(activeComponent.value.maximumMark), step: "0.01" },
    showCancelButton: true,
    confirmButtonText: "Continue",
    confirmButtonColor: "#006633",
    inputValidator: (value) =>
      value === "" ||
      Number(value) < 0 ||
      Number(value) > Number(activeComponent.value?.maximumMark)
        ? "Enter a score within the component maximum."
        : undefined,
  });
  if (!result.isConfirmed) return;
  const reason = await Swal.fire({
    title: "Record amendment evidence",
    input: "textarea",
    inputLabel: "Reason",
    inputPlaceholder: "Explain the error and identify the source evidence.",
    inputAttributes: { maxlength: "1000" },
    showCancelButton: true,
    confirmButtonText: "Submit amendment request",
    confirmButtonColor: "#006633",
    inputValidator: (value) => (value.trim() ? undefined : "An amendment reason is required."),
  });
  if (!reason.isConfirmed || !reason.value?.trim()) return;
  try {
    await api.request(`/api/assessment-results/marks/${row.markId}/amendments`, {
      method: "POST",
      body: { proposedScore: Number(result.value), reason: reason.value.trim() },
    });
    toast.add({
      title: "Amendment requested",
      description: "The submitted mark remains authoritative until independent approval.",
      color: "success",
    });
  } catch (error) {
    await showError("Amendment request could not be recorded", api.errorMessage(error));
  }
}

type Outcome = AssessmentCalculationRun["outcomes"][number];
const outcomes = ref<{ items: Outcome[]; totalElements: number }>();
const calculationState = ref("idle");
const calculationDetail = ref("");
const calculationPath = "/api/assessment-results/calculation-jobs";
let timer: ReturnType<typeof setTimeout> | undefined;
let calculationRevision = 0;
function stopWatchingCalculation() {
  clearTimeout(timer);
  calculation.value = null;
  outcomes.value = undefined;
  calculationState.value = "idle";
  calculationDetail.value = "";
  return ++calculationRevision;
}
onUnmounted(stopWatchingCalculation);
function loadOutcomes(page: number, size: number, params: Record<string, string>) {
  return requestRegisterPage<Outcome>(
    api,
    calculationPath + "/" + calculation.value!.id + "/outcomes",
    { page, size, ...params },
  );
}
async function readCalculation(ticket: number, queued?: AssessmentCalculationRun) {
  try {
    const runId = calculation.value?.id || linkedRunId;
    const run =
      queued ??
      (runId
        ? await api.request<AssessmentCalculationRun>(calculationPath + "/" + runId)
        : (
            await requestRegisterPage<AssessmentCalculationRun>(api, calculationPath, {
              offeringId: offeringId.value,
              size: 1,
            })
          ).items[0]);
    if (ticket !== calculationRevision) return;
    if (!run) {
      calculationState.value = "idle";
      return;
    }
    if (linkedRunId && (run.id !== linkedRunId || run.offeringId !== offeringId.value))
      throw Error("Calculation does not belong to this offering.");
    calculation.value = run;
    if (run.status === "RUNNING") {
      calculationState.value = "running";
      calculationDetail.value =
        "You can leave this page. Select this offering again to check the calculation.";
      timer = setTimeout(() => void readCalculation(ticket), 1500);
      return;
    }
    if (calculationState.value !== "idle") notifyTasksChanged();
    if (run.status === "FAILED") {
      calculationState.value = "failed";
      calculationDetail.value =
        "No results were committed. Check the approved scheme before retrying.";
      return;
    }
    const results = await loadOutcomes(0, 25, {});
    if (ticket !== calculationRevision) return;
    outcomes.value = results;
    if (calculationState.value === "idle") return;
    calculationState.value = "succeeded";
    calculationDetail.value = run.rosterCount + " students processed.";
    toast.add({
      title: "Aggregate calculation complete",
      description: `${run.completeResultCount} complete · ${run.incompleteResultCount} held as incomplete.`,
      color: run.incompleteResultCount ? "warning" : "success",
    });
  } catch (error) {
    if (ticket !== calculationRevision) return;
    calculationState.value = "failed";
    calculationDetail.value = "Could not retrieve the calculation. Retry to check its status.";
  }
}
function retryCalculation() {
  if (calculation.value?.status === "FAILED") void calculateResults();
  else {
    calculationState.value = "running";
    void readCalculation(calculationRevision);
  }
}
async function calculateResults() {
  if (!offeringId.value) return;
  linkedRunId = "";
  const ticket = stopWatchingCalculation();
  calculationState.value = "queued";
  try {
    const queued = await api.request<AssessmentCalculationRun>(
      `/api/assessment-results/offerings/${offeringId.value}/calculation-jobs`,
      { method: "POST" },
    );
    notifyTasksChanged();
    await readCalculation(ticket, queued);
  } catch (error) {
    if (ticket !== calculationRevision) return;
    calculationState.value = "idle";
    await showError(
      "Aggregate calculation could not run",
      (error as { statusCode?: number })?.statusCode === 404
        ? "Background calculations are temporarily unavailable. Refresh the portal after the update and try again."
        : api.errorMessage(error),
    );
  }
}
function componentWindow(component: AssessmentComponentSummary) {
  return `${new Date(component.captureOpensAt).toLocaleString()} – ${new Date(component.captureClosesAt).toLocaleString()}`;
}
</script>

<template>
  <UDashboardPanel>
    <template #header
      ><UDashboardNavbar title="Assessment mark capture"
        ><template #leading><UDashboardSidebarCollapse /></template
        ><template #right
          ><UButton
            label="Refresh"
            icon="i-lucide-refresh-cw"
            color="neutral"
            variant="outline"
            :loading="loading"
            @click="loadOfferings" /></template></UDashboardNavbar
    ></template>
    <template #body
      ><div class="space-y-5 p-4 sm:p-6">
        <UAlert
          color="primary"
          variant="soft"
          icon="i-lucide-clipboard-pen-line"
          title="Controlled capture workspace"
          description="Capture is limited to the approved scheme and open component window. Submitted scores are immutable and corrections move to the amendment queue."
        />
        <UCard :ui="{ body: 'p-4' }"
          ><div class="grid gap-4 lg:grid-cols-2">
            <UFormField label="Module offering"
              ><EmhareRemoteSelect
                aria-label="Module offering"
                v-model="offeringId"
                resource="/api/assessment-results/lookups/approvedOfferings"
                :key="selectedPeriod ?? 'all'"
                :params="{ academicPeriodId: selectedPeriod }"
                :format-label="
                  (row) => `${row.moduleCode} · ${row.moduleName} · ${row.academicPeriodCode}`
                "
                class="w-full"
                placeholder="Select an approved Module offering" /></UFormField
            ><UFormField label="Assessment component"
              ><EmhareRemoteSelect
                aria-label="Assessment component"
                v-model="componentId"
                resource="/api/assessment-results/lookups/components"
                :key="offeringId"
                :params="{ parentId: offeringId }"
                @selected="activeComponent = $event"
                :format-label="(row) => `${row.code} · ${row.name} · ${row.weightPercent}%`"
                class="w-full"
                placeholder="Select component"
                :disabled="!offeringId"
            /></UFormField>
          </div>
          <p v-if="activeComponent" class="mt-3 text-xs text-muted">
            Capture window: {{ componentWindow(activeComponent) }} · maximum
            {{ activeComponent.maximumMark }}
          </p></UCard
        >
        <section v-if="activeComponent" class="grid gap-3 sm:grid-cols-3">
          <UCard :ui="{ body: 'p-4' }"
            ><p class="text-xs uppercase text-muted">Roster</p>
            <p class="mt-2 text-2xl font-semibold">{{ total }}</p></UCard
          ><UCard :ui="{ body: 'p-4' }"
            ><p class="text-xs uppercase text-warning">Captured</p>
            <p class="mt-2 text-2xl font-semibold">{{ capturedCount }}</p></UCard
          ><UCard :ui="{ body: 'p-4' }"
            ><p class="text-xs uppercase text-success">Submitted</p>
            <p class="mt-2 text-2xl font-semibold">{{ submittedCount }}</p></UCard
          >
        </section>
        <UCard v-if="activeComponent" :ui="{ body: 'p-0' }"
          ><UInput
            v-model="search"
            :disabled="unsaved"
            type="search"
            aria-label="Search roster"
            placeholder="Search roster" />
          <p v-if="unsaved" class="text-sm text-warning">
            Save the marks on this page before changing the search or page.
          </p>
          <div
            :class="{
              '[&_[data-emhare-pagination]]:pointer-events-none [&_thead]:pointer-events-none':
                unsaved,
            }"
            :inert="saving || loading"
          >
            <EmharePaginatedTable
              :data="roster"
              manual-pagination
              server-columns
              :total-records="total"
              :page="page"
              @update:page="!unsaved && (page = $event)"
              :page-size="size"
              @update:page-size="!unsaved && (size = $event)"
              @update:columns-query="!unsaved && (columns = $event)"
              :columns="[
                { accessorKey: 'studentNumber', header: 'Student' },
                { accessorKey: 'revisionNumber', header: 'Revision' },
                { accessorKey: 'score', header: `Score / ${activeComponent.maximumMark}` },
                { accessorKey: 'status', header: 'State' },
                { id: 'actions', header: 'Action' },
              ]"
              ><template #studentNumber-cell="{ row: { original: row } }">
                <p class="font-medium">
                  <EmhareCompactRecordLink
                    kind="assessment-roster-entries"
                    :record-id="row.rosterEntryId"
                  >
                    {{ row.studentNumber }}
                  </EmhareCompactRecordLink>
                </p>
              </template>
              <template #revisionNumber-cell="{ row: { original: row } }">{{
                row.revisionNumber ?? "—"
              }}</template>
              <template #score-cell="{ row: { original: row } }">
                <UInput
                  v-model.number="draftScores[row.rosterEntryId]"
                  type="number"
                  min="0"
                  :max="activeComponent.maximumMark"
                  step="0.01"
                  class="w-32"
                  :disabled="row.status === 'SUBMITTED'"
                />
              </template>
              <template #status-cell="{ row: { original: row } }">
                <UBadge
                  :label="row.status ?? 'NOT CAPTURED'"
                  :color="
                    row.status === 'SUBMITTED'
                      ? 'success'
                      : row.status === 'CAPTURED'
                        ? 'warning'
                        : 'neutral'
                  "
                  variant="subtle"
                />
              </template>
              <template #actions-cell="{ row: { original: row } }"
                ><div class="text-right">
                  <UButton
                    v-if="row.status === 'CAPTURED'"
                    label="Submit"
                    size="sm"
                    icon="i-lucide-lock-keyhole"
                    :loading="activeMarkId === row.markId"
                    @click="submitMark(row)"
                  /><UButton
                    v-else-if="row.status === 'SUBMITTED'"
                    label="Request amendment"
                    size="sm"
                    color="neutral"
                    variant="outline"
                    icon="i-lucide-history"
                    @click="requestAmendment(row)"
                  /></div
              ></template>
            </EmharePaginatedTable>
          </div>
          <div class="flex flex-wrap justify-end gap-2 border-t border-muted p-4">
            <UButton
              label="Save captured marks"
              icon="i-lucide-save"
              color="neutral"
              variant="outline"
              :loading="saving"
              @click="saveMarks"
            /><UButton
              label="Run aggregate calculation"
              icon="i-lucide-calculator"
              :disabled="['queued', 'running'].includes(calculationState)"
              @click="calculateResults"
            /></div
        ></UCard>
        <UAlert
          v-if="componentId && !loading && !roster.length"
          color="warning"
          variant="soft"
          title="No eligible students"
          description="The authoritative registration roster contains no eligible students for this Module."
        />
        <EmhareJobProgress
          :state="calculationState"
          title="Calculating results"
          :detail="calculationDetail"
          @retry="retryCalculation"
          @dismiss="calculationState = 'idle'"
        />
        <UCard v-if="calculation && outcomes" :ui="{ body: 'p-4' }"
          ><div class="flex flex-wrap items-center justify-between gap-3">
            <div>
              <h2 class="font-semibold">Calculation evidence</h2>
              <p class="text-sm text-muted">
                Run {{ calculation.id }} · {{ new Date(calculation.initiatedAt).toLocaleString() }}
              </p>
            </div>
            <UBadge
              :label="`${calculation.completeResultCount} complete · ${calculation.incompleteResultCount} incomplete`"
              :color="calculation.incompleteResultCount ? 'warning' : 'success'"
              variant="subtle"
            />
          </div>
          <EmharePaginatedTable
            :key="calculation.id"
            :data="outcomes.items"
            :total-records="outcomes.totalElements"
            :load-page="loadOutcomes"
            :columns="[
              { accessorKey: 'studentNumber', header: 'Student number' },
              { accessorKey: 'weightedTotal', header: 'Weighted total' },
              { accessorKey: 'complete', header: 'Status' },
            ]"
          >
            <template #weightedTotal-cell="{ row: { original: item } }">{{
              item.complete ? item.weightedTotal + "%" : "—"
            }}</template>
            <template #complete-cell="{ row: { original: item } }">{{
              item.complete ? "Complete" : "Missing " + item.missingComponentCodes
            }}</template>
          </EmharePaginatedTable></UCard
        >
      </div></template
    >
  </UDashboardPanel>
</template>
