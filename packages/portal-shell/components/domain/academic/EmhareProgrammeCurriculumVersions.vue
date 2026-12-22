<script setup lang="ts">
// Author: Tinashe K
import EmhareRowAction from "../../actions/EmhareRowAction.vue";
import { useServerRegister } from "../../../composables/useServerRegister";
import type { TableColumn } from "@nuxt/ui";
import type {
  CurriculumModuleSummary,
  ProgrammeSummary,
  ProgrammeVersionSummary,
} from "../../../types/academic";
import { openCurriculumVersionUpdates } from "../../../utils/curriculum-version-updates";

const props = defineProps<{
  programme: ProgrammeSummary;
  initialVersionId?: string;
  showDrafts?: boolean;
  fromProgrammeRecord?: boolean;
}>();
const api = useEmhareApi();
const { hasPermission } = useEmhareAuth();
const { studyPeriodLabel } = useProgrammeStudyPeriod();

const versionTabs = [
  { label: "Active", value: "active" },
  { label: "Draft", value: "draft" },
  { label: "Inactive", value: "inactive" },
];
const versionColumns: TableColumn<ProgrammeVersionSummary>[] = [
  { accessorKey: "versionCode", header: "Version" },
  { accessorKey: "status", header: "Status" },
  { accessorKey: "effectiveFrom", header: "Effective from" },
  { accessorKey: "effectiveTo", header: "Effective to" },
  { accessorKey: "curriculumModuleCount", header: "Modules" },
  { id: "actions", header: "Actions" },
];
const moduleColumns: TableColumn<CurriculumModuleSummary>[] = [
  { accessorKey: "moduleCode", header: "Module code" },
  { accessorKey: "moduleName", header: "Module" },
  { accessorKey: "periodNumber", header: "Study stage" },
  { accessorKey: "moduleType", header: "Requirement" },
  { accessorKey: "creditValue", header: "Credits" },
  { accessorKey: "minimumMarkRequired", header: "Pass mark" },
];

const activeTab = ref(props.showDrafts ? "draft" : "active");
const search = ref("");
const moduleSearch = ref("");
const versionRegister = useServerRegister(
  "programmeVersions",
  () => ({ programmeId: props.programme.id, versionTab: activeTab.value }),
  search,
);
const selectedVersion = ref<ProgrammeVersionSummary>();
const curriculumRegister = useServerRegister(
  "curriculumModules",
  () => (selectedVersion.value ? { programmeVersionId: selectedVersion.value.id } : null),
  moduleSearch,
);
const effectiveDateFormatter = new Intl.DateTimeFormat("en-CA", { timeZone: "Africa/Harare" });
const effectiveDate = ref(effectiveDateFormatter.format(new Date()));
let initialLoad = true;
const detailError = ref("");
let sequence = 0;
let versionUpdates: BroadcastChannel | undefined;

function versionTab(version: ProgrammeVersionSummary) {
  if (version.status === "DRAFT") return "draft";
  const isActive =
    version.status === "APPROVED" &&
    version.effectiveFrom <= effectiveDate.value &&
    (!version.effectiveTo || version.effectiveTo >= effectiveDate.value);
  return isActive ? "active" : "inactive";
}
async function loadVersions() {
  const current = ++sequence;
  detailError.value = "";
  effectiveDate.value = effectiveDateFormatter.format(new Date());
  const id = initialLoad ? props.initialVersionId : selectedVersion.value?.id;
  initialLoad = false;
  if (id) {
    try {
      const version = await versionRegister.find(id, { programmeId: props.programme.id }, true);
      if (current !== sequence) return;
      if (!selectedVersion.value && version) activeTab.value = versionTab(version);
      selectedVersion.value = version;
    } catch (error) {
      if (current === sequence) detailError.value = api.errorMessage(error);
    }
  }
  if (current === sequence) await versionRegister.refresh();
}

onMounted(() => {
  versionUpdates = openCurriculumVersionUpdates(props.programme.id);
  versionUpdates?.addEventListener("message", loadVersions);
  window.addEventListener("focus", loadVersions);
  void curriculumRegister.refresh();
  void loadVersions();
});

onBeforeUnmount(() => {
  window.removeEventListener("focus", loadVersions);
  versionUpdates?.close();
  sequence++;
});
</script>

