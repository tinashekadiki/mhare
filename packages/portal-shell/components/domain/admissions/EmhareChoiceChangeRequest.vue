<script setup lang="ts">
// Author: Tinashe K
import { collectionQuery, collectionParams } from "../../../utils/register-page";
import type {
  AmendmentProgrammeOption,
  RankedProgrammePreference,
} from "../../../types/admissions";
import EmhareRankedProgrammePreferences from "./EmhareRankedProgrammePreferences.vue";
type Change = {
  id: string;
  original: RankedProgrammePreference[];
  requested: RankedProgrammePreference[];
  requestReason: string;
  outcome: string;
  decisionReason: string | null;
};
type CaseView = {
  canRequest: boolean;
  maximumChoices: number;
  options: AmendmentProgrammeOption[];
  current: RankedProgrammePreference[];
  history: Change[];
  totalElements: number;
};
const props = defineProps<{ applicationId: string; staff?: boolean }>();
const emit = defineEmits<{ saved: [] }>();
const api = useEmhareApi();
const { showError } = useEmhareConfirm();
const state = ref<CaseView | null>(null),
  busy = ref(false),
  editing = ref(false),
  reason = ref(""),
  selections = ref<RankedProgrammePreference[]>([]),
  requestId = ref("");
const path = computed(
  () => "/api/admissions/applications/" + props.applicationId + "/choice-changes",
);
const query = ref(collectionQuery("requestedAt"));
let generation = 0;
async function load() {
  const ticket = ++generation;
  const params = new URLSearchParams();
  for (const [key, value] of Object.entries(collectionParams(query.value)))
    if (value != null) params.set(key, String(value));
  try {
    const result = await api.request<CaseView>(
      path.value + (props.staff ? "/review" : "") + "?" + params,
    );
    if (ticket === generation) state.value = result;
  } catch (error) {
    if (ticket === generation)
      await showError("Choice changes could not be loaded", api.errorMessage(error));
  }
}
onMounted(load);
function edit() {
  selections.value = (state.value?.current ?? []).map((item) => ({
    ...item,
    entryOptionIds: [...item.entryOptionIds],
  }));
  reason.value = "";
  requestId.value = crypto.randomUUID();
  editing.value = true;
}
function preference(item: RankedProgrammePreference) {
  const option = state.value?.options.find((programme) => programme.id === item.programmeId);
  return [
    option?.name ?? item.programmeId,
    ...item.entryOptionIds.map(
      (id) => option?.entryOptions.find((entry) => entry.id === id)?.name ?? id,
    ),
  ].join(" · ");
}
async function save(change?: Change, approve?: boolean) {
  if (busy.value || reason.value.trim().length < 10) return;
  busy.value = true;
  try {
    await api.request(change ? path.value + "/" + change.id + "/decision" : path.value, {
      method: "POST",
      body: change
        ? { approved: approve, reason: reason.value.trim() }
        : { choices: selections.value, requestId: requestId.value, reason: reason.value.trim() },
    });
    editing.value = false;
    reason.value = "";
    await load();
    emit("saved");
  } catch (error) {
    await showError("Choice change could not be saved", api.errorMessage(error));
  } finally {
    busy.value = false;
  }
}
</script>
<template>
  <section
    v-if="
      state && (state.canRequest || state.history.length || query.search || query.status !== 'ALL')
    "
    class="space-y-3 rounded-lg border border-default bg-default p-4"
  >
    <h3 class="font-semibold">Programme choice changes</h3>
    <EmhareCollectionControls
      v-if="state.totalElements || query.search || query.status !== 'ALL'"
      label="choice changes"
      :total="state.totalElements"
      :query="query"
      :fields="{ status: 'Outcome', requestedAt: 'Requested', reason: 'Reason' }"
      :statuses="['PENDING', 'APPROVED', 'REJECTED']"
      @change="
        query = $event;
        load();
      "
    />
    <article
      v-for="change in state.history"
      :key="change.id"
      class="space-y-2 border-b border-default pb-3"
    >
      <p class="font-medium">{{ change.outcome }} · {{ change.requestReason }}</p>
      <p>Original preferences · {{ change.original.map(preference).join(" → ") }}</p>
      <p>Requested preferences · {{ change.requested.map(preference).join(" → ") }}</p>
      <p v-if="change.decisionReason">{{ change.decisionReason }}</p>
      <template v-if="staff && change.outcome === 'PENDING'">
        <EmhareFormField v-model="reason" label="Decision reason" type="textarea" />
        <UButton
          label="Approve choice change"
          :loading="busy"
          :disabled="reason.trim().length < 10"
          @click="save(change, true)"
        />
        <UButton
          label="Reject request"
          variant="outline"
          :loading="busy"
          :disabled="reason.trim().length < 10"
          @click="save(change, false)"
        />
      </template>
    </article>
    <UButton
      v-if="state.canRequest && !editing"
      label="Request a choice change"
      variant="outline"
      @click="edit"
    />
    <form v-if="editing" class="space-y-3" @submit.prevent="save()">
      <EmhareRankedProgrammePreferences
        v-model="selections"
        :options="state.options"
        :application-id="applicationId"
        :maximum="state.maximumChoices"
      />
      <EmhareFormField
        v-model="reason"
        label="Reason for changing programme choices"
        type="textarea"
      />
      <UButton
        type="submit"
        label="Send for review"
        :disabled="reason.trim().length < 10"
        :loading="busy"
      />
      <UButton type="button" label="Cancel" variant="ghost" @click="editing = false" />
    </form>
  </section>
</template>
