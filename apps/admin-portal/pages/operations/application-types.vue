<script setup lang="ts">
import EmhareFinanceSelect from "@emhare/portal-shell/components/domain/finance/EmhareFinanceSelect.vue";
import { registerRecordsById, requestRegisterPage } from "@emhare/portal-shell/utils/register-page";
import { useServerRegister } from "@emhare/portal-shell/composables/useServerRegister";
import EmhareRemoteSelect from "@emhare/portal-shell/components/forms/EmhareRemoteSelect.vue";
import EmhareProgrammePicker from "@emhare/portal-shell/components/forms/EmhareProgrammePicker.vue";

import type { TableColumn } from "@nuxt/ui";
import type { AdmissionsApplicationTypeSummary } from "@emhare/portal-shell/types/admissions";
import type { ApplicationFeeStructureOption } from "@emhare/portal-shell/types/finance";

definePageMeta({ layout: "dashboard" });

const programmeSelectors = [
  { key: "programmeLevelIds", resource: "programmeLevels", label: "Programme levels" },
  { key: "programmeTypeIds", resource: "programmeTypes", label: "Programme types" },
  { key: "academicUnitIds", resource: "academicUnits", label: "Academic units" },
  { key: "excludedProgrammeIds", resource: "programmes", label: "Exclude programmes" },
] as const;
type ProgrammeScope = Record<(typeof programmeSelectors)[number]["key"], string[]>;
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
  changeReason: "",
  expectedVersion: 0,
});

