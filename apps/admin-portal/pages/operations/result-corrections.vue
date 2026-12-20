<script setup lang="ts">
import EmhareRemoteSelect from "@emhare/portal-shell/components/forms/EmhareRemoteSelect.vue";
import { requestRegisterPage } from "@emhare/portal-shell/utils/register-page";
import Swal from "sweetalert2";
import type {
  PublishedResultAmendmentSummary,
  PublishedResultPage,
  PublishedResultSummary,
} from "@emhare/portal-shell/types/assessment";

definePageMeta({ layout: "dashboard" });

const api = useEmhareApi();
const auth = useEmhareAuth();
const toast = useToast();
const { showError } = useEmhareConfirm();
const academicPeriodContext = useAcademicPeriodContext();
const publishedResultPage = ref<PublishedResultPage>({
  content: [],
  page: 0,
  size: 25,
  totalElements: 0,
  totalPages: 0,
});
type AmendmentPage = {
  content: PublishedResultAmendmentSummary[];
  totalElements: number;
  counts: Record<string, number>;
};
const amendments = ref<AmendmentPage>({ content: [], totalElements: 0, counts: {} });

const loading = ref(false);
const saving = ref(false);
const requestModalOpen = ref(false);
const selectedPublishedResult = ref<PublishedResultSummary | null>(null);
const searchStudentNumber = ref("");
const requestForm = reactive({ replacementModuleResultId: "", reason: "" });

const queueCounts = computed(() => ({
  review: amendments.value.counts.REQUESTED ?? 0,
  approval: amendments.value.counts.REVIEWED ?? 0,
  application: amendments.value.counts.APPROVED ?? 0,
  applied: amendments.value.counts.APPLIED ?? 0,
}));
const sourcePath = (id: string) => `/api/results/published-results/${id}/correction-sources`;
onMounted(() => load());
watch(academicPeriodContext.selectedAcademicPeriodId, () => void load());

const appliedStudentNumber = ref("");
const appliedPeriodId = ref<string | null>(null);
async function loadResultPage(page: number, size: number, parameters: Record<string, string>) {
  const query = new URLSearchParams({
    studentNumber: appliedStudentNumber.value,
    page: String(page),
    size: String(size),
    ...parameters,
  });
  if (appliedPeriodId.value) query.set("academicPeriodId", appliedPeriodId.value);
  const result = await api.request<PublishedResultPage>(`/api/results/published-results?${query}`);
  return { items: result.content, totalElements: result.totalElements };
}

async function amendmentPage(
  periodId: string | null,
  page: number,
  size: number,
  parameters: Record<string, string> = {},
) {
  const query = new URLSearchParams({ page: String(page), size: String(size), ...parameters });
  if (periodId) query.set("academicPeriodId", periodId);
  return api.request<AmendmentPage>(`/api/results/published-result-amendments?${query}`);
}
async function loadAmendmentPage(page: number, size: number, parameters: Record<string, string>) {
  const result = await amendmentPage(appliedPeriodId.value, page, size, parameters);
  return { items: result.content, totalElements: result.totalElements };
}
let requestSequence = 0;
async function load() {
  const sequence = ++requestSequence;
  loading.value = true;
  try {
    await academicPeriodContext.ensureAcademicPeriods();
    if (sequence !== requestSequence) return;
    const studentNumber = searchStudentNumber.value.trim();
    const query = new URLSearchParams({
      studentNumber,
      page: "0",
      size: String(publishedResultPage.value.size),
    });
    const periodId = academicPeriodContext.selectedAcademicPeriodId.value;
    if (periodId) query.set("academicPeriodId", periodId);
    const [publishedResults, amendmentResponse] = await Promise.all([
      api.request<PublishedResultPage>(`/api/results/published-results?${query}`),
      amendmentPage(periodId, 0, 25),
    ]);
    if (sequence !== requestSequence) return;
    appliedStudentNumber.value = studentNumber;
    appliedPeriodId.value = periodId;
    publishedResultPage.value = publishedResults;
    amendments.value = amendmentResponse;
  } catch (error) {
    if (sequence !== requestSequence) return;
    await showError("Published result controls could not be loaded", api.errorMessage(error));
  } finally {
    if (sequence === requestSequence) loading.value = false;
  }
}

