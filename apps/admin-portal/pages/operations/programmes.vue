<script setup lang="ts">
import EmhareRowAction from "@emhare/portal-shell/components/actions/EmhareRowAction.vue";
import EmhareRemoteSelect from "@emhare/portal-shell/components/forms/EmhareRemoteSelect.vue";
import {
  useServerRegister,
  useServerRegisters,
} from "@emhare/portal-shell/composables/useServerRegister";
import Swal from "sweetalert2";
import type { TableColumn } from "@nuxt/ui";
import type {
  ProgrammeLevelSummary,
  ProgrammeSummary,
  ProgrammeTypeSummary,
} from "@emhare/portal-shell/types/academic";

definePageMeta({ layout: "dashboard" });

const api = useEmhareApi();
const { hasPermission } = useEmhareAuth();
const toast = useToast();
const { confirmAction, showError } = useEmhareConfirm();
const { durationLabel, durationPeriodsFromYears, durationYearsFromPeriods } =
  useProgrammeStudyPeriod();

const search = ref("");
const requestedUnitId = ref("");
const ownerScope = () => ({ ownerId: requestedUnitId.value || undefined });
const ownerRegister = useServerRegister("academicUnits", () => ({
  id: requestedUnitId.value || undefined,
  eligibleOwner: true,
  size: 1,
}));
const leafUnits = computed(() =>
  ownerRegister.items.map((row) => ({ label: row.code + " · " + row.name, value: row.id })),
);
const selectedOwner = computed(() => (requestedUnitId.value ? ownerRegister.items[0] : undefined));
const archiveStatus = ref<"current" | "deleted" | "all">("current");
const activeDataset = ref<"programmes" | "levels" | "types">("programmes");
const programmeRegister = useServerRegister(
  "programmes",
  () =>
    activeDataset.value === "programmes" && archiveStatus.value !== "deleted" ? ownerScope() : null,
  search,
);
const archived = useServerRegister(
  "programmes",
  () =>
    activeDataset.value === "programmes" && archiveStatus.value !== "current"
      ? { ...ownerScope(), deleted: true }
      : null,
  search,
);
const activeProgrammes = useServerRegister("programmes", () => ({
  ...ownerScope(),
  status: "ACTIVE",
  size: 1,
}));
const levelRegister = useServerRegister(
  "programmeLevels",
  () => (activeDataset.value === "levels" ? {} : { size: 1 }),
  computed(() => (activeDataset.value === "levels" ? search.value : "")),
);
const typeRegister = useServerRegister(
  "programmeTypes",
  () => (activeDataset.value === "types" ? {} : { size: 1 }),
  computed(() => (activeDataset.value === "types" ? search.value : "")),
);
const activeLevels = useServerRegister("programmeLevels", () => ({ status: "ACTIVE", size: 1 }));
const activeTypes = useServerRegister("programmeTypes", () => ({ status: "ACTIVE", size: 1 }));
const leafTypes = useServerRegister("academicUnitTypes", () => ({
  status: "ACTIVE",
  leafAllowed: true,
  size: 1,
}));
const academicSetup = useServerRegisters(
  ownerRegister,
  programmeRegister,
  archived,
  activeProgrammes,
  levelRegister,
  typeRegister,
  activeLevels,
  activeTypes,
  leafTypes,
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

const missingProgrammePrerequisites = computed(() => {
  if (academicSetup.loading.value || academicSetup.loadError.value) return [];

  const prerequisites: Array<{
    key: "academic-unit" | "programme-level" | "programme-type";
    instruction: string;
    actionLabel: string;
    target: "/operations/academic-structure" | "levels" | "types";
  }> = [];

  if (!leafUnits.value.length) {
    const instruction = leafTypes.total
      ? "Create an active academic unit using a hierarchy level that can own academic records, and keep the unit without child units."
      : "Create and activate an academic hierarchy level that can own academic records, then create an active academic unit at that level without child units.";
    prerequisites.push({
      key: "academic-unit",
      instruction,
      actionLabel: "Open academic structure",
      target: "/operations/academic-structure",
    });
  }
  if (!activeLevels.total) {
    prerequisites.push({
      key: "programme-level",
      instruction:
        "Create and activate at least one programme level from the Programme levels tab.",
      actionLabel: "Open programme levels",
      target: "levels",
    });
  }
  if (!activeTypes.total) {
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
const datasetTabs = computed(() => [
  {
    label: "Programmes",
    value: "programmes",
    icon: "i-lucide-graduation-cap",
    badge: programmeRegister.total,
  },
  {
    label: "Programme levels",
    value: "levels",
    icon: "i-lucide-layers",
    badge: levelRegister.total,
  },
  {
    label: "Programme types",
    value: "types",
    icon: "i-lucide-tags",
    badge: typeRegister.total,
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
    requestedUnitId.value = query.get("unitId") ?? "";
    await academicSetup.refresh();
    await levelRegister.prepareAction(query, "programme-levels");
    await typeRegister.prepareAction(query, "programme-types");
    const existing = await programmeRegister.find(query.get("edit"), ownerScope());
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
    programmeTypeId: activeTypes.items[0]?.id ?? "",
    programmeLevelId: activeLevels.items[0]?.id ?? "",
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
  if (academicSetup.loading.value || academicSetup.loadError.value) {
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
    sortOrder: levelRegister.total + 1,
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
    await academicSetup.refresh();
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
      if (programmeForm.status !== "DRAFT") body.changeReason = programmeForm.changeReason.trim();
      body.expectedVersion = programmeForm.expectedVersion;
    }
    await api.request(
      isEdit ? `/api/academic/programmes/${programmeForm.id}` : "/api/academic/programmes",
      {
        method: isEdit ? "PUT" : "POST",
        body,
      },
    );
    await academicSetup.refresh();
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
    await academicSetup.refresh();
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
  () => levelRegister.actionItems,
  { edit: (row) => editReference("level", row) },
  () => {
    activeDataset.value = "levels";
  },
);
bindCompactAction(
  "programme-types",
  () => typeRegister.actionItems,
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
            @click="academicSetup.refresh"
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
            {{ activeProgrammes.total }} active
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
            v-bind="programmeRegister.table"
            :data="programmeRegister.items"
            :query-fields="{
              minimumDurationPeriods: (row) =>
                durationLabel(row.minimumDurationPeriods, row.maximumDurationPeriods),
            }"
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
                  class="block min-w-48 font-medium text-primary underline-offset-4 hover:underline"
                  >{{ row.original.name }}</NuxtLink
                >
                <p v-if="row.original.awardName !== row.original.name" class="text-xs text-muted">
                  {{ row.original.awardName }}
                </p>
              </div></template
            >
            <template #programmeLevelName-cell="{ row }">
              <details
                v-if="row.original.programmeLevelName?.includes(' (')"
                class="max-w-48 text-sm"
              >
                <summary class="cursor-pointer font-medium">
                  {{ row.original.programmeLevelName.split(" (")[0] }}
                </summary>
                <p class="mt-1 text-xs">{{ row.original.programmeLevelName }}</p>
              </details>
              <span v-else>{{ row.original.programmeLevelName }}</span>
            </template>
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
              ><div class="flex flex-wrap justify-end gap-1">
                <EmhareRowAction
                  icon="i-lucide-pencil"
                  label="Edit"
                  color="neutral"
                  @click="editProgramme(row.original)"
                /><EmhareRowAction
                  icon="i-lucide-list-tree"
                  label="Curriculum"
                  color="neutral"
                  :to="`/operations/curriculum?programmeId=${row.original.id}`"
                /><EmhareRowAction
                  icon="i-lucide-circle-check"
                  v-if="row.original.status === 'DRAFT'"
                  label="Activate"
                  color="primary"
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
          :table="archived.table"
          :rows="archived.items"
          :columns="archivedProgrammeColumns"
          :loading="archived.loading"
          :error="archived.error"
        />
        <EmhareRegisterPanel
          v-if="activeDataset === 'levels'"
          title="Programme levels"
          :record-count="levelRegister.total"
        >
          <EmharePaginatedTable
            v-bind="levelRegister.table"
            :data="levelRegister.items"
            :columns="[
              { accessorKey: 'sortOrder', header: 'Order' },
              { accessorKey: 'code', header: 'Code' },
              { accessorKey: 'name', header: 'Name' },
              { accessorKey: 'status', header: 'Status' },
              { id: 'actions', header: 'Actions' },
            ]"
            ><template #sortOrder-cell="{ row: { original: level } }">
              <EmhareCompactRecordLink kind="programme-levels" :record-id="level.id">
                {{ level.sortOrder }}
              </EmhareCompactRecordLink>
            </template>
            <template #code-cell="{ row: { original: level } }"
              ><div class="font-mono text-xs text-primary">{{ level.code }}</div></template
            >
            <template #name-cell="{ row: { original: level } }"
              ><div class="font-medium">{{ level.name }}</div></template
            >
            <template #status-cell="{ row: { original: level } }">
              <EmhareStatusPill :label="level.status" :tone="statusTone(level.status)" />
            </template>
            <template #actions-cell="{ row: { original: level } }"
              ><div class="text-right">
                <EmhareRowAction
                  label="Edit"
                  icon="i-lucide-pencil"
                  color="neutral"
                  @click="editReference('level', level)"
                /></div
            ></template>
            <template #empty> No programme levels match this view. </template></EmharePaginatedTable
          >
        </EmhareRegisterPanel>
        <EmhareRegisterPanel
          v-else-if="activeDataset === 'types'"
          title="Programme types"
          :record-count="typeRegister.total"
        >
          <EmharePaginatedTable
            v-bind="typeRegister.table"
            :data="typeRegister.items"
            :columns="[
              { accessorKey: 'code', header: 'Code' },
              { accessorKey: 'name', header: 'Name' },
              { accessorKey: 'status', header: 'Status' },
              { id: 'actions', header: 'Actions' },
            ]"
            ><template #code-cell="{ row: { original: programmeType } }"
              ><div class="font-mono text-xs text-primary">
                <EmhareCompactRecordLink kind="programme-types" :record-id="programmeType.id">
                  {{ programmeType.code }}
                </EmhareCompactRecordLink>
              </div></template
            >
            <template #name-cell="{ row: { original: programmeType } }"
              ><div class="font-medium">{{ programmeType.name }}</div></template
            >
            <template #status-cell="{ row: { original: programmeType } }">
              <EmhareStatusPill
                :label="programmeType.status"
                :tone="statusTone(programmeType.status)"
              />
            </template>
            <template #actions-cell="{ row: { original: programmeType } }"
              ><div class="text-right">
                <EmhareRowAction
                  label="Edit"
                  icon="i-lucide-pencil"
                  color="neutral"
                  @click="editReference('type', programmeType)"
                /></div
            ></template>
            <template #empty> No programme types match this view. </template></EmharePaginatedTable
          >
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
          ><EmhareRemoteSelect
            role="combobox"
            aria-label="Owning academic unit"
            v-model="programmeForm.owningAcademicUnitId"
            resource="academicUnits"
            :params="{ eligibleOwner: true }"
            class="w-full"
            :disabled="Boolean(!programmeForm.id && requestedUnitId)"
        /></UFormField>
        <UFormField label="Programme type" required
          ><EmhareRemoteSelect
            role="combobox"
            aria-label="Programme type"
            v-model="programmeForm.programmeTypeId"
            resource="programmeTypes"
            :params="{ status: 'ACTIVE' }"
            class="w-full"
        /></UFormField>
        <UFormField label="Programme level" required
          ><EmhareRemoteSelect
            role="combobox"
            aria-label="Programme level"
            v-model="programmeForm.programmeLevelId"
            resource="programmeLevels"
            :params="{ status: 'ACTIVE' }"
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
          v-if="programmeForm.id && programmeForm.status !== 'DRAFT'"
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
