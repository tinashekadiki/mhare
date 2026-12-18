<script setup lang="ts">
import { useDeletedRegisterRecords } from "@emhare/portal-shell/composables/useDeletedRegisterRecords";
import Swal from "sweetalert2";
import type { TableColumn } from "@nuxt/ui";
import type {
  ProgrammeLevelSummary,
  ProgrammeSummary,
  ProgrammeTypeSummary,
} from "@emhare/portal-shell/types/academic";

import { catalogueOwnerOptions } from "@emhare/portal-shell/utils/academic-catalogue-owners";

definePageMeta({ layout: "dashboard" });

const api = useEmhareApi();
const { hasPermission } = useEmhareAuth();
const toast = useToast();
const { confirmAction, showError } = useEmhareConfirm();
const { durationLabel, durationPeriodsFromYears, durationYearsFromPeriods } =
  useProgrammeStudyPeriod();
const academicSetup = useAcademicSetup();
const search = ref("");
const requestedUnitId = ref("");
const selectedOwner = computed(() =>
  academicSetup.overview.value?.academicUnits.find(({ id }) => id === requestedUnitId.value),
);
const activeDataset = ref<"programmes" | "levels" | "types">("programmes");
const {
  status: archiveStatus,
  rows: deletedProgrammes,
  loading: archiveLoading,
  error: archiveError,
} = useDeletedRegisterRecords<ProgrammeSummary>(
  "/api/academic/programmes/deleted",
  api.request,
  api.errorMessage,
);
const archivedProgrammeColumns = [
  { accessorKey: "code", header: "Programme code" },
  { accessorKey: "name", header: "Programme" },
  { accessorKey: "owningAcademicUnitName", header: "Owner" },
  { accessorKey: "status", header: "Status" },
];
const programmeModalOpen = ref(false);
const referenceModalOpen = ref(false);
const referenceKind = ref<"level" | "type">("level");
const saving = ref(false);
const activeProgrammeId = ref<string | null>(null);
const referenceForm = reactive({
  id: null as string | null,
  code: "",
  name: "",
  sortOrder: 1,
  expectedVersion: 0,
});
const originalProgrammeCode = ref("");
const programmeForm = reactive({
  id: null as string | null,
  status: "DRAFT" as ProgrammeSummary["status"],
  owningAcademicUnitId: "",
  programmeTypeId: "",
  programmeLevelId: "",
  code: "",
  name: "",
  awardName: "",
  minimumDurationYears: 4,
  maximumDurationYears: 6,
  legacyProgrammeCode: "",
  changeReason: "",
  expectedVersion: 0,
});

const columns: TableColumn<ProgrammeSummary>[] = [
  { accessorKey: "code", header: "Programme code" },
  { accessorKey: "name", header: "Programme" },
  { accessorKey: "owningAcademicUnitName", header: "Owner" },
  { accessorKey: "programmeLevelName", header: "Level" },
  { accessorKey: "minimumDurationPeriods", header: "Duration" },
  { accessorKey: "status", header: "Status" },
  { id: "actions", header: "Actions" },
];

