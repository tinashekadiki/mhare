<script setup lang="ts">
import EmhareCollectionControls from "@emhare/portal-shell/components/tables/EmhareCollectionControls.vue";
import {
  useAssessmentRegister,
  useAssessmentEvidence,
} from "@emhare/portal-shell/composables/useAssessmentRegister";
import EmhareRemoteSelect from "@emhare/portal-shell/components/forms/EmhareRemoteSelect.vue";
import Swal from "sweetalert2";
import type { ResultBatchSummary } from "@emhare/portal-shell/types/assessment";
definePageMeta({ layout: "dashboard" });
const api = useEmhareApi();
const toast = useToast();
const { showError } = useEmhareConfirm();
const academicPeriodContext = useAcademicPeriodContext();
const batches = ref<ResultBatchSummary[]>([]);
const queue = useAssessmentRegister(
  api,
  "/api/results/registers/batches",
  batches,
  "createdAt",
  academicPeriodContext.selectedAcademicPeriodId,
  "result-batches",
);
const { query, total, count } = queue;
const evidence = useAssessmentEvidence(
  api,
  "/api/results/registers/batchResults",
  (error) => void showError("Module results could not be loaded", api.errorMessage(error)),
);
const loading = ref(false);
const saving = ref(false);
const modalOpen = ref(false);
const form = reactive({ calculationRunId: "", gradingSchemeId: "" });

onMounted(load);
watch(academicPeriodContext.selectedAcademicPeriodId, () => {
  query.value.page = 0;
  void load();
});
async function load() {
  loading.value = true;
  try {
    await academicPeriodContext.ensureAcademicPeriods();
    await queue.load();
  } catch (error) {
    await showError("Result governance queue could not be loaded", api.errorMessage(error));
  } finally {
    loading.value = false;
  }
}
function openBatch() {
  form.calculationRunId = "";
  form.gradingSchemeId = "";
  modalOpen.value = true;
}
async function createBatch() {
  if (!form.calculationRunId || !form.gradingSchemeId) return;
  saving.value = true;
  try {
    await api.request("/api/results/batches", { method: "POST", body: form });
    modalOpen.value = false;
    await load();
    toast.add({
      title: "Draft result batch created",
      description: "Calculated results are ready for controlled submission.",
      color: "success",
    });
  } catch (error) {
    await showError("Result batch could not be created", api.errorMessage(error));
  } finally {
    saving.value = false;
  }
}
function nextAction(batch: ResultBatchSummary) {
  if (batch.status === "DRAFT")
    return { action: "submit", label: "Submit for moderation", title: "Submit result batch?" };
  if (batch.status === "SUBMITTED")
    return { action: "moderate", label: "Record moderation", title: "Moderate result batch?" };
  if (batch.status === "MODERATED")
    return { action: "approve", label: "Approve results", title: "Approve moderated results?" };
  if (batch.status === "APPROVED")
    return { action: "publish", label: "Publish results", title: "Publish approved results?" };
  return null;
}
function completedActionLabel(action: string) {
  return (
    { submit: "submitted", moderate: "moderated", approve: "approved", publish: "published" }[
      action
    ] ?? "updated"
  );
}
async function move(batch: ResultBatchSummary) {
  const next = nextAction(batch);
  if (!next) return;
  const result = await Swal.fire({
    title: next.title,
    text:
      next.action === "publish"
        ? "Publication creates immutable student-facing results. Corrections require a governed amendment."
        : "The decision and actor are retained in the result lifecycle.",
    icon: next.action === "publish" ? "warning" : "question",
    ...(next.action !== "submit"
      ? {
          input: "textarea" as const,
          inputLabel: "Decision reason",
          inputPlaceholder: "Record evidence reviewed and authority for this decision.",
          inputValidator: (value: string) =>
            value.trim() ? undefined : "A decision reason is required.",
        }
      : {}),
    showCancelButton: true,
    confirmButtonText: next.label,
    confirmButtonColor: "#006633",
  });
  if (!result.isConfirmed || (next.action !== "submit" && !result.value?.trim())) return;
  try {
    await api.request(`/api/results/batches/${batch.id}/${next.action}`, {
      method: "POST",
      body: {
        expectedVersion: batch.version,
        ...(next.action !== "submit" ? { reason: result.value.trim() } : {}),
      },
    });
    await load();
    toast.add({
      title: `Result batch ${completedActionLabel(next.action)}`,
      description: batch.batchNumber,
      color: "success",
    });
  } catch (error) {
    await showError("Result decision could not be recorded", api.errorMessage(error));
  }
}

