<script setup lang="ts">
import EmhareRemoteSelect from "@emhare/portal-shell/components/forms/EmhareRemoteSelect.vue";
import { requestRegisterPage, registerRecordsById } from "@emhare/portal-shell/utils/register-page";
import EmhareWorkspaceSummary from "@emhare/portal-shell/components/display/EmhareWorkspaceSummary.vue";
import type {
  AcademicYearSummary,
  IntakeSummary,
  IntakeProgrammeLevelSummary,
  IntakeProgrammeSummary,
} from "@emhare/portal-shell/types/academic";
import type { AdmissionsApplicationTypeSummary } from "@emhare/portal-shell/types/admissions";
import type { ApplicationFeeStructureOption } from "@emhare/portal-shell/types/finance";

definePageMeta({ layout: "dashboard" });

type RouteSectionConfiguration = {
  code: string;
  name: string;
  required: boolean;
  repeatable: boolean;
  minimumRecords: number;
  sortOrder: number;
};

type RouteDocumentConfiguration = {
  code: string;
  name: string;
  required: boolean;
  sortOrder: number;
};

type ApplicationRouteConfiguration = {
  applicationTypeId: string;
  code: string;
  name: string;
  active: boolean;
  readyForActivation: boolean;
  readinessBlockers: string[];

  sections: RouteSectionConfiguration[];
  documents: RouteDocumentConfiguration[];
  feePolicyStatus: "UNCONFIGURED" | "FEE_STRUCTURE" | "FEE_FREE";
  version: number;
};

type IntakeRouteSetup = {
  applicationType: AdmissionsApplicationTypeSummary;
  configuration: ApplicationRouteConfiguration;
  total: number;
  allCoveredByActive: boolean;
  programmes: Array<{ id: string; code: string; name: string }>;
};

type ProgrammeQuotaSetup = {
  id: string | null;
  programmeId: string;
  programmeCode: string;
  programmeName: string;
  capacity: number;
  quotaTypeCode: string;
  reservedCapacity: number;
  version: number;
};

const route = useRoute();
const api = useEmhareApi();
const toast = useToast();
const { showError } = useEmhareConfirm();

const auth = useEmhareAuth();
const canEditCapacity = computed(() => auth.hasPermission("ADMISSIONS_SETUP_MANAGE"));
const saving = ref(false);
const loadingWorkspace = ref(true);
const workspaceError = ref("");
const setupStep = ref<1 | 2 | 3 | 4 | 5>(1);
const openingConfigurationLoading = ref(false);
const openingConfigurationError = ref("");
const applicationFeeStructures = ref<ApplicationFeeStructureOption[]>([]);
const intakeRouteSetups = ref<IntakeRouteSetup[]>([]);
type EditableQuota = ProgrammeQuotaSetup & {
  programmeLevelId: string;
  initialCapacity: number;
  initialReserved: number;
};
const programmeQuotaSetups = ref<EditableQuota[]>([]);
const quotaChanges = ref(new Map<string, EditableQuota>());
const quotaPage = ref(0);
const quotaPageSize = 25;
const quotaTotal = ref(0);
const quotaSearch = ref("");
const quotaError = ref("");
const loadingQuotas = ref(false);
const coverageTotal = ref(0);
const initialCapacity = ref(0);
const unassignedCode = ref<string | null>(null);

const openingChangeReason = ref("");
const intakeForm = reactive({
  id: null as string | null,
  status: "DRAFT" as IntakeSummary["status"],
  academicYearId: "",
  code: "",
  name: "",
  startsOn: "",
  endsOn: "",
  offerAcceptanceDeadline: "",
  registrationDate: "",
  orientationDate: "",
  commencementDate: "",
  maximumProgrammeChoices: 3,
  programmeLevelIds: [] as string[],
  programmeIds: [] as string[],
  expectedVersion: 0,
});

const routeIntakeId = computed(() => {
  const value = route.params.intakeId;
  return Array.isArray(value) ? (value[0] ?? "new") : (value ?? "new");
});
const isNewIntake = computed(() => routeIntakeId.value === "new");
const selectedAcademicYear = ref<AcademicYearSummary | null>(null);
const selectedProgrammeLevels = ref<IntakeProgrammeLevelSummary[]>([]);
type SelectedProgramme = Pick<IntakeProgrammeSummary, "id" | "code" | "name" | "programmeLevelId">;
const selectedProgrammes = ref<SelectedProgramme[]>([]);
const choices = (rows: IntakeProgrammeLevelSummary[]) =>
  rows.map((row) => ({ label: row.code + " · " + row.name, value: row.id }));
function updateLevels(records: IntakeProgrammeLevelSummary[]) {
  selectedProgrammeLevels.value = mergeSelected(
    selectedProgrammeLevels.value,
    records,
    intakeForm.programmeLevelIds,
  );
  selectedProgrammes.value = selectedProgrammes.value.filter((record) =>
    intakeForm.programmeLevelIds.includes(record.programmeLevelId),
  );
  intakeForm.programmeIds = selectedProgrammes.value.map((record) => record.id);
}
function mergeSelected<T extends { id: string }>(old: T[], records: T[], ids: string[]) {
  const byId = new Map([...old, ...records].map((row) => [row.id, row]));
  return ids.flatMap((id) => (byId.has(id) ? [byId.get(id)!] : []));
}
function updateProgrammes(records: SelectedProgramme[]) {
  selectedProgrammes.value = mergeSelected(
    selectedProgrammes.value,
    records,
    intakeForm.programmeIds,
  );
}
function publishedYear(year?: AcademicYearSummary) {
  selectedAcademicYear.value = year ?? null;
}

function publishedFee(applicationRoute: IntakeRouteSetup) {
  return applicationFeeStructures.value.find(
    (fee) =>
      fee.id === applicationRoute.applicationType.financeFeeStructureId &&
      fee.feeContext === "APPLICATION" &&
      fee.status === "ACTIVE",
  );
}

