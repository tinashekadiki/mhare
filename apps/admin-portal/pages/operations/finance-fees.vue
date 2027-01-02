<script setup lang="ts">
import EmhareInfoTip from "@emhare/portal-shell/components/actions/EmhareInfoTip.vue";
import EmhareRowAction from "@emhare/portal-shell/components/actions/EmhareRowAction.vue";
import { useFinanceRegister } from "@emhare/portal-shell/composables/useFinanceRegister";
import EmhareFinanceSelect from "@emhare/portal-shell/components/domain/finance/EmhareFinanceSelect.vue";
import EmhareRemoteSelect from "@emhare/portal-shell/components/forms/EmhareRemoteSelect.vue";
import { requestRegisterPage } from "@emhare/portal-shell/utils/register-page";

import Swal from "sweetalert2";
import type { ApplicantCategoryOption } from "@emhare/portal-shell/types/admissions";
import type {
  FinanceChargeType,
  FinanceFeeCatalogueSummary,
  FinanceFeeRuleSummary,
  FinanceFeeScopeDimension,
  FinanceFeeContext,
  FinanceFeeStructureSummary,
  FinanceStudentDiscountSummary,
  FinanceStudentDiscountTargetType,
} from "@emhare/portal-shell/types/finance";

definePageMeta({ layout: "dashboard" });

type ScopeDraft = {
  scopeDimension: FinanceFeeScopeDimension;
  referenceId: string;
  referenceCode: string;
  referenceName: string;
};

const api = useEmhareApi();
const { overview: academicOverview, remember } = useAcademicSetup();
const { studyPeriodLabel } = useProgrammeStudyPeriod();
const toast = useToast();
const { showError } = useEmhareConfirm();
const auth = useEmhareAuth();
// ADR-0023: each section and action follows the permission behind it, so an administrator can
// grant, for example, fee-structure preparation without the rest of the catalogue.
const can = (permission: string) =>
  auth.isSystemAdministrator.value || auth.hasPermission(permission);
const canReadStructures = computed(() => can("FINANCE_FEE_STRUCTURE_READ"));
const canApproveStructures = computed(() => can("FINANCE_FEE_STRUCTURE_APPROVE"));
const canReadCatalogue = computed(() => can("FINANCE_FEE_CATALOGUE_READ"));
const canReadDiscounts = computed(() => can("FINANCE_STUDENT_DISCOUNT_READ"));
const canPrepareStructures = computed(() => can("FINANCE_FEE_STRUCTURE_CREATE"));
type StructureRow = FinanceFeeStructureSummary & {
  amount: number;
  unrated: boolean;
  lineCount: number;
};
type FeeRow = {
  id: string;
  catalogue: FinanceFeeCatalogueSummary;
  rule: FinanceFeeRuleSummary | null;
};

const filters = reactive({
  "application-fees": { status: "ALL", rating: "ALL" },
  structures: { status: "ALL", rating: "ALL" },
  "line-items": { status: "ALL", rating: "ALL" },
  discounts: { status: "ALL", rating: "ALL" },
});
type RegisterTab = keyof typeof filters;
const activeRegisterTab = ref<RegisterTab>(
  canReadStructures.value
    ? "application-fees"
    : canReadCatalogue.value
      ? "line-items"
      : "discounts",
);
const currentFilters = computed(() => filters[activeRegisterTab.value]);
function filterParams(tab: RegisterTab) {
  const { status, rating } = filters[tab];
  return {
    ...(status.startsWith("PRICE_") ? { priceStatus: status.slice(6) } : { status }),
    rating: rating === "ALL" ? undefined : rating,
  };
}
const applications = useFinanceRegister<StructureRow>("structures", "fee-structures", () => ({
  application: true,
  ...filterParams("application-fees"),
}));
const structures = useFinanceRegister<StructureRow>("structures", "fee-structures", () => ({
  application: false,
  ...filterParams("structures"),
}));
const discounts = useFinanceRegister<FinanceStudentDiscountSummary>(
  "discounts",
  "student-discount-rules",
  () => filterParams("discounts"),
);
const catalogueAction = useFinanceRegister<FinanceFeeCatalogueSummary>(
  "catalogues",
  "fee-catalogues",
  () => ({ id: new URLSearchParams(window.location.search).get("recordId"), size: 1 }),
);
const feeLines = useFinanceRegister<FeeRow>(
  "feeLines",
  "fee-rules",
  () => filterParams("line-items"),
  (row) => ({
    id: row.id,
    catalogue: { ...row, id: row.catalogueId },
    rule: row.ruleId
      ? (row.rule ?? {
          ...row,
          id: row.ruleId,
          status: row.ruleStatus,
          version: row.ruleRevision,
          scopes: JSON.parse(row.scopeDetails ?? "[]"),
        })
      : null,
  }),
);
const applicantCategories = ref<ApplicantCategoryOption[]>([]);
const loading = ref(false);
const saving = ref(false);
const operatingId = ref<string | null>(null);

const selectedCatalogue = ref<FinanceFeeCatalogueSummary | null>(null);
const catalogueModalOpen = ref(false);
const ruleModalOpen = ref(false);
const structureDrawerOpen = ref(false);
const structureDrawerContext = ref<FinanceFeeContext>("APPLICATION");
const discountDrawerOpen = ref(false);

const catalogueForm = reactive({
  code: "",
  name: "",
  description: "",
  chargeType: "PROGRAMME" as FinanceChargeType,
  receivableAccountCode: "",
  revenueAccountCode: "",
  taxCode: "",
});
const ruleForm = reactive({
  transactionCurrencyCode: "USD",
  transactionAmount: 0,
  effectiveFrom: "",
  effectiveUntil: "",
  scopes: [emptyScope()] as ScopeDraft[],
});
const discountForm = reactive({
  code: "",
  name: "",
  academicUnitId: "",
  programmeId: "",
  programmeLevelId: "",
  programmeStudyLevel: "",
  targetType: "ALL_FEES" as FinanceStudentDiscountTargetType,
  feeCatalogueId: "",
  discountPercentage: 0,
  authorityReference: "",
  effectiveFrom: "",
  effectiveUntil: "",
});

const chargeTypeItems = [
  "APPLICATION",
  "PROGRAMME",
  "MODULE",
  "ACCOMMODATION",
  "DINING",
  "GRADUATION",
  "OTHER",
].map((value) => ({ label: title(value), value }));
const scopeDimensionItems = [
  "GLOBAL",
  "ACADEMIC_PERIOD",
  "APPLICATION_TYPE",
  "PROGRAMME_LEVEL",
  "APPLICANT_CATEGORY",
  "PROGRAMME",
  "MODULE",
  "ACCOMMODATION_TYPE",
  "DINING_PLAN",
  "GRADUATION",
].map((value) => ({ label: title(value), value }));
const statusItems = [
  { label: "All statuses", value: "ALL" },
  { label: "Draft", value: "DRAFT" },
  { label: "Active", value: "ACTIVE" },
  { label: "Retired", value: "RETIRED" },
];

const priceStatuses = [
  ...statusItems.map((item) =>
    item.value === "ALL" ? item : { ...item, label: item.label + " definition" },
  ),
  { label: "Awaiting approval", value: "PRICE_DRAFT" },
  { label: "Approved price", value: "PRICE_APPROVED" },
  { label: "Awaiting rate", value: "PRICE_PENDING_RATE" },
  { label: "Retired price", value: "PRICE_RETIRED" },
];
const ratingItems = [
  { label: "All rates", value: "ALL" },
  { label: "Rate available", value: "RATED" },
  { label: "Awaiting exchange rate", value: "UNRATED" },
];
const applicationTab = computed(() => activeRegisterTab.value === "application-fees");
const schedules = computed(() => (applicationTab.value ? applications : structures));
const scheduleColumns = computed(() => [
  { accessorKey: "name", header: applicationTab.value ? "Application fee" : "Structure" },
  { accessorKey: "programmeLevelName", header: "Applies to" },
  { accessorKey: "effectiveFrom", header: "Effective dates" },
  { accessorKey: "amount", header: "Total" },
  ...(applicationTab.value ? [{ id: "posting", header: "Posting accounts" }] : []),
  { accessorKey: "status", header: "Status" },
  { id: "actions", header: "Actions" },
]);
const registers = {
  "application-fees": applications,
  structures,
  "line-items": feeLines,
  discounts,
};
watch(filters, () =>
  registers[activeRegisterTab.value]
    .refresh()
    .catch((error) => showError("Could not filter fees", api.errorMessage(error))),
);
const currencyItems = [
  { label: "USD · base currency", value: "USD" },
  { label: "ZWG · effective rate required", value: "ZWG" },
];
const discountTargetItems = [
  { label: "All fee lines", value: "ALL_FEES" },
  { label: "One fee line", value: "FEE_LINE" },
];
const registerTabs = computed(() => [
  ...(canReadStructures.value
    ? [
        {
          label: "Application fees",
          value: "application-fees",
          icon: "i-lucide-file-check-2",
        },
        {
          label: "Student fee structures",
          value: "structures",
          icon: "i-lucide-layers-3",
        },
      ]
    : []),
  ...(canReadCatalogue.value
    ? [
        {
          label: "Line-item catalogue",
          value: "line-items",
          icon: "i-lucide-list-tree",
        },
      ]
    : []),
  ...(canReadDiscounts.value
    ? [
        {
          label: "Student discounts",
          value: "discounts",
          icon: "i-lucide-badge-percent",
        },
      ]
    : []),
]);

