<script setup lang="ts">
import EmhareRowAction from "@emhare/portal-shell/components/actions/EmhareRowAction.vue";
import EmhareFinanceSelect from "@emhare/portal-shell/components/domain/finance/EmhareFinanceSelect.vue";
import { registerRecordsById, requestRegisterPage } from "@emhare/portal-shell/utils/register-page";
import { useServerRegister } from "@emhare/portal-shell/composables/useServerRegister";
import EmhareProgrammeScope, {
  type ProgrammeScope,
} from "@emhare/portal-shell/components/domain/admissions/EmhareProgrammeScope.vue";
import type { TableColumn } from "@nuxt/ui";
import type { AdmissionsApplicationTypeSummary } from "@emhare/portal-shell/types/admissions";
import type { ApplicationFeeStructureOption } from "@emhare/portal-shell/types/finance";

definePageMeta({ layout: "dashboard" });

function emptyProgrammeScope(): ProgrammeScope {
  return {
    programmeLevelIds: [],
    programmeTypeIds: [],
    academicUnitIds: [],
    excludedProgrammeIds: [],
  };
}
type RouteProgrammeMapping = {
  programmeId: string;
  programmeCode: string;
  programmeName: string;
};

type RouteSectionConfiguration = {
  id?: string;
  code: string;
  name: string;
  required: boolean;
  repeatable: boolean;
  minimumRecords: number;
  sortOrder: number;
};

type RouteDocumentConfiguration = {
  id?: string;
  code: string;
  name: string;
  required: boolean;
  sortOrder: number;
  captureSectionCode: "PERSONAL_DETAILS" | "QUALIFICATIONS" | "SUPPORTING_DOCUMENTS";
  applicantCategoryCodes: string[];
};

type ApplicationRouteConfiguration = {
  applicationTypeId: string;
  code: string;
  name: string;
  active: boolean;
  readyForActivation: boolean;
  readinessBlockers: string[];
  researchOnly?: boolean;
  referenceLetterRequired?: boolean;
  mandatorySectionCodes?: string[];
  fixedReferenceCount?: number | null;
  programmeScope?: ProgrammeScope;
  activeProgrammeCount: number;
  programmes: RouteProgrammeMapping[];
  sections: RouteSectionConfiguration[];
  suggestedSections?: RouteSectionConfiguration[];
  requiredDocumentCount: number;
  documents: RouteDocumentConfiguration[];
  feePolicyStatus: "UNCONFIGURED" | "FEE_STRUCTURE" | "FEE_FREE";
  version: number;
};

const api = useEmhareApi();
const toast = useToast();
const { showError, confirmAction } = useEmhareConfirm();
const { hasPermission } = useEmhareAuth();
const canManage = computed(() => hasPermission("ADMISSIONS_SETUP_MANAGE"));
const retiring = ref("");
const academicSetup = useAcademicSetup();

const feeStructures = ref<ApplicationFeeStructureOption[]>([]);
const feeStructuresError = ref("");
const loading = ref(false);

const saving = ref(false);
const drawerOpen = ref(false);
const routeConfigurationDrawerOpen = ref(false);
const loadingRouteConfiguration = ref(false);
const savingRouteConfiguration = ref(false);
const loadedRouteConfiguration = ref<ApplicationRouteConfiguration | null>(null);
const searchQuery = ref("");
const statusFilter = ref<"ALL" | "ACTIVE" | "INACTIVE" | "ARCHIVED">("ALL");

const applicationTypeForm = reactive({
  id: null as string | null,
  code: "",
  name: "",
  requiresEmploymentHistory: false,
  requiresReferees: false,
  financeFeeStructureId: "",
  active: false,
  originalActive: false,
  hasHistory: false,
  changeReason: "",
  expectedVersion: 0,
});

const routeConfigurationForm = reactive({
  applicationTypeId: "",
  hasHistory: false,
  researchOnly: false,
  referenceLetterRequired: false,
  programmeScope: emptyProgrammeScope(),
  programmeIds: [] as string[],
  sections: [] as RouteSectionConfiguration[],
  documents: [] as RouteDocumentConfiguration[],
  feeFree: false,
  feeFreeReason: "",
  activate: false,
  changeReason: "",
  expectedVersion: 0,
});

const columns: TableColumn<AdmissionsApplicationTypeSummary>[] = [
  { accessorKey: "code", header: "Code" },
  { accessorKey: "name", header: "Application type" },
  { accessorKey: "feeStructure", header: "Fee" },
  { accessorKey: "requirements", header: "Extra sections" },
  { accessorKey: "active", header: "Status" },
  { id: "actions", header: "Actions" },
];

const statusItems = [
  { label: "Current types", value: "ALL" },
  { label: "Active", value: "ACTIVE" },
  { label: "Inactive", value: "INACTIVE" },
  { label: "Archived", value: "ARCHIVED" },
];

const selectedFeeStructure = ref<{ id: string; code?: string | null; name?: string | null } | null>(
  null,
);
const noFeesAvailable = ref(false);
const activeAcademicProgrammes = computed(() =>
  (academicSetup.overview.value?.programmes ?? []).filter(
    (programme) => programme.status === "ACTIVE",
  ),
);

