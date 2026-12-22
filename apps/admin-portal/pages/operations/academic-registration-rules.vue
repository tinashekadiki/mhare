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

defineOptions({ name: "AcademicRegistrationRulesPage" });
definePageMeta({
  layout: "dashboard",
  requiredAnyPermissions: [
    "ACADEMIC_REGISTRATION_RULE_READ",
    "ACADEMIC_REGISTRATION_RULE_MANAGE",
    "ACADEMIC_REGISTRATION_RULE_APPROVE",
  ],
});

const api = useEmhareApi();
const auth = useEmhareAuth();

const { showError } = useEmhareConfirm();
const toast = useToast();
const selectedProgrammeId = ref("");
const selectedVersionId = ref("");
const selectedAcademicPeriodId = ref("");
const ruleSearch = ref("");
const versionScope = () =>
  selectedVersionId.value ? { programmeVersionId: selectedVersionId.value } : null;
const defaultModules = useServerRegister("curriculumModules", () =>
  selectedVersionId.value ? { ...versionScope(), size: 2 } : null,
);
const requirements = useServerRegister("registrationRequirements", versionScope, ruleSearch);
const offerings = useServerRegister(
  "registrationOfferings",
  () =>
    selectedVersionId.value && selectedAcademicPeriodId.value
      ? { ...versionScope(), academicPeriodId: selectedAcademicPeriodId.value }
      : null,
  ruleSearch,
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
  reason: "",
});
const offeringForm = reactive({
  curriculumModuleId: "",
  capacityLimit: null as number | null,
  timetableSlots: [{ dayOfWeek: "MONDAY", startsAt: "08:00", endsAt: "10:00" }],
  reason: "",
});

const canManage = computed(() => auth.hasPermission("ACADEMIC_REGISTRATION_RULE_MANAGE"));
const canApprove = computed(() => auth.hasPermission("ACADEMIC_REGISTRATION_RULE_APPROVE"));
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
onMounted(async () => {
  try {
    const [programmes, periods] = await Promise.all([
      requestRegisterPage<{ id: string }>(api, "programmes", { size: 1 }, true),
      requestRegisterPage<{ id: string }>(
        api,
        "academicPeriods",
        { size: 1, recommended: true },
        true,
      ),
    ]);
    await loadRules();
    selectedProgrammeId.value = programmes.items[0]?.id ?? "";
    selectedAcademicPeriodId.value = periods.items[0]?.id ?? "";
  } catch (error) {
    await showError("Academic registration rules could not be loaded", api.errorMessage(error));
  }
});

watch(selectedProgrammeId, async (programmeId, _, onCleanup) => {
  selectedVersionId.value = "";
  if (!programmeId) return;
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
    if (!controller.signal.aborted)
      await showError("Programme versions could not be loaded", api.errorMessage(error));
  }
});

function openRequirementDrawer() {
  Object.assign(requirementForm, {
    curriculumModuleId: defaultModules.items[0]?.id ?? "",
    requiredCurriculumModuleId: defaultModules.items[1]?.id ?? "",
    requirementType: "PREREQUISITE",
    minimumMark: 50,
    reason: "",
  });
  requirementDrawerOpen.value = true;
}