const detailsIssue = computed(() => {
  if (
    !intakeForm.academicYearId ||
    !intakeForm.code.trim() ||
    !intakeForm.name.trim() ||
    !intakeForm.startsOn ||
    !intakeForm.endsOn
  ) {
    return "Complete the academic year, code, name, and application window before continuing.";
  }
  if (intakeForm.startsOn > intakeForm.endsOn)
    return "The application end date must be on or after its start date.";
  if (!intakeForm.offerAcceptanceDeadline || !intakeForm.commencementDate) {
    return "Set the offer acceptance deadline and commencement date once for this intake.";
  }
  if (intakeForm.registrationDate && intakeForm.registrationDate > intakeForm.commencementDate) {
    return "Registration cannot be after commencement.";
  }
  if (intakeForm.orientationDate && intakeForm.orientationDate > intakeForm.commencementDate) {
    return "Orientation cannot be after commencement.";
  }
  const academicYear = selectedAcademicYear.value;
  if (
    academicYear &&
    (intakeForm.startsOn < academicYear.startDate || intakeForm.endsOn > academicYear.endDate)
  ) {
    return `Keep the application window within ${academicYear.name}: ${formatDate(academicYear.startDate)} to ${formatDate(academicYear.endDate)}.`;
  }
  if (intakeForm.maximumProgrammeChoices < 1 || intakeForm.maximumProgrammeChoices > 20) {
    return "Maximum Programme choices must be between 1 and 20.";
  }
  return "";
});
const eligibilityIssue = computed(() =>
  intakeForm.programmeLevelIds.length
    ? ""
    : "Select at least one Programme Level before continuing.",
);
const routeConfigurationIssue = computed(() => {
  if (openingConfigurationLoading.value)
    return "Admissions route and fee configuration is still loading.";
  if (openingConfigurationError.value) return openingConfigurationError.value;
  if (!coverageTotal.value) return "Select at least one active Programme for this intake.";
  if (unassignedCode.value)
    return `${unassignedCode.value} has no application route. Configure its Programme mapping in Application Types before continuing.`;
  for (const applicationRoute of assignedRoutes.value) {
    if (!applicationRoute.configuration.active && applicationRoute.allCoveredByActive) continue;
    const { configuration } = applicationRoute;
    if (configuration.feePolicyStatus !== "FEE_FREE" && !publishedFee(applicationRoute)) {
      return `${configuration.code} needs an active Finance fee or an authorised fee-free decision in Application Types.`;
    }
    if (configuration.readinessBlockers.length) {
      return `Admissions must resolve ${configuration.code} in Application Types: ${configuration.readinessBlockers.join(". ")}.`;
    }
    if (!configuration.active || !configuration.readyForActivation) {
      return `Admissions must activate ${configuration.code} in Application Types.`;
    }
  }
  return "";
});
const quotaIssue = computed(() => {
  if (loadingQuotas.value) return "Loading planning capacities.";
  if (quotaError.value) return quotaError.value;
  if (!coverageTotal.value) return "Add at least one Programme before configuring capacity.";
  const invalidQuota = [...quotaChanges.value.values()].find(
    (quota) =>
      !Number.isInteger(quota.capacity) ||
      quota.capacity < 0 ||
      !Number.isInteger(quota.reservedCapacity) ||
      quota.reservedCapacity < 0 ||
      quota.reservedCapacity > quota.capacity,
  );
  return invalidQuota
    ? `Enter a valid total and reserved capacity for ${invalidQuota.programmeCode}.`
    : "";
});
const openingIssue = computed(() => {
  if (detailsIssue.value) return detailsIssue.value;
  if (eligibilityIssue.value) return eligibilityIssue.value;
  if (routeConfigurationIssue.value) return routeConfigurationIssue.value;
  if (quotaIssue.value) return quotaIssue.value;
  if (selectedAcademicYear.value?.status !== "OPEN")
    return "Open the selected academic year before opening this intake.";
  if (openingChangeReason.value.trim().length < 10)
    return "Record an opening reason of at least 10 characters for the audit trail.";
  return "";
});
const setupSteps = computed(() => [
  {
    number: 1,
    label: "Intake details",
    description: "Identity and dates",
    complete: !detailsIssue.value,
  },
  {
    number: 2,
    label: "Programme eligibility",
    description: "Catalogue coverage",
    complete: !eligibilityIssue.value,
  },
  {
    number: 3,
    label: "Routes and fees",
    description: "Applicant routes",
    complete: !routeConfigurationIssue.value,
  },
  {
    number: 4,
    label: "Programme quotas",
    description: "Planning and reassignment capacity",
    complete: !quotaIssue.value,
  },
  {
    number: 5,
    label: "Review and open",
    description: "Audit and publish",
    complete: !openingIssue.value,
  },
]);
const assignedRoutes = computed(() => intakeRouteSetups.value);
const planningCapacity = computed(() =>
  [...quotaChanges.value.values()].reduce(
    (total, quota) => total + (quota.capacity || 0) - quota.initialCapacity,
    initialCapacity.value,
  ),
);
const currentStepIssue = computed(() => {
  if (setupStep.value === 1) return detailsIssue.value;
  if (setupStep.value === 2) return eligibilityIssue.value;
  if (setupStep.value === 3) return routeConfigurationIssue.value;
  if (setupStep.value === 4) return quotaIssue.value;
  return openingIssue.value;
});

function selection() {
  return {
    programmeLevelIds: [...intakeForm.programmeLevelIds],
    programmeIds: [...intakeForm.programmeIds],
  };
}
let coverageGeneration = 0;
let quotaGeneration = 0;
watch(
  () => JSON.stringify(selection()),
  () => {
    coverageGeneration++;
    quotaGeneration++;
    coverageTotal.value = 0;
    initialCapacity.value = 0;
    quotaPage.value = 0;
    quotaSearch.value = "";
    programmeQuotaSetups.value = [];
    intakeRouteSetups.value = [];
    for (const [id, row] of quotaChanges.value) {
      if (
        !intakeForm.programmeLevelIds.includes(row.programmeLevelId) ||
        (intakeForm.programmeIds.length && !intakeForm.programmeIds.includes(id))
      )
        quotaChanges.value.delete(id);
    }
  },
);
watch(setupStep, (step) => {
  if (step === 3) void loadAdmissionsOpeningConfiguration();
  if (step === 4) void loadQuotas(quotaPage.value);
});
watch(quotaSearch, (_, __, onCleanup) => {
  if (setupStep.value !== 4) return;
  quotaGeneration++;
  const timer = setTimeout(() => void loadQuotas(0), 250);
  onCleanup(() => clearTimeout(timer));
});
function trackQuota(quota: EditableQuota) {
  if (quota.capacity === quota.initialCapacity && quota.reservedCapacity === quota.initialReserved)
    quotaChanges.value.delete(quota.programmeId);
  else quotaChanges.value.set(quota.programmeId, quota);
}

onMounted(loadWorkspace);

