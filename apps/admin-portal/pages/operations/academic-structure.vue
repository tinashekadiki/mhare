<script setup lang="ts">
import { useDeletedRegisterRecords } from "@emhare/portal-shell/composables/useDeletedRegisterRecords";
import type { TableColumn } from "@nuxt/ui";
import type {
  AcademicModuleSummary,
  AcademicUnitSummary,
  AcademicUnitTypeSummary,
  ProgrammeSummary,
} from "@emhare/portal-shell/types/academic";

definePageMeta({ layout: "dashboard" });

const api = useEmhareApi();
const toast = useToast();
const { hasPermission, hasPermissionPrefix } = useEmhareAuth();
const { confirmAction, showError } = useEmhareConfirm();
const academicSetup = useAcademicSetup();
const unitTypeModalOpen = ref(false);
const academicUnitModalOpen = ref(false);
const saving = ref(false);
const creationParentId = ref<string | null>(null);
const activeDataset = ref("units");
const openedUnitId = ref<string | null>(null);
const openedProgrammeId = ref<string | null>(null);
const initialVersionId = ref("");
const showDraftVersions = ref(false);
const {
  status: unitStatus,
  rows: deletedUnits,
  loading: deletedUnitsLoading,
  error: deletedUnitsError,
  refresh: refreshDeletedUnits,
} = useDeletedRegisterRecords<AcademicUnitSummary>(
  "/api/academic/units?deletedOnly=true",
  api.request,
  api.errorMessage,
);
const unitTypeForm = reactive({
  id: null as string | null,
  code: "",
  name: "",
  levelOrder: 1,
  leafAllowed: false,
  expectedVersion: 0,
});
const originalUnitTypeId = ref("");
const academicUnitForm = reactive({
  deleted: false,
  id: null as string | null,
  academicUnitTypeId: "",
  parentId: "",
  code: "",
  name: "",
  legacyFacultyCode: "",
  legacyDepartmentCode: "",
  expectedVersion: 0,
});

const unitTypeColumns: TableColumn<AcademicUnitTypeSummary>[] = [
  { accessorKey: "levelOrder", header: "Level" },
  { accessorKey: "code", header: "Code" },
  { accessorKey: "name", header: "Unit type" },
  { accessorKey: "leafAllowed", header: "Can own academic records" },
  { accessorKey: "status", header: "Status" },
  { id: "actions", header: "Actions" },
];

const unitColumns: TableColumn<AcademicUnitSummary & { depth: number; parentName: string }>[] = [
  { accessorKey: "code", header: "Code" },
  { accessorKey: "name", header: "Academic unit" },
  { accessorKey: "academicUnitTypeCode", header: "Type" },
  { accessorKey: "status", header: "Status" },
  { id: "actions", header: "Actions" },
];
const deletedUnitColumns = computed(() =>
  hasPermission("ACADEMIC_SETUP_UNIT_UPDATE") || hasPermission("ACADEMIC_SETUP_UNIT_DELETE")
    ? unitColumns
    : unitColumns.filter((column) => column.id !== "actions"),
);
const canReadDeletedUnits = computed(() =>
  ["ACADEMIC_SETUP_UNIT_CREATE", "ACADEMIC_SETUP_UNIT_UPDATE", "ACADEMIC_SETUP_UNIT_DELETE"].some(
    hasPermission,
  ),
);
const programmeColumns: TableColumn<ProgrammeSummary>[] = [
  { accessorKey: "code", header: "Code" },
  { accessorKey: "name", header: "Programme" },
  { accessorKey: "programmeLevelName", header: "Level" },
  { accessorKey: "status", header: "Status" },
  { id: "actions", header: "Actions" },
];

const moduleColumns: TableColumn<AcademicModuleSummary>[] = [
  { accessorKey: "code", header: "Code" },
  { accessorKey: "name", header: "Module" },
  { accessorKey: "creditValue", header: "Credits" },
  { accessorKey: "status", header: "Status" },
  { id: "actions", header: "Actions" },
];

