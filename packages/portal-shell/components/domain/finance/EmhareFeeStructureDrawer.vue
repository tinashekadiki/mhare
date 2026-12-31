<script setup lang="ts">
import EmhareRowAction from "../../actions/EmhareRowAction.vue";
import EmhareFinanceSelect from "./EmhareFinanceSelect.vue";
import EmhareRemoteSelect from "../../forms/EmhareRemoteSelect.vue";

import type { AcademicSetupOverview } from "../../../types/academic";
import type { ApplicantCategoryOption } from "../../../types/admissions";
import type {
  FinanceChargeType,
  FinanceFeeCatalogueSummary,
  FinanceFeeContext,
  FinanceFeeStructureScopeType,
} from "../../../types/finance";

type SelectItem = { label: string; value: string };
type LineDraft = {
  feeCatalogueId: string;
  feeCode: string;
  feeName: string;
  description: string;
  amount: number;
  receivableAccountCode: string;
  revenueAccountCode: string;
  taxCode: string;
};

const props = defineProps<{
  catalogues: FinanceFeeCatalogueSummary[];
  canReadCatalogue?: boolean;
  academicOverview: AcademicSetupOverview | null;
  applicantCategories: ApplicantCategoryOption[];
  initialContext?: FinanceFeeContext;
}>();
const emit = defineEmits<{
  created: [];
  reference: [resource: keyof AcademicSetupOverview, record: any];
}>();
const open = defineModel<boolean>("open", { default: false });

const api = useEmhareApi();
const { showError } = useEmhareConfirm();
const toast = useToast();
const saving = ref(false);
const form = reactive({
  code: "",
  name: "",
  description: "",
  feeContext: "ACADEMIC" as FinanceFeeContext,
  scopeType: "INSTITUTION" as FinanceFeeStructureScopeType,
  scopeReferenceId: "",
  programmeLevelId: "",
  applicantCategoryCode: "",
  transactionCurrencyCode: "USD",
  effectiveFrom: localDateTimeValue(new Date()),
  effectiveUntil: "",
  lines: [newLine("TUITION", "Tuition", "ACADEMIC")] as LineDraft[],
});