const academicUnitItems = computed(() =>
  (academicOverview.value?.academicUnits ?? [])
    .filter((unit) => unit.status === "ACTIVE")
    .map((unit) => ({ label: `${unit.code} · ${unit.name}`, value: unit.id })),
);
const programmeItems = computed(() =>
  (academicOverview.value?.programmes ?? [])
    .filter(
      (programme) =>
        programme.status === "ACTIVE" &&
        programme.programmeLevelId === discountForm.programmeLevelId &&
        (!discountForm.academicUnitId ||
          programme.owningAcademicUnitId === discountForm.academicUnitId),
    )
    .map((programme) => ({ label: `${programme.code} · ${programme.name}`, value: programme.id })),
);

const selectedDiscountProgramme = computed(() =>
  (academicOverview.value?.programmes ?? []).find(
    (programme) => programme.id === discountForm.programmeId,
  ),
);
const maximumLevelPeriods = ref(2);
watch(
  () => discountForm.programmeLevelId,
  async (programmeLevelId) => {
    maximumLevelPeriods.value = 2;
    if (!programmeLevelId) return;
    try {
      const page = await requestRegisterPage<{ maximumDurationPeriods: number }>(
        api,
        "programmes",
        { programmeLevelId, size: 1, sort: "maximumDurationPeriods", direction: "desc" },
      );
      if (programmeLevelId === discountForm.programmeLevelId)
        maximumLevelPeriods.value = page.items[0]?.maximumDurationPeriods ?? 2;
    } catch (error) {
      await showError("Study levels unavailable", api.errorMessage(error));
    }
  },
);
const maximumDiscountStudyPeriods = computed(
  () => selectedDiscountProgramme.value?.maximumDurationPeriods ?? maximumLevelPeriods.value,
);
const programmeStudyLevelItems = computed(() =>
  Array.from({ length: maximumDiscountStudyPeriods.value }, (_, index) => {
    const periodNumber = index + 1;
    const year = Math.ceil(periodNumber / 2);
    const semester = ((periodNumber - 1) % 2) + 1;
    return {
      label: `${year}.${semester} · ${studyPeriodLabel(periodNumber)}`,
      value: `${year}.${semester}`,
    };
  }),
);
const discountFormValid = computed(() =>
  Boolean(
    discountForm.code.trim() &&
    discountForm.name.trim() &&
    discountForm.discountPercentage > 0 &&
    discountForm.discountPercentage < 100 &&
    discountForm.authorityReference.trim() &&
    discountForm.effectiveFrom &&
    discountForm.programmeLevelId &&
    discountForm.programmeStudyLevel &&
    (discountForm.targetType === "ALL_FEES" || discountForm.feeCatalogueId) &&
    (!selectedDiscountProgramme.value ||
      selectedDiscountProgramme.value.programmeLevelId === discountForm.programmeLevelId),
  ),
);

const ruleFormValid = computed(
  () =>
    ruleForm.transactionAmount > 0 &&
    Boolean(ruleForm.effectiveFrom) &&
    ruleForm.scopes.length > 0 &&
    ruleForm.scopes.every(
      (scope) =>
        scope.scopeDimension === "GLOBAL" ||
        Boolean(
          scope.referenceName.trim() && (scope.referenceId.trim() || scope.referenceCode.trim()),
        ),
    ),
);

onMounted(load);

async function load() {
  loading.value = true;
  try {
    // Each register loads only for those who may read it; a failure in one must not hide the others.
    const query = new URLSearchParams(window.location.search);
    await Promise.all([
      canReadStructures.value ? applications.refresh() : null,
      canReadStructures.value ? structures.refresh() : null,
      canReadCatalogue.value ? feeLines.refresh().catch(() => null) : null,
      canReadCatalogue.value &&
      query.get("recordKind") === "fee-catalogues" &&
      query.get("recordId")
        ? catalogueAction.refresh()
        : null,
      canReadDiscounts.value ? discounts.refresh().catch(() => null) : null,
      api
        .request<ApplicantCategoryOption[]>("/api/admissions/applications/applicant-categories")
        .then((rows) => {
          applicantCategories.value = rows;
        })
        .catch(() => []),
    ]);
  } catch (error) {
    await showError("Fee catalogue register could not be loaded", api.errorMessage(error));
  } finally {
    loading.value = false;
  }
}

function openDiscountDrawer() {
  Object.assign(discountForm, {
    code: "",
    name: "",
    academicUnitId: "",
    programmeId: "",
    programmeLevelId: "",
    programmeStudyLevel: "",
    targetType: "ALL_FEES",
    feeCatalogueId: "",
    discountPercentage: 0,
    authorityReference: "",
    effectiveFrom: "",
    effectiveUntil: "",
  });
  discountDrawerOpen.value = true;
}

const applicationDefaults = ref<FinanceFeeCatalogueSummary[]>([]);
async function openStructureDrawer(context: FinanceFeeContext) {
  applicationDefaults.value = [];
  if (context === "APPLICATION" && canReadCatalogue.value) {
    try {
      applicationDefaults.value = (
        await requestRegisterPage<FinanceFeeCatalogueSummary>(
          api,
          "/api/finance/registers/catalogues",
          { chargeType: "APPLICATION", excludeStatus: "RETIRED", size: 2, lookup: true },
        )
      ).items;
    } catch (error) {
      await showError("Fee definitions could not be loaded", api.errorMessage(error));
    }
  }
  structureDrawerContext.value = context;
  structureDrawerOpen.value = true;
}

function changeDiscountTarget() {
  if (discountForm.targetType === "ALL_FEES") discountForm.feeCatalogueId = "";
}

watch(
  () => [discountForm.programmeLevelId, discountForm.academicUnitId],
  () => {
    if (
      discountForm.programmeId &&
      !programmeItems.value.some((item) => item.value === discountForm.programmeId)
    ) {
      discountForm.programmeId = "";
    }
    if (
      discountForm.programmeStudyLevel &&
      !programmeStudyLevelItems.value.some(
        (item) => item.value === discountForm.programmeStudyLevel,
      )
    ) {
      discountForm.programmeStudyLevel = "";
    }
  },
);

async function academicUnitDepth(unitId: string) {
  const units = academicOverview.value?.academicUnits ?? [];
  let depth = 1;
  let unit = units.find((item) => item.id === unitId);
  const visited = new Set<string>();
  while (unit?.parentId && !visited.has(unit.id)) {
    visited.add(unit.id);
    depth++;
    const parentId: string = unit.parentId;
    unit =
      units.find((item) => item.id === parentId) ??
      (
        await requestRegisterPage<(typeof units)[number]>(api, "academicUnits", {
          id: parentId,
          size: 1,
        })
      ).items[0];
    if (!unit) throw new Error("Academic unit parent not found.");
  }
  return depth;
}

async function createDiscount() {
  if (!discountFormValid.value) return;
  const overview = academicOverview.value;
  if (!overview) {
    await showError("Student discount could not be created", "Academic setup has not loaded.");
    return;
  }
  const academicUnit = overview.academicUnits.find(
    (item) => item.id === discountForm.academicUnitId,
  );
  const programme = overview.programmes.find((item) => item.id === discountForm.programmeId);
  const programmeLevel = overview.programmeLevels.find(
    (item) => item.id === discountForm.programmeLevelId,
  );
  if (!programmeLevel || !["UG", "PG"].includes(programmeLevel.code.toUpperCase())) {
    await showError(
      "Student discount could not be created",
      "Select a valid UG or PG programme level.",
    );
    return;
  }
  saving.value = true;
  try {
    await api.request("/api/finance/student-discounts", {
      method: "POST",
      body: {
        code: discountForm.code.trim(),
        name: discountForm.name.trim(),
        academicUnitId: academicUnit?.id ?? null,
        academicUnitCode: academicUnit?.code ?? null,
        academicUnitName: academicUnit?.name ?? null,
        academicUnitDepth: academicUnit ? await academicUnitDepth(academicUnit.id) : 0,
        programmeId: programme?.id ?? null,
        programmeCode: programme?.code ?? null,
        programmeName: programme?.name ?? null,
        programmeLevelId: programmeLevel.id,
        programmeLevelCode: programmeLevel.code,
        programmeLevelName: programmeLevel.name,
        programmeStudyLevel: discountForm.programmeStudyLevel,
        targetType: discountForm.targetType,
        feeCatalogueId: discountForm.targetType === "FEE_LINE" ? discountForm.feeCatalogueId : null,
        discountPercentage: discountForm.discountPercentage,
        authorityReference: discountForm.authorityReference.trim(),
        effectiveFrom: new Date(discountForm.effectiveFrom).toISOString(),
        effectiveUntil: discountForm.effectiveUntil
          ? new Date(discountForm.effectiveUntil).toISOString()
          : null,
      },
    });
    discountDrawerOpen.value = false;
    await load();
    toast.add({ title: "Draft student discount created", color: "success" });
  } catch (error) {
    await showError("Student discount could not be created", api.errorMessage(error));
  } finally {
    saving.value = false;
  }
}

