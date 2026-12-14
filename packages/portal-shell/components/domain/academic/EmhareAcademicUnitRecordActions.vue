<script setup lang="ts">
// Author: Tinashe K
import { catalogueOwnerOptions } from "../../../utils/academic-catalogue-owners";

const props = defineProps<{ unitId: string }>();
const { hasPermission } = useEmhareAuth();
const { overview, ensureOverview, loadOverview, loadError, loading } = useAcademicSetup();
const unit = computed(() => overview.value?.academicUnits.find(({ id }) => id === props.unitId));
const unitType = computed(() =>
  overview.value?.academicUnitTypes.find(({ id }) => id === unit.value?.academicUnitTypeId),
);
const childType = computed(() =>
  overview.value?.academicUnitTypes.find(
    (type) => type.status === "ACTIVE" && type.levelOrder - 1 === unitType.value?.levelOrder,
  ),
);
const hasChildren = computed(() =>
  overview.value?.academicUnits.some(({ parentId }) => parentId === props.unitId),
);
const usesDepartmentLabel = computed(() => childType.value?.name.toLowerCase() === "department");
const canCreateChild = computed(
  () =>
    hasPermission("ACADEMIC_SETUP_UNIT_CREATE") &&
    unit.value?.status === "ACTIVE" &&
    childType.value &&
    !overview.value?.programmes.some(
      ({ owningAcademicUnitId }) => owningAcademicUnitId === props.unitId,
    ) &&
    !overview.value?.modules.some(
      ({ owningAcademicUnitId }) => owningAcademicUnitId === props.unitId,
    ),
);
const canOwnCatalogue = computed(() =>
  catalogueOwnerOptions(overview.value).some(({ value }) => value === props.unitId),
);
const canCreateModule = computed(
  () => canOwnCatalogue.value && hasPermission("ACADEMIC_SETUP_MODULE_CREATE"),
);
const canCreateProgramme = computed(
  () => canOwnCatalogue.value && hasPermission("ACADEMIC_SETUP_PROGRAMME_CREATE"),
);
const structureTarget = computed(() => ({
  path: "/operations/academic-structure",
  query: { unitId: props.unitId },
}));
function importTarget(dataset: "units" | "modules" | "programmes") {
  return {
    path: "/operations/catalogue-imports",
    query: { dataset, unitId: props.unitId, from: "unit-record" },
  };
}

onMounted(() => ensureOverview().catch(() => {}));
</script>

<template>
  <UButton
    v-if="childType || hasChildren"
    :label="usesDepartmentLabel ? 'View departments' : 'View child units'"
    icon="i-lucide-network"
    color="neutral"
    variant="outline"
    :to="structureTarget"
  />
  <template v-if="canCreateChild">
    <UButton
      :label="usesDepartmentLabel ? 'Import departments' : 'Import child units'"
      icon="i-lucide-upload"
      color="neutral"
      variant="outline"
      :to="importTarget('units')"
    />
    <UButton
      :label="`New ${childType?.name ?? 'child unit'}`"
      icon="i-lucide-plus"
      color="neutral"
      variant="outline"
      :to="{ ...structureTarget, query: { ...structureTarget.query, action: 'create-child' } }"
    />
  </template>
  <template v-if="canCreateModule">
    <UButton
      label="Import Modules"
      icon="i-lucide-upload"
      color="neutral"
      variant="outline"
      :to="importTarget('modules')"
    />
    <UButton
      label="New Module"
      icon="i-lucide-plus"
      color="neutral"
      variant="outline"
      :to="{ path: '/operations/modules', query: { unitId, action: 'create' } }"
    />
  </template>
  <template v-if="canCreateProgramme">
    <UButton
      label="Import programmes"
      icon="i-lucide-upload"
      color="neutral"
      variant="outline"
      :to="importTarget('programmes')"
    />
    <UButton
      label="New programme"
      icon="i-lucide-plus"
      color="neutral"
      variant="outline"
      :to="{ path: '/operations/programmes', query: { unitId, action: 'create' } }"
    />
  </template>
  <UButton
    v-if="loadError && !overview"
    label="Retry loading academic unit actions"
    icon="i-lucide-refresh-cw"
    color="neutral"
    variant="outline"
    :loading="loading"
    @click="loadOverview().catch(() => {})"
  />
</template>