const contextItems = [
  {
    label: "Academic fee structure",
    value: "ACADEMIC",
    icon: "i-lucide-graduation-cap",
  },
  {
    label: "Application fee",
    value: "APPLICATION",
    icon: "i-lucide-file-check-2",
  },
  {
    label: "Accommodation fee",
    value: "ACCOMMODATION",
    icon: "i-lucide-building-2",
  },
];
const academicScopeItems = [
  { label: "Institution default", value: "INSTITUTION" },
  { label: "Academic unit", value: "ACADEMIC_UNIT" },
  { label: "Programme override", value: "PROGRAMME" },
];
const currencyItems = [
  { label: "USD · base currency", value: "USD" },
  { label: "ZWG · effective exchange rate required", value: "ZWG" },
];
const applicantCategoryItems = computed<SelectItem[]>(() =>
  props.applicantCategories.map((category) => ({ label: category.label, value: category.code })),
);
const isApplicationFee = computed(() => form.feeContext === "APPLICATION");
const drawerTitle = computed(() =>
  isApplicationFee.value ? "Configure application fee" : "Create fee structure",
);
const submitLabel = computed(() =>
  isApplicationFee.value ? "Save draft application fee" : "Create draft structure",
);
const selectedScopeReference = computed(() => {
  if (form.scopeType === "ACADEMIC_UNIT")
    return props.academicOverview?.academicUnits.find((item) => item.id === form.scopeReferenceId);
  if (form.scopeType === "PROGRAMME")
    return props.academicOverview?.programmes.find((item) => item.id === form.scopeReferenceId);
  if (form.scopeType === "PROGRAMME_LEVEL")
    return props.academicOverview?.programmeLevels.find(
      (item) => item.id === form.programmeLevelId,
    );
  return undefined;
});
const selectedProgrammeLevel = computed(() =>
  props.academicOverview?.programmeLevels.find((item) => item.id === form.programmeLevelId),
);
const programmeLevelLockedToProgramme = computed(
  () =>
    form.feeContext === "ACADEMIC" &&
    form.scopeType === "PROGRAMME" &&
    Boolean(form.scopeReferenceId),
);
const structureTotal = computed(() =>
  form.lines.reduce((total, line) => total + Number(line.amount || 0), 0),
);
const guidance = computed(() => {
  const instructions: string[] = [];
  if (!form.code.trim()) instructions.push("Enter a stable structure code.");
  if (!form.name.trim()) instructions.push("Enter a fee structure name.");
  if (!form.programmeLevelId)
    instructions.push("Select the programme level for this fee structure.");
  if (
    !["INSTITUTION", "GLOBAL", "PROGRAMME_LEVEL"].includes(form.scopeType) &&
    !form.scopeReferenceId
  )
    instructions.push("Select the applicable scope record.");
  if (!form.effectiveFrom) instructions.push("Enter the effective-from date and time.");
  if (!form.lines.length) instructions.push("Add at least one fee line item.");
  form.lines.forEach((line, index) => {
    const prefix = `Line ${index + 1}`;
    if (!line.feeCatalogueId && (!line.feeCode.trim() || !line.feeName.trim()))
      instructions.push(`${prefix}: select an existing definition or enter a code and name.`);
    if (
      !line.feeCatalogueId &&
      (!line.receivableAccountCode.trim() || !line.revenueAccountCode.trim())
    )
      instructions.push(`${prefix}: enter both posting accounts.`);
    if (Number(line.amount) <= 0)
      instructions.push(`${prefix}: enter an amount greater than zero.`);
  });
  return instructions;
});

watch(
  () => form.feeContext,
  (context) => {
    form.scopeReferenceId = "";
    form.programmeLevelId = "";
    form.applicantCategoryCode = "";
    form.scopeType =
      context === "ACADEMIC"
        ? "INSTITUTION"
        : context === "APPLICATION"
          ? "PROGRAMME_LEVEL"
          : "GLOBAL";
    const defaultLine =
      context === "APPLICATION"
        ? defaultApplicationFeeLine()
        : context === "ACCOMMODATION"
          ? newLine("ACCOMMODATION", "Accommodation", context)
          : newLine("TUITION", "Tuition", context);
    form.lines.splice(0, form.lines.length, defaultLine);
  },
);

watch(
  () => [form.feeContext, form.scopeType, form.scopeReferenceId],
  () => {
    if (form.feeContext !== "ACADEMIC" || form.scopeType !== "PROGRAMME" || !form.scopeReferenceId)
      return;
    const programme = props.academicOverview?.programmes.find(
      (item) => item.id === form.scopeReferenceId,
    );
    if (programme) form.programmeLevelId = programme.programmeLevelId;
  },
);

watch(open, (isOpen) => {
  if (isOpen) reset(props.initialContext ?? "ACADEMIC");
});

watch(
  () => props.initialContext,
  (context) => {
    if (open.value && context) reset(context);
  },
);

function reset(context: FinanceFeeContext = props.initialContext ?? "ACADEMIC") {
  Object.assign(form, {
    code: "",
    name: "",
    description: "",
    feeContext: context,
    scopeType:
      context === "ACADEMIC"
        ? "INSTITUTION"
        : context === "APPLICATION"
          ? "PROGRAMME_LEVEL"
          : "GLOBAL",
    scopeReferenceId: "",
    programmeLevelId: "",
    applicantCategoryCode: "",
    transactionCurrencyCode: "USD",
    effectiveFrom: localDateTimeValue(new Date()),
    effectiveUntil: "",
  });
  const defaultLine =
    context === "APPLICATION"
      ? defaultApplicationFeeLine()
      : context === "ACCOMMODATION"
        ? newLine("ACCOMMODATION", "Accommodation", context)
        : newLine("TUITION", "Tuition", context);
  form.lines.splice(0, form.lines.length, defaultLine);
}