const overview = computed(() => academicSetup.overview.value);
const programmes = computed(() =>
  (overview.value?.programmes ?? []).filter(
    (programme) =>
      !requestedUnitId.value || programme.owningAcademicUnitId === requestedUnitId.value,
  ),
);
const programmeLevels = computed(() => overview.value?.programmeLevels ?? []);
const programmeTypes = computed(() => overview.value?.programmeTypes ?? []);
const activeLeafUnitTypes = computed(() =>
  (overview.value?.academicUnitTypes ?? []).filter(
    (type) => type.status === "ACTIVE" && type.leafAllowed,
  ),
);
const leafUnits = computed(() => catalogueOwnerOptions(academicSetup.overview.value));
const programmeLevelItems = computed(() =>
  programmeLevels.value
    .filter((level) => level.status === "ACTIVE")
    .map((level) => ({ label: level.name, value: level.id })),
);
const programmeTypeItems = computed(() =>
  programmeTypes.value
    .filter((type) => type.status === "ACTIVE")
    .map((type) => ({ label: type.name, value: type.id })),
);
const missingProgrammePrerequisites = computed(() => {
  if (!overview.value) return [];

  const prerequisites: Array<{
    key: "academic-unit" | "programme-level" | "programme-type";
    instruction: string;
    actionLabel: string;
    target: "/operations/academic-structure" | "levels" | "types";
  }> = [];

  if (!leafUnits.value.length) {
    const instruction = activeLeafUnitTypes.value.length
      ? "Create an active academic unit using a hierarchy level that can own academic records, and keep the unit without child units."
      : "Create and activate an academic hierarchy level that can own academic records, then create an active academic unit at that level without child units.";
    prerequisites.push({
      key: "academic-unit",
      instruction,
      actionLabel: "Open academic structure",
      target: "/operations/academic-structure",
    });
  }
  if (!programmeLevelItems.value.length) {
    prerequisites.push({
      key: "programme-level",
      instruction:
        "Create and activate at least one programme level from the Programme levels tab.",
      actionLabel: "Open programme levels",
      target: "levels",
    });
  }
  if (!programmeTypeItems.value.length) {
    prerequisites.push({
      key: "programme-type",
      instruction: "Create and activate at least one programme type from the Programme types tab.",
      actionLabel: "Open programme types",
      target: "types",
    });
  }

  return prerequisites;
});
const programmeCreationGuidance = computed(() =>
  missingProgrammePrerequisites.value.map((prerequisite) => prerequisite.instruction).join(" "),
);
const filteredProgrammes = computed(() => {
  const query = search.value.trim().toLowerCase();
  return programmes.value.filter(
    (programme) =>
      !query ||
      `${programme.code} ${programme.name} ${programme.owningAcademicUnitName}`
        .toLowerCase()
        .includes(query),
  );
});
const filteredProgrammeLevels = computed(() => {
  const query = search.value.trim().toLowerCase();
  return programmeLevels.value.filter(
    (level) => !query || `${level.code} ${level.name}`.toLowerCase().includes(query),
  );
});
const filteredProgrammeTypes = computed(() => {
  const query = search.value.trim().toLowerCase();
  return programmeTypes.value.filter(
    (type) => !query || `${type.code} ${type.name}`.toLowerCase().includes(query),
  );
});
const datasetTabs = computed(() => [
  {
    label: "Programmes",
    value: "programmes",
    icon: "i-lucide-graduation-cap",
    badge: programmes.value.length,
  },
  {
    label: "Programme levels",
    value: "levels",
    icon: "i-lucide-layers",
    badge: programmeLevels.value.length,
  },
  {
    label: "Programme types",
    value: "types",
    icon: "i-lucide-tags",
    badge: programmeTypes.value.length,
  },
]);

onMounted(async () => {
  try {
    const query = new URLSearchParams(window.location.search);
    if (query.get("status") === "deleted" && hasPermission("ACADEMIC_SETUP_PROGRAMME_READ")) {
      archiveStatus.value = "deleted";
    }
    const tab = query.get("tab");
    if (tab === "types" || tab === "levels") activeDataset.value = tab;
    if (query.get("refresh") === "1") await academicSetup.loadOverview();
    else await academicSetup.ensureOverview();
    requestedUnitId.value = query.get("unitId") ?? "";
    const editId = query.get("edit");
    const existing = programmes.value.find((programme) => programme.id === editId);
    if (existing) editProgramme(existing);
    else if (query.get("action") === "create") await startProgrammeCreation();
  } catch {
    /* Render shared error. */
  }
});

function initialiseProgrammeForm() {
  originalProgrammeCode.value = "";
  Object.assign(programmeForm, {
    id: null,
    status: "DRAFT",
    owningAcademicUnitId: requestedUnitId.value || (leafUnits.value[0]?.value ?? ""),
    programmeTypeId: programmeTypeItems.value[0]?.value ?? "",
    programmeLevelId: programmeLevelItems.value[0]?.value ?? "",
    code: "",
    name: "",
    awardName: "",
    minimumDurationYears: 4,
    maximumDurationYears: 6,
    legacyProgrammeCode: "",
    changeReason: "",
    expectedVersion: 0,
  });
  programmeModalOpen.value = true;
}

