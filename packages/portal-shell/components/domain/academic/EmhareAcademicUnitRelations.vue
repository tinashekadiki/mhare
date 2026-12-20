<script setup lang="ts">
// Author: Tinashe K
import { useServerRegister, useServerRegisters } from "../../../composables/useServerRegister";
import { computed, onMounted, ref } from "vue";
import { useProgrammeStudyPeriod } from "../../../composables/useProgrammeStudyPeriod";
const props = defineProps<{
  unitId: string;
  canReadProgrammes: boolean;
  canReadModules: boolean;
}>();
const search = ref("");
const children = useServerRegister("academicUnits", () => ({ parentId: props.unitId }), search);
const programmes = useServerRegister(
  "programmes",
  () => (props.canReadProgrammes ? { ownerId: props.unitId } : null),
  search,
);
const modules = useServerRegister(
  "modules",
  () => (props.canReadModules ? { ownerId: props.unitId } : null),
  search,
);
const relations = useServerRegisters(children, programmes, modules);
onMounted(relations.refresh);
const { durationLabel } = useProgrammeStudyPeriod();
const tabs = computed(() => {
  return [
    {
      label: "Child units",
      value: "academic-units",
      icon: "i-lucide-network",
      register: children,
      columns: [{ accessorKey: "academicUnitTypeCode", header: "Type" }],
    },
    {
      label: "Programmes",
      value: "programmes",
      icon: "i-lucide-graduation-cap",
      register: programmes,
      columns: [
        { accessorKey: "programmeLevelName", header: "Level" },
        { accessorKey: "minimumDurationPeriods", header: "Duration" },
      ],
    },
    {
      label: "Modules",
      value: "modules",
      icon: "i-lucide-book-open",
      register: modules,
      columns: [
        { accessorKey: "academicLevel", header: "Level" },
        { accessorKey: "creditValue", header: "Credits" },
      ],
    },
  ]
    .filter((tab) => tab.register.total > 0 || tab.register.filtered)
    .map((tab) => ({
      ...tab,
      badge: tab.register.total,
      columns: [
        { accessorKey: "code", header: "Code" },
        { accessorKey: "name", header: "Name" },
        ...tab.columns,
        { accessorKey: "status", header: "Status" },
      ],
    }));
});
</script>
<template>
  <UAlert
    v-if="relations.loadError.value"
    :title="relations.loadError.value"
    color="error"
    :actions="[{ label: 'Retry', onClick: relations.refresh }]"
  />
  <section
    v-if="tabs.length"
    class="emhare-panel min-w-0 p-3"
    aria-label="Related academic records"
  >
    <UInput
      v-model="search"
      type="search"
      aria-label="Search related records"
      placeholder="Search related records"
      icon="i-lucide-search"
    />
    <UTabs
      :key="unitId + tabs.map((tab) => tab.value).join()"
      :items="tabs"
      :default-value="tabs[0]?.value"
      variant="link"
      aria-label="Academic unit records"
      :ui="{ list: 'flex-wrap' }"
    >
      <template #content="{ item }">
        <EmharePaginatedTable
          :key="item.value"
          v-bind="item.register.table"
          :loading="item.register.loading"
          :data="item.register.items"
          :columns="item.columns"
          :ui="{ th: 'px-3 py-2', td: 'px-3 py-2' }"
        >
          <template #minimumDurationPeriods-cell="{ row }">{{
            durationLabel(row.original.minimumDurationPeriods, row.original.maximumDurationPeriods)
          }}</template>
          <template #name-cell="{ row }">
            <NuxtLink
              :to="
                (item.value === 'academic-units'
                  ? '/operations/register-records/'
                  : '/operations/records/') +
                item.value +
                '/' +
                encodeURIComponent(row.original.id)
              "
              class="font-medium text-primary underline decoration-primary/40 underline-offset-4"
              >{{ row.original.name }}</NuxtLink
            >
          </template>
          <template #status-cell="{ row }"
            ><EmhareStatusPill :label="row.original.status"
          /></template>
        </EmharePaginatedTable>
      </template>
    </UTabs>
  </section>
</template>
