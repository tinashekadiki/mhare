<script setup lang="ts">
import Swal from "sweetalert2";
import type { OfficialDocumentDownload } from "@emhare/portal-shell/types/documents";
import type {
  PageSummary,
  StudentLifecycleRequestSummary,
  StudentIdentityCardSummary,
  StudentProfileSummary,
  StudentStatus,
  StudentType,
} from "@emhare/portal-shell/types/student-records";

defineOptions({ name: "StudentRegisterPage" });
definePageMeta({
  layout: "dashboard",
  requiredAnyPermissions: [
    "STUDENT_RECORDS_PROFILE_READ",
    "STUDENT_RECORDS_LIFECYCLE_REQUEST",
    "STUDENT_RECORDS_LIFECYCLE_APPROVE",
    "STUDENT_RECORDS_ID_CARD_MANAGE",
  ],
});

const api = useEmhareApi();
const auth = useEmhareAuth();
const { showError } = useEmhareConfirm();
const page = ref(0);
const pageSize = ref(25);
const students = ref<PageSummary<StudentProfileSummary>>(emptyPage());
const pendingRequests = ref<PageSummary<StudentLifecycleRequestSummary>>(emptyPage());
const selectedStudent = ref<StudentProfileSummary | null>(null);
const studentRequests = ref<PageSummary<StudentLifecycleRequestSummary>>(emptyPage());
const identityCards = ref<StudentIdentityCardSummary[]>([]);
const loading = ref(false);
const loadingStudent = ref(false);
const requestModalOpen = ref(false);
const requestKind = ref<"STATUS_CHANGE" | "STUDENT_TYPE_CHANGE">("STATUS_CHANGE");
const saving = ref(false);
const loadError = ref("");

const canRead = computed(() => auth.hasPermission("STUDENT_RECORDS_PROFILE_READ"));
const canRequest = computed(() => auth.hasPermission("STUDENT_RECORDS_LIFECYCLE_REQUEST"));
const canApprove = computed(() => auth.hasPermission("STUDENT_RECORDS_LIFECYCLE_APPROVE"));
const canManageIdentityCards = computed(() => auth.hasPermission("STUDENT_RECORDS_ID_CARD_MANAGE"));
const selectedStudentIdentityCard = computed(() =>
  identityCards.value.find((card) => card.studentId === selectedStudent.value?.id),
);
const selectedStudentCurrentIdentityCard = computed(() => {
  const card = selectedStudentIdentityCard.value;
  return card && ["REQUESTED", "GENERATING", "ISSUED"].includes(card.status) ? card : null;
});

const requestForm = reactive({
  requestedStatus: "ACTIVE" as Exclude<StudentStatus, "PROVISIONING">,
  requestedStudentType: "REGULAR" as StudentType,
  effectiveFrom: "",
  effectiveUntil: "",
  reason: "",
});

const studentStatusItems: Array<{
  label: string;
  value: Exclude<StudentStatus, "PROVISIONING">;
}> = [
  { label: "Active", value: "ACTIVE" },
  { label: "Suspended", value: "SUSPENDED" },
  { label: "Deferred", value: "DEFERRED" },
  { label: "Withdrawn", value: "WITHDRAWN" },
  { label: "Graduated", value: "GRADUATED" },
  { label: "Inactive", value: "INACTIVE" },
  { label: "Deceased", value: "DECEASED" },
  { label: "Expelled", value: "EXPELLED" },
];
const studentTypeItems: Array<{ label: string; value: StudentType }> = [
  { label: "Regular", value: "REGULAR" },
  { label: "Part time", value: "PART_TIME" },
  { label: "Block release", value: "BLOCK_RELEASE" },
  { label: "Distance", value: "DISTANCE" },
  { label: "Occasional", value: "OCCASIONAL" },
  { label: "Winter school", value: "WINTER_SCHOOL" },
  { label: "Exchange", value: "EXCHANGE" },
];

onMounted(loadWorkspace);