async function startProgrammeCreation() {
  if (
    requestedUnitId.value &&
    !leafUnits.value.some(({ value }) => value === requestedUnitId.value)
  ) {
    await showError(
      "Programme owner unavailable",
      "Select an active academic unit without children.",
    );
    return;
  }
  if (!overview.value) {
    await Swal.fire({
      title: "Programme setup is still loading",
      text: "Wait for the programme catalogue to finish loading, then select New programme again.",
      icon: "info",
      confirmButtonColor: "var(--color-uzazure-600)",
    });
    return;
  }

  const nextPrerequisite = missingProgrammePrerequisites.value[0];
  if (!nextPrerequisite) {
    initialiseProgrammeForm();
    return;
  }

  const prerequisiteList = missingProgrammePrerequisites.value
    .map((prerequisite) => `<li class="mb-2">${prerequisite.instruction}</li>`)
    .join("");
  const result = await Swal.fire({
    title: "Complete programme setup",
    html: `<p class="mb-3 text-left">Complete the following before creating a programme:</p><ul class="list-disc pl-5 text-left">${prerequisiteList}</ul>`,
    icon: "info",
    showCancelButton: true,
    confirmButtonText: nextPrerequisite.actionLabel,
    cancelButtonText: "Stay here",
    confirmButtonColor: "var(--color-uzazure-600)",
  });
  if (!result.isConfirmed) return;

  if (nextPrerequisite.target === "levels" || nextPrerequisite.target === "types") {
    activeDataset.value = nextPrerequisite.target;
    return;
  }
  await navigateTo(nextPrerequisite.target);
}

function editProgramme(programme: ProgrammeSummary) {
  originalProgrammeCode.value = programme.code;
  Object.assign(programmeForm, {
    id: programme.id,
    status: programme.status,
    owningAcademicUnitId: programme.owningAcademicUnitId,
    programmeTypeId: programme.programmeTypeId,
    programmeLevelId: programme.programmeLevelId,
    code: programme.code,
    name: programme.name,
    awardName: programme.awardName,
    minimumDurationYears: durationYearsFromPeriods(programme.minimumDurationPeriods),
    maximumDurationYears: durationYearsFromPeriods(programme.maximumDurationPeriods),
    legacyProgrammeCode: programme.legacyProgrammeCode ?? "",
    changeReason: "",
    expectedVersion: programme.version,
  });
  programmeModalOpen.value = true;
}

function openReferenceModal(kind: "level" | "type") {
  referenceKind.value = kind;
  Object.assign(referenceForm, {
    id: null,
    code: "",
    name: "",
    sortOrder: programmeLevels.value.length + 1,
    expectedVersion: 0,
  });
  referenceModalOpen.value = true;
}

function editReference(
  kind: "level" | "type",
  reference: ProgrammeLevelSummary | ProgrammeTypeSummary,
) {
  referenceKind.value = kind;
  Object.assign(referenceForm, {
    id: reference.id,
    code: reference.code,
    name: reference.name,
    sortOrder: kind === "level" ? (reference as ProgrammeLevelSummary).sortOrder : 1,
    expectedVersion: reference.version,
  });
  referenceModalOpen.value = true;
}

async function saveReference() {
  saving.value = true;
  const editing = Boolean(referenceForm.id);
  try {
    const isLevel = referenceKind.value === "level";
    const createdReferenceCode = referenceForm.code.trim();
    const collectionPath = isLevel
      ? "/api/academic/programme-levels"
      : "/api/academic/programme-types";
    await api.request(editing ? `${collectionPath}/${referenceForm.id}` : collectionPath, {
      method: editing ? "PUT" : "POST",
      body: editing
        ? isLevel
          ? {
              name: referenceForm.name,
              sortOrder: referenceForm.sortOrder,
              expectedVersion: referenceForm.expectedVersion,
            }
          : { name: referenceForm.name, expectedVersion: referenceForm.expectedVersion }
        : isLevel
          ? {
              code: referenceForm.code,
              name: referenceForm.name,
              sortOrder: referenceForm.sortOrder,
            }
          : { code: referenceForm.code, name: referenceForm.name },
    });
    await academicSetup.loadOverview();
    search.value = createdReferenceCode;
    referenceModalOpen.value = false;
    toast.add({
      title: `Programme ${referenceKind.value} ${editing ? "updated" : "created"}`,
      color: "success",
      icon: "i-lucide-tags",
    });
  } catch (error) {
    await showError(
      `Programme ${referenceKind.value} could not be ${editing ? "updated" : "created"}`,
      api.errorMessage(error),
    );
  } finally {
    saving.value = false;
  }
}