const editingApplicationType = computed(() => applicationTypeForm.id !== null);
const routes = useServerRegister(
  "applicationTypes",
  () =>
    ({
      ALL: {},
      ACTIVE: { active: true },
      INACTIVE: { active: false },
      ARCHIVED: { archived: true },
    })[statusFilter.value],
  searchQuery,
);
const loadError = computed(() => routes.error);
const formGuidance = computed(() => {
  const instructions: string[] = [];
  if (!applicationTypeForm.code.trim()) instructions.push("Enter a stable application type code.");
  else if (!/^[A-Za-z0-9_-]+$/.test(applicationTypeForm.code.trim()))
    instructions.push("Use only letters, numbers, hyphens, or underscores in the code.");
  if (!applicationTypeForm.name.trim())
    instructions.push("Enter the applicant-facing application type name.");
  if (applicationTypeForm.hasHistory && applicationTypeForm.changeReason.trim().length < 10) {
    instructions.push("Explain the change to this previously used type in at least 10 characters.");
  }
  return instructions;
});
const hasRules = computed(() =>
  Object.values(routeConfigurationForm.programmeScope).some((ids) => ids.length),
);
type ProgrammePreview = { programmeIds: string[]; programmeLevelIds: string[] };
const preview = ref<ProgrammePreview>();
const previewError = ref(false);
const sample = ref<{ id: string; code: string; name: string }[]>([]);
watch(
  () => ({
    ...routeConfigurationForm.programmeScope,
    includedProgrammeIds: routeConfigurationForm.programmeIds,
  }),
  async (selection, _, onCleanup) => {
    preview.value = undefined;
    previewError.value = false;
    sample.value = [];
    if (!hasRules.value) return;
    let current = true;
    onCleanup(() => {
      current = false;
    });
    try {
      const matches = await api.request<ProgrammePreview>(
        "/api/academic/lookups/route-programmes",
        { method: "POST", body: selection },
      );
      if (!current) return;
      preview.value = matches;
      const programmes = await registerRecordsById<{ id: string; code: string; name: string }>(
        api,
        "programmes",
        matches.programmeIds.slice(0, 25),
      );
      if (current) sample.value = programmes;
    } catch {
      if (current) previewError.value = true;
    }
  },
  { deep: true },
);
const routeConfigurationGuidance = computed(() => {
  const instructions: string[] = [];
  if (!hasRules.value && !routeConfigurationForm.programmeIds.length)
    instructions.push("Select a programme group or include an active programme.");
  if (hasRules.value && !preview.value?.programmeIds.length)
    instructions.push("Check the programme rules and exclusions before saving.");
  if (
    !routeConfigurationForm.documents.some(
      (document) => document.required && document.code.trim() && document.name.trim(),
    )
  ) {
    instructions.push("Define at least one required supporting document.");
  }
  if (routeConfigurationForm.feeFree && routeConfigurationForm.feeFreeReason.trim().length < 10) {
    instructions.push("Explain the audited fee-free decision in at least 10 characters.");
  }
  if (
    loadedRouteConfiguration.value?.feePolicyStatus === "UNCONFIGURED" &&
    !routeConfigurationForm.feeFree
  ) {
    instructions.push("Link a Finance fee structure or record an audited fee-free decision.");
  }
  if (
    routeConfigurationForm.hasHistory &&
    !routeConfigurationForm.feeFree &&
    routeConfigurationForm.changeReason.trim().length < 10
  ) {
    instructions.push("Explain the change to this previously used type in at least 10 characters.");
  }
  return instructions;
});

onMounted(async () => {
  await loadApplicationTypes();
  await routes.prepareAction(new URLSearchParams(window.location.search), "application-types");
});

async function loadApplicationTypes() {
  loading.value = true;

  await routes.refresh();
  loading.value = false;
}
const feeLookup = "/api/admissions/application-fee-structures";
watch(
  () => routes.items,
  async (rows, _, onCleanup) => {
    let stale = false;
    onCleanup(() => {
      stale = true;
    });
    feeStructures.value = [];
    try {
      const items = await registerRecordsById<ApplicationFeeStructureOption>(
        api,
        feeLookup,
        rows.map((item) => item.financeFeeStructureId),
      );
      if (!stale) feeStructures.value = items;
    } catch (error) {
      if (!stale) feeStructuresError.value = api.errorMessage(error);
    }
  },
);
async function checkAvailableFees() {
  feeStructuresError.value = "";
  noFeesAvailable.value = false;
  try {
    const page = await requestRegisterPage<ApplicationFeeStructureOption>(api, feeLookup, {
      size: 1,
    });
    noFeesAvailable.value = page.totalElements === 0;
  } catch (error) {
    feeStructuresError.value = api.errorMessage(error);
  }
}

function feeAmount(structure: ApplicationFeeStructureOption) {
  return `${structure.transactionCurrencyCode} ${Number(structure.totalTransactionAmount ?? 0).toFixed(2)}`;
}

function openCreateDrawer() {
  Object.assign(routeConfigurationForm, {
    programmeScope: emptyProgrammeScope(),
    programmeIds: [],
    researchOnly: false,
    referenceLetterRequired: false,
    feeFree: false,
  });
  selectedFeeStructure.value = null;
  void checkAvailableFees();
  Object.assign(applicationTypeForm, {
    id: null,
    code: "",
    name: "",
    requiresEmploymentHistory: false,
    requiresReferees: false,
    financeFeeStructureId: "",
    active: false,
    originalActive: false,
    hasHistory: false,
    changeReason: "",
    expectedVersion: 0,
  });
  drawerOpen.value = true;
}

function openEditDrawer(applicationType: AdmissionsApplicationTypeSummary) {
  if (!canManage.value || applicationType.archived) return;
  void checkAvailableFees();
  selectedFeeStructure.value = applicationType.financeFeeStructureId
    ? {
        id: applicationType.financeFeeStructureId,
        code: applicationType.financeFeeStructureCode,
        name: applicationType.financeFeeStructureName,
      }
    : null;
  Object.assign(applicationTypeForm, {
    id: applicationType.id,
    code: applicationType.code,
    name: applicationType.name,
    requiresEmploymentHistory: applicationType.requiresEmploymentHistory,
    requiresReferees: applicationType.requiresReferees,
    financeFeeStructureId: applicationType.financeFeeStructureId ?? "",
    active: applicationType.active,
    originalActive: applicationType.active,
    hasHistory: !!applicationType.hasHistory,
    changeReason: "",
    expectedVersion: applicationType.version,
  });
  drawerOpen.value = true;
}

function standardDocumentRequirements(): RouteDocumentConfiguration[] {
  return [
    {
      code: "NATIONAL_ID",
      name: "National ID",
      required: true,
      sortOrder: 10,
      captureSectionCode: "PERSONAL_DETAILS",
      applicantCategoryCodes: ["LOCAL"],
    },
    {
      code: "BIRTH_CERTIFICATE",
      name: "Birth Certificate",
      required: true,
      sortOrder: 20,
      captureSectionCode: "PERSONAL_DETAILS",
      applicantCategoryCodes: ["LOCAL"],
    },
    {
      code: "PASSPORT",
      name: "Passport",
      required: true,
      sortOrder: 30,
      captureSectionCode: "PERSONAL_DETAILS",
      applicantCategoryCodes: ["SADC", "INTERNATIONAL"],
    },
  ];
}