async function loadWorkspace() {
  loading.value = true;
  loadError.value = "";
  try {
    const [studentPage, pendingPage, cards] = await Promise.all([
      canRead.value
        ? api.request<PageSummary<StudentProfileSummary>>(
            `/api/student-records/students?page=${page.value}&size=${pageSize.value}`,
          )
        : Promise.resolve(emptyPage<StudentProfileSummary>()),
      canApprove.value
        ? api.request<PageSummary<StudentLifecycleRequestSummary>>(
            "/api/student-records/students/lifecycle-requests/pending?page=0&size=25",
          )
        : Promise.resolve(emptyPage<StudentLifecycleRequestSummary>()),
      canManageIdentityCards.value
        ? api.request<StudentIdentityCardSummary[]>("/api/student-records/identity-cards")
        : Promise.resolve([]),
    ]);
    students.value = studentPage;
    pendingRequests.value = pendingPage;
    identityCards.value = cards;
  } catch (error) {
    loadError.value = api.errorMessage(error, "The student register could not be loaded.");
  } finally {
    loading.value = false;
  }
}

async function requestIdentityCardForSelectedStudent() {
  if (!selectedStudent.value || selectedStudentCurrentIdentityCard.value) return;
  const confirmed = await Swal.fire({
    icon: "question",
    title: `Request an ID card for ${selectedStudent.value.studentNumber}?`,
    text: "The card will use the student's verified portrait and active programme enrolment.",
    showCancelButton: true,
    confirmButtonText: "Request ID card",
    confirmButtonColor: "#005baa",
  });
  if (!confirmed.isConfirmed) return;
  saving.value = true;
  try {
    const card = await api.request<StudentIdentityCardSummary>(
      `/api/student-records/identity-cards/students/${selectedStudent.value.id}`,
      {
        method: "POST",
        body: { reason: "Registry requested official student identity-card issue." },
      },
    );
    identityCards.value = [card, ...identityCards.value];
    await Swal.fire({
      icon: "success",
      title: "Identity card requested",
      text: "Documents and Reporting will generate the versioned official PDF.",
      confirmButtonColor: "#005baa",
    });
  } catch (error) {
    await showError("Identity card could not be requested", api.errorMessage(error));
  } finally {
    saving.value = false;
  }
}

function replaceIdentityCard(updated: StudentIdentityCardSummary) {
  const index = identityCards.value.findIndex((card) => card.id === updated.id);
  if (index >= 0) identityCards.value.splice(index, 1, updated);
  else identityCards.value.unshift(updated);
}

async function cancelSelectedIdentityCard() {
  const card = selectedStudentCurrentIdentityCard.value;
  if (!card) return;
  const result = await Swal.fire({
    icon: "warning",
    title: `Cancel ${card.cardNumber}?`,
    input: "textarea",
    inputLabel: "Cancellation reason",
    inputPlaceholder: "Record the evidence and reason for invalidating this card",
    showCancelButton: true,
    confirmButtonText: "Cancel card",
    confirmButtonColor: "#b42318",
    inputValidator: (value) => (!value?.trim() ? "A cancellation reason is required." : undefined),
  });
  if (!result.isConfirmed || !result.value?.trim()) return;
  saving.value = true;
  try {
    replaceIdentityCard(
      await api.request<StudentIdentityCardSummary>(
        `/api/student-records/identity-cards/${card.id}/cancel`,
        { method: "POST", body: { reason: result.value.trim() } },
      ),
    );
    await Swal.fire({
      icon: "success",
      title: "Identity card cancelled",
      text: "The invalidation is retained in the card lifecycle history.",
      confirmButtonColor: "#005baa",
    });
  } catch (error) {
    await showError("Identity card could not be cancelled", api.errorMessage(error));
  } finally {
    saving.value = false;
  }
}

