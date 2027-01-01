<script setup lang="ts">
import EmhareRowAction from "@emhare/portal-shell/components/actions/EmhareRowAction.vue";
import { columnParameters, type ColumnQuery } from "@emhare/portal-shell/utils/table-records";
import { registerRecordsById, requestRegisterPage } from "@emhare/portal-shell/utils/register-page";
import EmhareRemoteSelect from "@emhare/portal-shell/components/forms/EmhareRemoteSelect.vue";

import type {
  AdmissionsApplicationTypeSummary,
  AdmissionRequirementSetSummary,
} from "@emhare/portal-shell/types/admissions";

definePageMeta({ layout: "dashboard" });

type QualificationLevel = "O_LEVEL" | "A_LEVEL" | "DIPLOMA" | "DEGREE" | "PROFESSIONAL" | "OTHER";
type QualificationRequirementItem = {
  qualificationLevel: QualificationLevel;
  minimumCount: number;
  minimumTotalPoints: number | null;
  minimumDurationMonths: number | null;
  sortOrder: number;
};
type QualificationRequirementGroup = {
  code: string;
  name: string;
  minimumSatisfiedItems: number;
  sortOrder: number;
  items: QualificationRequirementItem[];
};
type SubjectRequirement = {
  level: "O_LEVEL" | "A_LEVEL";
  subjectId: string;
  subjectGroupCode: string;
  requirementType: "COMPULSORY" | "ONE_OF" | "ANY_OF" | "EXCLUDED" | "WEIGHTED";
  minimumGrade: string;
  minimumPoints: number | null;
  minimumCount: number | null;
  weight: number | null;
  sortOrder: number;
};
type ProgrammeRequirementSet = AdmissionRequirementSetSummary & {
  qualificationGroups?: Array<QualificationRequirementGroup & { id?: string }>;
};

const api = useEmhareApi();
const auth = useEmhareAuth();
const route = useRoute();
const toast = useToast();
const { confirmAction, showError } = useEmhareConfirm();
const academicSetup = useAcademicSetup();
const academicYearId = ref("ALL");

const applicationTypes = ref<AdmissionsApplicationTypeSummary[]>([]);
const requirementSets = ref<ProgrammeRequirementSet[]>([]);
const page = ref(1);
const pageSize = ref(25);
const search = ref("");
const status = ref("ALL");
const columnsQuery = ref<ColumnQuery>({});
const displayOnly = { enableSorting: false, enableColumnFilter: false };
const optionalColumn = { ...displayOnly, hidden: true };
const columns = [
  { accessorKey: "programme", header: "Programme" },
  { accessorKey: "applicationType", header: "Application type" },
  { accessorKey: "intake", header: "Intake", ...displayOnly },
  { accessorKey: "versionCode", header: "Version" },
  { accessorKey: "effectiveFrom", header: "Effective from" },
  { accessorKey: "effectiveTo", header: "Effective to", hidden: true },
  { accessorKey: "minimumTotalPoints", header: "Min. points" },
  { accessorKey: "maleCutoffPoints", header: "Male cutoff", ...optionalColumn },
  { accessorKey: "femaleCutoffPoints", header: "Female cutoff", ...optionalColumn },
  { accessorKey: "requiresEnglish", header: "English required", ...optionalColumn },
  { accessorKey: "requiresMathematics", header: "Mathematics required", ...optionalColumn },
  { accessorKey: "requiresScience", header: "Science required", ...optionalColumn },
  {
    accessorKey: "requiresMathematicsOrScience",
    header: "Mathematics or Science",
    ...optionalColumn,
  },
  { accessorKey: "subjectRequirements", header: "Subject rules", ...optionalColumn },
  { accessorKey: "qualificationGroups", header: "Alternative groups", ...optionalColumn },
  { accessorKey: "status", header: "Status", enableColumnFilter: false },
  { id: "actions", header: "Actions" },
];
const total = ref(0);
const sourceProgramme = ref("");
const selectedSource = ref<ProgrammeRequirementSet>();
let revision = 0;
const loading = ref(false);
const saving = ref(false);
const activeRequirementSetId = ref<string | null>(null);
const loadError = ref("");
const creating = ref(false);

const requirementForm = reactive({
  criteriaSourceId: "",
  programmeId: "",
  applicationTypeId: "",
  intakeId: "",
  allIntakes: true,
  versionCode: "",
  effectiveFrom: new Date().toISOString().slice(0, 10),
  effectiveTo: "",
  minimumTotalPoints: null as number | null,
  maleCutoffPoints: null as number | null,
  femaleCutoffPoints: null as number | null,
  requiresMathematicsOrScience: false,
  requiresEnglish: true,
  requiresMathematics: true,
  requiresScience: false,
  subjectRequirements: [] as SubjectRequirement[],
  qualificationGroups: [] as QualificationRequirementGroup[],
});