async function openRouteConfiguration(applicationType: AdmissionsApplicationTypeSummary) {
  routeConfigurationDrawerOpen.value = true;
  loadingRouteConfiguration.value = true;
  loadedRouteConfiguration.value = null;
  try {
    const [configuration] = await Promise.all([
      api.request<ApplicationRouteConfiguration>(
        `/api/admissions/application-types/${applicationType.id}/route-configuration`,
      ),
    ]);
    await academicSetup.ensureOverview({
      programmes: configuration.programmes.map((row) => row.programmeId),
    });
    loadedRouteConfiguration.value = configuration;
    Object.assign(routeConfigurationForm, {
      applicationTypeId: configuration.applicationTypeId,
      hasHistory: !!applicationType.hasHistory,
      researchOnly: configuration.researchOnly ?? false,
      referenceLetterRequired: configuration.referenceLetterRequired ?? false,
      programmeScope: { ...(configuration.programmeScope ?? emptyProgrammeScope()) },
      programmeIds: configuration.programmes.map((programme) => programme.programmeId),
      sections: [...configuration.sections, ...(configuration.suggestedSections ?? [])]
        .sort((first, second) => first.sortOrder - second.sortOrder)
        .map((section) => ({
          ...section,
          required: configuration.mandatorySectionCodes?.includes(section.code) || section.required,
          minimumRecords:
            section.code === "REFEREES"
              ? (configuration.fixedReferenceCount ?? section.minimumRecords)
              : section.minimumRecords,
        })),
      documents: (configuration.documents.length
        ? configuration.documents
        : standardDocumentRequirements()
      ).map((document) => ({
        ...document,
        captureSectionCode: document.captureSectionCode ?? "SUPPORTING_DOCUMENTS",
        applicantCategoryCodes: document.applicantCategoryCodes ?? [],
      })),
      feeFree: false,
      feeFreeReason: "",
      activate: configuration.active,
      changeReason: "",
      expectedVersion: configuration.version,
    });
  } catch (error) {
    routeConfigurationDrawerOpen.value = false;
    await showError("Route configuration could not be loaded", api.errorMessage(error));
  } finally {
    loadingRouteConfiguration.value = false;
  }
}

function addDocumentRequirement() {
  routeConfigurationForm.documents.push({
    code: "",
    name: "",
    required: true,
    sortOrder: (routeConfigurationForm.documents.length + 1) * 10,
    captureSectionCode: "SUPPORTING_DOCUMENTS",
    applicantCategoryCodes: [],
  });
}

const canRequireReferenceLetters = computed(() =>
  routeConfigurationForm.sections.some(
    (section) =>
      section.code === "REFEREES" && section.required && Number(section.minimumRecords) > 0,
  ),
);
const requireReferenceLetters = computed(
  () => canRequireReferenceLetters.value && routeConfigurationForm.referenceLetterRequired,
);

async function selectedMappings() {
  await academicSetup.ensureOverview({ programmes: routeConfigurationForm.programmeIds });
  const programmesById = new Map(
    activeAcademicProgrammes.value.map((programme) => [programme.id, programme]),
  );
  return routeConfigurationForm.programmeIds.map((programmeId) => {
    const programme = programmesById.get(programmeId);
    if (!programme) throw new Error("A selected Programme is no longer active in Academic Setup.");
    return { programmeId, programmeCode: programme.code, programmeName: programme.name };
  });
}

async function saveRouteConfiguration() {
  if (routeConfigurationGuidance.value.length || !loadedRouteConfiguration.value) return;
  savingRouteConfiguration.value = true;
  try {
    const programmes = await selectedMappings();
    const result = await api.request<ApplicationRouteConfiguration>(
      `/api/admissions/application-types/${routeConfigurationForm.applicationTypeId}/route-configuration`,
      {
        method: "PUT",
        body: {
          ...(hasRules.value || loadedRouteConfiguration.value.programmeScope
            ? { programmeScope: routeConfigurationForm.programmeScope }
            : {}),
          programmes,
          sections: routeConfigurationForm.sections.map((section) => ({
            ...section,
            minimumRecords: Number(section.minimumRecords),
            sortOrder: Number(section.sortOrder),
          })),
          documents: routeConfigurationForm.documents.map((document, index) => ({
            code: document.code.trim().toUpperCase(),
            name: document.name.trim(),
            required: document.required,
            sortOrder: (index + 1) * 10,
            captureSectionCode: document.captureSectionCode,
            applicantCategoryCodes: document.applicantCategoryCodes,
          })),
          feeFree: routeConfigurationForm.feeFree,
          feeFreeReason: routeConfigurationForm.feeFree
            ? routeConfigurationForm.feeFreeReason.trim()
            : null,
          activate: routeConfigurationForm.activate,
          ...(requireReferenceLetters.value !==
            Boolean(loadedRouteConfiguration.value.referenceLetterRequired) && {
            referenceLetterRequired: requireReferenceLetters.value,
          }),
          ...(routeConfigurationForm.researchOnly !==
            Boolean(loadedRouteConfiguration.value.researchOnly) && {
            researchOnly: routeConfigurationForm.researchOnly,
          }),
          ...(routeConfigurationForm.hasHistory && !routeConfigurationForm.feeFree
            ? { changeReason: routeConfigurationForm.changeReason.trim() }
            : {}),
          expectedVersion: routeConfigurationForm.expectedVersion,
        },
      },
    );
    await loadApplicationTypes();
    routeConfigurationDrawerOpen.value = false;
    toast.add({
      title: result.active ? "Application route activated" : "Route configuration saved",
      description: result.active
        ? `${result.name} is available when an open intake offers an eligible programme.`
        : `${result.name} remains inactive.`,
      color: "success",
      icon: result.active ? "i-lucide-circle-check-big" : "i-lucide-save",
    });
  } catch (error) {
    await showError("Route configuration could not be saved", api.errorMessage(error));
  } finally {
    savingRouteConfiguration.value = false;
  }
}

