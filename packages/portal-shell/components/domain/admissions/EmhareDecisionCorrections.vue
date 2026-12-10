<script setup lang="ts">
// Author: Tinashe K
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
const pending = computed(() =>
  corrections.value.find(
    (row) =>
      row.state === "PENDING" ||
      row.state === "AWAITING_REGISTRY" ||
      row.state === "AWAITING_FINANCE",
  ),
);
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
    corrections.value = await api.request<Correction[]>(path.value);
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
  <section
    v-if="loaded && (mayRequest || corrections.length)"
    class="space-y-3 rounded-lg border border-default p-4"
  >
    <h3 class="font-semibold">Decision corrections</h3>
    <article
      v-for="item in corrections"
      :key="item.id"
      class="space-y-1 border-b border-default pb-2"
    >
      <p>
        {{ item.originalStatus }} ·
        {{ item.state === "AWAITING_REGISTRY" ? "Awaiting Registry decision" : item.state }}
      </p>
      <p>{{ item.evidence }}</p>
      <p v-if="item.requestedAt" class="text-sm text-muted">
        Requested {{ new Date(item.requestedAt).toLocaleString() }} · {{ item.requestedBy }}
      </p>
      <p v-if="item.decidedAt" class="text-sm text-muted">
        Decided {{ new Date(item.decidedAt).toLocaleString() }} · {{ item.decidedBy }}
      </p>
      <p v-if="item.registry">
        Registry · {{ item.registry.reason }} · {{ item.registry.recordId ?? item.registry.action }}
      </p>
      <p v-if="item.finance">
        Finance · {{ item.finance.reason }} · {{ item.finance.recordId ?? item.finance.action }}
      </p>
      <p v-if="item.decisionReason">{{ item.decisionReason }}</p>
    </article>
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
  </section>
</template>
