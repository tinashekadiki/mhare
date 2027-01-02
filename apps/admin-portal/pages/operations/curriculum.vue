<script setup lang="ts">
import EmhareRowAction from "@emhare/portal-shell/components/actions/EmhareRowAction.vue";
import EmhareRemoteSelect from "@emhare/portal-shell/components/forms/EmhareRemoteSelect.vue";
import {
  useServerRegister,
  useServerRegisters,
} from "@emhare/portal-shell/composables/useServerRegister";
// Author: Tinashe K
import { requestRegisterPage } from "@emhare/portal-shell/utils/register-page";
import Swal from "sweetalert2";
import type { TableColumn } from "@nuxt/ui";
import EmhareRegisterToolbar from "@emhare/portal-shell/components/tables/EmhareRegisterToolbar.vue";
import type {
  CurriculumModuleSummary,
  CurriculumModuleUsageSummary,
  ProgrammeVersionSummary,
} from "@emhare/portal-shell/types/academic";
import { notifyCurriculumVersionApproved } from "@emhare/portal-shell/utils/curriculum-version-updates";

definePageMeta({ layout: "dashboard", key: (route) => route.fullPath });

const route = useRoute();
const api = useEmhareApi();
const { hasPermission } = useEmhareAuth();
const toast = useToast();
const { confirmAction, showError } = useEmhareConfirm();
const {
  semesterItems,
  studyPeriodLabel,
  toProgrammePeriodNumber,
  fromProgrammePeriodNumber,
  yearOfStudyItems,
} = useProgrammeStudyPeriod();

const selectedProgrammeId = ref(
  typeof route.query.programmeId === "string" ? route.query.programmeId : "",
);
const versionDetail = Boolean(selectedProgrammeId.value);
const versionSearch = ref("");
const versions = useServerRegister(
  "programmeVersions",
  () => (versionDetail ? null : { programmeId: selectedProgrammeId.value || undefined }),
  versionSearch,
);
const versionColumns = [
  { accessorKey: "programmeCode", header: "Code" },
  { accessorKey: "programmeName", header: "Programme" },
  { accessorKey: "versionCode", header: "Version" },
  { accessorKey: "effectiveFrom", header: "Effective from" },
  { accessorKey: "effectiveTo", header: "Effective to" },
  { accessorKey: "curriculumModuleCount", header: "Modules" },
  { accessorKey: "totalCredits", header: "Credits" },
  { accessorKey: "status", header: "Status" },
  { id: "actions", header: "Open" },
];
function curriculumLink(programmeId: string, versionId: string) {
  return { path: "/operations/curriculum", query: { programmeId, versionId } };
}
const selectedVersionId = ref("");
const canReadDeletedPlacements = computed(() =>
  [
    "ACADEMIC_SETUP_CURRICULUM_MODULE_CREATE",
    "ACADEMIC_SETUP_CURRICULUM_MODULE_UPDATE",
    "ACADEMIC_SETUP_CURRICULUM_MODULE_DELETE",
    "ACADEMIC_SETUP_CURRICULUM_MODULE_USAGE_READ",
  ].some(hasPermission),
);
const placementStatus = ref<"current" | "deleted" | "all">("current");
const archivedPlacementColumns = [
  { accessorKey: "moduleCode", header: "Module code" },
  { accessorKey: "moduleName", header: "Module" },
  { accessorKey: "moduleType", header: "Type" },
  { accessorKey: "status", header: "Status" },
];
const selectedVersion = ref<ProgrammeVersionSummary>();
const modulePlacementSearch = ref("");
const loadingDetail = ref(false);
const saving = ref(false);
const activeVersionActionId = ref<string | null>(null);
const versionModalOpen = ref(false);
const curriculumModalOpen = ref(false);
const curriculumDrawerMode = ref<"add" | "edit">("add");
const selectedCurriculumModule = ref<CurriculumModuleSummary | null>(null);
const versionForm = reactive({ versionCode: "", effectiveFrom: "", effectiveTo: "" });
const curriculumForm = reactive({
  moduleId: "",
  yearOfStudy: 1,
  semesterNumber: 1,
  moduleType: "COMPULSORY",
  creditValue: 12,
  minimumMarkRequired: 50,
  sortOrder: 1,
});

const curriculumColumns: TableColumn<CurriculumModuleSummary>[] = [
  { accessorKey: "sortOrder", header: "#" },
  { accessorKey: "moduleCode", header: "Module code" },
  { accessorKey: "moduleName", header: "Module" },
  { accessorKey: "periodNumber", header: "Study stage" },
  { accessorKey: "moduleType", header: "Requirement" },
  { accessorKey: "creditValue", header: "Credits" },
  { accessorKey: "minimumMarkRequired", header: "Pass mark" },
];