async function moveDiscount(
  discount: FinanceStudentDiscountSummary,
  action: "activate" | "retire",
) {
  const activating = action === "activate";
  const result = await Swal.fire({
    title: activating ? "Activate student discount?" : "Retire student discount?",
    text: activating
      ? "Confirm the authority, percentage, target, scope, and effective window."
      : "The discount will no longer apply to new billing events.",
    input: "textarea",
    inputLabel: activating ? "Approval evidence" : "Retirement reason",
    showCancelButton: true,
    confirmButtonText: activating ? "Activate discount" : "Retire discount",
    confirmButtonColor: "#006633",
    inputValidator: (value) => (value.trim() ? undefined : "A complete reason is required."),
  });
  if (!result.isConfirmed || !result.value?.trim()) return;
  await perform(
    discount.id,
    () =>
      api.request(`/api/finance/student-discounts/${discount.id}/${action}`, {
        method: "POST",
        body: { reason: result.value.trim(), expectedVersion: discount.version },
      }),
    activating ? "Student discount activated" : "Student discount retired",
  );
}

async function moveStructure(structure: FinanceFeeStructureSummary, action: "activate" | "retire") {
  const activating = action === "activate";
  const result = await Swal.fire({
    title: activating ? "Activate complete fee structure?" : "Retire fee structure?",
    text: activating
      ? "Verify the scope, every line amount, posting account, effective window, and total. Activation makes this complete schedule eligible for billing."
      : "The structure will stop matching new billing events. Existing invoices remain unchanged.",
    input: "textarea",
    inputLabel: activating ? "Schedule approval evidence" : "Retirement reason",
    inputPlaceholder: "Record the approved fee schedule reference and checks performed.",
    icon: activating ? "question" : "warning",
    showCancelButton: true,
    confirmButtonText: activating ? "Activate structure" : "Retire structure",
    confirmButtonColor: "#006633",
    inputValidator: (value) => (value.trim() ? undefined : "A complete reason is required."),
  });
  if (!result.isConfirmed || !result.value?.trim()) return;
  await perform(
    structure.id,
    () =>
      api.request(`/api/finance/fee-structures/${structure.id}/${action}`, {
        method: "POST",
        body: { reason: result.value.trim(), expectedVersion: structure.version },
      }),
    activating ? "Fee structure activated" : "Fee structure retired",
  );
}

function openCatalogueModal() {
  Object.assign(catalogueForm, {
    code: "",
    name: "",
    description: "",
    chargeType: "PROGRAMME",
    receivableAccountCode: "",
    revenueAccountCode: "",
    taxCode: "",
  });
  catalogueModalOpen.value = true;
}

async function createCatalogue() {
  if (
    !catalogueForm.code.trim() ||
    !catalogueForm.name.trim() ||
    !catalogueForm.receivableAccountCode.trim() ||
    !catalogueForm.revenueAccountCode.trim()
  )
    return;
  saving.value = true;
  try {
    await api.request("/api/finance/fee-catalogues", {
      method: "POST",
      body: {
        ...catalogueForm,
        taxCode: catalogueForm.taxCode.trim() || null,
        description: catalogueForm.description.trim() || null,
      },
    });
    catalogueModalOpen.value = false;
    await load();
    toast.add({ title: "Draft fee definition created", color: "success" });
  } catch (error) {
    await showError("Fee definition could not be created", api.errorMessage(error));
  } finally {
    saving.value = false;
  }
}

async function moveCatalogue(catalogue: FinanceFeeCatalogueSummary, action: "activate" | "retire") {
  const activating = action === "activate";
  const result = await Swal.fire({
    title: activating ? "Activate fee definition?" : "Retire fee definition?",
    text: activating
      ? "Confirm the charge classification and posting accounts before approving pricing."
      : "Retirement prevents new pricing from being approved; historical billings retain this definition.",
    input: "textarea",
    inputLabel: activating ? "Activation control evidence" : "Retirement reason",
    inputPlaceholder: "Record the policy, account, and approval evidence.",
    icon: activating ? "question" : "warning",
    showCancelButton: true,
    confirmButtonText: activating ? "Activate definition" : "Retire definition",
    confirmButtonColor: "#006633",
    inputValidator: (value) => (value.trim() ? undefined : "A complete reason is required."),
  });
  if (!result.isConfirmed || !result.value?.trim()) return;
  await perform(
    catalogue.id,
    () =>
      api.request(`/api/finance/fee-catalogues/${catalogue.id}/${action}`, {
        method: "POST",
        body: { reason: result.value.trim(), expectedVersion: catalogue.version },
      }),
    activating ? "Fee definition activated" : "Fee definition retired",
  );
}

function openRuleModal(catalogue: FinanceFeeCatalogueSummary) {
  selectedCatalogue.value = catalogue;
  Object.assign(ruleForm, {
    transactionCurrencyCode: "USD",
    transactionAmount: 0,
    effectiveFrom: "",
    effectiveUntil: "",
    scopes: [emptyScope()],
  });
  ruleModalOpen.value = true;
}

function addScope() {
  if (ruleForm.scopes.some((scope) => scope.scopeDimension === "GLOBAL")) return;
  ruleForm.scopes.push(emptyScope("ACADEMIC_PERIOD"));
}

function removeScope(index: number) {
  if (ruleForm.scopes.length > 1) ruleForm.scopes.splice(index, 1);
}

function changeScopeDimension(scope: ScopeDraft) {
  scope.referenceId = "";
  scope.referenceCode = "";
  scope.referenceName = "";
  if (scope.scopeDimension === "GLOBAL") ruleForm.scopes.splice(0, ruleForm.scopes.length, scope);
}

async function createRule() {
  if (!selectedCatalogue.value || !ruleFormValid.value) return;
  saving.value = true;
  try {
    await api.request(`/api/finance/fee-catalogues/${selectedCatalogue.value.id}/rules`, {
      method: "POST",
      body: {
        transactionCurrencyCode: ruleForm.transactionCurrencyCode,
        transactionAmount: ruleForm.transactionAmount,
        effectiveFrom: new Date(ruleForm.effectiveFrom).toISOString(),
        effectiveUntil: ruleForm.effectiveUntil
          ? new Date(ruleForm.effectiveUntil).toISOString()
          : null,
        scopes: ruleForm.scopes.map((scope) => ({
          scopeDimension: scope.scopeDimension,
          referenceId: scope.referenceId.trim() || null,
          referenceCode: scope.referenceCode.trim() || null,
          referenceName: scope.referenceName.trim() || null,
        })),
      },
    });
    ruleModalOpen.value = false;
    await load();
    toast.add({
      title:
        ruleForm.transactionCurrencyCode === "USD"
          ? "Draft effective price created"
          : "Foreign-currency price captured for rating",
      color: "success",
    });
  } catch (error) {
    await showError("Effective price could not be created", api.errorMessage(error));
  } finally {
    saving.value = false;
  }
}

async function rateRule(rule: FinanceFeeRuleSummary) {
  await perform(
    rule.id,
    () =>
      api.request(
        `/api/finance/fee-catalogues/rules/${rule.id}/rate?expectedVersion=${rule.version}`,
        { method: "POST" },
      ),
    "Effective exchange rate applied",
  );
}

async function moveRule(rule: FinanceFeeRuleSummary, action: "approve" | "retire") {
  const approving = action === "approve";
  const result = await Swal.fire({
    title: approving ? "Approve effective price?" : "Retire effective price?",
    text: approving
      ? "Approval makes this rated amount available to matching billing events. Overlapping approved prices are rejected."
      : "Retirement stops future billing events from selecting this price; posted transactions are unchanged.",
    input: "textarea",
    inputLabel: approving ? "Price approval evidence" : "Retirement reason",
    inputPlaceholder: "Record the authorised fee schedule and verification performed.",
    icon: approving ? "question" : "warning",
    showCancelButton: true,
    confirmButtonText: approving ? "Approve price" : "Retire price",
    confirmButtonColor: "#006633",
    inputValidator: (value) => (value.trim() ? undefined : "A complete reason is required."),
  });
  if (!result.isConfirmed || !result.value?.trim()) return;
  await perform(
    rule.id,
    () =>
      api.request(`/api/finance/fee-catalogues/rules/${rule.id}/${action}`, {
        method: "POST",
        body: { reason: result.value.trim(), expectedVersion: rule.version },
      }),
    approving ? "Effective price approved" : "Effective price retired",
  );
}

