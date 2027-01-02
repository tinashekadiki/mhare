<script setup lang="ts">
import EmhareRowAction from "@emhare/portal-shell/components/actions/EmhareRowAction.vue";
import EmhareRemoteSelect from "@emhare/portal-shell/components/forms/EmhareRemoteSelect.vue";

// Author: Tinashe K
import Swal from "sweetalert2";
import { requestRegisterPage } from "@emhare/portal-shell/utils/register-page";
import {
  useServerRegister,
  useServerRegisters,
} from "@emhare/portal-shell/composables/useServerRegister";

import type { ProgrammeSummary } from "@emhare/portal-shell/types/academic";

const props = defineProps<{ programme: Pick<ProgrammeSummary, "id" | "code" | "name"> }>();
const api = useEmhareApi();
const auth = useEmhareAuth();

const { showError } = useEmhareConfirm();
const toast = useToast();
const selectedProgrammeId = computed(() => props.programme.id);
const selectedVersionId = ref("");
const selectedAcademicPeriodId = ref("");
const ruleTabs = [
  { label: "Module requirements", value: "requirements" },
  { label: "Offering policies", value: "offerings" },
];
const activeTab = ref<"requirements" | "offerings">("requirements");
const requirementSearch = ref("");
const offeringSearch = ref("");
const loadingVersions = ref(false);
const versionLoadFailed = ref(false);
const loadingPeriod = ref(false);
const missingCurriculum = computed(() =>
  Boolean(!loadingVersions.value && !versionLoadFailed.value && !selectedVersionId.value),
);
const scopeMessage = computed(() => {
  if (loadingVersions.value) return "Loading curriculum versions…";
  if (missingCurriculum.value) return "No curriculum versions for this programme.";
  if (!selectedVersionId.value) return "Curriculum versions unavailable.";
  if (activeTab.value === "offerings" && !selectedAcademicPeriodId.value)
    return loadingPeriod.value ? "Loading academic period…" : "Select an academic period.";
  return "";
});
const versionScope = () =>
  selectedVersionId.value ? { programmeVersionId: selectedVersionId.value } : null;
const defaultModules = useServerRegister("curriculumModules", () =>
  selectedVersionId.value ? { ...versionScope(), size: 2 } : null,
);
const requirements = useServerRegister("registrationRequirements", versionScope, requirementSearch);
const offerings = useServerRegister(
  "registrationOfferings",
  () =>
    selectedVersionId.value && selectedAcademicPeriodId.value
      ? { ...versionScope(), academicPeriodId: selectedAcademicPeriodId.value }
      : null,
  offeringSearch,
);
const {
  refresh: loadRules,
  loading,
  loadError,
} = useServerRegisters(requirements, offerings, defaultModules);
watch(loadError, (message) => {
  if (message) void showError("Registration rules could not be refreshed", message);
});
const saving = ref(false);
const requirementDrawerOpen = ref(false);
const offeringDrawerOpen = ref(false);
const requirementForm = reactive({
  curriculumModuleId: "",
  requiredCurriculumModuleId: "",
  requirementType: "PREREQUISITE" as "PREREQUISITE" | "COREQUISITE",
  minimumMark: 50 as number | null,
});
const offeringForm = reactive({
  curriculumModuleId: "",
  capacityLimit: null as number | null,
  timetableSlots: [{ dayOfWeek: "MONDAY", startsAt: "08:00", endsAt: "10:00" }],
});

const canManage = computed(() => auth.hasPermission("ACADEMIC_REGISTRATION_RULE_MANAGE"));
const canApprove = computed(() => auth.hasPermission("ACADEMIC_REGISTRATION_RULE_APPROVE"));
function actionColumns(rows: { status: string }[]) {
  return canApprove.value && rows.some((row) => row.status === "DRAFT")
    ? [{ id: "actions", header: "Actions" }]
    : [];
}
const requiredModuleParams = computed(() => ({
  programmeVersionId: selectedVersionId.value,
  excludeId: requirementForm.curriculumModuleId,
}));
watch(
  () => requirementForm.curriculumModuleId,
  (id) => {
    if (id === requirementForm.requiredCurriculumModuleId)
      requirementForm.requiredCurriculumModuleId = "";
  },
);
onMounted(loadRules);