const curriculumDrawerTitle = computed(() =>
  curriculumDrawerMode.value === "add"
    ? "Add Module to curriculum"
    : `Amend ${selectedCurriculumModule.value?.moduleCode ?? "curriculum Module"}`,
);
const curriculumDrawerDescription = computed(() =>
  curriculumDrawerMode.value === "add"
    ? "Add an active Module to this programme version."
    : "Correct the study stage, requirement, credits, pass mark, or ordering.",
);

const programmeRegister = useServerRegister("programmes", () => ({
  id: selectedProgrammeId.value || undefined,
  size: 1,
}));
const activeModules = useServerRegister("modules", () =>
  versionDetail ? { status: "ACTIVE", size: 1 } : null,
);
const availableModules = useServerRegister("modules", () =>
  selectedVersionId.value
    ? { status: "ACTIVE", availableForVersionId: selectedVersionId.value, size: 1 }
    : null,
);
const placementScope = () =>
  selectedVersionId.value ? { programmeVersionId: selectedVersionId.value } : null;
const placements = useServerRegister(
  "curriculumModules",
  () => (placementStatus.value === "deleted" ? null : placementScope()),
  modulePlacementSearch,
);
const archived = useServerRegister(
  "curriculumModules",
  () =>
    placementStatus.value !== "current" && selectedVersionId.value
      ? { ...placementScope(), deleted: true }
      : null,
  modulePlacementSearch,
);
const academicSetup = useServerRegisters(
  versions,
  programmeRegister,
  activeModules,
  availableModules,
  placements,
  archived,
);
const selectedProgramme = computed(() =>
  programmeRegister.items.find((programme) => programme.id === selectedProgrammeId.value),
);
const yearOfStudyOptions = computed(() =>
  yearOfStudyItems(selectedProgramme.value?.maximumDurationPeriods ?? 16),
);
const visibleCurriculumColumns = computed<TableColumn<CurriculumModuleSummary>[]>(() =>
  selectedVersion.value?.status === "DRAFT"
    ? [...curriculumColumns, { id: "actions", header: "Actions" }]
    : curriculumColumns,
);
const newVersionGuidance = computed(() => {
  if (!programmeRegister.total) return ["Create a programme before starting a curriculum version."];
  if (!selectedProgrammeId.value)
    return ["Select the programme whose curriculum you want to version."];
  return [];
});
const addModuleGuidance = computed(() => {
  if (availableModules.total) return [];
  if (!activeModules.total) {
    return ["Create and activate at least one Module in the Module catalogue."];
  }
  return [
    "Every active Module is already attached to this curriculum version. Create or activate another Module, or select a different version.",
  ];
});
const approveVersionGuidance = computed(() =>
  placements.totalAllocations
    ? []
    : ["Add at least one Module to this draft curriculum before approving it."],
);
const totalCredits = computed(() => placements.totalCredits);
let versionRequest = 0;
watch(
  () => placements.error,
  (error) => {
    if (error) void showError("Curriculum could not be loaded", error);
  },
);
onMounted(async () => {
  try {
    if (route.query.status === "deleted" && canReadDeletedPlacements.value) {
      placementStatus.value = "deleted";
    }
    await academicSetup.refresh();
    if (route.query.action === "create-version" && selectedProgramme.value) {
      versionModalOpen.value = true;
    }
  } catch {
    // Render shared error.
  }
});

watch(
  selectedProgrammeId,
  async (programmeId) => {
    selectedVersion.value = undefined;
    selectedVersionId.value = "";
    if (versionDetail && programmeId)
      await loadProgrammeVersions(
        programmeId,
        typeof route.query.versionId === "string" ? route.query.versionId : "",
      );
  },
  { immediate: true },
);
watch(selectedVersionId, async (versionId) => {
  modulePlacementSearch.value = "";
  if (!versionId) return;
  await placements.prepareAction(
    new URLSearchParams(window.location.search),
    "curriculum-modules",
    { programmeVersionId: versionId },
  );
});
watch(
  versionModalOpen,
  (open) =>
    open && Object.assign(versionForm, { versionCode: "", effectiveFrom: "", effectiveTo: "" }),
);
watch(curriculumModalOpen, (open) => {
  if (open && curriculumDrawerMode.value === "add")
    Object.assign(curriculumForm, {
      moduleId: availableModules.items[0]?.id ?? "",
      yearOfStudy: 1,
      semesterNumber: 1,
      moduleType: "COMPULSORY",
      creditValue: Number(availableModules.items[0]?.creditValue ?? 12),
      minimumMarkRequired: 50,
      sortOrder: placements.totalAllocations + 1,
    });
});
async function loadProgrammeVersions(programmeId: string, id = ""): Promise<void> {
  const current = ++versionRequest;
  loadingDetail.value = true;
  try {
    const result = await requestRegisterPage<ProgrammeVersionSummary>(api, "programmeVersions", {
      programmeId,
      id: id || undefined,
      size: 1,
    });
    if (current !== versionRequest || programmeId !== selectedProgrammeId.value) return;
    if (id && !result.items.length) return loadProgrammeVersions(programmeId);
    selectedVersion.value = result.items[0];
    selectedVersionId.value = selectedVersion.value?.id ?? "";
  } catch (error) {
    if (current === versionRequest)
      await showError("Programme versions could not be loaded", api.errorMessage(error));
  } finally {
    if (current === versionRequest) loadingDetail.value = false;
  }
}