function defaultApplicationFeeLine() {
  const line = newLine("APPLICATION-FEE", "Application fee", "APPLICATION");
  const applicationDefinitions = props.catalogues.filter(
    (catalogue) => catalogue.status !== "RETIRED" && catalogue.chargeType === "APPLICATION",
  );
  if (applicationDefinitions.length === 1) {
    line.feeCatalogueId = applicationDefinitions[0]!.id;
    useExistingDefinition(line);
  }
  return line;
}

function newLine(code = "", name = "", context: FinanceFeeContext = form.feeContext): LineDraft {
  const accounts = defaultPostingAccounts(code, context);
  return {
    feeCatalogueId: "",
    feeCode: code,
    feeName: name,
    description: name,
    amount: 0,
    receivableAccountCode: accounts.receivable,
    revenueAccountCode: accounts.revenue,
    taxCode: "",
  };
}

const editingLine = ref<LineDraft | null>(null);
const editingIndex = ref(0);
const lineError = ref("");
function editLine(index: number) {
  editingIndex.value = index;
  editingLine.value = { ...(form.lines[index] ?? newLine()) };
  lineError.value = "";
}
function applyLine() {
  const line = editingLine.value!;
  const code = line.feeCode.trim().toUpperCase();
  if (
    !line.feeCatalogueId &&
    !(
      code &&
      line.feeName.trim() &&
      line.receivableAccountCode.trim() &&
      line.revenueAccountCode.trim()
    )
  ) {
    lineError.value = "Enter the code, name and both posting accounts.";
    return;
  }
  if (
    form.lines.some(
      (item, i) => i !== editingIndex.value && item.feeCode.trim().toUpperCase() === code,
    )
  ) {
    lineError.value = "This fee code is already in the structure.";
    return;
  }
  if (!(line.amount > 0)) {
    lineError.value = "Enter an amount greater than zero.";
    return;
  }
  if (!line.description.trim()) line.description = line.feeName;
  form.lines.splice(editingIndex.value, 1, line);
  editingLine.value = null;
}
function addLine(code = "", name = "") {
  form.lines.push(newLine(code, name));
}

function useExistingDefinition(line: LineDraft, selected?: FinanceFeeCatalogueSummary) {
  if (!line.feeCatalogueId) return;
  const catalogue = selected ?? props.catalogues.find((item) => item.id === line.feeCatalogueId);
  if (!catalogue) return;
  Object.assign(line, {
    feeCode: catalogue.code,
    feeName: catalogue.name,
    description: catalogue.description ?? catalogue.name,
    receivableAccountCode: catalogue.receivableAccountCode,
    revenueAccountCode: catalogue.revenueAccountCode,
    taxCode: catalogue.taxCode ?? "",
  });
}

function removeLine(index: number) {
  if (form.lines.length > 1) form.lines.splice(index, 1);
}