const unitTypes = computed(() => academicSetup.overview.value?.academicUnitTypes ?? []);
const academicUnits = computed(() => academicSetup.overview.value?.academicUnits ?? []);
const programmes = computed(() => academicSetup.overview.value?.programmes ?? []);
const modules = computed(() => academicSetup.overview.value?.modules ?? []);
const nextLevelOrder = computed(
  () => Math.max(0, ...unitTypes.value.map((unitType) => unitType.levelOrder)) + 1,
);
const unitTypeItems = computed(() =>
  unitTypes.value
    .filter((unitType) => unitType.status === "ACTIVE")
    .map((unitType) => ({ label: `${unitType.levelOrder}. ${unitType.name}`, value: unitType.id })),
);
const academicUnitGuidance = computed(() =>
  unitTypeItems.value.length
    ? []
    : ["Create and activate at least one hierarchy level before creating an academic unit."],
);
const selectedUnitType = computed(() =>
  unitTypes.value.find((unitType) => unitType.id === academicUnitForm.academicUnitTypeId),
);
const deletedParent = computed(() =>
  academicUnitForm.deleted
    ? deletedUnits.value.find((unit) => unit.id === academicUnitForm.parentId)
    : undefined,
);
const parentItems = computed(() => {
  const requiredParentLevel = (selectedUnitType.value?.levelOrder ?? 1) - 1;
  const owners = new Set([
    ...programmes.value.map((item) => item.owningAcademicUnitId),
    ...modules.value.map((item) => item.owningAcademicUnitId),
  ]);
  const eligibleParents = academicUnits.value
    .filter(
      (unit) => unit.id !== academicUnitForm.id && unit.status === "ACTIVE" && !owners.has(unit.id),
    )
    .filter(
      (unit) =>
        unitTypes.value.find((type) => type.id === unit.academicUnitTypeId)?.levelOrder ===
        requiredParentLevel,
    )
    .map((unit) => ({ label: `${unit.code} · ${unit.name}`, value: unit.id }));
  const previous = deletedParent.value;
  if (!previous) return eligibleParents;
  return [
    { label: `${previous.code} · ${previous.name} (deleted)`, value: previous.id, disabled: true },
    ...eligibleParents,
  ];
});
const hierarchyRows = computed(() => buildHierarchyRows(academicUnits.value));
const openedUnit = computed(() =>
  academicUnits.value.find((unit) => unit.id === openedUnitId.value),
);
const unitBreadcrumbs = computed(() => {
  const ancestors: AcademicUnitSummary[] = [];
  let unit = openedUnit.value;
  while (unit) {
    ancestors.unshift(unit);
    const parentId = unit.parentId;
    unit = academicUnits.value.find((parent) => parent.id === parentId);
  }
  return ancestors;
});
const displayedUnitRows = computed(() =>
  openedUnit.value
    ? hierarchyRows.value.filter((unit) => unit.parentId === openedUnitId.value)
    : hierarchyRows.value,
);
const ownedProgrammes = computed(() =>
  openedUnit.value
    ? programmes.value.filter((programme) => programme.owningAcademicUnitId === openedUnitId.value)
    : [],
);
const ownedModules = computed(() =>
  openedUnit.value
    ? modules.value.filter((module) => module.owningAcademicUnitId === openedUnitId.value)
    : [],
);
const openedUnitType = computed(() =>
  unitTypes.value.find(({ id }) => id === openedUnit.value?.academicUnitTypeId),
);
const childUnitType = computed(() => {
  const openedLevel = openedUnitType.value?.levelOrder;
  if (openedLevel === undefined) return;
  return unitTypes.value.find(
    (type) => type.status === "ACTIVE" && type.levelOrder === openedLevel + 1,
  );
});
const canCreateChild = computed(() =>
  Boolean(
    hasPermission("ACADEMIC_SETUP_UNIT_CREATE") &&
    openedUnit.value?.status === "ACTIVE" &&
    childUnitType.value &&
    !ownedProgrammes.value.length &&
    !ownedModules.value.length,
  ),
);
const canOwnCatalogue = computed(
  () =>
    openedUnit.value?.status === "ACTIVE" &&
    openedUnitType.value?.status === "ACTIVE" &&
    Boolean(openedUnitType.value?.leafAllowed) &&
    displayedUnitRows.value.length === 0,
);
const openedProgramme = computed(() =>
  ownedProgrammes.value.find((programme) => programme.id === openedProgrammeId.value),
);
const showProgrammes = computed(() => {
  const unit = openedUnit.value;
  if (!unit) return false;
  return ownedProgrammes.value.length > 0 || canOwnCatalogue.value;
});
const datasets = computed(() => [
  {
    label: "Academic units",
    value: "units",
    icon: "i-lucide-building-2",
    badge: academicUnits.value.length,
  },
  {
    label: "Hierarchy levels",
    value: "unit-types",
    icon: "i-lucide-layers-3",
    badge: unitTypes.value.length,
  },
]);

onMounted(async () => {
  try {
    const query = new URLSearchParams(window.location.search);
    if (query.get("tab") === "unit-types") activeDataset.value = "unit-types";
    if (query.get("status") === "deleted" && canReadDeletedUnits.value)
      unitStatus.value = "deleted";
    if (query.get("refresh") === "1") await academicSetup.loadOverview();
    else await academicSetup.ensureOverview();
    const unit = academicUnits.value.find(({ id }) => id === query.get("unitId"));
    if (unit) {
      openUnit(unit.id);
      openedProgrammeId.value =
        ownedProgrammes.value.find(({ id }) => id === query.get("programmeId"))?.id ?? null;
      initialVersionId.value = query.get("versionId") ?? "";
      showDraftVersions.value = query.get("showDrafts") === "1";
      if (query.get("action") === "create-child" && canCreateChild.value) {
        openAcademicUnitCreation();
      }
    }
  } catch {
    // The shared error state is rendered below.
  }
});

function openUnit(unitId: string | null) {
  openedUnitId.value = unitId;
  openedProgrammeId.value = null;
  initialVersionId.value = "";
  showDraftVersions.value = false;
}

