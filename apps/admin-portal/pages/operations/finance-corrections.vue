<script setup lang="ts">
import EmhareRowAction from "@emhare/portal-shell/components/actions/EmhareRowAction.vue";
import { useFinanceRegister } from "@emhare/portal-shell/composables/useFinanceRegister";
import EmhareFinanceSelect from "@emhare/portal-shell/components/domain/finance/EmhareFinanceSelect.vue";
import Swal from "sweetalert2";
import type {
  FinanceBillingRegister,
  FinanceCollectionsRegister,
  FinanceCreditNoteSummary,
} from "@emhare/portal-shell/types/finance";

definePageMeta({ layout: "dashboard" });
type CreditLineDraft = {
  invoiceLineId: string;
  transactionAmount: number;
  baseAmount: number;
  reason: string;
};
const api = useEmhareApi();
const toast = useToast();
const { showError } = useEmhareConfirm();
const notes = useFinanceRegister<FinanceCreditNoteSummary>("creditNotes", "credit-notes");
const reversedAllocations = useFinanceRegister<FinanceCollectionsRegister["allocations"][number]>(
  "allocations",
  undefined,
  () => ({ reversed: true }),
);
const reversedPayments = useFinanceRegister<FinanceCollectionsRegister["payments"][number]>(
  "payments",
  undefined,
  () => ({ queue: "REVERSED" }),
);
const loading = ref(false);
const operatingId = ref<string | null>(null);
const modalOpen = ref(false);
const activeDataset = ref<"credit-notes" | "allocation-reversals" | "payment-reversals">(
  "credit-notes",
);
const form = reactive({
  invoiceId: "",
  creditNoteDate: new Date().toISOString().slice(0, 10),
  preparationReason: "",
  lines: [emptyLine()] as CreditLineDraft[],
});
const selectedInvoice = ref<FinanceBillingRegister["invoices"][number] | null>(null);
const totals = computed(() => ({
  transaction: form.lines.reduce((sum, line) => sum + (line.transactionAmount || 0), 0),
  base: form.lines.reduce((sum, line) => sum + (line.baseAmount || 0), 0),
}));
const datasetTabs = computed(() => [
  {
    label: "Credit notes",
    value: "credit-notes",
    icon: "i-lucide-file-minus-2",
  },
  {
    label: "Allocation reversals",
    value: "allocation-reversals",
    icon: "i-lucide-unlink",
  },
  {
    label: "Payment reversals",
    value: "payment-reversals",
    icon: "i-lucide-rotate-ccw",
  },
]);
onMounted(load);
async function load() {
  loading.value = true;
  try {
    await Promise.all([notes.refresh(), reversedAllocations.refresh(), reversedPayments.refresh()]);
  } catch (error) {
    await showError("Correction register could not be loaded", api.errorMessage(error));
  } finally {
    loading.value = false;
  }
}
function openModal() {
  selectedInvoice.value = null;
  Object.assign(form, {
    invoiceId: "",
    creditNoteDate: new Date().toISOString().slice(0, 10),
    preparationReason: "",
    lines: [emptyLine()],
  });
  modalOpen.value = true;
}
function invoiceChanged() {
  form.lines.splice(0, form.lines.length, emptyLine());
}
function addLine() {
  form.lines.push(emptyLine());
}
function removeLine(index: number) {
  if (form.lines.length > 1) form.lines.splice(index, 1);
}
async function createCredit() {
  if (
    !form.invoiceId ||
    !form.preparationReason.trim() ||
    !form.lines.every(
      (line) =>
        line.invoiceLineId &&
        line.transactionAmount > 0 &&
        line.baseAmount > 0 &&
        line.reason.trim(),
    )
  )
    return;
  operatingId.value = "create";
  try {
    await api.request("/api/finance/collections/credit-notes", {
      method: "POST",
      body: {
        invoiceId: form.invoiceId,
        creditNoteDate: form.creditNoteDate,
        preparationReason: form.preparationReason.trim(),
        lines: form.lines.map((line) => ({
          ...line,
          reason: line.reason.trim(),
        })),
      },
    });
    modalOpen.value = false;
    await load();
    toast.add({
      title: "Draft credit note submitted",
      description: "Verify the correction before posting it.",
      color: "success",
    });
  } catch (error) {
    await showError("Credit note could not be created", api.errorMessage(error));
  } finally {
    operatingId.value = null;
  }
}
async function postCredit(note: FinanceCreditNoteSummary) {
  const result = await Swal.fire({
    title: "Post credit note?",
    text: "Confirm the original invoice line, correction authority, transaction currency amount, and USD base amount. Posting is immutable.",
    input: "textarea",
    inputLabel: "Posting evidence",
    icon: "warning",
    showCancelButton: true,
    confirmButtonText: "Post credit note",
    confirmButtonColor: "#006633",
    inputValidator: (value) => (value.trim() ? undefined : "A complete reason is required."),
  });
  if (!result.isConfirmed || !result.value?.trim()) return;
  operatingId.value = note.id;
  try {
    await api.request(`/api/finance/collections/credit-notes/${note.id}/post`, {
      method: "POST",
      body: { reason: result.value.trim(), expectedVersion: note.version },
    });
    await load();
    toast.add({ title: "Credit note posted", color: "success" });
  } catch (error) {
    await showError("Credit note could not be posted", api.errorMessage(error));
  } finally {
    operatingId.value = null;
  }
}
function emptyLine(): CreditLineDraft {
  return { invoiceLineId: "", transactionAmount: 0, baseAmount: 0, reason: "" };
}
function money(value: number, currency = "USD") {
  return new Intl.NumberFormat("en-ZW", { style: "currency", currency }).format(value);
}
function date(value: string) {
  return new Intl.DateTimeFormat("en-ZW", {
    dateStyle: "medium",
    timeStyle: value.includes("T") ? "short" : undefined,
  }).format(new Date(value));
}

