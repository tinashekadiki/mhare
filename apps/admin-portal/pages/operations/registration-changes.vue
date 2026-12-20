<script setup lang="ts">
import EmhareRegistrationFilters from "@emhare/portal-shell/components/domain/registry/EmhareRegistrationFilters.vue";
import { nextTick } from "vue";
import EmhareRemoteSelect from "@emhare/portal-shell/components/forms/EmhareRemoteSelect.vue";

// Author: Tinashe K
import { requestRegisterPage } from "@emhare/portal-shell/utils/register-page";
import Swal from "sweetalert2";
import type { ProgrammeVersionSummary } from "@emhare/portal-shell/types/academic";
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
const amendmentQuery = ref("");
async function applyAmendmentQuery(query: string) {
  amendmentQuery.value = query ? "&" + query : "";
  amendmentPage.value = 0;
  await loadWorkspace();
}
const transferPage = ref(0);
const transferQuery = ref("");
async function applyTransferQuery(query: string) {
  transferQuery.value = query ? "&" + query : "";
  transferPage.value = 0;
  await loadWorkspace();
}
const amendments = ref<PageSummary<RegistrationAmendmentSummary>>(emptyPage());
const transfers = ref<PageSummary<ProgrammeTransferSummary>>(emptyPage());
type ConfirmedRegistration = Pick<
  RegistrationSummary,
  "id" | "academicPeriodId" | "programmeVersionId" | "programmePeriodNumber"
>;
type EligibleEnrolment = { id: string; studentId: string };
const selectedRegistration = ref<ConfirmedRegistration>();
const selectedEnrolment = ref<EligibleEnrolment>();
const loadingModules = ref(false);
const modulesUnavailable = ref(false);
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
const moduleParams = computed(() => ({
  registrationPeriodId: selectedRegistration.value?.academicPeriodId,
  programmeVersionId: selectedRegistration.value?.programmeVersionId,
  periodNumber: selectedRegistration.value?.programmePeriodNumber,
}));
onMounted(loadWorkspace);
watch(
  () => transferForm.targetProgrammeId,
  async (programmeId, _, onCleanup) => {
    transferForm.targetProgrammeVersionId = "";
    if (!programmeId) return;
    const controller = new AbortController();
    onCleanup(() => controller.abort());
    try {
      const result = await requestRegisterPage<ProgrammeVersionSummary>(
        api,
        "programmeVersions",
        { programmeId, status: "APPROVED", size: 1 },
        true,
        controller.signal,
      );
      if (!controller.signal.aborted)
        transferForm.targetProgrammeVersionId = result.items[0]?.id ?? "";
    } catch (error) {
      if (!controller.signal.aborted)
        await showError("Target versions could not be loaded", api.errorMessage(error));
    }
  },
);
watch(
  () => amendmentForm.registrationId,
  async (id, _, onCleanup) => {
    amendmentForm.curriculumModuleIds = [];
    loadingModules.value = Boolean(id);
    modulesUnavailable.value = false;
    if (!id) return;
    const controller = new AbortController();
    onCleanup(() => controller.abort());
    try {
      const moduleIds = await api.request<string[]>(
        "/api/student-records/lookups/confirmedRegistrations/" +
          encodeURIComponent(id) +
          "/modules",
        { signal: controller.signal },
      );
      if (!controller.signal.aborted) amendmentForm.curriculumModuleIds = moduleIds;
    } catch (error) {
      if (!controller.signal.aborted) {
        modulesUnavailable.value = true;
        await showError("Registered Modules could not be loaded", api.errorMessage(error));
      }
    } finally {
      if (!controller.signal.aborted) loadingModules.value = false;
    }
  },
);

