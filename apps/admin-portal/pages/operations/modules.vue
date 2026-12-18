<script setup lang="ts">
import { useDeletedRegisterRecords } from "@emhare/portal-shell/composables/useDeletedRegisterRecords";
// Author: Tinashe K
import type { TableColumn } from "@nuxt/ui";
import type { AcademicModuleSummary } from "@emhare/portal-shell/types/academic";
import EmhareRegisterToolbar from "@emhare/portal-shell/components/tables/EmhareRegisterToolbar.vue";

import { catalogueOwnerOptions } from "@emhare/portal-shell/utils/academic-catalogue-owners";

definePageMeta({ layout: "dashboard" });

const api = useEmhareApi();
const toast = useToast();
const { confirmAction, showError } = useEmhareConfirm();
const academicSetup = useAcademicSetup();
const { hasPermission } = useEmhareAuth();
const search = ref("");
const requestedUnitId = ref("");
const selectedOwner = computed(() =>
  academicSetup.overview.value?.academicUnits.find(({ id }) => id === requestedUnitId.value),
);
const statusFilter = ref("ALL");
const {
  status: archiveStatus,
  rows: deletedModules,
  loading: archiveLoading,
  error: archiveError,
} = useDeletedRegisterRecords<AcademicModuleSummary>(
  "/api/academic/modules/deleted",
  api.request,
  api.errorMessage,
);
const archivedModuleColumns = [
  { accessorKey: "code", header: "Module code" },
  { accessorKey: "name", header: "Module" },
  { accessorKey: "owningAcademicUnitName", header: "Owner" },
  { accessorKey: "status", header: "Status" },
];
watch(statusFilter, (value) => {
  archiveStatus.value =
    value === "DELETED" ? "deleted" : value === "ALL_WITH_DELETED" ? "all" : "current";
});
const moduleModalOpen = ref(false);
const saving = ref(false);
const activeModuleId = ref<string | null>(null);
const moduleForm = reactive({
  id: null as string | null,
  status: "DRAFT" as AcademicModuleSummary["status"],
  owningAcademicUnitId: "",
  code: "",
  name: "",
  description: "",
  creditValue: 12,
  academicLevel: 1,
  legacyCourseCode: "",
  expectedVersion: 0,
});

const columns: TableColumn<AcademicModuleSummary>[] = [
  { accessorKey: "code", header: "Module code" },
  { accessorKey: "name", header: "Module" },
  { accessorKey: "owningAcademicUnitName", header: "Owner" },
  { accessorKey: "creditValue", header: "Credits" },
  { accessorKey: "academicLevel", header: "Level" },
  { accessorKey: "status", header: "Status" },
  { id: "actions", header: "Actions" },
];

const modules = computed(() =>
  (academicSetup.overview.value?.modules ?? []).filter(
    (module) => !requestedUnitId.value || module.owningAcademicUnitId === requestedUnitId.value,
  ),
);
const activeModuleCount = computed(
  () => modules.value.filter((module) => module.status === "ACTIVE").length,
);
const draftModuleCount = computed(
  () => modules.value.filter((module) => module.status === "DRAFT").length,
);
const leafUnits = computed(() => catalogueOwnerOptions(academicSetup.overview.value));
const moduleOwnerGuidance = computed(() =>
  leafUnits.value.length
    ? []
    : [
        "Create an active academic unit at a hierarchy level that can own academic records, and keep that unit without child units.",
      ],
);
const filteredModules = computed(() =>
  modules.value.filter((module) => {
    const query = search.value.trim().toLowerCase();
    return (
      (!query ||
        `${module.code} ${module.name} ${module.owningAcademicUnitName}`
          .toLowerCase()
          .includes(query)) &&
      (statusFilter.value === "ALL" ||
        statusFilter.value === "ALL_WITH_DELETED" ||
        module.status === statusFilter.value)
    );
  }),
);
const statusItems = computed(() => [
  { label: "All statuses", value: "ALL" },
  { label: "Draft", value: "DRAFT" },
  { label: "Active", value: "ACTIVE" },
  { label: "Inactive", value: "INACTIVE" },
  { label: "Retired", value: "RETIRED" },
  ...(hasPermission("ACADEMIC_SETUP_MODULE_READ")
    ? [
        { label: "Deleted", value: "DELETED" },
        { label: "All including deleted", value: "ALL_WITH_DELETED" },
      ]
    : []),
]);

onMounted(async () => {
  try {
    const query = new URLSearchParams(window.location.search);
    if (query.get("status") === "deleted" && hasPermission("ACADEMIC_SETUP_MODULE_READ")) {
      statusFilter.value = "DELETED";
    }
    requestedUnitId.value = query.get("unitId") ?? "";
    if (query.get("refresh") === "1") await academicSetup.loadOverview();
    else await academicSetup.ensureOverview();
    const editId = query.get("edit");
    const existing = modules.value.find((module) => module.id === editId);
    if (existing) editModule(existing);
    else if (query.get("action") === "create") openModuleCreation();
  } catch {
    /* Render shared error. */
  }
});

