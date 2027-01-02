<script setup lang="ts">
// Author: Tinashe K
import EmhareRowAction from "../../actions/EmhareRowAction.vue";
import { requestRegisterPage } from "../../../utils/register-page";
type Case = {
  id: string;
  applicationNumber: string;
  originalStatus: string;
  evidence: string;
  decisionReason: string;
  registryAction: string | null;
};
const props = defineProps<{ owner: "registry" | "finance"; showHeading?: boolean }>();
const api = useEmhareApi(),
  { confirmAction, showError } = useEmhareConfirm();
const cases = ref<Case[]>([]),
  total = ref(0),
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
const columns = computed(() => [
  { accessorKey: "applicationNumber", header: "Application" },
  { accessorKey: "originalStatus", header: "Original status" },
  { accessorKey: "evidence", header: "Evidence" },
  { accessorKey: "decisionReason", header: "Decision reason" },
  ...(props.owner === "finance"
    ? [{ accessorKey: "registryAction", header: "Registry outcome" }]
    : []),
  { id: "actions", header: "Actions", enableSorting: false, enableColumnFilter: false },
]);
function loadPage(page: number, size: number, params: Record<string, string>) {
  return requestRegisterPage<Case>(api, path.value, { page, size, ...params });
}
async function load() {
  try {
    const result = await loadPage(0, 25, {});
    cases.value = result.items;
    total.value = result.totalElements;
    current.value = null;
  } catch (cause) {
    await showError("Could not load correction reviews", api.errorMessage(cause));
  }
}
onMounted(load);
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
    current.value = null;
    await load();
  } catch (error) {
    await showError("The outcome could not be confirmed", api.errorMessage(error));
  } finally {
    busy.value = false;
  }
}
</script>
<template>
  <section class="space-y-4">
    <h2 v-if="showHeading" class="font-semibold">
      {{ owner === "registry" ? "Registry" : "Finance" }} review
    </h2>
    <EmharePaginatedTable
      :report="props.owner === 'registry' ? 'registryCorrections' : 'financeCorrections'"
      class="rounded-lg border border-default"
      :columns="columns"
      :data="cases"
      :load-page="loadPage"
      :total-records="total"
    >
      <template #empty>No cases awaiting review on this page.</template>
      <template #applicationNumber-cell="{ row: { original: item } }">
        <EmhareCompactRecordLink
          :kind="owner === 'registry' ? 'registry-corrections' : 'finance-corrections'"
          :record-id="item.id"
          >{{ item.applicationNumber }}</EmhareCompactRecordLink
        >
      </template>
      <template #registryAction-cell="{ row: { original: item } }">{{
        item.registryAction?.replaceAll("_", " ").toLowerCase()
      }}</template>
      <template #actions-cell="{ row: { original: item } }"
        ><EmhareRowAction
          icon="i-lucide-file-pen-line"
          label="Review outcome"
          :disabled="busy || current?.id === item.id"
          @click="review(item)"
      /></template>
    </EmharePaginatedTable>
    <form v-if="current" class="space-y-3 max-w-xl" @submit.prevent="save">
      <h3 class="font-semibold">{{ current.applicationNumber }} · {{ current.originalStatus }}</h3>
      <p>{{ current.evidence }}</p>
      <p>{{ current.decisionReason }}</p>
      <p v-if="current.registryAction">
        Registry outcome · {{ current.registryAction.replaceAll("_", " ").toLowerCase() }}
      </p>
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
      <UButton
        type="button"
        label="Cancel"
        :disabled="busy"
        variant="ghost"
        @click="current = null"
      />
    </form>
  </section>
</template>
