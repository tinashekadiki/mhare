<script setup lang="ts">
// Author: Tinashe K
import { computed } from "vue";
import { useProgrammeStudyPeriod } from "../../../composables/useProgrammeStudyPeriod";
const props = defineProps<{
  unitId: string;
  canReadProgrammes: boolean;
  canReadModules: boolean;
}>();
// The record actions load the same shared overview.
const { overview } = useAcademicSetup();
const { durationLabel } = useProgrammeStudyPeriod();
const tabs = computed(() => {
  const catalogue = overview.value;
  if (!catalogue) return [];
  const owns = (record: { owningAcademicUnitId: string }) =>
    record.owningAcademicUnitId === props.unitId;
  return [
    {
      label: "Child units",
      value: "academic-units",
      icon: "i-lucide-network",
      rows: catalogue.academicUnits.filter((row) => row.parentId === props.unitId),
      columns: [{ accessorKey: "academicUnitTypeCode", header: "Type" }],
    },
    {
      label: "Programmes",
      value: "programmes",
      icon: "i-lucide-graduation-cap",
      rows: props.canReadProgrammes
        ? catalogue.programmes.filter(owns).map((row) => ({
            ...row,
            duration: durationLabel(row.minimumDurationPeriods, row.maximumDurationPeriods),
          }))
        : [],
      columns: [
        { accessorKey: "programmeLevelName", header: "Level" },
        { accessorKey: "duration", header: "Duration" },
      ],
    },
    {
      label: "Modules",
      value: "modules",
      icon: "i-lucide-book-open",
      rows: props.canReadModules ? catalogue.modules.filter(owns) : [],
      columns: [
        { accessorKey: "academicLevel", header: "Level" },
        { accessorKey: "creditValue", header: "Credits" },
      ],
    },
  ]
    .filter((tab) => tab.rows.length > 0)
    .map((tab) => ({
      ...tab,
      badge: tab.rows.length,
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
  <section
    v-if="tabs.length"
    class="emhare-panel min-w-0 p-3"
    aria-label="Related academic records"
  >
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
          :data="item.rows"
          :columns="item.columns"
          :ui="{ th: 'px-3 py-2', td: 'px-3 py-2' }"
        >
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