const canManageRequirements = computed(() => auth.hasPermission("ADMISSIONS_SETUP_MANAGE"));
const programmes = computed(() =>
  (academicSetup.overview.value?.programmes ?? []).filter(
    (programme) => programme.status === "ACTIVE",
  ),
);
const programmeItems = computed(() =>
  programmes.value.map((programme) => ({
    label: `${programme.code} · ${programme.name}`,
    value: programme.id,
  })),
);
const applicationTypeItems = computed(() =>
  applicationTypes.value
    .filter((applicationType) => applicationType.active)
    .map((applicationType) => ({
      label: `${applicationType.code} · ${applicationType.name}`,
      value: applicationType.id,
    })),
);

const qualificationLevelItems = [
  { label: "O Level", value: "O_LEVEL" },
  { label: "A Level", value: "A_LEVEL" },
  { label: "Diploma", value: "DIPLOMA" },
  { label: "Degree", value: "DEGREE" },
  { label: "Professional qualification", value: "PROFESSIONAL" },
  { label: "Other qualification", value: "OTHER" },
];
const subjectRequirementTypeItems = [
  { label: "Compulsory", value: "COMPULSORY" },
  { label: "One of group", value: "ONE_OF" },
  { label: "Any of group", value: "ANY_OF" },
  { label: "Excluded", value: "EXCLUDED" },
  { label: "Weighted", value: "WEIGHTED" },
];
const selectedOwner = computed(
  () => programmes.value.find((p) => p.id === requirementForm.programmeId)?.owningAcademicUnitId,
);
const formGuidance = computed(() => [
  ...(requirementForm.criteriaSourceId &&
  !sourceVersions.value.some((item) => item.value === requirementForm.criteriaSourceId)
    ? ["Choose a source from this programme’s unit and application route, or start a fresh draft."]
    : []),
  ...(!requirementForm.programmeId ? ["Select the Programme these requirements govern."] : []),
  ...(!requirementForm.applicationTypeId ? ["Select the application type."] : []),
  ...(!requirementForm.allIntakes && !requirementForm.intakeId
    ? ["Select an intake or apply the requirement to all intakes."]
    : []),
  ...(!requirementForm.versionCode.trim() ? ["Enter a version code."] : []),
  ...(!requirementForm.effectiveFrom ? ["Select the effective-from date."] : []),
  ...requirementForm.subjectRequirements.flatMap((requirement, index) => [
    ...(requirement.requirementType === "WEIGHTED" &&
    (requirement.weight == null || requirement.weight < 0)
      ? [`Enter the reporting weight for subject rule ${index + 1}.`]
      : []),
    ...(!requirement.subjectId && !requirement.subjectGroupCode.trim()
      ? [`Select a subject or enter a subject group for requirement ${index + 1}.`]
      : []),
    ...(["ONE_OF", "ANY_OF"].includes(requirement.requirementType) &&
    !requirement.subjectGroupCode.trim()
      ? [`Enter a group code for subject requirement ${index + 1}.`]
      : []),
  ]),
  ...requirementForm.qualificationGroups.flatMap((group, groupIndex) => [
    ...(!group.code.trim() ? [`Enter a code for qualification group ${groupIndex + 1}.`] : []),
    ...(!group.name.trim() ? [`Enter a name for qualification group ${groupIndex + 1}.`] : []),
    ...(!group.items.length
      ? [`Add at least one route to qualification group ${groupIndex + 1}.`]
      : []),
    ...(group.minimumSatisfiedItems > group.items.length
      ? [`Reduce the minimum routes for qualification group ${groupIndex + 1}.`]
      : []),
  ]),
]);

onMounted(async () => {
  await loadRequirements();
  openRequestedCreation();
});
const scope = [academicYearId, status, pageSize, columnsQuery];
watch(
  scope,
  () => {
    page.value = 1;
  },
  { flush: "sync" },
);
watch([...scope, page], () => void loadRequirements());
let searchTimer: ReturnType<typeof setTimeout>;
watch(search, () => {
  clearTimeout(searchTimer);
  searchTimer = setTimeout(reloadFromFirstPage, 300);
});
onBeforeUnmount(() => clearTimeout(searchTimer));

async function reloadFromFirstPage() {
  if (page.value === 1) await loadRequirements();
  else page.value = 1;
}

function openRequestedCreation() {
  if (queryValue(route.query.create) === "1") startCreation();
}

