<script setup lang="ts">
// Author: Tinashe K
import Swal from "sweetalert2";
import type { AcademicSetupOverview } from "@emhare/portal-shell/types/academic";
import type {
  PageSummary,
  RegistrationOverrideSummary,
  RegistrationWindowSummary,
  RegistrationWindowType,
  StudentConversionSummary,
  StudentType,
} from "@emhare/portal-shell/types/student-records";

defineOptions({ name: "RegistrationGovernancePage" });
definePageMeta({
  layout: "dashboard",
  requiredAnyPermissions: [
    "STUDENT_RECORDS_REGISTRATION_WINDOW_MANAGE",
    "STUDENT_RECORDS_REGISTRATION_WINDOW_APPROVE",
    "STUDENT_RECORDS_REGISTRATION_OVERRIDE_REQUEST",
    "STUDENT_RECORDS_REGISTRATION_OVERRIDE_APPROVE",
  ],
});

const api = useEmhareApi();
const auth = useEmhareAuth();
const { showError } = useEmhareConfirm();
const toast = useToast();
const loading = ref(false);
const saving = ref(false);
const loadError = ref("");
const windowPage = ref(0);
const overridePage = ref(0);
const pageSize = 25;
const windows = ref<PageSummary<RegistrationWindowSummary>>(emptyPage());
const overrides = ref<PageSummary<RegistrationOverrideSummary>>(emptyPage());
const academic = ref<AcademicSetupOverview | null>(null);
const conversions = ref<StudentConversionSummary[]>([]);
const windowDrawerOpen = ref(false);
const overrideDrawerOpen = ref(false);

const canManageWindows = computed(() =>
  auth.hasPermission("STUDENT_RECORDS_REGISTRATION_WINDOW_MANAGE"),
);
const canApproveWindows = computed(() =>
  auth.hasPermission("STUDENT_RECORDS_REGISTRATION_WINDOW_APPROVE"),
);
const canRequestOverrides = computed(() =>
  auth.hasPermission("STUDENT_RECORDS_REGISTRATION_OVERRIDE_REQUEST"),
);
const canApproveOverrides = computed(() =>
  auth.hasPermission("STUDENT_RECORDS_REGISTRATION_OVERRIDE_APPROVE"),
);

const windowForm = reactive({
  code: "",
  name: "",
  academicPeriodId: "",
  windowType: "NORMAL" as RegistrationWindowType,
  opensAt: "",
  closesAt: "",
  programmeLevelId: "",
  academicUnitId: "",
  programmeId: "",
  studentType: "" as "" | StudentType,
  studyStage: "",
  minimumModuleCount: "",
  maximumModuleCount: "",
  minimumCredits: "",
  maximumCredits: "",
  requireProgression: false,
  requireFinancialClearance: false,
});
const overrideForm = reactive({
  conversionId: "",
  academicPeriodId: "",
  ruleCode: "REGISTRATION_WINDOW",
  validFrom: "",
  validUntil: "",
  maximumUses: 1,
  reason: "",
});