const newCode = computed(() => applicationTypeForm.code.trim().toUpperCase());
const fixedReferees = computed(
  () => (({ MBA: 3, EDUCATION: 3, POSTGRAD: 2 }) as Record<string, number>)[newCode.value],
);
const additionalSetup = computed(
  () =>
    !editingApplicationType.value &&
    (hasRules.value ||
      routeConfigurationForm.programmeIds.length > 0 ||
      routeConfigurationForm.feeFree ||
      routeConfigurationForm.researchOnly ||
      newLetterRequired.value),
);
const newLetterRequired = computed(
  () =>
    Boolean(fixedReferees.value || applicationTypeForm.requiresReferees) &&
    routeConfigurationForm.referenceLetterRequired,
);
const draftBlocked = computed(
  () =>
    formGuidance.value.length > 0 ||
    (!editingApplicationType.value &&
      routeConfigurationForm.feeFree &&
      applicationTypeForm.changeReason.trim().length < 10),
);
const activationHint = computed(() => {
  if (formGuidance.value.length) return formGuidance.value[0];
  if (
    hasRules.value
      ? !preview.value?.programmeIds.length
      : !routeConfigurationForm.programmeIds.length
  )
    return "Choose a group or include a programme.";
  if (!routeConfigurationForm.feeFree) {
    if (!selectedFeeStructure.value) return "Select a fee or record an exemption.";
    if (preview.value && preview.value.programmeLevelIds.length > 1)
      return "A fee requires a single programme level.";
  }
  if (draftBlocked.value) return "Enter a reason of at least 10 characters.";
  return "";
});

async function saveApplicationType(activate = false) {
  if (saving.value || draftBlocked.value || (activate && activationHint.value)) return;
  const applicationTypeId = applicationTypeForm.id;
  saving.value = true;
  try {
    const requestBody = applicationTypeId
      ? {
          name: applicationTypeForm.name.trim(),
          requiresEmploymentHistory:
            Boolean(fixedReferees.value) || applicationTypeForm.requiresEmploymentHistory,
          requiresReferees: Boolean(fixedReferees.value) || applicationTypeForm.requiresReferees,
          financeFeeStructureId: selectedFeeStructure.value?.id ?? null,
          financeFeeStructureCode: selectedFeeStructure.value?.code ?? null,
          financeFeeStructureName: selectedFeeStructure.value?.name ?? null,
          active: applicationTypeForm.active,
          ...(applicationTypeForm.hasHistory
            ? { changeReason: applicationTypeForm.changeReason.trim() }
            : {}),
          expectedVersion: applicationTypeForm.expectedVersion,
        }
      : {
          code: applicationTypeForm.code.trim().toUpperCase(),
          name: applicationTypeForm.name.trim(),
          requiresEmploymentHistory:
            Boolean(fixedReferees.value) || applicationTypeForm.requiresEmploymentHistory,
          requiresReferees: Boolean(fixedReferees.value) || applicationTypeForm.requiresReferees,
          financeFeeStructureId: selectedFeeStructure.value?.id ?? null,
          financeFeeStructureCode: selectedFeeStructure.value?.code ?? null,
          financeFeeStructureName: selectedFeeStructure.value?.name ?? null,
          active: false,
        };
    if (additionalSetup.value) {
      await api.request("/api/admissions/application-types/configured", {
        method: "POST",
        body: {
          type: requestBody,
          programmeScope: routeConfigurationForm.programmeScope,
          programmes: await selectedMappings(),
          activate,
          feeFree: routeConfigurationForm.feeFree,
          researchOnly: routeConfigurationForm.researchOnly,
          referenceLetterRequired: newLetterRequired.value,
          ...(routeConfigurationForm.feeFree
            ? { changeReason: applicationTypeForm.changeReason.trim() }
            : {}),
        },
      });
    } else
      await api.request(
        applicationTypeId
          ? `/api/admissions/application-types/${applicationTypeId}`
          : "/api/admissions/application-types",
        { method: applicationTypeId ? "PUT" : "POST", body: requestBody },
      );
    await loadApplicationTypes();
    drawerOpen.value = false;
    toast.add({
      title: activate
        ? "Application type activated"
        : `Application type ${applicationTypeId ? "updated" : "created"}`,
      description: activate
        ? "Applicants can use it when an open intake offers a matching programme."
        : applicationTypeForm.active
          ? "The route is available to applicants."
          : "The route remains inactive until it is activated.",
      color: "success",
      icon: "i-lucide-badge-check",
    });
  } catch (error) {
    await showError(
      `Application type could not be ${applicationTypeId ? "updated" : "created"}`,
      api.errorMessage(error),
    );
  } finally {
    saving.value = false;
  }
}

function setFeeFree(enabled: boolean) {
  routeConfigurationForm.feeFree = enabled;

  applicationTypeForm.financeFeeStructureId = "";
  selectedFeeStructure.value = null;
}

function requirementLabels(applicationType: AdmissionsApplicationTypeSummary) {
  const labels: string[] = [];
  if (applicationType.requiresEmploymentHistory) labels.push("Employment history");
  if (applicationType.requiresReferees) labels.push("Referees");
  return labels;
}

function statusLabel(row: AdmissionsApplicationTypeSummary) {
  return row.archived ? "Archived" : row.active ? "Active" : "Inactive";
}

async function retireType(row: AdmissionsApplicationTypeSummary) {
  const action = row.hasHistory ? "Archive" : "Delete";
  const confirmed = await confirmAction({
    title: action + " application type?",
    text: row.hasHistory
      ? row.code +
        " has linked records. Archiving closes it to new applications and keeps its history."
      : row.code + " has no linked records. Deleting it removes it from the register.",
    confirmButtonText: action,
    destructive: !row.hasHistory,
  });
  if (!confirmed) return;
  retiring.value = row.id;
  try {
    await api.request("/api/admissions/application-types/" + row.id + "/retire", {
      method: "POST",
      body: { action: action.toUpperCase(), expectedVersion: row.version },
    });
    toast.add({ title: row.code + (row.hasHistory ? " archived" : " deleted"), color: "success" });
  } catch (error) {
    await showError("Could not update application type", api.errorMessage(error));
  } finally {
    await loadApplicationTypes();
    retiring.value = "";
  }
}