async function search() {
  await load();
}

async function openRequest(publishedResult: PublishedResultSummary) {
  selectedPublishedResult.value = publishedResult;
  requestForm.replacementModuleResultId = "";
  requestForm.reason = "";
  try {
    const page = await requestRegisterPage(api, sourcePath(publishedResult.id), { size: 1 });
    if (!page.totalElements) {
      await showError(
        "No approved replacement evidence",
        "Complete the mark amendment, recalculate the Module result, and independently approve its replacement result batch first.",
      );
      return;
    }
    requestModalOpen.value = true;
  } catch (error) {
    await showError("Correction sources could not be loaded", api.errorMessage(error));
  }
}

async function requestCorrection() {
  if (
    !selectedPublishedResult.value ||
    !requestForm.replacementModuleResultId ||
    !requestForm.reason.trim()
  )
    return;
  saving.value = true;
  try {
    await api.request("/api/results/published-result-amendments", {
      method: "POST",
      body: {
        originalPublishedResultId: selectedPublishedResult.value.id,
        replacementModuleResultId: requestForm.replacementModuleResultId,
        reason: requestForm.reason.trim(),
      },
    });
    requestModalOpen.value = false;
    await load();
    toast.add({
      title: "Result correction requested",
      description:
        "The original publication remains unchanged while independent review is pending.",
      color: "success",
    });
  } catch (error) {
    await showError("Result correction could not be requested", api.errorMessage(error));
  } finally {
    saving.value = false;
  }
}

function nextAction(amendment: PublishedResultAmendmentSummary) {
  if (amendment.status === "REQUESTED") {
    return auth.isCurrentActor(amendment.requestedByUserId)
      ? null
      : {
          action: "review",
          label: "Record independent review",
          title: "Review result correction?",
        };
  }
  if (amendment.status === "REVIEWED") {
    return !auth.canCheckRecord(amendment.requestedByUserId, amendment.reviewedByUserId)
      ? null
      : { action: "approve", label: "Approve correction", title: "Approve result correction?" };
  }
  if (amendment.status === "APPROVED") {
    return auth.isCurrentActor(amendment.approvedByUserId)
      ? null
      : {
          action: "apply",
          label: "Release corrected version",
          title: "Release corrected result version?",
        };
  }
  return null;
}

function handoffMessage(amendment: PublishedResultAmendmentSummary) {
  if (nextAction(amendment)) return null;
  if (amendment.status === "REQUESTED")
    return "Handoff required: the requester cannot review this correction.";
  if (amendment.status === "REVIEWED")
    return "Handoff required: the requester and reviewer cannot approve this correction.";
  if (amendment.status === "APPROVED")
    return "Handoff required: the approver cannot release the corrected version.";
  return null;
}

async function move(amendment: PublishedResultAmendmentSummary, forcedAction?: "reject") {
  const next = forcedAction
    ? { action: forcedAction, label: "Reject correction", title: "Reject result correction?" }
    : nextAction(amendment);
  if (!next) return;
  const result = await Swal.fire({
    title: next.title,
    text:
      next.action === "apply"
        ? "This inserts a new immutable publication version. The original remains in the permanent lineage."
        : "The decision, actor, reason, and time are retained in the amendment history.",
    icon: next.action === "reject" || next.action === "apply" ? "warning" : "question",
    input: "textarea",
    inputLabel: "Decision reason",
    inputPlaceholder: "Record the evidence reviewed and authority for this decision.",
    showCancelButton: true,
    confirmButtonText: next.label,
    confirmButtonColor: next.action === "reject" ? "#B42318" : "#006633",
    inputValidator: (value) => (value.trim() ? undefined : "A decision reason is required."),
  });
  if (!result.isConfirmed || !result.value?.trim()) return;
  try {
    await api.request(`/api/results/published-result-amendments/${amendment.id}/${next.action}`, {
      method: "POST",
      body: { expectedVersion: amendment.version, reason: result.value.trim() },
    });
    await load();
    toast.add({
      title:
        next.action === "apply"
          ? "Corrected result version released"
          : `Correction ${next.action} recorded`,
      description: amendment.amendmentNumber,
      color: "success",
    });
  } catch (error) {
    await showError("Correction decision could not be recorded", api.errorMessage(error));
  }
}