<template>
  <EmhareRegisterPanel
    title="Curriculum versions"
    :description="`${programme.code} · ${programme.name}`"
    :record-count="versionRegister.total"
  >
    <template #actions>
      <UButton
        v-if="hasPermission('ACADEMIC_SETUP_PROGRAMME_VERSION_CREATE')"
        label="Import versions"
        icon="i-lucide-upload"
        color="neutral"
        variant="outline"
        :to="{
          path: '/operations/catalogue-imports',
          query: {
            dataset: 'programme-versions',
            programmeId: programme.id,
            from: fromProgrammeRecord ? 'programme-record' : undefined,
          },
        }"
      />
      <UButton
        v-if="hasPermission('ACADEMIC_SETUP_PROGRAMME_VERSION_CREATE')"
        label="New version"
        icon="i-lucide-plus"
        :to="{
          path: '/operations/curriculum',
          query: { programmeId: programme.id, action: 'create-version' },
        }"
      />
    </template>
    <UAlert
      v-if="versionRegister.error || detailError"
      title="Curriculum versions unavailable"
      :description="versionRegister.error || detailError"
      color="error"
      variant="soft"
      :actions="[{ label: 'Retry', onClick: loadVersions }]"
    />
    <template v-else>
      <p class="text-sm text-muted">Active versions are approved and effective today.</p>
      <UInput
        v-model="search"
        type="search"
        aria-label="Search versions"
        placeholder="Search versions"
        icon="i-lucide-search"
      />
      <UTabs v-model="activeTab" :items="versionTabs" :content="false" color="primary" />
      <div class="overflow-hidden rounded-md border border-muted">
        <EmharePaginatedTable
          :key="activeTab"
          v-bind="versionRegister.table"
          :data="versionRegister.items"
          :columns="versionColumns"
          :loading="versionRegister.loading"
        >
          <template #status-cell="{ row }">
            <EmhareStatusPill
              :label="row.original.status"
              :tone="row.original.status === 'APPROVED' ? 'success' : 'neutral'"
            />
          </template>
          <template #effectiveTo-cell="{ row }">{{ row.original.effectiveTo ?? "—" }}</template>
          <template #actions-cell="{ row }">
            <EmhareRowAction
              label="Open"
              :aria-label="`Open version ${row.original.versionCode}`"
              icon="i-lucide-arrow-right"
              color="primary"
              @click="selectedVersion = row.original"
            />
          </template>
          <template #empty>
            <div class="py-10 text-center text-sm text-muted">
              No {{ activeTab }} curriculum versions.
            </div>
          </template>
        </EmharePaginatedTable>
      </div>
    </template>
  </EmhareRegisterPanel>

  <EmhareRecordDrawer
    :open="Boolean(selectedVersion)"
    width="wide"
    :title="
      selectedVersion ? `Curriculum version ${selectedVersion.versionCode}` : 'Curriculum version'
    "
    :description="programme.name"
    @close="selectedVersion = undefined"
  >
    <template #body>
      <div v-if="selectedVersion" class="space-y-4">
        <EmhareDescriptionList
          :items="[
            { label: 'Status', value: selectedVersion.status },
            { label: 'Effective from', value: selectedVersion.effectiveFrom },
            { label: 'Effective to', value: selectedVersion.effectiveTo ?? 'No scheduled end' },
            { label: 'Total credits', value: selectedVersion.totalCredits },
          ]"
        />
        <UAlert
          v-if="curriculumRegister.error"
          title="Curriculum Modules unavailable"
          :description="curriculumRegister.error"
          color="error"
          variant="soft"
        />
        <div v-else class="overflow-hidden rounded-md border border-muted">
          <UInput
            v-model="moduleSearch"
            type="search"
            aria-label="Search Modules"
            placeholder="Search Modules"
            icon="i-lucide-search"
          />
          <EmharePaginatedTable
            v-bind="curriculumRegister.table"
            :data="curriculumRegister.items"
            :columns="moduleColumns"
            :loading="curriculumRegister.loading"
            aria-label="Curriculum Modules"
          >
            <template #periodNumber-cell="{ row }">
              {{ studyPeriodLabel(row.original.periodNumber) }}
            </template>
            <template #empty>
              <div class="py-10 text-center text-sm text-muted">No Modules in this version.</div>
            </template>
          </EmharePaginatedTable>
        </div>
      </div>
    </template>
    <template #footer>
      <div class="flex min-w-0 flex-wrap gap-2">
        <UButton
          v-if="
            selectedVersion?.status === 'DRAFT' &&
            hasPermission('ACADEMIC_SETUP_CURRICULUM_MODULE_CREATE')
          "
          label="Import curriculum Modules"
          icon="i-lucide-upload"
          color="neutral"
          variant="outline"
          :to="{
            path: '/operations/catalogue-imports',
            query: {
              dataset: 'curriculum-modules',
              programmeId: programme.id,
              versionId: selectedVersion.id,
              from: fromProgrammeRecord ? 'programme-record' : undefined,
            },
          }"
        />
        <UButton
          v-if="selectedVersion"
          label="Open curriculum workspace"
          :to="{
            path: '/operations/curriculum',
            query: { programmeId: programme.id, versionId: selectedVersion.id },
          }"
        />
        <UButton
          label="Back to versions"
          color="neutral"
          variant="outline"
          @click="selectedVersion = undefined"
        />
      </div>
    </template>
  </EmhareRecordDrawer>
</template>