function openOfferingDrawer() {
  Object.assign(offeringForm, {
    curriculumModuleId: defaultModules.items[0]?.id ?? "",
    capacityLimit: null,
    timetableSlots: [{ dayOfWeek: "MONDAY", startsAt: "08:00", endsAt: "10:00" }],
    reason: "",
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
    text: "It becomes authoritative for registration completion immediately.",
    showCancelButton: true,
    confirmButtonText: "Activate",
    confirmButtonColor: "#006633",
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
  <UDashboardPanel id="academic-registration-rules">
    <template #header>
      <UDashboardNavbar title="Academic registration rules">
        <template #leading><UDashboardSidebarCollapse /></template>
        <template #right>
          <UButton
            v-if="canManage"
            label="Add requirement"
            color="neutral"
            variant="outline"
            icon="i-lucide-git-branch-plus"
            @click="openRequirementDrawer"
          />
          <UButton
            v-if="canManage"
            label="Add offering policy"
            icon="i-lucide-calendar-plus"
            @click="openOfferingDrawer"
          />
        </template>
      </UDashboardNavbar>
    </template>
    <template #body>
      <div class="min-w-0 space-y-3">
        <section class="emhare-page-banner space-y-1 px-4 py-3">
          <h2 class="text-base font-semibold">Registration eligibility catalogue</h2>
          <p class="max-w-4xl text-sm text-white/90">
            Academic Setup owns prerequisites, corequisites, timetable slots and Module capacity.
            Draft changes require independent activation before Student Records can enforce them.
          </p>
        </section>

        <section class="emhare-panel grid gap-3 p-4 md:grid-cols-3">
          <UFormField label="Programme">
            <EmhareRemoteSelect
              role="combobox"
              aria-label="Programme"
              v-model="selectedProgrammeId"
              resource="programmes"
              class="w-full"
            />
          </UFormField>
          <UFormField label="Curriculum version">
            <EmhareRemoteSelect
              role="combobox"
              aria-label="Curriculum version"
              v-model="selectedVersionId"
              resource="programmeVersions"
              :params="{ programmeId: selectedProgrammeId }"
              :disabled="!selectedProgrammeId"
              class="w-full"
            />
          </UFormField>
          <UFormField label="Academic period">
            <EmhareRemoteSelect
              role="combobox"
              aria-label="Academic period"
              v-model="selectedAcademicPeriodId"
              resource="academicPeriods"
              class="w-full"
            />
          </UFormField>
        </section>

        <UInput
          v-model="ruleSearch"
          type="search"
          aria-label="Search requirements and offerings"
          placeholder="Search requirements and offerings"
          icon="i-lucide-search"
          class="w-full"
        />
        <section class="emhare-panel overflow-hidden">
          <div class="border-b border-muted p-4">
            <h2 class="font-semibold text-highlighted">Prerequisites and corequisites</h2>
            <p class="text-sm text-muted">
              Only active rules are published in the registration catalogue.
            </p>
          </div>
          <div class="overflow-x-auto">
            <EmharePaginatedTable
              :loading="loading"
              v-bind="requirements.table"
              :data="requirements.items"
              :columns="[
                { accessorKey: 'moduleCode', header: 'Module' },
                { accessorKey: 'requirementType', header: 'Requirement' },
                { accessorKey: 'minimumMark', header: 'Evidence' },
                { accessorKey: 'status', header: 'Status' },
                { id: 'actions', header: 'Actions' },
              ]"
              :query-fields="{ requirementType: ['requirementType', 'requiredModuleCode'] }"
              ><template #moduleCode-cell="{ row: { original: item } }"
                ><div class="font-mono text-primary">
                  <EmhareCompactRecordLink kind="module-requirements" :record-id="item.id">
                    {{ item.moduleCode }}
                  </EmhareCompactRecordLink>
                </div></template
              >
              <template #requirementType-cell="{ row: { original: item } }">
                {{ title(item.requirementType) }} · {{ item.requiredModuleCode }}
              </template>
              <template #minimumMark-cell="{ row: { original: item } }"
                ><div class="text-muted">
                  {{
                    item.minimumMark == null
                      ? "Selected together"
                      : `Pass mark ≥ ${item.minimumMark}%`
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
                No Module requirements are configured for this curriculum.
              </template></EmharePaginatedTable
            >
          </div>
        </section>

        <section class="emhare-panel overflow-hidden">
          <div class="border-b border-muted p-4">
            <h2 class="font-semibold text-highlighted">Module offering capacity and timetable</h2>
            <p class="text-sm text-muted">
              Capacity is reserved under a database lock when registration completes.
            </p>
          </div>
          <div class="overflow-x-auto">
            <EmharePaginatedTable
              :loading="loading"
              v-bind="offerings.table"
              :data="offerings.items"
              :columns="[
                { accessorKey: 'moduleCode', header: 'Module' },
                { accessorKey: 'capacityLimit', header: 'Capacity' },
                { accessorKey: 'timetableSlotsJson', header: 'Timetable' },
                { accessorKey: 'status', header: 'Status' },
                { id: 'actions', header: 'Actions' },
              ]"
              ><template #moduleCode-cell="{ row: { original: item } }"
                ><div class="font-mono text-primary">
                  <EmhareCompactRecordLink kind="module-offering-policies" :record-id="item.id">
                    {{ item.moduleCode }}
                  </EmhareCompactRecordLink>
                </div></template
              >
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
                No Module offering policies are configured for this period.
              </template></EmharePaginatedTable
            >
          </div>
        </section>
      </div>
    </template>
  </UDashboardPanel>

  <EmhareRecordDrawer
    v-model:open="requirementDrawerOpen"
    title="Create Module requirement"
    description="Create a draft prerequisite or corequisite for independent activation."
    size="lg"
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
        /></UFormField>
        <UFormField label="Governance reason" required class="sm:col-span-2"
          ><UTextarea v-model="requirementForm.reason" :rows="3" maxlength="1000"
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
          @click="createRequirement"
        /></div
    ></template>
  </EmhareRecordDrawer>

  <EmhareRecordDrawer
    v-model:open="offeringDrawerOpen"
    title="Create Module offering policy"
    description="Set governed capacity and timetable slots for one Module and academic period."
    size="xl"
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
            <UInput v-model="slot.startsAt" type="time" /><UInput
              v-model="slot.endsAt"
              type="time"
            />
            <UButton
              icon="i-lucide-trash-2"
              aria-label="Remove timetable slot"
              color="error"
              variant="ghost"
              @click="removeTimetableSlot(index)"
            />
          </div>
        </div>
        <UFormField label="Governance reason" required class="sm:col-span-2"
          ><UTextarea v-model="offeringForm.reason" :rows="3" maxlength="1000"
        /></UFormField></div
    ></template>
    <template #footer
      ><div class="flex w-full justify-end gap-2">
        <UButton
          label="Cancel"
          color="neutral"
          variant="outline"
          @click="offeringDrawerOpen = false"
        /><UButton label="Create draft offering" :loading="saving" @click="createOffering" /></div
    ></template>
  </EmhareRecordDrawer>
</template>