const windowTypeItems = [
  { label: "Normal registration", value: "NORMAL" },
  { label: "Late registration", value: "LATE" },
  { label: "Add / drop", value: "ADD_DROP" },
  { label: "Amendment", value: "AMENDMENT" },
];
const studentTypeItems = [
  { label: "All student types", value: "" },
  { label: "Regular", value: "REGULAR" },
  { label: "Part time", value: "PART_TIME" },
  { label: "Block release", value: "BLOCK_RELEASE" },
  { label: "Distance", value: "DISTANCE" },
  { label: "Occasional", value: "OCCASIONAL" },
  { label: "Winter school", value: "WINTER_SCHOOL" },
  { label: "Exchange", value: "EXCHANGE" },
];
const overrideRuleItems = [
  { label: "Registration deadline", value: "REGISTRATION_WINDOW" },
  { label: "Financial clearance", value: "FINANCIAL_CLEARANCE" },
  { label: "Progression", value: "ACADEMIC_PROGRESSION" },
  { label: "Prerequisite", value: "PREREQUISITE" },
  { label: "Corequisite", value: "COREQUISITE" },
  { label: "Timetable conflict", value: "TIMETABLE_COMPATIBILITY" },
  { label: "Module capacity", value: "MODULE_CAPACITY" },
  { label: "Module and credit limits", value: "REGISTRATION_LIMITS" },
];
const periodItems = computed(() =>
  (academic.value?.academicPeriods ?? []).map((period) => ({
    label: `${period.code} · ${period.name}`,
    value: period.id,
  })),
);
const levelItems = computed(() => [
  { label: "All programme levels", value: "" },
  ...(academic.value?.programmeLevels ?? []).map((level) => ({
    label: `${level.code} · ${level.name}`,
    value: level.id,
  })),
]);
const unitItems = computed(() => [
  { label: "All academic units", value: "" },
  ...(academic.value?.academicUnits ?? []).map((unit) => ({
    label: `${unit.code} · ${unit.name}`,
    value: unit.id,
  })),
]);
const programmeItems = computed(() => [
  { label: "All programmes", value: "" },
  ...(academic.value?.programmes ?? []).map((programme) => ({
    label: `${programme.code} · ${programme.name}`,
    value: programme.id,
  })),
]);
const conversionItems = computed(() =>
  conversions.value
    .filter(
      (conversion) =>
        conversion.status === "COMPLETED" && conversion.programmeEnrolmentStatus === "ACTIVE",
    )
    .map((conversion) => ({
      label: `${conversion.studentNumber} · ${conversion.programmeCode}`,
      value: conversion.id,
    })),
);
const selectedConversion = computed(
  () => conversions.value.find((item) => item.id === overrideForm.conversionId) ?? null,
);

onMounted(loadWorkspace);

async function loadWorkspace() {
  loading.value = true;
  loadError.value = "";
  try {
    const [windowData, overrideData, academicData, conversionData] = await Promise.all([
      api.request<PageSummary<RegistrationWindowSummary>>(
        `/api/student-records/registration-governance/windows?page=${windowPage.value}&size=${pageSize}`,
      ),
      canRequestOverrides.value || canApproveOverrides.value
        ? api.request<PageSummary<RegistrationOverrideSummary>>(
            `/api/student-records/registration-governance/overrides?page=${overridePage.value}&size=${pageSize}`,
          )
        : Promise.resolve(emptyPage<RegistrationOverrideSummary>()),
      api.request<AcademicSetupOverview>("/api/academic/overview"),
      canRequestOverrides.value
        ? api.request<StudentConversionSummary[]>("/api/student-records/conversions")
        : Promise.resolve([]),
    ]);
    windows.value = windowData;
    overrides.value = overrideData;
    academic.value = academicData;
    conversions.value = conversionData;
  } catch (error) {
    loadError.value = api.errorMessage(error, "Registration governance could not be loaded.");
  } finally {
    loading.value = false;
  }
}

function openWindowDrawer() {
  const now = new Date();
  const closes = new Date(now.getTime() + 30 * 24 * 60 * 60 * 1000);
  Object.assign(windowForm, {
    code: "",
    name: "",
    academicPeriodId: periodItems.value[0]?.value ?? "",
    windowType: "NORMAL",
    opensAt: localDateTime(now),
    closesAt: localDateTime(closes),
    programmeLevelId: "",
    academicUnitId: "",
    programmeId: "",
    studentType: "",
    studyStage: "",
    minimumModuleCount: "",
    maximumModuleCount: "",
    minimumCredits: "",
    maximumCredits: "",
    requireProgression: false,
    requireFinancialClearance: false,
  });
  windowDrawerOpen.value = true;
}