// Requirements apply across periods. Resolve the suggested period only on the first visit.
watch(
  activeTab,
  async () => {
    loadingPeriod.value = true;
    try {
      const periods = await requestRegisterPage<{ id: string }>(
        api,
        "academicPeriods",
        { size: 1, recommended: true },
        true,
      );
      selectedAcademicPeriodId.value = periods.items[0]?.id ?? "";
    } catch (error) {
      await showError("Academic periods could not be loaded", api.errorMessage(error));
    } finally {
      loadingPeriod.value = false;
    }
  },
  { once: true },
);

watch(
  selectedProgrammeId,
  async (programmeId, _, onCleanup) => {
    selectedVersionId.value = "";
    versionLoadFailed.value = false;
    loadingVersions.value = true;
    const controller = new AbortController();
    onCleanup(() => controller.abort());
    const firstVersion = (status?: string) =>
      requestRegisterPage<{ id: string }>(
        api,
        "programmeVersions",
        { programmeId, status, size: 1 },
        true,
        controller.signal,
      );
    try {
      const approved = await firstVersion("APPROVED");
      const first = approved.items[0] ?? (await firstVersion()).items[0];
      if (!controller.signal.aborted) selectedVersionId.value = first?.id ?? "";
    } catch (error) {
      if (!controller.signal.aborted) {
        versionLoadFailed.value = true;
        await showError("Programme versions could not be loaded", api.errorMessage(error));
      }
    } finally {
      if (!controller.signal.aborted) loadingVersions.value = false;
    }
  },
  { immediate: true },
);

function openRequirementDrawer() {
  Object.assign(requirementForm, {
    curriculumModuleId: defaultModules.items[0]?.id ?? "",
    requiredCurriculumModuleId: defaultModules.items[1]?.id ?? "",
    requirementType: "PREREQUISITE",
    minimumMark: 50,
  });
  requirementDrawerOpen.value = true;
}

function openOfferingDrawer() {
  Object.assign(offeringForm, {
    curriculumModuleId: defaultModules.items[0]?.id ?? "",
    capacityLimit: null,
    timetableSlots: [{ dayOfWeek: "MONDAY", startsAt: "08:00", endsAt: "10:00" }],
  });
  offeringDrawerOpen.value = true;
}

async function createRequirement() {
  if (!requirementForm.curriculumModuleId || !requirementForm.requiredCurriculumModuleId) return;
  saving.value = true;
  try {
    await api.request("/api/academic/registration-rules/requirements", {
      method: "POST",
      body: {
        ...requirementForm,
        minimumMark:
          requirementForm.requirementType === "PREREQUISITE" ? requirementForm.minimumMark : null,
      },
    });
    requirementDrawerOpen.value = false;
    toast.add({ title: "Draft Module requirement created", color: "success" });
    await loadRules();
  } catch (error) {
    await showError("Module requirement could not be created", api.errorMessage(error));
  } finally {
    saving.value = false;
  }
}

async function createOffering() {
  if (!selectedAcademicPeriodId.value || !offeringForm.curriculumModuleId) return;
  saving.value = true;
  try {
    await api.request("/api/academic/registration-rules/offerings", {
      method: "POST",
      body: { ...offeringForm, academicPeriodId: selectedAcademicPeriodId.value },
    });
    offeringDrawerOpen.value = false;
    toast.add({ title: "Draft Module offering policy created", color: "success" });
    await loadRules();
  } catch (error) {
    await showError("Module offering policy could not be created", api.errorMessage(error));
  } finally {
    saving.value = false;
  }
}

async function activate(
  kind: "requirements" | "offerings",
  record: { id: string; version: number },
) {
  const result = await Swal.fire({
    icon: "question",
    title: `Activate this ${kind === "requirements" ? "Module requirement" : "offering policy"}?`,
    text: "This rule takes effect immediately for registration.",
    showCancelButton: true,
    confirmButtonText: "Activate",
    confirmButtonColor: "#001F6E",
  });
  if (!result.isConfirmed) return;
  saving.value = true;
  try {
    await api.request(`/api/academic/registration-rules/${kind}/${record.id}/activate`, {
      method: "POST",
      body: { expectedVersion: record.version },
    });
    await loadRules();
  } catch (error) {
    await showError("Policy activation could not be recorded", api.errorMessage(error));
  } finally {
    saving.value = false;
  }
}