const routeConfigurationForm = reactive({
  applicationTypeId: "",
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
  if (editingApplicationType.value && applicationTypeForm.changeReason.trim().length < 10) {
    instructions.push("Provide at least 10 characters explaining this audited change.");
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
  if (routeConfigurationForm.changeReason.trim().length < 10) {
    instructions.push(
      "Provide at least 10 characters explaining this audited route configuration.",
    );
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
      feeFree: configuration.feePolicyStatus === "FEE_FREE",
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

async function saveRouteConfiguration() {
  if (routeConfigurationGuidance.value.length || !loadedRouteConfiguration.value) return;
  savingRouteConfiguration.value = true;
  try {
    await academicSetup.ensureOverview({ programmes: routeConfigurationForm.programmeIds });
    const programmesById = new Map(
      activeAcademicProgrammes.value.map((programme) => [programme.id, programme]),
    );
    const result = await api.request<ApplicationRouteConfiguration>(
      `/api/admissions/application-types/${routeConfigurationForm.applicationTypeId}/route-configuration`,
      {
        method: "PUT",
        body: {
          ...(hasRules.value || loadedRouteConfiguration.value.programmeScope
            ? { programmeScope: routeConfigurationForm.programmeScope }
            : {}),
          programmes: routeConfigurationForm.programmeIds.map((programmeId) => {
            const programme = programmesById.get(programmeId);
            if (!programme)
              throw new Error("A selected Programme is no longer active in Academic Setup.");
            return {
              programmeId,
              programmeCode: programme.code,
              programmeName: programme.name,
            };
          }),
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
          changeReason: routeConfigurationForm.changeReason.trim(),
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

async function saveApplicationType() {
  if (formGuidance.value.length) return;
  const applicationTypeId = applicationTypeForm.id;
  saving.value = true;
  try {
    const requestBody = applicationTypeId
      ? {
          name: applicationTypeForm.name.trim(),
          requiresEmploymentHistory: applicationTypeForm.requiresEmploymentHistory,
          requiresReferees: applicationTypeForm.requiresReferees,
          financeFeeStructureId: selectedFeeStructure.value?.id ?? null,
          financeFeeStructureCode: selectedFeeStructure.value?.code ?? null,
          financeFeeStructureName: selectedFeeStructure.value?.name ?? null,
          active: applicationTypeForm.active,
          changeReason: applicationTypeForm.changeReason.trim(),
          expectedVersion: applicationTypeForm.expectedVersion,
        }
      : {
          code: applicationTypeForm.code.trim().toUpperCase(),
          name: applicationTypeForm.name.trim(),
          requiresEmploymentHistory: applicationTypeForm.requiresEmploymentHistory,
          requiresReferees: applicationTypeForm.requiresReferees,
          financeFeeStructureId: selectedFeeStructure.value?.id ?? null,
          financeFeeStructureCode: selectedFeeStructure.value?.code ?? null,
          financeFeeStructureName: selectedFeeStructure.value?.name ?? null,
          active: false,
        };
    await api.request(
      applicationTypeId
        ? `/api/admissions/application-types/${applicationTypeId}`
        : "/api/admissions/application-types",
      { method: applicationTypeId ? "PUT" : "POST", body: requestBody },
    );
    await loadApplicationTypes();
    drawerOpen.value = false;
    toast.add({
      title: `Application type ${applicationTypeId ? "updated" : "created"}`,
      description: applicationTypeForm.active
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
                <UButton
                  label="Configure"
                  size="xs"
                  variant="ghost"
                  @click="openRouteConfiguration(row.original)"
                />
                <UButton
                  label="Edit"
                  size="xs"
                  variant="ghost"
                  color="neutral"
                  @click="openEditDrawer(row.original)"
                />
                <UButton
                  v-if="row.original.hasHistory != null"
                  :label="row.original.hasHistory ? 'Archive' : 'Delete'"
                  size="xs"
                  variant="ghost"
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
    :description="
      editingApplicationType
        ? 'Maintain the applicant route. Every correction is retained in audit history.'
        : 'Define a governed route applicants may use when admissions are open.'
    "
    :submit-label="editingApplicationType ? 'Save changes' : 'Create application type'"
    :busy="saving"
    :submit-disabled="formGuidance.length > 0"
    :submit-disabled-reason="formGuidance.join(' ')"
    @submit="saveApplicationType"
  >
    <template #body>
      <UAlert
        v-if="editingApplicationType"
        color="info"
        variant="soft"
        icon="i-lucide-lock-keyhole"
        title="Stable operational code"
        description="The code is locked after creation so integrations and historical application records keep the same route identifier."
      />
      <UAlert
        v-else
        color="warning"
        variant="soft"
        icon="i-lucide-circle-pause"
        title="Start inactive unless this route is ready"
        description="An active type becomes available to applicants while an eligible intake is open."
      />
      <form id="application-type-form" class="space-y-5" @submit.prevent="saveApplicationType">
        <div class="grid gap-4 sm:grid-cols-2">
          <UFormField label="Code" help="Letters, numbers, hyphens, or underscores." required>
            <UInput
              v-model="applicationTypeForm.code"
              :disabled="editingApplicationType"
              maxlength="50"
              placeholder="UNDERGRAD"
              class="w-full"
            />
          </UFormField>
          <UFormField label="Name" required>
            <UInput
              v-model="applicationTypeForm.name"
              maxlength="150"
              placeholder="Undergraduate"
              class="w-full"
            />
          </UFormField>
        </div>

        <UCard variant="subtle" :ui="{ body: 'space-y-3' }">
          <div>
            <h3 class="font-medium text-highlighted">Application fee structure</h3>
            <p class="mt-1 text-sm text-muted">
              Associate this applicant route with the Finance-governed application fee schedule.
            </p>
          </div>
          <UFormField
            label="Fee structure"
            description="Create and activate application fee schedules in Finance before applicant go-live."
          >
            <EmhareFinanceSelect
              v-model="applicationTypeForm.financeFeeStructureId"
              resource="applicationOptions"
              @selected="selectedFeeStructure = $event ?? null"
              value-key="value"
              searchable
              clearable
              class="w-full"
              placeholder="No fee structure associated"
            />
          </UFormField>
          <UAlert
            v-if="feeStructuresError"
            color="error"
            variant="soft"
            icon="i-lucide-circle-alert"
            title="Fee structures could not be loaded"
            :description="feeStructuresError"
          />
          <UAlert
            v-else-if="noFeesAvailable"
            color="warning"
            variant="soft"
            icon="i-lucide-badge-dollar-sign"
            title="No application fee structures found"
            description="Open Finance → Fee catalogue and pricing, create an Application fee structure, then return here to link it to the application type."
          />
        </UCard>

        <UCard variant="subtle" :ui="{ body: 'space-y-4' }">
          <div>
            <h3 class="font-medium text-highlighted">Required application sections</h3>
            <p class="mt-1 text-sm text-muted">
              Turn on only the evidence sections that apply to this route.
            </p>
          </div>
          <div class="flex items-center justify-between gap-4">
            <div>
              <p class="text-sm font-medium text-highlighted">Employment history</p>
              <p class="text-xs text-muted">Applicants must provide their relevant work history.</p>
            </div>
            <USwitch
              v-model="applicationTypeForm.requiresEmploymentHistory"
              aria-label="Require employment history"
            />
          </div>
          <div class="flex items-center justify-between gap-4">
            <div>
              <p class="text-sm font-medium text-highlighted">Referees</p>
              <p class="text-xs text-muted">Applicants must provide referee details.</p>
            </div>
            <USwitch v-model="applicationTypeForm.requiresReferees" aria-label="Require referees" />
          </div>
        </UCard>

        <div class="flex items-center justify-between gap-4 rounded-lg border border-muted p-4">
          <div>
            <p class="text-sm font-medium text-highlighted">Active for applications</p>
            <p class="text-xs text-muted">
              Activation is controlled by the atomic route configuration after programmes, sections,
              documents, fees, and reference thresholds are ready.
            </p>
          </div>
          <EmhareStatusPill
            :label="applicationTypeForm.active ? 'Active' : 'Inactive'"
            :tone="applicationTypeForm.active ? 'success' : 'warning'"
          />
        </div>

        <UFormField
          v-if="editingApplicationType"
          label="Change reason"
          description="Required for the audited correction history. Enter at least 10 characters."
          required
        >
          <UTextarea
            v-model="applicationTypeForm.changeReason"
            :rows="4"
            minlength="10"
            maxlength="1000"
            placeholder="Explain why this application route is being changed."
            class="w-full"
          />
        </UFormField>
      </form>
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
    description="Choose eligible programmes, confirm applicant evidence, define supporting documents, and activate the route as one audited change."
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

        <UCard variant="subtle" :ui="{ body: 'space-y-4' }">
          <div>
            <h3 class="font-medium text-highlighted">Eligible Programmes</h3>
            <p class="mt-1 text-sm text-muted">
              A programme qualifies if it matches any selected level, type or academic unit. A
              faculty includes its departments. Exclusions take priority over all inclusions.
            </p>
          </div>
          <div class="grid gap-4 sm:grid-cols-2">
            <UFormField
              v-for="selector in programmeSelectors"
              :key="selector.key"
              :label="selector.label"
            >
              <EmhareRemoteSelect
                v-model="routeConfigurationForm.programmeScope[selector.key]"
                :aria-label="selector.label"
                :resource="selector.resource"
                :params="{ status: 'ACTIVE' }"
                multiple
                clear
                class="w-full"
                placeholder="No selection"
              />
            </UFormField>
          </div>
          <div
            v-if="hasRules"
            class="rounded-md border border-default p-3 text-sm"
            aria-live="polite"
          >
            <p v-if="previewError" role="alert">
              Preview unavailable. Check Academic Setup and retry.
            </p>
            <template v-else-if="preview">
              <details v-if="preview.programmeIds.length">
                <summary class="cursor-pointer font-medium text-primary">
                  {{ preview.programmeIds.length }} active programmes match
                </summary>
                <p v-if="preview.programmeIds.length > 25" class="mt-2 text-muted">
                  Showing the first 25 programmes.
                </p>
                <ul class="mt-2 max-h-56 overflow-auto">
                  <li v-for="row in sample" :key="row.id">{{ row.code }} · {{ row.name }}</li>
                </ul>
              </details>
              <p v-else>No active programmes match. Check the rules and exclusions.</p>
              <p v-if="preview.programmeLevelIds.length > 1" class="mt-1 text-warning">
                This route spans multiple programme levels. A priced route must cover one level.
              </p>
            </template>
            <p v-else>Checking active programmes…</p>
            <p class="mt-1 text-muted">
              Applicants can choose only programmes offered in their selected intake.
            </p>
          </div>
          <details :open="!hasRules || routeConfigurationForm.programmeIds.length > 0">
            <summary class="cursor-pointer text-sm font-medium text-highlighted">
              Include individual programmes ({{ routeConfigurationForm.programmeIds.length }})
            </summary>
            <UFormField
              class="mt-3"
              description="Add programmes outside the selected groups or keep an individual list."
            >
              <EmhareProgrammePicker
                label="Programme mappings"
                v-model="routeConfigurationForm.programmeIds"
                :params="{ status: 'ACTIVE' }"
              />
            </UFormField>
          </details>
        </UCard>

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
            <h3 class="mt-4 font-medium text-highlighted">Governed application sections</h3>
            <p class="mt-1 text-sm text-muted">
              Required sections and record thresholds are snapshotted when an applicant creates a
              draft.
            </p>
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
              :key="`${document.code}-${index}`"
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
          <div
            v-if="loadedRouteConfiguration.feePolicyStatus !== 'FEE_STRUCTURE'"
            class="space-y-3"
          >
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
          label="Change reason"
          description="Required for the audited route-configuration history."
          required
        >
          <UTextarea
            v-model="routeConfigurationForm.changeReason"
            :rows="4"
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
