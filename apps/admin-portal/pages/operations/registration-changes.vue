<script setup lang="ts">
// Author: Tinashe K
import Swal from "sweetalert2";
import type {
  AcademicSetupOverview,
  ProgrammeVersionSummary,
  RegistrationCatalogue,
} from "@emhare/portal-shell/types/academic";
import type {
  PageSummary,
  ProgrammeTransferSummary,
  RegistrationAmendmentSummary,
  RegistrationSummary,
} from "@emhare/portal-shell/types/student-records";

defineOptions({ name: "RegistrationChangesPage" });
definePageMeta({
  layout: "dashboard",
  requiredAnyPermissions: [
    "STUDENT_RECORDS_AMENDMENT_REQUEST",
    "STUDENT_RECORDS_AMENDMENT_APPROVE",
    "STUDENT_RECORDS_TRANSFER_READ",
    "STUDENT_RECORDS_TRANSFER_REQUEST",
    "STUDENT_RECORDS_TRANSFER_DEPARTMENT_DECIDE",
    "STUDENT_RECORDS_TRANSFER_FACULTY_DECIDE",
    "STUDENT_RECORDS_TRANSFER_CREDIT_EVALUATE",
    "STUDENT_RECORDS_TRANSFER_EXECUTE",
  ],
});
const api = useEmhareApi();
const auth = useEmhareAuth();
const { showError } = useEmhareConfirm();
const toast = useToast();
const loading = ref(false);
const saving = ref(false);
const loadError = ref("");
const pageSize = 25;
const amendmentPage = ref(0);
const transferPage = ref(0);
const amendments = ref<PageSummary<RegistrationAmendmentSummary>>(emptyPage());
const transfers = ref<PageSummary<ProgrammeTransferSummary>>(emptyPage());
const registrations = ref<RegistrationSummary[]>([]);
type EligibleEnrolment = {
  studentId: string;
  studentNumber: string;
  programmeEnrolmentId: string;
  programmeId: string;
  programmeVersionId: string;
  programmeCode: string;
  programmeName: string;
};
const eligibleEnrolments = ref<EligibleEnrolment[]>([]);
const academic = ref<AcademicSetupOverview | null>(null);
const targetVersions = ref<ProgrammeVersionSummary[]>([]);
const amendmentCatalogue = ref<RegistrationCatalogue | null>(null);
const amendmentDrawerOpen = ref(false);
const transferDrawerOpen = ref(false);
const canRequestAmendment = computed(() => auth.hasPermission("STUDENT_RECORDS_AMENDMENT_REQUEST"));
const canApproveAmendment = computed(() => auth.hasPermission("STUDENT_RECORDS_AMENDMENT_APPROVE"));
const canRequestTransfer = computed(() => auth.hasPermission("STUDENT_RECORDS_TRANSFER_REQUEST"));
const amendmentForm = reactive({
  registrationId: "",
  curriculumModuleIds: [] as string[],
  reason: "",
});
const transferForm = reactive({
  programmeEnrolmentId: "",
  targetProgrammeId: "",
  targetProgrammeVersionId: "",
  transferKind: "INTERNAL_TRANSFER" as
    "PROGRAMME_CHANGE" | "INTERNAL_TRANSFER" | "SPECIALISATION_CHANGE",
  requestedSpecialisation: "",
  effectiveDate: "",
  equivalenceNotes: "",
  reason: "",
});
const registrationItems = computed(() =>
  registrations.value
    .filter((item) => item.status === "CONFIRMED")
    .map((item) => ({
      label: `${item.registrationNumber} · ${item.programmeCode} · ${item.academicPeriodCode}`,
      value: item.id,
    })),
);
const enrolmentItems = computed(() =>
  eligibleEnrolments.value.map((item) => ({
    label: `${item.studentNumber} · ${item.programmeCode}`,
    value: item.programmeEnrolmentId,
  })),
);
const programmeItems = computed(() =>
  (academic.value?.programmes ?? [])
    .filter((item) => item.status === "ACTIVE")
    .map((item) => ({ label: `${item.code} · ${item.name}`, value: item.id })),
);
const versionItems = computed(() =>
  targetVersions.value
    .filter((item) => item.status === "APPROVED")
    .map((item) => ({ label: `${item.programmeCode} · ${item.versionCode}`, value: item.id })),
);
const moduleItems = computed(() =>
  (amendmentCatalogue.value?.modules ?? []).map((item) => ({
    label: `${item.moduleCode} · ${item.moduleName} · ${item.moduleType}`,
    value: item.curriculumModuleId,
  })),
);
const selectedEnrolment = computed(() =>
  eligibleEnrolments.value.find(
    (item) => item.programmeEnrolmentId === transferForm.programmeEnrolmentId,
  ),
);
const selectedTargetProgramme = computed(() =>
  academic.value?.programmes.find((item) => item.id === transferForm.targetProgrammeId),
);