async function createVersion() {
  if (!selectedProgrammeId.value) return;
  saving.value = true;
  try {
    const created = await api.request<ProgrammeVersionSummary>(
      `/api/academic/programmes/${selectedProgrammeId.value}/versions`,
      {
        method: "POST",
        body: { ...versionForm, effectiveTo: versionForm.effectiveTo || null },
      },
    );
    versionModalOpen.value = false;
    toast.add({
      title: "Draft curriculum version created",
      color: "success",
      icon: "i-lucide-git-branch-plus",
    });
    if (!versionDetail) return navigateTo(curriculumLink(selectedProgrammeId.value, created.id));
    selectedVersion.value = created;
    selectedVersionId.value = created.id;
  } catch (error) {
    await showError("Programme version could not be created", api.errorMessage(error));
  } finally {
    saving.value = false;
  }
}

async function addCurriculumModule() {
  if (!selectedVersionId.value) return;
  saving.value = true;
  try {
    await api.request(`/api/academic/programme-versions/${selectedVersionId.value}/curriculum`, {
      method: "POST",
      body: {
        moduleId: curriculumForm.moduleId,
        periodNumber: toProgrammePeriodNumber(
          curriculumForm.yearOfStudy,
          curriculumForm.semesterNumber,
        ),
        moduleType: curriculumForm.moduleType,
        creditValue: curriculumForm.creditValue,
        minimumMarkRequired: curriculumForm.minimumMarkRequired,
        sortOrder: curriculumForm.sortOrder,
      },
    });
    await refreshSelectedVersion();
    curriculumModalOpen.value = false;
    toast.add({
      title: "Module added to curriculum",
      color: "success",
      icon: "i-lucide-list-plus",
    });
  } catch (error) {
    await showError("Module could not be added", api.errorMessage(error));
  } finally {
    saving.value = false;
  }
}

function openAddCurriculumModule() {
  curriculumDrawerMode.value = "add";
  selectedCurriculumModule.value = null;
  curriculumModalOpen.value = true;
}

function openCurriculumModuleAmendment(curriculumModule: CurriculumModuleSummary) {
  const studyStage = fromProgrammePeriodNumber(curriculumModule.periodNumber);
  curriculumDrawerMode.value = "edit";
  selectedCurriculumModule.value = curriculumModule;
  Object.assign(curriculumForm, {
    moduleId: curriculumModule.moduleId,
    yearOfStudy: studyStage.yearOfStudy,
    semesterNumber: studyStage.semesterNumber,
    moduleType: curriculumModule.moduleType,
    creditValue: Number(curriculumModule.creditValue),
    minimumMarkRequired:
      curriculumModule.minimumMarkRequired == null
        ? 50
        : Number(curriculumModule.minimumMarkRequired),
    sortOrder: curriculumModule.sortOrder,
  });
  curriculumModalOpen.value = true;
}

async function updateCurriculumModule() {
  const curriculumModule = selectedCurriculumModule.value;
  if (!selectedVersionId.value || !curriculumModule) return;
  saving.value = true;
  try {
    await api.request(
      `/api/academic/programme-versions/${selectedVersionId.value}/curriculum/${curriculumModule.id}`,
      {
        method: "PUT",
        body: {
          periodNumber: toProgrammePeriodNumber(
            curriculumForm.yearOfStudy,
            curriculumForm.semesterNumber,
          ),
          moduleType: curriculumForm.moduleType,
          creditValue: curriculumForm.creditValue,
          minimumMarkRequired: curriculumForm.minimumMarkRequired,
          sortOrder: curriculumForm.sortOrder,
          expectedVersion: curriculumModule.version,
        },
      },
    );
    await refreshSelectedVersion();
    curriculumModalOpen.value = false;
    toast.add({
      title: "Curriculum Module amended",
      description: curriculumModule.moduleCode,
      color: "success",
      icon: "i-lucide-file-pen-line",
    });
  } catch (error) {
    await showError("Curriculum Module could not be amended", api.errorMessage(error));
  } finally {
    saving.value = false;
  }
}