function openAcademicUnitCreation() {
  const parent = openedUnit.value;
  creationParentId.value = parent?.id ?? null;
  Object.assign(academicUnitForm, {
    deleted: false,
    id: null,
    academicUnitTypeId: (parent ? childUnitType.value : unitTypes.value[0])?.id ?? "",
    parentId: parent?.id ?? "",
    code: "",
    name: "",
    legacyFacultyCode: "",
    legacyDepartmentCode: "",
    expectedVersion: 0,
  });
  academicUnitModalOpen.value = true;
}

function changeUnitType(typeId: string) {
  academicUnitForm.academicUnitTypeId = typeId;
  academicUnitForm.parentId = "";
}

function createUnitType() {
  Object.assign(unitTypeForm, {
    id: null,
    code: "",
    name: "",
    levelOrder: nextLevelOrder.value,
    leafAllowed: false,
    expectedVersion: 0,
  });
  unitTypeModalOpen.value = true;
}

function editUnitType(unitType: AcademicUnitTypeSummary) {
  Object.assign(unitTypeForm, {
    id: unitType.id,
    code: unitType.code,
    name: unitType.name,
    levelOrder: unitType.levelOrder,
    leafAllowed: unitType.leafAllowed,
    expectedVersion: unitType.version,
  });
  unitTypeModalOpen.value = true;
}

async function saveUnitType() {
  saving.value = true;
  try {
    const editing = Boolean(unitTypeForm.id);
    await api.request(
      editing ? `/api/academic/unit-types/${unitTypeForm.id}` : "/api/academic/unit-types",
      {
        method: editing ? "PUT" : "POST",
        body: editing
          ? {
              code: unitTypeForm.code,
              name: unitTypeForm.name,
              leafAllowed: unitTypeForm.leafAllowed,
              expectedVersion: unitTypeForm.expectedVersion,
            }
          : {
              code: unitTypeForm.code,
              name: unitTypeForm.name,
              levelOrder: unitTypeForm.levelOrder,
              leafAllowed: unitTypeForm.leafAllowed,
            },
      },
    );
    await academicSetup.loadOverview();
    unitTypeModalOpen.value = false;
    toast.add({
      title: `Academic unit type ${editing ? "updated" : "created"}`,
      color: "success",
      icon: "i-lucide-network",
    });
  } catch (error) {
    await showError(
      `Unit type could not be ${unitTypeForm.id ? "updated" : "created"}`,
      api.errorMessage(error),
    );
  } finally {
    saving.value = false;
  }
}

function editAcademicUnit(academicUnit: AcademicUnitSummary & { deleted?: boolean }) {
  creationParentId.value = null;
  originalUnitTypeId.value = academicUnit.academicUnitTypeId;
  Object.assign(academicUnitForm, {
    deleted: academicUnit.deleted === true,
    id: academicUnit.id,
    academicUnitTypeId: academicUnit.academicUnitTypeId,
    parentId: academicUnit.parentId ?? "",
    code: academicUnit.code,
    name: academicUnit.name,
    legacyFacultyCode: academicUnit.legacyFacultyCode ?? "",
    legacyDepartmentCode: academicUnit.legacyDepartmentCode ?? "",
    expectedVersion: academicUnit.version,
  });
  academicUnitModalOpen.value = true;
}

async function saveAcademicUnit() {
  saving.value = true;
  const editing = Boolean(academicUnitForm.id);
  try {
    await api.request(
      editing
        ? `/api/academic/units/${academicUnitForm.id}${academicUnitForm.deleted ? "/deleted" : ""}`
        : "/api/academic/units",
      {
        method: editing ? "PUT" : "POST",
        body: editing
          ? {
              ...(academicUnitForm.academicUnitTypeId !== originalUnitTypeId.value && {
                academicUnitTypeId: academicUnitForm.academicUnitTypeId,
              }),
              ...(academicUnitForm.parentId &&
                !deletedParent.value && { parentId: academicUnitForm.parentId }),
              name: academicUnitForm.name,
              legacyFacultyCode: academicUnitForm.legacyFacultyCode || null,
              legacyDepartmentCode: academicUnitForm.legacyDepartmentCode || null,
              expectedVersion: academicUnitForm.expectedVersion,
            }
          : {
              academicUnitTypeId: academicUnitForm.academicUnitTypeId,
              parentId: academicUnitForm.parentId || null,
              code: academicUnitForm.code,
              name: academicUnitForm.name,
              legacyFacultyCode: academicUnitForm.legacyFacultyCode || null,
              legacyDepartmentCode: academicUnitForm.legacyDepartmentCode || null,
            },
      },
    );
    await academicSetup.loadOverview();
    if (academicUnitForm.deleted) refreshDeletedUnits();
    academicUnitModalOpen.value = false;
    toast.add({
      title: `Academic unit ${editing ? "updated" : "created"}`,
      color: "success",
      icon: "i-lucide-building-2",
    });
  } catch (error) {
    await showError(
      `Academic unit could not be ${editing ? "updated" : "created"}`,
      api.errorMessage(error),
    );
  } finally {
    saving.value = false;
  }
}

