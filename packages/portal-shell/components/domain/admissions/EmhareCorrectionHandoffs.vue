<script setup lang="ts">
// Author: Tinashe K
type Case = {
  id: string;
  applicationNumber: string;
  originalStatus: string;
  evidence: string;
  decisionReason: string;
  registryAction: string | null;
};
const props = defineProps<{ owner: "registry" | "finance" }>();
const api = useEmhareApi(),
  { confirmAction, showError } = useEmhareConfirm();
const cases = ref<Case[]>([]),
  page = ref(0),
  busy = ref(false),
  current = ref<Case | null>(null),
  action = ref(""),
  recordId = ref(""),
  reason = ref("");
const path = computed(() => "/api/admissions/correction-handoffs/" + props.owner);
const actions = computed(() => [
  { label: "No change required", value: "NO_CHANGE" },
  ...(props.owner === "registry"
    ? [
        { label: "Applied programme transfer", value: "PROGRAMME_TRANSFER" },
        { label: "Applied registration amendment", value: "REGISTRATION_AMENDMENT" },
        { label: "Applied student status change", value: "LIFECYCLE_CHANGE" },
      ]
    : [
        { label: "Posted credit note", value: "CREDIT_NOTE" },
        { label: "Posted payment reversal", value: "PAYMENT_REVERSAL" },
      ]),
]);
const canConfirm = computed(
  () =>
    !!current.value &&
    !!action.value &&
    reason.value.trim().length >= 10 &&
    (action.value === "NO_CHANGE" ||
      /^[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i.test(recordId.value.trim())),
);
async function load(next: number) {
  try {
    const result = await api.request<Case[]>(path.value + "?page=" + next);
    cases.value = result;
    page.value = next;
    current.value = null;
  } catch (cause) {
    await showError("Could not load correction reviews", api.errorMessage(cause));
  }
}
onMounted(() => load(0));
function review(row: Case) {
  current.value = row;
  action.value = "";
  recordId.value = "";
  reason.value = "";
}
async function save() {
  if (busy.value || !canConfirm.value || !current.value) return;
  busy.value = true;
  try {
    if (
      !(await confirmAction({
        title: "Confirm the recorded outcome?",
        text: current.value.applicationNumber + " · " + reason.value.trim(),
        confirmButtonText: "Confirm outcome",
      }))
    )
      return;
    await api.request(path.value + "/" + current.value.id, {
      method: "POST",
      body: {
        action: action.value,
        recordId: action.value === "NO_CHANGE" ? null : recordId.value.trim(),
        reason: reason.value.trim(),
      },
    });
    await load(page.value);
  } catch (error) {
    await showError("The outcome could not be confirmed", api.errorMessage(error));
  } finally {
    busy.value = false;
  }
}
</script>
<template>
  <section class="space-y-4">
    <h2 class="text-lg font-semibold">
      {{ owner === "registry" ? "Registry" : "Finance" }} review
    </h2>
    <p v-if="!cases.length">No cases awaiting review on this page.</p>
    <article
      v-for="row in cases"
      :key="row.id"
      class="rounded-lg border border-default p-4 space-y-2"
    >
      <h3 class="font-semibold">
        <EmhareCompactRecordLink
          :kind="owner === 'registry' ? 'registry-corrections' : 'finance-corrections'"
          :record-id="row.id"
        >
          {{ row.applicationNumber }} · {{ row.originalStatus }}
        </EmhareCompactRecordLink>
      </h3>
      <p>{{ row.evidence }}</p>
      <p>{{ row.decisionReason }}</p>
      <p v-if="row.registryAction">
        Registry outcome · {{ row.registryAction.replaceAll("_", " ").toLowerCase() }}
      </p>
      <UButton
        v-if="current?.id !== row.id"
        label="Review outcome"
        variant="outline"
        @click="review(row)"
      />
      <form v-else class="space-y-3 max-w-xl" @submit.prevent="save">
        <UFormField label="Recorded outcome"
          ><USelect v-model="action" :items="actions" placeholder="Choose an outcome"
        /></UFormField>
        <EmhareFormField
          v-if="action && action !== 'NO_CHANGE'"
          v-model="recordId"
          label="ID of the applied or posted record"
        />
        <EmhareFormField
          v-model="reason"
          label="Evidence checked and reason"
          type="textarea"
          :maxlength="1000"
        />
        <UButton
          type="submit"
          label="Confirm outcome"
          :loading="busy"
          :disabled="!canConfirm || busy"
        />
        <UButton type="button" label="Cancel" variant="ghost" @click="current = null" />
      </form>
    </article>
    <UButton v-if="page > 0" label="Previous" variant="ghost" @click="load(page - 1)" />
    <UButton v-if="cases.length === 25" label="Next" variant="ghost" @click="load(page + 1)" />
  </section>
</template>
