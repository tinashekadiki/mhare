<script setup lang="ts">
// Author: Tinashe K
import type { TableColumn } from "@nuxt/ui";
import type {
  CurriculumModuleSummary,
  ProgrammeSummary,
  ProgrammeVersionSummary,
} from "../../../types/academic";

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
const versions = ref<ProgrammeVersionSummary[]>([]);
const versionsLoading = ref(true);
const versionsError = ref("");
const selectedVersion = ref<ProgrammeVersionSummary | null>(null);
const curriculumModules = ref<CurriculumModuleSummary[]>([]);
const curriculumLoading = ref(false);
const curriculumError = ref("");
const effectiveDateFormatter = new Intl.DateTimeFormat("en-CA", { timeZone: "Africa/Harare" });
const effectiveDate = ref(effectiveDateFormatter.format(new Date()));

function versionTab(version: ProgrammeVersionSummary) {
  if (version.status === "DRAFT") return "draft";
  const isActive =
    version.status === "APPROVED" &&
    version.effectiveFrom <= effectiveDate.value &&
    (!version.effectiveTo || version.effectiveTo >= effectiveDate.value);
  return isActive ? "active" : "inactive";
}
const displayedVersions = computed(() =>
  versions.value.filter((version) => versionTab(version) === activeTab.value),
);

async function loadVersions() {
  versionsLoading.value = true;
  versionsError.value = "";
  try {
    versions.value = await api.request<ProgrammeVersionSummary[]>(
      `/api/academic/programmes/${props.programme.id}/versions`,
    );
    effectiveDate.value = effectiveDateFormatter.format(new Date());
    if (props.initialVersionId) {
      const initialVersion = versions.value.find(({ id }) => id === props.initialVersionId);
      if (initialVersion) {
        activeTab.value = versionTab(initialVersion);
        selectedVersion.value = initialVersion;
      }
    }
  } catch (error) {
    versionsError.value = api.errorMessage(error, "Curriculum versions could not be loaded.");
  } finally {
    versionsLoading.value = false;
  }
}

onMounted(loadVersions);

watch(selectedVersion, async (version, _, onCleanup) => {
  curriculumModules.value = [];
  curriculumError.value = "";
  curriculumLoading.value = Boolean(version);
  if (!version) return;

  const requestController = new AbortController();
  onCleanup(() => requestController.abort());
  try {
    const modules = await api.request<CurriculumModuleSummary[]>(
      `/api/academic/programme-versions/${version.id}/curriculum`,
      { signal: requestController.signal },
    );
    if (!requestController.signal.aborted) curriculumModules.value = modules;
  } catch (error) {
    if (!requestController.signal.aborted) {
      curriculumError.value = api.errorMessage(error, "Curriculum Modules could not be loaded.");
    }
  } finally {
    if (!requestController.signal.aborted) curriculumLoading.value = false;
  }
});
</script>

<template>
  <EmhareRegisterPanel
    title="Curriculum versions"
    :description="`${programme.code} · ${programme.name}`"
    :record-count="versions.length"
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
      v-if="versionsError"
      title="Curriculum versions unavailable"
      :description="versionsError"
      color="error"
      variant="soft"
      :actions="[{ label: 'Retry', onClick: loadVersions }]"
    />
    <template v-else>
      <p class="text-sm text-muted">Active versions are approved and effective today.</p>
      <UTabs v-model="activeTab" :items="versionTabs" :content="false" color="primary" />
      <div class="overflow-hidden rounded-md border border-muted">
        <EmharePaginatedTable
          :key="activeTab"
          :data="displayedVersions"
          :columns="versionColumns"
          :loading="versionsLoading"
        >
          <template #status-cell="{ row }">
            <EmhareStatusPill
              :label="row.original.status"
              :tone="row.original.status === 'APPROVED' ? 'success' : 'neutral'"
            />
          </template>
          <template #effectiveTo-cell="{ row }">{{ row.original.effectiveTo ?? "—" }}</template>
          <template #actions-cell="{ row }">
            <UButton
              label="Open"
              :aria-label="`Open version ${row.original.versionCode}`"
              icon="i-lucide-arrow-right"
              color="primary"
              variant="ghost"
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
    @close="selectedVersion = null"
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
          v-if="curriculumError"
          title="Curriculum Modules unavailable"
          :description="curriculumError"
          color="error"
          variant="soft"
        />
        <div v-else class="overflow-hidden rounded-md border border-muted">
          <EmharePaginatedTable
            :data="curriculumModules"
            :columns="moduleColumns"
            :loading="curriculumLoading"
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
          @click="selectedVersion = null"
        />
      </div>
    </template>
  </EmhareRecordDrawer>
</template>