async function createStructure() {
  if (guidance.value.length) return;
  const reference = selectedScopeReference.value;
  saving.value = true;
  try {
    await api.request("/api/finance/fee-structures", {
      method: "POST",
      body: {
        code: form.code.trim().toUpperCase(),
        name: form.name.trim(),
        description: form.description.trim() || null,
        feeContext: form.feeContext,
        scopeType: form.scopeType,
        scopeReferenceId: reference?.id ?? null,
        scopeReferenceCode: reference?.code ?? null,
        scopeReferenceName: reference?.name ?? null,
        programmeLevelId: selectedProgrammeLevel.value?.id ?? null,
        programmeLevelCode: selectedProgrammeLevel.value?.code ?? null,
        programmeLevelName: selectedProgrammeLevel.value?.name ?? null,
        academicPeriodId: null,
        academicPeriodCode: null,
        academicPeriodName: null,
        programmePeriodNumber: null,
        applicantCategoryCode:
          form.feeContext === "APPLICATION" ? form.applicantCategoryCode.trim() || null : null,
        transactionCurrencyCode: form.transactionCurrencyCode,
        effectiveFrom: new Date(form.effectiveFrom).toISOString(),
        effectiveUntil: form.effectiveUntil ? new Date(form.effectiveUntil).toISOString() : null,
        lines: form.lines.map((line) => ({
          feeCatalogueId: line.feeCatalogueId || null,
          feeCode: line.feeCatalogueId ? null : line.feeCode.trim().toUpperCase(),
          feeName: line.feeCatalogueId ? null : line.feeName.trim(),
          description: line.description.trim() || null,
          chargeType: contextChargeType(form.feeContext),
          receivableAccountCode: line.feeCatalogueId
            ? null
            : line.receivableAccountCode.trim().toUpperCase(),
          revenueAccountCode: line.feeCatalogueId
            ? null
            : line.revenueAccountCode.trim().toUpperCase(),
          taxCode: line.feeCatalogueId ? null : line.taxCode.trim().toUpperCase() || null,
          amount: Number(line.amount),
        })),
        attachments: [],
      },
    });
    open.value = false;
    toast.add({
      title: "Draft fee structure created",
      description: "A different Finance operator must verify and activate the complete schedule.",
      color: "success",
    });
    emit("created");
  } catch (error) {
    await showError("Fee structure could not be created", api.errorMessage(error));
  } finally {
    saving.value = false;
  }
}

function contextChargeType(context: FinanceFeeContext): FinanceChargeType {
  if (context === "APPLICATION") return "APPLICATION";
  if (context === "ACCOMMODATION") return "ACCOMMODATION";
  return "PROGRAMME";
}

function defaultPostingAccounts(code: string, context: FinanceFeeContext) {
  const normalized = code.toUpperCase();
  if (context === "APPLICATION")
    return { receivable: "AR-APPLICATION", revenue: "REV-APPLICATION-FEES" };
  if (context === "ACCOMMODATION")
    return { receivable: "AR-STUDENT", revenue: "REV-ACCOMMODATION" };
  if (normalized.includes("LEVY")) return { receivable: "AR-STUDENT", revenue: "REV-STUDENT-LEVY" };
  if (normalized.includes("SPORT")) return { receivable: "AR-STUDENT", revenue: "REV-SPORT-FEES" };
  if (normalized.includes("TUITION")) return { receivable: "AR-STUDENT", revenue: "REV-TUITION" };
  return { receivable: "AR-STUDENT", revenue: "REV-FEES" };
}

function localDateTimeValue(date: Date) {
  const local = new Date(date.getTime() - date.getTimezoneOffset() * 60_000);
  return local.toISOString().slice(0, 16);
}
</script>