async function saveProgramme() {
  saving.value = true;
  const isEdit = Boolean(programmeForm.id);
  try {
    const savedProgrammeCode = programmeForm.code.trim();
    const body: Record<string, unknown> = {
      owningAcademicUnitId: programmeForm.owningAcademicUnitId,
      programmeTypeId: programmeForm.programmeTypeId,
      programmeLevelId: programmeForm.programmeLevelId,
      code: programmeForm.code,
      name: programmeForm.name,
      awardName: programmeForm.awardName,
      minimumDurationPeriods: durationPeriodsFromYears(programmeForm.minimumDurationYears),
      maximumDurationPeriods: durationPeriodsFromYears(programmeForm.maximumDurationYears),
      legacyProgrammeCode: programmeForm.legacyProgrammeCode || null,
    };
    if (isEdit) {
      body.changeReason = programmeForm.changeReason;
      body.expectedVersion = programmeForm.expectedVersion;
    }
    await api.request(
      isEdit ? `/api/academic/programmes/${programmeForm.id}` : "/api/academic/programmes",
      {
        method: isEdit ? "PUT" : "POST",
        body,
      },
    );
    await academicSetup.loadOverview();
    search.value = savedProgrammeCode;
    programmeModalOpen.value = false;
    toast.add(
      isEdit
        ? { title: "Programme updated", color: "success", icon: "i-lucide-graduation-cap" }
        : {
            title: "Programme created in draft",
            description: "Build and approve a curriculum version before activation.",
            color: "success",
            icon: "i-lucide-graduation-cap",
          },
    );
  } catch (error) {
    await showError(
      `Programme could not be ${isEdit ? "updated" : "created"}`,
      api.errorMessage(error),
    );
  } finally {
    saving.value = false;
  }
}

async function activateProgramme(programme: ProgrammeSummary) {
  const confirmed = await confirmAction({
    title: `Activate ${programme.code}?`,
    text: "The programme becomes available to downstream Admissions and Student Records. An approved curriculum is required.",
    confirmButtonText: "Activate programme",
    icon: "question",
  });
  if (!confirmed) return;
  activeProgrammeId.value = programme.id;
  try {
    await api.request(`/api/academic/programmes/${programme.id}/activate`, {
      method: "POST",
      body: { expectedVersion: programme.version },
    });
    await academicSetup.loadOverview();
    toast.add({ title: "Programme activated", color: "success", icon: "i-lucide-badge-check" });
  } catch (error) {
    await showError("Programme could not be activated", api.errorMessage(error));
  } finally {
    activeProgrammeId.value = null;
  }
}

function statusTone(status: string) {
  if (status === "ACTIVE") return "success" as const;
  if (status === "DRAFT") return "info" as const;
  if (status === "INACTIVE") return "warning" as const;
  return "neutral" as const;
}

const { bind: bindCompactAction } = useCompactRegisterAction();
bindCompactAction(
  "programme-levels",
  () => programmeLevels.value,
  { edit: (row) => editReference("level", row) },
  () => {
    activeDataset.value = "levels";
  },
);
bindCompactAction(
  "programme-types",
  () => programmeTypes.value,
  { edit: (row) => editReference("type", row) },
  () => {
    activeDataset.value = "types";
  },
);
</script>

