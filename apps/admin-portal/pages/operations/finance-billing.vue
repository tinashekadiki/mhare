<script setup lang="ts">
import { useFinanceRegister } from "@emhare/portal-shell/composables/useFinanceRegister";
import EmhareFinanceCollection from "@emhare/portal-shell/components/domain/finance/EmhareFinanceCollection.vue";
import EmhareFinanceSelect from "@emhare/portal-shell/components/domain/finance/EmhareFinanceSelect.vue";
import Swal from "sweetalert2";
import type {
  FinanceBillingEventSummary,
  FinanceBillingPolicySummary,
  FinanceBillingRegister,
} from "@emhare/portal-shell/types/finance";

definePageMeta({ layout: "dashboard" });
const api = useEmhareApi();
const toast = useToast();
const { showError } = useEmhareConfirm();
const events = useFinanceRegister<FinanceBillingEventSummary>("billingEvents", "billing-events");
const policies = useFinanceRegister<FinanceBillingPolicySummary>(
  "billingPolicies",
  "billing-policies",
);
const invoices = useFinanceRegister<FinanceBillingRegister["invoices"][number]>("invoices");
const loading = ref(false);
const operatingId = ref<string | null>(null);
const activeDataset = ref("events");
const selectedEvents = ref<FinanceBillingEventSummary[]>([]);
const selectedEventIds = computed(() => selectedEvents.value.map((event) => event.id));
const policyModalOpen = ref(false);
const invoiceModalOpen = ref(false);
const policyForm = reactive({
  code: "",
  name: "",
  sourceEventType: "student-records.registration-confirmed.v1",
  feeCatalogueId: "",
  lineBasis: "REGISTRATION",
  quantityBasis: "FIXED",
  fixedQuantity: 1,
  effectiveFrom: "",
  effectiveUntil: "",
});
const invoiceForm = reactive({ invoiceDate: today(), dueDate: today(30), postingReason: "" });
const counts = computed(() => ({
  pending: events.counts.pending ?? 0,
  approved: events.counts.approved ?? 0,
  invoiced: events.counts.invoiced ?? 0,
  invoices: invoices.total,
  activePolicies: policies.counts.active ?? 0,
}));
const selectionCompatible = computed(
  () =>
    !selectedEvents.value.length ||
    selectedEvents.value.every(
      (item) =>
        item.studentFinanceAccountId === selectedEvents.value[0]?.studentFinanceAccountId &&
        item.transactionCurrencyCode === selectedEvents.value[0]?.transactionCurrencyCode,
    ),
);
const selectedTotal = computed(() =>
  selectedEvents.value.reduce((sum, item) => sum + item.transactionAmount, 0),
);

const lineBasisItems = [
  { label: "One charge per registration", value: "REGISTRATION" },
  { label: "One charge per registered Module", value: "REGISTERED_MODULE" },
];
const quantityBasisItems = [
  { label: "Fixed quantity", value: "FIXED" },
  { label: "Module credit value", value: "MODULE_CREDIT" },
];
const datasets = computed(() => [
  {
    label: "Billing events",
    value: "events",
    icon: "i-lucide-receipt-text",
    badge: events.total,
  },
  {
    label: "Billing policies",
    value: "policies",
    icon: "i-lucide-git-branch",
    badge: policies.total,
  },
  {
    label: "Invoices",
    value: "invoices",
    icon: "i-lucide-file-check-2",
    badge: invoices.total,
  },
]);