function routeProgrammes(applicationRoute: IntakeRouteSetup) {
  return applicationRoute.programmes;
}

async function loadWorkspace() {
  loadingWorkspace.value = true;
  workspaceError.value = "";
  try {
    if (isNewIntake.value) {
      const year = async (params: Record<string, string>) =>
        (
          await requestRegisterPage<AcademicYearSummary>(
            api,
            "academicYears",
            { size: 1, ...params },
            true,
          )
        ).items[0];
      selectedAcademicYear.value =
        (await year({ status: "OPEN" })) ?? (await year({ excludeStatus: "ARCHIVED" })) ?? null;
      Object.assign(intakeForm, {
        id: null,
        status: "DRAFT",
        academicYearId: selectedAcademicYear.value?.id ?? "",
        code: "",
        name: "",
        startsOn: "",
        endsOn: "",
        offerAcceptanceDeadline: "",
        registrationDate: "",
        orientationDate: "",
        commencementDate: "",
        maximumProgrammeChoices: 3,
        programmeLevelIds: [],
        programmeIds: [],
        expectedVersion: 0,
      });
    } else {
      const existingIntake = (
        await requestRegisterPage<IntakeSummary>(api, "intakes", {
          size: 1,
          id: routeIntakeId.value,
        })
      ).items[0];
      if (!existingIntake)
        throw new Error("The selected intake no longer exists or is unavailable.");
      if (existingIntake.status !== "DRAFT") {
        throw new Error(
          "Only draft intakes use this setup workspace. Return to the calendar to correct an open or closed intake.",
        );
      }
      selectedAcademicYear.value =
        (
          await requestRegisterPage<AcademicYearSummary>(
            api,
            "academicYears",
            { size: 1, id: existingIntake.academicYearId },
            true,
          )
        ).items[0] ?? null;
      selectedProgrammeLevels.value = existingIntake.programmeLevels;
      selectedProgrammes.value = existingIntake.specificProgrammes;
      Object.assign(intakeForm, {
        id: existingIntake.id,
        status: existingIntake.status,
        academicYearId: existingIntake.academicYearId,
        code: existingIntake.code,
        name: existingIntake.name,
        startsOn: existingIntake.startsOn,
        endsOn: existingIntake.endsOn,
        offerAcceptanceDeadline: existingIntake.offerAcceptanceDeadline?.slice(0, 10) ?? "",
        registrationDate: existingIntake.registrationDate ?? "",
        orientationDate: existingIntake.orientationDate ?? "",
        commencementDate: existingIntake.commencementDate ?? "",
        maximumProgrammeChoices: existingIntake.maximumProgrammeChoices,
        programmeLevelIds: existingIntake.programmeLevels.map((level) => level.id),
        programmeIds: existingIntake.specificProgrammes.map((programme) => programme.id),
        expectedVersion: existingIntake.version,
      });
    }
  } catch (error) {
    workspaceError.value = api.errorMessage(
      error,
      "The intake setup workspace could not be loaded.",
    );
  } finally {
    loadingWorkspace.value = false;
  }
}

async function loadAdmissionsOpeningConfiguration() {
  const generation = ++coverageGeneration;
  openingConfigurationLoading.value = true;
  openingConfigurationError.value = "";
  try {
    const coverage = await api.request<{
      total: number;
      unassignedCode: string | null;
      capacity: number;
      routes: IntakeRouteSetup[];
    }>("/api/admissions/intakes/coverage", {
      method: "POST",
      body: { ...selection(), intakeId: intakeForm.id },
    });
    if (generation !== coverageGeneration) return;
    const linkedFees = await registerRecordsById<ApplicationFeeStructureOption>(
      api,
      "/api/admissions/application-fee-structures",
      coverage.routes.map((route) => route.applicationType.financeFeeStructureId),
    );
    if (generation !== coverageGeneration) return;
    coverageTotal.value = coverage.total;
    unassignedCode.value = coverage.unassignedCode;
    initialCapacity.value = coverage.capacity;
    intakeRouteSetups.value = coverage.routes;
    applicationFeeStructures.value = linkedFees;
  } catch (error) {
    if (generation === coverageGeneration)
      openingConfigurationError.value = api.errorMessage(
        error,
        "Admissions route and fee configuration could not be loaded.",
      );
  } finally {
    if (generation === coverageGeneration) openingConfigurationLoading.value = false;
  }
}
async function loadQuotas(page: number) {
  const generation = ++quotaGeneration;
  loadingQuotas.value = true;
  quotaError.value = "";
  try {
    const programmePage = await api.request<{
      items: IntakeProgrammeSummary[];
      totalElements: number;
    }>("/api/academic/lookups/intake-programmes", {
      method: "POST",
      body: { ...selection(), page, size: quotaPageSize, search: quotaSearch.value.trim() },
    });
    if (generation !== quotaGeneration) return;
    const ids = programmePage.items.map((row) => row.id);
    const saved =
      intakeForm.id && ids.length
        ? await api.request<ProgrammeQuotaSetup[]>(
            `/api/admissions/intakes/${intakeForm.id}/programme-quotas?programmeIds=${ids.join(",")}`,
          )
        : [];
    if (generation !== quotaGeneration) return;
    const byId = new Map(
      saved.filter((row) => row.quotaTypeCode === "GENERAL").map((row) => [row.programmeId, row]),
    );
    programmeQuotaSetups.value = programmePage.items.map((programme) => {
      const prior = byId.get(programme.id);
      return (
        quotaChanges.value.get(programme.id) ?? {
          id: prior?.id ?? null,
          programmeId: programme.id,
          programmeLevelId: programme.programmeLevelId,
          programmeCode: programme.code,
          programmeName: programme.name,
          quotaTypeCode: "GENERAL",
          capacity: prior?.capacity ?? 0,
          reservedCapacity: prior?.reservedCapacity ?? 0,
          initialCapacity: prior?.capacity ?? 0,
          initialReserved: prior?.reservedCapacity ?? 0,
          version: prior?.version ?? 0,
        }
      );
    });
    quotaPage.value = page;
    quotaTotal.value = programmePage.totalElements;
  } catch (error) {
    if (generation === quotaGeneration)
      quotaError.value = api.errorMessage(error, "Programme quotas could not be loaded.");
  } finally {
    if (generation === quotaGeneration) loadingQuotas.value = false;
  }
}

function goToStep(stepNumber: number) {
  if (stepNumber <= setupStep.value) setupStep.value = stepNumber as 1 | 2 | 3 | 4 | 5;
}