async function loadRequirements() {
  const ticket = ++revision;
  loading.value = true;
  loadError.value = "";
  try {
    const response = await requestRegisterPage<ProgrammeRequirementSet>(
      api,
      "/api/admissions/registers/requirementSets",
      {
        page: page.value - 1,
        size: pageSize.value,
        search: search.value.trim(),
        status: status.value === "ALL" ? undefined : status.value,
        academicYearId: academicYearId.value === "ALL" ? undefined : academicYearId.value,
        ...columnParameters(columnsQuery.value),
      },
    );
    if (ticket !== revision) return;
    const rows = response.items;
    const [types] = await Promise.all([
      registerRecordsById<AdmissionsApplicationTypeSummary>(api, "applicationTypes", [
        queryValue(route.query.applicationTypeId),
        ...rows.map((row) => row.applicationTypeId),
      ]),
      academicSetup.ensureOverview({
        programmes: [queryValue(route.query.programmeId), ...rows.map((row) => row.programmeId)],
        intakes: rows.map((row) => row.intakeId),
      }),
    ]);
    if (ticket !== revision) return;
    applicationTypes.value = types;
    requirementSets.value = rows;
    total.value = response.totalElements;
  } catch (error) {
    if (ticket !== revision) return;
    requirementSets.value = [];
    total.value = 0;
    loadError.value = api.errorMessage(error, "Programme requirements could not be loaded.");
  } finally {
    if (ticket === revision) loading.value = false;
  }
}

function queryValue(value: string | null | Array<string | null> | undefined) {
  return Array.isArray(value) ? (value.find((item) => Boolean(item)) ?? "") : (value ?? "");
}

function startCreation() {
  const requestedIntakeId = queryValue(route.query.intakeId);
  Object.assign(requirementForm, {
    criteriaSourceId: "",
    requiresMathematicsOrScience: false,
    programmeId: queryValue(route.query.programmeId) || programmeItems.value[0]?.value || "",
    applicationTypeId:
      queryValue(route.query.applicationTypeId) || applicationTypeItems.value[0]?.value || "",
    intakeId: requestedIntakeId,
    allIntakes: !requestedIntakeId,
    versionCode: "",
    effectiveFrom: new Date().toISOString().slice(0, 10),
    effectiveTo: "",
    minimumTotalPoints: null,
    maleCutoffPoints: null,
    femaleCutoffPoints: null,
    requiresEnglish: true,
    requiresMathematics: true,
    requiresScience: false,
    subjectRequirements: [],
    qualificationGroups: [],
  });
  sourceProgramme.value = requirementForm.programmeId;
  selectedSource.value = undefined;
  creating.value = true;
}

const sourceVersions = computed(() => {
  const unitId = programmes.value.find(
    (p) => p.id === requirementForm.programmeId,
  )?.owningAcademicUnitId;
  if (!unitId) return [];
  const peers = new Map(
    programmes.value.filter((p) => p.owningAcademicUnitId === unitId).map((p) => [p.id, p.code]),
  );
  return (selectedSource.value ? [selectedSource.value] : requirementSets.value)
    .filter(
      (version) =>
        version.status === "APPROVED" &&
        version.applicationTypeId === requirementForm.applicationTypeId &&
        peers.has(version.programmeId),
    )
    .map((version) => ({
      label: peers.get(version.programmeId) + " · " + version.versionCode,
      value: version.id,
    }));
});
function copyCriteria(value: string | ProgrammeRequirementSet | undefined) {
  const source =
    typeof value === "string" ? requirementSets.value.find((item) => item.id === value) : value;
  selectedSource.value = source;
  if (!source || !sourceVersions.value.some((item) => item.value === source.id)) return;
  Object.assign(requirementForm, {
    criteriaSourceId: source.id,
    minimumTotalPoints: source.minimumTotalPoints,
    maleCutoffPoints: source.maleCutoffPoints,
    femaleCutoffPoints: source.femaleCutoffPoints,
    requiresEnglish: source.requiresEnglish,
    requiresScience: source.requiresScience,
    requiresMathematics: source.requiresMathematics,
    requiresMathematicsOrScience: source.requiresMathematicsOrScience,
    subjectRequirements: (source.subjectRequirements ?? []).map((rule) => ({
      level: rule.level,
      subjectId: rule.subjectId ?? "",
      subjectGroupCode: rule.subjectGroupCode ?? "",
      requirementType: rule.requirementType,
      minimumGrade: rule.minimumGrade ?? "",
      minimumPoints: rule.minimumPoints,
      minimumCount: rule.minimumCount,
      weight: rule.weight,
      sortOrder: rule.sortOrder,
    })),
    qualificationGroups: (source.qualificationGroups ?? []).map((group) => ({
      code: group.code,
      name: group.name,
      sortOrder: group.sortOrder,
      minimumSatisfiedItems: group.minimumSatisfiedItems,
      items: group.items.map((item) => ({
        qualificationLevel: item.qualificationLevel,
        sortOrder: item.sortOrder,
        minimumCount: item.minimumCount,
        minimumDurationMonths: item.minimumDurationMonths,
        minimumTotalPoints: item.minimumTotalPoints,
      })),
    })),
  });
}
function addSubjectRequirement() {
  requirementForm.subjectRequirements.push({
    level: "A_LEVEL",
    subjectId: "",
    subjectGroupCode: "",
    requirementType: "COMPULSORY",
    minimumGrade: "",
    minimumPoints: null,
    minimumCount: 1,
    weight: null,
    sortOrder: requirementForm.subjectRequirements.length + 1,
  });
}

