<script setup lang="ts">
// Author: Tinashe K
import EmhareRemoteSelect from "../../forms/EmhareRemoteSelect.vue";
const props = defineProps<{
  dataset: "modules" | "programmes";
  owners: { label: string; value: string }[];
  unitId?: string;
}>();

const { hasPermission } = useEmhareAuth();
const open = ref(false);
const ownerId = ref("");
const isModuleImport = computed(() => props.dataset === "modules");
const label = computed(() => (isModuleImport.value ? "Import Modules" : "Import programmes"));
const canImport = computed(() =>
  hasPermission(
    isModuleImport.value ? "ACADEMIC_SETUP_MODULE_CREATE" : "ACADEMIC_SETUP_PROGRAMME_CREATE",
  ),
);
function importTarget(unitId: string) {
  return {
    path: "/operations/catalogue-imports",
    query: { dataset: props.dataset, unitId, from: props.dataset },
  };
}
</script>

<template>
  <template v-if="canImport">
    <UButton
      v-if="unitId && owners.some(({ value }) => value === unitId)"
      :label="label"
      icon="i-lucide-upload"
      color="neutral"
      variant="outline"
      :to="importTarget(unitId)"
    />
    <template v-else-if="!unitId">
      <UButton
        :label="label"
        icon="i-lucide-upload"
        color="neutral"
        variant="outline"
        @click="
          ownerId = '';
          open = true;
        "
      />
      <UModal
        v-model:open="open"
        :title="label"
        description="Use the department code in each row or select one department for the whole file."
      >
        <template #body>
          <div v-if="owners.length" class="mb-4 space-y-2 border-b border-default pb-4">
            <UButton
              label="Import by owner code"
              icon="i-lucide-upload"
              :to="{
                path: '/operations/catalogue-imports',
                query: { dataset, byOwnerCode: '1', from: dataset },
              }"
              @click="open = false"
            />
            <p class="text-sm text-muted">
              For multiple departments, fill in <code>ownerCode</code> on each row.
            </p>
          </div>
          <UFormField v-if="owners.length" label="Owning academic unit">
            <EmhareRemoteSelect
              v-model="ownerId"
              resource="academicUnits"
              :params="{ eligibleOwner: true }"
              aria-label="Owning academic unit"
              placeholder="Select an academic unit"
              class="w-full"
            />
          </UFormField>
          <UAlert
            v-else
            title="No eligible academic units"
            description="Set up an active academic unit that can own catalogue records in Academic Structure."
            color="warning"
            variant="soft"
          />
        </template>
        <template #footer>
          <UButton label="Cancel" color="neutral" variant="outline" @click="open = false" />
          <UButton
            v-if="owners.length"
            label="Continue to import"
            :disabled="!ownerId"
            :to="ownerId ? importTarget(ownerId) : undefined"
            @click="open = false"
          />
          <UButton v-else label="Open Academic Structure" to="/operations/academic-structure" />
        </template>
      </UModal>
    </template>
  </template>
</template>
