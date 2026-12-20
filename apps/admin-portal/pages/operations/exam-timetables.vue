<script setup lang="ts">
import EmhareRemoteSelect from "@emhare/portal-shell/components/forms/EmhareRemoteSelect.vue";
import Swal from "sweetalert2";
import type {
  ExamMasterEntrySummary,
  ExamTimetableRunSummary,
  ExamTimetableStatus,
} from "@emhare/portal-shell/types/exams";

definePageMeta({ layout: "dashboard" });
const api = useEmhareApi();
const toast = useToast();
const { showError } = useEmhareConfirm();
const academicPeriodContext = useAcademicPeriodContext();
const runs = ref<ExamTimetableRunSummary[]>([]);
const totalRecords = ref(0);
const statusCounts = ref<Record<string, number>>({});
const expandedRunId = ref("");
const entries = ref<ExamMasterEntrySummary[]>([]);
const entryTotal = ref(0);
const linkedRun = ref<ExamTimetableRunSummary[]>([]);
const route = useRoute();
const loading = ref(false);
const generating = ref(false);
const actingRunId = ref<string | null>(null);
const generateModalOpen = ref(false);
const selectedSessionId = ref("");
const statusFilter = ref<"ALL" | ExamTimetableStatus>("ALL");
const counts = computed(() => ({
  total: Object.values(statusCounts.value).reduce((sum, value) => sum + value, 0),
  review: (statusCounts.value.GENERATED ?? 0) + (statusCounts.value.REVIEWED ?? 0),
  approved: statusCounts.value.APPROVED ?? 0,
  published: statusCounts.value.PUBLISHED ?? 0,
}));
const periodScope = computed<Record<string, string>>(() => {
  const params: Record<string, string> = {};
  const period = academicPeriodContext.selectedAcademicPeriodId.value;
  if (period) params.academicPeriodId = period;
  return params;
});
type RegisterPage<T> = { items: T[]; totalElements: number };
function loadPage(page: number, size: number, parameters: Record<string, string>) {
  const query = new URLSearchParams({
    page: String(page),
    size: String(size),
    ...parameters,
    ...periodScope.value,
    status: statusFilter.value,
  });
  return api.request<RegisterPage<ExamTimetableRunSummary>>(
    `/api/timetabling/runs/register?${query}`,
  );
}
function loadEntryPage(page: number, size: number, parameters: Record<string, string>) {
  const query = new URLSearchParams({ page: String(page), size: String(size), ...parameters });
  return api.request<RegisterPage<ExamMasterEntrySummary>>(
    `/api/timetabling/runs/${expandedRunId.value}/entries?${query}`,
  );
}
let entrySequence = 0;
async function toggleEntries(id: string) {
  const sequence = ++entrySequence;
  expandedRunId.value = expandedRunId.value === id ? "" : id;
  entries.value = [];
  entryTotal.value = 0;
  if (!expandedRunId.value) return;
  try {
    const result = await loadEntryPage(0, 25, {});
    if (sequence !== entrySequence) return;
    entries.value = result.items;
    entryTotal.value = result.totalElements;
  } catch (error) {
    if (sequence !== entrySequence) return;
    expandedRunId.value = "";
    await showError("Timetable entries could not be loaded", api.errorMessage(error));
  }
}
watch(
  () => route.query.recordId,
  async (id) => {
    linkedRun.value = [];
    if (route.query.recordKind !== "exam-timetable-runs" || typeof id !== "string") return;
    try {
      const response = await api.request<RegisterPage<ExamTimetableRunSummary>>(
        `/api/timetabling/runs/register?id=${encodeURIComponent(id)}&size=1`,
      );
      if (route.query.recordId === id) linkedRun.value = response.items;
    } catch (error) {
      await showError("Timetable run could not be opened", api.errorMessage(error));
    }
  },
  { immediate: true },
);
onMounted(load);
watch([periodScope, statusFilter], () => {
  selectedSessionId.value = "";
  void load();
});
let loadSequence = 0;
async function load() {
  const sequence = ++loadSequence;
  loading.value = true;
  ++entrySequence;
  expandedRunId.value = "";
  runs.value = [];
  totalRecords.value = 0;
  statusCounts.value = {};
  try {
    const [page, summary] = await Promise.all([
      loadPage(0, 25, {}),
      api.request<Record<string, number>>(
        `/api/timetabling/runs/summary?${new URLSearchParams(periodScope.value)}`,
      ),
    ]);
    if (sequence !== loadSequence) return;
    runs.value = page.items;
    totalRecords.value = page.totalElements;
    statusCounts.value = summary;
  } catch (error) {
    if (sequence !== loadSequence) return;
    await showError("Exam timetables could not be loaded", api.errorMessage(error));
  } finally {
    if (sequence === loadSequence) loading.value = false;
  }
}
async function generate() {
  if (!selectedSessionId.value) return;
  const result = await Swal.fire({
    title: "Generate governed timetable?",
    text: "Confirmed registration snapshots, approved Module requirements, certified venue availability, capacity, and candidate clashes will be evaluated atomically.",
    icon: "question",
    showCancelButton: true,
    confirmButtonText: "Generate timetable",
    confirmButtonColor: "#006633",
  });
  if (!result.isConfirmed) return;
  generating.value = true;
  try {
    await api.request("/api/timetabling/runs", {
      method: "POST",
      body: { examSessionId: selectedSessionId.value },
    });
    generateModalOpen.value = false;
    await load();
    toast.add({
      title: "Timetable generated",
      description: "The complete candidate and venue allocation is ready for independent review.",
      color: "success",
    });
  } catch (error) {
    await showError("Timetable could not be generated", api.errorMessage(error));
  } finally {
    generating.value = false;
  }
}
async function move(
  run: ExamTimetableRunSummary,
  action: "review" | "approve" | "publish" | "reject",
) {
  const labels = {
    review: "Record independent review",
    approve: "Approve timetable",
    publish: "Publish candidate timetables",
    reject: "Reject timetable",
  };
  const descriptions = {
    review:
      "Confirm the clash report, candidate coverage, venue capacity, and allocation evidence.",
    approve:
      "Record examination board or delegated approval. A Sysadmin may approve their own timetable.",
    publish:
      "Release this immutable timetable to candidate views. The publisher must be a fourth independent actor.",
    reject: "Record why this generated timetable cannot proceed.",
  };
  const result = await Swal.fire({
    title: `${labels[action]}?`,
    text: descriptions[action],
    input: "textarea",
    inputLabel: "Workflow reason",
    inputPlaceholder: "Record the operational evidence for this decision.",
    icon: action === "reject" ? "warning" : "question",
    showCancelButton: true,
    confirmButtonText: labels[action],
    confirmButtonColor: action === "reject" ? "#b91c1c" : "#006633",
    inputValidator: (value) => (value.trim() ? undefined : "A workflow reason is required."),
  });
  if (!result.isConfirmed || !result.value?.trim()) return;
  actingRunId.value = run.id;
  try {
    await api.request(`/api/timetabling/runs/${run.id}/${action}`, {
      method: "POST",
      body: { reason: result.value.trim(), expectedVersion: run.version },
    });
    await load();
    toast.add({ title: `${labels[action]} completed`, color: "success" });
  } catch (error) {
    await showError(`${labels[action]} failed`, api.errorMessage(error));
  } finally {
    actingRunId.value = null;
  }
}
function statusColour(status: ExamTimetableStatus) {
  if (status === "PUBLISHED") return "success";
  if (status === "REJECTED") return "error";
  if (status === "APPROVED") return "primary";
  return "warning";
}
function timestamp(value: string) {
  return new Intl.DateTimeFormat("en-ZW", { dateStyle: "medium", timeStyle: "short" }).format(
    new Date(value),
  );
}