<template>
  <UDashboardPanel>
    <template #header>
      <EmhareRegisterToolbar title="Programme catalogue">
        <UInput
          v-model="search"
          icon="i-lucide-search"
          aria-label="Search the current register"
          placeholder="Search the current register"
          class="min-w-44 grow sm:max-w-96"
        />
        <template #actions>
          <UButton
            icon="i-lucide-refresh-cw"
            aria-label="Refresh"
            color="neutral"
            variant="outline"
            :loading="academicSetup.loading.value"
            @click="academicSetup.loadOverview"
          />
          <UButton
            v-if="
              (activeDataset === 'levels' &&
                hasPermission('ACADEMIC_SETUP_PROGRAMME_LEVEL_CREATE')) ||
              (activeDataset === 'types' && hasPermission('ACADEMIC_SETUP_PROGRAMME_TYPE_CREATE'))
            "
            :label="
              activeDataset === 'levels' ? 'Import programme levels' : 'Import programme types'
            "
            icon="i-lucide-upload"
            color="neutral"
            variant="outline"
            :to="{
              path: '/operations/catalogue-imports',
              query: {
                dataset: activeDataset === 'levels' ? 'programme-levels' : 'programme-types',
              },
            }"
          />
          <UButton
            v-if="
              activeDataset === 'programmes' && hasPermission('ACADEMIC_SETUP_PROGRAMME_UPDATE')
            "
            label="Correct imported durations"
            icon="i-lucide-history"
            color="neutral"
            variant="outline"
            :to="{
              path: '/operations/catalogue-imports',
              query: { dataset: 'programme-duration-corrections' },
            }"
          />
          <EmhareOwnedCatalogueImport
            v-if="activeDataset === 'programmes'"
            dataset="programmes"
            :owners="leafUnits"
            :unit-id="requestedUnitId"
          />
          <UButton
            v-if="activeDataset === 'programmes'"
            label="New programme"
            icon="i-lucide-plus"
            @click="startProgrammeCreation"
          />
          <UButton
            v-else-if="activeDataset === 'levels'"
            label="New programme level"
            icon="i-lucide-layers"
            @click="openReferenceModal('level')"
          />
          <UButton
            v-else
            label="New programme type"
            icon="i-lucide-tags"
            @click="openReferenceModal('type')"
          />
        </template>
      </EmhareRegisterToolbar>
    </template>

    <template #body>
      <div class="space-y-3 px-3 py-2 sm:px-6">
        <div v-if="selectedOwner" class="flex flex-wrap items-center gap-3 text-sm">
          <UButton
            label="Back to Academic Structure"
            icon="i-lucide-arrow-left"
            color="neutral"
            variant="link"
            :to="{ path: '/operations/academic-structure', query: { unitId: selectedOwner.id } }"
          />
          <span class="font-medium">{{ selectedOwner.code }} · {{ selectedOwner.name }}</span>
        </div>

        <UAlert
          v-if="academicSetup.loadError.value"
          color="error"
          variant="soft"
          icon="i-lucide-circle-alert"
          title="Programme catalogue unavailable"
          :description="academicSetup.loadError.value"
        />
        <div class="flex flex-wrap items-center gap-x-3 gap-y-1.5">
          <UTabs v-model="activeDataset" :items="datasetTabs" value-key="value" class="min-w-0" />
          <EmhareRecordStatusSelect
            v-if="activeDataset === 'programmes' && hasPermission('ACADEMIC_SETUP_PROGRAMME_READ')"
            v-model="archiveStatus"
          />
          <span v-if="activeDataset === 'programmes'" class="text-sm text-muted">
            {{ programmes.filter((programme) => programme.status === "ACTIVE").length }} active
          </span>
          <UPopover>
            <UButton
              label="Curriculum rules"
              icon="i-lucide-circle-help"
              color="neutral"
              variant="link"
              class="sm:ms-auto"
            />
            <template #content>
              <p class="max-w-xs p-3 text-sm text-muted">
                Curriculum changes belong to approved programme versions. Earlier versions remain
                available.
              </p>
            </template>
          </UPopover>
        </div>
        <UAlert
          v-if="activeDataset === 'programmes' && missingProgrammePrerequisites.length"
          color="warning"
          variant="soft"
          icon="i-lucide-list-checks"
          title="Programme setup required"
          :description="programmeCreationGuidance"
        />
        <UCard
          v-if="activeDataset === 'programmes' && archiveStatus !== 'deleted'"
          :ui="{ body: 'p-0' }"
        >
          <EmharePaginatedTable
            :data="filteredProgrammes"
            :columns="columns"
            :loading="academicSetup.loading.value"
            :ui="{ th: 'px-3 py-2', td: 'px-3 py-2' }"
            sticky
          >
            <template #code-cell="{ row }"
              ><span class="font-mono font-semibold text-primary">{{
                row.original.code
              }}</span></template
            >
            <template #name-cell="{ row }"
              ><div>
                <NuxtLink
                  :to="'/operations/records/programmes/' + row.original.id"
                  class="font-medium text-primary underline-offset-4 hover:underline"
                  >{{ row.original.name }}</NuxtLink
                >
                <p class="text-xs text-muted">{{ row.original.awardName }}</p>
              </div></template
            >
            <template #minimumDurationPeriods-cell="{ row }"
              ><span class="whitespace-nowrap">{{
                durationLabel(
                  row.original.minimumDurationPeriods,
                  row.original.maximumDurationPeriods,
                )
              }}</span></template
            >
            <template #status-cell="{ row }"
              ><EmhareStatusPill
                :label="row.original.status"
                :tone="statusTone(row.original.status)"
            /></template>
            <template #actions-cell="{ row }"
              ><div class="flex justify-end gap-2">
                <UButton
                  label="Edit"
                  icon="i-lucide-pencil"
                  color="neutral"
                  variant="ghost"
                  @click="editProgramme(row.original)"
                /><UButton
                  label="Curriculum"
                  color="neutral"
                  variant="ghost"
                  icon="i-lucide-list-tree"
                  :to="`/operations/curriculum?programmeId=${row.original.id}`"
                /><UButton
                  v-if="row.original.status === 'DRAFT'"
                  label="Activate"
                  color="primary"
                  variant="ghost"
                  :loading="activeProgrammeId === row.original.id"
                  @click="activateProgramme(row.original)"
                /></div
            ></template>
            <template #empty
              ><div class="py-12 text-center">
                <UIcon name="i-lucide-graduation-cap" class="mx-auto size-8 text-muted" />
                <p class="mt-3 font-medium text-highlighted">No programmes configured</p>
                <p class="mx-auto mt-1 max-w-2xl text-sm text-muted">
                  {{
                    programmeCreationGuidance || "Select New programme to add the first programme."
                  }}
                </p>
              </div></template
            >
          </EmharePaginatedTable>
        </UCard>
        <EmhareDeletedRegisterPanel
          v-if="activeDataset === 'programmes' && archiveStatus !== 'current'"
          title="Deleted programmes"
          kind="programmes"
          :rows="deletedProgrammes"
          :columns="archivedProgrammeColumns"
          :loading="archiveLoading"
          :error="archiveError"
        />
        <EmhareRegisterPanel
          v-if="activeDataset === 'levels'"
          title="Programme levels"
          description="Govern the ordered qualification levels used by programme records."
          :record-count="programmeLevels.length"
        >
          <EmharePaginatedCollection
            v-slot="{ items: paginatedLevels }"
            :items="filteredProgrammeLevels"
          >
            <div class="overflow-x-auto">
              <table class="w-full min-w-[720px] text-left text-sm">
                <thead class="bg-muted/40 text-xs uppercase text-muted">
                  <tr>
                    <th class="px-3 py-2">Order</th>
                    <th class="px-3 py-2">Code</th>
                    <th class="px-3 py-2">Name</th>
                    <th class="px-3 py-2">Status</th>
                    <th class="px-3 py-2 text-right">Actions</th>
                  </tr>
                </thead>
                <tbody>
                  <tr
                    v-for="level in paginatedLevels"
                    :key="level.id"
                    class="border-t border-muted"
                  >
                    <td class="px-3 py-2">
                      <EmhareCompactRecordLink kind="programme-levels" :record-id="level.id">
                        {{ level.sortOrder }}
                      </EmhareCompactRecordLink>
                    </td>
                    <td class="px-3 py-2 font-mono text-xs text-primary">{{ level.code }}</td>
                    <td class="px-3 py-2 font-medium">{{ level.name }}</td>
                    <td class="px-3 py-2">
                      <EmhareStatusPill :label="level.status" :tone="statusTone(level.status)" />
                    </td>
                    <td class="px-3 py-2 text-right">
                      <UButton
                        label="Edit"
                        icon="i-lucide-pencil"
                        color="neutral"
                        variant="ghost"
                        @click="editReference('level', level)"
                      />
                    </td>
                  </tr>
                  <tr v-if="!filteredProgrammeLevels.length">
                    <td colspan="5" class="px-4 py-8 text-center text-muted">
                      No programme levels match this view.
                    </td>
                  </tr>
                </tbody>
              </table>
            </div>
          </EmharePaginatedCollection>
        </EmhareRegisterPanel>
        <EmhareRegisterPanel
          v-else-if="activeDataset === 'types'"
          title="Programme types"
          description="Govern programme classifications used throughout academic setup and admissions."
          :record-count="programmeTypes.length"
        >
          <EmharePaginatedCollection
            v-slot="{ items: paginatedProgrammeTypes }"
            :items="filteredProgrammeTypes"
          >
            <div class="overflow-x-auto">
              <table class="w-full min-w-[640px] text-left text-sm">
                <thead class="bg-muted/40 text-xs uppercase text-muted">
                  <tr>
                    <th class="px-3 py-2">Code</th>
                    <th class="px-3 py-2">Name</th>
                    <th class="px-3 py-2">Status</th>
                    <th class="px-3 py-2 text-right">Actions</th>
                  </tr>
                </thead>
                <tbody>
                  <tr
                    v-for="programmeType in paginatedProgrammeTypes"
                    :key="programmeType.id"
                    class="border-t border-muted"
                  >
                    <td class="px-3 py-2 font-mono text-xs text-primary">
                      <EmhareCompactRecordLink kind="programme-types" :record-id="programmeType.id">
                        {{ programmeType.code }}
                      </EmhareCompactRecordLink>
                    </td>
                    <td class="px-3 py-2 font-medium">{{ programmeType.name }}</td>
                    <td class="px-3 py-2">
                      <EmhareStatusPill
                        :label="programmeType.status"
                        :tone="statusTone(programmeType.status)"
                      />
                    </td>
                    <td class="px-3 py-2 text-right">
                      <UButton
                        label="Edit"
                        icon="i-lucide-pencil"
                        color="neutral"
                        variant="ghost"
                        @click="editReference('type', programmeType)"
                      />
                    </td>
                  </tr>
                  <tr v-if="!filteredProgrammeTypes.length">
                    <td colspan="4" class="px-4 py-8 text-center text-muted">
                      No programme types match this view.
                    </td>
                  </tr>
                </tbody>
              </table>
            </div>
          </EmharePaginatedCollection>
        </EmhareRegisterPanel>
      </div>
    </template>
  </UDashboardPanel>

  <EmhareRecordDrawer
    v-model:open="referenceModalOpen"
    :title="`${referenceForm.id ? 'Edit' : 'Create'} programme ${referenceKind}`"
    description="Maintain controlled reference data used by programme records."
  >
    <template #body
      ><form
        id="programme-reference-form"
        class="grid gap-4 sm:grid-cols-2"
        @submit.prevent="saveReference"
      >
        <UFormField label="Code" required
          ><UInput
            v-model="referenceForm.code"
            class="w-full"
            :disabled="Boolean(referenceForm.id)" /></UFormField
        ><UFormField v-if="referenceKind === 'level'" label="Sort order" required
          ><UInput
            v-model.number="referenceForm.sortOrder"
            type="number"
            min="1"
            class="w-full" /></UFormField
        ><UFormField label="Name" required class="sm:col-span-2"
          ><UInput v-model="referenceForm.name" class="w-full"
        /></UFormField></form
    ></template>
    <template #footer
      ><UButton
        label="Cancel"
        color="neutral"
        variant="outline"
        @click="referenceModalOpen = false" /><UButton
        type="submit"
        form="programme-reference-form"
        :label="referenceForm.id ? 'Save changes' : `Create ${referenceKind}`"
        :loading="saving"
    /></template>
  </EmhareRecordDrawer>

  <EmhareRecordDrawer
    v-model:open="programmeModalOpen"
    presentation="page"
    :title="programmeForm.id ? 'Edit programme' : 'Create programme'"
    description="Create the stable programme identity; curriculum content is versioned separately."
  >
    <template #body>
      <form id="programme-form" class="grid gap-4 sm:grid-cols-2" @submit.prevent="saveProgramme">
        <UAlert
          v-if="programmeForm.id && programmeForm.status !== 'DRAFT'"
          color="info"
          variant="soft"
          icon="i-lucide-lock-keyhole"
          title="Programme code locked"
          description="You can change the owning academic unit. The programme code stays the same after activation."
          class="sm:col-span-2"
        />
        <UFormField label="Owning academic unit" required class="sm:col-span-2"
          ><USelectMenu
            role="combobox"
            aria-label="Owning academic unit"
            v-model="programmeForm.owningAcademicUnitId"
            :items="leafUnits"
            value-key="value"
            class="w-full"
            :disabled="Boolean(!programmeForm.id && requestedUnitId)"
        /></UFormField>
        <UFormField label="Programme type" required
          ><USelectMenu
            role="combobox"
            aria-label="Programme type"
            v-model="programmeForm.programmeTypeId"
            :items="programmeTypeItems"
            value-key="value"
            class="w-full"
        /></UFormField>
        <UFormField label="Programme level" required
          ><USelectMenu
            role="combobox"
            aria-label="Programme level"
            v-model="programmeForm.programmeLevelId"
            :items="programmeLevelItems"
            value-key="value"
            class="w-full"
        /></UFormField>
        <UFormField
          label="Programme code"
          :description="
            originalProgrammeCode.length > 5
              ? 'Keep the imported code or replace it with a code of up to 5 characters.'
              : 'Up to 5 characters.'
          "
          required
          ><UInput
            v-model="programmeForm.code"
            class="w-full"
            placeholder="BSCIT"
            :maxlength="originalProgrammeCode.length > 5 ? 12 : 5"
            :disabled="Boolean(programmeForm.id && programmeForm.status !== 'DRAFT')"
        /></UFormField>
        <UFormField label="Legacy programme code"
          ><UInput v-model="programmeForm.legacyProgrammeCode" class="w-full"
        /></UFormField>
        <UFormField label="Programme name" required class="sm:col-span-2"
          ><UInput v-model="programmeForm.name" class="w-full"
        /></UFormField>
        <UFormField label="Award name" required class="sm:col-span-2"
          ><UInput v-model="programmeForm.awardName" class="w-full"
        /></UFormField>
        <UFormField label="Minimum duration (years)" required
          ><UInput
            v-model.number="programmeForm.minimumDurationYears"
            type="number"
            min="0.5"
            step="0.5"
            class="w-full"
        /></UFormField>
        <UFormField label="Maximum duration (years)" required
          ><UInput
            v-model.number="programmeForm.maximumDurationYears"
            type="number"
            min="0.5"
            step="0.5"
            class="w-full"
        /></UFormField>
        <UFormField
          v-if="programmeForm.id"
          label="Change reason"
          description="Recorded in the audited programme history."
          required
          class="sm:col-span-2"
          ><UTextarea
            v-model="programmeForm.changeReason"
            class="w-full"
            :rows="3"
            minlength="10"
            maxlength="1000"
            placeholder="Explain why this programme record is being corrected."
        /></UFormField>
      </form>
    </template>
    <template #footer
      ><UButton
        label="Cancel"
        color="neutral"
        variant="outline"
        @click="programmeModalOpen = false" /><UButton
        type="submit"
        form="programme-form"
        :label="programmeForm.id ? 'Save changes' : 'Create draft programme'"
        icon="i-lucide-check"
        :loading="saving"
    /></template>
  </EmhareRecordDrawer>
</template>