onMounted(loadWorkspace);
watch(
  () => transferForm.targetProgrammeId,
  async (programmeId) => {
    transferForm.targetProgrammeVersionId = "";
    targetVersions.value = programmeId
      ? await api.request<ProgrammeVersionSummary[]>(
          `/api/academic/programmes/${programmeId}/versions`,
        )
      : [];
    transferForm.targetProgrammeVersionId = versionItems.value[0]?.value ?? "";
  },
);
watch(() => amendmentForm.registrationId, loadAmendmentCatalogue);

async function loadWorkspace() {
  loading.value = true;
  loadError.value = "";
  try {
    const [amendmentData, transferData, registrationData, enrolmentData, academicData] =
      await Promise.all([
        canRequestAmendment.value || canApproveAmendment.value
          ? api.request<PageSummary<RegistrationAmendmentSummary>>(
              `/api/student-records/registration-amendments?page=${amendmentPage.value}&size=${pageSize}`,
            )
          : Promise.resolve(emptyPage<RegistrationAmendmentSummary>()),
        api.request<PageSummary<ProgrammeTransferSummary>>(
          `/api/student-records/programme-transfers?page=${transferPage.value}&size=${pageSize}`,
        ),
        canRequestAmendment.value
          ? api.request<RegistrationSummary[]>("/api/student-records/registrations")
          : Promise.resolve([]),
        canRequestTransfer.value
          ? api.request<EligibleEnrolment[]>(
              "/api/student-records/programme-transfers/eligible-enrolments",
            )
          : Promise.resolve([]),
        canRequestTransfer.value
          ? api.request<AcademicSetupOverview>("/api/academic/overview")
          : Promise.resolve(null),
      ]);
    amendments.value = amendmentData;
    transfers.value = transferData;
    registrations.value = registrationData;
    eligibleEnrolments.value = enrolmentData;
    academic.value = academicData;
  } catch (error) {
    loadError.value = api.errorMessage(error, "Registration changes could not be loaded.");
  } finally {
    loading.value = false;
  }
}
async function loadAmendmentCatalogue(registrationId: string) {
  const registration = registrations.value.find((item) => item.id === registrationId);
  amendmentCatalogue.value = null;
  amendmentForm.curriculumModuleIds = [];
  if (!registration) return;
  amendmentCatalogue.value = await api.request<RegistrationCatalogue>(
    `/api/academic/registration-catalogue?academicPeriodId=${registration.academicPeriodId}&programmeVersionId=${registration.programmeVersionId}&periodNumber=${registration.programmePeriodNumber}`,
  );
  amendmentForm.curriculumModuleIds = registration.modules.map((item) => item.curriculumModuleId);
}
function openAmendment() {
  Object.assign(amendmentForm, {
    registrationId: registrationItems.value[0]?.value ?? "",
    curriculumModuleIds: [],
    reason: "",
  });
  amendmentDrawerOpen.value = true;
}
function openTransfer() {
  Object.assign(transferForm, {
    programmeEnrolmentId: enrolmentItems.value[0]?.value ?? "",
    targetProgrammeId: "",
    targetProgrammeVersionId: "",
    transferKind: "INTERNAL_TRANSFER",
    requestedSpecialisation: "",
    effectiveDate: new Date().toISOString().slice(0, 10),
    equivalenceNotes: "",
    reason: "",
  });
  transferDrawerOpen.value = true;
}
async function requestAmendment() {
  saving.value = true;
  try {
    await api.request("/api/student-records/registration-amendments", {
      method: "POST",
      body: {
        registrationSessionId: amendmentForm.registrationId,
        proposedCurriculumModuleIds: amendmentForm.curriculumModuleIds,
        reason: amendmentForm.reason,
      },
    });
    amendmentDrawerOpen.value = false;
    toast.add({
      title: "Amendment recorded",
      description: "Its policy determines whether independent approval is required.",
      color: "success",
    });
    await loadWorkspace();
  } catch (error) {
    await showError("Amendment could not be requested", api.errorMessage(error));
  } finally {
    saving.value = false;
  }
}
async function requestTransfer() {
  if (!selectedEnrolment.value || !selectedTargetProgramme.value) return;
  saving.value = true;
  try {
    await api.request("/api/student-records/programme-transfers", {
      method: "POST",
      body: {
        studentId: selectedEnrolment.value.studentId,
        sourceEnrolmentId: selectedEnrolment.value.programmeEnrolmentId,
        targetProgrammeId: selectedTargetProgramme.value.id,
        targetProgrammeVersionId: transferForm.targetProgrammeVersionId,
        transferKind: transferForm.transferKind,
        requestedSpecialisation: transferForm.requestedSpecialisation || null,
        effectiveDate: transferForm.effectiveDate,
        equivalenceEvidence: {
          notes: transferForm.equivalenceNotes,
          source: "STUDENT_RECORDS_WORKSPACE",
        },
        reason: transferForm.reason,
      },
    });
    transferDrawerOpen.value = false;
    toast.add({
      title: "Transfer requested",
      description: "The request is ready for a checker decision.",
      color: "success",
    });
    await loadWorkspace();
  } catch (error) {
    await showError("Transfer could not be requested", api.errorMessage(error));
  } finally {
    saving.value = false;
  }
}
async function decide(
  kind: "amendment" | "transfer",
  id: string,
  approve: boolean,
  stage?: ProgrammeTransferSummary["currentDecisionStage"],
) {
  const result = await Swal.fire({
    title: `${approve ? "Approve" : "Reject"} ${kind}?`,
    icon: approve ? "question" : "warning",
    input: "textarea",
    inputLabel: "Decision reason",
    showCancelButton: true,
    confirmButtonText: approve ? "Approve" : "Reject",
    confirmButtonColor: approve ? "#006633" : "#b42318",
    inputValidator: (value) => (value.trim() ? undefined : "A decision reason is required."),
  });
  if (!result.isConfirmed || !result.value?.trim()) return;
  saving.value = true;
  try {
    const endpoint =
      kind === "amendment"
        ? `registration-amendments/${id}/decision`
        : `programme-transfers/${id}/${transferDecisionPath(stage)}`;
    await api.request(`/api/student-records/${endpoint}`, {
      method: "POST",
      body: {
        ...(kind === "transfer" && stage?.includes("DEPARTMENT") ? { stage } : {}),
        ...(kind === "transfer" && stage?.includes("FACULTY") ? { stage } : {}),
        approve,
        reason: result.value.trim(),
        evidence:
          kind === "transfer" ? { recordedFrom: "REGISTRATION_CHANGES_WORKSPACE" } : undefined,
      },
    });
    await loadWorkspace();
  } catch (error) {
    await showError(`${title(kind)} decision could not be recorded`, api.errorMessage(error));
  } finally {
    saving.value = false;
  }
}
function transferDecisionPath(stage?: ProgrammeTransferSummary["currentDecisionStage"]) {
  if (stage?.includes("DEPARTMENT")) return "department-decision";
  if (stage?.includes("FACULTY")) return "faculty-decision";
  if (stage === "REGISTRY_CREDIT_EVALUATION") return "credit-evaluation";
  if (stage === "REGISTRY_FINAL_APPROVAL") return "final-decision";
  throw new Error("The programme-transfer decision stage is unavailable.");
}
function canDecideTransfer(item: ProgrammeTransferSummary) {
  const stage = item.currentDecisionStage;
  if (stage?.includes("DEPARTMENT")) {
    return auth.hasPermission("STUDENT_RECORDS_TRANSFER_DEPARTMENT_DECIDE");
  }
  if (stage?.includes("FACULTY")) {
    return auth.hasPermission("STUDENT_RECORDS_TRANSFER_FACULTY_DECIDE");
  }
  if (stage === "REGISTRY_CREDIT_EVALUATION") {
    return auth.hasPermission("STUDENT_RECORDS_TRANSFER_CREDIT_EVALUATE");
  }
  if (stage === "REGISTRY_FINAL_APPROVAL") {
    return auth.hasPermission("STUDENT_RECORDS_TRANSFER_EXECUTE");
  }
  return false;
}
async function changePage(kind: "amendment" | "transfer", direction: -1 | 1) {
  const page = kind === "amendment" ? amendmentPage : transferPage;
  page.value = Math.max(0, page.value + direction);
  await loadWorkspace();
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
  return new Intl.DateTimeFormat(undefined, {
    dateStyle: "medium",
    timeStyle: value.includes("T") ? "short" : undefined,
  }).format(new Date(value));
}
</script>