const { bindWorkflow } = useCompactRegisterAction();
bindWorkflow(
  "exam-timetable-runs",
  () => linkedRun.value,
  {
    review: (record) => move(record, "review"),
    approve: (record) => move(record, "approve"),
    publish: (record) => move(record, "publish"),
    reject: (record) => move(record, "reject"),
  },
  undefined,
);
</script>

<template>
  <UDashboardPanel>
    <template #header
      ><UDashboardNavbar title="Exam timetable control"
        ><template #leading><UDashboardSidebarCollapse /></template
        ><template #right
          ><UButton
            label="Generate timetable"
            icon="i-lucide-calendar-cog"
            @click="generateModalOpen = true" /><UButton
            label="Refresh"
            icon="i-lucide-refresh-cw"
            color="neutral"
            variant="outline"
            :loading="loading"
            @click="load" /></template></UDashboardNavbar
    ></template>
    <template #body
      ><div class="space-y-5 p-4 sm:p-6">
        <UAlert
          color="primary"
          variant="soft"
          icon="i-lucide-shield-check"
          title="Candidate-safe timetable governance"
          description="Generation is atomic: no partial schedule is retained when a Module lacks an approved requirement, clash-free slot, certified venue type, availability, or capacity. Review, approval, and publication require independent operators."
        />
        <section class="grid gap-3 sm:grid-cols-2 xl:grid-cols-4">
          <UCard :ui="{ body: 'p-4' }"
            ><p class="text-xs uppercase text-muted">Generation runs</p>
            <p class="mt-2 text-2xl font-semibold">{{ counts.total }}</p></UCard
          ><UCard :ui="{ body: 'p-4' }"
            ><p class="text-xs uppercase text-warning">Review queue</p>
            <p class="mt-2 text-2xl font-semibold">{{ counts.review }}</p></UCard
          ><UCard :ui="{ body: 'p-4' }"
            ><p class="text-xs uppercase text-primary">Awaiting publication</p>
            <p class="mt-2 text-2xl font-semibold">{{ counts.approved }}</p></UCard
          ><UCard :ui="{ body: 'p-4' }"
            ><p class="text-xs uppercase text-success">Published</p>
            <p class="mt-2 text-2xl font-semibold">{{ counts.published }}</p></UCard
          >
        </section>
        <UCard :ui="{ body: 'p-4' }"
          ><div class="max-w-56">
            <USelect
              v-model="statusFilter"
              :items="[
                { label: 'All statuses', value: 'ALL' },
                { label: 'Generated', value: 'GENERATED' },
                { label: 'Reviewed', value: 'REVIEWED' },
                { label: 'Approved', value: 'APPROVED' },
                { label: 'Published', value: 'PUBLISHED' },
                { label: 'Rejected', value: 'REJECTED' },
              ]"
            /></div
        ></UCard>
        <EmharePaginatedTable
          :key="JSON.stringify([periodScope, statusFilter])"
          :data="runs"
          :total-records="totalRecords"
          :load-page="loadPage"
          :loading="loading"
          :columns="[
            { accessorKey: 'runNumber', header: 'Timetable run' },
            { accessorKey: 'status', header: 'Status' },
          ]"
        >
          <template #status-cell="{ row: { original: run } }">
            <UBadge :label="run.status" :color="statusColour(run.status)" variant="subtle" />
          </template>
          <template #runNumber-cell="{ row: { original: run } }">
            <div class="space-y-4 whitespace-normal">
              <div class="flex flex-wrap items-start justify-between gap-3">
                <div>
                  <p class="font-mono text-xs text-primary">
                    <EmhareCompactRecordLink kind="exam-timetable-runs" :record-id="run.id">
                      {{ run.runNumber }}
                    </EmhareCompactRecordLink>
                  </p>
                  <h2 class="mt-1 text-lg font-semibold">
                    {{ run.sessionCode }} · {{ run.sessionName }}
                  </h2>
                  <p class="mt-1 text-sm text-muted">
                    Generated {{ timestamp(run.generatedAt) }} · deterministic policy
                    {{ run.generationPolicy.algorithm }}
                  </p>
                </div>
              </div>
              <div class="mt-4 grid gap-2 sm:grid-cols-2 xl:grid-cols-4">
                <div class="rounded-md border border-muted p-3">
                  <p class="text-xs text-muted">Candidates</p>
                  <p class="mt-1 text-xl font-semibold">{{ run.candidateCount }}</p>
                </div>
                <div class="rounded-md border border-muted p-3">
                  <p class="text-xs text-muted">Modules scheduled</p>
                  <p class="mt-1 text-xl font-semibold">
                    {{ run.timetableEntryCount }}/{{ run.moduleCount }}
                  </p>
                </div>
                <div class="rounded-md border border-muted p-3">
                  <p class="text-xs text-muted">Detected clashes</p>
                  <p
                    class="mt-1 text-xl font-semibold"
                    :class="run.conflictCount ? 'text-error' : 'text-success'"
                  >
                    {{ run.conflictCount }}
                  </p>
                </div>
                <div class="rounded-md border border-muted p-3">
                  <p class="text-xs text-muted">Optimistic version</p>
                  <p class="mt-1 text-xl font-semibold">{{ run.version }}</p>
                </div>
              </div>
              <UButton
                :label="expandedRunId === run.id ? 'Hide entries' : 'View entries'"
                variant="outline"
                @click="toggleEntries(run.id)"
              />
              <EmharePaginatedTable
                v-if="expandedRunId === run.id"
                :key="run.id"
                :data="entries"
                :total-records="entryTotal"
                :load-page="loadEntryPage"
                :columns="[
                  { accessorKey: 'moduleCode', header: 'Module' },
                  { accessorKey: 'candidateCount', header: 'Candidate count' },
                  { accessorKey: 'slotCode', header: 'Window' },
                  { accessorKey: 'venues', header: 'Venue allocation' },
                ]"
                ><template #moduleCode-cell="{ row: { original: entry } }">
                  <p class="font-medium">{{ entry.moduleCode }}</p>
                  <p class="text-xs text-muted">
                    <EmhareCompactRecordLink kind="exam-timetable-entries" :record-id="entry.id">
                      {{ entry.moduleName }}
                    </EmhareCompactRecordLink>
                  </p>
                </template>
                <template #slotCode-cell="{ row: { original: entry } }">
                  <p>{{ entry.slotCode }}</p>
                  <p class="text-xs text-muted">
                    {{ timestamp(entry.startsAt) }} – {{ timestamp(entry.endsAt) }}
                  </p>
                </template>
                <template #venues-cell="{ row: { original: entry } }">
                  <div class="flex flex-wrap gap-1">
                    <template v-for="venue in entry.venues" :key="venue.id"
                      ><EmhareCompactRecordLink
                        kind="exam-timetable-venue-allocations"
                        :record-id="venue.id"
                      >
                        <UBadge
                          :label="`${venue.venueCode} · ${venue.allocatedCapacity}`"
                          color="neutral"
                          variant="outline"
                        /> </EmhareCompactRecordLink
                    ></template>
                  </div>
                </template>
              </EmharePaginatedTable>
              <div
                class="mt-4 flex flex-wrap items-center justify-between gap-3 border-t border-muted pt-4"
              >
                <p class="text-xs text-muted">
                  Generator {{ run.generatedByUserId
                  }}<span v-if="run.reviewedByUserId"> · reviewer {{ run.reviewedByUserId }}</span
                  ><span v-if="run.approvedByUserId"> · approver {{ run.approvedByUserId }}</span
                  ><span v-if="run.publishedByUserId">
                    · publisher {{ run.publishedByUserId }}</span
                  >
                </p>
                <div class="flex flex-wrap gap-2">
                  <UButton
                    v-if="run.status === 'GENERATED'"
                    label="Review"
                    icon="i-lucide-search-check"
                    :loading="actingRunId === run.id"
                    @click="move(run, 'review')"
                  /><UButton
                    v-if="run.status === 'REVIEWED'"
                    label="Approve"
                    icon="i-lucide-badge-check"
                    :loading="actingRunId === run.id"
                    @click="move(run, 'approve')"
                  /><UButton
                    v-if="run.status === 'APPROVED'"
                    label="Publish"
                    icon="i-lucide-send"
                    :loading="actingRunId === run.id"
                    @click="move(run, 'publish')"
                  /><UButton
                    v-if="!['PUBLISHED', 'REJECTED'].includes(run.status)"
                    label="Reject"
                    icon="i-lucide-circle-x"
                    color="error"
                    variant="soft"
                    :loading="actingRunId === run.id"
                    @click="move(run, 'reject')"
                  />
                </div>
              </div></div
          ></template>
        </EmharePaginatedTable>
        <UAlert
          v-if="!loading && !runs.length"
          color="neutral"
          variant="soft"
          title="No timetable runs match"
          description="Generate a run only after the exam session, slots, Module requirements, venue capacity, and availability are approved."
        /></div
    ></template>
  </UDashboardPanel>
  <EmhareRecordDrawer
    v-model:open="generateModalOpen"
    title="Generate exam timetable"
    description="Choose an approved exam session. Generation uses all eligible confirmed registrations in its academic period."
    ><template #body
      ><div class="space-y-4">
        <UFormField label="Approved exam session" required
          ><EmhareRemoteSelect
            resource="approvedExamSessions"
            :params="periodScope"
            aria-label="Approved exam session"
            v-model="selectedSessionId"
            class="w-full"
            placeholder="Select session" /></UFormField
        ><UAlert
          color="info"
          variant="soft"
          title="All-or-nothing generation"
          description="If any Module cannot be placed without a candidate clash or complete certified venue capacity, the transaction is rolled back and no partial run is retained."
        /></div></template
    ><template #footer
      ><div class="flex w-full justify-end gap-2">
        <UButton
          label="Cancel"
          color="neutral"
          variant="outline"
          @click="generateModalOpen = false"
        /><EmhareGuidedActionButton
          label="Generate timetable"
          icon="i-lucide-calendar-cog"
          :loading="generating"
          guidance-title="Select an exam session"
          :guidance-instructions="
            selectedSessionId
              ? []
              : ['Select an approved exam session before generating its timetable.']
          "
          @click="generate"
        /></div></template
  ></EmhareRecordDrawer>
</template>