async function recordSelectedIdentityCardReprint() {
  const card = selectedStudentIdentityCard.value;
  if (!card || card.status !== "ISSUED" || !card.generatedDocumentId) return;
  const result = await Swal.fire({
    icon: "question",
    title: `Authorise reprint of ${card.cardNumber}?`,
    input: "textarea",
    inputLabel: "Reprint reason",
    inputPlaceholder: "Record why another physical copy is required",
    showCancelButton: true,
    confirmButtonText: "Record and open PDF",
    confirmButtonColor: "#005baa",
    inputValidator: (value) => (!value?.trim() ? "A reprint reason is required." : undefined),
  });
  if (!result.isConfirmed || !result.value?.trim()) return;
  saving.value = true;
  try {
    await api.request<StudentIdentityCardSummary>(
      `/api/student-records/identity-cards/${card.id}/reprint`,
      { method: "POST", body: { reason: result.value.trim() } },
    );
    const download = await api.request<OfficialDocumentDownload>(
      `/api/documents/${card.generatedDocumentId}/download?disposition=inline`,
    );
    window.open(download.downloadUrl, "_blank", "noopener,noreferrer");
  } catch (error) {
    await showError("Identity-card reprint could not be opened", api.errorMessage(error));
  } finally {
    saving.value = false;
  }
}

async function selectStudent(student: StudentProfileSummary) {
  selectedStudent.value = student;
  loadingStudent.value = true;
  try {
    studentRequests.value = await api.request<PageSummary<StudentLifecycleRequestSummary>>(
      `/api/student-records/students/${student.id}/lifecycle-requests?page=0&size=25`,
    );
  } catch (error) {
    await showError("Student history could not be loaded", api.errorMessage(error));
  } finally {
    loadingStudent.value = false;
  }
}

function openLifecycleRequest(kind: "STATUS_CHANGE" | "STUDENT_TYPE_CHANGE") {
  if (!selectedStudent.value) return;
  requestKind.value = kind;
  Object.assign(requestForm, {
    requestedStatus:
      selectedStudent.value.status === "PROVISIONING" ? "ACTIVE" : selectedStudent.value.status,
    requestedStudentType: selectedStudent.value.studentType,
    effectiveFrom: new Date().toISOString().slice(0, 10),
    effectiveUntil: "",
    reason: "",
  });
  requestModalOpen.value = true;
}

async function submitLifecycleRequest() {
  if (!selectedStudent.value || !requestForm.reason.trim()) return;
  saving.value = true;
  try {
    const path =
      requestKind.value === "STATUS_CHANGE"
        ? `/api/student-records/students/${selectedStudent.value.id}/lifecycle-requests/status`
        : `/api/student-records/students/${selectedStudent.value.id}/lifecycle-requests/type`;
    const body =
      requestKind.value === "STATUS_CHANGE"
        ? {
            requestedStatus: requestForm.requestedStatus,
            effectiveFrom: requestForm.effectiveFrom || null,
            effectiveUntil: requestForm.effectiveUntil || null,
            reason: requestForm.reason,
          }
        : { requestedStudentType: requestForm.requestedStudentType, reason: requestForm.reason };
    await api.request<StudentLifecycleRequestSummary>(path, { method: "POST", body });
    requestModalOpen.value = false;
    await Swal.fire({
      icon: "success",
      title: "Lifecycle change requested",
      text: "A Sysadmin may decide their own request. Other requesters need a different checker.",
      confirmButtonColor: "#005baa",
    });
    await Promise.all([loadWorkspace(), selectStudent(selectedStudent.value)]);
  } catch (error) {
    await showError("Lifecycle request could not be created", api.errorMessage(error));
  } finally {
    saving.value = false;
  }
}