const { bindWorkflow } = useCompactRegisterAction();
bindWorkflow(
  "credit-notes",
  () => notes.action,
  { post: postCredit },
  undefined,
  () => {
    activeDataset.value = "credit-notes";
  },
);
</script>

<template>
  <UDashboardPanel
    ><template #header
      ><UDashboardNavbar title="Finance corrections"
        ><template #right
          ><UButton
            label="Refresh"
            icon="i-lucide-refresh-cw"
            color="neutral"
            variant="outline"
            :loading="loading"
            @click="load"
          />
          <UButton
            v-if="activeDataset === 'credit-notes'"
            label="Prepare credit note"
            icon="i-lucide-file-minus-2"
            @click="openModal"
          /> </template></UDashboardNavbar></template
    ><template #body
      ><div class="min-w-0 space-y-3">
        <UTabs
          :content="false"
          v-model="activeDataset"
          :items="datasetTabs"
          value-key="value"
          class="min-w-0 flex-1"
        />
        <UCard v-if="activeDataset === 'credit-notes'" :ui="{ body: 'p-0' }">
          <EmharePaginatedTable
            :data="notes.items"
            :total-records="notes.total"
            :load-page="notes.loadPage"
            :report="notes.report"
            :report-filters="notes.reportFilters"
            :columns="[
              { accessorKey: 'creditNoteNumber', header: 'Credit note' },
              { accessorKey: 'invoiceNumber', header: 'Original invoice' },
              { accessorKey: 'transactionAmount', header: 'Transaction credit' },
              { accessorKey: 'baseAmount', header: 'USD credit' },
              { accessorKey: 'lines', header: 'Line evidence' },
              { accessorKey: 'status', header: 'Control state' },
              { id: 'actions', header: 'Action' },
            ]"
            :query-fields="{
              creditNoteNumber: ['creditNoteNumber', 'creditNoteDate'],
              lines: ['lines.length'],
            }"
            ><template #creditNoteNumber-cell="{ row: { original: note } }">
              <p class="font-mono text-xs text-primary">
                {{ note.creditNoteNumber }}
              </p>
              <p class="mt-1 text-xs text-muted">
                <EmhareCompactRecordLink kind="credit-notes" :record-id="note.id">
                  {{ date(note.creditNoteDate) }}
                </EmhareCompactRecordLink>
              </p>
            </template>
            <template #invoiceNumber-cell="{ row: { original: note } }"
              ><div class="font-medium">
                {{ note.invoiceNumber }}
              </div></template
            >
            <template #transactionAmount-cell="{ row: { original: note } }"
              ><div class="font-medium">
                {{ money(note.transactionAmount, note.transactionCurrencyCode) }}
              </div></template
            >
            <template #baseAmount-cell="{ row: { original: note } }"
              ><div class="font-medium text-success">
                {{ money(note.baseAmount) }}
              </div></template
            >
            <template #lines-cell="{ row: { original: note } }">
              <p>{{ note.lines }} linked line{{ note.lines === 1 ? "" : "s" }}</p>
            </template>
            <template #status-cell="{ row: { original: note } }">
              <UBadge
                :label="note.status"
                :color="note.status === 'POSTED' ? 'success' : 'warning'"
                variant="subtle"
              />
            </template>
            <template #actions-cell="{ row: { original: note } }"
              ><div class="text-right">
                <EmhareRowAction
                  icon="i-lucide-badge-check"
                  v-if="note.status === 'DRAFT'"
                  label="Verify and post"
                  :loading="operatingId === note.id"
                  @click="postCredit(note)"
                />
                <p v-else class="text-xs text-muted">
                  {{ date(note.postedAt!) }}
                </p>
              </div></template
            >
            <template #empty> No credit notes have been prepared. </template></EmharePaginatedTable
          ></UCard
        >
        <EmharePaginatedTable
          v-else-if="activeDataset === 'allocation-reversals'"
          class="rounded-lg border border-default"
          :data="reversedAllocations.items"
          :total-records="reversedAllocations.total"
          :load-page="reversedAllocations.loadPage"
          :report="reversedAllocations.report"
          :report-filters="reversedAllocations.reportFilters"
          :loading="loading"
          :columns="[
            { accessorKey: 'reversalNumber', header: 'Reversal' },
            { accessorKey: 'allocationNumber', header: 'Allocation' },
            { accessorKey: 'paymentNumber', header: 'Payment' },
            { accessorKey: 'invoiceNumber', header: 'Invoice' },
            { accessorKey: 'transactionAmount', header: 'Amount' },
          ]"
          ><template #reversalNumber-cell="{ row: { original: allocation } }"
            ><EmhareCompactRecordLink
              kind="allocation-reversals"
              :record-id="allocation.reversalId"
              >{{ allocation.reversalNumber }}</EmhareCompactRecordLink
            ></template
          ><template #transactionAmount-cell="{ row: { original: allocation } }"
            ><div class="text-right font-medium tabular-nums">
              {{ money(allocation.transactionAmount, allocation.transactionCurrencyCode) }}
            </div></template
          ><template #empty>No allocation reversals.</template></EmharePaginatedTable
        ><EmharePaginatedTable
          v-else
          class="rounded-lg border border-default"
          :data="reversedPayments.items"
          :total-records="reversedPayments.total"
          :load-page="reversedPayments.loadPage"
          :report="reversedPayments.report"
          :report-filters="reversedPayments.reportFilters"
          :loading="loading"
          :columns="[
            { accessorKey: 'paymentNumber', header: 'Payment' },
            { accessorKey: 'payerName', header: 'Payer' },
            { accessorKey: 'receiptNumber', header: 'Original receipt' },
            { accessorKey: 'transactionAmount', header: 'Amount' },
          ]"
          ><template #paymentNumber-cell="{ row: { original: payment } }"
            ><EmhareCompactRecordLink kind="payment-reversals" :record-id="payment.reversalId">{{
              payment.paymentNumber
            }}</EmhareCompactRecordLink></template
          ><template #transactionAmount-cell="{ row: { original: payment } }"
            ><div class="text-right font-medium tabular-nums">
              {{ money(payment.transactionAmount, payment.transactionCurrencyCode) }}
            </div></template
          ><template #empty>No payment reversals.</template></EmharePaginatedTable
        >
      </div></template
    ></UDashboardPanel
  >

  <EmhareRecordDrawer v-model:open="modalOpen" presentation="page" title="Prepare credit note"
    ><template #body
      ><div class="space-y-5">
        <UFormField label="Posted invoice" required
          ><EmhareFinanceSelect
            role="combobox"
            value-key="value"
            aria-label="Posted invoice"
            v-model="form.invoiceId"
            resource="invoices"
            @selected="selectedInvoice = $event"
            class="w-full"
            @update:model-value="invoiceChanged"
        /></UFormField>
        <div class="grid gap-4 sm:grid-cols-2">
          <UFormField label="Credit-note date" required
            ><UInput v-model="form.creditNoteDate" type="date" class="w-full" /></UFormField
          ><UFormField label="Preparation authority" required
            ><UInput
              v-model="form.preparationReason"
              class="w-full"
              placeholder="Reference the approved correction authority"
          /></UFormField>
        </div>
        <section class="rounded-lg border border-muted">
          <div class="flex items-center justify-between border-b border-muted p-3">
            <div>
              <h3 class="font-medium">Correction lines</h3>
            </div>
            <UButton
              label="Add line"
              icon="i-lucide-plus"
              size="xs"
              color="neutral"
              variant="outline"
              @click="addLine"
            />
          </div>
          <div class="overflow-x-auto">
            <EmharePaginatedTable
              manual-pagination
              :columns="[
                { accessorKey: 'invoiceLineId', header: 'Invoice line', enableHiding: false },
                {
                  accessorKey: 'transactionAmount',
                  header: (selectedInvoice?.transactionCurrencyCode || 'Transaction') + ' amount',
                  enableHiding: false,
                },
                { accessorKey: 'baseAmount', header: 'USD amount', enableHiding: false },
                { accessorKey: 'reason', header: 'Line reason', enableHiding: false },
                { id: 'actions', header: 'Actions' },
              ]"
              :data="form.lines"
              :ui="{ td: 'p-2', th: 'px-3 py-2' }"
              ><template #invoiceLineId-cell="{ row: { original: line } }"
                ><div class="min-w-52">
                  <UFormField :ui="{ label: 'sr-only' }" label="Invoice line" required
                    ><EmhareFinanceSelect
                      role="combobox"
                      value-key="value"
                      aria-label="Invoice line"
                      v-model="line.invoiceLineId"
                      v-if="form.invoiceId"
                      resource="invoiceLines"
                      :params="{ invoiceId: form.invoiceId }"
                      class="w-full"
                  /></UFormField></div></template
              ><template #transactionAmount-cell="{ row: { original: line } }">
                <UFormField
                  :ui="{ label: 'sr-only' }"
                  :label="`${selectedInvoice?.transactionCurrencyCode || 'Transaction'} amount`"
                  required
                  ><UInput
                    v-model.number="line.transactionAmount"
                    type="number"
                    min="0.01"
                    step="0.01"
                /></UFormField> </template
              ><template #baseAmount-cell="{ row: { original: line } }">
                <UFormField :ui="{ label: 'sr-only' }" label="USD amount" required
                  ><UInput v-model.number="line.baseAmount" type="number" min="0.01" step="0.01"
                /></UFormField> </template
              ><template #reason-cell="{ row: { original: line } }">
                <UFormField :ui="{ label: 'sr-only' }" label="Line reason" required
                  ><UInput v-model="line.reason"
                /></UFormField> </template
              ><template #actions-cell="{ row: { original: line } }">
                <EmhareGuidedActionButton
                  aria-label="Remove correction line"
                  icon="i-lucide-trash-2"
                  color="error"
                  variant="ghost"
                  class="self-end"
                  guidance-title="Journal line cannot be removed"
                  :guidance-instructions="
                    form.lines.length === 1
                      ? ['A correction journal must retain at least one line.']
                      : []
                  "
                  @click="removeLine(form.lines.indexOf(line))"
                /> </template
            ></EmharePaginatedTable>
          </div>
        </section>
        <div class="flex justify-end gap-5 rounded-lg bg-muted/40 p-3 text-sm">
          <span
            >Transaction total
            <strong>{{
              money(totals.transaction, selectedInvoice?.transactionCurrencyCode)
            }}</strong></span
          ><span
            >USD total <strong>{{ money(totals.base) }}</strong></span
          >
        </div>
      </div></template
    ><template #footer
      ><div class="flex w-full justify-end gap-2">
        <UButton
          label="Cancel"
          color="neutral"
          variant="outline"
          @click="modalOpen = false"
        /><UButton
          label="Submit draft credit note"
          :loading="operatingId === 'create'"
          @click="createCredit"
        /></div></template
  ></EmhareRecordDrawer>
</template>