async function perform(id: string, action: () => Promise<unknown>, successTitle: string) {
  operatingId.value = id;
  try {
    await action();
    await load();
    toast.add({ title: successTitle, color: "success" });
  } catch (error) {
    await showError("Finance operation could not be completed", api.errorMessage(error));
  } finally {
    operatingId.value = null;
  }
}

function emptyScope(scopeDimension: FinanceFeeScopeDimension = "GLOBAL"): ScopeDraft {
  return { scopeDimension, referenceId: "", referenceCode: "", referenceName: "" };
}
function title(value: string) {
  return value
    .toLowerCase()
    .split("_")
    .map((word) => word.charAt(0).toUpperCase() + word.slice(1))
    .join(" ");
}
function ruleScopeLabel(rule: FinanceFeeRuleSummary) {
  return rule.scopes
    .map((scope) =>
      scope.scopeDimension === "GLOBAL"
        ? "All eligible records"
        : `${title(scope.scopeDimension)} · ${scope.referenceCode || scope.referenceName || ""}`,
    )
    .join(" · ");
}
function money(value: number | null | undefined, currency = "USD") {
  return value == null
    ? "Unrated"
    : new Intl.NumberFormat("en-ZW", { style: "currency", currency }).format(value);
}
function date(value: string | null | undefined) {
  return value
    ? new Intl.DateTimeFormat("en-ZW", { dateStyle: "medium" }).format(new Date(value))
    : "Open ended";
}
function catalogueColour(status: FinanceFeeCatalogueSummary["status"]) {
  return status === "ACTIVE" ? "success" : status === "DRAFT" ? "warning" : "neutral";
}
function ruleColour(status: FinanceFeeRuleSummary["status"]) {
  return status === "APPROVED"
    ? "success"
    : status === "PENDING_RATE"
      ? "error"
      : status === "DRAFT"
        ? "warning"
        : "neutral";
}
function structureColour(status: FinanceFeeStructureSummary["status"]) {
  return status === "ACTIVE" ? "success" : status === "DRAFT" ? "warning" : "neutral";
}
function structureScope(structure: FinanceFeeStructureSummary) {
  if (structure.feeContext === "ACCOMMODATION") return "Global accommodation rate";
  if (structure.scopeType === "INSTITUTION") return "Institution default";
  const scope = `${title(structure.scopeType)} · ${structure.scopeReferenceCode ? `${structure.scopeReferenceCode} · ` : ""}${structure.scopeReferenceName ?? ""}`;
  return scope;
}
function structureTotal(structure: FinanceFeeStructureSummary) {
  return (structure as StructureRow).amount;
}
function structureHasUnratedLines(structure: FinanceFeeStructureSummary) {
  return Boolean((structure as StructureRow).unrated);
}
function applicationFeeCategory(structure: FinanceFeeStructureSummary) {
  if (!structure.applicantCategoryCode) return "All applicant categories";
  return (
    applicantCategories.value.find((category) => category.code === structure.applicantCategoryCode)
      ?.label ?? title(structure.applicantCategoryCode)
  );
}

type ReviewRecord = {
  id: string;
  name: string;
  code: string;
  status: string;
  description?: string;
  createdAt?: string;
  activatedAt?: string;
  activationReason?: string;
  retiredAt?: string;
  retirementReason?: string;
  priceCreatedAt?: string;
  approvedAt?: string;
  approvalReason?: string;
  priceRetiredAt?: string;
  priceRetirementReason?: string;
};
const review = ref<{
  record: ReviewRecord;
  structure?: StructureRow;
  discount?: FinanceStudentDiscountSummary;
  price?: FinanceFeeRuleSummary | null;
} | null>(null);
const reviewTab = ref("details");
const reviewLines = useFinanceRegister<{ id: string }>("structureLines", undefined, () => ({
  structureId: review.value?.structure?.id,
}));
const reviewHistory = computed(() => {
  const record = review.value!.record;
  return [
    { label: "Created", time: record.createdAt },
    { label: "Activated", time: record.activatedAt, reason: record.activationReason },
    { label: "Price created", time: record.priceCreatedAt },
    { label: "Price approved", time: record.approvedAt, reason: record.approvalReason },
    { label: "Price retired", time: record.priceRetiredAt, reason: record.priceRetirementReason },
    { label: "Retired", time: record.retiredAt, reason: record.retirementReason },
  ]
    .filter((entry) => entry.time || entry.reason)
    .sort((a, b) => String(a.time).localeCompare(String(b.time)));
});
function openReview(selection: NonNullable<typeof review.value>, history = false) {
  review.value = selection;
  reviewTab.value = history ? "history" : "details";
  if (selection.structure) {
    reviewLines.items = [];
    reviewLines.total = 0;
    void reviewLines
      .refresh()
      .catch((error) => showError("Fee lines could not be loaded", api.errorMessage(error)));
  }
}
const { bindWorkflow } = useCompactRegisterAction();
bindWorkflow(
  "fee-structures",
  () => [...applications.action, ...structures.action],
  {
    activate: (record) => moveStructure(record, "activate"),
    retire: (record) => moveStructure(record, "retire"),
  },
  (record) => ({
    Status: record.status,
    "Has unrated lines": String(structureHasUnratedLines(record)),
  }),
  (record) => {
    activeRegisterTab.value =
      record.feeContext === "APPLICATION" ? "application-fees" : "structures";
  },
);
bindWorkflow(
  "fee-catalogues",
  () => [...catalogueAction.action, ...feeLines.items.map((item) => item.catalogue)],
  {
    activate: (record) => moveCatalogue(record, "activate"),
    "add-price": openRuleModal,
  },
  undefined,
  () => {
    activeRegisterTab.value = "line-items";
  },
);
bindWorkflow(
  "fee-rules",
  () => feeLines.action.flatMap((item) => (item.rule ? [item.rule] : [])),
  {
    rate: async (record) => {
      const result = await Swal.fire({
        title: "Apply effective exchange rate?",
        text: "Use the approved exchange rate effective for this fee price.",
        showCancelButton: true,
        confirmButtonText: "Apply rate",
      });
      if (result.isConfirmed) await rateRule(record);
    },
    approve: (record) => moveRule(record, "approve"),
    retire: (record) => moveRule(record, "retire"),
  },
  undefined,
  () => {
    activeRegisterTab.value = "line-items";
  },
);
bindWorkflow(
  "student-discount-rules",
  () => discounts.action,
  {
    activate: (record) => moveDiscount(record, "activate"),
    retire: (record) => moveDiscount(record, "retire"),
  },
  undefined,
  () => {
    activeRegisterTab.value = "discounts";
  },
);
</script>