async function saveCurriculumModule() {
  if (curriculumDrawerMode.value === "add") await addCurriculumModule();
  else await updateCurriculumModule();
}

async function removeCurriculumModule(curriculumModule: CurriculumModuleSummary) {
  if (!selectedVersionId.value) return;
  try {
    const usage = await api.request<CurriculumModuleUsageSummary>(
      `/api/academic/programme-versions/${selectedVersionId.value}/curriculum/${curriculumModule.id}/usage`,
    );
    if (!usage.removable) {
      await Swal.fire({
        title: "Module cannot be removed",
        text: `${curriculumModule.moduleCode} is referenced by ${usage.registrationCount} student registration(s) and ${usage.resultCount} result record(s). Amend its placement instead; existing academic evidence must remain traceable.`,
        icon: "error",
        confirmButtonText: "Close",
        confirmButtonColor: "var(--color-uzazure-600)",
      });
      return;
    }
    const result = await Swal.fire({
      title: `Remove ${curriculumModule.moduleCode} from this curriculum?`,
      text: "Student Records and Results both report no usage. The removal remains in the audit history.",
      icon: "warning",
      showCancelButton: true,
      confirmButtonText: "Remove Module",
      cancelButtonText: "Cancel",
      confirmButtonColor: "#b42318",
    });
    if (!result.isConfirmed) return;
    await api.request(
      `/api/academic/programme-versions/${selectedVersionId.value}/curriculum/${curriculumModule.id}/removal`,
      {
        method: "POST",
        body: { expectedVersion: curriculumModule.version },
      },
    );
    await refreshSelectedVersion();

    toast.add({
      title: "Curriculum Module removed",
      description: curriculumModule.moduleCode,
      color: "success",
      icon: "i-lucide-list-minus",
    });
  } catch (error) {
    await showError("Curriculum Module could not be removed", api.errorMessage(error));
  }
}

async function approveVersion(version: ProgrammeVersionSummary) {
  const confirmed = await confirmAction({
    title: `Approve curriculum ${version.versionCode}?`,
    text: "A Sysadmin may approve their own draft. Approval makes the version operational and immutable; create a new version for later changes.",
    confirmButtonText: "Approve curriculum",
    icon: "warning",
  });
  if (!confirmed) return;
  activeVersionActionId.value = version.id;
  try {
    await api.request(`/api/academic/programme-versions/${version.id}/approve`, {
      method: "POST",
      body: { expectedVersion: version.version },
    });
    notifyCurriculumVersionApproved(version.programmeId);
    await refreshSelectedVersion();
    toast.add({
      title: "Curriculum version approved",
      description: "The version is operational and immutable. Use a new version for changes.",
      color: "success",
      icon: "i-lucide-shield-check",
    });
  } catch (error) {
    await showError("Curriculum version could not be approved", api.errorMessage(error));
  } finally {
    activeVersionActionId.value = null;
  }
}

async function retireVersion(version: ProgrammeVersionSummary) {
  const result = await Swal.fire({
    title: `Retire curriculum ${version.versionCode}?`,
    text: "Historical student and result records will continue to reference this version.",
    input: "date",
    inputLabel: "Last effective date",
    inputValue: new Date().toISOString().slice(0, 10),
    icon: "warning",
    showCancelButton: true,
    confirmButtonText: "Retire version",
    cancelButtonText: "Cancel",
    confirmButtonColor: "var(--color-uzazure-600)",
    inputValidator: (value) => (value ? undefined : "A retirement date is required."),
  });
  if (!result.isConfirmed) return;
  activeVersionActionId.value = version.id;
  try {
    await api.request(`/api/academic/programme-versions/${version.id}/retire`, {
      method: "POST",
      body: { expectedVersion: version.version, retirementDate: result.value },
    });
    await refreshSelectedVersion();
    toast.add({ title: "Curriculum version retired", color: "success", icon: "i-lucide-archive" });
  } catch (error) {
    await showError("Curriculum version could not be retired", api.errorMessage(error));
  } finally {
    activeVersionActionId.value = null;
  }
}

async function refreshSelectedVersion() {
  await Promise.all([
    loadProgrammeVersions(selectedProgrammeId.value, selectedVersionId.value),
    placements.refresh(),
    archived.refresh(),
    availableModules.refresh(),
  ]);
}