function feeStructureLabel(applicationType: AdmissionsApplicationTypeSummary) {
  if (!applicationType.financeFeeStructureId)
    return applicationType.feePolicyStatus === "FEE_FREE" ? "No fee" : "Not set";
  const code = applicationType.financeFeeStructureCode;
  const name = applicationType.financeFeeStructureName;
  return [...new Set([code, name].filter(Boolean))].join(" · ") || "Linked";
}

function feeStructureDetail(applicationType: AdmissionsApplicationTypeSummary) {
  const structure = feeStructures.value.find(
    (item) => item.id === applicationType.financeFeeStructureId,
  );
  if (!structure) return "Stored Finance snapshot";
  const category = structure.applicantCategoryCode ? ` · ${structure.applicantCategoryCode}` : "";
  const level = structure.programmeLevelCode ? `${structure.programmeLevelCode} · ` : "";
  return `${feeAmount(structure)} · ${level}${structure.status}${category}`;
}

const { bind: bindCompactAction } = useCompactRegisterAction();
bindCompactAction("application-types", () => routes.actionItems, { edit: openEditDrawer });
</script>

<template>
  <UDashboardPanel>
    <template #header>
      <UDashboardNavbar title="Application types">
        <template #leading><UDashboardSidebarCollapse /></template>
        <template #right>
          <UButton
            label="Refresh"
            icon="i-lucide-refresh-cw"
            color="neutral"
            variant="outline"
            :loading="loading"
            @click="loadApplicationTypes"
          />
          <UButton
            v-if="canManage"
            label="New application type"
            variant="solid"
            icon="i-lucide-plus"
            color="primary"
            @click="openCreateDrawer"
          />
        </template>
      </UDashboardNavbar>
    </template>

    <template #body>
      <div class="min-w-0 space-y-3">
        <UAlert
          v-if="loadError"
          color="error"
          variant="soft"
          icon="i-lucide-circle-alert"
          title="Application types unavailable"
          :description="loadError"
        />

        <div class="flex flex-wrap items-center gap-2">
          <UInput
            v-model="searchQuery"
            icon="i-lucide-search"
            aria-label="Search code or name"
            placeholder="Search code or name"
            class="w-full sm:w-64"
          />
          <USelect
            v-model="statusFilter"
            :items="statusItems"
            value-key="value"
            class="w-40"
            aria-label="Filter by status"
          />
        </div>
        <div class="application-types overflow-hidden rounded-lg border border-default bg-default">
          <EmharePaginatedTable
            record-kind="application-types"
            record-column="name"
            v-bind="routes.table"
            :data="routes.items"
            :query-fields="{
              feeStructure: feeStructureLabel,
              requirements: (row) => requirementLabels(row).join(' ') || 'None',
              active: statusLabel,
            }"
            :columns="canManage && statusFilter !== 'ARCHIVED' ? columns : columns.slice(0, -1)"
            :loading="loading || routes.loading"
            sticky
          >
            <template #code-cell="{ row }">
              <span class="font-mono font-semibold text-primary">{{ row.original.code }}</span>
            </template>
            <template #feeStructure-cell="{ row }">
              <div class="max-w-xs">
                <span class="mobile-label">Fee</span>
                <p
                  :class="
                    row.original.financeFeeStructureId
                      ? 'font-medium text-highlighted'
                      : 'text-muted'
                  "
                >
                  {{ feeStructureLabel(row.original) }}
                </p>
                <p v-if="row.original.financeFeeStructureId" class="text-xs text-muted">
                  {{ feeStructureDetail(row.original) }}
                </p>
              </div>
            </template>
            <template #requirements-cell="{ row }">
              <span class="mobile-label">Extra sections</span>
              <span :class="{ 'text-muted': !requirementLabels(row.original).length }">
                {{ requirementLabels(row.original).join(", ") || "None" }}
              </span>
            </template>
            <template #active-cell="{ row }">
              <EmhareStatusPill
                :label="statusLabel(row.original)"
                :tone="row.original.active ? 'success' : 'neutral'"
              />
            </template>
            <template #actions-cell="{ row }">
              <div
                v-if="canManage && !row.original.archived"
                class="flex items-center gap-0.5 whitespace-nowrap max-sm:justify-between"
              >
                <EmhareRowAction
                  icon="i-lucide-sliders-horizontal"
                  label="Configure"
                  @click="openRouteConfiguration(row.original)"
                />
                <EmhareRowAction
                  icon="i-lucide-pencil"
                  label="Edit"
                  color="neutral"
                  @click="openEditDrawer(row.original)"
                />
                <EmhareRowAction
                  :icon="row.original.hasHistory ? 'i-lucide-archive' : 'i-lucide-trash-2'"
                  v-if="row.original.hasHistory != null"
                  :label="row.original.hasHistory ? 'Archive' : 'Delete'"
                  :color="row.original.hasHistory ? 'neutral' : 'error'"
                  :disabled="!!retiring"
                  :loading="retiring === row.original.id"
                  @click="retireType(row.original)"
                />
              </div>
            </template>
            <template #empty>
              <EmhareFeedbackState
                state="empty"
                title="No application types found"
                :description="
                  statusFilter !== 'ALL' || searchQuery || routes.counts.total
                    ? 'Adjust the search or status filter.'
                    : 'Create the first application type before opening applications.'
                "
              />
            </template>
          </EmharePaginatedTable>
        </div>
      </div>
    </template>
  </UDashboardPanel>

  <EmhareRecordDrawer
    v-model:open="drawerOpen"
    presentation="page"
    :title="editingApplicationType ? 'Edit application type' : 'Create application type'"
    :busy="saving"
    :submit-disabled="draftBlocked"
    :submit-disabled-reason="formGuidance.join(' ')"
    :submit-label="editingApplicationType ? 'Save changes' : 'Save draft'"
    @submit="saveApplicationType()"
  >
    <template #body>
      <form
        id="application-type-form"
        class="space-y-4 rounded-lg border border-default bg-default p-4 sm:p-5"
        @submit.prevent="saveApplicationType()"
      >
        <div class="grid gap-4 sm:grid-cols-[minmax(0,1fr)_minmax(0,2fr)]">
          <UFormField
            label="Code"
            :help="
              editingApplicationType
                ? 'Codes are permanent.'
                : 'Letters, numbers, hyphens or underscores.'
            "
            required
          >
            <UInput
              v-model="applicationTypeForm.code"
              :disabled="editingApplicationType"
              maxlength="50"
              placeholder="UNDERGRAD"
              class="w-full font-mono uppercase"
            />
          </UFormField>
          <UFormField label="Name" help="Shown to applicants." required>
            <UInput
              v-model="applicationTypeForm.name"
              maxlength="150"
              placeholder="Undergraduate"
              class="w-full"
            />
          </UFormField>
        </div>
        <div
          class="grid gap-4 border-y border-default py-4"
          :class="{ 'lg:grid-cols-[minmax(0,1.45fr)_minmax(0,1fr)]': !editingApplicationType }"
        >
          <div v-if="!editingApplicationType" class="min-w-0">
            <EmhareProgrammeScope
              v-model:scope="routeConfigurationForm.programmeScope"
              v-model:included="routeConfigurationForm.programmeIds"
              :checking="hasRules"
              close-on-select
              :expand-individual="false"
              :preview="preview"
              :preview-error="previewError"
              :sample="sample"
            />
            <p v-if="!hasRules" class="mt-2 text-xs text-muted">
              Only programmes on offer in the selected intake are available to applicants.
            </p>
          </div>
          <div
            class="min-w-0 space-y-4"
            :class="{ 'lg:border-l lg:border-default lg:pl-5': !editingApplicationType }"
          >
            <section class="space-y-2">
              <div class="flex flex-wrap items-center justify-between gap-2">
                <h3 class="font-semibold text-highlighted">Application fee</h3>
                <label
                  v-if="!editingApplicationType"
                  class="flex items-center gap-2 text-sm max-sm:min-h-11"
                  >No fee
                  <USwitch
                    :model-value="routeConfigurationForm.feeFree"
                    aria-label="Record fee-free decision"
                    @update:model-value="setFeeFree"
                  />
                </label>
              </div>
              <template v-if="editingApplicationType || !routeConfigurationForm.feeFree">
                <UFormField label="Fee structure">
                  <EmhareFinanceSelect
                    v-model="applicationTypeForm.financeFeeStructureId"
                    resource="applicationOptions"
                    @selected="selectedFeeStructure = $event ?? null"
                    value-key="value"
                    searchable
                    clearable
                    class="w-full"
                    placeholder="Select an application fee"
                  />
                </UFormField>
                <UAlert
                  v-if="feeStructuresError"
                  color="error"
                  title="Fee structures could not be loaded"
                  :description="feeStructuresError"
                />
                <UAlert
                  v-else-if="noFeesAvailable"
                  color="warning"
                  title="No application fee structures found"
                  description="Set up the application fee in Finance."
                />
              </template>
              <p v-else class="text-sm text-muted">
                Applicants will pay no application fee. Record the approval below.
              </p>
            </section>
            <section class="space-y-2 border-t border-default pt-4 text-sm">
              <h3 class="font-semibold text-highlighted">Applicant requirements</h3>
              <p v-if="fixedReferees" class="text-muted">
                {{ newCode }} requires employment history and {{ fixedReferees }} referees.<span
                  v-if="newCode === 'MBA'"
                >
                  Prior UZ study and professional achievements are also required.</span
                >
              </p>
              <template v-else>
                <label class="flex min-h-8 items-center justify-between gap-3 max-sm:min-h-11"
                  >Employment history<USwitch
                    v-model="applicationTypeForm.requiresEmploymentHistory"
                    aria-label="Require employment history"
                /></label>
                <label class="flex min-h-8 items-center justify-between gap-3 max-sm:min-h-11"
                  >Referees (2)<USwitch
                    v-model="applicationTypeForm.requiresReferees"
                    aria-label="Require referees"
                /></label>
              </template>
              <template v-if="!editingApplicationType">
                <label
                  v-if="fixedReferees || applicationTypeForm.requiresReferees"
                  class="flex min-h-8 items-center justify-between gap-3 max-sm:min-h-11"
                  >Confidential letters<USwitch
                    v-model="routeConfigurationForm.referenceLetterRequired"
                    aria-label="Require a confidential reference letter"
                /></label>
                <label class="flex min-h-8 items-center justify-between gap-3 max-sm:min-h-11"
                  >Research only (MPhil or DPhil)<USwitch
                    v-model="routeConfigurationForm.researchOnly"
                    aria-label="Research-only route"
                /></label>
                <details class="pt-1 text-muted">
                  <summary class="cursor-pointer font-medium text-primary">
                    Standard sections and documents
                  </summary>
                  <p class="mt-2">
                    Personal details, next of kin, qualifications, programme choices, supporting
                    documents, payment and declaration.
                  </p>
                  <p class="mt-2">
                    Local applicants need a national ID and birth certificate. SADC, international
                    and credit transfer applicants need a passport. Everyone needs academic
                    evidence.
                  </p>
                  <p class="mt-2">
                    To change these requirements before activation, save a draft and select
                    Configure.
                  </p>
                </details>
              </template>
            </section>
          </div>
        </div>
        <UFormField
          v-if="
            editingApplicationType ? applicationTypeForm.hasHistory : routeConfigurationForm.feeFree
          "
          :label="
            !editingApplicationType && routeConfigurationForm.feeFree
              ? 'Fee-free reason'
              : 'Change reason'
          "
          hint="10 characters minimum"
          required
        >
          <UTextarea
            v-model="applicationTypeForm.changeReason"
            :rows="2"
            minlength="10"
            maxlength="1000"
            placeholder="Record the reason for this decision"
            class="w-full"
          />
        </UFormField>
      </form>
    </template>
    <template v-if="!editingApplicationType" #footer>
      <div class="flex flex-wrap items-center gap-2">
        <p class="w-full text-sm text-muted sm:min-w-0 sm:flex-1" role="status">
          {{ activationHint || "Activation applies to matching open intakes." }}
        </p>
        <UButton
          label="Cancel"
          color="neutral"
          variant="ghost"
          :disabled="saving"
          @click="drawerOpen = false"
        />
        <UButton
          label="Save draft"
          variant="outline"
          :disabled="saving || draftBlocked"
          @click="saveApplicationType()"
        />
        <UButton
          label="Create and activate"
          color="primary"
          variant="solid"
          :disabled="saving || !!activationHint"
          :loading="saving"
          @click="saveApplicationType(true)"
        />
      </div>
    </template>
  </EmhareRecordDrawer>

  <EmhareRecordDrawer
    v-model:open="routeConfigurationDrawerOpen"
    presentation="page"
    :title="
      loadedRouteConfiguration
        ? `Configure ${loadedRouteConfiguration.name}`
        : 'Configure application route'
    "
    submit-label="Save route configuration"
    :busy="savingRouteConfiguration"
    :submit-disabled="loadingRouteConfiguration || routeConfigurationGuidance.length > 0"
    :submit-disabled-reason="routeConfigurationGuidance.join(' ')"
    @submit="saveRouteConfiguration"
  >
    <template #body>
      <EmhareFeedbackState
        v-if="loadingRouteConfiguration"
        state="loading"
        title="Loading route configuration"
      />
      <form
        v-else-if="loadedRouteConfiguration"
        id="application-route-configuration-form"
        class="space-y-5"
        @submit.prevent="saveRouteConfiguration"
      >
        <UAlert
          :color="loadedRouteConfiguration.readyForActivation ? 'success' : 'warning'"
          variant="soft"
          :icon="
            loadedRouteConfiguration.readyForActivation
              ? 'i-lucide-circle-check-big'
              : 'i-lucide-triangle-alert'
          "
          :title="
            loadedRouteConfiguration.readyForActivation
              ? 'Route configuration is ready'
              : 'Complete activation requirements'
          "
          :description="
            loadedRouteConfiguration.readyForActivation
              ? 'The saved route configuration satisfies the activation rules.'
              : loadedRouteConfiguration.readinessBlockers.join(' · ')
          "
        />

        <EmhareProgrammeScope
          v-model:scope="routeConfigurationForm.programmeScope"
          v-model:included="routeConfigurationForm.programmeIds"
          :checking="hasRules"
          :expand-individual="!hasRules || routeConfigurationForm.programmeIds.length > 0"
          :preview="preview"
          :preview-error="previewError"
          :sample="sample"
        />
        <UCard variant="subtle" :ui="{ body: 'space-y-4' }">
          <div>
            <UFormField
              label="Research-only route"
              description="Enable only when every programme on this route is MPhil or DPhil. Research clerks can inspect new cases on this route."
            >
              <USwitch
                v-model="routeConfigurationForm.researchOnly"
                aria-label="Research-only route"
              />
            </UFormField>
            <UFormField
              v-if="canRequireReferenceLetters"
              label="Require a confidential reference letter"
              description="Each referee on a new application must upload a letter before submitting their written response."
            >
              <USwitch
                v-model="routeConfigurationForm.referenceLetterRequired"
                aria-label="Require a confidential reference letter"
              />
            </UFormField>
            <h3 class="mt-4 font-medium text-highlighted">Application sections</h3>
            <p class="mt-1 text-sm text-muted">Changes apply to new applications only.</p>
          </div>
          <div class="divide-y divide-muted rounded-lg border border-muted">
            <div
              v-for="section in routeConfigurationForm.sections"
              :key="section.code"
              class="grid gap-3 p-3 sm:grid-cols-[minmax(0,1fr)_8rem_auto] sm:items-center"
            >
              <div>
                <p class="text-sm font-medium text-highlighted">
                  <EmhareCompactRecordLink kind="application-type-sections" :record-id="section.id">
                    {{ section.name }}
                  </EmhareCompactRecordLink>
                </p>
                <p
                  v-if="
                    section.code === 'REFEREES' && loadedRouteConfiguration?.fixedReferenceCount
                  "
                  class="text-xs text-muted"
                >
                  {{ loadedRouteConfiguration.code }} requires
                  {{ loadedRouteConfiguration.fixedReferenceCount }} completed references.
                </p>
                <p
                  v-else-if="
                    loadedRouteConfiguration?.mandatorySectionCodes?.includes(section.code)
                  "
                  class="text-xs text-muted"
                >
                  Required for {{ loadedRouteConfiguration.code }} applications.
                </p>
              </div>
              <UFormField v-if="section.repeatable" label="Minimum records">
                <UInput
                  v-model="section.minimumRecords"
                  :disabled="
                    section.code === 'REFEREES' &&
                    loadedRouteConfiguration?.fixedReferenceCount != null
                  "
                  type="number"
                  min="0"
                  max="20"
                  class="w-full"
                />
              </UFormField>
              <div class="flex items-center justify-between gap-3 sm:justify-end">
                <span class="text-xs text-muted">Required</span>
                <USwitch
                  v-model="section.required"
                  :disabled="
                    loadedRouteConfiguration?.mandatorySectionCodes?.includes(section.code)
                  "
                  :aria-label="`Require ${section.name}`"
                />
              </div>
            </div>
          </div>
        </UCard>

        <UCard variant="subtle" :ui="{ body: 'space-y-4' }">
          <div class="flex flex-wrap items-start justify-between gap-3">
            <div>
              <h3 class="font-medium text-highlighted">Supporting documents</h3>
              <p class="mt-1 text-sm text-muted">
                At least one required document must be defined before activation.
              </p>
            </div>
            <UButton
              label="Add document"
              icon="i-lucide-plus"
              color="neutral"
              variant="outline"
              size="sm"
              @click="addDocumentRequirement"
            />
          </div>
          <div class="space-y-3">
            <div
              v-for="(document, index) in routeConfigurationForm.documents"
              :key="document.id ?? index"
              class="grid gap-3 rounded-lg border border-muted p-3 lg:grid-cols-2 lg:items-end"
            >
              <UFormField label="Document code" required>
                <template v-if="document.id" #hint>
                  <EmhareCompactRecordLink
                    kind="application-document-requirements"
                    :record-id="document.id"
                  >
                    {{ document.code }}
                  </EmhareCompactRecordLink>
                </template>
                <UInput
                  v-model="document.code"
                  class="w-full font-mono"
                  placeholder="IDENTITY_DOCUMENT"
                />
              </UFormField>
              <UFormField label="Applicant-facing name" required>
                <UInput v-model="document.name" class="w-full" placeholder="Identity document" />
              </UFormField>
              <UFormField label="Capture section" required>
                <USelect
                  v-model="document.captureSectionCode"
                  class="w-full"
                  :items="[
                    { label: 'Personal Details', value: 'PERSONAL_DETAILS' },
                    { label: 'Qualifications', value: 'QUALIFICATIONS' },
                    { label: 'General supporting documents', value: 'SUPPORTING_DOCUMENTS' },
                  ]"
                />
              </UFormField>
              <UFormField label="Applicant categories" hint="None means all categories">
                <USelectMenu
                  v-model="document.applicantCategoryCodes"
                  multiple
                  class="w-full"
                  value-key="value"
                  :items="[
                    { label: 'Local', value: 'LOCAL' },
                    { label: 'SADC', value: 'SADC' },
                    { label: 'International', value: 'INTERNATIONAL' },
                    { label: 'Credit transfer', value: 'CLE' },
                  ]"
                  placeholder="All categories"
                />
              </UFormField>
              <div
                class="flex items-center justify-between gap-3 pb-1 lg:col-span-2 lg:justify-end"
              >
                <span class="text-xs text-muted">Required</span>
                <USwitch
                  v-model="document.required"
                  :aria-label="`Require ${document.name || 'document'}`"
                />
                <UButton
                  icon="i-lucide-trash-2"
                  aria-label="Remove document"
                  color="error"
                  variant="ghost"
                  @click="routeConfigurationForm.documents.splice(index, 1)"
                />
              </div>
            </div>
          </div>
        </UCard>

        <UCard variant="subtle" :ui="{ body: 'space-y-4' }">
          <div>
            <h3 class="font-medium text-highlighted">Fee policy</h3>
            <p class="mt-1 text-sm text-muted">
              Current policy:
              {{ loadedRouteConfiguration.feePolicyStatus.replaceAll("_", " ").toLowerCase() }}.
            </p>
          </div>
          <div v-if="loadedRouteConfiguration.feePolicyStatus === 'UNCONFIGURED'" class="space-y-3">
            <div class="flex items-center justify-between gap-4">
              <div>
                <p class="text-sm font-medium text-highlighted">Audited fee-free decision</p>
                <p class="text-xs text-muted">
                  Use this only when no Finance application fee applies.
                </p>
              </div>
              <USwitch
                v-model="routeConfigurationForm.feeFree"
                aria-label="Record fee-free decision"
              />
            </div>
            <UFormField v-if="routeConfigurationForm.feeFree" label="Fee-free reason" required>
              <UTextarea
                v-model="routeConfigurationForm.feeFreeReason"
                :rows="3"
                minlength="10"
                maxlength="1000"
                class="w-full"
              />
            </UFormField>
          </div>
          <p v-else-if="loadedRouteConfiguration.feePolicyStatus === 'FEE_FREE'" class="text-sm">
            No fee · exemption already recorded
          </p>
          <UAlert
            v-else
            color="success"
            variant="soft"
            icon="i-lucide-badge-dollar-sign"
            title="Finance fee structure linked"
            description="The existing Finance-governed fee policy satisfies route activation."
          />
        </UCard>

        <div class="flex items-center justify-between gap-4 rounded-lg border border-muted p-4">
          <div>
            <p class="text-sm font-medium text-highlighted">Active for applications</p>
            <p class="text-xs text-muted">
              Activation succeeds only when every server-side readiness rule passes.
            </p>
          </div>
          <USwitch
            v-model="routeConfigurationForm.activate"
            aria-label="Activate application route"
          />
        </div>

        <UFormField
          v-if="routeConfigurationForm.hasHistory && !routeConfigurationForm.feeFree"
          label="Change reason"
          description="This application type has linked records."
          required
        >
          <UTextarea
            v-model="routeConfigurationForm.changeReason"
            :rows="2"
            minlength="10"
            maxlength="1000"
            placeholder="Explain why this route configuration is being changed."
            class="w-full"
          />
        </UFormField>
      </form>
    </template>
  </EmhareRecordDrawer>