async function decideRequest(
  request: StudentLifecycleRequestSummary,
  action: "approve" | "reject",
) {
  const result = await Swal.fire({
    icon: action === "approve" ? "question" : "warning",
    title: `${action === "approve" ? "Approve" : "Reject"} ${formatRequestTarget(request)}?`,
    text:
      action === "approve"
        ? "Approval applies the change immediately and records your decision."
        : "The student record will remain unchanged.",
    input: "textarea",
    inputLabel: "Decision reason",
    inputPlaceholder: "Record the evidence and reason for this decision",
    showCancelButton: true,
    confirmButtonText: action === "approve" ? "Approve and apply" : "Reject request",
    confirmButtonColor: action === "approve" ? "#005baa" : "#b42318",
    inputValidator: (value) => (!value?.trim() ? "A decision reason is required." : undefined),
  });
  if (!result.isConfirmed || !result.value?.trim()) return;
  saving.value = true;
  try {
    await api.request<StudentLifecycleRequestSummary>(
      `/api/student-records/students/lifecycle-requests/${request.id}/${action}`,
      { method: "POST", body: { reason: result.value.trim(), expectedVersion: request.version } },
    );
    await Swal.fire({
      icon: "success",
      title: action === "approve" ? "Lifecycle change applied" : "Lifecycle request rejected",
      confirmButtonColor: "#005baa",
    });
    await loadWorkspace();
    if (selectedStudent.value?.id === request.studentId) {
      const refreshed = await api.request<StudentProfileSummary>(
        `/api/student-records/students/${request.studentId}`,
      );
      await selectStudent(refreshed);
    }
  } catch (error) {
    await showError("Lifecycle request could not be decided", api.errorMessage(error));
  } finally {
    saving.value = false;
  }
}

function changePage(direction: -1 | 1) {
  page.value += direction;
  void loadWorkspace();
}

function formatRequestTarget(request: StudentLifecycleRequestSummary) {
  return title(request.requestedStatus ?? request.requestedStudentType ?? request.requestType);
}

function title(value?: string | null) {
  if (!value) return "Not captured";
  return value
    .toLowerCase()
    .replaceAll("_", " ")
    .replace(/\b\w/g, (letter) => letter.toUpperCase());
}

function tone(value: string) {
  if (["ACTIVE", "APPLIED", "GRADUATED", "ISSUED"].includes(value)) return "success" as const;
  if (
    [
      "SUSPENDED",
      "WITHDRAWN",
      "DECEASED",
      "EXPELLED",
      "REJECTED",
      "LOST",
      "STOLEN",
      "FAILED",
      "CANCELLED",
    ].includes(value)
  )
    return "error" as const;
  if (["PENDING", "DEFERRED", "PROVISIONING", "REQUESTED", "GENERATING"].includes(value))
    return "warning" as const;
  return "neutral" as const;
}

function emptyPage<T>(): PageSummary<T> {
  return {
    content: [],
    totalElements: 0,
    totalPages: 0,
    number: 0,
    size: 25,
    first: true,
    last: true,
  };
}
</script>