function openOverrideDrawer() {
  const now = new Date();
  const expires = new Date(now.getTime() + 7 * 24 * 60 * 60 * 1000);
  Object.assign(overrideForm, {
    conversionId: "",
    academicPeriodId: periodItems.value[0]?.value ?? "",
    ruleCode: "REGISTRATION_WINDOW",
    validFrom: localDateTime(now),
    validUntil: localDateTime(expires),
    maximumUses: 1,
    reason: "",
  });
  overrideDrawerOpen.value = true;
}

async function createWindow() {
  if (!windowForm.code || !windowForm.name || !windowForm.academicPeriodId) return;
  saving.value = true;
  try {
    await api.request("/api/student-records/registration-governance/windows", {
      method: "POST",
      body: {
        ...windowForm,
        opensAt: new Date(windowForm.opensAt).toISOString(),
        closesAt: new Date(windowForm.closesAt).toISOString(),
        programmeLevelId: windowForm.programmeLevelId || null,
        academicUnitId: windowForm.academicUnitId || null,
        programmeId: windowForm.programmeId || null,
        studentType: windowForm.studentType || null,
        studyStage: numberOrNull(windowForm.studyStage),
        minimumModuleCount: numberOrNull(windowForm.minimumModuleCount),
        maximumModuleCount: numberOrNull(windowForm.maximumModuleCount),
        minimumCredits: numberOrNull(windowForm.minimumCredits),
        maximumCredits: numberOrNull(windowForm.maximumCredits),
        ruleConfigurationJson: JSON.stringify({
          requireProgression: windowForm.requireProgression,
          requireFinancialClearance: windowForm.requireFinancialClearance,
        }),
      },
    });
    windowDrawerOpen.value = false;
    toast.add({
      title: "Window created",
      description: "Independent activation is now required.",
      color: "success",
    });
    await loadWorkspace();
  } catch (error) {
    await showError("Registration window could not be created", api.errorMessage(error));
  } finally {
    saving.value = false;
  }
}

async function requestOverride() {
  if (!selectedConversion.value || !overrideForm.academicPeriodId || !overrideForm.reason.trim())
    return;
  saving.value = true;
  try {
    await api.request("/api/student-records/registration-governance/overrides", {
      method: "POST",
      body: {
        studentId: selectedConversion.value.studentId,
        programmeEnrolmentId: selectedConversion.value.programmeEnrolmentId,
        academicPeriodId: overrideForm.academicPeriodId,
        ruleCode: overrideForm.ruleCode,
        moduleId: null,
        scopeType: "REGISTRATION",
        scopeId: null,
        validFrom: new Date(overrideForm.validFrom).toISOString(),
        validUntil: new Date(overrideForm.validUntil).toISOString(),
        maximumUses: overrideForm.maximumUses,
        reason: overrideForm.reason,
        evidenceJson: JSON.stringify({ source: "REGISTRY_WORKSPACE" }),
      },
    });
    overrideDrawerOpen.value = false;
    toast.add({
      title: "Override requested",
      description: "The request is ready for a checker decision.",
      color: "success",
    });
    await loadWorkspace();
  } catch (error) {
    await showError("Registration override could not be requested", api.errorMessage(error));
  } finally {
    saving.value = false;
  }
}

async function decide(
  kind: "window" | "override",
  record: RegistrationWindowSummary | RegistrationOverrideSummary,
  action: "activate" | "retire" | "approve" | "reject",
) {
  const result = await Swal.fire({
    icon: action === "reject" || action === "retire" ? "warning" : "question",
    title: `${title(action)} ${kind}?`,
    input: "textarea",
    inputLabel: "Decision reason",
    inputPlaceholder: "Record the policy evidence and reason.",
    inputAttributes: { maxlength: "1000" },
    showCancelButton: true,
    confirmButtonText: title(action),
    confirmButtonColor: action === "reject" || action === "retire" ? "#b42318" : "#006633",
    inputValidator: (value) => (value.trim() ? undefined : "A decision reason is required."),
  });
  if (!result.isConfirmed || !result.value?.trim()) return;
  saving.value = true;
  try {
    const collection = kind === "window" ? "windows" : "overrides";
    await api.request(
      `/api/student-records/registration-governance/${collection}/${record.id}/${action}`,
      { method: "POST", body: { expectedVersion: record.version, reason: result.value.trim() } },
    );
    await loadWorkspace();
  } catch (error) {
    await showError(`${title(kind)} decision could not be recorded`, api.errorMessage(error));
  } finally {
    saving.value = false;
  }
}