function addQualificationGroup() {
  requirementForm.qualificationGroups.push({
    code: `ROUTE_${requirementForm.qualificationGroups.length + 1}`,
    name: "",
    minimumSatisfiedItems: 1,
    sortOrder: requirementForm.qualificationGroups.length + 1,
    items: [
      {
        qualificationLevel: "A_LEVEL",
        minimumCount: 1,
        minimumTotalPoints: null,
        minimumDurationMonths: null,
        sortOrder: 1,
      },
    ],
  });
}

function addQualificationItem(group: QualificationRequirementGroup) {
  group.items.push({
    qualificationLevel: "A_LEVEL",
    minimumCount: 1,
    minimumTotalPoints: null,
    minimumDurationMonths: null,
    sortOrder: group.items.length + 1,
  });
}

async function saveRequirementSet() {
  if (formGuidance.value.length) {
    await showError("Programme requirements are incomplete", formGuidance.value.join(" "));
    return;
  }

  saving.value = true;
  try {
    await api.request<ProgrammeRequirementSet>("/api/admissions/requirement-sets", {
      method: "POST",
      body: {
        criteriaSourceId: requirementForm.criteriaSourceId || null,
        programmeId: requirementForm.programmeId,
        applicationTypeId: requirementForm.applicationTypeId,
        intakeId: requirementForm.allIntakes ? null : requirementForm.intakeId,
        versionCode: requirementForm.versionCode.trim(),
        effectiveFrom: requirementForm.effectiveFrom,
        effectiveTo: requirementForm.effectiveTo || null,
        minimumTotalPoints: requirementForm.minimumTotalPoints,
        maleCutoffPoints: requirementForm.maleCutoffPoints,
        femaleCutoffPoints: requirementForm.femaleCutoffPoints,
        requiresEnglish: requirementForm.requiresEnglish,
        requiresMathematics: requirementForm.requiresMathematics,
        requiresScience: requirementForm.requiresScience,
        requiresMathematicsOrScience: requirementForm.requiresMathematicsOrScience,
        advancedRules: null,
        advancedRulesVersion: null,
        subjectRequirements: requirementForm.subjectRequirements.map((requirement, index) => ({
          ...requirement,
          subjectId: requirement.subjectId || null,
          subjectGroupCode: requirement.subjectGroupCode.trim() || null,
          minimumGrade: requirement.minimumGrade.trim() || null,
          sortOrder: index + 1,
        })),
        qualificationGroups: requirementForm.qualificationGroups.map((group, groupIndex) => ({
          code: group.code.trim().toUpperCase(),
          name: group.name.trim(),
          minimumSatisfiedItems: group.minimumSatisfiedItems,
          sortOrder: groupIndex + 1,
          items: group.items.map((item, itemIndex) => ({ ...item, sortOrder: itemIndex + 1 })),
        })),
      },
    });
    await reloadFromFirstPage();
    creating.value = false;
    toast.add({
      title: "Programme requirements saved as draft",
      description: "Approve the version before it can be used for eligibility checks.",
      color: "success",
      icon: "i-lucide-list-checks",
    });
  } catch (error) {
    await showError("Programme requirements could not be saved", api.errorMessage(error));
  } finally {
    saving.value = false;
  }
}

async function approveRequirementSet(requirementSet: ProgrammeRequirementSet) {
  const confirmed = await confirmAction({
    title: "Approve these programme requirements?",
    text: `${requirementSet.versionCode} is ready for approval. A Sysadmin may approve their own version. It will become active evaluation configuration, and an overlapping approved version will be retired automatically.`,
    confirmButtonText: "Approve requirements",
    icon: "question",
  });
  if (!confirmed) return;

  activeRequirementSetId.value = requirementSet.id;
  try {
    await api.request(`/api/admissions/requirement-sets/${requirementSet.id}/approve`, {
      method: "POST",
    });
    await loadRequirements();
    toast.add({
      title: "Programme requirements approved",
      color: "success",
      icon: "i-lucide-badge-check",
    });
  } catch (error) {
    await showError("Programme requirements could not be approved", api.errorMessage(error));
  } finally {
    activeRequirementSetId.value = null;
  }
}

function programmeLabel(programmeId: string) {
  const programme = programmes.value.find((item) => item.id === programmeId);
  return programme ? `${programme.code} · ${programme.name}` : programmeId;
}

function applicationTypeLabel(applicationTypeId: string) {
  const applicationType = applicationTypes.value.find((item) => item.id === applicationTypeId);
  return applicationType ? `${applicationType.code} · ${applicationType.name}` : applicationTypeId;
}

function intakeLabel(intakeId: string | null) {
  if (!intakeId) return "All intakes";
  const intake = academicSetup.overview.value?.intakes.find((item) => item.id === intakeId);
  return intake ? `${intake.code} · ${intake.name}` : intakeId;
}