function continueSetup() {
  if (currentStepIssue.value || setupStep.value === 5) return;
  setupStep.value = (setupStep.value + 1) as 2 | 3 | 4 | 5;
}

async function configureProgrammeQuotas(intakeId: string) {
  if (!canEditCapacity.value) return;
  const changed = [...quotaChanges.value.values()];
  if (!changed.length) return;
  const stored = await api.request<ProgrammeQuotaSetup[]>(
    `/api/admissions/intakes/${intakeId}/programme-quotas`,
    {
      method: "PATCH",
      body: {
        quotas: changed.map((quota) => ({
          programmeId: quota.programmeId,
          programmeCode: quota.programmeCode,
          programmeName: quota.programmeName,
          quotaTypeCode: "GENERAL",
          capacity: quota.capacity,
          reservedCapacity: quota.reservedCapacity,
          expectedVersion: quota.version,
        })),
        changeReason: openingChangeReason.value.trim(),
      },
    },
  );
  initialCapacity.value = planningCapacity.value;
  for (const saved of stored) {
    const edited = quotaChanges.value.get(saved.programmeId);
    if (edited)
      Object.assign(edited, {
        version: saved.version,
        initialCapacity: saved.capacity,
        initialReserved: saved.reservedCapacity,
      });
  }
  quotaChanges.value.clear();
}

async function saveIntake(openAfterSave: boolean) {
  const values = {
    academicYearId: intakeForm.academicYearId,
    code: intakeForm.code,
    name: intakeForm.name,
    startsOn: intakeForm.startsOn,
    endsOn: intakeForm.endsOn,
    offerAcceptanceDeadline: `${intakeForm.offerAcceptanceDeadline}T21:59:59Z`,
    registrationDate: intakeForm.registrationDate || null,
    orientationDate: intakeForm.orientationDate || null,
    commencementDate: intakeForm.commencementDate,
    maximumProgrammeChoices: intakeForm.maximumProgrammeChoices,
    programmeLevelIds: intakeForm.programmeLevelIds,
    programmeIds: intakeForm.programmeIds,
  };
  const updatingExistingIntake = Boolean(intakeForm.id);
  saving.value = true;
  try {
    let savedIntake = await api.request<IntakeSummary>(
      intakeForm.id ? `/api/academic/intakes/${intakeForm.id}` : "/api/academic/intakes",
      {
        method: intakeForm.id ? "PUT" : "POST",
        body: intakeForm.id
          ? {
              ...values,
              changeReason: openingChangeReason.value.trim(),
              expectedVersion: intakeForm.expectedVersion,
            }
          : values,
      },
    );
    Object.assign(intakeForm, {
      id: savedIntake.id,
      status: savedIntake.status,
      expectedVersion: savedIntake.version,
    });
    await configureProgrammeQuotas(savedIntake.id);
    if (openAfterSave) {
      savedIntake = await api.request<IntakeSummary>(
        `/api/academic/intakes/${savedIntake.id}/open`,
        {
          method: "POST",
          body: { expectedVersion: savedIntake.version },
        },
      );
    }

    toast.add({
      title: openAfterSave
        ? `${savedIntake.name} configured and opened`
        : `Intake ${updatingExistingIntake ? "updated" : "saved as draft"}`,
      color: "success",
      icon: openAfterSave ? "i-lucide-door-open" : "i-lucide-save",
    });
    await navigateTo("/operations/academic-calendar");
  } catch (error) {
    await showError(
      openAfterSave
        ? "Admissions opening could not be completed"
        : `Intake could not be ${updatingExistingIntake ? "updated" : "created"}`,
      `${api.errorMessage(error)}${intakeForm.id ? " The intake remains saved as a draft so you can correct the issue and retry." : ""}`,
    );
  } finally {
    saving.value = false;
  }
}

function formatDate(value: string) {
  if (!value) return "Not set";
  return new Intl.DateTimeFormat("en-ZW", {
    day: "2-digit",
    month: "short",
    year: "numeric",
  }).format(new Date(`${value}T00:00:00`));
}
</script>

