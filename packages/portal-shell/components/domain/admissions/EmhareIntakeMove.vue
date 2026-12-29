<script setup lang="ts">
// Author: Tinashe K
import { requestRegisterPage } from "../../../utils/register-page";
type Case = { applicationId: string; intakeId: string; applicationNumber: string };
type Outcome = {
  applicationId: string;
  movement: { movementId: string } | null;
  problem: string | null;
};
const props = defineProps<{ cases: Case[]; applicantName?: string }>();
const emit = defineEmits<{ saved: [] }>();
const api = useEmhareApi(),
  { confirmAction, showError } = useEmhareConfirm();
const scope = computed(() => ({
  openForApplications: true,
  excludeId: props.cases.every((row) => row.intakeId === props.cases[0]?.intakeId)
    ? props.cases[0]?.intakeId
    : undefined,
}));
const available = ref(false),
  destination = ref(""),
  reason = ref(""),
  open = ref(false),
  busy = ref(false);
const outcomes = ref<{ label: string; detail: string }[]>([]);
let requests = new Map<string, string>();
async function edit() {
  if (busy.value) return;
  busy.value = true;
  try {
    const intakes = await requestRegisterPage(api, "intakes", { ...scope.value, size: 1 }, true);
    available.value = intakes.totalElements > 0;
    destination.value = "";
    reason.value = "";
    requests = new Map();
    outcomes.value = [];
    open.value = true;
  } catch (error) {
    await showError("Could not load available intakes", api.errorMessage(error));
  } finally {
    busy.value = false;
  }
}
async function move() {
  const selected = props.cases.slice();
  if (busy.value || !destination.value || !selected.length || reason.value.trim().length < 10)
    return;
  busy.value = true;
  try {
    if (
      !(await confirmAction({
        title: "Move the selected applications?",
        text: props.applicantName ?? selected.map((item) => item.applicationNumber).join(", "),
        confirmButtonText: "Move applications",
      }))
    )
      return;
    const body = {
      destination: destination.value,
      reason: reason.value.trim(),
      cases: selected.map((row) => {
        const key = JSON.stringify([
          row.applicationId,
          row.intakeId,
          destination.value,
          reason.value.trim(),
        ]);
        const requestId = requests.get(key) ?? crypto.randomUUID();
        requests.set(key, requestId);
        return { applicationId: row.applicationId, origin: row.intakeId, requestId };
      }),
    };
    const results = await api.request<Outcome[]>("/api/admissions/intake-moves", {
      method: "POST",
      body,
    });
    outcomes.value = results.map((row) => ({
      label:
        selected.find((item) => item.applicationId === row.applicationId)?.applicationNumber ??
        row.applicationId,
      detail: row.problem ?? "Moved. The applicant can select programmes and submit again.",
    }));
    open.value = false;
    if (results.some((row) => row.movement)) emit("saved");
  } catch (error) {
    await showError("Could not confirm intake moves", api.errorMessage(error));
  } finally {
    busy.value = false;
  }
}
</script>
<template>
  <section class="space-y-2">
    <UButton
      v-if="!open && cases.length"
      label="Move to another intake"
      variant="outline"
      :loading="busy"
      @click="edit"
    />
    <form
      v-if="open"
      class="max-w-xl space-y-3 rounded-lg border border-default p-4"
      @submit.prevent="move"
    >
      <h3 class="font-semibold">
        Move {{ cases.length }} {{ cases.length === 1 ? "application" : "applications" }}
      </h3>
      <p v-if="!applicantName" class="text-sm">
        {{ cases.map((row) => row.applicationNumber).join(", ") }}
      </p>
      <UFormField label="Destination intake"
        ><EmhareRemoteSelect
          resource="intakes"
          :params="scope"
          role="combobox"
          aria-label="Destination intake"
          v-model="destination"
          placeholder="Select an open intake"
      /></UFormField>
      <EmhareFormField
        v-model="reason"
        type="textarea"
        label="Authority and reason for the move"
        :maxlength="1000"
      />
      <p v-if="!available">There is no other open intake.</p>
      <UButton
        type="submit"
        label="Review move"
        :loading="busy"
        :disabled="!cases.length || !destination || reason.trim().length < 10"
      />
      <UButton type="button" label="Cancel" variant="ghost" @click="open = false" />
    </form>
    <ul v-if="outcomes.length" aria-live="polite">
      <li v-for="row in outcomes" :key="row.label">
        <template v-if="!applicantName">{{ row.label }} · </template>{{ row.detail }}
      </li>
    </ul>
  </section>
</template>