onMounted(load);
async function load() {
  loading.value = true;
  try {
    await Promise.all([events.refresh(), policies.refresh(), invoices.refresh()]);
    selectedEvents.value = [];
  } catch (error) {
    await showError("Billing workspace could not be loaded", api.errorMessage(error));
  } finally {
    loading.value = false;
  }
}
async function decideEvent(event: FinanceBillingEventSummary, action: "approve" | "reject") {
  const approving = action === "approve";
  const result = await Swal.fire({
    title: approving ? "Approve billing event?" : "Reject billing event?",
    text: approving
      ? "Confirm the authoritative source, student account, approved price, quantity, and USD base amount."
      : "The source evidence remains immutable. A corrected source line must create a new event.",
    input: "textarea",
    inputLabel: approving ? "Independent approval evidence" : "Rejection reason",
    showCancelButton: true,
    confirmButtonText: approving ? "Approve charge" : "Reject charge",
    confirmButtonColor: approving ? "#006633" : "#b42318",
    inputValidator: (value) => (value.trim() ? undefined : "A complete reason is required."),
  });
  if (!result.isConfirmed || !result.value?.trim()) return;
  await perform(
    event.id,
    () =>
      api.request(`/api/finance/billing/events/${event.id}/${action}`, {
        method: "POST",
        body: { reason: result.value.trim(), expectedVersion: event.version },
      }),
    approving ? "Billing event approved" : "Billing event rejected",
  );
}
function toggleEvent(event: FinanceBillingEventSummary) {
  selectedEvents.value = selectedEventIds.value.includes(event.id)
    ? selectedEvents.value.filter((row) => row.id !== event.id)
    : [...selectedEvents.value, event];
}
function openInvoice() {
  if (!selectedEvents.value.length || !selectionCompatible.value) return;
  Object.assign(invoiceForm, { invoiceDate: today(), dueDate: today(30), postingReason: "" });
  invoiceModalOpen.value = true;
}
async function postInvoice() {
  if (!selectedEvents.value.length || !invoiceForm.postingReason.trim()) return;
  operatingId.value = "invoice";
  try {
    await api.request("/api/finance/billing/invoices", {
      method: "POST",
      body: {
        billingEventIds: selectedEventIds.value,
        invoiceDate: invoiceForm.invoiceDate,
        dueDate: invoiceForm.dueDate,
        postingReason: invoiceForm.postingReason.trim(),
      },
    });
    invoiceModalOpen.value = false;
    selectedEvents.value = [];
    await load();
    toast.add({
      title: "Invoice posted",
      description: "Approved charge evidence was copied into an immutable receivable document.",
      color: "success",
    });
  } catch (error) {
    await showError("Invoice could not be posted", api.errorMessage(error));
  } finally {
    operatingId.value = null;
  }
}
async function openPolicy() {
  Object.assign(policyForm, {
    code: "",
    name: "",
    sourceEventType: "student-records.registration-confirmed.v1",
    feeCatalogueId: "",
    lineBasis: "REGISTRATION",
    quantityBasis: "FIXED",
    fixedQuantity: 1,
    effectiveFrom: "",
    effectiveUntil: "",
  });
  policyModalOpen.value = true;
  try {
    const { items } = await api.request<{ items: { id: string }[] }>(
      "/api/finance/registers/catalogues?page=0&size=1&status=ACTIVE&lookup=true",
    );
    if (!policyForm.feeCatalogueId) policyForm.feeCatalogueId = items[0]?.id ?? "";
  } catch (error) {
    await showError("Fee definitions could not be loaded", api.errorMessage(error));
  }
}
async function createPolicy() {
  if (
    !policyForm.code.trim() ||
    !policyForm.name.trim() ||
    !policyForm.feeCatalogueId ||
    !policyForm.effectiveFrom
  )
    return;
  operatingId.value = "policy";
  try {
    await api.request("/api/finance/billing/policies", {
      method: "POST",
      body: {
        ...policyForm,
        code: policyForm.code.trim(),
        name: policyForm.name.trim(),
        fixedQuantity: policyForm.quantityBasis === "FIXED" ? policyForm.fixedQuantity : null,
        effectiveFrom: new Date(policyForm.effectiveFrom).toISOString(),
        effectiveUntil: policyForm.effectiveUntil
          ? new Date(policyForm.effectiveUntil).toISOString()
          : null,
      },
    });
    policyModalOpen.value = false;
    await load();
    toast.add({ title: "Draft billing policy created", color: "success" });
  } catch (error) {
    await showError("Billing policy could not be created", api.errorMessage(error));
  } finally {
    operatingId.value = null;
  }
}
async function movePolicy(policy: FinanceBillingPolicySummary, action: "activate" | "retire") {
  const result = await Swal.fire({
    title: action === "activate" ? "Activate billing policy?" : "Retire billing policy?",
    text:
      action === "activate"
        ? "Confirm the source event, line basis, quantity basis, fee definition, and effective dates."
        : "New source events will stop selecting this version; prior charges remain unchanged.",
    input: "textarea",
    inputLabel: action === "activate" ? "Independent activation evidence" : "Retirement reason",
    showCancelButton: true,
    confirmButtonText: action === "activate" ? "Activate policy" : "Retire policy",
    confirmButtonColor: "#006633",
    inputValidator: (value) => (value.trim() ? undefined : "A complete reason is required."),
  });
  if (!result.isConfirmed || !result.value?.trim()) return;
  await perform(
    policy.id,
    () =>
      api.request(`/api/finance/billing/policies/${policy.id}/${action}`, {
        method: "POST",
        body: { reason: result.value.trim(), expectedVersion: policy.version },
      }),
    action === "activate" ? "Billing policy activated" : "Billing policy retired",
  );
}
async function perform(id: string, action: () => Promise<unknown>, title: string) {
  operatingId.value = id;
  try {
    await action();
    await load();
    toast.add({ title, color: "success" });
  } catch (error) {
    await showError("Billing operation could not be completed", api.errorMessage(error));
  } finally {
    operatingId.value = null;
  }
}
function today(offset = 0) {
  const value = new Date();
  value.setDate(value.getDate() + offset);
  return value.toISOString().slice(0, 10);
}
function money(value: number, currency = "USD") {
  return new Intl.NumberFormat("en-ZW", { style: "currency", currency }).format(value);
}
function date(value: string) {
  return new Intl.DateTimeFormat("en-ZW", { dateStyle: "medium" }).format(new Date(value));
}
function title(value: string) {
  return value
    .toLowerCase()
    .split("_")
    .map((word) => word.charAt(0).toUpperCase() + word.slice(1))
    .join(" ");
}
function statusColour(status: string) {
  return ["APPROVED", "INVOICED", "ACTIVE", "POSTED"].includes(status)
    ? "success"
    : status.includes("PENDING") || status === "DRAFT"
      ? "warning"
      : status === "REJECTED"
        ? "error"
        : "neutral";
}

