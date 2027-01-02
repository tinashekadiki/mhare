<script setup lang="ts">
import EmhareCollectionControls from "@emhare/portal-shell/components/tables/EmhareCollectionControls.vue";
import { useAssessmentRegister } from "@emhare/portal-shell/composables/useAssessmentRegister";
import Swal from "sweetalert2";
import type { MarkAmendmentSummary } from "@emhare/portal-shell/types/assessment";
definePageMeta({ layout: "dashboard" });
const api = useEmhareApi();
const toast = useToast();
const { showError } = useEmhareConfirm();
const amendments = ref<MarkAmendmentSummary[]>([]);
const queue = useAssessmentRegister(
  api,
  "/api/assessment-results/registers/amendments",
  amendments,
  "requestedAt",
  undefined,
  "mark-amendments",
);
const { query, total, count } = queue;
const loading = ref(false);
const activeId = ref<string | null>(null);

onMounted(loadQueue);
async function loadQueue() {
  loading.value = true;
  try {
    await queue.load();
  } catch (error) {
    await showError("Amendment queue could not be loaded", api.errorMessage(error));
  } finally {
    loading.value = false;
  }
}
async function decide(item: MarkAmendmentSummary, action: "approve" | "reject") {
  const result = await Swal.fire({
    title: action === "approve" ? "Approve mark amendment?" : "Reject mark amendment?",
    text:
      action === "approve"
        ? "Approval creates a new submitted revision and supersedes the original evidence."
        : "The original submitted score remains authoritative.",
    icon: action === "approve" ? "question" : "warning",
    input: "textarea",
    inputLabel: "Decision reason",
    inputPlaceholder: "Record the independent evidence reviewed.",
    showCancelButton: true,
    confirmButtonText: action === "approve" ? "Approve amendment" : "Reject amendment",
    confirmButtonColor: action === "approve" ? "#006633" : "#b42318",
    inputValidator: (value) => (value.trim() ? undefined : "A decision reason is required."),
  });
  if (!result.isConfirmed || !result.value?.trim()) return;
  activeId.value = item.id;
  try {
    await api.request(`/api/assessment-results/amendments/${item.id}/${action}`, {
      method: "POST",
      body: { expectedVersion: item.version, reason: result.value.trim() },
    });
    await loadQueue();
    toast.add({
      title: `Amendment ${action === "approve" ? "approved" : "rejected"}`,
      description:
        action === "approve"
          ? "A replacement mark revision is now authoritative."
          : "The original submitted mark remains unchanged.",
      color: action === "approve" ? "success" : "warning",
    });
  } catch (error) {
    await showError("Amendment decision could not be recorded", api.errorMessage(error));
  } finally {
    activeId.value = null;
  }
}

const { bindWorkflow } = useCompactRegisterAction();
bindWorkflow(
  "mark-amendments",
  queue.records,
  {
    approve: (record) => decide(record, "approve"),
    reject: (record) => decide(record, "reject"),
  },
  undefined,
);
</script>
<template>
  <UDashboardPanel
    ><template #header
      ><UDashboardNavbar title="Mark amendment review"
        ><template #right
          ><UButton
            label="Refresh"
            icon="i-lucide-refresh-cw"
            color="neutral"
            variant="outline"
            :loading="loading"
            @click="loadQueue" /></template></UDashboardNavbar></template
    ><template #body
      ><div class="min-w-0 space-y-3">
        <dl class="emhare-register-counts">
          <div>
            <dt>All requests</dt>
            <dd>{{ count("total") }}</dd>
          </div>
          <div>
            <dt>Awaiting decision</dt>
            <dd>{{ count("requested") }}</dd>
          </div>
          <div>
            <dt>Approved</dt>
            <dd>{{ count("approved") }}</dd>
          </div>
        </dl>
        <EmhareCollectionControls
          label="amendments"
          :total="total"
          :query="query"
          :fields="{
            requestedAt: 'requested at',
            reason: 'reason',
            proposedScore: 'proposed score',
            status: 'status',
          }"
          :statuses="['REQUESTED', 'APPROVED', 'REJECTED']"
          @change="
            query = $event;
            loadQueue();
          "
          v-slot="{ table }"
          ><UCard :ui="{ body: 'p-0' }"
            ><EmharePaginatedTable
              v-bind="table"
              report="markAmendments"
              :loading="loading"
              :data="amendments"
              :columns="[
                { accessorKey: 'requestedAt', header: 'Requested' },
                { accessorKey: 'proposedScore', header: 'Mark' },
                { accessorKey: 'reason', header: 'Reason' },
                { accessorKey: 'status', header: 'Status' },
                { id: 'actions', header: 'Decision' },
              ]"
              sticky
              ><template #status-cell="{ row: { original: item } }"
                ><UBadge
                  :label="item.status"
                  :color="
                    item.status === 'APPROVED'
                      ? 'success'
                      : item.status === 'REJECTED'
                        ? 'error'
                        : 'warning'
                  "
                  variant="subtle"
              /></template>
              <template #requestedAt-cell="{ row: { original: item } }">{{
                new Date(item.requestedAt).toLocaleString()
              }}</template>
              <template #proposedScore-cell="{ row: { original: item } }"
                ><EmhareCompactRecordLink kind="mark-amendments" :record-id="item.id">
                  {{ item.originalScore }} → {{ item.proposedScore }}
                </EmhareCompactRecordLink></template
              >
              <template #actions-cell="{ row: { original: item } }"
                ><div v-if="item.status === 'REQUESTED'" class="flex justify-end gap-2">
                  <UButton
                    label="Reject"
                    color="error"
                    variant="soft"
                    :loading="activeId === item.id"
                    @click="decide(item, 'reject')"
                  /><UButton
                    label="Approve new revision"
                    icon="i-lucide-badge-check"
                    :loading="activeId === item.id"
                    @click="decide(item, 'approve')"
                  />
                </div>
                <p v-else-if="item.decisionReason" class="mt-3 rounded-md bg-elevated p-3 text-sm">
                  <span class="font-medium">Decision:</span>
                  {{ item.decisionReason }}
                </p></template
              >
            </EmharePaginatedTable></UCard
          ></EmhareCollectionControls
        >

        <UAlert
          v-if="!loading && !amendments.length"
          color="neutral"
          variant="soft"
          title="No amendment requests"
          description="Submitted marks requiring correction will appear here."
        /></div></template
  ></UDashboardPanel>
</template>
