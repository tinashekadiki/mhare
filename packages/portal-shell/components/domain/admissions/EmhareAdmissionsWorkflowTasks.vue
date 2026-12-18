<script setup lang="ts">
import type { AdmissionsWorkItemPage } from "../../../types/admissions";
import type { EmhareDataTableColumn, EmhareDataTableState } from "../../../types/emhare-ui";

import { columnParameters } from "../../../utils/table-records";

const api = useEmhareApi();
const tableState = ref<EmhareDataTableState>({ page: 1, pageSize: 25, search: "" });
const rows = ref<Record<string, unknown>[]>([]);
const total = ref(0);
const loading = ref(false);
const error = ref("");
let requestSequence = 0;
const columns: EmhareDataTableColumn[] = [
  { sortable: true, key: "applicationNumber", label: "Application" },
  { sortable: true, key: "applicantName", label: "Applicant" },
  { sortable: true, key: "programmeName", label: "Programme" },
  { sortable: true, key: "stage", label: "Current step" },
];

async function loadTasks() {
  const requestId = ++requestSequence;
  loading.value = true;
  error.value = "";
  rows.value = [];
  total.value = 0;
  const query = new URLSearchParams({
    page: String(tableState.value.page - 1),
    size: String(tableState.value.pageSize),
    search: tableState.value.search ?? "",
    ...columnParameters(tableState.value),
  });
  try {
    const result = await api.request<AdmissionsWorkItemPage>(
      `/api/admissions/workflow-tasks?${query}`,
    );
    if (requestId !== requestSequence) return;
    rows.value = result.content.map((task) => ({ ...task }));
    total.value = result.totalElements;
  } catch (cause) {
    if (requestId !== requestSequence) return;
    error.value = cause instanceof Error ? cause.message : "Admissions tasks could not be loaded.";
  } finally {
    if (requestId === requestSequence) loading.value = false;
  }
}

function updateTableState(next: EmhareDataTableState) {
  const filtersChanged =
    JSON.stringify(columnParameters(next)) !== JSON.stringify(columnParameters(tableState.value)) ||
    next.search !== tableState.value.search ||
    next.pageSize !== tableState.value.pageSize;
  tableState.value = { ...next, page: filtersChanged ? 1 : next.page };
}

watch(tableState, loadTasks);
onMounted(loadTasks);
onBeforeUnmount(() => {
  requestSequence++;
});
</script>

<template>
  <EmhareRegisterPanel
    title="My Admissions tasks"
    description="Submitted applications and academic reviews awaiting your role. Open an application to work on it; completed recommendations leave this queue."
    :record-count="total"
    data-testid="admissions-workflow-tasks"
  >
    <template #actions>
      <UButton
        label="Refresh admissions tasks"
        icon="i-lucide-refresh-cw"
        variant="outline"
        :loading="loading"
        @click="loadTasks"
      />
    </template>
    <EmhareDataTable
      :columns="columns"
      :rows="rows"
      :total="total"
      :state="tableState"
      :loading="loading"
      :error="error"
      :export-options="[]"
      row-key="applicationId"
      @update:state="updateTableState"
    >
      <template #applicationNumber-cell="{ row, value }">
        <NuxtLink
          :to="`/operations/admissions/${row.applicationId}`"
          class="font-medium text-primary underline-offset-4 hover:underline"
        >
          {{ value }}
        </NuxtLink>
      </template>
      <template #programmeName-cell="{ row, value }">
        <span class="text-xs text-muted">{{ row.programmeCode }}</span>
        <p>{{ value }}</p>
      </template>
      <template #stage-cell="{ value }">
        <span class="capitalize">{{ String(value).toLowerCase().replaceAll("_", " ") }}</span>
      </template>
    </EmhareDataTable>
  </EmhareRegisterPanel>
</template>