const { bindWorkflow } = useCompactRegisterAction();
bindWorkflow(
  "billing-events",
  () => events.action,
  {
    approve: (record) => decideEvent(record, "approve"),
    reject: (record) => decideEvent(record, "reject"),
    "prepare-invoice": (record) => {
      selectedEvents.value = [record];
      openInvoice();
    },
  },
  undefined,
  () => {
    activeDataset.value = "events";
  },
);
bindWorkflow(
  "billing-policies",
  () => policies.action,
  {
    activate: (record) => movePolicy(record, "activate"),
    retire: (record) => movePolicy(record, "retire"),
  },
  undefined,
  () => {
    activeDataset.value = "policies";
  },
);
</script>

<template>
  <UDashboardPanel>
    <template #header
      ><UDashboardNavbar title="Billing and invoice control"
        ><template #leading><UDashboardSidebarCollapse /></template
        ><template #right
          ><UButton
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
          icon="i-lucide-receipt-text"
          title="Approved charges become immutable invoices"
          description="Registration and other authoritative events are priced by Finance-owned policies. Each charge needs approval before a posting operator can assemble the invoice."
        />
        <section class="grid gap-3 sm:grid-cols-2 xl:grid-cols-5">
          <UCard
            v-for="item in [
              { label: 'Awaiting approval', value: counts.pending, tone: 'text-warning' },
              { label: 'Approved to post', value: counts.approved, tone: 'text-primary' },
              { label: 'Invoiced events', value: counts.invoiced, tone: 'text-success' },
              { label: 'Posted invoices', value: counts.invoices, tone: 'text-success' },
              { label: 'Active policies', value: counts.activePolicies, tone: 'text-primary' },
            ]"
            :key="item.label"
            :ui="{ body: 'p-4' }"
            ><p class="text-xs uppercase text-muted">{{ item.label }}</p>
            <p class="mt-2 text-2xl font-semibold" :class="item.tone">{{ item.value }}</p></UCard
          >
        </section>

        <UTabs
          v-model="activeDataset"
          :items="datasets"
          :content="false"
          color="primary"
          variant="pill"
        />

        <UCard v-if="activeDataset === 'events'" :ui="{ body: 'p-0' }"
          ><div class="flex flex-wrap items-center justify-between gap-3 border-b border-muted p-4">
            <div>
              <p class="text-xs uppercase text-primary">Charge approval queue</p>
              <h2 class="mt-1 text-lg font-semibold">Billing events</h2>
            </div>
            <div class="flex items-center gap-3">
              <p v-if="selectedEvents.length" class="text-sm text-muted">
                {{ selectedEvents.length }} selected ·
                {{ money(selectedTotal, selectedEvents[0]?.transactionCurrencyCode) }}
              </p>
              <EmhareGuidedActionButton
                label="Post selected invoice"
                icon="i-lucide-file-check-2"
                guidance-title="Invoice selection is not ready"
                :guidance-instructions="
                  !selectedEvents.length
                    ? ['Select at least one approved billing event.']
                    : !selectionCompatible
                      ? [
                          'Select billing events for one student finance account and one transaction currency only.',
                        ]
                      : []
                "
                @click="openInvoice"
              />
            </div>
          </div>
          <UAlert
            v-if="selectedEvents.length && !selectionCompatible"
            color="error"
            variant="soft"
            title="Selection cannot be posted together"
            description="One invoice must contain one student finance account and one transaction currency."
            class="m-4"
          /><EmharePaginatedTable
            :data="events.items"
            :total-records="events.total"
            :load-page="events.loadPage"
            :columns="[
              { id: 'select', header: 'Select' },
              { accessorKey: 'eventNumber', header: 'Event and source' },
              { accessorKey: 'studentNumber', header: 'Student account' },
              { accessorKey: 'feeCode', header: 'Charge' },
              { accessorKey: 'transactionAmount', header: 'Transaction' },
              { accessorKey: 'baseAmount', header: 'USD base' },
              { accessorKey: 'status', header: 'State' },
              { id: 'actions', header: 'Action' },
            ]"
            :query-fields="{
              eventNumber: ['eventNumber', 'description', 'sourceService', 'sourceReference'],
              studentNumber: ['studentNumber', 'accountNumber'],
              feeCode: ['feeCode', 'feeRuleVersion', 'quantity'],
            }"
            ><template #select-cell="{ row: { original: event } }">
              <UCheckbox
                v-if="event.status === 'APPROVED'"
                :model-value="selectedEventIds.includes(event.id)"
                :aria-label="`Select ${event.eventNumber}`"
                @update:model-value="toggleEvent(event)"
              />
            </template>
            <template #eventNumber-cell="{ row: { original: event } }">
              <p class="font-mono text-xs text-primary">{{ event.eventNumber }}</p>
              <p class="mt-1 font-medium">{{ event.description }}</p>
              <p class="mt-1 text-xs text-muted">
                <EmhareCompactRecordLink kind="billing-events" :record-id="event.id">
                  {{ event.sourceService }} · {{ event.sourceLineReference }}
                </EmhareCompactRecordLink>
              </p>
            </template>
            <template #studentNumber-cell="{ row: { original: event } }">
              <p class="font-medium">{{ event.studentNumber }}</p>
              <p class="text-xs text-muted">{{ event.accountNumber }}</p>
            </template>
            <template #feeCode-cell="{ row: { original: event } }">
              <p>{{ event.feeCode }} · v{{ event.feeRuleVersion }}</p>
              <p class="text-xs text-muted">Quantity {{ event.quantity }}</p>
            </template>
            <template #transactionAmount-cell="{ row: { original: event } }"
              ><div class="font-medium">
                {{ money(event.transactionAmount, event.transactionCurrencyCode) }}
              </div></template
            >
            <template #baseAmount-cell="{ row: { original: event } }"
              ><div class="font-medium text-success">
                {{ money(event.baseAmount) }}
              </div></template
            >
            <template #status-cell="{ row: { original: event } }">
              <UBadge
                :label="title(event.status)"
                :color="statusColour(event.status)"
                variant="subtle"
              />
            </template>
            <template #actions-cell="{ row: { original: event } }">
              <div v-if="event.status === 'PENDING_APPROVAL'" class="flex justify-end gap-2">
                <UButton
                  label="Approve"
                  size="xs"
                  :loading="operatingId === event.id"
                  @click="decideEvent(event, 'approve')"
                /><UButton
                  label="Reject"
                  size="xs"
                  color="error"
                  variant="outline"
                  @click="decideEvent(event, 'reject')"
                />
              </div>
              <p v-else class="text-right text-xs text-muted">
                {{ date(event.effectiveAt) }}
              </p>
            </template>
            <template #empty>
              No billing events have reached Finance.
            </template></EmharePaginatedTable
          ></UCard
        >

        <UCard v-if="activeDataset === 'policies'" :ui="{ body: 'p-0' }"
          ><div class="flex items-center justify-between gap-3 border-b border-muted p-4">
            <div>
              <p class="text-xs uppercase text-primary">Automated charging</p>
              <h2 class="mt-1 text-lg font-semibold">Billing policies</h2>
            </div>
            <UButton
              label="Create billing policy"
              icon="i-lucide-plus"
              color="primary"
              @click="openPolicy"
            />
          </div>
          <EmhareFinanceCollection
            v-slot="{ items: paginatedPolicies }"
            :register="policies"
            :fields="['code', 'name', 'policyVersion', 'effectiveFrom', 'status']"
            ><div class="divide-y divide-muted">
              <div
                v-for="policy in paginatedPolicies"
                :key="policy.id"
                class="flex items-start justify-between gap-4 p-4"
              >
                <div>
                  <div class="flex items-center gap-2">
                    <p class="font-mono text-xs text-primary">
                      <EmhareCompactRecordLink kind="billing-policies" :record-id="policy.id">
                        {{ policy.code }} · v{{ policy.policyVersion }}
                      </EmhareCompactRecordLink>
                    </p>
                    <UBadge
                      :label="policy.status"
                      :color="statusColour(policy.status)"
                      variant="subtle"
                    />
                  </div>
                  <p class="mt-1 font-medium">{{ policy.name }}</p>
                  <p class="mt-1 text-xs text-muted">
                    {{ title(policy.lineBasis) }} · {{ title(policy.quantityBasis)
                    }}<span v-if="policy.fixedQuantity"> {{ policy.fixedQuantity }}</span> ·
                    {{ policy.feeCode }}
                  </p>
                  <p class="mt-1 text-xs text-muted">From {{ date(policy.effectiveFrom) }}</p>
                </div>
                <div class="flex gap-2">
                  <UButton
                    v-if="policy.status === 'DRAFT'"
                    label="Activate"
                    size="xs"
                    :loading="operatingId === policy.id"
                    @click="movePolicy(policy, 'activate')"
                  /><UButton
                    v-if="policy.status === 'ACTIVE'"
                    label="Retire"
                    size="xs"
                    color="neutral"
                    variant="outline"
                    @click="movePolicy(policy, 'retire')"
                  />
                </div>
              </div>
              <p v-if="!policies.total" class="p-6 text-center text-sm text-muted">
                No billing policies configured.
              </p>
            </div></EmhareFinanceCollection
          ></UCard
        >
        <UCard v-if="activeDataset === 'invoices'" :ui="{ body: 'p-0' }"
          ><div class="border-b border-muted p-4">
            <p class="text-xs uppercase text-primary">Posted receivables</p>
            <h2 class="mt-1 text-lg font-semibold">Invoice register</h2>
          </div>
          <EmhareFinanceCollection
            v-slot="{ items: paginatedInvoices }"
            :register="invoices"
            :fields="['invoiceNumber', 'studentNumber', 'dueDate', 'grossTransactionAmount']"
            ><div class="divide-y divide-muted">
              <div v-for="invoice in paginatedInvoices" :key="invoice.id" class="p-4">
                <div class="flex items-start justify-between gap-3">
                  <div>
                    <p class="font-mono text-xs text-primary">
                      <EmhareCompactRecordLink kind="invoices" :record-id="invoice.id">
                        {{ invoice.invoiceNumber }}
                      </EmhareCompactRecordLink>
                    </p>
                    <p class="mt-1 font-medium">
                      {{ invoice.studentNumber }} · {{ invoice.accountNumber }}
                    </p>
                    <p class="mt-1 text-xs text-muted">
                      {{ invoice.lineCount }} line{{ invoice.lineCount === 1 ? "" : "s" }} · due
                      {{ date(invoice.dueDate) }}
                    </p>
                  </div>
                  <div class="text-right">
                    <p class="font-semibold">
                      {{ money(invoice.grossTransactionAmount, invoice.transactionCurrencyCode) }}
                    </p>
                    <p class="text-xs text-success">USD {{ money(invoice.grossBaseAmount) }}</p>
                  </div>
                </div>
              </div>
              <p v-if="!invoices.total" class="p-6 text-center text-sm text-muted">
                No posted invoices.
              </p>
            </div></EmhareFinanceCollection
          ></UCard
        >
      </div></template
    >
  </UDashboardPanel>

  <EmhareRecordDrawer
    v-model:open="policyModalOpen"
    presentation="page"
    title="Create billing policy"
    description="Bind an authoritative event to an approved fee definition. A Sysadmin may activate their own version."
    ><template #body
      ><div class="space-y-4">
        <div class="grid gap-4 sm:grid-cols-2">
          <UFormField label="Policy code" required
            ><UInput
              v-model="policyForm.code"
              class="w-full"
              placeholder="REG-TUITION" /></UFormField
          ><UFormField label="Policy name" required
            ><UInput v-model="policyForm.name" class="w-full" placeholder="Registration tuition"
          /></UFormField>
        </div>
        <UFormField label="Source event type" required
          ><UInput v-model="policyForm.sourceEventType" class="w-full" /></UFormField
        ><UFormField label="Fee definition" required
          ><EmhareFinanceSelect
            role="combobox"
            value-key="value"
            aria-label="Fee definition"
            v-model="policyForm.feeCatalogueId"
            resource="catalogues"
            :params="{ status: 'ACTIVE' }"
            class="w-full"
        /></UFormField>
        <div class="grid gap-4 sm:grid-cols-3">
          <UFormField label="Line basis" required
            ><USelect
              v-model="policyForm.lineBasis"
              :items="lineBasisItems"
              class="w-full" /></UFormField
          ><UFormField label="Quantity basis" required
            ><USelect
              v-model="policyForm.quantityBasis"
              :items="quantityBasisItems"
              class="w-full" /></UFormField
          ><UFormField v-if="policyForm.quantityBasis === 'FIXED'" label="Fixed quantity" required
            ><UInput
              v-model.number="policyForm.fixedQuantity"
              type="number"
              min="0.0001"
              step="0.0001"
              class="w-full"
          /></UFormField>
        </div>
        <div class="grid gap-4 sm:grid-cols-2">
          <UFormField label="Effective from" required
            ><UInput
              v-model="policyForm.effectiveFrom"
              type="datetime-local"
              class="w-full" /></UFormField
          ><UFormField label="Effective until"
            ><UInput v-model="policyForm.effectiveUntil" type="datetime-local" class="w-full"
          /></UFormField>
        </div></div></template
    ><template #footer
      ><div class="flex w-full justify-end gap-2">
        <UButton
          label="Cancel"
          color="neutral"
          variant="outline"
          @click="policyModalOpen = false"
        /><UButton
          label="Create draft policy"
          :loading="operatingId === 'policy'"
          @click="createPolicy"
        /></div></template
  ></EmhareRecordDrawer>
  <EmhareRecordDrawer
    v-model:open="invoiceModalOpen"
    title="Post invoice"
    description="The selected approved billing events will be copied into one immutable receivable document."
    ><template #body
      ><div class="space-y-4">
        <UAlert
          color="warning"
          variant="soft"
          title="Posting is irreversible"
          :description="`${selectedEvents.length} approved event(s), ${money(selectedTotal, selectedEvents[0]?.transactionCurrencyCode)} transaction total. Corrections require an independently posted credit note.`"
        />
        <div class="grid gap-4 sm:grid-cols-2">
          <UFormField label="Invoice date" required
            ><UInput v-model="invoiceForm.invoiceDate" type="date" class="w-full" /></UFormField
          ><UFormField label="Due date" required
            ><UInput v-model="invoiceForm.dueDate" type="date" class="w-full"
          /></UFormField>
        </div>
        <UFormField label="Posting evidence" required
          ><UTextarea
            v-model="invoiceForm.postingReason"
            :rows="4"
            class="w-full"
            placeholder="Record the batch control total and approval evidence."
        /></UFormField></div></template
    ><template #footer
      ><div class="flex w-full justify-end gap-2">
        <UButton
          label="Cancel"
          color="neutral"
          variant="outline"
          @click="invoiceModalOpen = false"
        /><UButton
          label="Post immutable invoice"
          icon="i-lucide-file-check-2"
          :loading="operatingId === 'invoice'"
          @click="postInvoice"
        /></div></template
  ></EmhareRecordDrawer>
</template>