<template>
  <UDashboardPanel>
    <template #header>
      <UDashboardNavbar title="Student register">
        <template #right>
          <UButton
            icon="i-lucide-refresh-cw"
            label="Refresh"
            color="neutral"
            variant="outline"
            :loading="loading"
            @click="loadWorkspace"
          />
        </template>
      </UDashboardNavbar>
      <UDashboardToolbar>
        <template #left>
          <span class="text-sm text-muted">
            {{ students.totalElements }} governed student records ·
            {{ pendingRequests.totalElements }} pending lifecycle decisions
          </span>
        </template>
      </UDashboardToolbar>
    </template>

    <template #body>
      <div class="space-y-5 p-4 sm:p-6">
        <UAlert
          v-if="loadError"
          color="error"
          variant="soft"
          title="Student register unavailable"
          :description="loadError"
        />

        <section v-if="canApprove" class="space-y-3">
          <div>
            <p class="text-xs font-semibold uppercase tracking-wide text-primary">Maker–checker</p>
            <h2 class="mt-1 text-lg font-semibold text-highlighted">Pending lifecycle decisions</h2>
            <p class="text-sm text-muted">
              Only a Sysadmin may approve their own status or student-type change.
            </p>
          </div>
          <div class="grid gap-3 lg:grid-cols-2">
            <UCard v-for="request in pendingRequests.content" :key="request.id">
              <div class="flex items-start justify-between gap-3">
                <div>
                  <p class="font-semibold text-highlighted">
                    <EmhareCompactRecordLink
                      kind="student-lifecycle-requests"
                      :record-id="request.id"
                    >
                      {{ request.studentName }}
                    </EmhareCompactRecordLink>
                  </p>
                  <p class="font-mono text-xs text-primary">{{ request.studentNumber }}</p>
                </div>
                <EmhareStatusPill label="Pending" tone="warning" />
              </div>
              <p class="mt-4 text-sm font-medium">{{ formatRequestTarget(request) }}</p>
              <p class="mt-1 text-sm text-muted">{{ request.reason }}</p>
              <div class="mt-4 flex justify-end gap-2">
                <UButton
                  label="Reject"
                  color="error"
                  variant="outline"
                  :loading="saving"
                  @click="decideRequest(request, 'reject')"
                />
                <UButton
                  label="Approve and apply"
                  icon="i-lucide-badge-check"
                  :loading="saving"
                  @click="decideRequest(request, 'approve')"
                />
              </div>
            </UCard>
            <UAlert
              v-if="!pendingRequests.content.length"
              color="success"
              variant="soft"
              title="No lifecycle decisions are waiting"
              description="New status and student-type requests will appear here."
            />
          </div>
        </section>

        <section
          v-if="canRead"
          class="grid gap-5 xl:grid-cols-[minmax(0,1.25fr)_minmax(24rem,0.75fr)]"
        >
          <div class="overflow-hidden rounded-xl border border-muted bg-default">
            <div class="border-b border-muted p-4">
              <p class="text-xs font-semibold uppercase tracking-wide text-primary">
                Institution register
              </p>
              <h2 class="mt-1 text-lg font-semibold text-highlighted">Students</h2>
            </div>
            <div class="overflow-x-auto">
              <table class="min-w-full divide-y divide-muted text-sm">
                <thead class="bg-elevated/60 text-left text-xs uppercase tracking-wide text-muted">
                  <tr>
                    <th class="px-4 py-3">Student</th>
                    <th class="px-4 py-3">Type</th>
                    <th class="px-4 py-3">Status</th>
                    <th class="px-4 py-3">Contact</th>
                    <th class="px-4 py-3"><span class="sr-only">Open</span></th>
                  </tr>
                </thead>
                <tbody class="divide-y divide-muted">
                  <tr
                    v-for="student in students.content"
                    :key="student.id"
                    class="hover:bg-elevated/40"
                  >
                    <td class="px-4 py-3">
                      <p class="font-medium text-highlighted">
                        <EmhareCompactRecordLink kind="students" :record-id="student.id">
                          {{
                            [student.firstName, student.middleNames, student.lastName]
                              .filter(Boolean)
                              .join(" ") || student.studentNumber
                          }}
                        </EmhareCompactRecordLink>
                      </p>
                      <p class="font-mono text-xs text-primary">{{ student.studentNumber }}</p>
                    </td>
                    <td class="px-4 py-3">{{ title(student.studentType) }}</td>
                    <td class="px-4 py-3">
                      <EmhareStatusPill
                        :label="title(student.status)"
                        :tone="tone(student.status)"
                      />
                    </td>
                    <td class="px-4 py-3">
                      <p>{{ student.primaryEmail }}</p>
                      <p class="text-xs text-muted">{{ student.primaryPhone || "No phone" }}</p>
                    </td>
                    <td class="px-4 py-3">
                      <UButton
                        label="Open"
                        color="neutral"
                        variant="outline"
                        @click="selectStudent(student)"
                      />
                    </td>
                  </tr>
                  <tr v-if="!loading && !students.content.length">
                    <td colspan="5" class="px-4 py-12 text-center text-muted">
                      No student records are available.
                    </td>
                  </tr>
                </tbody>
              </table>
            </div>
            <div class="flex items-center justify-between border-t border-muted p-4">
              <span class="text-sm text-muted"
                >Page {{ students.totalPages ? page + 1 : 0 }} of {{ students.totalPages }}</span
              >
              <div class="flex gap-2">
                <UButton
                  label="Previous"
                  color="neutral"
                  variant="outline"
                  :disabled="page === 0"
                  @click="changePage(-1)"
                />
                <UButton
                  label="Next"
                  color="neutral"
                  variant="outline"
                  :disabled="page + 1 >= students.totalPages"
                  @click="changePage(1)"
                />
              </div>
            </div>
          </div>

          <UCard>
            <EmhareFeedbackState
              v-if="!selectedStudent"
              state="empty"
              title="Select a student"
              description="Open a record to inspect governed profile and lifecycle history."
            />
            <template v-else>
              <div class="flex items-start justify-between gap-3">
                <div>
                  <p class="font-mono text-xs text-primary">{{ selectedStudent.studentNumber }}</p>
                  <h2 class="mt-1 text-lg font-semibold">
                    {{
                      [
                        selectedStudent.firstName,
                        selectedStudent.middleNames,
                        selectedStudent.lastName,
                      ]
                        .filter(Boolean)
                        .join(" ")
                    }}
                  </h2>
                </div>
                <EmhareStatusPill
                  :label="title(selectedStudent.status)"
                  :tone="tone(selectedStudent.status)"
                />
              </div>
              <EmhareDescriptionList
                class="mt-5"
                :items="[
                  { label: 'Student type', value: title(selectedStudent.studentType) },
                  { label: 'Effective from', value: selectedStudent.statusEffectiveFrom },
                  { label: 'Effective until', value: selectedStudent.statusEffectiveUntil },
                  { label: 'Residential address', value: selectedStudent.residentialAddress },
                  { label: 'Emergency contact', value: selectedStudent.emergencyContactName },
                  { label: 'Emergency phone', value: selectedStudent.emergencyContactPhone },
                  { label: 'Next of kin', value: selectedStudent.nextOfKinName },
                  { label: 'Medical information', value: selectedStudent.medicalInformation },
                ]"
              />
              <div
                v-if="canManageIdentityCards"
                class="mt-5 rounded-lg border border-muted bg-elevated/40 p-4"
              >
                <div class="flex items-start justify-between gap-3">
                  <div>
                    <p class="text-xs font-semibold uppercase tracking-wide text-primary">
                      Official identity card
                    </p>
                    <p v-if="selectedStudentIdentityCard" class="mt-1 font-mono text-sm">
                      <EmhareCompactRecordLink
                        kind="student-identity-cards"
                        :record-id="selectedStudentIdentityCard.id"
                      >
                        {{ selectedStudentIdentityCard.cardNumber }}
                      </EmhareCompactRecordLink>
                    </p>
                    <p v-else class="mt-1 text-sm text-muted">
                      No card has been requested for this student.
                    </p>
                  </div>
                  <EmhareStatusPill
                    v-if="selectedStudentIdentityCard"
                    :label="title(selectedStudentIdentityCard.status)"
                    :tone="tone(selectedStudentIdentityCard.status)"
                  />
                </div>
                <p v-if="selectedStudentIdentityCard" class="mt-3 text-xs text-muted">
                  {{ selectedStudentIdentityCard.programmeName }} · valid until
                  {{ selectedStudentIdentityCard.expiryDate }}
                </p>
                <UAlert
                  v-else-if="!selectedStudent.photoDocumentId"
                  class="mt-3"
                  color="warning"
                  variant="soft"
                  title="Verified portrait required"
                  description="Ask the student to upload a portrait and link it after Documents staff verify it."
                />
                <div class="mt-3 flex flex-wrap gap-2">
                  <UButton
                    v-if="!selectedStudentCurrentIdentityCard"
                    :label="
                      selectedStudentIdentityCard
                        ? 'Request replacement'
                        : 'Request official ID card'
                    "
                    icon="i-lucide-id-card"
                    :disabled="!selectedStudent.photoDocumentId"
                    :loading="saving"
                    @click="requestIdentityCardForSelectedStudent"
                  />
                  <UButton
                    v-if="selectedStudentIdentityCard?.status === 'ISSUED'"
                    label="Record reprint"
                    icon="i-lucide-printer"
                    color="neutral"
                    variant="outline"
                    :loading="saving"
                    @click="recordSelectedIdentityCardReprint"
                  />
                  <UButton
                    v-if="selectedStudentCurrentIdentityCard"
                    label="Cancel card"
                    icon="i-lucide-ban"
                    color="error"
                    variant="outline"
                    :loading="saving"
                    @click="cancelSelectedIdentityCard"
                  />
                </div>
              </div>
              <div v-if="canRequest" class="mt-5 flex flex-wrap gap-2 border-t border-muted pt-5">
                <UButton
                  label="Request status change"
                  icon="i-lucide-repeat-2"
                  @click="openLifecycleRequest('STATUS_CHANGE')"
                />
                <UButton
                  label="Request type change"
                  icon="i-lucide-tags"
                  color="neutral"
                  variant="outline"
                  @click="openLifecycleRequest('STUDENT_TYPE_CHANGE')"
                />
              </div>
              <div class="mt-5 border-t border-muted pt-5">
                <h3 class="font-semibold">Lifecycle history</h3>
                <p v-if="loadingStudent" class="mt-3 text-sm text-muted">
                  Loading lifecycle history…
                </p>
                <div v-else class="mt-3 space-y-3">
                  <article
                    v-for="request in studentRequests.content"
                    :key="request.id"
                    class="rounded-lg border border-muted p-3"
                  >
                    <div class="flex items-center justify-between gap-3">
                      <p class="font-medium">
                        <EmhareCompactRecordLink
                          kind="student-lifecycle-requests"
                          :record-id="request.id"
                        >
                          {{ formatRequestTarget(request) }}
                        </EmhareCompactRecordLink>
                      </p>
                      <EmhareStatusPill
                        :label="title(request.requestStatus)"
                        :tone="tone(request.requestStatus)"
                      />
                    </div>
                    <p class="mt-1 text-sm text-muted">{{ request.reason }}</p>
                    <p v-if="request.decisionReason" class="mt-1 text-xs text-muted">
                      Decision: {{ request.decisionReason }}
                    </p>
                  </article>
                  <p v-if="!studentRequests.content.length" class="text-sm text-muted">
                    No lifecycle changes have been requested.
                  </p>
                </div>
              </div>
            </template>
          </UCard>
        </section>
      </div>
    </template>
  </UDashboardPanel>

  <UModal
    v-model:open="requestModalOpen"
    :title="
      requestKind === 'STATUS_CHANGE' ? 'Request status change' : 'Request student-type change'
    "
    description="This change requires approval before it takes effect."
  >
    <template #body>
      <form
        id="student-lifecycle-request-form"
        class="space-y-4"
        @submit.prevent="submitLifecycleRequest"
      >
        <UFormField v-if="requestKind === 'STATUS_CHANGE'" label="New status" required
          ><USelect
            v-model="requestForm.requestedStatus"
            :items="studentStatusItems"
            class="w-full"
        /></UFormField>
        <UFormField v-else label="New student type" required
          ><USelect
            v-model="requestForm.requestedStudentType"
            :items="studentTypeItems"
            class="w-full"
        /></UFormField>
        <div v-if="requestKind === 'STATUS_CHANGE'" class="grid gap-4 sm:grid-cols-2">
          <UFormField label="Effective from"
            ><UInput v-model="requestForm.effectiveFrom" type="date" class="w-full"
          /></UFormField>
          <UFormField label="Effective until"
            ><UInput v-model="requestForm.effectiveUntil" type="date" class="w-full"
          /></UFormField>
        </div>
        <UFormField label="Reason and evidence" required
          ><UTextarea v-model="requestForm.reason" :rows="4" class="w-full"
        /></UFormField>
      </form>
    </template>
    <template #footer>
      <div class="flex justify-end gap-2">
        <UButton
          label="Cancel"
          color="neutral"
          variant="outline"
          @click="requestModalOpen = false"
        /><UButton
          label="Submit for approval"
          type="submit"
          form="student-lifecycle-request-form"
          :loading="saving"
        />
      </div>
    </template>
  </UModal>
</template>
