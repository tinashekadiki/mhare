<script setup lang="ts">
// Author: Tinashe K
import { useServerRegister } from "../../../composables/useServerRegister";

const props = defineProps<{ unitId: string }>();
const { hasPermission } = useEmhareAuth();
const record = useServerRegister("academicUnits", () => ({ id: props.unitId, size: 1 }));
const unit = computed(() => record.items.find((row) => row.id === props.unitId));
const usesDepartmentLabel = computed(
  () => unit.value?.childTypeName?.toLowerCase() === "department",
);
const canCreateChild = computed(
  () =>
    hasPermission("ACADEMIC_SETUP_UNIT_CREATE") &&
    unit.value?.eligibleParent &&
    unit.value.childTypeId,
);
const canOwnCatalogue = computed(() => unit.value?.eligibleOwner);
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

onMounted(record.refresh);
</script>

<template>
  <UButton
    v-if="unit?.childTypeId || unit?.hasChildren"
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
      :label="`New ${unit?.childTypeName ?? 'child unit'}`"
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
    v-if="record.error"
    label="Retry loading academic unit actions"
    icon="i-lucide-refresh-cw"
    color="neutral"
    variant="outline"
    :loading="record.loading"
    @click="record.refresh"
  />
</template>