async function loadWorkspace() {
  loading.value = true;
  loadError.value = "";
  try {
    const [amendmentData, transferData] = await Promise.all([
      canRequestAmendment.value || canApproveAmendment.value
        ? api.request<PageSummary<RegistrationAmendmentSummary>>(
            `/api/student-records/registration-amendments?page=${amendmentPage.value}&size=${pageSize}${amendmentQuery.value}`,
          )
        : Promise.resolve(emptyPage<RegistrationAmendmentSummary>()),
      api.request<PageSummary<ProgrammeTransferSummary>>(
        `/api/student-records/programme-transfers?page=${transferPage.value}&size=${pageSize}${transferQuery.value}`,
      ),
    ]);
    amendments.value = amendmentData;
    transfers.value = transferData;
  } catch (error) {
    loadError.value = api.errorMessage(error, "Registration changes could not be loaded.");
  } finally {
    loading.value = false;
  }
}
async function openAmendment() {
  try {
    const result = await requestRegisterPage<ConfirmedRegistration>(
      api,
      "confirmedRegistrations",
      { size: 1 },
      true,
    );
    selectedRegistration.value = result.items[0];
    amendmentForm.registrationId = "";
    await nextTick();
    amendmentForm.reason = "";
    amendmentForm.registrationId = selectedRegistration.value?.id ?? "";
    amendmentDrawerOpen.value = true;
  } catch (error) {
    await showError("Registrations could not be loaded", api.errorMessage(error));
  }
}
async function openTransfer() {
  try {
    const result = await requestRegisterPage<EligibleEnrolment>(
      api,
      "transferEnrolments",
      { size: 1 },
      true,
    );
    selectedEnrolment.value = result.items[0];
  } catch (error) {
    await showError("Enrolments could not be loaded", api.errorMessage(error));
    return;
  }
  Object.assign(transferForm, {
    programmeEnrolmentId: selectedEnrolment.value?.id ?? "",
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
  if (loadingModules.value || modulesUnavailable.value || !amendmentForm.registrationId) return;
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
  if (
    !selectedEnrolment.value ||
    selectedEnrolment.value.id !== transferForm.programmeEnrolmentId ||
    !transferForm.targetProgrammeId
  )
    return;
  saving.value = true;
  try {
    await api.request("/api/student-records/programme-transfers", {
      method: "POST",
      body: {
        studentId: selectedEnrolment.value.studentId,
        sourceEnrolmentId: selectedEnrolment.value.id,
        targetProgrammeId: transferForm.targetProgrammeId,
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
          <EmhareRegistrationFilters
            v-if="canRequestAmendment || canApproveAmendment"
            label="amendments"
            :fields="{
              registrationNumber: 'Registration',
              amendmentNumber: 'Amendment',
              reason: 'Reason',
              requestedAt: 'Requested',
              status: 'Status',
            }"
            @apply="applyAmendmentQuery"
          />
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
          <EmhareRegistrationFilters
            label="transfers"
            :fields="{
              studentNumber: 'Student',
              programme: 'Programme',
              reason: 'Reason',
              requestedAt: 'Requested',
              status: 'Status',
            }"
            @apply="applyTransferQuery"
          />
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
          ><EmhareRemoteSelect
            role="combobox"
            aria-label="Confirmed registration"
            v-model="amendmentForm.registrationId"
            resource="confirmedRegistrations"
            :params="{}"
            @selected="selectedRegistration = $event"
            searchable
            class="w-full" /></UFormField
        ><UFormField label="Proposed Modules" required
          ><EmhareRemoteSelect
            role="combobox"
            aria-label="Proposed Modules"
            v-model="amendmentForm.curriculumModuleIds"
            resource="curriculumModules"
            :params="moduleParams"
            :disabled="!selectedRegistration || loadingModules || modulesUnavailable"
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
        /><UButton
          label="Submit amendment"
          :loading="saving"
          :disabled="loadingModules || modulesUnavailable || !amendmentForm.registrationId"
          @click="requestAmendment"
        /></div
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
          ><EmhareRemoteSelect
            role="combobox"
            aria-label="Student enrolment"
            v-model="transferForm.programmeEnrolmentId"
            resource="transferEnrolments"
            :params="{}"
            @selected="selectedEnrolment = $event"
            searchable
            class="w-full" /></UFormField
        ><UFormField label="Target programme" required
          ><EmhareRemoteSelect
            role="combobox"
            aria-label="Target programme"
            v-model="transferForm.targetProgrammeId"
            resource="programmes"
            :params="{ status: 'ACTIVE' }"
            class="w-full" /></UFormField
        ><UFormField label="Target version" required
          ><EmhareRemoteSelect
            role="combobox"
            aria-label="Target version"
            v-model="transferForm.targetProgrammeVersionId"
            resource="programmeVersions"
            :params="{ programmeId: transferForm.targetProgrammeId, status: 'APPROVED' }"
            :disabled="!transferForm.targetProgrammeId"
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