const { bindWorkflow } = useCompactRegisterAction();
bindWorkflow(
  "result-batches",
  queue.records,
  {
    submit: move,
    moderate: move,
    approve: move,
    publish: move,
  },
  undefined,
);
</script>
<template>
  <UDashboardPanel
    ><template #header
      ><UDashboardNavbar title="Result board workflow"
        ><template #right
          ><UButton
            label="Create result batch"
            icon="i-lucide-file-plus-2"
            @click="openBatch" /><UButton
            label="Refresh"
            icon="i-lucide-refresh-cw"
            color="neutral"
            variant="outline"
            :loading="loading"
            @click="load" /></template></UDashboardNavbar></template
    ><template #body
      ><div class="min-w-0 space-y-3">
        <EmhareAcademicPeriodFilter :context="academicPeriodContext" />
        <dl class="emhare-register-counts">
          <div>
            <dt>Moderation</dt>
            <dd>{{ count("submitted") }}</dd>
          </div>
          <div>
            <dt>Approval</dt>
            <dd>{{ count("moderated") }}</dd>
          </div>
          <div>
            <dt>Publication</dt>
            <dd>{{ count("approved") }}</dd>
          </div>
          <div>
            <dt>Published</dt>
            <dd>{{ count("published") }}</dd>
          </div>
        </dl>
        <EmhareCollectionControls
          label="result batches"
          :total="total"
          :query="query"
          :fields="{
            createdAt: 'created at',
            batchNumber: 'batch number',
            status: 'status',
            moduleCode: 'module code',
          }"
          :statuses="['DRAFT', 'SUBMITTED', 'MODERATED', 'APPROVED', 'PUBLISHED', 'REJECTED']"
          @change="
            query = $event;
            load();
          "
          v-slot="{ table }"
          ><UCard :ui="{ body: 'p-0' }"
            ><EmharePaginatedTable
              v-bind="table"
              report="batches"
              :loading="loading"
              :data="batches"
              :report-filters="{
                ...table.reportFilters,
                academicPeriodId: academicPeriodContext.selectedAcademicPeriodId.value,
              }"
              :columns="[
                { accessorKey: 'batchNumber', header: 'Batch' },
                { accessorKey: 'moduleCode', header: 'Code' },
                { accessorKey: 'moduleName', header: 'Module' },
                { accessorKey: 'academicPeriodCode', header: 'Period' },
                { accessorKey: 'resultCount', header: 'Results' },
                { accessorKey: 'status', header: 'Status' },
                { id: 'actions', header: 'Actions' },
              ]"
              sticky
              ><template #status-cell="{ row: { original: batch } }"
                ><UBadge
                  :label="batch.status"
                  :color="
                    batch.status === 'PUBLISHED'
                      ? 'success'
                      : batch.status === 'APPROVED'
                        ? 'primary'
                        : batch.status === 'MODERATED'
                          ? 'warning'
                          : 'neutral'
                  "
                  variant="subtle"
                />
                <p class="text-xs text-muted">{{ batch.statusReason }}</p></template
              >
              <template #batchNumber-cell="{ row: { original: batch } }"
                ><EmhareCompactRecordLink kind="result-batches" :record-id="batch.id">
                  {{ batch.batchNumber }}
                </EmhareCompactRecordLink></template
              >
              <template #actions-cell="{ row: { original: batch } }"
                ><div class="flex flex-wrap gap-2">
                  <UButton
                    label="View Module results"
                    color="neutral"
                    variant="outline"
                    :aria-expanded="evidence.visibleId.value === batch.id"
                    @click="evidence.toggle(batch.id)"
                  />
                  <UButton
                    v-if="nextAction(batch)"
                    :label="nextAction(batch)?.label"
                    icon="i-lucide-arrow-right"
                    @click="move(batch)"
                  /></div
              ></template> </EmharePaginatedTable></UCard
        ></EmhareCollectionControls>
        <EmharePaginatedTable
          report="batchResults"
          :report-filters="{ parentId: evidence.visibleId.value }"
          v-if="batches.some((entry) => entry.id === evidence.visibleId.value)"
          :data="evidence.page.value.items"
          :total-records="evidence.page.value.totalElements"
          :load-page="evidence.loadPage"
          :columns="[
            { accessorKey: 'studentNumber', header: 'Student' },
            { accessorKey: 'courseworkMark', header: 'Coursework' },
            { accessorKey: 'examinationMark', header: 'Exam' },
            { accessorKey: 'finalMark', header: 'Final' },
            { accessorKey: 'grade', header: 'Grade' },
            { accessorKey: 'remark', header: 'Remark' },
          ]"
          ><template #studentNumber-cell="{ row: { original: result } }"
            ><div class="font-medium">
              <EmhareCompactRecordLink kind="module-results" :record-id="result.id">
                {{ result.studentNumber }}
              </EmhareCompactRecordLink>
            </div></template
          >
          <template #finalMark-cell="{ row: { original: result } }"
            ><div class="font-semibold">{{ result.finalMark }}</div></template
          >
        </EmharePaginatedTable>
        <UAlert
          v-if="!loading && !batches.length"
          color="neutral"
          variant="soft"
          title="No result batches"
          description="Run a complete assessment calculation and approve a grading scheme first."
        /></div></template></UDashboardPanel
  ><EmhareRecordDrawer
    v-model:open="modalOpen"
    title="Create result batch"
    description="Materialise results from exact calculation evidence"
    ><template #body
      ><div class="space-y-4">
        <UFormField label="Completed calculation"
          ><EmhareRemoteSelect
            aria-label="Completed calculation"
            v-model="form.calculationRunId"
            resource="/api/assessment-results/lookups/calculations"
            :params="{ academicPeriodId: academicPeriodContext.selectedAcademicPeriodId.value }"
            :format-label="
              (row) =>
                `${row.moduleCode} · ${row.academicPeriodCode} · ${row.completeResultCount} complete · ${new Date(row.initiatedAt).toLocaleString()}`
            "
            class="w-full"
            placeholder="Select calculation run" /></UFormField
        ><UFormField label="Approved grading scheme"
          ><EmhareRemoteSelect
            aria-label="Approved grading scheme"
            v-model="form.gradingSchemeId"
            resource="/api/results/lookups/approvedGrading"
            :format-label="(row) => `${row.code} v${row.schemeVersion} · ${row.name}`"
            class="w-full"
            placeholder="Select grading scheme" /></UFormField
        ><UAlert
          color="info"
          variant="soft"
          title="Evidence boundary"
          description="The selected calculation's submitted mark revisions and approved component rules are copied into immutable result evidence."
        /></div></template
    ><template #footer
      ><div class="flex w-full justify-end gap-2">
        <UButton
          label="Cancel"
          color="neutral"
          variant="outline"
          @click="modalOpen = false"
        /><EmhareGuidedActionButton
          label="Create draft batch"
          :loading="saving"
          guidance-title="Result batch evidence is incomplete"
          :guidance-instructions="[
            ...(!form.calculationRunId ? ['Select a completed assessment calculation.'] : []),
            ...(!form.gradingSchemeId ? ['Select an approved grading scheme.'] : []),
          ]"
          @click="createBatch"
        /></div></template
  ></EmhareRecordDrawer>
</template>