<template>
  <UDashboardPanel>
    <template #header>
      <UDashboardNavbar title="Fee catalogue">
        <template #right>
          <UButton
            icon="i-lucide-refresh-cw"
            color="neutral"
            variant="outline"
            aria-label="Refresh"
            :loading="loading"
            @click="load"
            ><span class="hidden sm:inline">Refresh</span></UButton
          >
          <UButton
            v-if="activeRegisterTab === 'application-fees' && canPrepareStructures"
            icon="i-lucide-file-plus-2"
            aria-label="Configure application fee"
            @click="openStructureDrawer('APPLICATION')"
            ><span class="hidden sm:inline">Configure application fee</span></UButton
          >
          <UButton
            v-else-if="activeRegisterTab === 'line-items' && can('FINANCE_FEE_CATALOGUE_CREATE')"
            icon="i-lucide-list-plus"
            aria-label="New line definition"
            @click="openCatalogueModal"
            ><span class="hidden sm:inline">New line definition</span></UButton
          >
          <UButton
            v-else-if="activeRegisterTab === 'discounts' && can('FINANCE_STUDENT_DISCOUNT_CREATE')"
            icon="i-lucide-badge-percent"
            aria-label="New student discount"
            @click="openDiscountDrawer"
            ><span class="hidden sm:inline">New student discount</span></UButton
          >
          <UButton
            v-else-if="activeRegisterTab === 'structures' && canPrepareStructures"
            icon="i-lucide-plus"
            aria-label="New student fee structure"
            @click="openStructureDrawer('ACADEMIC')"
            ><span class="hidden sm:inline">New student fee structure</span></UButton
          >
        </template>
      </UDashboardNavbar>
    </template>
    <template #body>
      <div class="min-w-0 space-y-3">
        <UTabs
          v-model="activeRegisterTab"
          :items="registerTabs"
          color="primary"
          variant="pill"
          :content="false"
        />

        <EmharePaginatedTable
          v-if="canReadStructures && (applicationTab || activeRegisterTab === 'structures')"
          :key="activeRegisterTab"
          :aria-label="applicationTab ? 'Application fees' : 'Student fee structures'"
          class="rounded-lg border border-default"
          :data="schedules.items"
          :total-records="schedules.total"
          :load-page="schedules.loadPage"
          :report="schedules.report"
          :report-filters="schedules.reportFilters"
          :loading="loading"
          :columns="scheduleColumns"
        >
          <template #toolbar>
            <USelect
              class="min-w-36"
              aria-label="Status"
              v-model="currentFilters.status"
              :items="statusItems"
            />
            <USelect
              class="min-w-32 max-w-56"
              aria-label="Exchange rate"
              v-model="currentFilters.rating"
              :items="ratingItems"
            />
          </template>
          <template #name-cell="{ row: { original: structure } }">
            <button
              type="button"
              class="text-left font-medium text-primary underline decoration-primary/40 underline-offset-4 hover:decoration-current"
              @click="openReview({ record: structure, structure })"
            >
              {{ structure.name }}
            </button>
            <p class="text-xs text-muted">{{ structure.code }}</p></template
          >
          <template #programmeLevelName-cell="{ row: { original: structure } }">
            <span :title="structure.programmeLevelCode">{{
              structure.programmeLevelName || structure.programmeLevelCode
            }}</span>
            <div class="text-xs text-muted">
              {{ applicationTab ? applicationFeeCategory(structure) : structureScope(structure) }}
            </div>
          </template>
          <template #amount-cell="{ row: { original: structure } }">
            <span class="block text-right whitespace-nowrap font-semibold tabular-nums">{{
              money(structureTotal(structure), structure.transactionCurrencyCode)
            }}</span>
            <div v-if="structureHasUnratedLines(structure)" class="text-xs text-error">
              Exchange rate required
            </div>
            <p v-else-if="!applicationTab" class="text-right text-xs text-muted">
              {{ structure.lineCount }} {{ structure.lineCount === 1 ? "charge" : "charges" }}
            </p></template
          >
          <template #effectiveFrom-cell="{ row: { original: structure } }">
            {{ date(structure.effectiveFrom) }}
            <div class="text-xs text-muted">
              {{
                structure.effectiveUntil ? "Until " + date(structure.effectiveUntil) : "No end date"
              }}
            </div>
          </template>
          <template #posting-cell="{ row: { original: structure } }">
            {{ structure.receivableAccountCode }}
            <p class="text-xs text-muted">{{ structure.revenueAccountCode }}</p>
          </template>
          <template #status-cell="{ row: { original: structure } }">
            <UBadge
              :label="structure.status"
              :color="structureColour(structure.status)"
              variant="subtle"
            />
          </template>
          <template #actions-cell="{ row: { original: structure } }">
            <div class="flex justify-end gap-1">
              <EmhareRowAction
                icon="i-lucide-list"
                label="Review charges"
                @click="openReview({ record: structure, structure })"
              />
              <EmhareRowAction
                icon="i-lucide-history"
                label="Approval history"
                @click="openReview({ record: structure, structure }, true)"
              />
              <UDropdownMenu
                v-if="applicationTab && canApproveStructures && structure.status === 'ACTIVE'"
                :items="[
                  {
                    label: 'Application types',
                    to: '/operations/application-types',
                    icon: 'i-lucide-file-check-2',
                  },
                  {
                    label: 'Retire',
                    icon: 'i-lucide-archive',
                    onSelect: () => moveStructure(structure, 'retire'),
                  },
                ]"
              >
                <UButton
                  icon="i-lucide-ellipsis"
                  aria-label="More actions"
                  color="neutral"
                  variant="ghost"
                /> </UDropdownMenu
              ><template v-else>
                <EmhareRowAction
                  v-if="canApproveStructures && structure.status === 'DRAFT'"
                  label="Verify and activate"
                  icon="i-lucide-stamp"
                  :loading="operatingId === structure.id"
                  :disabled="structureHasUnratedLines(structure)"
                  @click="moveStructure(structure, 'activate')"
                />
                <EmhareRowAction
                  v-else-if="applicationTab && structure.status === 'ACTIVE'"
                  label="Application types"
                  icon="i-lucide-arrow-right"
                  color="neutral"
                  to="/operations/application-types"
                />
                <EmhareRowAction
                  icon="i-lucide-archive"
                  v-if="canApproveStructures && structure.status === 'ACTIVE'"
                  label="Retire"
                  color="neutral"
                  :loading="operatingId === structure.id"
                  @click="moveStructure(structure, 'retire')"
                />
              </template></div
          ></template>
          <template #empty>{{
            loading
              ? "Loading…"
              : applicationTab
                ? "No application fees configured"
                : "No student fee structures configured"
          }}</template>
        </EmharePaginatedTable>
        <EmharePaginatedTable
          v-else-if="canReadCatalogue && activeRegisterTab === 'line-items'"
          class="rounded-lg border border-default"
          :loading="loading"
          :data="feeLines.items"
          :total-records="feeLines.total"
          :load-page="feeLines.loadPage"
          :report="feeLines.report"
          :report-filters="feeLines.reportFilters"
          :columns="[
            { accessorKey: 'definition', header: 'Definition' },
            { accessorKey: 'posting', header: 'Posting' },
            { accessorKey: 'scope', header: 'Scope' },
            { accessorKey: 'transactionAmount', header: 'Transaction' },
            { accessorKey: 'baseAmount', header: 'USD base' },
            { accessorKey: 'effectiveFrom', header: 'Effective dates' },
            { accessorKey: 'state', header: 'Status' },
            { id: 'actions', header: 'Actions' },
          ]"
          :query-fields="{
            definition: ['catalogue.code', 'catalogue.name', 'catalogue.chargeType'],
            posting: [
              'catalogue.receivableAccountCode',
              'catalogue.revenueAccountCode',
              'catalogue.taxCode',
            ],
            scope: (row) =>
              row.rule
                ? row.rule.ruleVersion + ' ' + ruleScopeLabel(row.rule)
                : 'No effective price',
            transactionAmount: ['rule.transactionAmount', 'rule.transactionCurrencyCode'],
            baseAmount: ['rule.baseAmount', 'rule.ratingStatus'],
            effectiveFrom: ['rule.effectiveFrom', 'rule.effectiveUntil'],
            state: ['catalogue.status', 'rule.status'],
          }"
          ><template #toolbar>
            <USelect
              class="min-w-36"
              aria-label="Status"
              v-model="currentFilters.status"
              :items="priceStatuses"
            />
            <USelect
              class="min-w-32 max-w-56"
              aria-label="Exchange rate"
              v-model="currentFilters.rating"
              :items="ratingItems"
            />
          </template>
          <template #definition-cell="{ row: { original: row } }">
            <button
              type="button"
              class="text-left font-medium text-primary underline decoration-primary/40 underline-offset-4 hover:decoration-current"
              @click="openReview({ record: row.catalogue, price: row.rule })"
            >
              {{ row.catalogue.name }}
            </button>
            <p class="text-xs text-muted">
              {{ row.catalogue.code }} · {{ title(row.catalogue.chargeType) }}
            </p>
          </template>
          <template #posting-cell="{ row: { original: row } }">
            <p>{{ row.catalogue.receivableAccountCode }}</p>
            <p class="text-xs text-muted">
              {{ row.catalogue.revenueAccountCode
              }}<span v-if="row.catalogue.taxCode"> · {{ row.catalogue.taxCode }}</span>
            </p>
          </template>
          <template #scope-cell="{ row: { original: row } }">
            <template v-if="row.rule"
              ><p class="font-medium">
                <EmhareCompactRecordLink kind="fee-rules" :record-id="row.rule.id">
                  Price version {{ row.rule.ruleVersion }}
                </EmhareCompactRecordLink>
              </p>
              <p class="mt-1 max-w-[330px] text-xs text-muted">
                {{ ruleScopeLabel(row.rule) }}
              </p></template
            ><span v-else class="text-muted">No effective price</span>
          </template>
          <template #transactionAmount-cell="{ row: { original: row } }"
            ><div class="font-medium">
              {{
                row.rule ? money(row.rule.transactionAmount, row.rule.transactionCurrencyCode) : "—"
              }}
            </div></template
          >
          <template #baseAmount-cell="{ row: { original: row } }">
            <template v-if="row.rule"
              ><p
                :class="
                  row.rule.ratingStatus === 'UNRATED'
                    ? 'font-medium text-error'
                    : 'font-medium text-success'
                "
              >
                {{ money(row.rule.baseAmount, row.rule.baseCurrencyCode) }}
              </p>
              <p v-if="row.rule.ratingStatus === 'UNRATED'" class="text-xs text-error">
                Rate required
              </p></template
            >
            <span v-else>—</span>
          </template>
          <template #effectiveFrom-cell="{ row: { original: row } }">
            <template v-if="row.rule"
              ><p>{{ date(row.rule.effectiveFrom) }}</p>
              <p class="text-xs text-muted">{{ date(row.rule.effectiveUntil) }}</p></template
            ><span v-else>—</span>
          </template>
          <template #state-cell="{ row: { original: row } }">
            <UBadge
              :label="row.rule ? row.rule.status.replace('_', ' ') : row.catalogue.status"
              :color="
                row.rule ? ruleColour(row.rule.status) : catalogueColour(row.catalogue.status)
              "
              variant="subtle"
            />
            <p v-if="!row.rule" class="text-xs text-muted">Definition</p>
          </template>
          <template #actions-cell="{ row: { original: row } }">
            <div class="flex justify-end gap-1">
              <EmhareRowAction
                label="Approval history"
                icon="i-lucide-history"
                @click="openReview({ record: row.catalogue, price: row.rule }, true)"
              />
              <EmhareRowAction
                icon="i-lucide-circle-check"
                v-if="can('FINANCE_FEE_CATALOGUE_APPROVE') && row.catalogue.status === 'DRAFT'"
                label="Activate"
                :loading="operatingId === row.catalogue.id"
                @click="moveCatalogue(row.catalogue, 'activate')"
              /><EmhareRowAction
                icon="i-lucide-plus"
                v-if="can('FINANCE_FEE_PRICE_CREATE') && row.catalogue.status === 'ACTIVE'"
                label="Add price"
                color="neutral"
                @click="openRuleModal(row.catalogue)"
              /><EmhareRowAction
                icon="i-lucide-percent"
                v-if="can('FINANCE_FEE_PRICE_RATE') && row.rule?.status === 'PENDING_RATE'"
                label="Apply rate"
                :loading="operatingId === row.rule.id"
                @click="rateRule(row.rule)"
              /><EmhareRowAction
                icon="i-lucide-check"
                v-if="can('FINANCE_FEE_PRICE_APPROVE') && row.rule?.status === 'DRAFT'"
                label="Approve"
                :loading="operatingId === row.rule.id"
                @click="moveRule(row.rule, 'approve')"
              /><EmhareRowAction
                icon="i-lucide-archive"
                v-if="can('FINANCE_FEE_PRICE_APPROVE') && row.rule?.status === 'APPROVED'"
                label="Retire price"
                color="neutral"
                :loading="operatingId === row.rule.id"
                @click="moveRule(row.rule, 'retire')"
              />
            </div>
          </template>
          <template #empty>No fee definitions match</template></EmharePaginatedTable
        >
        <EmharePaginatedTable
          v-else-if="canReadDiscounts && activeRegisterTab === 'discounts'"
          class="rounded-lg border border-default"
          :loading="loading"
          :data="discounts.items"
          :total-records="discounts.total"
          :load-page="discounts.loadPage"
          :report="discounts.report"
          :report-filters="discounts.reportFilters"
          :columns="[
            { accessorKey: 'code', header: 'Discount' },
            { accessorKey: 'scope', header: 'Priority scope' },
            { accessorKey: 'targetType', header: 'Fee target' },
            { accessorKey: 'eligibility', header: 'Eligibility' },
            { accessorKey: 'discountPercentage', header: 'Reduction' },
            { accessorKey: 'effectiveFrom', header: 'Effective dates' },
            { accessorKey: 'status', header: 'Status' },
            { id: 'actions', header: 'Actions' },
          ]"
          :query-fields="{
            code: ['code', 'name', 'authorityReference'],
            scope: (row) =>
              row.programmeId
                ? 'Programme ' + row.programmeCode + ' ' + row.programmeName
                : row.academicUnitId
                  ? 'Academic unit ' + row.academicUnitCode + ' ' + row.academicUnitName
                  : 'Global All matching students',
            targetType: (row) =>
              (row.targetType === 'ALL_FEES' ? 'All fee lines' : row.feeCode) +
              ' ' +
              (row.feeName ?? ''),
            eligibility: ['programmeLevelCode', 'programmeLevelName', 'programmeStudyLevel'],
            effectiveFrom: ['effectiveFrom', 'effectiveUntil'],
          }"
          ><template #toolbar>
            <USelect
              class="min-w-36"
              aria-label="Status"
              v-model="currentFilters.status"
              :items="statusItems"
            />
          </template>
          <template #code-cell="{ row: { original: discount } }">
            <button
              type="button"
              class="text-left font-medium text-primary underline decoration-primary/40 underline-offset-4 hover:decoration-current"
              @click="openReview({ record: discount, discount })"
            >
              {{ discount.name }}
            </button>
            <p class="text-xs text-muted">{{ discount.code }}</p>
          </template>
          <template #scope-cell="{ row: { original: discount } }">
            <p class="font-medium">
              {{
                discount.programmeId
                  ? "Programme"
                  : discount.academicUnitId
                    ? "Academic unit"
                    : "Global"
              }}
            </p>
            <p v-if="discount.programmeId" class="text-xs text-muted">
              {{ discount.programmeCode }} · {{ discount.programmeName }}
            </p>
            <p v-if="discount.academicUnitId" class="text-xs text-muted">
              {{ discount.academicUnitCode }} · {{ discount.academicUnitName }}
            </p>
            <p v-if="!discount.programmeId && !discount.academicUnitId" class="text-xs text-muted">
              All matching students
            </p>
          </template>
          <template #targetType-cell="{ row: { original: discount } }">
            <p class="font-medium">
              {{ discount.targetType === "ALL_FEES" ? "All fee lines" : discount.feeCode }}
            </p>
            <p v-if="discount.feeName" class="text-xs text-muted">
              {{ discount.feeName }}
            </p>
          </template>
          <template #eligibility-cell="{ row: { original: discount } }">
            <p class="font-medium">
              {{ discount.programmeLevelCode }} · {{ discount.programmeLevelName }}
            </p>
            <p class="text-xs text-muted">Study level {{ discount.programmeStudyLevel }}</p>
          </template>
          <template #discountPercentage-cell="{ row: { original: discount } }"
            ><div class="text-right font-semibold tabular-nums">
              {{ discount.discountPercentage }}%
            </div></template
          >
          <template #effectiveFrom-cell="{ row: { original: discount } }">
            <p>{{ date(discount.effectiveFrom) }}</p>
            <p class="text-xs text-muted">{{ date(discount.effectiveUntil) }}</p>
          </template>
          <template #status-cell="{ row: { original: discount } }">
            <UBadge
              :label="discount.status"
              :color="structureColour(discount.status)"
              variant="subtle"
            />
          </template>
          <template #actions-cell="{ row: { original: discount } }">
            <div class="flex justify-end gap-1">
              <EmhareRowAction
                label="View details"
                icon="i-lucide-list"
                @click="openReview({ record: discount, discount })"
              />
              <EmhareRowAction
                label="Approval history"
                icon="i-lucide-history"
                @click="openReview({ record: discount, discount }, true)"
              />
              <EmhareRowAction
                icon="i-lucide-circle-check"
                v-if="can('FINANCE_STUDENT_DISCOUNT_APPROVE') && discount.status === 'DRAFT'"
                label="Activate"
                :loading="operatingId === discount.id"
                @click="moveDiscount(discount, 'activate')"
              /><EmhareRowAction
                icon="i-lucide-archive"
                v-if="can('FINANCE_STUDENT_DISCOUNT_APPROVE') && discount.status === 'ACTIVE'"
                label="Retire"
                color="neutral"
                :loading="operatingId === discount.id"
                @click="moveDiscount(discount, 'retire')"
              />
            </div>
          </template>
          <template #empty>No student discounts configured</template></EmharePaginatedTable
        >
      </div>
    </template>
  </UDashboardPanel>

  <EmhareRecordDrawer
    v-if="review"
    :open="true"
    :title="review.record.name"
    width="xl"
    @update:open="review = null"
  >
    <template #body>
      <div class="space-y-4">
        <div class="flex items-center gap-3">
          <EmhareCompactRecordLink
            :kind="
              review.structure
                ? 'fee-structures'
                : review.discount
                  ? 'student-discount-rules'
                  : 'fee-catalogues'
            "
            :record-id="review.record.id"
            >{{ review.record.code }}</EmhareCompactRecordLink
          ><UBadge variant="subtle" :label="review.record.status" />
        </div>
        <p v-if="review.record.description">{{ review.record.description }}</p>
        <UTabs
          v-model="reviewTab"
          :content="false"
          :items="[
            { label: review.structure ? 'Line items' : 'Details', value: 'details' },
            { label: 'Approval history', value: 'history' },
          ]"
        />
        <template v-if="reviewTab === 'history'">
          <ol class="divide-y divide-default">
            <li v-for="entry in reviewHistory" :key="entry.label" class="py-3">
              <div class="flex justify-between gap-2">
                <strong>{{ entry.label }}</strong
                ><time v-if="entry.time" class="text-sm text-muted">{{
                  new Date(entry.time).toLocaleString("en-GB")
                }}</time>
              </div>
              <p v-if="entry.reason" class="mt-1 text-sm">{{ entry.reason }}</p>
            </li>
          </ol>
          <p v-if="!reviewHistory.length" class="text-muted">No approval history recorded</p>
        </template>
        <template v-else-if="review.structure">
          <p>
            {{ review.structure.programmeLevelName }} ·
            {{
              review.structure.feeContext === "APPLICATION"
                ? applicationFeeCategory(review.structure)
                : structureScope(review.structure)
            }}
          </p>
          <p class="text-sm text-muted">
            {{ date(review.structure.effectiveFrom) }} – {{ date(review.structure.effectiveUntil) }}
          </p>
          <div class="overflow-x-auto rounded-md border border-muted">
            <EmharePaginatedTable
              :data="reviewLines.items"
              :total-records="reviewLines.total"
              :load-page="reviewLines.loadPage"
              :report="reviewLines.report"
              :report-filters="reviewLines.reportFilters"
              :columns="[
                { accessorKey: 'lineNumber', header: 'Line item' },
                { accessorKey: 'description', header: 'Invoice description' },
                { accessorKey: 'receivableAccountCode', header: 'Posting accounts' },
                { accessorKey: 'transactionAmount', header: 'Amount' },
              ]"
              :query-fields="{
                lineNumber: ['lineNumber', 'feeName', 'feeCode'],
                receivableAccountCode: ['receivableAccountCode', 'revenueAccountCode', 'taxCode'],
              }"
              ><template #lineNumber-cell="{ row: { original: line } }">
                <p class="font-medium">
                  <EmhareCompactRecordLink kind="fee-rules" :record-id="line.id">
                    {{ line.lineNumber }}. {{ line.feeName }}
                  </EmhareCompactRecordLink>
                </p>
                <p class="font-mono text-xs text-muted">{{ line.feeCode }}</p>
              </template>
              <template #receivableAccountCode-cell="{ row: { original: line } }">
                <p>{{ line.receivableAccountCode }}</p>
                <p class="text-xs text-muted">
                  Revenue {{ line.revenueAccountCode
                  }}<span v-if="line.taxCode"> · {{ line.taxCode }}</span>
                </p>
              </template>
              <template #transactionAmount-cell="{ row: { original: line } }"
                ><div class="text-right">
                  <p class="font-semibold">
                    {{ money(line.transactionAmount, line.transactionCurrencyCode) }}
                  </p>
                  <p v-if="line.ratingStatus === 'UNRATED'" class="text-xs font-medium text-error">
                    Rate required
                  </p>
                </div></template
              >
            </EmharePaginatedTable>
          </div>
          <div class="flex justify-between font-semibold">
            <span>Total</span
            >{{ money(review.structure.amount, review.structure.transactionCurrencyCode) }}
          </div></template
        >
        <div v-else-if="review.discount" class="space-y-2">
          <p>
            {{ review.discount.discountPercentage }}% ·
            {{ review.discount.feeName || "All fee lines" }}
          </p>
          <p>
            {{ review.discount.programmeName || review.discount.academicUnitName || "Global" }} ·
            {{ review.discount.programmeLevelName }} · Study level
            {{ review.discount.programmeStudyLevel }}
          </p>
          <p>
            {{ date(review.discount.effectiveFrom) }} – {{ date(review.discount.effectiveUntil) }}
          </p>
          <p>Authority · {{ review.discount.authorityReference }}</p>
        </div>
        <div v-else-if="review.price" class="space-y-2">
          <p>Price version {{ review.price.ruleVersion }} · {{ title(review.price.status) }}</p>
          <p>{{ ruleScopeLabel(review.price) }}</p>
          <p>
            {{ money(review.price.transactionAmount, review.price.transactionCurrencyCode) }} ·
            {{ money(review.price.baseAmount) }} base
          </p>
          <p>{{ date(review.price.effectiveFrom) }} – {{ date(review.price.effectiveUntil) }}</p>
        </div>
        <p v-else>No effective price</p>
      </div></template
    >
    <template #footer
      ><UButton label="Close" color="neutral" variant="outline" @click="review = null"
    /></template>
  </EmhareRecordDrawer>
  <EmhareFeeStructureDrawer
    v-model:open="structureDrawerOpen"
    :initial-context="structureDrawerContext"
    :catalogues="applicationDefaults"
    :can-read-catalogue="canReadCatalogue"
    :academic-overview="academicOverview"
    @reference="remember"
    :applicant-categories="applicantCategories"
    @created="load"
  />

  <EmhareRecordDrawer
    v-model:open="discountDrawerOpen"
    presentation="page"
    width="wide"
    title="Create student discount"
  >
    <template #body>
      <div class="space-y-5">
        <section class="rounded-lg border border-muted p-4">
          <h3 class="font-semibold text-highlighted">Discount identity</h3>
          <div class="mt-4 grid gap-4 sm:grid-cols-2">
            <UFormField label="Discount code" required
              ><UInput
                v-model="discountForm.code"
                class="w-full"
                placeholder="ATTACHMENT-2026" /></UFormField
            ><UFormField label="Discount name" required
              ><UInput
                v-model="discountForm.name"
                class="w-full"
                placeholder="Student attachment discount"
            /></UFormField>
          </div>
          <UFormField label="Authority reference" required class="mt-4"
            ><UTextarea
              v-model="discountForm.authorityReference"
              class="w-full"
              :rows="2"
              placeholder="Committee minute, policy, circular, or approval reference"
          /></UFormField>
        </section>
        <section class="rounded-lg border border-muted p-4">
          <div class="flex items-center gap-1">
            <h3 class="font-semibold text-highlighted">Student applicability</h3>
            <EmhareInfoTip
              label="Discount priority"
              text="Leave both unit and programme blank for a global discount. A programme discount takes priority over unit and global discounts."
            />
          </div>
          <div class="mt-4 grid gap-4 sm:grid-cols-2">
            <UFormField label="Programme level" required
              ><EmhareRemoteSelect
                v-model="discountForm.programmeLevelId"
                resource="programmeLevels"
                :params="{ status: 'ACTIVE', codes: 'UG,PG' }"
                @selected="remember('programmeLevels', $event)"
                class="w-full"
                placeholder="Select UG or PG"
                aria-label="Programme level"
            /></UFormField>
            <UFormField label="Programme study level" required
              ><USelectMenu
                role="combobox"
                value-key="value"
                v-model="discountForm.programmeStudyLevel"
                :items="programmeStudyLevelItems"
                class="w-full"
                placeholder="Select, for example 3.1"
                aria-label="Programme study level"
                :disabled="!discountForm.programmeLevelId"
            /></UFormField>
            <UFormField label="Academic unit"
              ><EmhareRemoteSelect
                v-model="discountForm.academicUnitId"
                resource="academicUnits"
                :params="{ status: 'ACTIVE' }"
                :lookup="false"
                @selected="remember('academicUnits', $event)"
                clearable
                class="w-full"
                placeholder="All academic units"
            /></UFormField>
            <UFormField label="Programme"
              ><EmhareRemoteSelect
                v-model="discountForm.programmeId"
                resource="programmes"
                :params="{
                  status: 'ACTIVE',
                  ownerId: discountForm.academicUnitId,
                  programmeLevelId: discountForm.programmeLevelId,
                }"
                :lookup="false"
                @selected="remember('programmes', $event)"
                clearable
                class="w-full"
                placeholder="All programmes"
                :disabled="!discountForm.programmeLevelId"
            /></UFormField>
          </div>
          <div class="mt-4 grid gap-4 sm:grid-cols-2">
            <UFormField label="Apply reduction to" required
              ><USelect
                v-model="discountForm.targetType"
                :items="discountTargetItems"
                class="w-full"
                @update:model-value="changeDiscountTarget" /></UFormField
            ><UFormField v-if="discountForm.targetType === 'FEE_LINE'" label="Fee line" required
              ><EmhareFinanceSelect
                aria-label="Fee line"
                v-model="discountForm.feeCatalogueId"
                resource="catalogues"
                class="w-full"
                searchable
            /></UFormField>
          </div>
        </section>
        <section class="rounded-lg border border-muted p-4">
          <h3 class="font-semibold text-highlighted">Eligibility and effectivity</h3>
          <div class="mt-4 grid gap-4 sm:grid-cols-3">
            <UFormField label="Discount rate" description="Percentage" required
              ><UInput
                v-model.number="discountForm.discountPercentage"
                type="number"
                min="0.0001"
                max="99.9999"
                step="0.01"
                class="w-full"
                aria-label="Discount rate" /></UFormField
            ><UFormField label="Effective from" required
              ><UInput
                v-model="discountForm.effectiveFrom"
                type="datetime-local"
                class="w-full"
                aria-label="Effective from" /></UFormField
            ><UFormField label="Effective until"
              ><UInput
                v-model="discountForm.effectiveUntil"
                type="datetime-local"
                class="w-full"
                aria-label="Effective until"
            /></UFormField>
          </div>
        </section>
      </div>
    </template>
    <template #footer
      ><div class="flex w-full justify-end gap-2">
        <UButton
          label="Cancel"
          color="neutral"
          variant="outline"
          @click="discountDrawerOpen = false"
        /><EmhareGuidedActionButton
          label="Create draft discount"
          icon="i-lucide-save"
          :loading="saving"
          guidance-title="Discount details are incomplete"
          :guidance-instructions="[
            ...(!discountForm.code.trim() ? ['Enter a discount code.'] : []),
            ...(!discountForm.name.trim() ? ['Enter a discount name.'] : []),
            ...(!discountForm.authorityReference.trim() ? ['Record the approval authority.'] : []),
            ...(!discountForm.programmeLevelId ? ['Select UG or PG programme level.'] : []),
            ...(!discountForm.programmeStudyLevel
              ? ['Select the programme study level, such as 3.1 or 3.2.']
              : []),
            ...(discountForm.discountPercentage <= 0 || discountForm.discountPercentage >= 100
              ? ['Enter a discount rate greater than zero and less than 100.']
              : []),
            ...(!discountForm.effectiveFrom ? ['Enter the effective-from date and time.'] : []),
            ...(discountForm.targetType === 'FEE_LINE' && !discountForm.feeCatalogueId
              ? ['Select the fee line.']
              : []),
          ]"
          @click="createDiscount"
        /></div
    ></template>
  </EmhareRecordDrawer>

  <EmhareRecordDrawer
    presentation="page"
    v-model:open="catalogueModalOpen"
    title="Create fee definition"
  >
    <template #body
      ><div class="space-y-4">
        <div class="grid gap-4 sm:grid-cols-2">
          <UFormField label="Fee code" required
            ><UInput
              v-model="catalogueForm.code"
              class="w-full"
              placeholder="TUITION-UG" /></UFormField
          ><UFormField label="Charge type" required
            ><USelect v-model="catalogueForm.chargeType" :items="chargeTypeItems" class="w-full"
          /></UFormField>
        </div>
        <UFormField label="Fee name" required
          ><UInput
            v-model="catalogueForm.name"
            class="w-full"
            placeholder="Undergraduate tuition" /></UFormField
        ><UFormField label="Policy description"
          ><UTextarea v-model="catalogueForm.description" :rows="3" class="w-full"
        /></UFormField>
        <div class="grid gap-4 sm:grid-cols-2">
          <UFormField label="Receivable account code" required
            ><UInput
              v-model="catalogueForm.receivableAccountCode"
              class="w-full"
              placeholder="AR-STUDENT" /></UFormField
          ><UFormField label="Revenue account code" required
            ><UInput
              v-model="catalogueForm.revenueAccountCode"
              class="w-full"
              placeholder="REV-TUITION"
          /></UFormField>
        </div>
        <div class="grid gap-4 sm:grid-cols-2">
          <UFormField label="Tax code"
            ><UInput v-model="catalogueForm.taxCode" class="w-full" /></UFormField
          ><UFormField label="Base currency"
            ><UInput model-value="USD" disabled class="w-full"
          /></UFormField>
        </div></div
    ></template>
    <template #footer
      ><div class="flex w-full justify-end gap-2">
        <UButton
          label="Cancel"
          color="neutral"
          variant="outline"
          @click="catalogueModalOpen = false"
        /><EmhareGuidedActionButton
          label="Create draft definition"
          icon="i-lucide-save"
          :loading="saving"
          guidance-title="Fee definition details are incomplete"
          :guidance-instructions="[
            ...(!catalogueForm.code.trim() ? ['Enter a fee code.'] : []),
            ...(!catalogueForm.name.trim() ? ['Enter a fee name.'] : []),
            ...(!catalogueForm.receivableAccountCode.trim()
              ? ['Enter the receivable account code.']
              : []),
            ...(!catalogueForm.revenueAccountCode.trim()
              ? ['Enter the revenue account code.']
              : []),
          ]"
          @click="createCatalogue"
        /></div
    ></template>
  </EmhareRecordDrawer>

  <EmhareRecordDrawer
    presentation="page"
    v-model:open="ruleModalOpen"
    :title="`Add effective price · ${selectedCatalogue?.code ?? ''}`"
  >
    <template #body
      ><div class="space-y-5">
        <div class="grid gap-4 sm:grid-cols-3">
          <UFormField label="Transaction currency" required
            ><USelect
              v-model="ruleForm.transactionCurrencyCode"
              :items="currencyItems"
              class="w-full" /></UFormField
          ><UFormField label="Transaction amount" required
            ><UInput
              v-model.number="ruleForm.transactionAmount"
              type="number"
              min="0.01"
              step="0.01"
              class="w-full" /></UFormField
          ><UFormField label="Base currency"
            ><UInput model-value="USD" disabled class="w-full" /></UFormField
          ><UFormField label="Effective from" required
            ><UInput
              v-model="ruleForm.effectiveFrom"
              type="datetime-local"
              class="w-full" /></UFormField
          ><UFormField label="Effective until"
            ><UInput v-model="ruleForm.effectiveUntil" type="datetime-local" class="w-full"
          /></UFormField>
        </div>
        <UAlert
          v-if="ruleForm.transactionCurrencyCode !== 'USD'"
          color="warning"
          variant="soft"
          title="Foreign-currency price requires effective rate evidence"
          description="If Finance has not captured a valid rate for the effective date, this price remains unrated and cannot be approved or used for billing."
        />
        <section class="rounded-lg border border-muted">
          <div class="flex items-center justify-between border-b border-muted p-3">
            <div>
              <div class="flex items-center gap-1">
                <h3 class="font-medium">Applicability scope</h3>
                <EmhareInfoTip
                  label="Scope help"
                  text="Use one row per dimension. Global applies on its own."
                />
              </div>
            </div>
            <EmhareGuidedActionButton
              label="Add dimension"
              size="xs"
              icon="i-lucide-plus"
              color="neutral"
              variant="outline"
              guidance-title="Another scope dimension cannot be added"
              :guidance-instructions="
                ruleForm.scopes.some((scope) => scope.scopeDimension === 'GLOBAL')
                  ? [
                      'Global scope cannot be combined with another dimension. Change or remove the Global scope first.',
                    ]
                  : ruleForm.scopes.length >= 9
                    ? ['A price rule can contain at most nine scope dimensions.']
                    : []
              "
              @click="addScope"
            />
          </div>
          <div class="space-y-3 p-3">
            <div
              v-for="(scope, index) in ruleForm.scopes"
              :key="index"
              class="grid gap-3 rounded-md bg-muted/30 p-3 sm:grid-cols-[190px_1fr_1fr_auto]"
            >
              <UFormField label="Dimension" required
                ><USelect
                  v-model="scope.scopeDimension"
                  :items="scopeDimensionItems"
                  class="w-full"
                  @update:model-value="changeScopeDimension(scope)" /></UFormField
              ><template v-if="scope.scopeDimension !== 'GLOBAL'"
                ><UFormField label="Reference code or UUID" required
                  ><div class="grid grid-cols-2 gap-2">
                    <UInput v-model="scope.referenceCode" placeholder="Code" /><UInput
                      v-model="scope.referenceId"
                      placeholder="UUID"
                    /></div></UFormField
                ><UFormField label="Reference name" required
                  ><UInput v-model="scope.referenceName" class="w-full" /></UFormField
              ></template>
              <div v-else class="self-end pb-2 text-sm text-muted sm:col-span-2">
                Applies to every eligible record for this fee definition.
              </div>
              <EmhareGuidedActionButton
                icon="i-lucide-trash-2"
                color="error"
                variant="ghost"
                class="self-end"
                guidance-title="Scope cannot be removed"
                :guidance-instructions="
                  ruleForm.scopes.length === 1
                    ? ['A fee price must retain at least one applicability scope.']
                    : []
                "
                aria-label="Remove scope"
                @click="removeScope(index)"
              />
            </div>
          </div>
        </section></div
    ></template>
    <template #footer
      ><div class="flex w-full justify-end gap-2">
        <UButton
          label="Cancel"
          color="neutral"
          variant="outline"
          @click="ruleModalOpen = false"
        /><EmhareGuidedActionButton
          label="Create draft price"
          icon="i-lucide-calendar-plus"
          :loading="saving"
          guidance-title="Fee price details are incomplete"
          :guidance-instructions="[
            ...(ruleForm.transactionAmount <= 0
              ? ['Enter a transaction amount greater than zero.']
              : []),
            ...(!ruleForm.effectiveFrom ? ['Enter the effective-from date and time.'] : []),
            ...(!ruleForm.scopes.length ? ['Add at least one applicability scope.'] : []),
            ...(!ruleForm.scopes.every(
              (scope) =>
                scope.scopeDimension === 'GLOBAL' ||
                Boolean(
                  scope.referenceName.trim() &&
                  (scope.referenceId.trim() || scope.referenceCode.trim()),
                ),
            )
              ? ['Complete the reference name and code or UUID for every non-global scope.']
              : []),
          ]"
          @click="createRule"
        /></div
    ></template>
  </EmhareRecordDrawer>
</template>