async function changeDeletedUnit(unit: AcademicUnitSummary, action: "restore" | "permanent") {
  const permanent = action === "permanent";
  const confirmed = await confirmAction({
    title: permanent ? `Permanently delete ${unit.name}?` : `Restore ${unit.name}?`,
    text: permanent
      ? "This cannot be undone. Related records, including deleted ones, will block removal."
      : "Only this unit will be restored. Deleted child units, programmes and Modules will stay deleted.",
    confirmButtonText: permanent ? "Permanently delete" : "Restore unit",
    destructive: permanent,
  });
  if (!confirmed) return;
  saving.value = true;
  try {
    await api.request(`/api/academic/units/${encodeURIComponent(unit.id)}/${action}`, {
      method: permanent ? "DELETE" : "POST",
      query: { expectedVersion: unit.version },
    });
    refreshDeletedUnits();
    await academicSetup.loadOverview();
    toast.add({
      title: permanent ? "Academic unit permanently deleted" : "Academic unit restored",
      color: "success",
    });
  } catch (error) {
    await showError(
      permanent ? "Permanent deletion blocked" : "Academic unit could not be restored",
      api.errorMessage(error),
    );
  } finally {
    saving.value = false;
  }
}

async function deleteAcademicUnit(unit: AcademicUnitSummary) {
  const endpoint = `/api/academic/units/${encodeURIComponent(unit.id)}`;
  try {
    const impact = await api.request<{
      childUnits: number;
      programmes: number;
      modules: number;
      revision: string;
    }>(endpoint + "/deletion-preview");
    const related = impact.childUnits + impact.programmes + impact.modules;
    const totals = [
      `${impact.childUnits} child ${impact.childUnits === 1 ? "unit" : "units"}`,
      `${impact.programmes} ${impact.programmes === 1 ? "programme" : "programmes"}`,
      `${impact.modules} ${impact.modules === 1 ? "Module" : "Modules"}`,
    ].join(", ");
    const confirmed = await confirmAction({
      title: `Delete ${unit.name}?`,
      text: related
        ? `This will also delete ${related} related ${related === 1 ? "record" : "records"} (${totals}). Deleted records remain available for audit.`
        : "No related records will be deleted. This unit will remain available for audit.",
      confirmButtonText: "Delete academic unit",
      destructive: true,
    });
    if (!confirmed) return;
    await api.request(endpoint, {
      method: "DELETE",
      query: { expectedRevision: impact.revision },
    });
    if (openedUnitId.value === unit.id) openUnit(null);
    await academicSetup.loadOverview();
    refreshDeletedUnits();
    toast.add({
      title: "Academic unit deleted",
      description: related ? `${totals} also deleted.` : undefined,
      color: "success",
    });
  } catch (error) {
    await showError("Academic unit could not be deleted", api.errorMessage(error));
  }
}

function buildHierarchyRows(units: AcademicUnitSummary[]) {
  const byParent = new Map<string | null, AcademicUnitSummary[]>();
  for (const unit of units) {
    const siblings = byParent.get(unit.parentId) ?? [];
    siblings.push(unit);
    byParent.set(unit.parentId, siblings);
  }
  for (const siblings of byParent.values()) {
    siblings.sort((left, right) => left.name.localeCompare(right.name));
  }
  const rows: Array<AcademicUnitSummary & { depth: number; parentName: string }> = [];
  const visited = new Set<string>();
  const append = (parentId: string | null, depth: number) => {
    for (const unit of byParent.get(parentId) ?? []) {
      if (visited.has(unit.id)) continue;
      visited.add(unit.id);
      rows.push({
        ...unit,
        depth,
        parentName: unit.parentId
          ? (units.find((candidate) => candidate.id === unit.parentId)?.name ?? "Unknown")
          : "Institution",
      });
      append(unit.id, depth + 1);
    }
  };
  append(null, 0);
  return rows;
}

const { bind: bindCompactAction } = useCompactRegisterAction();
bindCompactAction(
  "academic-units",
  () => academicUnits.value,
  { edit: editAcademicUnit, delete: deleteAcademicUnit },
  () => {
    activeDataset.value = "units";
    unitStatus.value = "current";
  },
);
bindCompactAction(
  "academic-unit-types",
  () => unitTypes.value,
  { edit: editUnitType },
  () => {
    activeDataset.value = "unit-types";
  },
);
</script>

