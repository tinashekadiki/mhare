<script setup lang="ts">
// Author: Tinashe K
import { requestRegisterPage } from "../../../utils/register-page";
type Acknowledgement = {
  action: string;
  reason: string;
  actor: string;
  confirmedAt: string;
  recordId: string | null;
};
type Correction = {
  registry?: Acknowledgement | null;
  finance?: Acknowledgement | null;
  requestedBy: string;
  decidedBy: string | null;
  id: string;
  originalStatus: string;
  state: string;
  evidence: string;
  requestedAt: string;
  decidedAt: string | null;
  decisionReason: string | null;
};
const props = defineProps<{
  applicationId: string;
  applicationStatus: string;
  canRequest: boolean;
  canDecide: boolean;
}>();
const emit = defineEmits<{ saved: [] }>();
const api = useEmhareApi();
const { showError, confirmAction } = useEmhareConfirm();
const path = computed(
  () => "/api/admissions/applications/" + props.applicationId + "/decision-corrections",
);
const corrections = ref<Correction[]>([]);
const loaded = ref(false),
  busy = ref(false),
  evidence = ref(""),
  decisionReason = ref(""),
  requestId = ref(crypto.randomUUID());
const pending = ref<Correction | null>(null);
const total = ref(0);
const columns = [
  { accessorKey: "originalStatus", header: "Original status" },
  { accessorKey: "state", header: "State" },
  { accessorKey: "evidence", header: "Evidence" },
  { accessorKey: "requestedAt", header: "Requested" },
  { accessorKey: "decidedAt", header: "Decided" },
  { accessorKey: "decisionReason", header: "Decision and outcomes" },
];
function loadPage(page: number, size: number, params: Record<string, string>) {
  return requestRegisterPage<Correction>(api, path.value, { page, size, ...params });
}
const mayRequest = computed(
  () =>
    props.canRequest &&
    !pending.value &&
    [
      "UNDER_REVIEW",
      "ELIGIBLE",
      "NOT_ELIGIBLE",
      "UNDER_ACADEMIC_REVIEW",
      "ADMITTED",
      "REJECTED",
      "OFFERED",
      "ACCEPTED",
      "DECLINED",
      "CONVERTED",
    ].includes(props.applicationStatus),
);
async function load() {
  try {
    const history = await api.request<{
      items: Correction[];
      totalElements: number;
      pending: Correction | null;
    }>(path.value + "?page=0&size=25");
    corrections.value = history.items;
    total.value = history.totalElements;
    pending.value = history.pending;
    loaded.value = true;
  } catch (error) {
    await showError("Could not load decision corrections", api.errorMessage(error));
  }
}
onMounted(load);
async function record(approve?: boolean) {
  if (busy.value) return;
  const decision = approve !== undefined;
  const reason = (decision ? decisionReason.value : evidence.value).trim();
  if (
    reason.length < 10 ||
    (decision ? !props.canDecide || pending.value?.state !== "PENDING" : !mayRequest.value)
  )
    return;
  busy.value = true;
  try {
    if (
      decision &&
      !(await confirmAction({
        title: approve ? "Approve decision correction?" : "Reject decision correction?",
        text: reason,
        confirmButtonText: approve ? "Approve correction" : "Reject correction",
      }))
    )
      return;
    await api.request(decision ? path.value + "/" + pending.value!.id + "/decision" : path.value, {
      method: "POST",
      body: decision ? { approve, reason } : { requestId: requestId.value, evidence: reason },
    });
    evidence.value = "";
    decisionReason.value = "";
    requestId.value = crypto.randomUUID();
    await load();
    emit("saved");
  } catch (error) {
    await showError("Decision correction could not be saved", api.errorMessage(error));
  } finally {
    busy.value = false;
  }
}
</script>
<template>
  <details
    :open="Boolean(pending)"
    v-if="loaded && (mayRequest || total || pending)"
    class="space-y-3 rounded-lg border border-muted bg-default p-3"
  >
    <summary class="cursor-pointer text-sm font-semibold text-highlighted">
      Decision corrections<span v-if="total" class="ml-2 text-xs text-muted">{{ total }}</span>
    </summary>
    <EmharePaginatedTable
      report="decisionCorrections"
      :report-filters="{ recordId: props.applicationId }"
      v-if="total"
      :columns="columns"
      :data="corrections"
      :load-page="loadPage"
      :total-records="total"
    >
      <template #state-cell="{ row: { original: item } }">
        {{ item.state === "AWAITING_REGISTRY" ? "Awaiting Registry decision" : item.state }}
      </template>
      <template #requestedAt-cell="{ row: { original: item } }"
        ><span v-if="item.requestedAt"
          >{{ new Date(item.requestedAt).toLocaleString() }} · {{ item.requestedBy }}</span
        ></template
      >
      <template #decidedAt-cell="{ row: { original: item } }"
        ><span v-if="item.decidedAt"
          >{{ new Date(item.decidedAt).toLocaleString() }} · {{ item.decidedBy }}</span
        ></template
      >
      <template #decisionReason-cell="{ row: { original: item } }">
        <p v-if="item.registry">
          Registry · {{ item.registry.reason }} ·
          {{ item.registry.recordId ?? item.registry.action }}
        </p>
        <p v-if="item.finance">
          Finance · {{ item.finance.reason }} · {{ item.finance.recordId ?? item.finance.action }}
        </p>
        <p v-if="item.decisionReason">{{ item.decisionReason }}</p>
      </template></EmharePaginatedTable
    >
    <form v-if="mayRequest" class="space-y-2" @submit.prevent="record()">
      <EmhareFormField
        v-model="evidence"
        label="Evidence for correcting the original decision"
        type="textarea"
        :maxlength="1000"
      />
      <UButton
        label="Request correction"
        type="submit"
        :loading="busy"
        :disabled="busy || evidence.trim().length < 10"
      />
    </form>
    <div v-if="canDecide && pending?.state === 'PENDING'" class="space-y-2">
      <p>Pending request · {{ pending.originalStatus }} · {{ pending.evidence }}</p>
      <EmhareFormField
        v-model="decisionReason"
        label="Correction decision reason"
        type="textarea"
        :maxlength="1000"
      />
      <UButton
        label="Approve correction"
        :loading="busy"
        :disabled="busy || decisionReason.trim().length < 10"
        @click="record(true)"
      />
      <UButton
        label="Reject correction"
        variant="outline"
        :disabled="busy || decisionReason.trim().length < 10"
        @click="record(false)"
      />
    </div>
  </details>
</template>