function addTimetableSlot() {
  offeringForm.timetableSlots.push({ dayOfWeek: "MONDAY", startsAt: "08:00", endsAt: "10:00" });
}
function removeTimetableSlot(index: number) {
  offeringForm.timetableSlots.splice(index, 1);
}
function slotsLabel(json: string) {
  try {
    const slots = JSON.parse(json) as Array<{
      dayOfWeek: string;
      startsAt: string;
      endsAt: string;
    }>;
    return slots.length
      ? slots.map((slot) => `${title(slot.dayOfWeek)} ${slot.startsAt}–${slot.endsAt}`).join(", ")
      : "No timetable slots";
  } catch {
    return "Invalid timetable evidence";
  }
}
function title(value: string) {
  return value
    .toLowerCase()
    .replaceAll("_", " ")
    .replace(/\b\w/g, (letter) => letter.toUpperCase());
}
</script>

<template>
  <section class="emhare-panel min-w-0 shrink-0 overflow-hidden">
    <div class="flex flex-wrap items-center gap-x-4 gap-y-2 px-3 pt-3">
      <h1 class="min-w-0 flex-1 basis-72 text-base font-semibold text-emhare-ink">
        {{ programme.code }} · {{ programme.name }}
      </h1>
      <UFormField label="Curriculum version" class="min-w-0 w-full sm:w-56">
        <EmhareRemoteSelect
          role="combobox"
          aria-label="Curriculum version"
          v-model="selectedVersionId"
          resource="programmeVersions"
          :params="{ programmeId: selectedProgrammeId }"
          :disabled="loadingVersions || missingCurriculum"
          :placeholder="
            loadingVersions ? 'Loading…' : missingCurriculum ? 'None' : 'Select a version'
          "
          class="w-full"
        />
      </UFormField>
      <UFormField
        v-if="activeTab === 'offerings' && selectedVersionId"
        label="Academic period"
        class="min-w-0 w-full sm:w-72"
      >
        <EmhareRemoteSelect
          role="combobox"
          aria-label="Academic period"
          v-model="selectedAcademicPeriodId"
          resource="academicPeriods"
          placeholder="Select a period"
          :disabled="loadingPeriod"
          class="w-full"
        />
      </UFormField>
    </div>
    <UTabs
      v-model="activeTab"
      :items="ruleTabs"
      :unmount-on-hide="false"
      variant="link"
      aria-label="Registration rules"
      class="mt-2 min-w-0 gap-0"
      :ui="{
        list: 'px-2',
        trigger: 'min-h-10 px-2 sm:px-4 data-[state=active]:font-semibold',
        label: 'whitespace-normal',
        content: 'min-w-0 rounded-none',
      }"
    >
      <template #content="{ item: tab }">
        <div
          v-if="scopeMessage && tab.value === activeTab"
          role="status"
          class="flex flex-wrap items-center justify-center gap-2 px-3 py-5 text-sm text-muted"
        >
          {{ scopeMessage }}
          <UButton
            v-if="
              missingCurriculum && auth.hasPermission('ACADEMIC_SETUP_PROGRAMME_VERSION_CREATE')
            "
            label="Open curriculum"
            color="primary"
            variant="link"
            :to="{
              path: '/operations/curriculum',
              query: { programmeId: selectedProgrammeId },
            }"
          />
        </div>
        <EmharePaginatedTable
          v-if="tab.value === 'requirements'"
          v-show="!scopeMessage"
          :loading="requirements.loading"
          record-kind="module-requirements"
          record-column="moduleCode"
          v-bind="requirements.table"
          :data="requirements.items"
          :columns="[
            { accessorKey: 'moduleCode', header: 'Module' },
            { accessorKey: 'requirementType', header: 'Requirement' },
            { accessorKey: 'minimumMark', header: 'Condition' },
            { accessorKey: 'status', header: 'Status' },
            ...actionColumns(requirements.items),
          ]"
          :query-fields="{ requirementType: ['requirementType', 'requiredModuleCode'] }"
        >
          <template #toolbar>
            <UInput
              v-model="requirementSearch"
              type="search"
              aria-label="Search requirements"
              placeholder="Search requirements"
              icon="i-lucide-search"
              class="mr-auto w-full sm:w-72"
            />
            <UButton
              v-if="canManage"
              label="Add requirement"
              color="primary"
              variant="solid"
              icon="i-lucide-plus"
              :disabled="!selectedVersionId || defaultModules.loading"
              @click="openRequirementDrawer"
            />
          </template>
          <template #moduleCode-cell="{ row }">
            <span class="font-mono text-primary">{{ row.original.moduleCode }}</span>
          </template>
          <template #requirementType-cell="{ row: { original: item } }">
            {{ title(item.requirementType) }} · {{ item.requiredModuleCode }}
          </template>
          <template #minimumMark-cell="{ row: { original: item } }"
            ><div class="text-muted">
              {{
                item.minimumMark == null ? "Selected together" : `Pass mark ≥ ${item.minimumMark}%`
              }}
            </div></template
          >
          <template #status-cell="{ row: { original: item } }">
            <EmhareStatusPill
              :label="title(item.status)"
              :tone="item.status === 'ACTIVE' ? 'success' : 'warning'"
            />
          </template>
          <template #actions-cell="{ row: { original: item } }"
            ><div class="text-right">
              <EmhareRowAction
                icon="i-lucide-circle-check"
                v-if="item.status === 'DRAFT' && canApprove"
                label="Activate"
                :loading="saving"
                @click="activate('requirements', item)"
              /></div
          ></template>
          <template #empty>
            {{
              requirements.filtered
                ? "No matching requirements."
                : "No requirements for this curriculum."
            }}
          </template>
        </EmharePaginatedTable>
        <EmharePaginatedTable
          v-else
          v-show="!scopeMessage"
          :loading="offerings.loading"
          record-kind="module-offering-policies"
          record-column="moduleCode"
          v-bind="offerings.table"
          :data="offerings.items"
          :columns="[
            { accessorKey: 'moduleCode', header: 'Module' },
            { accessorKey: 'capacityLimit', header: 'Capacity' },
            { accessorKey: 'timetableSlotsJson', header: 'Timetable' },
            { accessorKey: 'status', header: 'Status' },
            ...actionColumns(offerings.items),
          ]"
        >
          <template #toolbar>
            <UInput
              v-model="offeringSearch"
              type="search"
              aria-label="Search offering policies"
              placeholder="Search offering policies"
              icon="i-lucide-search"
              class="mr-auto w-full sm:w-72"
            />
            <UButton
              v-if="canManage"
              label="Add offering policy"
              color="primary"
              variant="solid"
              icon="i-lucide-plus"
              :disabled="!selectedVersionId || !selectedAcademicPeriodId || defaultModules.loading"
              @click="openOfferingDrawer"
            />
          </template>
          <template #moduleCode-cell="{ row }">
            <span class="font-mono text-primary">{{ row.original.moduleCode }}</span>
          </template>
          <template #capacityLimit-cell="{ row: { original: item } }">{{
            item.capacityLimit ?? "Not limited"
          }}</template>
          <template #timetableSlotsJson-cell="{ row: { original: item } }"
            ><div class="max-w-xl text-muted">
              {{ slotsLabel(item.timetableSlotsJson) }}
            </div></template
          >
          <template #status-cell="{ row: { original: item } }">
            <EmhareStatusPill
              :label="title(item.status)"
              :tone="item.status === 'ACTIVE' ? 'success' : 'warning'"
            />
          </template>
          <template #actions-cell="{ row: { original: item } }"
            ><div class="text-right">
              <EmhareRowAction
                icon="i-lucide-circle-check"
                v-if="item.status === 'DRAFT' && canApprove"
                label="Activate"
                :loading="saving"
                @click="activate('offerings', item)"
              /></div
          ></template>
          <template #empty>
            {{
              offerings.filtered
                ? "No matching offering policies."
                : "No offering policies for this period."
            }}
          </template>
        </EmharePaginatedTable>
      </template>
    </UTabs>
  </section>

  <EmhareRecordDrawer
    v-model:open="requirementDrawerOpen"
    title="Create Module requirement"
    width="lg"
  >
    <template #body
      ><div class="grid gap-4 sm:grid-cols-2">
        <UFormField label="Module" required
          ><EmhareRemoteSelect
            role="combobox"
            aria-label="Module"
            v-model="requirementForm.curriculumModuleId"
            resource="curriculumModules"
            :params="{ programmeVersionId: selectedVersionId }"
            :disabled="!selectedVersionId"
            class="w-full"
        /></UFormField>
        <UFormField label="Required Module" required
          ><EmhareRemoteSelect
            role="combobox"
            aria-label="Required Module"
            v-model="requirementForm.requiredCurriculumModuleId"
            resource="curriculumModules"
            :params="requiredModuleParams"
            :disabled="!selectedVersionId"
            class="w-full"
        /></UFormField>
        <UFormField label="Requirement type" required
          ><USelect
            v-model="requirementForm.requirementType"
            :items="[
              { label: 'Prerequisite', value: 'PREREQUISITE' },
              { label: 'Corequisite', value: 'COREQUISITE' },
            ]"
            class="w-full"
        /></UFormField>
        <UFormField v-if="requirementForm.requirementType === 'PREREQUISITE'" label="Minimum mark"
          ><UInput v-model.number="requirementForm.minimumMark" type="number" min="0" max="100"
        /></UFormField></div
    ></template>
    <template #footer
      ><div class="flex w-full justify-end gap-2">
        <UButton
          label="Cancel"
          color="neutral"
          variant="outline"
          @click="requirementDrawerOpen = false"
        /><UButton
          label="Create draft requirement"
          :loading="saving"
          :disabled="
            !requirementForm.curriculumModuleId || !requirementForm.requiredCurriculumModuleId
          "
          @click="createRequirement"
        /></div
    ></template>
  </EmhareRecordDrawer>

  <EmhareRecordDrawer
    v-model:open="offeringDrawerOpen"
    title="Create Module offering policy"
    width="xl"
  >
    <template #body
      ><div class="grid gap-4 sm:grid-cols-2">
        <UFormField label="Module" required
          ><EmhareRemoteSelect
            role="combobox"
            aria-label="Module"
            v-model="offeringForm.curriculumModuleId"
            resource="curriculumModules"
            :params="{ programmeVersionId: selectedVersionId }"
            :disabled="!selectedVersionId"
            class="w-full"
        /></UFormField>
        <UFormField label="Capacity"
          ><UInput
            v-model.number="offeringForm.capacityLimit"
            type="number"
            min="1"
            placeholder="Unlimited"
        /></UFormField>
        <div class="sm:col-span-2">
          <div class="mb-2 flex items-center justify-between">
            <p class="text-sm font-medium">Timetable slots</p>
            <UButton
              label="Add slot"
              size="xs"
              color="neutral"
              variant="outline"
              icon="i-lucide-plus"
              @click="addTimetableSlot"
            />
          </div>
          <div
            v-for="(slot, index) in offeringForm.timetableSlots"
            :key="index"
            class="mb-2 grid gap-2 rounded-lg border border-muted p-3 sm:grid-cols-[1fr_1fr_1fr_auto]"
          >
            <USelect
              aria-label="Day of week"
              v-model="slot.dayOfWeek"
              :items="[
                'MONDAY',
                'TUESDAY',
                'WEDNESDAY',
                'THURSDAY',
                'FRIDAY',
                'SATURDAY',
                'SUNDAY',
              ]"
            />
            <UInput v-model="slot.startsAt" type="time" aria-label="Start time" />
            <UInput aria-label="End time" v-model="slot.endsAt" type="time" />
            <UButton
              icon="i-lucide-trash-2"
              aria-label="Remove timetable slot"
              color="error"
              variant="ghost"
              @click="removeTimetableSlot(index)"
            />
          </div>
        </div></div
    ></template>
    <template #footer
      ><div class="flex w-full justify-end gap-2">
        <UButton
          label="Cancel"
          color="neutral"
          variant="outline"
          @click="offeringDrawerOpen = false"
        /><UButton
          label="Create draft offering"
          :disabled="!offeringForm.curriculumModuleId"
          :loading="saving"
          @click="createOffering"
        /></div
    ></template>
  </EmhareRecordDrawer>
</template>