</template>

<style scoped>
.application-types :deep(table) {
  min-width: 56rem;
  table-layout: auto;
}
.application-types :deep(th button),
.application-types :deep(td:first-child) {
  white-space: nowrap;
  overflow-wrap: normal;
}
.application-types :deep(th:first-child),
.application-types :deep(th:nth-child(5)),
.application-types :deep(th:last-child) {
  width: 1%;
}
.mobile-label {
  display: none;
}
@media (max-width: 40rem) {
  .application-types :deep(table),
  .application-types :deep(tbody) {
    display: block;
    min-width: 0;
  }
  .application-types :deep(thead) {
    display: none;
  }
  .application-types :deep(tbody tr:not(:has(td[colspan]))) {
    display: grid;
    grid-template-columns: minmax(0, 1fr) minmax(0, 1fr);
    padding: 0.5rem;
    align-items: start;
  }
  .application-types :deep(td) {
    padding: 0.25rem;
    width: auto !important;
  }
  .application-types :deep(td:first-child) {
    white-space: normal;
    overflow-wrap: anywhere;
  }
  .application-types :deep(td:nth-child(5)) {
    grid-area: 1 / 2;
    justify-self: end;
  }
  .application-types :deep(td:nth-child(2)),
  .application-types :deep(td:nth-child(6)) {
    grid-column: 1 / -1;
  }
  .application-types :deep(td button) {
    min-height: 2.5rem;
    font-size: 0.875rem;
  }
  .mobile-label {
    display: block;
    font-size: 0.75rem;
    font-weight: 600;
    color: var(--ui-text-highlighted);
  }
}
</style>