<template>
  <UDashboardPanel>
    <template #header>
      <UDashboardNavbar title="Academic structure">
        <template #leading><UDashboardSidebarCollapse /></template>
        <template #right>
          <UButton
            label="Refresh"
            icon="i-lucide-refresh-cw"
            color="neutral"
            variant="outline"
            :loading="academicSetup.loading.value"
            @click="academicSetup.loadOverview"
          />
        </template>
      </UDashboardNavbar>
    </template>

    <template #body>
      <div class="space-y-3 p-3 sm:p-4">
        <UAlert
          v-if="academicSetup.loadError.value"
          color="error"
          variant="soft"
          icon="i-lucide-circle-alert"
          title="Academic structure unavailable"
          :description="academicSetup.loadError.value"
        />

        <div class="flex flex-wrap items-center justify-between gap-2">
          <UTabs
            v-model="activeDataset"
            :items="datasets"
            :content="false"
            color="primary"
            variant="pill"
          />
          <div class="flex flex-wrap items-center gap-2">
            <EmhareRecordStatusSelect
              v-if="activeDataset === 'units' && canReadDeletedUnits"
              v-model="unitStatus"
            />
            <span class="text-sm text-muted">
              {{ unitTypes.filter((type) => type.leafAllowed).length }} owner-eligible levels
            </span>
            <UPopover>
              <UButton
                label="Hierarchy rules"
                icon="i-lucide-info"
                color="neutral"
                variant="ghost"
              />
              <template #content>
                <p class="max-w-xs p-3 text-sm text-muted">
                  Unit types define hierarchy depth. Only active leaf-eligible units without
                  children can own programmes or Modules.
                </p>
              </template>
            </UPopover>
          </div>
        </div>

        <template v-if="activeDataset === 'units' && unitStatus !== 'deleted' && openedUnit">
          <nav aria-label="Academic structure hierarchy" class="flex flex-wrap items-center gap-1">
            <UButton
              label="All academic units"
              color="neutral"
              variant="link"
              @click="openUnit(null)"
            />
            <template v-for="unit in unitBreadcrumbs" :key="unit.id">
              <UIcon name="i-lucide-chevron-right" class="size-4 text-muted" aria-hidden="true" />
              <UButton
                :label="unit.name"
                :aria-current="unit.id === openedUnit.id && !openedProgramme ? 'page' : undefined"
                color="neutral"
                variant="link"
                @click="openUnit(unit.id)"
              />
            </template>
            <template v-if="openedProgramme">
              <UIcon name="i-lucide-chevron-right" class="size-4 text-muted" aria-hidden="true" />
              <span aria-current="page" class="px-1 text-sm font-medium text-highlighted">{{
                openedProgramme.name
              }}</span>
            </template>
            <UButton
              v-if="
                !openedProgramme &&
                openedUnit.parentId &&
                hasPermission('ACADEMIC_SETUP_UNIT_UPDATE')
              "
              label="Change parent"
              icon="i-lucide-network"
              color="neutral"
              variant="outline"
              class="ml-auto"
              @click="editAcademicUnit(openedUnit)"
            />
          </nav>

          <EmhareProgrammeCurriculumVersions
            v-if="openedProgramme"
            :key="openedProgramme.id"
            :programme="openedProgramme"
            :initial-version-id="initialVersionId"
            :show-drafts="showDraftVersions"
          />
          <EmhareRegisterPanel
            v-if="!openedProgramme && showProgrammes"
            title="Programmes"
            :record-count="ownedProgrammes.length"
          >
            <template v-if="canOwnCatalogue" #actions>
              <UButton
                v-if="hasPermissionPrefix('ACADEMIC_SETUP_PROGRAMME_')"
                label="Programme catalogue"
                icon="i-lucide-graduation-cap"
                color="neutral"
                variant="ghost"
                :to="{ path: '/operations/programmes', query: { unitId: openedUnit.id } }"
              />
              <UButton
                v-if="hasPermission('ACADEMIC_SETUP_PROGRAMME_CREATE')"
                label="Import programmes"
                icon="i-lucide-upload"
                color="neutral"
                variant="outline"
                :to="{
                  path: '/operations/catalogue-imports',
                  query: { dataset: 'programmes', unitId: openedUnit.id },
                }"
              />
              <UButton
                v-if="hasPermission('ACADEMIC_SETUP_PROGRAMME_CREATE')"
                label="New programme"
                icon="i-lucide-plus"
                :to="{
                  path: '/operations/programmes',
                  query: { unitId: openedUnit.id, action: 'create' },
                }"
              />
            </template>
            <div class="overflow-hidden rounded-md border border-muted">
              <EmharePaginatedTable
                :key="openedUnit.id"
                :data="ownedProgrammes"
                :columns="programmeColumns"
                :loading="academicSetup.loading.value"
              >
                <template #status-cell="{ row }"
                  ><EmhareStatusPill
                    :label="row.original.status"
                    :tone="row.original.status === 'ACTIVE' ? 'success' : 'neutral'"
                /></template>
                <template #actions-cell="{ row }">
                  <UButton
                    label="Open"
                    :aria-label="`Open ${row.original.name}`"
                    icon="i-lucide-arrow-right"
                    color="primary"
                    variant="ghost"
                    @click="openedProgrammeId = row.original.id"
                  />
                  <UButton
                    v-if="hasPermission('ACADEMIC_SETUP_PROGRAMME_UPDATE')"
                    label="Edit"
                    :aria-label="`Edit ${row.original.name}`"
                    icon="i-lucide-pencil"
                    color="neutral"
                    variant="ghost"
                    :to="{
                      path: '/operations/programmes',
                      query: { unitId: openedUnit.id, edit: row.original.id },
                    }"
                  />
                </template>
                <template #empty
                  ><div class="py-10 text-center text-sm text-muted">
                    This academic unit has no programmes.
                  </div></template
                >
              </EmharePaginatedTable>
            </div>
          </EmhareRegisterPanel>
          <EmhareRegisterPanel
            v-if="!openedProgramme && (canOwnCatalogue || ownedModules.length)"
            title="Modules"
            :record-count="ownedModules.length"
          >
            <template v-if="canOwnCatalogue" #actions>
              <UButton
                v-if="hasPermissionPrefix('ACADEMIC_SETUP_MODULE_')"
                label="Module catalogue"
                icon="i-lucide-book-open"
                color="neutral"
                variant="ghost"
                :to="{ path: '/operations/modules', query: { unitId: openedUnit.id } }"
              />
              <UButton
                v-if="hasPermission('ACADEMIC_SETUP_MODULE_CREATE')"
                label="Import Modules"
                icon="i-lucide-upload"
                color="neutral"
                variant="outline"
                :to="{
                  path: '/operations/catalogue-imports',
                  query: { dataset: 'modules', unitId: openedUnit.id },
                }"
              />
              <UButton
                v-if="hasPermission('ACADEMIC_SETUP_MODULE_CREATE')"
                label="New Module"
                icon="i-lucide-plus"
                :to="{
                  path: '/operations/modules',
                  query: { unitId: openedUnit.id, action: 'create' },
                }"
              />
            </template>
            <EmharePaginatedTable
              :key="openedUnit.id"
              :data="ownedModules"
              :columns="moduleColumns"
              :loading="academicSetup.loading.value"
            >
              <template #status-cell="{ row }">
                <EmhareStatusPill
                  :label="row.original.status"
                  :tone="row.original.status === 'ACTIVE' ? 'success' : 'neutral'"
                />
              </template>
              <template #actions-cell="{ row }">
                <UButton
                  v-if="hasPermission('ACADEMIC_SETUP_MODULE_UPDATE')"
                  label="Edit"
                  :aria-label="`Edit ${row.original.name}`"
                  icon="i-lucide-pencil"
                  variant="ghost"
                  :to="{
                    path: '/operations/modules',
                    query: { unitId: openedUnit.id, edit: row.original.id },
                  }"
                />
              </template>
              <template #empty>
                <div class="py-10 text-center text-sm text-muted">
                  This academic unit has no Modules.
                </div>
              </template>
            </EmharePaginatedTable>
          </EmhareRegisterPanel>
        </template>

        <EmhareRegisterPanel
          v-if="
            activeDataset === 'units' &&
            unitStatus !== 'deleted' &&
            !openedProgramme &&
            (!openedUnit || !showProgrammes || canCreateChild || displayedUnitRows.length)
          "
          :title="openedUnit ? 'Child academic units' : 'Academic unit tree'"
          :record-count="displayedUnitRows.length"
        >
          <template #actions>
            <UButton
              v-if="!openedUnit && hasPermission('ACADEMIC_SETUP_UNIT_CREATE')"
              label="Import by parent code"
              icon="i-lucide-network"
              color="neutral"
              variant="outline"
              :to="{
                path: '/operations/catalogue-imports',
                query: { dataset: 'units', hierarchy: '1' },
              }"
            />
            <UButton
              v-if="(!openedUnit && hasPermission('ACADEMIC_SETUP_UNIT_CREATE')) || canCreateChild"
              :label="openedUnit ? 'Import child units' : 'Import top-level academic units'"
              icon="i-lucide-upload"
              color="neutral"
              variant="outline"
              :to="{
                path: '/operations/catalogue-imports',
                query: openedUnit
                  ? { dataset: 'units', unitId: openedUnit.id }
                  : { dataset: 'units', root: '1' },
              }"
            />
            <UButton
              v-if="canCreateChild"
              :label="`New ${childUnitType?.name ?? 'child unit'}`"
              icon="i-lucide-plus"
              @click="openAcademicUnitCreation"
            />
            <EmhareGuidedActionButton
              v-if="!openedUnit && hasPermission('ACADEMIC_SETUP_UNIT_CREATE')"
              label="Create academic unit"
              icon="i-lucide-plus"
              color="primary"
              guidance-title="Academic unit setup required"
              :guidance-instructions="academicUnitGuidance"
              guidance-action-label="Open Hierarchy levels"
              @guidance-action="activeDataset = 'unit-types'"
              @click="openAcademicUnitCreation"
            />
          </template>
          <div class="overflow-hidden rounded-md border border-muted">
            <EmharePaginatedTable
              :key="openedUnit?.id ?? 'tree'"
              record-kind="academic-units"
              record-column="name"
              :data="displayedUnitRows"
              :columns="unitColumns"
              :ui="{ th: 'px-3 py-2', td: 'px-3 py-2' }"
              :loading="academicSetup.loading.value"
            >
              <template #name-cell="{ row }">
                <p
                  v-if="!openedUnit && row.index === 0 && row.original.depth > 0"
                  class="mb-1 text-xs text-muted"
                >
                  Under {{ row.original.parentName }}
                </p>
                <div
                  class="flex items-center gap-2"
                  :style="{
                    paddingLeft: `${openedUnit ? 0 : Math.min(row.original.depth, 4) * 12}px`,
                  }"
                >
                  <UIcon
                    :name="
                      row.original.depth ? 'i-lucide-corner-down-right' : 'i-lucide-building-2'
                    "
                    class="size-4 text-primary"
                  />
                  <span class="font-medium text-highlighted">{{ row.original.name }}</span>
                </div>
              </template>
              <template #status-cell="{ row }"
                ><EmhareStatusPill
                  :label="row.original.status"
                  :tone="row.original.status === 'ACTIVE' ? 'success' : 'neutral'"
              /></template>
              <template #actions-cell="{ row }">
                <div class="flex justify-end gap-1">
                  <UButton
                    label="Open"
                    :aria-label="`Open ${row.original.name}`"
                    icon="i-lucide-arrow-right"
                    color="primary"
                    variant="ghost"
                    @click="openUnit(row.original.id)"
                  />
                  <UButton
                    v-if="hasPermission('ACADEMIC_SETUP_UNIT_UPDATE')"
                    label="Edit"
                    icon="i-lucide-pencil"
                    color="neutral"
                    variant="ghost"
                    @click="editAcademicUnit(row.original)"
                  />
                  <UButton
                    v-if="hasPermission('ACADEMIC_SETUP_UNIT_DELETE')"
                    label="Delete"
                    :aria-label="`Delete ${row.original.name}`"
                    icon="i-lucide-trash-2"
                    color="error"
                    variant="ghost"
                    @click="deleteAcademicUnit(row.original)"
                  />
                </div>
              </template>
              <template #empty
                ><div class="py-10 text-center text-sm text-muted">
                  {{
                    openedUnit
                      ? "This academic unit has no child units."
                      : "Create the first hierarchy level and academic unit."
                  }}
                </div></template
              >
            </EmharePaginatedTable>
          </div>
        </EmhareRegisterPanel>

        <EmhareDeletedRegisterPanel
          v-if="activeDataset === 'units' && unitStatus !== 'current'"
          title="Deleted academic units"
          kind="academic-units"
          :rows="deletedUnits"
          :columns="deletedUnitColumns"
          :loading="deletedUnitsLoading"
          :error="deletedUnitsError"
        >
          <template #actions="{ record }">
            <div class="flex flex-wrap gap-1">
              <template v-if="hasPermission('ACADEMIC_SETUP_UNIT_UPDATE')">
                <UButton
                  label="Restore"
                  icon="i-lucide-undo-2"
                  size="sm"
                  variant="soft"
                  :disabled="saving"
                  @click="changeDeletedUnit(record, 'restore')"
                />
                <UButton
                  label="Edit"
                  icon="i-lucide-pencil"
                  size="sm"
                  color="neutral"
                  variant="ghost"
                  :disabled="saving"
                  @click="editAcademicUnit(record)"
                />
              </template>
              <UButton
                v-if="!record.parentId && hasPermission('ACADEMIC_SETUP_UNIT_DELETE')"
                label="Permanently delete"
                icon="i-lucide-trash-2"
                color="error"
                size="sm"
                variant="ghost"
                :disabled="saving"
                @click="changeDeletedUnit(record, 'permanent')"
              />
            </div>
          </template>
        </EmhareDeletedRegisterPanel>

        <EmhareRegisterPanel
          v-if="activeDataset === 'unit-types'"
          title="Hierarchy levels"
          description="Configured levels are sequential and institution-owned."
          :record-count="unitTypes.length"
        >
          <template #actions>
            <UButton
              v-if="hasPermission('ACADEMIC_SETUP_UNIT_TYPE_CREATE')"
              label="Import hierarchy levels"
              icon="i-lucide-upload"
              color="neutral"
              variant="outline"
              :to="{ path: '/operations/catalogue-imports', query: { dataset: 'unit-types' } }"
            />
            <UButton
              v-if="hasPermission('ACADEMIC_SETUP_UNIT_TYPE_CREATE')"
              label="Create unit type"
              icon="i-lucide-plus"
              color="primary"
              @click="createUnitType"
            />
          </template>
          <div class="overflow-hidden rounded-md border border-muted">
            <EmharePaginatedTable
              record-kind="academic-unit-types"
              record-column="name"
              :data="unitTypes"
              :columns="unitTypeColumns"
              :loading="academicSetup.loading.value"
            >
              <template #leafAllowed-cell="{ row }">
                <EmhareStatusPill
                  :label="row.original.leafAllowed ? 'Eligible owner' : 'Container only'"
                  :tone="row.original.leafAllowed ? 'success' : 'neutral'"
                />
              </template>
              <template #status-cell="{ row }"
                ><EmhareStatusPill
                  :label="row.original.status"
                  :tone="row.original.status === 'ACTIVE' ? 'success' : 'neutral'"
              /></template>
              <template #actions-cell="{ row }">
                <div class="flex justify-end">
                  <UButton
                    v-if="hasPermission('ACADEMIC_SETUP_UNIT_TYPE_UPDATE')"
                    label="Edit"
                    icon="i-lucide-pencil"
                    color="neutral"
                    variant="ghost"
                    @click="editUnitType(row.original)"
                  />
                </div>
              </template>
              <template #empty
                ><div class="py-10 text-center text-sm text-muted">
                  Create the first hierarchy level.
                </div></template
              >
            </EmharePaginatedTable>
          </div>
        </EmhareRegisterPanel>
      </div>
    </template>
  </UDashboardPanel>

  <EmhareRecordDrawer
    v-model:open="unitTypeModalOpen"
    :title="unitTypeForm.id ? 'Edit academic unit type' : 'Create academic unit type'"
    :description="
      unitTypeForm.id
        ? 'Update this controlled hierarchy level without changing its position.'
        : 'Add the next controlled level in the institution hierarchy.'
    "
  >
    <template #body>
      <form id="unit-type-form" class="grid gap-4 sm:grid-cols-2" @submit.prevent="saveUnitType">
        <UFormField label="Code" required
          ><UInput v-model="unitTypeForm.code" class="w-full" placeholder="FACULTY"
        /></UFormField>
        <UFormField
          label="Level order"
          required
          description="Hierarchy positions are fixed after creation."
          ><UInput
            v-model.number="unitTypeForm.levelOrder"
            type="number"
            min="1"
            class="w-full"
            :disabled="Boolean(unitTypeForm.id)"
        /></UFormField>
        <UFormField label="Name" required class="sm:col-span-2"
          ><UInput v-model="unitTypeForm.name" class="w-full" placeholder="College"
        /></UFormField>
        <UCheckbox
          v-model="unitTypeForm.leafAllowed"
          label="Units at this level may own programmes and Modules"
          class="sm:col-span-2"
        />
      </form>
    </template>
    <template #footer>
      <UButton
        label="Cancel"
        color="neutral"
        variant="outline"
        @click="unitTypeModalOpen = false"
      />
      <UButton
        type="submit"
        form="unit-type-form"
        :label="unitTypeForm.id ? 'Save changes' : 'Create unit type'"
        icon="i-lucide-check"
        :loading="saving"
      />
    </template>
  </EmhareRecordDrawer>

  <EmhareRecordDrawer
    v-model:open="academicUnitModalOpen"
    presentation="page"
    :title="academicUnitForm.id ? 'Edit academic unit' : 'Create academic unit'"
    :description="
      academicUnitForm.id
        ? academicUnitForm.deleted
          ? 'Saving changes keeps this unit deleted. Choose an active parent before restoring it.'
          : 'Choose a unit type and its parent. Top-level units have no parent.'
        : 'Place the unit at a valid point in the governed hierarchy.'
    "
  >
    <template #body>
      <form
        id="academic-unit-form"
        class="grid gap-4 sm:grid-cols-2"
        @submit.prevent="saveAcademicUnit"
      >
        <UFormField label="Unit type" required
          ><USelectMenu
            role="combobox"
            aria-label="Unit type"
            :model-value="academicUnitForm.academicUnitTypeId"
            @update:model-value="changeUnitType"
            :items="unitTypeItems"
            value-key="value"
            class="w-full"
            :disabled="Boolean(creationParentId)"
        /></UFormField>
        <UFormField v-if="(selectedUnitType?.levelOrder ?? 1) > 1" label="Parent unit" required
          ><USelectMenu
            role="combobox"
            aria-label="Parent unit"
            v-model="academicUnitForm.parentId"
            :items="parentItems"
            value-key="value"
            class="w-full"
            placeholder="Select parent"
            :disabled="Boolean(creationParentId)"
        /></UFormField>
        <UFormField label="Code" required
          ><UInput
            v-model="academicUnitForm.code"
            class="w-full"
            placeholder="SCI"
            :disabled="Boolean(academicUnitForm.id)"
        /></UFormField>
        <UFormField label="Name" required
          ><UInput v-model="academicUnitForm.name" class="w-full" placeholder="College of Science"
        /></UFormField>
        <UFormField label="Legacy faculty code"
          ><UInput v-model="academicUnitForm.legacyFacultyCode" class="w-full"
        /></UFormField>
        <UFormField label="Legacy department code"
          ><UInput v-model="academicUnitForm.legacyDepartmentCode" class="w-full"
        /></UFormField>
      </form>
    </template>
    <template #footer>
      <UButton
        label="Cancel"
        color="neutral"
        variant="outline"
        @click="academicUnitModalOpen = false"
      />
      <UButton
        type="submit"
        form="academic-unit-form"
        :label="academicUnitForm.id ? 'Save changes' : 'Create academic unit'"
        icon="i-lucide-check"
        :loading="saving"
      />
    </template>
  </EmhareRecordDrawer>
</template>