function statusColour(status: PublishedResultAmendmentSummary["status"]) {
  if (status === "APPLIED") return "success";
  if (status === "APPROVED") return "primary";
  if (status === "REVIEWED") return "warning";
  if (status === "REJECTED") return "error";
  return "neutral";
}
</script>

<template>
  <UDashboardPanel>
    <template #header>
      <UDashboardNavbar title="Published result corrections">
        <template #leading><UDashboardSidebarCollapse /></template>
        <template #right>
          <UButton
            label="Refresh"
            icon="i-lucide-refresh-cw"
            color="neutral"
            variant="outline"
            :loading="loading"
            @click="load()"
          />
        </template>
      </UDashboardNavbar>
    </template>

    <template #body>
      <div class="space-y-5 p-4 sm:p-6">
        <UAlert
          color="primary"
          variant="soft"
          icon="i-lucide-git-compare-arrows"
          title="Append-only correction control"
          description="Published results are never edited. A correction requires approved replacement calculation evidence, independent review and approval, then creates the next immutable publication version."
        />

        <section class="grid gap-3 sm:grid-cols-2 xl:grid-cols-4">
          <UCard :ui="{ body: 'p-4' }"
            ><p class="text-xs uppercase text-info">Review</p>
            <p class="mt-2 text-2xl font-semibold">{{ queueCounts.review }}</p></UCard
          >
          <UCard :ui="{ body: 'p-4' }"
            ><p class="text-xs uppercase text-warning">Approval</p>
            <p class="mt-2 text-2xl font-semibold">{{ queueCounts.approval }}</p></UCard
          >
          <UCard :ui="{ body: 'p-4' }"
            ><p class="text-xs uppercase text-primary">Release</p>
            <p class="mt-2 text-2xl font-semibold">{{ queueCounts.application }}</p></UCard
          >
          <UCard :ui="{ body: 'p-4' }"
            ><p class="text-xs uppercase text-success">Applied</p>
            <p class="mt-2 text-2xl font-semibold">{{ queueCounts.applied }}</p></UCard
          >
        </section>

        <UCard :ui="{ body: 'p-4' }">
          <div class="flex flex-wrap items-end gap-3">
            <UFormField label="Student number" class="min-w-64 flex-1">
              <UInput
                v-model="searchStudentNumber"
                class="w-full"
                placeholder="Search current published results"
                @keyup.enter="search"
              />
            </UFormField>
            <UButton label="Search" icon="i-lucide-search" @click="search" />
          </div>
          <div class="mt-4 overflow-x-auto">
            <EmharePaginatedTable
              :data="publishedResultPage.content"
              :total-records="publishedResultPage.totalElements"
              :load-page="loadResultPage"
              :columns="[
                { accessorKey: 'studentNumber', header: 'Student' },
                { accessorKey: 'moduleCode', header: 'Module' },
                { accessorKey: 'academicPeriodCode', header: 'Period' },
                { accessorKey: 'publicationVersion', header: 'Version' },
                { accessorKey: 'finalMark', header: 'Result' },
                { accessorKey: 'publishedAt', header: 'Published' },
                { id: 'actions', header: 'Control' },
              ]"
              :loading="loading"
              :query-fields="{
                moduleCode: ['moduleCode', 'moduleName'],
                finalMark: ['finalMark', 'grade', 'remark'],
              }"
              ><template #studentNumber-cell="{ row: { original: publishedResult } }"
                ><div class="font-medium">
                  <EmhareCompactRecordLink kind="published-results" :record-id="publishedResult.id">
                    {{ publishedResult.studentNumber }}
                  </EmhareCompactRecordLink>
                </div></template
              >
              <template #moduleCode-cell="{ row: { original: publishedResult } }"
                >{{ publishedResult.moduleCode }} · {{ publishedResult.moduleName }}</template
              >
              <template #publicationVersion-cell="{ row: { original: publishedResult } }">
                <UBadge
                  :label="`v${publishedResult.publicationVersion}`"
                  color="neutral"
                  variant="subtle"
                />
              </template>
              <template #finalMark-cell="{ row: { original: publishedResult } }"
                ><div class="font-semibold">
                  {{ publishedResult.finalMark }}% · {{ publishedResult.grade }} ·
                  {{ publishedResult.remark }}
                </div></template
              >
              <template #publishedAt-cell="{ row: { original: publishedResult } }">{{
                new Date(publishedResult.publishedAt).toLocaleString()
              }}</template>
              <template #actions-cell="{ row: { original: publishedResult } }"
                ><div class="text-right">
                  <UButton
                    label="Request correction"
                    icon="i-lucide-file-pen-line"
                    color="neutral"
                    variant="outline"
                    @click="openRequest(publishedResult)"
                  /></div
              ></template>
            </EmharePaginatedTable>
          </div>
          <p class="mt-3 text-xs text-muted">
            {{ publishedResultPage.totalElements }} current published result{{
              publishedResultPage.totalElements === 1 ? "" : "s"
            }}
          </p>
          <UAlert
            v-if="!loading && !publishedResultPage.content.length"
            class="mt-4"
            color="neutral"
            variant="soft"
            title="No current published results"
            description="Publish an approved result batch before requesting a correction."
          />
        </UCard>

        <section class="space-y-3">
          <div>
            <h2 class="text-base font-semibold">Correction decision queue</h2>
            <p class="text-sm text-muted">
              Each card preserves the original publication and the proposed replacement evidence
              side by side.
            </p>
          </div>
          <EmharePaginatedTable
            :data="amendments.content"
            :columns="[
              {
                accessorKey: 'amendmentNumber',
                header: 'Correction and evidence',
                meta: { style: { td: { whiteSpace: 'normal' } } },
              },
              { accessorKey: 'status', header: 'Status' },
            ]"
            :total-records="amendments.totalElements"
            :load-page="loadAmendmentPage"
            :loading="loading"
          >
            <template #amendmentNumber-cell="{ row: { original: amendment } }">
              <UCard :ui="{ body: 'p-4' }">
                <div class="flex flex-wrap items-start justify-between gap-3">
                  <div>
                    <p class="text-xs font-medium text-primary">
                      <EmhareCompactRecordLink kind="result-amendments" :record-id="amendment.id">
                        {{ amendment.amendmentNumber }}
                      </EmhareCompactRecordLink>
                    </p>
                    <h3 class="mt-1 font-semibold">
                      {{ amendment.studentNumber }} · {{ amendment.moduleCode }} ·
                      {{ amendment.academicPeriodCode }}
                    </h3>
                    <p class="mt-1 text-xs text-muted">
                      Original publication v{{ amendment.originalPublicationVersion }}
                    </p>
                  </div>
                </div>
                <div class="mt-4 grid gap-3 md:grid-cols-2">
                  <div class="rounded-md border border-muted p-3">
                    <p class="text-xs uppercase text-muted">Permanent original</p>
                    <p class="mt-2 text-lg font-semibold">
                      {{ amendment.originalFinalMark }}% · {{ amendment.originalGrade }}
                    </p>
                    <p class="text-sm text-muted">{{ amendment.originalRemark }}</p>
                  </div>
                  <div class="rounded-md border border-primary/30 bg-primary/5 p-3">
                    <p class="text-xs uppercase text-primary">Approved replacement evidence</p>
                    <p class="mt-2 text-lg font-semibold">
                      {{ amendment.proposedFinalMark }}% · {{ amendment.proposedGrade }}
                    </p>
                    <p class="text-sm text-muted">{{ amendment.proposedRemark }}</p>
                  </div>
                </div>
                <p class="mt-3 text-sm">{{ amendment.requestReason }}</p>
                <div class="mt-4 flex flex-wrap items-center justify-between gap-3">
                  <p v-if="handoffMessage(amendment)" class="text-xs font-medium text-warning">
                    {{ handoffMessage(amendment) }}
                  </p>
                  <p v-else class="text-xs text-muted">Decision version {{ amendment.version }}</p>
                  <div class="flex flex-wrap gap-2">
                    <UButton
                      v-if="
                        ['REQUESTED', 'REVIEWED'].includes(amendment.status) &&
                        auth.canCheckRecord(amendment.requestedByUserId)
                      "
                      label="Reject"
                      icon="i-lucide-x"
                      color="error"
                      variant="soft"
                      @click="move(amendment, 'reject')"
                    />
                    <UButton
                      v-if="nextAction(amendment)"
                      :label="nextAction(amendment)?.label"
                      icon="i-lucide-arrow-right"
                      @click="move(amendment)"
                    />
                  </div>
                </div>
              </UCard>
            </template>
            <template #status-cell="{ row: { original: amendment } }">
              <UBadge
                :label="amendment.status"
                :color="statusColour(amendment.status)"
                variant="subtle"
              />
            </template>
          </EmharePaginatedTable>
          <UAlert
            v-if="!loading && !amendments.content.length"
            color="neutral"
            variant="soft"
            title="No correction requests"
            description="The permanent correction queue is empty."
          />
        </section>
      </div>
    </template>
  </UDashboardPanel>

  <EmhareRecordDrawer
    v-model:open="requestModalOpen"
    title="Request published result correction"
    description="Link an immutable publication to approved replacement evidence"
    width="lg"
  >
    <template #body>
      <div class="space-y-4">
        <UAlert
          v-if="selectedPublishedResult"
          color="warning"
          variant="soft"
          title="The published result will not be edited"
          :description="`${selectedPublishedResult.studentNumber} · ${selectedPublishedResult.moduleCode} · v${selectedPublishedResult.publicationVersion} remains permanent.`"
        />
        <UFormField label="Approved replacement result batch" required>
          <EmhareRemoteSelect
            v-if="selectedPublishedResult"
            aria-label="Approved replacement result batch"
            v-model="requestForm.replacementModuleResultId"
            :resource="sourcePath(selectedPublishedResult.id)"
            :format-label="
              (row) => `${row.batchNumber} · ${row.finalMark}% · ${row.grade} · ${row.remark}`
            "
            class="w-full"
            placeholder="Select replacement evidence"
          />
        </UFormField>
        <UFormField label="Correction reason" required>
          <UTextarea
            v-model="requestForm.reason"
            class="w-full"
            :rows="4"
            placeholder="Explain the source amendment, calculation evidence, and authority for correction."
          />
        </UFormField>
      </div>
    </template>
    <template #footer>
      <div class="flex w-full justify-end gap-2">
        <UButton
          label="Cancel"
          color="neutral"
          variant="outline"
          @click="requestModalOpen = false"
        />
        <EmhareGuidedActionButton
          label="Submit correction request"
          :loading="saving"
          guidance-title="Correction evidence is incomplete"
          :guidance-instructions="[
            ...(!requestForm.replacementModuleResultId
              ? ['Select the replacement Module result evidence.']
              : []),
            ...(!requestForm.reason.trim() ? ['Record the correction reason and authority.'] : []),
          ]"
          @click="requestCorrection"
        />
      </div>
    </template>
  </EmhareRecordDrawer>
</template>