function formatStatus(value: string) {
  return value
    .toLowerCase()
    .replaceAll("_", " ")
    .replace(/(^|\s)\S/g, (character) => character.toUpperCase());
}

function formatDate(value: string | null) {
  if (!value) return "No end date";
  return new Intl.DateTimeFormat("en-ZW", { dateStyle: "medium" }).format(new Date(value));
}
</script>

<template>
  <UDashboardPanel data-testid="programme-requirements-workspace">
    <template #header>
      <UDashboardNavbar :title="creating ? 'New programme requirements' : 'Programme requirements'">
        <template #right>
          <UButton
            v-if="creating"
            label="Cancel"
            icon="i-lucide-arrow-left"
            color="neutral"
            variant="ghost"
            @click="creating = false"
          /><UButton
            v-else-if="canManageRequirements"
            label="Add programme requirement"
            icon="i-lucide-plus"
            color="primary"
            @click="startCreation"
          /><UButton
            v-if="!creating"
            label="Refresh"
            icon="i-lucide-refresh-cw"
            color="neutral"
            variant="outline"
            :loading="loading"
            @click="loadRequirements"
          />
        </template>
      </UDashboardNavbar>
    </template>

    <template #body>
      <div class="min-w-0 space-y-3">
        <template v-if="creating">
          <UAlert
            color="info"
            variant="soft"
            icon="i-lucide-info"
            title="Define the rules used by automatic eligibility"
            description="Create a version for one Programme and application route. Save it as draft, review it, then approve it before processing applicants."
          />

          <form
            id="programme-requirements-form"
            class="space-y-5"
            @submit.prevent="saveRequirementSet"
          >
            <UCard>
              <template #header>
                <div>
                  <h2 class="font-semibold text-highlighted">Scope and effective dates</h2>
                  <p class="mt-1 text-sm text-muted">
                    Choose exactly where and when this version applies.
                  </p>
                </div>
              </template>
              <div class="grid gap-4 md:grid-cols-2 xl:grid-cols-3">
                <UFormField label="Programme" required>
                  <EmhareRemoteSelect
                    v-model="requirementForm.programmeId"
                    resource="programmes"
                    :params="{ status: 'ACTIVE' }"
                    :lookup="false"
                    @selected="
                      academicSetup.remember('programmes', $event);
                      sourceProgramme = $event?.id ?? '';
                      requirementForm.criteriaSourceId = '';
                      selectedSource = undefined;
                    "
                    aria-label="Programme"
                    class="w-full"
                  />
                </UFormField>
                <UFormField label="Application type" required>
                  <EmhareRemoteSelect
                    role="combobox"
                    aria-label="Application type"
                    v-model="requirementForm.applicationTypeId"
                    resource="applicationTypes"
                    :params="{ active: true }"
                    value-key="value"
                    class="w-full"
                  />
                </UFormField>
                <UFormField
                  label="Intake scope"
                  description="Choose all intakes or bind this version to one intake"
                >
                  <UCheckbox
                    v-model="requirementForm.allIntakes"
                    label="Apply requirement to all intakes"
                    aria-label="Apply requirement to all intakes"
                  />
                  <EmhareRemoteSelect
                    role="combobox"
                    aria-label="Intake scope"
                    v-if="!requirementForm.allIntakes"
                    v-model="requirementForm.intakeId"
                    resource="intakes"
                    placeholder="Select intake"
                    class="w-full"
                  />
                  <p v-else class="mt-2 text-xs font-medium text-primary">
                    All intakes — no intake restriction will be saved.
                  </p>
                </UFormField>
                <UFormField
                  v-if="selectedOwner && requirementForm.applicationTypeId"
                  label="Reuse approved unit criteria"
                  description="Copy an approved version, then adjust the programme rules below."
                >
                  <EmhareRemoteSelect
                    aria-label="Source programme"
                    placeholder="Choose a programme in this unit"
                    :model-value="sourceProgramme"
                    resource="programmes"
                    :lookup="false"
                    :params="{ ownerId: selectedOwner, status: 'ACTIVE' }"
                    @selected="academicSetup.remember('programmes', $event)"
                    @update:model-value="
                      sourceProgramme = $event;
                      requirementForm.criteriaSourceId = '';
                      selectedSource = undefined;
                    "
                    class="w-full"
                  />
                  <EmhareRemoteSelect
                    v-if="sourceProgramme"
                    role="combobox"
                    aria-label="Reuse approved unit criteria"
                    :model-value="requirementForm.criteriaSourceId || undefined"
                    resource="/api/admissions/registers/requirementSets"
                    :params="{
                      programmeId: sourceProgramme,
                      applicationTypeId: requirementForm.applicationTypeId,
                      status: 'APPROVED',
                    }"
                    value-key="value"
                    placeholder="Choose a source version"
                    class="w-full"
                    @selected="copyCriteria"
                  />
                </UFormField>
                <UFormField label="Version code" required>
                  <UInput
                    v-model="requirementForm.versionCode"
                    placeholder="HCS-AUG-2026.1"
                    maxlength="50"
                    class="w-full"
                  />
                </UFormField>
                <UFormField label="Effective from" required>
                  <UInput v-model="requirementForm.effectiveFrom" type="date" class="w-full" />
                </UFormField>
                <UFormField label="Effective to">
                  <UInput v-model="requirementForm.effectiveTo" type="date" class="w-full" />
                </UFormField>
              </div>
            </UCard>

            <UCard>
              <template #header>
                <div class="flex flex-wrap items-start justify-between gap-3">
                  <div>
                    <h2 class="font-semibold text-highlighted">Subject and grade requirements</h2>
                    <p class="mt-1 text-sm text-muted">
                      Define compulsory, grouped, excluded, or weighted O Level and A Level
                      subjects.
                    </p>
                  </div>
                  <UButton
                    label="Add subject requirement"
                    icon="i-lucide-plus"
                    color="neutral"
                    variant="outline"
                    @click="addSubjectRequirement"
                  />
                </div>
              </template>
              <div v-if="requirementForm.subjectRequirements.length" class="space-y-3">
                <div
                  v-for="(requirement, index) in requirementForm.subjectRequirements"
                  :key="index"
                  class="grid gap-3 rounded-md bg-elevated p-3 md:grid-cols-4"
                >
                  <UFormField label="Level" required
                    ><USelect
                      v-model="requirement.level"
                      :items="qualificationLevelItems.slice(0, 2)"
                      value-key="value"
                      class="w-full"
                  /></UFormField>
                  <UFormField
                    :label="
                      requirement.level === 'A_LEVEL' ? 'Required A Level subject' : 'Subject'
                    "
                    :required="requirement.level === 'A_LEVEL'"
                    ><EmhareRemoteSelect
                      v-model="requirement.subjectId"
                      resource="/api/admissions/lookups/subjects"
                      :params="{ level: requirement.level }"
                      value-key="value"
                      searchable
                      clearable
                      class="w-full"
                  /></UFormField>
                  <UFormField label="Rule" required
                    ><USelect
                      v-model="requirement.requirementType"
                      :items="subjectRequirementTypeItems"
                      value-key="value"
                      class="w-full"
                  /></UFormField>
                  <UFormField label="Group code"
                    ><UInput v-model="requirement.subjectGroupCode" maxlength="50" class="w-full"
                  /></UFormField>
                  <UFormField label="Minimum grade"
                    ><UInput v-model="requirement.minimumGrade" maxlength="20" class="w-full"
                  /></UFormField>
                  <UFormField label="Minimum points"
                    ><UInput
                      v-model.number="requirement.minimumPoints"
                      type="number"
                      min="0"
                      step="0.01"
                      class="w-full"
                  /></UFormField>
                  <UFormField
                    v-if="requirement.requirementType === 'WEIGHTED'"
                    label="Reporting weight"
                    required
                    ><UInput
                      v-model.number="requirement.weight"
                      type="number"
                      min="0"
                      step="0.01"
                      class="w-full"
                  /></UFormField>
                  <UFormField label="Minimum count"
                    ><UInput
                      v-model.number="requirement.minimumCount"
                      type="number"
                      min="0"
                      class="w-full"
                  /></UFormField>
                  <UButton
                    label="Remove subject rule"
                    icon="i-lucide-trash-2"
                    color="error"
                    variant="ghost"
                    @click="requirementForm.subjectRequirements.splice(index, 1)"
                  />
                </div>
              </div>
              <UEmpty
                v-else
                title="No subject rules"
                description="Add the programme's compulsory or grouped subject requirements where applicable."
              />
            </UCard>

            <UCard>
              <template #header>
                <div>
                  <h2 class="font-semibold text-highlighted">Points and baseline passes</h2>
                  <p class="mt-1 text-sm text-muted">
                    Points are calculated by the system from the applicant's verified A Level
                    results.
                  </p>
                </div>
              </template>
              <div class="grid gap-4 md:grid-cols-3">
                <UFormField label="Minimum total points"
                  ><UInput
                    v-model.number="requirementForm.minimumTotalPoints"
                    type="number"
                    min="0"
                    step="0.01"
                    class="w-full"
                /></UFormField>
                <UFormField label="Male cutoff points" description="Optional"
                  ><UInput
                    v-model.number="requirementForm.maleCutoffPoints"
                    type="number"
                    min="0"
                    step="0.01"
                    class="w-full"
                /></UFormField>
                <UFormField label="Female cutoff points" description="Optional"
                  ><UInput
                    v-model.number="requirementForm.femaleCutoffPoints"
                    type="number"
                    min="0"
                    step="0.01"
                    class="w-full"
                /></UFormField>
              </div>
              <div class="mt-4 grid gap-3 sm:grid-cols-3">
                <UCheckbox
                  v-model="requirementForm.requiresEnglish"
                  label="Require an English pass"
                /><UCheckbox
                  v-model="requirementForm.requiresMathematics"
                  label="Require a Mathematics pass"
                /><UCheckbox
                  v-model="requirementForm.requiresScience"
                  label="Require a Science pass"
                />
              </div>
            </UCard>

            <UCard>
              <template #header>
                <div class="flex flex-wrap items-start justify-between gap-3">
                  <div>
                    <h2 class="font-semibold text-highlighted">Alternative qualification routes</h2>
                    <p class="mt-1 text-sm text-muted">
                      Optional. Use groups when applicants may qualify through alternatives such as
                      A Level, Diploma, or Degree.
                    </p>
                  </div>
                  <UButton
                    label="Add qualification group"
                    icon="i-lucide-plus"
                    color="neutral"
                    variant="outline"
                    @click="addQualificationGroup"
                  />
                </div>
              </template>

              <div v-if="requirementForm.qualificationGroups.length" class="space-y-4">
                <article
                  v-for="(group, groupIndex) in requirementForm.qualificationGroups"
                  :key="groupIndex"
                  class="rounded-lg border border-muted p-4"
                >
                  <div class="flex items-start justify-between gap-3">
                    <h3 class="font-medium text-highlighted">
                      Qualification group {{ groupIndex + 1 }}
                    </h3>
                    <UButton
                      label="Remove group"
                      icon="i-lucide-trash-2"
                      color="error"
                      variant="ghost"
                      size="xs"
                      @click="requirementForm.qualificationGroups.splice(groupIndex, 1)"
                    />
                  </div>
                  <div class="mt-3 grid gap-4 md:grid-cols-3">
                    <UFormField label="Group code" required
                      ><UInput v-model="group.code" maxlength="50" class="w-full"
                    /></UFormField>
                    <UFormField label="Group name" required
                      ><UInput
                        v-model="group.name"
                        placeholder="Recognised entry qualification"
                        maxlength="160"
                        class="w-full"
                    /></UFormField>
                    <UFormField label="Minimum routes satisfied" required
                      ><UInput
                        v-model.number="group.minimumSatisfiedItems"
                        type="number"
                        min="1"
                        :max="Math.max(group.items.length, 1)"
                        class="w-full"
                    /></UFormField>
                  </div>

                  <div class="mt-4 space-y-3">
                    <div
                      v-for="(item, itemIndex) in group.items"
                      :key="itemIndex"
                      class="grid gap-3 rounded-md bg-elevated p-3 md:grid-cols-5 md:items-end"
                    >
                      <UFormField label="Qualification level" required
                        ><USelect
                          v-model="item.qualificationLevel"
                          :items="qualificationLevelItems"
                          value-key="value"
                          class="w-full"
                      /></UFormField>
                      <UFormField label="Minimum sittings" required
                        ><UInput
                          v-model.number="item.minimumCount"
                          type="number"
                          min="1"
                          class="w-full"
                      /></UFormField>
                      <UFormField label="Minimum points"
                        ><UInput
                          v-model.number="item.minimumTotalPoints"
                          type="number"
                          min="0"
                          step="0.01"
                          class="w-full"
                      /></UFormField>
                      <UFormField label="Minimum months"
                        ><UInput
                          v-model.number="item.minimumDurationMonths"
                          type="number"
                          min="0"
                          class="w-full"
                      /></UFormField>
                      <UButton
                        label="Remove route"
                        icon="i-lucide-trash-2"
                        color="error"
                        variant="ghost"
                        :disabled="group.items.length === 1"
                        @click="group.items.splice(itemIndex, 1)"
                      />
                    </div>
                    <UButton
                      label="Add alternative route"
                      icon="i-lucide-plus"
                      color="neutral"
                      variant="outline"
                      size="sm"
                      @click="addQualificationItem(group)"
                    />
                  </div>
                </article>
              </div>
              <UEmpty
                v-else
                title="No alternative routes"
                description="The points and baseline-pass rules above will be used without an additional qualification group."
              />
            </UCard>

            <div class="flex flex-wrap justify-end gap-2 border-t border-muted pt-5">
              <UButton label="Cancel" color="neutral" variant="outline" @click="creating = false" />
              <EmhareGuidedActionButton
                type="submit"
                form="programme-requirements-form"
                label="Save draft requirements"
                icon="i-lucide-save"
                color="primary"
                :loading="saving"
                guidance-title="Programme requirements are incomplete"
                :guidance-instructions="formGuidance"
              />
            </div>
          </form>
        </template>

        <div v-show="!creating" class="min-w-0 space-y-3">
          <UAlert
            v-if="loadError"
            color="error"
            variant="soft"
            title="Programme requirements unavailable"
            :description="loadError"
          />
          <div class="flex flex-wrap items-center gap-2">
            <UInput
              v-model="search"
              type="search"
              icon="i-lucide-search"
              aria-label="Search programme requirements"
              placeholder="Programme, application type or version…"
              class="min-w-0 grow basis-full sm:basis-64"
            />
            <EmhareRemoteSelect
              v-model="academicYearId"
              aria-label="Academic year"
              resource="academicYears"
              :items="[{ label: 'All academic years', value: 'ALL' }]"
              class="w-full sm:w-44"
            />
            <USelect
              v-model="status"
              aria-label="Requirement status"
              class="w-full sm:w-40"
              :items="[
                { label: 'All statuses', value: 'ALL' },
                { label: 'Draft', value: 'DRAFT' },
                { label: 'Approved', value: 'APPROVED' },
                { label: 'Retired', value: 'RETIRED' },
              ]"
            />
          </div>
          <div class="overflow-auto rounded-lg border border-muted bg-default">
            <EmharePaginatedTable
              report="requirementSets"
              :report-filters="{
                search,
                academicYearId: academicYearId === 'ALL' ? undefined : academicYearId,
                status: status === 'ALL' ? undefined : status,
              }"
              v-model:page="page"
              v-model:page-size="pageSize"
              :columns="columns"
              :data="requirementSets"
              :total-records="total"
              :loading="loading"
              manual-pagination
              server-columns
              sticky
              record-kind="admission-requirement-sets"
              @update:columns-query="columnsQuery = $event"
            >
              <template #programme-cell="{ row: { original: row } }">
                <NuxtLink
                  :to="`/operations/programme-requirements/${row.id}`"
                  class="block max-w-64 whitespace-normal font-medium text-primary underline underline-offset-4"
                  >{{ programmeLabel(row.programmeId) }}</NuxtLink
                >
              </template>
              <template #applicationType-cell="{ row: { original: row } }">
                <span class="block max-w-48 whitespace-normal">{{
                  applicationTypeLabel(row.applicationTypeId)
                }}</span>
              </template>
              <template #intake-cell="{ row: { original: row } }">
                <span class="block max-w-48 whitespace-normal">{{
                  intakeLabel(row.intakeId)
                }}</span>
              </template>
              <template #effectiveFrom-cell="{ row: { original: row } }">{{
                formatDate(row.effectiveFrom)
              }}</template>
              <template #effectiveTo-cell="{ row: { original: row } }">{{
                formatDate(row.effectiveTo)
              }}</template>
              <template #minimumTotalPoints-cell="{ row: { original: row } }">{{
                row.minimumTotalPoints ?? "Not set"
              }}</template>
              <template #maleCutoffPoints-cell="{ row: { original: row } }">{{
                row.maleCutoffPoints ?? "Not set"
              }}</template>
              <template #femaleCutoffPoints-cell="{ row: { original: row } }">{{
                row.femaleCutoffPoints ?? "Not set"
              }}</template>
              <template #requiresEnglish-cell="{ row: { original: row } }">{{
                row.requiresEnglish ? "Yes" : "No"
              }}</template>
              <template #requiresMathematics-cell="{ row: { original: row } }">{{
                row.requiresMathematics ? "Yes" : "No"
              }}</template>
              <template #requiresScience-cell="{ row: { original: row } }">{{
                row.requiresScience ? "Yes" : "No"
              }}</template>
              <template #requiresMathematicsOrScience-cell="{ row: { original: row } }">{{
                row.requiresMathematicsOrScience ? "Yes" : "No"
              }}</template>
              <template #subjectRequirements-cell="{ row: { original: row } }">{{
                row.subjectRequirements?.length ?? 0
              }}</template>
              <template #qualificationGroups-cell="{ row: { original: row } }">{{
                row.qualificationGroups?.length ?? 0
              }}</template>
              <template #status-cell="{ row: { original: row } }">
                <EmhareStatusPill
                  :label="formatStatus(row.status)"
                  :tone="
                    row.status === 'APPROVED'
                      ? 'success'
                      : row.status === 'RETIRED'
                        ? 'neutral'
                        : 'warning'
                  "
                />
              </template>
              <template #actions-cell="{ row: { original: requirementSet } }">
                <div class="flex items-center gap-1">
                  <EmhareRowAction
                    label="View full details"
                    icon="i-lucide-arrow-up-right"
                    :to="`/operations/programme-requirements/${requirementSet.id}`"
                  />
                  <EmhareRowAction
                    label="Audit history"
                    icon="i-lucide-history"
                    :to="`/operations/register-records/admission-requirement-sets/${requirementSet.id}?tab=audit`"
                  />
                  <EmhareRowAction
                    v-if="requirementSet.status === 'DRAFT' && canManageRequirements"
                    label="Approve requirements"
                    icon="i-lucide-badge-check"
                    color="primary"
                    :loading="activeRequirementSetId === requirementSet.id"
                    @click="approveRequirementSet(requirementSet)"
                  />
                </div>
              </template>
              <template #empty>
                <span v-if="!loadError && !loading"
                  >No programme requirements match these filters.</span
                >
              </template>
            </EmharePaginatedTable>
          </div>
        </div>
      </div>
    </template>
  </UDashboardPanel>
</template>