<template>
  <EmhareRecordDrawer
    v-model:open="open"
    presentation="page"
    page-width="full"
    :title="drawerTitle"
    :submit-label="submitLabel"
    width="wide"
    :busy="saving"
    :submit-disabled="guidance.length > 0"
    :submit-disabled-reason="guidance.join(' ')"
    @submit="createStructure"
  >
    <template #body>
      <form id="fee-structure-form" class="space-y-6" @submit.prevent="createStructure">
        <section
          class="grid gap-4 rounded-lg border border-default bg-default p-4 sm:grid-cols-2 xl:grid-cols-4"
        >
          <UFormField label="Structure code" required>
            <UInput
              v-model="form.code"
              maxlength="50"
              placeholder="BACC-BASE-FEES"
              class="w-full"
            />
          </UFormField>
          <UFormField class="sm:col-span-2" label="Structure name" required>
            <UInput
              v-model="form.name"
              maxlength="160"
              placeholder="BAcc base fee schedule"
              class="w-full"
            />
          </UFormField>
          <UFormField v-if="props.initialContext !== 'APPLICATION'" label="Fee class" required>
            <USelect
              v-model="form.feeContext"
              :items="
                props.initialContext
                  ? contextItems.filter((item) => item.value !== 'APPLICATION')
                  : contextItems
              "
              value-key="value"
              label-key="label"
              class="w-full"
              aria-label="Fee class"
            />
          </UFormField>
          <UFormField label="Programme level" required>
            <EmhareRemoteSelect
              v-model="form.programmeLevelId"
              resource="programmeLevels"
              :params="{ status: 'ACTIVE' }"
              @selected="emit('reference', 'programmeLevels', $event)"
              class="w-full"
              placeholder="Select programme level"
              aria-label="Programme level"
              :disabled="programmeLevelLockedToProgramme"
            />
          </UFormField>
          <template v-if="form.feeContext === 'ACADEMIC'">
            <UFormField label="Scope level" required>
              <USelect
                v-model="form.scopeType"
                :items="academicScopeItems"
                value-key="value"
                class="w-full"
                @update:model-value="form.scopeReferenceId = ''"
              />
            </UFormField>
            <UFormField
              v-if="form.scopeType !== 'INSTITUTION'"
              :label="form.scopeType === 'PROGRAMME' ? 'Programme' : 'Academic unit'"
              required
            >
              <EmhareRemoteSelect
                v-model="form.scopeReferenceId"
                :resource="form.scopeType === 'PROGRAMME' ? 'programmes' : 'academicUnits'"
                :params="{
                  status: 'ACTIVE',
                  programmeLevelId:
                    form.scopeType === 'PROGRAMME' ? form.programmeLevelId : undefined,
                }"
                :lookup="false"
                @selected="
                  emit(
                    'reference',
                    form.scopeType === 'PROGRAMME' ? 'programmes' : 'academicUnits',
                    $event,
                  )
                "
                class="w-full"
                placeholder="Search by code or name"
                :aria-label="form.scopeType === 'PROGRAMME' ? 'Programme' : 'Academic unit'"
              />
            </UFormField>
          </template>
          <template v-else-if="form.feeContext === 'APPLICATION'">
            <UFormField label="Applicant category">
              <USelectMenu
                role="combobox"
                v-model="form.applicantCategoryCode"
                :items="applicantCategoryItems"
                value-key="value"
                label-key="label"
                placeholder="All applicant categories"
                class="w-full"
                aria-label="Applicant category"
              />
            </UFormField>
          </template>
          <UFormField label="Transaction currency" required>
            <USelect
              v-model="form.transactionCurrencyCode"
              :items="currencyItems"
              value-key="value"
              class="w-full"
            />
          </UFormField>
          <UFormField label="Base currency">
            <UInput model-value="USD" disabled class="w-full" />
          </UFormField>
          <UFormField label="Effective from" required>
            <UInput v-model="form.effectiveFrom" type="datetime-local" class="w-full" />
          </UFormField>
          <UFormField label="Effective until">
            <UInput v-model="form.effectiveUntil" type="datetime-local" class="w-full" />
          </UFormField>
          <UFormField label="Description" class="sm:col-span-2">
            <UTextarea
              v-model="form.description"
              :rows="1"
              maxlength="1000"
              autoresize
              class="w-full"
            />
          </UFormField>
        </section>
        <UAlert
          v-if="form.transactionCurrencyCode !== 'USD'"
          color="warning"
          variant="soft"
          title="Activation requires a valid exchange rate on the effective date."
        />
        <section class="space-y-3">
          <div class="flex flex-wrap items-center justify-between gap-2">
            <h3 class="font-semibold">{{ isApplicationFee ? "Application fee" : "Line items" }}</h3>
            <div class="flex flex-wrap gap-2">
              <UButton
                v-if="!isApplicationFee"
                label="New line definition"
                aria-label="New line definition"
                variant="outline"
                color="neutral"
                icon="i-lucide-file-plus-2"
                @click="editLine(form.lines.length)"
              />
              <UButton
                v-if="!isApplicationFee"
                label="Add line item"
                aria-label="Add line item"
                variant="outline"
                icon="i-lucide-plus"
                @click="addLine()"
              />
            </div>
          </div>
          <div class="overflow-x-auto rounded-lg border border-default bg-default">
            <EmharePaginatedTable
              manual-pagination
              :columns="[
                { accessorKey: 'feeCode', header: 'Fee definition', enableHiding: false },
                { accessorKey: 'description', header: 'Invoice description', enableHiding: false },
                {
                  accessorKey: 'receivableAccountCode',
                  header: 'Posting accounts',
                  enableHiding: false,
                },
                {
                  accessorKey: 'amount',
                  header: 'Amount (' + form.transactionCurrencyCode + ')',
                  enableHiding: false,
                },
                { id: 'actions', header: 'Actions' },
              ]"
              :data="form.lines"
              :ui="{ td: 'p-2', th: 'px-3 py-2' }"
              ><template #feeCode-cell="{ row: { original: line } }"
                ><div class="min-w-52">
                  <UFormField
                    v-if="canReadCatalogue !== false"
                    label="Reuse definition"
                    :ui="{ label: 'sr-only' }"
                    class="min-w-0"
                  >
                    <EmhareFinanceSelect
                      v-model="line.feeCatalogueId"
                      resource="catalogues"
                      :params="{
                        excludeStatus: 'RETIRED',
                        chargeType: isApplicationFee ? 'APPLICATION' : undefined,
                      }"
                      value-key="value"
                      searchable
                      clearable
                      class="w-full"
                      :placeholder="line.feeName || 'Select definition'"
                      aria-label="Reuse definition"
                      @selected="useExistingDefinition(line, $event)"
                    />
                  </UFormField>

                  <button
                    v-else
                    type="button"
                    class="text-primary underline"
                    @click="editLine(form.lines.indexOf(line))"
                  >
                    {{ line.feeName || "New line definition" }}
                  </button>
                  <p v-if="!line.feeCatalogueId && line.feeCode" class="mt-1 text-xs text-muted">
                    {{ line.feeCode }}
                  </p>
                </div></template
              ><template #description-cell="{ row: { original: line } }"
                ><div class="min-w-44">
                  <UFormField
                    :ui="{ label: 'sr-only' }"
                    label="Invoice description"
                    class="min-w-0"
                  >
                    <UInput
                      v-model="line.description"
                      maxlength="500"
                      :placeholder="line.feeName"
                      class="w-full"
                    />
                  </UFormField></div></template
              ><template #receivableAccountCode-cell="{ row: { original: line } }"
                ><div class="whitespace-nowrap">
                  {{ line.receivableAccountCode }}
                  <p class="text-xs text-muted">
                    {{ line.revenueAccountCode
                    }}<span v-if="line.taxCode"> · {{ line.taxCode }}</span>
                  </p>
                </div></template
              ><template #amount-cell="{ row: { original: line } }"
                ><div class="min-w-36">
                  <UFormField
                    :ui="{ label: 'sr-only' }"
                    :label="isApplicationFee ? 'Application fee amount' : 'Amount'"
                    required
                    class="min-w-0"
                  >
                    <UInput
                      type="number"
                      v-model.number="line.amount"
                      :ui="{ base: 'text-right tabular-nums' }"
                      :min="0.01"
                      :step="0.01"
                      class="w-full"
                    />
                  </UFormField></div></template
              ><template #actions-cell="{ row: { original: line } }">
                <div class="flex justify-end">
                  <EmhareRowAction
                    icon="i-lucide-pencil"
                    label="Edit line item"
                    @click="editLine(form.lines.indexOf(line))"
                  />
                  <EmhareRowAction
                    v-if="!isApplicationFee"
                    icon="i-lucide-trash-2"
                    label="Remove fee line"
                    color="error"
                    :disabled="form.lines.length === 1"
                    @click="removeLine(form.lines.indexOf(line))"
                  />
                </div> </template
            ></EmharePaginatedTable>
          </div>
        </section>
      </form>
      <UModal
        v-if="editingLine"
        :open="true"
        :title="editingIndex === form.lines.length ? 'New line definition' : 'Edit line item'"
        @update:open="editingLine = null"
      >
        <template #body>
          <form id="edit-charge" class="grid gap-4 sm:grid-cols-2" @submit.prevent="applyLine">
            <p v-if="editingLine.feeCatalogueId" class="sm:col-span-2">
              {{ editingLine.feeCode }} · {{ editingLine.feeName }}
            </p>
            <UFormField
              v-if="!editingLine.feeCatalogueId"
              label="Fee code"
              required
              class="min-w-0"
            >
              <UInput
                v-model="editingLine.feeCode"
                maxlength="50"
                placeholder="TUITION"
                class="w-full"
              />
            </UFormField>
            <UFormField
              v-if="!editingLine.feeCatalogueId"
              label="Fee name"
              required
              class="min-w-0"
            >
              <UInput
                v-model="editingLine.feeName"
                maxlength="160"
                placeholder="Tuition"
                class="w-full"
              />
            </UFormField>
            <UFormField
              v-if="!editingLine.feeCatalogueId"
              label="Receivable account"
              required
              class="min-w-0"
            >
              <UInput
                v-model="editingLine.receivableAccountCode"
                maxlength="50"
                placeholder="AR-STUDENT"
                class="w-full"
              />
            </UFormField>
            <UFormField
              v-if="!editingLine.feeCatalogueId"
              label="Revenue account"
              required
              class="min-w-0"
            >
              <UInput
                v-model="editingLine.revenueAccountCode"
                maxlength="50"
                placeholder="REV-TUITION"
                class="w-full"
              />
            </UFormField>
            <UFormField v-if="!editingLine.feeCatalogueId" label="Tax code" class="min-w-0">
              <UInput v-model="editingLine.taxCode" maxlength="30" class="w-full" />
            </UFormField>
            <UFormField
              :label="isApplicationFee ? 'Application fee amount' : 'Amount'"
              required
              class="min-w-0"
            >
              <UInput
                type="number"
                v-model.number="editingLine.amount"
                :min="0.01"
                :step="0.01"
                class="w-full"
              />
            </UFormField>
            <UFormField label="Invoice description" class="min-w-0">
              <UInput
                v-model="editingLine.description"
                maxlength="500"
                :placeholder="editingLine.feeName"
                class="w-full"
              />
            </UFormField>

            <p v-if="lineError" role="alert" class="text-error sm:col-span-2">{{ lineError }}</p>
          </form></template
        ><template #footer
          ><div class="flex w-full justify-end gap-2">
            <UButton label="Cancel" color="neutral" variant="outline" @click="editingLine = null" />
            <UButton label="Apply to structure" type="submit" form="edit-charge" /></div
        ></template>
      </UModal>
    </template>
    <template #footer>
      <div class="flex w-full flex-wrap items-center justify-between gap-3">
        <div class="text-sm">
          Total
          <strong class="ml-3 text-base tabular-nums text-highlighted">
            {{
              new Intl.NumberFormat("en-ZW", {
                style: "currency",
                currency: form.transactionCurrencyCode,
              }).format(structureTotal)
            }}
          </strong>
        </div>
        <div class="flex gap-2">
          <UButton
            label="Cancel"
            color="neutral"
            variant="outline"
            :disabled="saving"
            @click="open = false"
          />
          <EmhareGuidedActionButton
            type="submit"
            form="fee-structure-form"
            icon="i-lucide-save"
            :label="submitLabel"
            :loading="saving"
            :disabled="saving"
            :guidance-instructions="guidance"
          />
        </div>
      </div>
    </template>
  </EmhareRecordDrawer>
</template>