<template>
  <UDashboardPanel id="registration-changes">
    <template #header
      ><UDashboardNavbar title="Registration changes"
        ><template #leading><UDashboardSidebarCollapse /></template
        ><template #right>
          <UButton
            v-if="canRequestTransfer"
            label="Request transfer"
            color="neutral"
            variant="outline"
            icon="i-lucide-arrow-right-left"
            @click="openTransfer"
          />
          <UButton
            v-if="canRequestAmendment"
            label="Request amendment"
            icon="i-lucide-list-restart"
            @click="openAmendment"
          /> </template></UDashboardNavbar
    ></template>
    <template #body
      ><div class="min-w-0 space-y-3">
        <UAlert
          v-if="loadError"
          color="error"
          variant="soft"
          title="Registration changes unavailable"
          :description="loadError"
        />
        <section class="emhare-page-banner space-y-1 px-4 py-3">
          <h2 class="text-base font-semibold">Registration amendments</h2>
          <p class="text-sm text-white/90">
            Confirmed registrations remain unchanged. Each row preserves the before and proposed
            Module snapshots.
          </p>
        </section>
        <section class="grid gap-3">
          <article
            v-for="item in amendments.content"
            :key="item.id"
            class="emhare-panel grid min-w-0 gap-3 p-4 md:grid-cols-[1.2fr_1fr_auto] md:items-center"
          >
            <div>
              <p class="font-medium">
                <EmhareCompactRecordLink kind="registration-amendments" :record-id="item.id">
                  {{ item.registrationNumber }} · Amendment {{ item.amendmentNumber }}
                </EmhareCompactRecordLink>
              </p>
              <p class="text-sm text-muted">{{ item.reason }}</p>
            </div>
            <div>
              <EmhareStatusPill
                :label="title(item.status)"
                :tone="
                  item.status === 'APPLIED'
                    ? 'success'
                    : item.status === 'REQUESTED'
                      ? 'warning'
                      : item.status === 'REJECTED'
                        ? 'error'
                        : 'neutral'
                "
              />
              <p class="mt-1 text-xs text-muted">
                {{
                  item.approvalRequired
                    ? "Independent approval required"
                    : "Applied in open add/drop window"
                }}
              </p>
            </div>
            <div v-if="item.status === 'REQUESTED' && canApproveAmendment" class="flex gap-2">
              <UButton
                label="Approve"
                size="sm"
                @click="decide('amendment', item.id, true)"
              /><UButton
                label="Reject"
                size="sm"
                color="error"
                variant="outline"
                @click="decide('amendment', item.id, false)"
              />
            </div>
          </article>
          <p
            v-if="!loading && !amendments.content.length"
            class="rounded-xl border border-dashed border-muted p-8 text-center text-muted"
          >
            No registration amendments have been recorded.
          </p>
          <div v-if="amendments.totalPages > 1" class="flex items-center justify-between">
            <p class="text-xs text-muted">
              Page {{ amendments.number + 1 }} of {{ amendments.totalPages }}
            </p>
            <div class="flex gap-2">
              <UButton
                label="Previous"
                size="sm"
                color="neutral"
                variant="outline"
                :disabled="amendments.first || loading"
                @click="changePage('amendment', -1)"
              />
              <UButton
                label="Next"
                size="sm"
                color="neutral"
                variant="outline"
                :disabled="amendments.last || loading"
                @click="changePage('amendment', 1)"
              />
            </div>
          </div>
        </section>
        <section>
          <p class="text-xs font-semibold uppercase tracking-wide text-primary">
            Programme history
          </p>
          <h2 class="mt-1 text-xl font-semibold">Programme transfers</h2>
          <p class="mt-2 text-sm text-muted">
            Approval closes the source enrolment and creates a separate successor.
          </p>
        </section>
        <section class="grid gap-3">
          <article
            v-for="item in transfers.content"
            :key="item.id"
            class="grid gap-3 rounded-xl border border-muted bg-default p-4 md:grid-cols-[1.2fr_1fr_auto] md:items-center"
          >
            <div>
              <p class="font-medium">
                <EmhareCompactRecordLink kind="programme-transfers" :record-id="item.id">
                  {{ item.studentNumber }}
                </EmhareCompactRecordLink>
              </p>
              <p class="text-sm">{{ item.sourceProgrammeCode }} → {{ item.targetProgrammeCode }}</p>
              <p class="text-xs text-muted">
                Effective {{ formatDate(item.effectiveDate) }} · {{ title(item.transferKind) }}
              </p>
            </div>
            <div>
              <EmhareStatusPill
                :label="title(item.status)"
                :tone="
                  item.status === 'APPLIED'
                    ? 'success'
                    : item.status === 'REQUESTED'
                      ? 'warning'
                      : item.status === 'REJECTED'
                        ? 'error'
                        : 'neutral'
                "
              />
              <p class="mt-1 text-xs text-muted">{{ item.reason }}</p>
              <p v-if="item.currentDecisionStage" class="mt-1 text-xs font-medium text-primary">
                Current: {{ title(item.currentDecisionStage) }}
              </p>
            </div>
            <div
              v-if="['REQUESTED', 'IN_REVIEW'].includes(item.status) && canDecideTransfer(item)"
              class="flex gap-2"
            >
              <UButton
                label="Approve"
                size="sm"
                @click="decide('transfer', item.id, true, item.currentDecisionStage)"
              /><UButton
                label="Reject"
                size="sm"
                color="error"
                variant="outline"
                @click="decide('transfer', item.id, false, item.currentDecisionStage)"
              />
            </div>
            <ol class="col-span-full grid gap-2 border-t border-muted pt-3 md:grid-cols-3">
              <li
                v-for="decisionItem in item.decisions"
                :key="decisionItem.id"
                class="rounded-lg bg-muted/40 px-3 py-2"
              >
                <p class="text-xs font-medium">
                  <EmhareCompactRecordLink
                    kind="programme-transfer-decisions"
                    :record-id="decisionItem.id"
                  >
                    {{ title(decisionItem.decisionStage) }}
                  </EmhareCompactRecordLink>
                </p>
                <p class="text-xs text-muted">{{ title(decisionItem.status) }}</p>
              </li>
            </ol>
          </article>
          <p
            v-if="!loading && !transfers.content.length"
            class="rounded-xl border border-dashed border-muted p-8 text-center text-muted"
          >
            No programme transfers have been requested.
          </p>
          <div v-if="transfers.totalPages > 1" class="flex items-center justify-between">
            <p class="text-xs text-muted">
              Page {{ transfers.number + 1 }} of {{ transfers.totalPages }}
            </p>
            <div class="flex gap-2">
              <UButton
                label="Previous"
                size="sm"
                color="neutral"
                variant="outline"
                :disabled="transfers.first || loading"
                @click="changePage('transfer', -1)"
              />
              <UButton
                label="Next"
                size="sm"
                color="neutral"
                variant="outline"
                :disabled="transfers.last || loading"
                @click="changePage('transfer', 1)"
              />
            </div>
          </div>
        </section></div
    ></template>
  </UDashboardPanel>
  <EmhareRecordDrawer
    v-model:open="amendmentDrawerOpen"
    title="Request registration amendment"
    description="Submit the complete desired Module set. The confirmed registration is never edited."
    size="lg"
  >
    <template #body
      ><div class="grid gap-4">
        <UFormField label="Confirmed registration" required
          ><USelectMenu
            role="combobox"
            value-key="value"
            aria-label="Confirmed registration"
            v-model="amendmentForm.registrationId"
            :items="registrationItems"
            searchable
            class="w-full" /></UFormField
        ><UFormField label="Proposed Modules" required
          ><USelectMenu
            role="combobox"
            value-key="value"
            aria-label="Proposed Modules"
            v-model="amendmentForm.curriculumModuleIds"
            :items="moduleItems"
            multiple
            searchable
            class="w-full" /></UFormField
        ><UFormField label="Reason" required
          ><UTextarea v-model="amendmentForm.reason" :rows="4" maxlength="1000"
        /></UFormField></div
    ></template>
    <template #footer
      ><div class="flex w-full justify-end gap-2">
        <UButton
          label="Cancel"
          color="neutral"
          variant="outline"
          @click="amendmentDrawerOpen = false"
        /><UButton label="Submit amendment" :loading="saving" @click="requestAmendment" /></div
    ></template>
  </EmhareRecordDrawer>
  <EmhareRecordDrawer
    v-model:open="transferDrawerOpen"
    presentation="page"
    title="Request programme transfer"
    description="Record target and equivalence evidence for independent approval."
    size="xl"
  >
    <template #body
      ><div class="grid gap-4 sm:grid-cols-2">
        <UFormField label="Student enrolment" required class="sm:col-span-2"
          ><USelectMenu
            role="combobox"
            value-key="value"
            aria-label="Student enrolment"
            v-model="transferForm.programmeEnrolmentId"
            :items="enrolmentItems"
            searchable
            class="w-full" /></UFormField
        ><UFormField label="Target programme" required
          ><USelectMenu
            role="combobox"
            value-key="value"
            aria-label="Target programme"
            v-model="transferForm.targetProgrammeId"
            :items="programmeItems"
            searchable
            class="w-full" /></UFormField
        ><UFormField label="Target version" required
          ><USelectMenu
            role="combobox"
            value-key="value"
            aria-label="Target version"
            v-model="transferForm.targetProgrammeVersionId"
            :items="versionItems"
            class="w-full" /></UFormField
        ><UFormField label="Transfer kind" required
          ><USelect
            v-model="transferForm.transferKind"
            :items="[
              { label: 'Internal transfer', value: 'INTERNAL_TRANSFER' },
              { label: 'Programme change', value: 'PROGRAMME_CHANGE' },
              { label: 'Specialisation change', value: 'SPECIALISATION_CHANGE' },
            ]"
            class="w-full" /></UFormField
        ><UFormField label="Effective date" required
          ><UInput v-model="transferForm.effectiveDate" type="date" /></UFormField
        ><UFormField label="Requested specialisation"
          ><UInput v-model="transferForm.requestedSpecialisation" /></UFormField
        ><UFormField label="Equivalence evidence"
          ><UTextarea v-model="transferForm.equivalenceNotes" :rows="3" /></UFormField
        ><UFormField label="Reason" required class="sm:col-span-2"
          ><UTextarea v-model="transferForm.reason" :rows="4" maxlength="1000"
        /></UFormField></div
    ></template>
    <template #footer
      ><div class="flex w-full justify-end gap-2">
        <UButton
          label="Cancel"
          color="neutral"
          variant="outline"
          @click="transferDrawerOpen = false"
        /><UButton label="Submit transfer" :loading="saving" @click="requestTransfer" /></div
    ></template>
  </EmhareRecordDrawer>
</template>