<template>
  <UDashboardPanel data-testid="intake-setup-workspace">
    <template #header>
      <UDashboardNavbar title="Intake setup">
        <template #leading><UDashboardSidebarCollapse /></template>
        <template #right>
          <UButton
            label="Return to calendar"
            icon="i-lucide-arrow-left"
            color="neutral"
            variant="outline"
            to="/operations/academic-calendar"
          />
        </template>
      </UDashboardNavbar>
      <UDashboardToolbar>
        <template #left>
          <span class="text-sm text-muted"
            >Academic calendar / Intakes /
            {{ isNewIntake ? "New intake" : intakeForm.code || "Draft intake" }}</span
          >
        </template>
      </UDashboardToolbar>
    </template>

    <template #body>
      <div v-if="loadingWorkspace" class="flex min-h-[32rem] items-center justify-center">
        <div class="text-center">
          <UIcon name="i-lucide-loader-circle" class="mx-auto size-8 animate-spin text-primary" />
          <p class="mt-3 text-sm text-muted">Loading intake configuration…</p>
        </div>
      </div>

      <div v-else-if="workspaceError" class="mx-auto max-w-4xl p-6 lg:p-10">
        <UAlert
          color="error"
          variant="soft"
          icon="i-lucide-circle-alert"
          title="Intake setup unavailable"
          :description="workspaceError"
        />
        <UButton
          label="Return to academic calendar"
          icon="i-lucide-arrow-left"
          class="mt-4"
          to="/operations/academic-calendar"
        />
      </div>

      <div v-else class="min-h-full pb-28">
        <div class="space-y-4">
          <EmhareWorkspaceSummary
            :title="intakeForm.id ? `Complete ${intakeForm.name}` : 'Create and open an intake'"
            :metrics="[
              { label: 'Current stage', value: `${setupStep} of 5` },
              { label: 'Draft', value: intakeForm.id ? 'Saved' : 'Not saved' },
            ]"
          />

          <div class="grid gap-4 xl:grid-cols-[16rem_minmax(0,1fr)] xl:items-start">
            <aside class="xl:sticky xl:top-6">
              <nav aria-label="Intake setup progress" class="emhare-panel overflow-hidden">
                <div class="border-b border-muted bg-elevated px-5 py-4">
                  <p class="text-xs font-bold uppercase tracking-[0.16em] text-primary">
                    Opening sequence
                  </p>
                  <p class="mt-1 text-sm text-muted">Complete each stage in order.</p>
                </div>
                <ol class="flex overflow-x-auto p-2 xl:block xl:overflow-visible">
                  <li v-for="step in setupSteps" :key="step.number" class="min-w-48 xl:min-w-0">
                    <button
                      type="button"
                      class="group flex w-full items-center gap-3 rounded-lg px-3 py-3 text-left transition-colors"
                      :class="
                        step.number === setupStep
                          ? 'bg-primary text-white'
                          : 'text-muted hover:bg-elevated hover:text-highlighted'
                      "
                      :disabled="step.number > setupStep"
                      @click="goToStep(step.number)"
                    >
                      <span
                        class="flex size-9 shrink-0 items-center justify-center rounded-full border text-sm font-bold"
                        :class="
                          step.number === setupStep
                            ? 'border-white/30 bg-white/15'
                            : step.complete
                              ? 'border-primary/30 bg-primary/10 text-primary'
                              : 'border-muted bg-default'
                        "
                      >
                        <UIcon
                          v-if="step.complete && step.number < setupStep"
                          name="i-lucide-check"
                          class="size-4"
                        />
                        <span v-else>{{ step.number }}</span>
                      </span>
                      <span class="min-w-0">
                        <span class="block text-sm font-semibold">{{ step.label }}</span>
                        <span
                          class="mt-0.5 block text-xs"
                          :class="step.number === setupStep ? 'text-white/70' : 'text-muted'"
                          >{{ step.description }}</span
                        >
                      </span>
                    </button>
                  </li>
                </ol>
              </nav>

              <div
                class="mt-4 hidden rounded-xl border border-muted bg-default p-5 shadow-sm xl:block"
              >
                <p class="text-xs font-bold uppercase tracking-[0.14em] text-muted">
                  Opening scope
                </p>
                <dl class="mt-3 space-y-3 text-sm">
                  <div class="flex justify-between gap-3">
                    <dt class="text-muted">Programmes</dt>
                    <dd class="font-semibold text-highlighted">
                      {{ coverageTotal }}
                    </dd>
                  </div>
                  <div class="flex justify-between gap-3">
                    <dt class="text-muted">Routes</dt>
                    <dd class="font-semibold text-highlighted">{{ assignedRoutes.length }}</dd>
                  </div>
                  <div class="flex justify-between gap-3">
                    <dt class="text-muted">Capacity</dt>
                    <dd class="font-semibold text-highlighted">{{ planningCapacity }}</dd>
                  </div>
                </dl>
              </div>
            </aside>

            <main class="emhare-panel min-w-0 overflow-hidden">
              <div class="border-b border-muted px-5 py-5 sm:px-7 lg:px-9">
                <div class="flex flex-wrap items-start justify-between gap-4">
                  <div>
                    <p class="text-xs font-bold uppercase tracking-[0.18em] text-primary">
                      Step {{ setupStep }} of 5
                    </p>
                    <h2 class="mt-2 text-2xl font-semibold text-highlighted">
                      {{
                        setupStep === 1
                          ? "Define the intake"
                          : setupStep === 2
                            ? "Choose Programme eligibility"
                            : setupStep === 3
                              ? "Confirm routes and application fees"
                              : setupStep === 4
                                ? "Set Programme planning quotas"
                                : "Review and open applications"
                      }}
                    </h2>
                  </div>
                  <UBadge
                    :label="intakeForm.id ? 'Saved draft' : 'Unsaved draft'"
                    color="warning"
                    variant="soft"
                    size="lg"
                  />
                </div>
              </div>

              <form class="min-h-[30rem] px-5 py-6 sm:px-7 lg:px-9 lg:py-8" @submit.prevent>
                <div v-if="setupStep === 1" class="grid max-w-5xl gap-5 md:grid-cols-2">
                  <UFormField
                    label="Academic year"
                    description="The institution-wide year that contains this application window."
                    required
                    class="md:col-span-2"
                  >
                    <EmhareRemoteSelect
                      v-model="intakeForm.academicYearId"
                      resource="academicYears"
                      :params="{ excludeStatus: 'ARCHIVED' }"
                      aria-label="Academic year"
                      class="w-full"
                      @selected="publishedYear"
                    />
                  </UFormField>
                  <UFormField
                    label="Intake code"
                    description="Letters, numbers, hyphens, and underscores only."
                    required
                  >
                    <UInput
                      v-model="intakeForm.code"
                      class="w-full"
                      placeholder="AUG-2027"
                      maxlength="50"
                    />
                  </UFormField>
                  <UFormField label="Applicant-facing name" required>
                    <UInput
                      v-model="intakeForm.name"
                      class="w-full"
                      placeholder="August 2027 Intake"
                    />
                  </UFormField>
                  <UFormField label="Applications open" required
                    ><UInput v-model="intakeForm.startsOn" type="date" class="w-full"
                  /></UFormField>
                  <UFormField label="Applications close" required
                    ><UInput v-model="intakeForm.endsOn" type="date" class="w-full"
                  /></UFormField>
                  <div
                    class="md:col-span-2 mt-2 rounded-xl border border-primary/20 bg-primary/5 p-5"
                  >
                    <div class="mb-4">
                      <p class="text-sm font-semibold text-highlighted">Offer letter dates</p>
                      <p class="mt-1 text-sm text-muted">
                        Each programme uses these dates unless it has an exception. Published
                        letters retain the dates used at generation.
                      </p>
                    </div>
                    <div class="grid gap-4 md:grid-cols-2">
                      <UFormField label="Offer acceptance deadline" required
                        ><UInput
                          v-model="intakeForm.offerAcceptanceDeadline"
                          type="date"
                          class="w-full"
                      /></UFormField>
                      <UFormField label="Commencement date" required
                        ><UInput v-model="intakeForm.commencementDate" type="date" class="w-full"
                      /></UFormField>
                      <UFormField label="Registration date"
                        ><UInput v-model="intakeForm.registrationDate" type="date" class="w-full"
                      /></UFormField>
                      <UFormField label="Orientation date"
                        ><UInput v-model="intakeForm.orientationDate" type="date" class="w-full"
                      /></UFormField>
                    </div>
                  </div>
                  <EmhareProgrammeOfferDates
                    v-if="intakeForm.id"
                    :key="intakeForm.id"
                    :intake-id="intakeForm.id"
                    class="md:col-span-2"
                  />
                  <EmhareChoiceChangePeriod
                    v-if="
                      intakeForm.id &&
                      intakeForm.status !== 'ARCHIVED' &&
                      auth.hasPermission('ADMISSIONS_SETUP_MANAGE')
                    "
                    :key="'choices-' + intakeForm.id"
                    :intake-id="intakeForm.id"
                  />
                  <UFormField
                    label="Maximum Programme choices"
                    description="The most Programmes an applicant may rank."
                    required
                    class="md:col-span-2"
                  >
                    <UInput
                      v-model.number="intakeForm.maximumProgrammeChoices"
                      type="number"
                      min="1"
                      max="20"
                      class="w-full md:max-w-xs"
                    />
                  </UFormField>
                  <UAlert
                    v-if="detailsIssue"
                    color="warning"
                    variant="soft"
                    icon="i-lucide-info"
                    title="Complete this stage"
                    :description="detailsIssue"
                    class="md:col-span-2"
                  />
                </div>

                <div v-else-if="setupStep === 2" class="grid max-w-6xl gap-6 lg:grid-cols-2">
                  <section class="rounded-xl border border-muted p-5 sm:p-6">
                    <p class="text-xs font-bold uppercase tracking-[0.14em] text-primary">
                      1 · Select levels
                    </p>
                    <UFormField
                      label="Programme Levels"
                      description="Choose every applicant level offered in this intake."
                      required
                      class="mt-4"
                    >
                      <EmhareRemoteSelect
                        v-model="intakeForm.programmeLevelIds"
                        resource="programmeLevels"
                        :params="{ status: 'ACTIVE' }"
                        :items="choices(selectedProgrammeLevels)"
                        multiple
                        aria-label="Programme Levels"
                        placeholder="Search and select Programme Levels"
                        class="w-full"
                        @selected="updateLevels"
                      />
                    </UFormField>
                  </section>
                  <section class="rounded-xl border border-muted p-5 sm:p-6">
                    <p class="text-xs font-bold uppercase tracking-[0.14em] text-primary">
                      2 · Refine coverage
                    </p>
                    <UFormField
                      label="Specific Programmes"
                      description="Leave empty to include every active Programme in the selected levels."
                      class="mt-4"
                    >
                      <EmhareProgrammePicker
                        v-model="intakeForm.programmeIds"
                        :params="{
                          status: 'ACTIVE',
                          programmeLevelIds: intakeForm.programmeLevelIds.join(','),
                        }"
                        label="Specific Programmes"
                        :disabled="!intakeForm.programmeLevelIds.length"
                        @selected="updateProgrammes"
                      />
                    </UFormField>
                  </section>
                  <UAlert
                    :color="intakeForm.programmeIds.length ? 'warning' : 'primary'"
                    variant="soft"
                    :icon="
                      intakeForm.programmeIds.length ? 'i-lucide-list-filter' : 'i-lucide-layers-3'
                    "
                    :title="
                      intakeForm.programmeIds.length
                        ? 'Specific Programme whitelist'
                        : 'Programme Level coverage'
                    "
                    :description="
                      intakeForm.programmeIds.length
                        ? `Only the ${intakeForm.programmeIds.length} selected Programme${intakeForm.programmeIds.length === 1 ? '' : 's'} will be available.`
                        : 'Every active Programme in the selected Programme Levels will be available.'
                    "
                    class="lg:col-span-2"
                  />
                  <UAlert
                    v-if="eligibilityIssue"
                    color="warning"
                    variant="soft"
                    icon="i-lucide-info"
                    title="Complete this stage"
                    :description="eligibilityIssue"
                    class="lg:col-span-2"
                  />
                </div>

                <div v-else-if="setupStep === 3" class="space-y-5">
                  <UAlert
                    v-if="openingConfigurationLoading"
                    color="info"
                    variant="soft"
                    icon="i-lucide-loader-circle"
                    title="Loading admissions configuration"
                    description="Checking application routes and active Finance fee structures."
                  />
                  <UAlert
                    v-else-if="openingConfigurationError"
                    color="error"
                    variant="soft"
                    icon="i-lucide-circle-alert"
                    title="Admissions configuration unavailable"
                    :description="openingConfigurationError"
                  />
                  <UButton
                    v-if="openingConfigurationError"
                    label="Retry coverage"
                    @click="loadAdmissionsOpeningConfiguration"
                  />
                  <template v-else-if="!openingConfigurationLoading">
                    <UAlert
                      color="primary"
                      variant="soft"
                      icon="i-lucide-route"
                      title="Confirm route coverage and application fees"
                      description="Programme eligibility was selected in the previous step. Route coverage is managed centrally in Application Types and is shown here for confirmation only."
                    />
                    <div class="grid gap-5 2xl:grid-cols-2">
                      <section
                        v-for="applicationRoute in assignedRoutes"
                        :key="applicationRoute.applicationType.id"
                        class="rounded-xl border border-muted bg-default p-5 sm:p-6"
                      >
                        <div class="mb-5 flex flex-wrap items-start justify-between gap-3">
                          <div>
                            <div class="flex items-center gap-2">
                              <span class="font-mono text-xs font-bold text-primary">{{
                                applicationRoute.applicationType.code
                              }}</span>
                              <EmhareStatusPill
                                :label="
                                  applicationRoute.applicationType.active ? 'ACTIVE' : 'INACTIVE'
                                "
                                :tone="
                                  applicationRoute.applicationType.active ? 'success' : 'warning'
                                "
                              />
                            </div>
                            <h3 class="mt-2 text-lg font-semibold text-highlighted">
                              {{ applicationRoute.applicationType.name }}
                            </h3>
                          </div>
                          <UBadge
                            :label="`${applicationRoute.total} Programme${applicationRoute.total === 1 ? '' : 's'}`"
                            color="primary"
                            variant="soft"
                          />
                        </div>
                        <div class="space-y-4">
                          <div
                            class="rounded-lg border border-muted bg-elevated/60 p-4"
                            data-testid="route-programme-coverage"
                          >
                            <div class="flex flex-wrap items-center justify-between gap-2">
                              <div>
                                <p class="text-sm font-semibold text-highlighted">
                                  Programmes covered in this intake
                                </p>
                                <p class="mt-1 text-xs text-muted">Managed in Application Types</p>
                                <p v-if="applicationRoute.total > 25" class="text-xs text-muted">
                                  Showing 25 of {{ applicationRoute.total }} programmes
                                </p>
                              </div>
                              <UButton
                                label="Open Application Types"
                                icon="i-lucide-external-link"
                                color="neutral"
                                variant="ghost"
                                size="xs"
                                to="/operations/application-types"
                              />
                            </div>
                            <div
                              v-if="routeProgrammes(applicationRoute).length"
                              class="mt-3 flex flex-wrap gap-2"
                            >
                              <UBadge
                                v-for="programme in routeProgrammes(applicationRoute)"
                                :key="programme.id"
                                :label="`${programme.code} · ${programme.name}`"
                                color="neutral"
                                variant="soft"
                              />
                            </div>
                          </div>
                          <dl class="grid gap-3 text-sm">
                            <div>
                              <dt class="text-muted">Published fee policy</dt>
                              <dd>
                                {{
                                  applicationRoute.configuration.feePolicyStatus === "FEE_FREE"
                                    ? "Fee-free route"
                                    : (publishedFee(applicationRoute)?.name ??
                                      "Finance fee required")
                                }}
                              </dd>
                            </div>
                            <div>
                              <dt class="text-muted">Required sections</dt>
                              <dd>
                                {{
                                  applicationRoute.configuration.sections
                                    .filter((section) => section.required)
                                    .map((section) => section.name ?? section.code)
                                    .join(", ")
                                }}
                              </dd>
                            </div>
                            <div>
                              <dt class="text-muted">Required documents</dt>
                              <dd>
                                {{
                                  applicationRoute.configuration.documents
                                    .filter((document) => document.required)
                                    .map((document) => document.name ?? document.code)
                                    .join(", ")
                                }}
                              </dd>
                            </div>
                            <div>
                              <dt class="text-muted">Required references</dt>
                              <dd>
                                {{
                                  applicationRoute.configuration.sections.find(
                                    (section) => section.code === "REFEREES" && section.required,
                                  )?.minimumRecords ?? 0
                                }}
                              </dd>
                            </div>
                          </dl>
                        </div>
                        <UAlert
                          v-if="applicationRoute.configuration.readinessBlockers.length"
                          class="mt-4"
                          color="warning"
                          variant="soft"
                          title="Route setup still has requirements"
                          :description="applicationRoute.configuration.readinessBlockers.join('; ')"
                        />
                      </section>
                    </div>
                    <UAlert
                      v-if="routeConfigurationIssue"
                      color="warning"
                      variant="soft"
                      icon="i-lucide-info"
                      title="Complete this stage"
                      :description="routeConfigurationIssue"
                    />
                  </template>
                </div>

                <div v-else-if="setupStep === 4" class="space-y-5">
                  <UAlert
                    color="info"
                    variant="soft"
                    icon="i-lucide-chart-no-axes-column"
                    title="Planning and reassignment capacity"
                    description="Enter capacity for programmes that can receive automatic reassignments. Leave zero for programmes that should only process original applications."
                  />
                  <UInput
                    v-model="quotaSearch"
                    type="search"
                    placeholder="Search eligible programmes"
                    aria-label="Search eligible programmes"
                  />
                  <UButton v-if="quotaError" label="Retry quotas" @click="loadQuotas(quotaPage)" />
                  <p v-else-if="loadingQuotas" role="status">Loading planning capacities…</p>
                  <p v-else-if="!quotaTotal">No eligible programmes match this search.</p>
                  <section v-else class="overflow-hidden rounded-xl border border-muted bg-default">
                    <div
                      class="hidden grid-cols-[minmax(0,1fr)_12rem_12rem] gap-5 border-b border-muted bg-elevated px-6 py-3 text-xs font-bold uppercase tracking-wider text-muted lg:grid"
                    >
                      <span>Programme</span><span>Total capacity</span
                      ><span>Reserved capacity</span>
                    </div>
                    <div
                      v-for="quota in programmeQuotaSetups"
                      :key="quota.programmeId"
                      class="grid gap-4 border-b border-muted px-5 py-5 last:border-b-0 lg:grid-cols-[minmax(0,1fr)_12rem_12rem] lg:items-center lg:px-6"
                    >
                      <div>
                        <p class="font-mono text-xs font-bold text-primary">
                          {{ quota.programmeCode }}
                        </p>
                        <p class="mt-1 font-medium text-highlighted">{{ quota.programmeName }}</p>
                      </div>
                      <UFormField label="Total capacity" class="lg:[&>label]:sr-only">
                        <UInput
                          v-model.number="quota.capacity"
                          @update:model-value="trackQuota(quota)"
                          :disabled="!canEditCapacity"
                          type="number"
                          min="0"
                          :aria-label="`${quota.programmeCode} total capacity`"
                          class="w-full"
                        />
                      </UFormField>
                      <UFormField
                        label="Reserved capacity"
                        description="Included in total"
                        class="lg:[&>label]:sr-only"
                      >
                        <UInput
                          v-model.number="quota.reservedCapacity"
                          @update:model-value="trackQuota(quota)"
                          :disabled="!canEditCapacity"
                          type="number"
                          min="0"
                          :max="quota.capacity || undefined"
                          :aria-label="`${quota.programmeCode} reserved capacity`"
                          class="w-full"
                        />
                      </UFormField>
                    </div>
                  </section>
                  <div
                    v-if="quotaTotal > quotaPageSize"
                    class="flex items-center justify-end gap-2"
                  >
                    <span class="text-sm"
                      >{{ quotaPage * quotaPageSize + 1 }}–{{
                        quotaPage * quotaPageSize + programmeQuotaSetups.length
                      }}
                      of {{ quotaTotal }}</span
                    >
                    <UButton
                      label="Previous programmes"
                      :disabled="loadingQuotas || quotaPage === 0"
                      variant="outline"
                      @click="loadQuotas(quotaPage - 1)"
                    />
                    <UButton
                      label="Next programmes"
                      :disabled="loadingQuotas || (quotaPage + 1) * quotaPageSize >= quotaTotal"
                      variant="outline"
                      @click="loadQuotas(quotaPage + 1)"
                    />
                  </div>
                  <UAlert
                    v-if="quotaIssue"
                    color="warning"
                    variant="soft"
                    icon="i-lucide-info"
                    title="Complete this stage"
                    :description="quotaIssue"
                  />
                </div>

                <div
                  v-else
                  class="grid gap-6 2xl:grid-cols-[minmax(0,1.35fr)_minmax(22rem,0.65fr)]"
                >
                  <section class="overflow-hidden rounded-xl border border-muted bg-default">
                    <div class="border-b border-muted bg-elevated px-5 py-4 sm:px-6">
                      <p class="text-xs font-bold uppercase tracking-[0.14em] text-primary">
                        Opening summary
                      </p>
                      <h3 class="mt-1 text-xl font-semibold text-highlighted">
                        {{ intakeForm.name }}
                      </h3>
                      <p class="text-sm text-muted">
                        {{ intakeForm.code }} · {{ selectedAcademicYear?.name }}
                      </p>
                    </div>
                    <dl
                      class="grid divide-y divide-muted text-sm sm:grid-cols-2 sm:divide-x sm:divide-y-0"
                    >
                      <div class="p-5 sm:p-6">
                        <dt class="text-xs font-bold uppercase tracking-wider text-muted">
                          Application window
                        </dt>
                        <dd class="mt-2 font-semibold text-highlighted">
                          {{ formatDate(intakeForm.startsOn) }} –
                          {{ formatDate(intakeForm.endsOn) }}
                        </dd>
                      </div>
                      <div class="p-5 sm:p-6">
                        <dt class="text-xs font-bold uppercase tracking-wider text-muted">
                          Applicant choices
                        </dt>
                        <dd class="mt-2 font-semibold text-highlighted">
                          Up to {{ intakeForm.maximumProgrammeChoices }} Programmes
                        </dd>
                      </div>
                    </dl>
                    <div class="grid gap-5 border-t border-muted p-5 sm:grid-cols-3 sm:p-6">
                      <div>
                        <p class="text-3xl font-semibold text-highlighted">
                          {{ coverageTotal }}
                        </p>
                        <p class="mt-1 text-sm text-muted">Programmes</p>
                      </div>
                      <div>
                        <p class="text-3xl font-semibold text-highlighted">
                          {{ assignedRoutes.length }}
                        </p>
                        <p class="mt-1 text-sm text-muted">Application routes</p>
                      </div>
                      <div>
                        <p class="text-3xl font-semibold text-highlighted">
                          {{ planningCapacity }}
                        </p>
                        <p class="mt-1 text-sm text-muted">Planned places</p>
                      </div>
                    </div>
                    <div class="border-t border-muted p-5 sm:p-6">
                      <p class="text-xs font-bold uppercase tracking-wider text-muted">
                        Programme Levels
                      </p>
                      <div class="mt-3 flex flex-wrap gap-2">
                        <UBadge
                          v-for="level in selectedProgrammeLevels"
                          :key="level.id"
                          :label="level.name"
                          color="neutral"
                          variant="soft"
                        />
                      </div>
                      <p class="mt-5 text-xs font-bold uppercase tracking-wider text-muted">
                        Routes opening
                      </p>
                      <div class="mt-3 flex flex-wrap gap-2">
                        <UBadge
                          v-for="applicationRoute in assignedRoutes"
                          :key="applicationRoute.applicationType.id"
                          :label="applicationRoute.applicationType.code"
                          color="primary"
                          variant="soft"
                        />
                      </div>
                    </div>
                  </section>

                  <section class="rounded-xl border border-muted bg-elevated p-5 sm:p-6">
                    <p class="text-xs font-bold uppercase tracking-[0.14em] text-primary">
                      Final governance check
                    </p>
                    <h3 class="mt-2 text-xl font-semibold text-highlighted">
                      Record why this intake is ready
                    </h3>
                    <p class="mt-2 text-sm leading-6 text-muted">
                      The intake and its capacity changes retain this reason.
                    </p>
                    <UFormField label="Opening reason" required class="mt-5">
                      <UTextarea
                        v-model="openingChangeReason"
                        class="w-full"
                        :rows="6"
                        minlength="10"
                        maxlength="1000"
                        placeholder="Explain why this admissions intake is ready to open."
                      />
                    </UFormField>
                    <UAlert
                      class="mt-5"
                      :color="openingIssue ? 'warning' : 'success'"
                      variant="soft"
                      :icon="openingIssue ? 'i-lucide-circle-alert' : 'i-lucide-badge-check'"
                      :title="
                        openingIssue
                          ? 'Opening requirement outstanding'
                          : 'Ready to open applications'
                      "
                      :description="
                        openingIssue ||
                        'The intake, application route coverage, fees, and planning quotas will be confirmed before applications open.'
                      "
                    />
                  </section>
                </div>
              </form>

              <footer
                data-testid="intake-wizard-actions"
                class="fixed bottom-4 left-1/2 z-40 flex w-[min(calc(100vw-2rem),56rem)] -translate-x-1/2 flex-wrap items-center justify-between gap-3 rounded-xl border border-muted bg-default/95 px-4 py-3 shadow-xl backdrop-blur sm:px-5"
              >
                <UButton
                  label="Cancel"
                  color="neutral"
                  variant="ghost"
                  to="/operations/academic-calendar"
                />
                <div class="ml-auto flex flex-wrap items-center gap-2">
                  <UButton
                    v-if="setupStep > 1"
                    label="Back"
                    icon="i-lucide-arrow-left"
                    color="neutral"
                    variant="outline"
                    @click="setupStep = (setupStep - 1) as 1 | 2 | 3 | 4"
                  />
                  <EmhareGuidedActionButton
                    v-if="setupStep < 5"
                    :label="
                      setupStep === 1
                        ? 'Continue to eligibility'
                        : setupStep === 2
                          ? 'Continue to routes and fees'
                          : setupStep === 3
                            ? 'Continue to Programme quotas'
                            : 'Review admissions opening'
                    "
                    trailing-icon="i-lucide-arrow-right"
                    guidance-title="Complete this stage before continuing"
                    :guidance-instructions="currentStepIssue ? [currentStepIssue] : []"
                    :guidance-action-label="
                      setupStep === 3 && routeConfigurationIssue.includes('Application Types')
                        ? 'Open Application Types'
                        : undefined
                    "
                    @guidance-action="navigateTo('/operations/application-types')"
                    @click="continueSetup"
                  />
                  <template v-else>
                    <UButton
                      label="Save draft"
                      icon="i-lucide-save"
                      color="neutral"
                      variant="outline"
                      :loading="saving"
                      @click="saveIntake(false)"
                    />
                    <UButton
                      :label="intakeForm.id ? 'Save and open intake' : 'Create and open intake'"
                      icon="i-lucide-door-open"
                      :loading="saving"
                      :disabled="Boolean(openingIssue)"
                      @click="saveIntake(true)"
                    />
                  </template>
                </div>
              </footer>
            </main>
          </div>
        </div>
      </div>
    </template>
  </UDashboardPanel>
</template>