function versionTone(status: string) {
  if (status === "APPROVED") return "success" as const;
  if (status === "RETIRED") return "neutral" as const;
  return "info" as const;
}
const { bind: bindCompactAction } = useCompactRegisterAction();
bindCompactAction(
  "curriculum-modules",
  () => placements.actionItems,
  {
    edit: openCurriculumModuleAmendment,
    delete: removeCurriculumModule,
  },
  undefined,
  () => selectedVersion.value?.status,
);
</script>

<template>
  <UDashboardPanel>
    <template #header>
      <EmhareRegisterToolbar title="Curriculum versions">
        <UInput
          v-if="!versionDetail"
          v-model="versionSearch"
          type="search"
          aria-label="Search curriculum versions"
          placeholder="Search curriculum versions"
          icon="i-lucide-search"
          class="min-w-0 grow basis-full sm:basis-44"
        />
        <EmhareRemoteSelect
          :model-value="selectedProgrammeId || 'ALL'"
          :items="versionDetail ? [] : [{ label: 'All programmes', value: 'ALL' }]"
          @update:model-value="selectedProgrammeId = $event === 'ALL' ? '' : $event"
          resource="programmes"
          :params="{}"
          placeholder="Select programme"
          aria-label="Programme"
          :search-input="{ placeholder: 'Search programmes' }"
          :title="selectedProgramme?.name"
          class="min-w-0 basis-full sm:min-w-48 sm:flex-1 lg:max-w-md"
        />
        <EmhareRemoteSelect
          v-if="versionDetail"
          role="combobox"
          v-model="selectedVersionId"
          resource="programmeVersions"
          :params="{ programmeId: selectedProgrammeId }"
          :lookup="false"
          @selected="selectedVersion = $event"
          placeholder="Select version"
          aria-label="Curriculum version"
          class="min-w-0 basis-full sm:w-44 sm:basis-auto"
          :disabled="!selectedVersionId"
        />
        <template #actions>
          <UButton
            v-if="hasPermission('ACADEMIC_SETUP_CURRICULUM_MODULE_CREATE')"
            label="Import allocations by code"
            icon="i-lucide-upload"
            color="neutral"
            variant="outline"
            :to="{
              path: '/operations/catalogue-imports',
              query: { dataset: 'curriculum-modules', byCodes: '1', from: 'curriculum' },
            }"
          />
          <UButton
            v-if="selectedProgramme && hasPermission('ACADEMIC_SETUP_PROGRAMME_VERSION_CREATE')"
            label="Import versions"
            icon="i-lucide-upload"
            color="neutral"
            variant="outline"
            :to="{
              path: '/operations/catalogue-imports',
              query: {
                dataset: 'programme-versions',
                programmeId: selectedProgramme.id,
                from: 'curriculum',
              },
            }"
          />
          <EmhareGuidedActionButton
            aria-label="New curriculum version"
            label="New version"
            icon="i-lucide-plus"
            guidance-title="Curriculum version setup required"
            :guidance-instructions="newVersionGuidance"
            :guidance-action-label="!programmeRegister.total ? 'Open Programmes' : undefined"
            @guidance-action="navigateTo('/operations/programmes')"
            @click="versionModalOpen = true"
          />
        </template>
      </EmhareRegisterToolbar>
    </template>

    <template #body>
      <div class="min-w-0 space-y-3">
        <UAlert
          v-if="academicSetup.loadError.value"
          color="error"
          variant="soft"
          icon="i-lucide-circle-alert"
          title="Curriculum setup unavailable"
          :description="academicSetup.loadError.value"
        />
        <UAlert
          v-else-if="!programmeRegister.total && !academicSetup.loading.value"
          color="warning"
          variant="soft"
          icon="i-lucide-graduation-cap"
          title="No programme selected"
          description="Create a programme before building its curriculum."
        />

        <UCard v-if="!versionDetail" :ui="{ body: 'p-0' }">
          <EmharePaginatedTable
            v-bind="versions.table"
            :data="versions.items"
            :columns="versionColumns"
            :loading="versions.loading"
            :ui="{ th: 'px-3 py-2', td: 'px-3 py-2' }"
            aria-label="Curriculum versions"
            sticky
          >
            <template #programmeName-cell="{ row }">
              <span class="block min-w-48 whitespace-normal font-medium">{{
                row.original.programmeName
              }}</span>
            </template>
            <template #status-cell="{ row }">
              <EmhareStatusPill
                :label="row.original.status"
                :tone="versionTone(row.original.status)"
              />
            </template>
            <template #actions-cell="{ row }">
              <EmhareRowAction
                label="Open"
                icon="i-lucide-arrow-right"
                :to="curriculumLink(row.original.programmeId, row.original.id)"
              />
            </template>
            <template #empty>No curriculum versions match this view.</template>
          </EmharePaginatedTable>
        </UCard>
        <UButton
          v-else
          label="All curriculum versions"
          icon="i-lucide-arrow-left"
          color="neutral"
          variant="link"
          to="/operations/curriculum"
        />
        <template v-if="versionDetail && selectedProgramme">
          <UButton
            label="Back to programme in Academic Structure"
            icon="i-lucide-arrow-left"
            color="neutral"
            variant="link"
            :to="{
              path: '/operations/academic-structure',
              query: {
                unitId: selectedProgramme.owningAcademicUnitId,
                programmeId: selectedProgramme.id,
              },
            }"
          />

          <UCard
            v-if="selectedVersion"
            as="section"
            :ui="{ header: 'space-y-3', body: 'p-0' }"
            aria-label="Selected curriculum version"
          >
            <template #header>
              <div class="flex flex-wrap items-start justify-between gap-3">
                <div class="min-w-0">
                  <div class="flex flex-wrap items-center gap-x-2 gap-y-1">
                    <h2 class="font-semibold text-emhare-ink">
                      <EmhareCompactRecordLink
                        kind="programme-versions"
                        :record-id="selectedVersion.id"
                      >
                        Version {{ selectedVersion.versionCode }}
                      </EmhareCompactRecordLink>
                    </h2>
                    <EmhareStatusPill
                      :label="selectedVersion.status"
                      :tone="versionTone(selectedVersion.status)"
                    />
                  </div>
                  <div class="mt-1 flex flex-wrap gap-x-3 gap-y-1 text-sm text-muted">
                    <p>
                      Effective {{ selectedVersion.effectiveFrom
                      }}<span v-if="selectedVersion.effectiveTo">
                        to {{ selectedVersion.effectiveTo }}</span
                      ><span v-else> with no scheduled end</span>
                    </p>
                    <p v-if="selectedVersion.approvedAt">
                      Approved {{ new Date(selectedVersion.approvedAt).toLocaleString("en-ZW") }}
                    </p>
                  </div>
                </div>
                <div class="flex min-w-0 flex-wrap items-center gap-2">
                  <UButton
                    v-if="
                      selectedVersion.status === 'DRAFT' &&
                      hasPermission('ACADEMIC_SETUP_CURRICULUM_MODULE_CREATE')
                    "
                    label="Import curriculum Modules"
                    icon="i-lucide-upload"
                    color="neutral"
                    variant="outline"
                    :to="{
                      path: '/operations/catalogue-imports',
                      query: {
                        dataset: 'curriculum-modules',
                        programmeId: selectedProgramme.id,
                        versionId: selectedVersion.id,
                        from: 'curriculum',
                      },
                    }"
                  />
                  <EmhareGuidedActionButton
                    v-if="selectedVersion.status === 'DRAFT'"
                    label="Add Module"
                    icon="i-lucide-list-plus"
                    color="neutral"
                    variant="outline"
                    guidance-title="Module setup required"
                    :guidance-instructions="addModuleGuidance"
                    guidance-action-label="Open Modules"
                    @guidance-action="navigateTo('/operations/modules')"
                    @click="openAddCurriculumModule"
                  />
                  <EmhareGuidedActionButton
                    v-if="selectedVersion.status === 'DRAFT'"
                    label="Approve curriculum"
                    icon="i-lucide-shield-check"
                    color="primary"
                    guidance-title="Curriculum cannot be approved yet"
                    :guidance-instructions="approveVersionGuidance"
                    :loading="activeVersionActionId === selectedVersion.id"
                    @click="approveVersion(selectedVersion)"
                  />
                  <UButton
                    v-if="selectedVersion.status === 'APPROVED'"
                    label="Retire version"
                    icon="i-lucide-archive"
                    color="warning"
                    variant="outline"
                    :loading="activeVersionActionId === selectedVersion.id"
                    @click="retireVersion(selectedVersion)"
                  />
                </div>
              </div>
              <div
                v-if="selectedVersion.status !== 'DRAFT'"
                class="flex flex-wrap items-center gap-x-2 gap-y-1 rounded-lg bg-emhare-canvas px-3 py-2 text-sm text-emhare-ink"
              >
                <UIcon name="i-lucide-lock-keyhole" class="size-4 shrink-0" aria-hidden="true" />
                <span class="font-medium">
                  {{
                    selectedVersion.status === "APPROVED"
                      ? "Approved curriculum is immutable"
                      : "Retired curriculum is read-only"
                  }}.
                </span>
                <span class="text-muted">Create a new draft version to change Modules.</span>
              </div>
              <UAlert
                v-else-if="addModuleGuidance.length && !loadingDetail"
                color="warning"
                variant="soft"
                icon="i-lucide-list-plus"
                title="No Module is currently available to add"
                :description="addModuleGuidance[0]"
                :actions="[
                  {
                    label: 'Open Modules',
                    to: '/operations/modules',
                    color: 'warning',
                    variant: 'outline',
                  },
                ]"
              />
              <div class="flex min-w-0 flex-wrap items-center justify-between gap-x-4 gap-y-2">
                <div class="min-w-0">
                  <h3 class="text-sm font-semibold text-emhare-ink">Curriculum Module placement</h3>
                  <p class="text-sm text-muted">
                    {{ placements.totalAllocations }}
                    {{ placements.totalAllocations === 1 ? "Module" : "Modules" }} · Total credits:
                    {{ totalCredits.toFixed(2) }}
                  </p>
                </div>
                <EmhareRecordStatusSelect
                  v-if="canReadDeletedPlacements"
                  v-model="placementStatus"
                />
                <UInput
                  v-model="modulePlacementSearch"
                  type="search"
                  icon="i-lucide-search"
                  aria-label="Search curriculum Modules"
                  placeholder="Search curriculum Modules"
                  class="w-full sm:w-64"
                />
              </div>
            </template>
            <EmharePaginatedTable
              v-if="placementStatus !== 'deleted'"
              record-kind="curriculum-modules"
              record-column="moduleName"
              v-bind="placements.table"
              :data="placements.items"
              :columns="visibleCurriculumColumns"
              :loading="loadingDetail || placements.loading"
              :ui="{ th: 'px-3 py-2', td: 'px-3 py-2' }"
              aria-label="Curriculum Modules"
              sticky
            >
              <template #moduleCode-cell="{ row }"
                ><span class="font-mono font-semibold text-primary">{{
                  row.original.moduleCode
                }}</span></template
              >
              <template #periodNumber-cell="{ row }"
                ><span class="whitespace-nowrap">{{
                  studyPeriodLabel(row.original.periodNumber)
                }}</span></template
              >
              <template #moduleType-cell="{ row }"
                ><EmhareStatusPill
                  :label="row.original.moduleType"
                  :tone="row.original.moduleType === 'COMPULSORY' ? 'info' : 'neutral'"
              /></template>
              <template #creditValue-cell="{ row }">{{
                Number(row.original.creditValue).toFixed(2)
              }}</template>
              <template #minimumMarkRequired-cell="{ row }">{{
                row.original.minimumMarkRequired == null
                  ? "Institution rule"
                  : `${Number(row.original.minimumMarkRequired).toFixed(2)}%`
              }}</template>
              <template #actions-cell="{ row }">
                <div class="flex justify-end gap-1">
                  <EmhareRowAction
                    label="Edit"
                    icon="i-lucide-pencil"
                    color="neutral"
                    @click="openCurriculumModuleAmendment(row.original)"
                  />
                  <EmhareRowAction
                    label="Remove"
                    icon="i-lucide-list-minus"
                    color="error"
                    @click="removeCurriculumModule(row.original)"
                  />
                </div>
              </template>
              <template #empty>
                <div class="px-4 py-8 text-center">
                  <UIcon name="i-lucide-list-x" class="mx-auto size-7 text-muted" />
                  <p class="mt-2 font-medium text-highlighted">
                    {{
                      modulePlacementSearch.trim()
                        ? "No Modules match your search"
                        : "No Modules in this version"
                    }}
                  </p>
                  <p v-if="modulePlacementSearch.trim()" class="mt-1 text-sm text-muted">
                    Try another Module code or name.
                  </p>
                </div>
              </template>
            </EmharePaginatedTable>
            <EmhareDeletedRegisterPanel
              v-if="placementStatus !== 'current'"
              title="Deleted curriculum Modules"
              kind="curriculum-modules"
              record-column="moduleName"
              :table="archived.table"
              :rows="archived.items"
              :columns="archivedPlacementColumns"
              :loading="archived.loading"
              :error="archived.error"
            />
          </UCard>
          <USkeleton v-else-if="loadingDetail" class="h-40 w-full rounded-xl" />
          <UCard v-else>
            <div class="px-4 py-7 text-center">
              <UIcon name="i-lucide-git-branch" class="mx-auto size-7 text-muted" />
              <h2 class="mt-2 font-semibold text-emhare-ink">No curriculum versions</h2>
              <p class="mt-1 text-sm text-muted">
                Create a draft version for this programme to add Modules.
              </p>
            </div>
          </UCard>
        </template>
      </div>
    </template>
  </UDashboardPanel>

  <EmhareRecordDrawer
    v-model:open="versionModalOpen"
    title="Create programme version"
    description="Set the effective dates for the new draft curriculum."
  >
    <template #body
      ><form id="version-form" class="grid gap-4 sm:grid-cols-2" @submit.prevent="createVersion">
        <UFormField label="Version code" required class="sm:col-span-2"
          ><UInput
            v-model="versionForm.versionCode"
            class="w-full"
            placeholder="2027.1" /></UFormField
        ><UFormField label="Effective from" required
          ><UInput v-model="versionForm.effectiveFrom" type="date" class="w-full" /></UFormField
        ><UFormField label="Effective to"
          ><UInput v-model="versionForm.effectiveTo" type="date" class="w-full"
        /></UFormField></form
    ></template>
    <template #footer
      ><UButton
        label="Cancel"
        color="neutral"
        variant="outline"
        @click="versionModalOpen = false" /><UButton
        type="submit"
        form="version-form"
        label="Create draft version"
        :loading="saving"
    /></template>
  </EmhareRecordDrawer>

  <EmhareRecordDrawer
    v-model:open="curriculumModalOpen"
    presentation="page"
    :title="curriculumDrawerTitle"
    :description="curriculumDrawerDescription"
  >
    <template #body>
      <form
        id="curriculum-form"
        class="grid grid-cols-2 gap-3 sm:gap-4"
        @submit.prevent="saveCurriculumModule"
      >
        <UFormField v-if="curriculumDrawerMode === 'add'" label="Module" required class="col-span-2"
          ><EmhareRemoteSelect
            role="combobox"
            aria-label="Module"
            v-model="curriculumForm.moduleId"
            resource="modules"
            :params="{ status: 'ACTIVE', availableForVersionId: selectedVersionId }"
            :lookup="false"
            @selected="curriculumForm.creditValue = Number($event?.creditValue ?? 12)"
            searchable
            class="w-full"
        /></UFormField>
        <UAlert
          v-else
          color="info"
          variant="soft"
          icon="i-lucide-book-open-check"
          :title="`${selectedCurriculumModule?.moduleCode} · ${selectedCurriculumModule?.moduleName}`"
          description="The Module identity remains fixed; amend its placement and academic rules below."
          class="col-span-2"
        />
        <UFormField label="Year of study" required
          ><USelectMenu
            role="combobox"
            aria-label="Year of study"
            v-model="curriculumForm.yearOfStudy"
            :items="yearOfStudyOptions"
            value-key="value"
            class="w-full"
        /></UFormField>
        <UFormField label="Semester" required
          ><USelect
            v-model="curriculumForm.semesterNumber"
            :items="semesterItems"
            value-key="value"
            class="w-full"
        /></UFormField>
        <UFormField label="Requirement type" required
          ><USelect
            v-model="curriculumForm.moduleType"
            :items="[
              { label: 'Compulsory', value: 'COMPULSORY' },
              { label: 'Elective', value: 'ELECTIVE' },
              { label: 'Optional', value: 'OPTIONAL' },
            ]"
            value-key="value"
            class="w-full"
        /></UFormField>
        <UFormField label="Credit value" required
          ><UInput
            v-model.number="curriculumForm.creditValue"
            type="number"
            min="0.01"
            step="0.01"
            class="w-full"
        /></UFormField>
        <UFormField label="Minimum pass mark"
          ><UInput
            v-model.number="curriculumForm.minimumMarkRequired"
            type="number"
            min="0"
            max="100"
            step="0.01"
            class="w-full"
        /></UFormField>
        <UFormField label="Sort order" required
          ><UInput v-model.number="curriculumForm.sortOrder" type="number" min="1" class="w-full"
        /></UFormField>
      </form>
    </template>
    <template #footer>
      <div class="flex flex-wrap items-center gap-2">
        <UButton
          label="Cancel"
          color="neutral"
          variant="outline"
          @click="curriculumModalOpen = false"
        />
        <UButton
          type="submit"
          form="curriculum-form"
          :label="curriculumDrawerMode === 'add' ? 'Add Module' : 'Save amendment'"
          :icon="curriculumDrawerMode === 'add' ? 'i-lucide-list-plus' : 'i-lucide-save'"
          :loading="saving"
        />
      </div>
    </template>
  </EmhareRecordDrawer>
</template>