function numberOrNull(value: string) {
  return value === "" ? null : Number(value);
}
function localDateTime(date: Date) {
  const offset = date.getTimezoneOffset() * 60_000;
  return new Date(date.getTime() - offset).toISOString().slice(0, 16);
}
function emptyPage<T>(): PageSummary<T> {
  return {
    content: [],
    totalElements: 0,
    totalPages: 0,
    number: 0,
    size: pageSize,
    first: true,
    last: true,
  };
}
function title(value: string) {
  return value
    .toLowerCase()
    .replaceAll("_", " ")
    .replace(/\b\w/g, (letter) => letter.toUpperCase());
}
function formatDate(value: string) {
  return new Intl.DateTimeFormat(undefined, { dateStyle: "medium", timeStyle: "short" }).format(
    new Date(value),
  );
}
</script>

<template>
  <UDashboardPanel id="registration-governance">
    <template #header>
      <UDashboardNavbar title="Registration policy and overrides">
        <template #leading><UDashboardSidebarCollapse /></template>
        <template #right>
          <UButton
            v-if="canRequestOverrides"
            label="Request override"
            color="neutral"
            variant="outline"
            icon="i-lucide-shield-plus"
            @click="openOverrideDrawer"
          />
          <UButton
            v-if="canManageWindows"
            label="Create window"
            icon="i-lucide-calendar-plus"
            @click="openWindowDrawer"
          />
        </template>
      </UDashboardNavbar>
    </template>
    <template #body>
      <div class="min-w-0 space-y-3">
        <UAlert
          v-if="loadError"
          color="error"
          variant="soft"
          title="Registration governance unavailable"
          :description="loadError"
        />
        <section class="emhare-page-banner space-y-1 px-4 py-3">
          <h2 class="text-base font-semibold">Registration windows</h2>
          <p class="max-w-4xl text-sm text-white/90">
            The most specific active window wins. Equally specific overlapping windows fail closed,
            and a creator cannot activate the same policy.
          </p>
        </section>

        <section class="emhare-panel overflow-hidden">
          <div class="overflow-x-auto">
            <table class="min-w-full divide-y divide-muted text-sm">
              <thead class="bg-elevated/60 text-left text-xs uppercase tracking-wide text-muted">
                <tr>
                  <th class="px-4 py-3">Window</th>
                  <th class="px-4 py-3">Scope</th>
                  <th class="px-4 py-3">Effective</th>
                  <th class="px-4 py-3">Limits</th>
                  <th class="px-4 py-3">Status</th>
                  <th class="px-4 py-3"><span class="sr-only">Actions</span></th>
                </tr>
              </thead>
              <tbody class="divide-y divide-muted">
                <tr v-for="window in windows.content" :key="window.id">
                  <td class="px-4 py-3">
                    <p class="font-medium text-highlighted">{{ window.name }}</p>
                    <p class="font-mono text-xs text-primary">
                      <EmhareCompactRecordLink kind="registration-windows" :record-id="window.id">
                        {{ window.code }} · {{ title(window.windowType) }}
                      </EmhareCompactRecordLink>
                    </p>
                  </td>
                  <td class="px-4 py-3 text-xs text-muted">
                    <p>
                      {{
                        window.programmeId
                          ? "Programme"
                          : window.academicUnitId
                            ? "Academic unit"
                            : window.programmeLevelId
                              ? "Programme level"
                              : "Institution"
                      }}
                    </p>
                    <p v-if="window.studentType">{{ title(window.studentType) }}</p>
                    <p v-if="window.studyStage">Stage {{ window.studyStage }}</p>
                  </td>
                  <td class="px-4 py-3 text-xs">
                    <p>{{ formatDate(window.opensAt) }}</p>
                    <p class="text-muted">to {{ formatDate(window.closesAt) }}</p>
                  </td>
                  <td class="px-4 py-3 text-xs text-muted">
                    <p>
                      {{ window.minimumModuleCount ?? "–" }}–{{ window.maximumModuleCount ?? "–" }}
                      Modules
                    </p>
                    <p>
                      {{ window.minimumCredits ?? "–" }}–{{ window.maximumCredits ?? "–" }} credits
                    </p>
                  </td>
                  <td class="px-4 py-3">
                    <EmhareStatusPill
                      :label="title(window.status)"
                      :tone="
                        window.status === 'ACTIVE'
                          ? 'success'
                          : window.status === 'DRAFT'
                            ? 'warning'
                            : 'neutral'
                      "
                    />
                  </td>
                  <td class="px-4 py-3">
                    <div class="flex justify-end gap-2">
                      <UButton
                        v-if="window.status === 'DRAFT' && canApproveWindows"
                        label="Activate"
                        size="sm"
                        @click="decide('window', window, 'activate')"
                      /><UButton
                        v-if="window.status === 'ACTIVE' && canManageWindows"
                        label="Retire"
                        size="sm"
                        color="error"
                        variant="outline"
                        @click="decide('window', window, 'retire')"
                      />
                    </div>
                  </td>
                </tr>
                <tr v-if="!loading && !windows.content.length">
                  <td colspan="6" class="px-4 py-10 text-center text-muted">
                    No registration windows are configured. Registration will fail closed unless an
                    approved override applies.
                  </td>
                </tr>
              </tbody>
            </table>
          </div>
          <div class="flex items-center justify-between border-t border-muted p-4">
            <span class="text-sm text-muted"
              >Page {{ windows.totalPages ? windowPage + 1 : 0 }} of {{ windows.totalPages }}</span
            >
            <div class="flex gap-2">
              <UButton
                label="Previous"
                color="neutral"
                variant="outline"
                :disabled="windowPage === 0"
                @click="
                  windowPage--;
                  loadWorkspace();
                "
              /><UButton
                label="Next"
                color="neutral"
                variant="outline"
                :disabled="windowPage + 1 >= windows.totalPages"
                @click="
                  windowPage++;
                  loadWorkspace();
                "
              />
            </div>
          </div>
        </section>

        <section v-if="canRequestOverrides || canApproveOverrides">
          <p class="text-xs font-semibold uppercase tracking-wide text-primary">
            Controlled exceptions
          </p>
          <h2 class="mt-1 text-xl font-semibold text-highlighted">Registration overrides</h2>
          <p class="mt-2 text-sm text-muted">
            Every bypass is student-, programme-, period-, rule-, and time-bound. Requester and
            decision maker must be different people.
          </p>
        </section>
        <section
          v-if="canRequestOverrides || canApproveOverrides"
          class="emhare-panel overflow-hidden"
        >
          <div class="overflow-x-auto">
            <table class="min-w-full divide-y divide-muted text-sm">
              <thead class="bg-elevated/60 text-left text-xs uppercase tracking-wide text-muted">
                <tr>
                  <th class="px-4 py-3">Student</th>
                  <th class="px-4 py-3">Rule</th>
                  <th class="px-4 py-3">Validity</th>
                  <th class="px-4 py-3">Use</th>
                  <th class="px-4 py-3">Status</th>
                  <th class="px-4 py-3"><span class="sr-only">Actions</span></th>
                </tr>
              </thead>
              <tbody class="divide-y divide-muted">
                <tr v-for="item in overrides.content" :key="item.id">
                  <td class="px-4 py-3">
                    <p class="font-medium">{{ item.studentName }}</p>
                    <p class="font-mono text-xs text-primary">
                      <EmhareCompactRecordLink kind="registration-overrides" :record-id="item.id">
                        {{ item.studentNumber }} · {{ item.programmeCode }}
                      </EmhareCompactRecordLink>
                    </p>
                  </td>
                  <td class="px-4 py-3">
                    <p>{{ title(item.ruleCode) }}</p>
                    <p class="max-w-xs truncate text-xs text-muted">{{ item.requestReason }}</p>
                  </td>
                  <td class="px-4 py-3 text-xs">
                    <p>{{ formatDate(item.validFrom) }}</p>
                    <p class="text-muted">to {{ formatDate(item.validUntil) }}</p>
                  </td>
                  <td class="px-4 py-3">{{ item.consumedUses }} / {{ item.maximumUses }}</td>
                  <td class="px-4 py-3">
                    <EmhareStatusPill
                      :label="title(item.status)"
                      :tone="
                        item.status === 'APPROVED'
                          ? 'success'
                          : item.status === 'REQUESTED'
                            ? 'warning'
                            : item.status === 'REJECTED'
                              ? 'error'
                              : 'neutral'
                      "
                    />
                  </td>
                  <td class="px-4 py-3">
                    <div
                      v-if="item.status === 'REQUESTED' && canApproveOverrides"
                      class="flex justify-end gap-2"
                    >
                      <UButton
                        label="Approve"
                        size="sm"
                        @click="decide('override', item, 'approve')"
                      /><UButton
                        label="Reject"
                        size="sm"
                        color="error"
                        variant="outline"
                        @click="decide('override', item, 'reject')"
                      />
                    </div>
                  </td>
                </tr>
                <tr v-if="!loading && !overrides.content.length">
                  <td colspan="6" class="px-4 py-10 text-center text-muted">
                    No registration overrides have been requested.
                  </td>
                </tr>
              </tbody>
            </table>
          </div>
          <div class="flex items-center justify-between border-t border-muted p-4">
            <span class="text-sm text-muted"
              >Page {{ overrides.totalPages ? overridePage + 1 : 0 }} of
              {{ overrides.totalPages }}</span
            >
            <div class="flex gap-2">
              <UButton
                label="Previous"
                color="neutral"
                variant="outline"
                :disabled="overridePage === 0"
                @click="
                  overridePage--;
                  loadWorkspace();
                "
              /><UButton
                label="Next"
                color="neutral"
                variant="outline"
                :disabled="overridePage + 1 >= overrides.totalPages"
                @click="
                  overridePage++;
                  loadWorkspace();
                "
              />
            </div>
          </div>
        </section>
      </div>
    </template>
  </UDashboardPanel>

  <EmhareRecordDrawer
    v-model:open="windowDrawerOpen"
    presentation="page"
    title="Create registration window"
    description="Create a draft timing and limit policy for independent activation."
    size="xl"
  >
    <template #body
      ><div class="grid gap-4 sm:grid-cols-2">
        <UFormField label="Window code" required><UInput v-model="windowForm.code" /></UFormField
        ><UFormField label="Window name" required><UInput v-model="windowForm.name" /></UFormField
        ><UFormField label="Academic period" required
          ><USelectMenu
            role="combobox"
            value-key="value"
            aria-label="Academic period"
            v-model="windowForm.academicPeriodId"
            :items="periodItems"
            class="w-full" /></UFormField
        ><UFormField label="Window type" required
          ><USelect
            v-model="windowForm.windowType"
            :items="windowTypeItems"
            class="w-full" /></UFormField
        ><UFormField label="Opens at" required
          ><UInput v-model="windowForm.opensAt" type="datetime-local" /></UFormField
        ><UFormField label="Closes at" required
          ><UInput v-model="windowForm.closesAt" type="datetime-local" /></UFormField
        ><UFormField label="Programme level"
          ><USelectMenu
            role="combobox"
            value-key="value"
            aria-label="Programme level"
            v-model="windowForm.programmeLevelId"
            :items="levelItems"
            class="w-full" /></UFormField
        ><UFormField label="Academic unit"
          ><USelectMenu
            role="combobox"
            value-key="value"
            aria-label="Academic unit"
            v-model="windowForm.academicUnitId"
            :items="unitItems"
            class="w-full" /></UFormField
        ><UFormField label="Programme"
          ><USelectMenu
            role="combobox"
            value-key="value"
            aria-label="Programme"
            v-model="windowForm.programmeId"
            :items="programmeItems"
            class="w-full" /></UFormField
        ><UFormField label="Student type"
          ><USelect
            v-model="windowForm.studentType"
            :items="studentTypeItems"
            class="w-full" /></UFormField
        ><UFormField label="Study stage"
          ><UInput v-model="windowForm.studyStage" type="number" min="1"
        /></UFormField>
        <div />
        <UFormField label="Minimum Modules"
          ><UInput v-model="windowForm.minimumModuleCount" type="number" min="0" /></UFormField
        ><UFormField label="Maximum Modules"
          ><UInput v-model="windowForm.maximumModuleCount" type="number" min="1" /></UFormField
        ><UFormField label="Minimum credits"
          ><UInput
            v-model="windowForm.minimumCredits"
            type="number"
            min="0"
            step="0.5" /></UFormField
        ><UFormField label="Maximum credits"
          ><UInput v-model="windowForm.maximumCredits" type="number" min="0.5" step="0.5"
        /></UFormField>
        <div class="rounded-lg border border-muted p-3 sm:col-span-2">
          <p class="mb-3 text-sm font-medium text-highlighted">Authoritative clearance checks</p>
          <div class="grid gap-3 sm:grid-cols-2">
            <UCheckbox
              v-model="windowForm.requireProgression"
              label="Require published progression decision"
            />
            <UCheckbox
              v-model="windowForm.requireFinancialClearance"
              label="Require Finance registration clearance"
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
          @click="windowDrawerOpen = false"
        /><UButton label="Create draft window" :loading="saving" @click="createWindow" /></div
    ></template>
  </EmhareRecordDrawer>

  <EmhareRecordDrawer
    v-model:open="overrideDrawerOpen"
    presentation="page"
    title="Request registration override"
    description="Request a scoped exception. A Sysadmin may approve their own request."
    size="lg"
  >
    <template #body
      ><div class="grid gap-4 sm:grid-cols-2">
        <UFormField label="Student enrolment" required class="sm:col-span-2"
          ><USelectMenu
            role="combobox"
            value-key="value"
            aria-label="Student enrolment"
            v-model="overrideForm.conversionId"
            :items="conversionItems"
            searchable
            class="w-full" /></UFormField
        ><UFormField label="Academic period" required
          ><USelectMenu
            role="combobox"
            value-key="value"
            aria-label="Academic period"
            v-model="overrideForm.academicPeriodId"
            :items="periodItems"
            class="w-full" /></UFormField
        ><UFormField label="Rule" required
          ><USelect
            v-model="overrideForm.ruleCode"
            :items="overrideRuleItems"
            class="w-full" /></UFormField
        ><UFormField label="Valid from" required
          ><UInput v-model="overrideForm.validFrom" type="datetime-local" /></UFormField
        ><UFormField label="Valid until" required
          ><UInput v-model="overrideForm.validUntil" type="datetime-local" /></UFormField
        ><UFormField label="Maximum uses" required
          ><UInput v-model.number="overrideForm.maximumUses" type="number" min="1"
        /></UFormField>
        <div />
        <UFormField label="Request reason" required class="sm:col-span-2"
          ><UTextarea v-model="overrideForm.reason" :rows="4" maxlength="1000"
        /></UFormField></div
    ></template>
    <template #footer
      ><div class="flex w-full justify-end gap-2">
        <UButton
          label="Cancel"
          color="neutral"
          variant="outline"
          @click="overrideDrawerOpen = false"
        /><UButton
          label="Submit override request"
          :loading="saving"
          @click="requestOverride"
        /></div
    ></template>
  </EmhareRecordDrawer>
</template>