function openModuleCreation() {
  if (
    requestedUnitId.value &&
    !leafUnits.value.some(({ value }) => value === requestedUnitId.value)
  ) {
    void showError("Module owner unavailable", "Select an active academic unit without children.");
    return;
  }
  Object.assign(moduleForm, {
    id: null,
    status: "DRAFT",
    owningAcademicUnitId: requestedUnitId.value || (leafUnits.value[0]?.value ?? ""),
    code: "",
    name: "",
    description: "",
    creditValue: 12,
    academicLevel: 1,
    legacyCourseCode: "",
    expectedVersion: 0,
  });
  moduleModalOpen.value = true;
}

function editModule(module: AcademicModuleSummary) {
  Object.assign(moduleForm, {
    id: module.id,
    status: module.status,
    owningAcademicUnitId: module.owningAcademicUnitId,
    code: module.code,
    name: module.name,
    description: module.description,
    creditValue: Number(module.creditValue),
    academicLevel: module.academicLevel,
    legacyCourseCode: module.legacyCourseCode ?? "",
    expectedVersion: module.version,
  });
  moduleModalOpen.value = true;
}

async function saveModule() {
  saving.value = true;
  const editing = Boolean(moduleForm.id);
  try {
    const createdModuleCode = moduleForm.code.trim();
    await api.request(
      editing ? `/api/academic/modules/${moduleForm.id}` : "/api/academic/modules",
      {
        method: editing ? "PUT" : "POST",
        body: {
          owningAcademicUnitId: moduleForm.owningAcademicUnitId,
          code: moduleForm.code,
          name: moduleForm.name,
          description: moduleForm.description,
          creditValue: moduleForm.creditValue,
          academicLevel: moduleForm.academicLevel,
          legacyCourseCode: moduleForm.legacyCourseCode || null,
          ...(editing ? { expectedVersion: moduleForm.expectedVersion } : {}),
        },
      },
    );
    await academicSetup.loadOverview();
    search.value = createdModuleCode;
    statusFilter.value = "ALL";
    moduleModalOpen.value = false;
    toast.add(
      editing
        ? { title: "Module updated", color: "success", icon: "i-lucide-book-open" }
        : {
            title: "Module created in draft",
            description: "Review the definition before activation.",
            color: "success",
            icon: "i-lucide-book-open",
          },
    );
  } catch (error) {
    await showError(
      `Module could not be ${editing ? "updated" : "created"}`,
      api.errorMessage(error),
    );
  } finally {
    saving.value = false;
  }
}

async function activateModule(module: AcademicModuleSummary) {
  const confirmed = await confirmAction({
    title: `Activate ${module.code}?`,
    text: "The Module becomes available for draft curriculum versions.",
    confirmButtonText: "Activate Module",
    icon: "question",
  });
  if (!confirmed) return;
  activeModuleId.value = module.id;
  try {
    await api.request(`/api/academic/modules/${module.id}/activate`, {
      method: "POST",
      body: { expectedVersion: module.version },
    });
    await academicSetup.loadOverview();
    toast.add({ title: "Module activated", color: "success", icon: "i-lucide-badge-check" });
  } catch (error) {
    await showError("Module could not be activated", api.errorMessage(error));
  } finally {
    activeModuleId.value = null;
  }
}

function statusTone(status: string) {
  if (status === "ACTIVE") return "success" as const;
  if (status === "DRAFT") return "info" as const;
  if (status === "INACTIVE") return "warning" as const;
  return "neutral" as const;
}
</script>

<template>
  <UDashboardPanel>
    <template #header>
      <EmhareRegisterToolbar title="Module catalogue">
        <UInput
          v-model="search"
          type="search"
          icon="i-lucide-search"
          aria-label="Search Modules"
          placeholder="Search code, Module, or owner"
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
          <EmhareOwnedCatalogueImport
            dataset="modules"
            :owners="leafUnits"
            :unit-id="requestedUnitId"
          />
          <EmhareGuidedActionButton
            label="New Module"
            icon="i-lucide-plus"
            guidance-title="Module owner setup required"
            :guidance-instructions="moduleOwnerGuidance"
            guidance-action-label="Open Academic structure"
            @guidance-action="navigateTo('/operations/academic-structure')"
            @click="openModuleCreation"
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

        <div class="flex flex-wrap items-center gap-x-3 gap-y-1.5">
          <USelect
            v-model="statusFilter"
            :items="statusItems"
            value-key="value"
            aria-label="Module status"
            class="w-full sm:w-40"
          />
          <p class="text-sm text-muted">
            {{ activeModuleCount }} active · {{ draftModuleCount }} draft
          </p>
          <UPopover>
            <UButton
              label="Module rules"
              icon="i-lucide-circle-help"
              color="neutral"
              variant="link"
              class="sm:ms-auto"
            />
            <template #content>
              <p class="max-w-xs p-3 text-sm text-muted">
                Active Modules can be reused across programme versions. Placement and credit rules
                are set in each curriculum.
              </p>
            </template>
          </UPopover>
        </div>
        <UAlert
          v-if="moduleOwnerGuidance.length && !academicSetup.loading.value"
          color="warning"
          variant="soft"
          icon="i-lucide-network"
          title="No eligible academic owner"
          :description="moduleOwnerGuidance[0]"
          :actions="[
            {
              label: 'Open Academic structure',
              to: '/operations/academic-structure',
              color: 'warning',
              variant: 'outline',
            },
          ]"
        />
        <UAlert
          v-if="academicSetup.loadError.value"
          color="error"
          variant="soft"
          icon="i-lucide-circle-alert"
          title="Module catalogue unavailable"
          :description="academicSetup.loadError.value"
        />
        <UCard v-if="archiveStatus !== 'deleted'" :ui="{ body: 'p-0' }">
          <EmharePaginatedTable
            :data="filteredModules"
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
                  :to="'/operations/records/modules/' + row.original.id"
                  class="font-medium text-primary underline-offset-4 hover:underline"
                  >{{ row.original.name }}</NuxtLink
                >
                <p class="max-w-md truncate text-xs text-muted" :title="row.original.description">
                  {{ row.original.description }}
                </p>
              </div></template
            >
            <template #creditValue-cell="{ row }">{{
              Number(row.original.creditValue).toFixed(2)
            }}</template>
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
                  @click="editModule(row.original)"
                /><UButton
                  v-if="row.original.status === 'DRAFT'"
                  label="Activate"
                  color="primary"
                  variant="ghost"
                  :loading="activeModuleId === row.original.id"
                  @click="activateModule(row.original)"
                /></div
            ></template>
            <template #empty
              ><div class="py-12 text-center">
                <UIcon name="i-lucide-book-x" class="mx-auto size-8 text-muted" />
                <p class="mt-3 font-medium text-highlighted">No Modules match this view</p>
              </div></template
            >
          </EmharePaginatedTable>
        </UCard>
        <EmhareDeletedRegisterPanel
          v-if="archiveStatus !== 'current'"
          title="Deleted Modules"
          kind="modules"
          :rows="deletedModules"
          :columns="archivedModuleColumns"
          :loading="archiveLoading"
          :error="archiveError"
        />
      </div>
    </template>
  </UDashboardPanel>

  <EmhareRecordDrawer
    v-model:open="moduleModalOpen"
    presentation="page"
    :title="moduleForm.id ? 'Edit Module' : 'Create Module'"
    :description="
      moduleForm.id
        ? 'You can change the owning academic unit. The Module code stays the same after activation.'
        : undefined
    "
  >
    <template #body>
      <form id="module-form" class="grid grid-cols-2 gap-3 sm:gap-4" @submit.prevent="saveModule">
        <UFormField label="Owning academic unit" required class="col-span-2"
          ><USelectMenu
            role="combobox"
            aria-label="Owning academic unit"
            v-model="moduleForm.owningAcademicUnitId"
            :items="leafUnits"
            value-key="value"
            class="w-full"
            :disabled="Boolean(!moduleForm.id && requestedUnitId)"
        /></UFormField>
        <UFormField label="Module code" required
          ><UInput
            v-model="moduleForm.code"
            class="w-full"
            placeholder="CSC101"
            :disabled="Boolean(moduleForm.id && moduleForm.status !== 'DRAFT')"
        /></UFormField>
        <UFormField label="Academic level" required
          ><UInput
            v-model.number="moduleForm.academicLevel"
            type="number"
            min="1"
            max="100"
            class="w-full"
        /></UFormField>
        <UFormField label="Module name" required class="col-span-2"
          ><UInput v-model="moduleForm.name" class="w-full" placeholder="Programming Fundamentals"
        /></UFormField>
        <UFormField label="Description" required class="col-span-2"
          ><UTextarea v-model="moduleForm.description" class="w-full" :rows="3"
        /></UFormField>
        <UFormField label="Credit value" required
          ><UInput
            v-model.number="moduleForm.creditValue"
            type="number"
            min="0.01"
            step="0.01"
            class="w-full"
        /></UFormField>
        <UFormField label="Legacy code"
          ><UInput v-model="moduleForm.legacyCourseCode" class="w-full"
        /></UFormField>
      </form>
    </template>
    <template #footer>
      <div class="flex flex-wrap items-center gap-2">
        <UButton
          label="Cancel"
          color="neutral"
          variant="outline"
          @click="moduleModalOpen = false"
        />
        <UButton
          type="submit"
          form="module-form"
          :label="moduleForm.id ? 'Save changes' : 'Create draft Module'"
          icon="i-lucide-check"
          :loading="saving"
        />
      </div>
    </template>
  </EmhareRecordDrawer>
</template>
