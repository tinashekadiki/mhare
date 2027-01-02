<script setup lang="ts">
import { displayPhone } from "@emhare/portal-shell/utils/phone-number";
import { resolveActorNamesById } from "../../../utils/compact-audit-actors";
import { onBeforeUnmount } from "vue";
import EmhareAdmissionsNextAction from "@emhare/portal-shell/components/domain/admissions/EmhareAdmissionsNextAction.vue";
import EmhareApplicationPaymentVerification from "@emhare/portal-shell/components/domain/finance/EmhareApplicationPaymentVerification.vue";
import EmhareJobProgress from "@emhare/portal-shell/components/feedback/EmhareJobProgress.vue";
import { expandDocumentEvidence } from "@emhare/portal-shell/utils/admissions-document-evidence";
import Swal from "sweetalert2";
import { escapeHtml } from "@emhare/portal-shell/composables/useEmhareConfirm";
import type {
  ApplicantApplicationWorkspace,
  ApplicantQualificationSitting,
  ApplicantReferee,
  ApplicationDocumentRequirementState,
  ApplicationWorkspaceSection,
  AdmissionsApplicationSummary,
  AdmissionsApplicationWorkflowProgress,
  AdmissionsApplicationWorkflowStage,
  AdmissionsWorkItemCase,
  AdmissionsOfferDocumentVersion,
} from "@emhare/portal-shell/types/admissions";
import type {
  OfficialDocumentDownload,
  UploadedDocumentDownload,
} from "@emhare/portal-shell/types/documents";

definePageMeta({ layout: "dashboard", breadcrumbLabel: "Application details" });

const route = useRoute();
const api = useEmhareApi();
const auth = useEmhareAuth();
const { confirmAction, showError, showSuccess } = useEmhareConfirm();

const workspace = ref<ApplicantApplicationWorkspace | null>(null);
const workItem = ref<AdmissionsWorkItemCase | null>(null);
const workflowActionLoading = ref(false);
const loading = ref(false);
const refreshing = ref(false);
const loadError = ref("");
const returningToDraft = ref(false);
const identityNameDecisionWorking = ref(false);
const selectedDocument = ref<ApplicationDocumentRequirementState | null>(null);
const documentDownload = ref<UploadedDocumentDownload | null>(null);
const loadingDocumentPreview = ref(false);
const documentPreviewError = ref("");
const downloadingDocument = ref(false);
const savingDocumentDecision = ref(false);
const verifyingAllDetails = ref(false);
const savingQualificationId = ref<string | null>(null);
const openingOfferDocument = ref(false);
const offerDocumentPollIntervalMs = 1000;
const maximumOfferDocumentPolls = 30;
const generationBusy = ref(false);
const generationState = ref("");
const generationDetail = ref("");
const pendingDocument = ref<string>();
const historyOpen = ref(false);
const historyPage = ref(1);
const historyTotal = ref(0);
const historyRows = ref<AdmissionsOfferDocumentVersion[]>([]);
const historyBusy = ref(false);
let historyRequest = 0;
let caseRequest = 0;
let generationRequest = 0;
let stopDelay: (() => void) | undefined;
let pendingTab: Window | null = null;

type OfferDocumentGenerationResult = {
  id: string;
  documentVersion: number;
  status: string;
  generatedDocumentId?: string | null;
  failureReason?: string | null;
};

const applicationId = computed(() => {
  const routeParameter = route.params.applicationId;
  return Array.isArray(routeParameter) ? (routeParameter[0] ?? "") : (routeParameter ?? "");
});
const academicReviewAssignmentId = computed(() => {
  const queryValue = route.query.academicReviewAssignmentId;
  return Array.isArray(queryValue) ? (queryValue[0] ?? "") : (queryValue ?? "");
});
const isAcademicRecommendationProfile = computed(() => Boolean(academicReviewAssignmentId.value));
const returnToWorkflowPath = computed(() =>
  isAcademicRecommendationProfile.value
    ? "/operations/admissions-recommendations"
    : "/operations/admissions",
);

const application = computed(() => workspace.value?.application ?? null);
const canReadApplication = computed(
  () =>
    auth.hasPermission("ADMISSIONS_CASE_READ") ||
    auth.hasPermission("ADMISSIONS_APPLICATION_REVIEW") ||
    (application.value?.researchCase === true &&
      auth.hasPermission("ADMISSIONS_RESEARCH_CASE_READ")),
);
const paymentToVerify = computed(() => {
  const current = application.value;
  if (
    !current ||
    isAcademicRecommendationProfile.value ||
    !canReadApplication.value ||
    !["PENDING", "UNRATED"].includes(current.paymentClearanceStatus) ||
    !auth.hasPermission("FINANCE_APPLICATION_PAYMENT_READ") ||
    !auth.hasPermission("FINANCE_APPLICATION_PAYMENT_CONFIRM")
  )
    return null;
  const payment = current.payment;
  return payment?.status === "PENDING" && payment.financePaymentReferenceId && payment.reference
    ? payment
    : null;
});
const reviewDocumentRequirements = computed(() =>
  expandDocumentEvidence(workspace.value?.documents.requirements ?? []),
);
const profile = computed(() => workspace.value?.profile ?? null);
const identityNameCorrection = computed(() => workspace.value?.identityNameCorrection ?? null);
const completedSections = computed(
  () =>
    workspace.value?.sections.filter((section) => ["COMPLETE", "VERIFIED"].includes(section.status))
      .length ?? 0,
);
const documentCounts = computed(() => {
  const register = workspace.value?.documents;
  return {
    total: reviewDocumentRequirements.value.length,
    uploaded: reviewDocumentRequirements.value.filter((requirement) =>
      Boolean(requirement.documentId),
    ).length,
    pending: register?.pendingRequirementCodes.length ?? 0,
    missing: register?.missingRequirementCodes.length ?? 0,
    rejected: register?.rejectedRequirementCodes.length ?? 0,
  };
});
const previewIsImage = computed(
  () => documentDownload.value?.mimeType.startsWith("image/") ?? false,
);
const previewIsPdf = computed(() => documentDownload.value?.mimeType === "application/pdf");
const latestStoredOfferDocument = computed(
  () =>
    workItem.value?.documentVersions.find(
      (document) => document.status === "STORED" && Boolean(document.generatedDocumentId),
    ) ?? null,
);
const applicantInitials = computed(() => {
  if (!profile.value) return "AP";
  return `${profile.value.firstName.charAt(0)}${profile.value.lastName.charAt(0)}`.toUpperCase();
});
const qualificationsAwaitingDecision = computed(
  () =>
    workspace.value?.qualifications.filter(
      (qualification) => qualification.verificationStatus === "CAPTURED",
    ) ?? [],
);
const applicationDetailsComplete = computed(
  () =>
    workspace.value?.readyForSubmission ||
    (application.value?.status !== "DRAFT" &&
      workspace.value?.workflowProgress.stages.some(
        (stage) => stage.code === "VERIFICATION" && stage.state === "COMPLETED",
      )),
);
const pendingVerificationDocuments = computed(() =>
  Array.from(
    new Map(
      reviewDocumentRequirements.value
        .filter((document) => document.state === "PENDING" && document.documentId)
        .map((document) => [document.documentId, document]),
    ).values(),
  ),
);
const canVerifyQualifications = computed(
  () =>
    (Boolean(application.value?.researchCase) &&
      auth.hasPermission("ADMISSIONS_RESEARCH_QUALIFICATION_VERIFY")) ||
    auth.hasPermission("ADMISSIONS_QUALIFICATION_VERIFY") ||
    auth.hasPermission("ADMISSIONS_APPLICATION_REVIEW"),
);
const canVerifyDocuments = computed(
  () =>
    (Boolean(application.value?.researchCase) &&
      auth.hasPermission("DOCUMENTS_RESEARCH_APPLICATION_EVIDENCE_VERIFY")) ||
    auth.hasPermission("DOCUMENTS_APPLICATION_EVIDENCE_VERIFY") ||
    auth.hasPermission("ADMISSIONS_APPLICATION_REVIEW"),
);
const canVerifyAllDetails = computed(
  () =>
    !isAcademicRecommendationProfile.value &&
    canVerifyQualifications.value &&
    (!pendingVerificationDocuments.value.length || canVerifyDocuments.value) &&
    ["SUBMITTED", "UNDER_REVIEW"].includes(application.value?.status ?? "") &&
    (pendingVerificationDocuments.value.length > 0 ||
      qualificationsAwaitingDecision.value.length > 0),
);

const programmeRequirementsRoute = computed(() => ({
  path: "/operations/programme-requirements",
  query: {
    programmeId: application.value?.programmeChoices[0]?.programmeId,
    applicationTypeId: application.value?.applicationTypeId,
    intakeId: application.value?.intakeId,
  },
}));
const activeDetailTab = ref("personal");
const detailTabs = computed(() => [
  { slot: "personal", label: "Personal Details" },
  { slot: "programmes", label: "Programmes" },
  { slot: "academics", label: "Academics" },
  { slot: "supporting", label: "Supporting Details" },
  { slot: "documents", label: "Documents" },
  { slot: "sections", label: "Sections" },
  ...(workItem.value?.offer ? [{ slot: "offer", label: "Offer" }] : []),
  { slot: "audit", label: "Audit" },
]);

const auditEvents = computed(() => workItem.value?.auditHistory ?? []);
const actorNames = ref<Record<string, string>>({});
watch([activeDetailTab, auditEvents], async ([tab, events], previous, onCleanup) => {
  actorNames.value = {};
  if (tab !== "audit" || !events.length) return;
  let current = true;
  onCleanup(() => {
    current = false;
  });
  const names = await resolveActorNamesById(
    events.map((event) => event.changedByUserId),
    {
      currentUser: auth.currentUserProfile?.value?.user,
      canReadDirectory: auth.hasPermission("CORE_AUDIT_READ"),
      lookup: (ids) =>
        api.request<Record<string, string>>(
          "/api/core/audit-actors?ids=" + encodeURIComponent(ids.join(",")),
        ),
    },
  );
  if (current) actorNames.value = names;
});

const inspectedStage = ref("");
const actionPanel = ref<HTMLElement>();
const currentStage = computed(() =>
  workspace.value?.workflowProgress.stages.find(
    (stage) =>
      stage.state === "CURRENT" &&
      stage.code === workspace.value?.workflowProgress.currentStageCode,
  ),
);
function stageTab(code: string) {
  switch (code) {
    case "VERIFICATION":
      return !pendingVerificationDocuments.value.length &&
        qualificationsAwaitingDecision.value.length
        ? "academics"
        : "documents";
    case "ADMISSION_DECISION":
      return "programmes";
    case "ACADEMIC_REVIEW":
      return "academics";
    case "OFFER":
      return workItem.value?.offer ? "offer" : "programmes";
    case "RESPONSE":
      return workItem.value?.offer ? "offer" : "audit";
    default:
      return "audit";
  }
}
async function inspectStage(code: string) {
  inspectedStage.value = code;
  activeDetailTab.value = stageTab(code);
  await nextTick();
  const target = actionPanel.value ?? detailsPanel.value;
  target?.focus({ preventScroll: true });
  target?.scrollIntoView({ block: "nearest" });
}
const detailsPanel = ref<HTMLElement>();
async function reviewEvidence(tab: "documents" | "academics") {
  activeDetailTab.value = tab;
  await nextTick();
  detailsPanel.value?.scrollIntoView({ block: "start" });
  detailsPanel.value
    ?.querySelector<HTMLElement>('[role="tab"][aria-selected="true"]')
    ?.focus({ preventScroll: true });
}

useHead({ title: "Admissions review" });

onMounted(loadApplication);
watch(applicationId, (currentId, previousId) => {
  if (previousId && currentId !== previousId) {
    caseRequest++;
    inspectedStage.value = "";
    activeDetailTab.value = "personal";
    resetOfferProgress();
    workItem.value = null;
    workspace.value = null;
    void loadApplication();
  }
});

async function loadApplication(
  options: {
    background?: boolean;
    preferredDocumentId?: string | null;
    decisionSaved?: boolean;
  } = {},
) {
  if (!applicationId.value) return;
  const ticket = ++caseRequest;
  if (options.background) refreshing.value = true;
  else loading.value = true;
  loadError.value = "";

  try {
    const loadedCase = await api.request<AdmissionsWorkItemCase>(
      `/api/admissions/work-items/${applicationId.value}`,
    );
    if (ticket !== caseRequest) return;
    if (workItem.value?.offer && workItem.value.offer.id !== loadedCase.offer?.id)
      resetOfferProgress();
    if (activeDetailTab.value === "offer" && !loadedCase.offer) activeDetailTab.value = "personal";
    workItem.value = loadedCase;
    workspace.value = loadedCase.workspace;
    const pending = loadedCase.documentVersions?.[0];
    if (
      pending?.status === "REQUESTED" &&
      can("GENERATE_OFFER_DOCUMENT") &&
      !generationBusy.value
    ) {
      pendingDocument.value = pending.id;
      void monitorOfferDocument(false);
    } else if (
      pendingDocument.value &&
      !generationBusy.value &&
      pending?.id === pendingDocument.value
    ) {
      pendingDocument.value = undefined;
      generationState.value = pending.status === "STORED" ? "completed" : "failed";
      generationDetail.value =
        pending.status === "STORED"
          ? `Offer letter version ${pending.version} is ready.`
          : pending.failureReason || "The offer-letter PDF generation failed.";
    }
    synchronizeSelectedDocument(options.preferredDocumentId);
  } catch (error) {
    if (ticket !== caseRequest) return;
    // The last decision can end a faculty member's access to the case.
    if (
      options.decisionSaved &&
      (error as { response?: { status: number } })?.response?.status === 403
    ) {
      workspace.value = null;
      workItem.value = null;
      await showSuccess("Admission decision recorded");
      await navigateTo(returnToWorkflowPath.value);
      return;
    }
    loadError.value = api.errorMessage(error, "The applicant application could not be loaded.");
  } finally {
    if (ticket === caseRequest) {
      loading.value = false;
      refreshing.value = false;
    }
  }
}

const workflowHandlers = {
  reviewDocuments: () => reviewEvidence("documents"),
  reviewQualifications: () => reviewEvidence("academics"),
  verifyAllDetails,
  recheckVerification,
  RECORD_ACADEMIC_RECOMMENDATION: recordRecommendation,
  RECORD_ADMISSION_DECISION: recordDecision,
  UPDATE_OFFER: updateOfferTerms,
  GENERATE_OFFER_DOCUMENT: generateOfferDocument,
  PUBLISH_AND_SEND: publishAndSend,
  RETRY_EMAIL: retryOfferEmail,
};
const currentChoiceId = computed(
  () =>
    workItem.value?.academicReview?.programmeChoiceId ??
    application.value?.programmeChoices[0]?.id ??
    "",
);
const can = (action: string) => workItem.value?.availableActions.includes(action) ?? false;
const programmeReviews = computed(() => workItem.value?.programmeReviews ?? []);

function programmeReview(choiceId: string) {
  return programmeReviews.value.find((programme) => programme.programmeChoiceId === choiceId);
}

const canReverse = (choiceId: string) =>
  programmeReview(choiceId)?.actions.includes("REVERSE_PROGRAMME_REJECTION") ?? false;

/** Another faculty's programme, shown greyed out to faculty staff (ADR-0035). */
const outOfScope = (choiceId: string) => programmeReview(choiceId)?.inScope === false;

type ProgrammeOption = { id: string; label: string; enabled: boolean; note: string };

/**
 * Programmes a recommendation, decision or return can apply to. Open programmes the caller
 * cannot act on are listed but disabled, so the reviewer sees the other faculties' programmes.
 */
function programmeOptions(action: string): ProgrammeOption[] {
  const open = programmeReviews.value.filter(
    (programme) =>
      programme.actions.includes(action) ||
      (programme.choiceStatus === "UNDER_ACADEMIC_REVIEW" && programme.review),
  );
  if (!open.length && currentChoiceId.value) {
    return [
      {
        id: currentChoiceId.value,
        label: programmeChoiceLabel(currentChoiceId.value),
        enabled: true,
        note: "",
      },
    ];
  }
  return open.map((programme) => {
    const enabled = programme.actions.includes(action);
    return {
      id: programme.programmeChoiceId,
      label: `${programme.choiceRank}. ${programme.programmeCode} · ${programme.programmeName}`,
      enabled,
      note: enabled
        ? programme.owningAcademicUnitName
        : programme.inScope
          ? "Not available for this action yet"
          : `${programme.owningAcademicUnitName} · another faculty`,
    };
  });
}

function programmePickerHtml(programmes: ProgrammeOption[]) {
  const enabled = programmes.filter((programme) => programme.enabled);
  return `
    <fieldset class="mb-4">
      <legend class="mb-1 font-semibold">Programme</legend>
      ${programmes
        .map(
          (programme) => `
        <label class="flex items-start gap-3 py-2 ${programme.enabled ? "cursor-pointer" : "cursor-not-allowed opacity-50"}">
          <input type="radio" name="workflow-programme" class="mt-1 size-4 shrink-0 accent-uzazure-600" value="${escapeHtml(programme.id)}"${programme.enabled ? "" : " disabled"}${enabled.length === 1 && programme.enabled ? " checked" : ""} />
          <span><strong class="block font-medium">${escapeHtml(programme.label)}</strong>
            <span class="block text-sm">${escapeHtml(programme.note)}</span>
          </span>
        </label>`,
        )
        .join("")}
    </fieldset>`;
}

function selectedProgramme(form: HTMLElement) {
  return (
    form.querySelector<HTMLInputElement>('input[name="workflow-programme"]:checked')?.value ?? ""
  );
}
const reassignmentHistory = computed(() => workItem.value?.reassignmentHistory ?? []);

async function programmeAssigned() {
  await loadApplication({ background: true });
  await showSuccess("Programme assigned");
}

function assignmentReason(evidenceJson: string) {
  try {
    const reason = (JSON.parse(evidenceJson) as { reason?: unknown }).reason;
    return typeof reason === "string" ? reason : "";
  } catch {
    return "";
  }
}

function programmeChoiceLabel(choiceId: string | null) {
  if (!choiceId) return "No programme selected";
  const choice = application.value?.programmeChoices.find((candidate) => candidate.id === choiceId);
  return choice ? `${choice.programmeCode} · ${choice.programmeName}` : "Recorded programme choice";
}

async function runWorkflowAction(path: string, body?: Record<string, unknown>) {
  workflowActionLoading.value = true;
  try {
    await api.request(path, { method: "POST", ...(body ? { body } : {}) });
    await loadApplication({ background: true, decisionSaved: path.endsWith("/decision") });
  } catch (error) {
    await showError("Admissions action failed", api.errorMessage(error));
  } finally {
    workflowActionLoading.value = false;
  }
}

async function recordWorkflowDecision(
  title: string,
  action: string,
  endpoint: string,
  field: "recommendation" | "decision",
  options: { code: string; label: string; reason: string | ((choiceId: string) => string) }[],
) {
  const programmes = programmeOptions(action);
  const reasonFor = (option: (typeof options)[number], choiceId: string) =>
    typeof option.reason === "function" ? option.reason(choiceId) : option.reason;
  // With one actionable programme its basis is shown; otherwise the generic basis is.
  const enabledProgrammes = programmes.filter((programme) => programme.enabled);
  const onlyProgramme = enabledProgrammes.length === 1 ? enabledProgrammes[0]!.id : "";
  const hint = (option: (typeof options)[number]) => reasonFor(option, onlyProgramme);
  const result = await Swal.fire({
    title,
    html: `
      <div class="text-left text-base">
        ${programmePickerHtml(programmes)}
        <fieldset>
          <legend class="mb-1 font-semibold">Decision</legend>
          ${options
            .map(
              (option) => `
            <label class="flex cursor-pointer items-start gap-3 py-2">
              <input type="radio" name="workflow-decision" class="mt-1 size-4 shrink-0 accent-uzazure-600" value="${option.code}" />
              <span><strong class="block font-medium">${escapeHtml(option.label)}</strong>
                <span class="block text-sm">${escapeHtml(hint(option))}</span>
              </span>
            </label>`,
            )
            .join("")}
        </fieldset>
        <label for="workflow-note" class="mt-3 mb-1 block font-medium">Note (optional)</label>
        <textarea id="workflow-note" rows="3" maxlength="1000" aria-describedby="workflow-note-help" class="block w-full rounded-md border border-current/30 p-2"></textarea>
        <p id="workflow-note-help" class="mt-1 text-sm">Leave blank to use the reason shown under your decision.</p>
      </div>`,
    showCancelButton: true,
    focusConfirm: false,
    confirmButtonText: "Save decision",
    confirmButtonColor: "var(--color-uzazure-600)",
    preConfirm: () => {
      const form = Swal.getHtmlContainer()!;
      const choiceId = selectedProgramme(form);
      if (!choiceId) {
        Swal.showValidationMessage("Select a programme.");
        return false;
      }
      const code = form.querySelector<HTMLInputElement>(
        'input[name="workflow-decision"]:checked',
      )?.value;
      const selected = options.find((option) => option.code === code);
      if (!selected) {
        Swal.showValidationMessage("Select a decision.");
        return false;
      }
      const note = form.querySelector<HTMLTextAreaElement>("#workflow-note")!.value.trim();
      const reason = reasonFor(selected, choiceId);
      return {
        choiceId,
        body: {
          [field]: selected.code,
          // Preserve the API's minimum reason length without requiring a minimum note length.
          reason: !note ? reason : note.length < 10 ? `${reason} ${note}` : note,
        },
      };
    },
  });
  if (!result.isConfirmed) return;
  await runWorkflowAction(
    `/api/admissions/applications/${applicationId.value}/choices/${result.value.choiceId}/${endpoint}`,
    result.value.body,
  );
}

async function recordRecommendation() {
  await recordWorkflowDecision(
    "Academic recommendation",
    "RECORD_ACADEMIC_RECOMMENDATION",
    "academic-recommendation",
    "recommendation",
    [
      {
        code: "RECOMMEND_ADMIT",
        label: "Recommend admission",
        reason: "Academic qualifications meet programme requirements.",
      },
      {
        code: "RECOMMEND_REJECT",
        label: "Recommend rejection",
        reason: "Academic qualifications do not meet programme requirements.",
      },
    ],
  );
}

async function returnRecommendation() {
  const result = await Swal.fire({
    title: "Return academic recommendation",
    html: `
      <div class="text-left text-base">
        <p class="mb-3 text-sm">The academic reviewer will receive this programme again with your reason.</p>
        ${programmePickerHtml(programmeOptions("RETURN_ACADEMIC_RECOMMENDATION"))}
        <label for="workflow-return-reason" class="mb-1 block font-medium">What must be reconsidered?</label>
        <textarea id="workflow-return-reason" rows="3" maxlength="1000" placeholder="Give the reviewer a clear, actionable reason." class="block w-full rounded-md border border-current/30 p-2"></textarea>
      </div>`,
    showCancelButton: true,
    focusConfirm: false,
    confirmButtonText: "Return to reviewer",
    confirmButtonColor: "#b7791f",
    preConfirm: () => {
      const form = Swal.getHtmlContainer()!;
      const choiceId = selectedProgramme(form);
      if (!choiceId) {
        Swal.showValidationMessage("Select a programme.");
        return false;
      }
      const reason = form
        .querySelector<HTMLTextAreaElement>("#workflow-return-reason")!
        .value.trim();
      if (reason.length < 10) {
        Swal.showValidationMessage("Record at least 10 characters.");
        return false;
      }
      return { choiceId, reason };
    },
  });
  if (!result.isConfirmed) return;
  await runWorkflowAction(
    `/api/admissions/applications/${applicationId.value}/choices/${result.value.choiceId}/academic-recommendation/return`,
    { reason: result.value.reason },
  );
}

/** Reopen a rejected programme for a fresh recommendation and decision (ADR-0035). */
async function reverseRejection(choiceId: string) {
  const result = await Swal.fire({
    title: "Reverse rejection",
    html: `
      <div class="text-left text-base">
        <p class="mb-3 text-sm">${escapeHtml(programmeChoiceLabel(choiceId))} returns to faculty selection for a new recommendation and final decision. The original rejection stays in the audit history.</p>
        <label for="reversal-reason" class="mb-1 block font-medium">Reason for reversal</label>
        <textarea id="reversal-reason" rows="3" maxlength="1000" placeholder="For example, the Senate upheld the applicant's appeal." class="block w-full rounded-md border border-current/30 p-2"></textarea>
      </div>`,
    showCancelButton: true,
    focusConfirm: false,
    confirmButtonText: "Reverse rejection",
    confirmButtonColor: "#b7791f",
    preConfirm: () => {
      const reason = Swal.getHtmlContainer()!
        .querySelector<HTMLTextAreaElement>("#reversal-reason")!
        .value.trim();
      if (reason.length < 10) {
        Swal.showValidationMessage("Record at least 10 characters.");
        return false;
      }
      return reason;
    },
  });
  if (!result.isConfirmed) return;
  workflowActionLoading.value = true;
  try {
    await api.request(
      `/api/admissions/applications/${applicationId.value}/choices/${choiceId}/rejection-reversal`,
      { method: "POST", body: { reason: result.value } },
    );
    await loadApplication({ background: true });
    await showSuccess("Rejection reversed");
  } catch (error) {
    await showError("Rejection not reversed", api.errorMessage(error));
  } finally {
    workflowActionLoading.value = false;
  }
}

async function recordDecision() {
  const recommendationFor = (choiceId: string) =>
    programmeReview(choiceId)?.recommendation?.recommendation ??
    workItem.value?.academicRecommendation?.recommendation;
  await recordWorkflowDecision(
    "Final admission decision",
    "RECORD_ADMISSION_DECISION",
    "decision",
    "decision",
    [
      {
        code: "ADMIT",
        label: "Admit",
        reason: (choiceId) =>
          choiceId && recommendationFor(choiceId) === "RECOMMEND_ADMIT"
            ? "Accept the academic recommendation to admit."
            : "Programme requirements met on review.",
      },
      {
        code: "REJECT",
        label: "Reject this programme",
        reason: (choiceId) =>
          choiceId && recommendationFor(choiceId) === "RECOMMEND_REJECT"
            ? "Accept the academic recommendation to reject."
            : "Programme requirements not met on review.",
      },
    ],
  );
}

async function updateOfferTerms() {
  const offer = workItem.value?.offer;
  if (!offer) return;
  const dueDates = new Map(
    (offer.conditions ?? []).map((term) => [term.description, term.dueDate ?? ""]),
  );
  const result = await Swal.fire({
    title: "Offer terms",
    html: `
    <label class="swal2-label">Offer type</label><select id="offer-type" class="swal2-select"><option value="FIRM">Firm</option><option value="CONDITIONAL">Conditional</option></select>
    <p class="swal2-html-container">Acceptance, registration, orientation and commencement dates are taken from <strong>${escapeHtml(application.value?.intakeCode ?? "the intake")}</strong>.</p>
    <label for="offer-conditions">Conditions (one per line)</label><textarea id="offer-conditions" class="swal2-textarea"></textarea><div id="offer-condition-due-dates"></div>`,
    showCancelButton: true,
    confirmButtonText: "Save terms",
    confirmButtonColor: "var(--color-uzazure-600)",
    didOpen: () => {
      const type = document.querySelector<HTMLSelectElement>("#offer-type");
      const descriptions = document.querySelector<HTMLTextAreaElement>("#offer-conditions");
      const dates = document.querySelector<HTMLElement>("#offer-condition-due-dates");
      if (!type || !descriptions || !dates) return;
      type.value = offer.offerType ?? "FIRM";
      descriptions.value = offer.conditions?.length
        ? offer.conditions.map((term) => term.description).join("\n")
        : (offer.conditionsText ?? "");
      function displayDates() {
        if (!type || !descriptions || !dates) return;
        dates.replaceChildren();
        descriptions.disabled = type.value !== "CONDITIONAL";
        if (descriptions.disabled) return;
        for (const description of new Set(
          descriptions.value
            .split(/\r?\n/)
            .map((term) => term.trim())
            .filter(Boolean),
        )) {
          const label = document.createElement("label");
          label.className = "mt-2 block text-sm";
          label.textContent = "Due date (optional) · " + description + " ";
          const input = document.createElement("input");
          input.type = "date";
          input.value = dueDates.get(description) ?? "";
          input.addEventListener("input", () => dueDates.set(description, input.value));
          label.append(input);
          dates.append(label);
        }
      }
      type.addEventListener("change", displayDates);
      descriptions.addEventListener("input", displayDates);
      displayDates();
    },
    preConfirm: () => {
      const type = (document.getElementById("offer-type") as HTMLSelectElement).value;
      const conditions = (document.getElementById("offer-conditions") as HTMLTextAreaElement).value;
      return { type, conditions };
    },
  });
  if (!result.isConfirmed || !result.value) return;
  workflowActionLoading.value = true;
  try {
    await api.request(`/api/admissions/offers/${offer.id}`, {
      method: "PUT",
      body: {
        offerType: result.value.type,
        conditionsText: result.value.conditions || null,
        ...(result.value.type === "CONDITIONAL" &&
          [...dueDates.values()].some(Boolean) && {
            conditions: result.value.conditions
              .split(/\r?\n/)
              .map((line: string) => line.trim())
              .filter(Boolean)
              .map((description: string) => ({
                description,
                dueDate: dueDates.get(description) || null,
              })),
          }),
      },
    });
    await loadApplication({ background: true });
  } catch (error) {
    await showError("Offer terms could not be saved", api.errorMessage(error));
  } finally {
    workflowActionLoading.value = false;
  }
}

async function resolveOfferCondition(conditionId: string, resolution: "SATISFIED" | "WAIVED") {
  const offer = workItem.value?.offer;
  if (!offer || workflowActionLoading.value) return;
  const reply = await Swal.fire({
    title: resolution === "WAIVED" ? "Waive offer condition" : "Verify offer condition",
    input: "textarea",
    inputLabel: resolution === "WAIVED" ? "Authority and reason for waiver" : "Evidence checked",
    showCancelButton: true,
    inputValidator: (value) =>
      value.trim() ? undefined : "Record the evidence or authority for this decision.",
  });
  if (!reply.isConfirmed) return;
  await runWorkflowAction(`/api/admissions/offers/${offer.id}/conditions/${conditionId}/resolve`, {
    resolution,
    notes: reply.value.trim(),
  });
}

function resetOfferProgress() {
  generationRequest++;
  historyRequest++;
  stopDelay?.();
  pendingTab?.close();
  pendingTab = null;
  generationBusy.value = false;
  generationState.value = "";
  pendingDocument.value = undefined;
  historyOpen.value = false;
  historyBusy.value = false;
  historyRows.value = [];
  historyPage.value = 1;
  historyTotal.value = 0;
}
onBeforeUnmount(() => {
  caseRequest++;
  resetOfferProgress();
});

function documentsPath(offerId: string) {
  return `/api/admissions/work-items/${applicationId.value}/offers/${offerId}/documents`;
}
async function loadOfferHistory(page = 1) {
  const offer = workItem.value?.offer;
  if (!offer) return;
  const ticket = ++historyRequest;
  historyOpen.value = true;
  historyBusy.value = true;
  try {
    const result = await api.request<{
      items: AdmissionsOfferDocumentVersion[];
      totalElements: number;
    }>(`${documentsPath(offer.id)}?page=${page - 1}&size=25`);
    if (ticket !== historyRequest) return;
    historyPage.value = page;
    historyRows.value = result.items;
    historyTotal.value = result.totalElements;
  } catch (error) {
    if (ticket === historyRequest)
      await showError("Document history unavailable", api.errorMessage(error));
  } finally {
    if (ticket === historyRequest) historyBusy.value = false;
  }
}
function generateOfferDocument() {
  return monitorOfferDocument(true);
}
async function monitorOfferDocument(preview: boolean) {
  const offer = workItem.value?.offer;
  if (!offer || generationBusy.value || (!preview && !pendingDocument.value)) return;
  const ticket = ++generationRequest;
  const path = documentsPath(offer.id);
  const previewWindow = preview ? window.open("about:blank", "_blank") : null;
  if (previewWindow) previewWindow.opener = null;
  pendingTab = previewWindow;
  generationBusy.value = true;
  generationState.value = "queued";
  generationDetail.value = "Preparing the offer letter. You can continue working.";
  try {
    if (!pendingDocument.value) {
      const generation = await api.request<OfferDocumentGenerationResult>(
        `/api/admissions/offers/${offer.id}/document-generation`,
        { method: "POST" },
      );
      if (ticket !== generationRequest) return;
      pendingDocument.value = generation.id;
    }
    const id = pendingDocument.value;
    generationState.value = "running";
    for (let attempt = 0; attempt < maximumOfferDocumentPolls; attempt++) {
      const status = await api.request<AdmissionsOfferDocumentVersion>(
        `${path}/${encodeURIComponent(id)}`,
      );
      if (ticket !== generationRequest) return;
      if (status.id !== id)
        throw new Error("The returned document reference does not match this request.");
      if (status.status === "FAILED") {
        pendingDocument.value = undefined;
        throw new Error(status.failureReason || "The offer-letter PDF generation failed.");
      }
      if (status.status === "STORED") {
        pendingDocument.value = undefined;
        if (!status.generatedDocumentId)
          throw new Error("The generated offer letter was stored without a document reference.");
        generationState.value = "completed";
        generationDetail.value = `Offer letter version ${status.version} is ready.`;
        if (workItem.value) workItem.value.documentVersions = [status];
        if (historyOpen.value) void loadOfferHistory();
        // Refresh available workflow actions once after storage, never during status checks.
        void loadApplication({ background: true });
        if (!preview) return;
        const document = await api.request<OfficialDocumentDownload>(
          `/api/documents/${status.generatedDocumentId}/download?disposition=inline`,
        );
        if (ticket !== generationRequest) return;
        if (previewWindow) previewWindow.location.href = document.downloadUrl;
        else
          await showError(
            "Offer letter generated",
            "The PDF was generated, but the browser blocked its preview tab. Use Preview offer letter to open it.",
          );
        return;
      }
      generationDetail.value = `Preparing offer letter version ${status.version}. You can continue working.`;
      if (attempt + 1 < maximumOfferDocumentPolls)
        await new Promise<void>((resolve) => {
          const timer = window.setTimeout(() => {
            stopDelay = undefined;
            resolve();
          }, offerDocumentPollIntervalMs);
          stopDelay = () => {
            window.clearTimeout(timer);
            stopDelay = undefined;
            resolve();
          };
        });
      if (ticket !== generationRequest) return;
    }
    throw new Error("The offer letter is still being generated. Select Retry to check its status.");
  } catch (error) {
    if (ticket !== generationRequest) return;
    previewWindow?.close();
    const stored = generationState.value === "completed";
    if (!stored) {
      generationState.value = "failed";
      generationDetail.value = api.errorMessage(error);
    }
    if (preview)
      await showError(
        stored ? "Offer letter could not be opened" : "Offer letter could not be generated",
        api.errorMessage(error),
      );
  } finally {
    if (ticket === generationRequest) {
      pendingTab = null;
      generationBusy.value = false;
    }
  }
}
async function publishAndSend() {
  if (!workItem.value?.offer) return;
  const confirmed = await confirmAction({
    title: "Publish and send?",
    text: "The applicant will see the offer in the portal and receive an email without attachments.",
    confirmButtonText: "Publish and send",
    icon: "warning",
  });
  if (confirmed)
    await runWorkflowAction(`/api/admissions/offers/${workItem.value.offer.id}/publish-and-send`);
}
async function retryOfferEmail() {
  if (!workItem.value?.offer) return;
  const result = await Swal.fire({
    title: "Retry offer email",
    input: "textarea",
    showCancelButton: true,
    inputValidator: (value) =>
      value.trim().length >= 10 ? undefined : "Record at least 10 characters.",
    confirmButtonColor: "var(--color-uzazure-600)",
  });
  if (result.isConfirmed)
    await runWorkflowAction(`/api/admissions/offers/${workItem.value.offer.id}/email-retry`, {
      reason: result.value.trim(),
    });
}

async function recheckVerification() {
  await runWorkflowAction(
    `/api/admissions/applications/${applicationId.value}/verification/recheck`,
  );
}

async function verifyAllDetails() {
  if (!canVerifyAllDetails.value || verifyingAllDetails.value) return;
  const documents = [...pendingVerificationDocuments.value];
  const qualifications = [...qualificationsAwaitingDecision.value];
  const result = await Swal.fire({
    title: "Verify all details for this applicant?",
    text: `Confirm you have reviewed the applicant's details, uploaded evidence and captured results. This verifies ${documents.length} pending document(s) and ${qualifications.length} qualification sitting(s). Missing or rejected evidence, payment and duplicate checks are not overridden.`,
    input: "textarea",
    inputLabel: "Verification note (optional)",
    inputAttributes: { maxlength: "500" },
    icon: "question",
    showCancelButton: true,
    confirmButtonText: "Verify all details",
    confirmButtonColor: "var(--color-uzazure-600)",
  });
  if (!result.isConfirmed) return;
  const reason = String(result.value ?? "").trim() || null;
  verifyingAllDetails.value = true;
  try {
    for (const document of documents) {
      await api.request(`/api/documents/uploads/${document.documentId}/verify`, {
        method: "POST",
        body: { expectedVersion: document.documentVersion, comment: reason },
      });
    }
    for (const qualification of qualifications) {
      await api.request(
        `/api/admissions/applications/${applicationId.value}/qualifications/${qualification.id}/decision`,
        {
          method: "POST",
          body: { decision: "VERIFIED", reason, expectedVersion: qualification.version },
        },
      );
    }
    await api.request(`/api/admissions/applications/${applicationId.value}/verification/recheck`, {
      method: "POST",
    });
    await loadApplication({ background: true });
    await showSuccess(
      "Details verified",
      "Verification decisions have been saved. The current stage and any remaining blockers are shown on this case.",
    );
  } catch (error) {
    await loadApplication({ background: true });
    await showError(
      "Verification could not be completed",
      `${api.errorMessage(error)} Any completed decisions are retained; review the remaining items before retrying.`,
    );
  } finally {
    verifyingAllDetails.value = false;
  }
}

async function reviewReference(
  reference: ApplicantReferee,
  action: "VERIFIED" | "REJECTED" | "FOLLOW_UP",
) {
  if (!reference.invitationId || reference.invitationVersion == null) return;
  const followUp = action === "FOLLOW_UP";
  const reject = action === "REJECTED";
  const title = followUp
    ? "Send a new referee invitation?"
    : reject
      ? "Reject this reference?"
      : "Verify this reference?";
  const result = await Swal.fire({
    title,
    text: followUp
      ? "The referee will receive a new link for this application."
      : reference.fullName,
    ...(followUp
      ? {}
      : {
          input: "textarea" as const,
          inputLabel: reject
            ? "Reason for rejection (confidential)"
            : "Verification note (optional)",
          inputAttributes: { maxlength: "1000" },
          inputValidator: (value: string) =>
            reject && !value.trim() ? "Enter a rejection reason." : undefined,
        }),
    showCancelButton: true,
    confirmButtonText: followUp
      ? "Send invitation"
      : reject
        ? "Reject reference"
        : "Verify reference",
  });
  if (!result.isConfirmed) return;
  const path = `/api/admissions/applications/${applicationId.value}/reference-invitations/${reference.invitationId}`;
  await runWorkflowAction(`${path}/${followUp ? "follow-up" : "review"}`, {
    expectedVersion: reference.invitationVersion,
    ...(followUp ? {} : { decision: action, note: String(result.value ?? "").trim() || null }),
  });
}

async function recordQualificationDecision(
  qualification: Pick<ApplicantQualificationSitting, "id" | "level" | "version">,
  decision: "VERIFIED" | "REJECTED",
) {
  const verifying = decision === "VERIFIED";
  const result = await Swal.fire({
    title: verifying
      ? `Verify ${formatStatus(qualification.level)} evidence?`
      : `Reject ${formatStatus(qualification.level)} evidence?`,
    text: verifying
      ? "Confirm that the uploaded evidence and captured results match."
      : "The application will remain blocked until the applicant corrects this evidence and resubmits.",
    input: "textarea",
    inputLabel: verifying ? "Verification note (optional)" : "Rejection reason",
    inputPlaceholder: verifying
      ? "Record what was checked"
      : "Explain exactly what must be corrected",
    inputAttributes: { maxlength: "1000" },
    inputValidator: (value) =>
      !verifying && value.trim().length < 10
        ? "Record at least 10 characters explaining what must be corrected."
        : undefined,
    icon: verifying ? "question" : "warning",
    showCancelButton: true,
    confirmButtonText: verifying ? "Verify qualification" : "Reject qualification",
    cancelButtonText: "Cancel",
    confirmButtonColor: verifying ? "var(--color-uzazure-600)" : "#dc2626",
  });
  if (!result.isConfirmed) return;

  savingQualificationId.value = qualification.id;
  try {
    await api.request(
      `/api/admissions/applications/${applicationId.value}/qualifications/${qualification.id}/decision`,
      {
        method: "POST",
        body: {
          decision,
          reason: String(result.value ?? "").trim() || null,
          expectedVersion: qualification.version,
        },
      },
    );
    await loadApplication({ background: true });
    await showSuccess(
      verifying ? "Qualification verified" : "Qualification rejected",
      verifying
        ? "The workflow will advance automatically when every verification gate is clear."
        : "The recorded reason is retained with the application evidence.",
    );
  } catch (error) {
    await showError("Qualification decision could not be recorded", api.errorMessage(error));
  } finally {
    savingQualificationId.value = null;
  }
}

async function openOfferDocument(
  disposition: "inline" | "attachment",
  generatedDocumentId = latestStoredOfferDocument.value?.generatedDocumentId,
) {
  if (!generatedDocumentId) {
    await showError(
      "Offer letter is not available",
      "A stored offer-letter PDF has not been generated yet.",
    );
    return;
  }
  const documentWindow = window.open("about:blank", "_blank");
  if (!documentWindow) {
    await showError(
      "Offer letter could not be opened",
      "The browser blocked the document tab. Allow pop-ups for eMhare and try again.",
    );
    return;
  }
  documentWindow.opener = null;
  openingOfferDocument.value = true;
  try {
    const document = await api.request<OfficialDocumentDownload>(
      `/api/documents/${generatedDocumentId}/download?disposition=${disposition}`,
    );
    documentWindow.location.href = document.downloadUrl;
  } catch (error) {
    documentWindow.close();
    await showError("Offer letter could not be opened", api.errorMessage(error));
  } finally {
    openingOfferDocument.value = false;
  }
}

function synchronizeSelectedDocument(preferredDocumentId?: string | null) {
  const requirements = reviewDocumentRequirements.value;
  const currentDocumentId = preferredDocumentId ?? selectedDocument.value?.documentId;
  const nextDocument =
    requirements.find((requirement) => requirement.documentId === currentDocumentId) ??
    requirements.find((requirement) => requirement.state === "PENDING" && requirement.documentId) ??
    requirements.find((requirement) => requirement.documentId) ??
    requirements[0] ??
    null;

  if (!nextDocument) {
    selectedDocument.value = null;
    documentDownload.value = null;
    documentPreviewError.value = "";
    return;
  }

  const previewAlreadyLoaded =
    nextDocument.documentId && nextDocument.documentId === documentDownload.value?.documentId;
  selectedDocument.value = nextDocument;
  if (!previewAlreadyLoaded) loadDocumentPreview(nextDocument);
}

async function selectDocument(requirement: ApplicationDocumentRequirementState) {
  selectedDocument.value = requirement;
  await loadDocumentPreview(requirement);
}

async function loadDocumentPreview(requirement: ApplicationDocumentRequirementState) {
  documentDownload.value = null;
  documentPreviewError.value = "";
  if (!requirement.documentId) return;

  loadingDocumentPreview.value = true;
  try {
    documentDownload.value = await api.request<UploadedDocumentDownload>(
      `/api/documents/uploads/${requirement.documentId}/download?disposition=inline`,
    );
  } catch (error) {
    documentPreviewError.value = api.errorMessage(
      error,
      "The document preview could not be loaded.",
    );
  } finally {
    loadingDocumentPreview.value = false;
  }
}

async function returnApplicationToDraft() {
  if (!application.value) return;
  const result = await Swal.fire({
    title: "Return application to draft?",
    text: `${application.value.applicantName} will be able to make corrections and submit again.`,
    input: "textarea",
    inputLabel: "Required correction",
    inputPlaceholder: "Explain exactly what the applicant must edit",
    inputAttributes: { maxlength: "1000" },
    inputValidator: (value) =>
      value.trim().length >= 10
        ? undefined
        : "Record at least 10 characters explaining the required correction.",
    icon: "warning",
    showCancelButton: true,
    confirmButtonText: "Return to draft",
    cancelButtonText: "Cancel",
    confirmButtonColor: "var(--color-uzazure-600)",
  });
  if (!result.isConfirmed) return;

  returningToDraft.value = true;
  try {
    await api.request<AdmissionsApplicationSummary>(
      `/api/admissions/applications/${application.value.id}/return-to-draft`,
      { method: "POST", body: { reason: result.value.trim() } },
    );
    await loadApplication({ background: true });
    await showSuccess(
      "Application returned to draft",
      "The applicant can now edit the application and submit it again.",
    );
  } catch (error) {
    await showError("Application could not be returned to draft", api.errorMessage(error));
  } finally {
    returningToDraft.value = false;
  }
}

async function verifySelectedDocument() {
  const requirement = selectedDocument.value;
  if (!requirement?.documentId || requirement.state !== "PENDING") return;

  const result = await Swal.fire({
    title: "Verify this document?",
    text: `${requirement.requirementName} will be accepted as supporting evidence.`,
    input: "textarea",
    inputLabel: "Verification comment (optional)",
    inputPlaceholder: "Record what was checked and matched",
    inputAttributes: { maxlength: "500" },
    icon: "question",
    showCancelButton: true,
    confirmButtonText: "Verify document",
    cancelButtonText: "Cancel",
    confirmButtonColor: "var(--color-uzazure-600)",
  });
  if (!result.isConfirmed) return;

  await saveDocumentDecision("VERIFIED", String(result.value ?? "").trim() || null);
}

async function rejectSelectedDocument() {
  const requirement = selectedDocument.value;
  if (!requirement?.documentId || requirement.state !== "PENDING") return;

  const result = await Swal.fire({
    title: "Request a replacement?",
    text: `${requirement.requirementName} will be rejected and the applicant will receive the reason.`,
    input: "textarea",
    inputLabel: "Rejection reason",
    inputPlaceholder: "State the missing, unreadable, expired, or mismatched evidence",
    inputAttributes: { maxlength: "500" },
    inputValidator: (value) =>
      value.trim().length >= 10
        ? undefined
        : "Record at least 10 characters explaining what must be corrected.",
    icon: "warning",
    showCancelButton: true,
    confirmButtonText: "Request replacement",
    cancelButtonText: "Cancel",
    confirmButtonColor: "#dc2626",
  });
  if (!result.isConfirmed) return;

  await saveDocumentDecision("REJECTED", result.value.trim());
}

async function decideIdentityNameCorrection(decision: "approve" | "reject") {
  const correction = identityNameCorrection.value;
  if (!correction?.id || correction.status !== "REQUESTED") return;
  const approving = decision === "approve";
  const result = await Swal.fire({
    title: approving ? "Approve official-name correction?" : "Reject official-name correction?",
    text: approving
      ? "The application snapshot, applicant profile, Core account, and Keycloak profile will be synchronized to the document name."
      : "The registered account name will remain unchanged.",
    input: "textarea",
    inputLabel: approving ? "Approval reason and evidence checked" : "Rejection reason",
    inputPlaceholder: approving
      ? "Record the identity document and comparison completed"
      : "Explain what the applicant must correct",
    inputAttributes: { maxlength: "1000" },
    inputValidator: (value) =>
      value.trim().length >= 10 ? undefined : "Record at least 10 characters for the audit trail.",
    icon: approving ? "question" : "warning",
    showCancelButton: true,
    confirmButtonText: approving ? "Approve and synchronize" : "Reject correction",
    cancelButtonText: "Cancel",
    confirmButtonColor: approving ? "var(--color-uzazure-600)" : "#dc2626",
  });
  if (!result.isConfirmed) return;
  identityNameDecisionWorking.value = true;
  try {
    await api.request(`/api/admissions/identity-name-corrections/${correction.id}/${decision}`, {
      method: "POST",
      body: { reason: result.value.trim() },
    });
    await loadApplication({ background: true });
    await showSuccess(
      approving ? "Official name synchronized" : "Name correction rejected",
      approving
        ? "Admissions and the signed-in account now use the approved document name. The audit records retain both values."
        : "The applicant can review the reason and submit corrected evidence or a new request.",
    );
  } catch (error) {
    await showError(
      approving ? "Official name could not be synchronized" : "Correction could not be rejected",
      api.errorMessage(error),
    );
  } finally {
    identityNameDecisionWorking.value = false;
  }
}

async function saveDocumentDecision(
  decision: "VERIFIED" | "REJECTED",
  commentOrReason: string | null,
) {
  const requirement = selectedDocument.value;
  if (!requirement?.documentId) return;

  savingDocumentDecision.value = true;
  try {
    const action = decision === "VERIFIED" ? "verify" : "reject";
    const body =
      decision === "VERIFIED"
        ? { expectedVersion: requirement.documentVersion, comment: commentOrReason }
        : { expectedVersion: requirement.documentVersion, reason: commentOrReason };
    await api.request(`/api/documents/uploads/${requirement.documentId}/${action}`, {
      method: "POST",
      body,
    });
    await refreshDocumentProjection(requirement.documentId, decision);
    if (decision === "VERIFIED") {
      await showSuccess(
        "Document verified",
        `${requirement.requirementName} is now accepted evidence.`,
      );
    } else {
      await showSuccess(
        "Replacement requested",
        "The applicant will receive the recorded reason and can upload corrected evidence.",
      );
    }
  } catch (error) {
    await showError("Document decision could not be recorded", api.errorMessage(error));
  } finally {
    savingDocumentDecision.value = false;
  }
}

async function refreshDocumentProjection(
  documentId: string,
  expectedState: "VERIFIED" | "REJECTED",
) {
  for (let attempt = 0; attempt < 4; attempt += 1) {
    await loadApplication({ background: true, preferredDocumentId: documentId });
    const projectedDocument = reviewDocumentRequirements.value.find(
      (requirement) => requirement.documentId === documentId,
    );
    if (projectedDocument?.state === expectedState) return;
    await new Promise((resolve) => window.setTimeout(resolve, 200 * (attempt + 1)));
  }
}

async function downloadSelectedDocument(documentId = selectedDocument.value?.documentId) {
  if (!documentId) return;

  downloadingDocument.value = true;
  try {
    const download = await api.request<UploadedDocumentDownload>(
      `/api/documents/uploads/${documentId}/download`,
    );
    const link = window.document.createElement("a");
    link.href = download.downloadUrl;
    link.target = "_blank";
    link.rel = "noopener noreferrer";
    link.download = download.originalFileName;
    link.click();
  } catch (error) {
    await showError("Document could not be downloaded", api.errorMessage(error));
  } finally {
    downloadingDocument.value = false;
  }
}

async function expandDocumentPreview() {
  const download = documentDownload.value;
  if (!download) return;

  const previewTitle =
    selectedDocument.value?.fileName ??
    selectedDocument.value?.requirementName ??
    download.originalFileName;

  await Swal.fire({
    title: previewTitle,
    html: "<div data-expanded-document-preview></div>",
    width: "min(96vw, 88rem)",
    padding: "1rem",
    heightAuto: false,
    background: "#ffffff",
    color: "#0f172a",
    showConfirmButton: false,
    showCloseButton: true,
    closeButtonAriaLabel: "Close expanded document preview",
    customClass: {
      popup: "border-t-4 border-primary",
      title: "break-all pr-10 text-left text-xl",
      htmlContainer: "m-0 overflow-hidden rounded-lg border border-gray-200 bg-gray-50",
    },
    didOpen: () => {
      const popup = Swal.getPopup();
      if (popup) {
        popup.style.borderTop = "4px solid var(--color-uzazure-600)";
        popup.style.opacity = "1";
      }

      const title = Swal.getTitle();
      if (title) {
        title.style.margin = "0 0 0.75rem";
        title.style.paddingRight = "3rem";
        title.style.fontSize = "1.25rem";
        title.style.lineHeight = "1.5";
        title.style.textAlign = "left";
        title.style.wordBreak = "break-word";
      }

      const htmlContainer = Swal.getHtmlContainer();
      if (htmlContainer) htmlContainer.style.margin = "0";
      const previewHost = htmlContainer?.querySelector<HTMLElement>(
        "[data-expanded-document-preview]",
      );
      if (!previewHost) return;

      if (download.mimeType.startsWith("image/")) {
        const image = window.document.createElement("img");
        image.src = download.downloadUrl;
        image.alt = `${selectedDocument.value?.requirementName ?? "Application document"} expanded preview`;
        image.dataset.testid = "expanded-document-preview-image";
        image.style.cssText =
          "display:block;width:100%;height:min(78vh,56rem);object-fit:contain;background:#f8fafc;";
        previewHost.append(image);
        return;
      }

      if (download.mimeType === "application/pdf") {
        const frame = window.document.createElement("iframe");
        frame.src = download.downloadUrl;
        frame.title = `${selectedDocument.value?.requirementName ?? "Application document"} expanded preview`;
        frame.dataset.testid = "expanded-document-preview-frame";
        frame.style.cssText =
          "display:block;width:100%;height:min(78vh,56rem);border:0;background:white;";
        previewHost.append(frame);
        return;
      }

      const message = window.document.createElement("div");
      message.className =
        "flex min-h-80 items-center justify-center p-8 text-center text-sm text-gray-600";
      message.textContent =
        "A larger inline preview is not available for this file type. Download the document to review it.";
      previewHost.append(message);
    },
    willClose: () => {
      const expandedFrame = Swal.getHtmlContainer()?.querySelector<HTMLIFrameElement>(
        '[data-testid="expanded-document-preview-frame"]',
      );
      if (expandedFrame) expandedFrame.src = "about:blank";
    },
  });
}

function applicationStatusTone(status: string) {
  if (status === "SUBMITTED" || status === "UNDER_REVIEW") return "info" as const;
  if (["ELIGIBLE", "SHORTLISTED", "SELECTED", "OFFERED", "ACCEPTED", "CONVERTED"].includes(status))
    return "success" as const;
  if (["INCOMPLETE", "NOT_ELIGIBLE", "DECLINED", "WITHDRAWN"].includes(status))
    return "error" as const;
  return "neutral" as const;
}

function paymentStatusTone(status: AdmissionsApplicationSummary["paymentClearanceStatus"]) {
  if (["PAID", "WAIVED", "NOT_REQUIRED"].includes(status)) return "success" as const;
  return "warning" as const;
}

function sectionStatusTone(status: ApplicationWorkspaceSection["status"]) {
  if (status === "COMPLETE" || status === "VERIFIED") return "success" as const;
  if (status === "REJECTED" || status === "CORRECTION_REQUIRED") return "error" as const;
  return "warning" as const;
}

function qualificationStatusTone(status: ApplicantQualificationSitting["verificationStatus"]) {
  if (status === "VERIFIED") return "success" as const;
  if (status === "REJECTED") return "error" as const;
  return "warning" as const;
}

function documentStatusTone(state: ApplicationDocumentRequirementState["state"]) {
  if (state === "VERIFIED") return "success" as const;
  if (state === "REJECTED" || state === "MISSING") return "error" as const;
  return "warning" as const;
}

function refereeInvitationStatusTone(status: string) {
  if (status === "SUBMITTED") return "success" as const;
  if (status === "REVOKED" || status === "EXPIRED") return "error" as const;
  if (status === "NOT_SENT") return "neutral" as const;
  return "warning" as const;
}

function refereeInvitationStatusLabel(status: string) {
  if (status === "SUBMITTED") return "Reference received";
  if (status === "OPENED") return "Invitation opened";
  if (status === "SENT") return "Invitation sent";
  return formatStatus(status);
}

function workflowStageTone(state: AdmissionsApplicationWorkflowStage["state"]) {
  if (state === "COMPLETED") return "success" as const;
  if (state === "CURRENT") return "warning" as const;
  return "neutral" as const;
}

function workflowStageIcon(state: AdmissionsApplicationWorkflowStage["state"]) {
  if (state === "COMPLETED") return "i-lucide-check";
  if (state === "CURRENT") return "i-lucide-circle-dot";
  if (state === "NOT_APPLICABLE") return "i-lucide-minus";
  return "i-lucide-lock-keyhole";
}

function workflowStageMarkerClasses(state: AdmissionsApplicationWorkflowStage["state"]) {
  if (state === "COMPLETED") return "border-primary bg-primary text-white";
  if (state === "CURRENT") return "border-warning bg-warning/10 text-warning";
  return "border-muted bg-elevated text-muted";
}

function currentWorkflowStep(progress: AdmissionsApplicationWorkflowProgress) {
  return progress.stages.find((stage) => stage.code === progress.currentStageCode)?.sequence ?? 1;
}

function paymentStatusLabel(status: AdmissionsApplicationSummary["paymentClearanceStatus"]) {
  return {
    NOT_REQUIRED: "Fee not required",
    PENDING: "Payment pending",
    UNRATED: "Rate pending",
    PAID: "Payment cleared",
    WAIVED: "Fee waived",
  }[status];
}

function formatStatus(value: string | null | undefined) {
  if (!value) return "Not captured";
  return value
    .toLowerCase()
    .replaceAll("_", " ")
    .replace(/(^|\s)\S/g, (character) => character.toUpperCase());
}

function formatDate(value: string | null | undefined) {
  if (!value) return "Not captured";
  return new Intl.DateTimeFormat("en-ZW", { dateStyle: "medium" }).format(new Date(value));
}

function formatDateTime(value: string | null | undefined) {
  if (!value) return "Not captured";
  return new Intl.DateTimeFormat("en-ZW", { dateStyle: "medium", timeStyle: "short" }).format(
    new Date(value),
  );
}
</script>

<template>
  <UDashboardPanel data-testid="admissions-application-detail">
    <template #header>
      <UDashboardNavbar
        :title="
          application ? 'Application ' + application.applicationNumber : 'Application details'
        "
      >
        <template #right>
          <UButton
            :label="isAcademicRecommendationProfile ? 'Back to recommendations' : 'Back to queue'"
            icon="i-lucide-arrow-left"
            color="neutral"
            variant="ghost"
            :to="returnToWorkflowPath"
          />
          <UButton
            label="Refresh"
            icon="i-lucide-refresh-cw"
            color="neutral"
            variant="outline"
            :loading="refreshing"
            @click="loadApplication({ background: true })"
          />
        </template>
      </UDashboardNavbar>
    </template>

    <template #body>
      <div v-if="loading" class="space-y-4">
        <USkeleton class="h-40 w-full rounded-xl" />
        <div class="grid gap-4 xl:grid-cols-12">
          <USkeleton class="h-[42rem] xl:col-span-4" />
          <USkeleton class="h-[42rem] xl:col-span-8" />
        </div>
      </div>

      <div v-else-if="loadError" class="min-w-0">
        <UAlert
          color="error"
          variant="soft"
          icon="i-lucide-circle-alert"
          title="Applicant application unavailable"
          :description="loadError"
          :actions="[
            {
              label: 'Return to workflow',
              to: returnToWorkflowPath,
              color: 'neutral',
              variant: 'outline',
            },
          ]"
        />
      </div>

      <div
        v-else-if="workspace && application && profile"
        :key="application.id"
        class="min-w-0 space-y-3"
      >
        <section
          aria-labelledby="applicant-name"
          class="overflow-hidden rounded-lg border border-muted bg-default"
        >
          <div
            class="flex flex-wrap items-center justify-between gap-2 border-l-4 border-primary px-3 py-2"
          >
            <div class="flex min-w-0 items-center gap-3">
              <span
                class="flex size-9 shrink-0 items-center justify-center rounded-lg bg-primary text-sm font-semibold text-white"
                aria-hidden="true"
                >{{ applicantInitials }}</span
              >
              <div class="min-w-0">
                <div class="flex flex-wrap items-center gap-2">
                  <h1
                    id="applicant-name"
                    class="break-words text-base font-semibold text-highlighted"
                  >
                    {{ application.applicantName }}
                  </h1>
                  <EmhareStatusPill
                    :label="formatStatus(profile.applicantCategoryCode)"
                    tone="neutral"
                  />
                </div>
                <p class="break-words text-xs text-muted">
                  {{ application.intakeCode }} · {{ application.applicationTypeName }} ·
                  {{ profile.primaryEmail
                  }}<span class="whitespace-nowrap">
                    · {{ displayPhone(profile.primaryPhone) }}</span
                  >
                </p>
              </div>
            </div>
            <div class="flex flex-wrap items-center gap-2">
              <EmhareStatusPill
                :label="formatStatus(application.status)"
                :tone="applicationStatusTone(application.status)"
              />
              <EmhareStatusPill
                :label="paymentStatusLabel(application.paymentClearanceStatus)"
                :tone="paymentStatusTone(application.paymentClearanceStatus)"
                icon="i-lucide-receipt-text"
              />
              <div v-if="paymentToVerify" id="payment-verification" class="scroll-mt-24">
                <EmhareApplicationPaymentVerification
                  :key="paymentToVerify.financePaymentReferenceId"
                  :application-id="application.id"
                  :payment="paymentToVerify"
                  :applicant-name="application.applicantName"
                  @refresh="loadApplication({ background: true })"
                />
              </div>
            </div>
          </div>
          <section
            aria-labelledby="readiness-heading"
            class="flex flex-wrap items-center gap-x-5 gap-y-1 border-t border-muted bg-elevated/40 px-4 py-2 text-xs tabular-nums"
          >
            <h2 id="readiness-heading" class="sr-only">Review readiness</h2>
            <EmhareStatusPill
              :label="applicationDetailsComplete ? 'Application complete' : 'Attention required'"
              :tone="applicationDetailsComplete ? 'success' : 'warning'"
            />
            <span
              >Profile: <strong>{{ profile.completenessPercentage }}%</strong></span
            >
            <span
              >Sections:
              <strong>{{ completedSections }}/{{ workspace.sections.length }}</strong></span
            >
            <span
              >Documents:
              <strong>{{ documentCounts.uploaded }}/{{ documentCounts.total }}</strong></span
            >
            <span
              >Programme choices: <strong>{{ application.programmeChoices.length }}</strong></span
            >
            <span
              >ZIMSEC points:
              <strong>{{ application.calculatedTotalPoints ?? "Pending submission" }}</strong></span
            >
          </section>
        </section>
        <UAlert
          v-if="workspace.missingRequirements.length"
          color="warning"
          variant="soft"
          icon="i-lucide-triangle-alert"
          title="Outstanding requirements"
          :description="workspace.missingRequirements.map(formatStatus).join(' · ')"
        />
        <div class="grid items-start gap-3 lg:grid-cols-[minmax(18rem,32%)_minmax(0,1fr)]">
          <aside class="min-w-0 space-y-3">
            <UCard :ui="{ body: 'p-3 sm:p-3' }" data-testid="application-workflow-progress">
              <div class="flex items-start justify-between gap-3">
                <div>
                  <div class="flex items-center gap-2">
                    <UIcon name="i-lucide-git-branch" class="size-5 text-primary" />
                    <h2 class="text-base font-semibold text-highlighted">Admissions workflow</h2>
                  </div>
                </div>
                <UBadge color="primary" variant="subtle" size="sm">
                  Step {{ currentWorkflowStep(workspace.workflowProgress) }} of
                  {{ workspace.workflowProgress.stages.length }}
                </UBadge>
              </div>

              <ol class="mt-3" aria-label="Applicant Admissions workflow progress">
                <li
                  v-for="(stage, stageIndex) in workspace.workflowProgress.stages"
                  :key="stage.code"
                  :id="
                    stage.state === 'CURRENT' &&
                    stage.code === workspace.workflowProgress.currentStageCode
                      ? 'current-admissions-step'
                      : undefined
                  "
                  :aria-current="
                    stage.state === 'CURRENT' &&
                    stage.code === workspace.workflowProgress.currentStageCode
                      ? 'step'
                      : undefined
                  "
                  class="relative scroll-mt-24 grid grid-cols-[1.5rem_minmax(0,1fr)] gap-2 pb-2 last:pb-0"
                >
                  <button
                    type="button"
                    :aria-label="'View ' + stage.label"
                    :aria-pressed="inspectedStage === stage.code"
                    aria-controls="application-details"
                    class="absolute inset-0 z-20 cursor-pointer rounded-md hover:bg-primary/5 focus-visible:ring-2 focus-visible:ring-primary"
                    :class="{
                      'bg-primary/5 ring-1 ring-primary/50': inspectedStage === stage.code,
                    }"
                    @click="inspectStage(stage.code)"
                  />
                  <div class="relative flex justify-center">
                    <span
                      v-if="stageIndex < workspace.workflowProgress.stages.length - 1"
                      class="absolute left-1/2 top-6 bottom-0 w-px -translate-x-1/2 bg-muted"
                      aria-hidden="true"
                    />
                    <span
                      class="relative z-10 flex size-6 items-center justify-center rounded-full border-2"
                      :class="workflowStageMarkerClasses(stage.state)"
                    >
                      <UIcon :name="workflowStageIcon(stage.state)" class="size-4" />
                    </span>
                  </div>
                  <div class="min-w-0 pt-0.5">
                    <div class="flex flex-wrap items-start justify-between gap-2">
                      <div class="min-w-0">
                        <p class="text-sm font-semibold text-primary">
                          {{ stage.sequence }} · {{ stage.label }}
                          <UIcon name="i-lucide-chevron-right" class="inline size-4" />
                        </p>
                        <p v-if="stage.statusLabel !== stage.label" class="text-xs font-medium">
                          {{ stage.statusLabel }}
                        </p>
                      </div>
                      <EmhareStatusPill
                        :label="
                          stage.state === 'NOT_APPLICABLE'
                            ? 'Not applicable'
                            : formatStatus(stage.state)
                        "
                        :tone="workflowStageTone(stage.state)"
                      />
                    </div>
                    <p class="text-xs text-muted">{{ stage.detail }}</p>
                    <p v-if="stage.occurredAt" class="mt-1 text-xs text-muted">
                      {{ formatDateTime(stage.occurredAt) }}
                    </p>
                  </div>
                </li>
              </ol>
            </UCard>
          </aside>
          <main class="min-w-0 space-y-3">
            <UAlert
              v-if="isAcademicRecommendationProfile"
              color="info"
              variant="soft"
              icon="i-lucide-eye"
              title="Applicant profile for academic-unit recommendation"
              description="This is a read-only consolidated view. Return to the recommendation queue to claim the application or record your recommendation."
            />
            <EmhareIdentityNameMismatchPanel
              v-if="identityNameCorrection"
              :correction="identityNameCorrection"
              mode="staff"
              :loading="identityNameDecisionWorking"
              :editable="false"
              @approve="decideIdentityNameCorrection('approve')"
              @reject="decideIdentityNameCorrection('reject')"
            />

            <UCard v-if="workItem" :ui="{ body: 'p-3 sm:p-3' }" data-testid="next-admissions-action"
              ><div class="flex flex-wrap items-start justify-between gap-3">
                <div>
                  <h2 class="text-base font-semibold text-highlighted">
                    Current Admissions action
                  </h2>
                </div>
                <EmhareStatusPill
                  :label="formatStatus(workspace.workflowProgress.currentStageCode)"
                  tone="info"
                />
              </div>
              <div
                id="workflow-action"
                ref="actionPanel"
                tabindex="-1"
                aria-label="Next required action"
                role="region"
                class="scroll-mt-24 rounded-md focus:outline-none"
                :class="{ 'ring-2 ring-primary ring-offset-2 mt-3': inspectedStage }"
              >
                <EmhareAdmissionsNextAction
                  v-if="currentStage"
                  :item="workItem"
                  :busy="
                    workflowActionLoading ||
                    verifyingAllDetails ||
                    savingDocumentDecision ||
                    Boolean(savingQualificationId) ||
                    refreshing
                  "
                  :checks="{
                    all: canVerifyAllDetails,
                    payment: Boolean(paymentToVerify),
                    qualifications: canVerifyQualifications && !isAcademicRecommendationProfile,
                    documents: canVerifyDocuments && !isAcademicRecommendationProfile,
                    pendingDocuments: pendingVerificationDocuments.length > 0,
                    pendingQualifications: qualificationsAwaitingDecision.length > 0,
                    preparingLetter: generationBusy || Boolean(pendingDocument),
                  }"
                  @perform="workflowHandlers[$event]()"
                />
                <p v-else class="mt-2 p-2 text-sm">No further Admissions action is required.</p>
              </div>
              <div class="mt-2 flex flex-wrap gap-2 empty:hidden">
                <UButton
                  v-if="canVerifyAllDetails"
                  label="Verify all details"
                  icon="i-lucide-list-checks"
                  :loading="verifyingAllDetails"
                  :disabled="savingDocumentDecision || Boolean(savingQualificationId)"
                  @click="verifyAllDetails"
                />
                <UButton
                  v-if="
                    ['SUBMITTED', 'UNDER_REVIEW', 'ELIGIBLE', 'NOT_ELIGIBLE'].includes(
                      application.status,
                    ) &&
                    canVerifyQualifications &&
                    !isAcademicRecommendationProfile
                  "
                  label="Recheck progression"
                  icon="i-lucide-refresh-cw"
                  variant="outline"
                  :loading="workflowActionLoading"
                  :disabled="verifyingAllDetails"
                  @click="recheckVerification"
                />
              </div>
              <UAlert
                v-if="qualificationsAwaitingDecision.length && canVerifyQualifications"
                class="mt-3"
                color="warning"
                variant="soft"
                icon="i-lucide-graduation-cap"
                :title="`Verify ${qualificationsAwaitingDecision.length} qualification ${qualificationsAwaitingDecision.length === 1 ? 'sitting' : 'sittings'}`"
                description="Open Academics to verify or reject each sitting before faculty selection."
              /><UAlert
                v-else-if="application.status === 'SUBMITTED' && !workItem.blockers.length"
                class="mt-3"
                color="info"
                variant="soft"
                icon="i-lucide-loader-circle"
                title="Automatic progression pending"
                description="If this stage remains unchanged after verification, recheck progression to retry the transition and display any service error."
              />
              <UAlert
                v-if="workItem.blockers.length"
                class="mt-3"
                color="warning"
                variant="soft"
                title="Processing blockers"
                :description="workItem.blockers.join(' · ')"
              />
              <div class="mt-2 flex flex-wrap gap-2 empty:hidden">
                <UButton
                  v-if="auth.hasPermission('ADMISSIONS_SETUP_MANAGE')"
                  label="Review programme requirements"
                  icon="i-lucide-list-checks"
                  color="neutral"
                  variant="outline"
                  :to="programmeRequirementsRoute"
                />
                <UButton
                  v-if="can('RECORD_ACADEMIC_RECOMMENDATION')"
                  label="Record recommendation"
                  icon="i-lucide-message-square-check"
                  :loading="workflowActionLoading"
                  @click="recordRecommendation"
                />
                <UButton
                  v-if="can('RECORD_ADMISSION_DECISION')"
                  label="Record final decision"
                  icon="i-lucide-gavel"
                  :loading="workflowActionLoading"
                  @click="recordDecision"
                />
                <UButton
                  v-if="can('RETURN_ACADEMIC_RECOMMENDATION')"
                  label="Return to academic reviewer"
                  icon="i-lucide-undo-2"
                  color="warning"
                  variant="outline"
                  :loading="workflowActionLoading"
                  @click="returnRecommendation"
                />
                <UButton
                  v-if="can('UPDATE_OFFER')"
                  label="Edit offer terms"
                  icon="i-lucide-pencil"
                  color="neutral"
                  variant="outline"
                  :loading="workflowActionLoading"
                  @click="updateOfferTerms"
                />
                <UButton
                  v-if="can('GENERATE_OFFER_DOCUMENT')"
                  label="Generate and preview offer letter"
                  icon="i-lucide-file-output"
                  color="neutral"
                  variant="outline"
                  :loading="generationBusy"
                  :disabled="Boolean(pendingDocument)"
                  @click="generateOfferDocument"
                />
                <UButton
                  v-if="can('PUBLISH_AND_SEND')"
                  label="Publish and send"
                  icon="i-lucide-send"
                  :loading="workflowActionLoading"
                  @click="publishAndSend"
                />
                <UButton
                  v-if="can('RETRY_EMAIL')"
                  label="Retry email"
                  icon="i-lucide-refresh-cw"
                  color="warning"
                  variant="outline"
                  :loading="workflowActionLoading"
                  @click="retryOfferEmail"
                />
              </div>
              <EmhareJobProgress
                v-if="workItem.offer"
                title="Offer letter PDF"
                :state="generationState"
                :detail="generationDetail"
                :on-retry="pendingDocument ? () => monitorOfferDocument(false) : undefined"
              />
            </UCard>
            <div class="flex flex-wrap items-start gap-2 empty:hidden [&>section]:mb-0">
              <UButton
                v-if="
                  !isAcademicRecommendationProfile &&
                  ['SUBMITTED', 'UNDER_REVIEW'].includes(application.status)
                "
                label="Request applicant correction"
                icon="i-lucide-undo-2"
                color="warning"
                variant="outline"
                :loading="returningToDraft"
                @click="returnApplicationToDraft"
              />
              <EmhareIntakeMove
                v-if="auth.hasPermission('ADMISSIONS_INTAKE_MOVE') && canReadApplication"
                :key="'move-' + application.id"
                :applicant-name="application.applicantName"
                :cases="[
                  {
                    applicationId: application.id,
                    intakeId: application.intakeId,
                    applicationNumber: application.applicationNumber,
                  },
                ]"
                @saved="loadApplication({ background: true })"
              />
              <EmhareApplicationWithdrawal
                :application="application"
                :can-record="
                  auth.hasPermission('ADMISSIONS_APPLICATION_WITHDRAW') && canReadApplication
                "
                @saved="loadApplication({ background: true })"
              />
            </div>

            <section
              ref="detailsPanel"
              id="application-details"
              tabindex="-1"
              aria-label="Application details"
              class="min-w-0 scroll-mt-4"
            >
              <UTabs
                v-model="activeDetailTab"
                @update:model-value="inspectedStage = ''"
                :items="detailTabs"
                value-key="slot"
                :unmount-on-hide="false"
                size="sm"
                variant="link"
                :ui="{
                  list: 'flex-wrap gap-1 rounded-lg border border-muted bg-default p-1',
                  indicator: 'hidden',
                  trigger:
                    'grow shrink-0 rounded-md px-1.5 py-2 data-[state=active]:bg-primary data-[state=active]:text-inverted',
                  content: 'space-y-3 min-w-0',
                }"
              >
                <template #personal>
                  <section
                    data-testid="personal-details"
                    class="rounded-lg border border-muted bg-default p-3"
                  >
                    <h2 class="text-base font-semibold text-highlighted">
                      Personal and contact details
                    </h2>
                    <EmhareDescriptionList
                      class="mt-3"
                      :items="[
                        {
                          label: 'Full name',
                          value:
                            `${profile.titleCode ? `${profile.titleCode} ` : ''}${profile.firstName} ${profile.middleNames ?? ''} ${profile.lastName}`
                              .replace(/\s+/g, ' ')
                              .trim(),
                        },
                        { label: 'Primary phone', value: displayPhone(profile.primaryPhone) },
                        { label: 'Email', value: profile.primaryEmail },
                        { label: 'Date of birth', value: formatDate(profile.dateOfBirth) },
                        {
                          label: application.applicationDate
                            ? 'Age on ' + formatDate(application.applicationDate)
                            : 'Age at application',
                          value: application.ageAtApplication?.toString(),
                        },
                        {
                          label: 'University staff member',
                          value:
                            profile.staffSponsorship?.staffMember == null
                              ? null
                              : profile.staffSponsorship.staffMember
                                ? 'Yes'
                                : 'No',
                        },
                        {
                          label: 'Staff dependant',
                          value:
                            profile.staffSponsorship?.staffDependant == null
                              ? null
                              : profile.staffSponsorship.staffDependant
                                ? 'Yes'
                                : 'No',
                        },
                        {
                          label: 'Staff employment code number',
                          value: profile.staffSponsorship?.employeeNumber,
                        },
                        {
                          label: 'Relationship to staff member',
                          value: profile.staffSponsorship?.relationship,
                        },
                        { label: 'Gender', value: formatStatus(profile.genderCode) },
                        { label: 'Marital status', value: formatStatus(profile.maritalStatusCode) },
                        { label: 'National ID', value: profile.nationalIdNumber },
                        { label: 'Passport number', value: profile.passportNumber },
                        { label: 'Place of birth', value: profile.placeOfBirth },
                        { label: 'Sponsor type', value: formatStatus(profile.sponsorTypeCode) },
                        {
                          label: 'Disability status',
                          value: formatStatus(profile.disabilityStatusCode),
                        },
                        { label: 'Special needs', value: profile.specialNeeds },
                        { label: 'Postal address', value: profile.postalAddress },
                        { label: 'Residential address', value: profile.residentialAddress },
                      ]"
                    />
                  </section>

                  <EmhareAssistedApplicationEntry
                    v-if="
                      application.status === 'DRAFT' &&
                      (auth.hasPermission('ADMISSIONS_APPLICATION_REVIEW') ||
                        (auth.hasPermission('ADMISSIONS_CASE_READ') &&
                          auth.hasPermission('ADMISSIONS_DRAFT_ASSIST')))
                    "
                    :workspace="workspace"
                    @saved="loadApplication({ background: true })"
                  />
                </template>
                <template #programmes>
                  <section aria-labelledby="programme-choices-heading">
                    <UCard :ui="{ body: 'p-3 sm:p-3' }">
                      <div class="flex items-center justify-between gap-3">
                        <div class="flex items-center gap-2">
                          <UIcon name="i-lucide-list-ordered" class="size-5 text-primary" />
                          <h2
                            id="programme-choices-heading"
                            class="text-base font-semibold text-highlighted"
                          >
                            Programme choices
                          </h2>
                        </div>
                        <span class="text-sm text-muted"
                          >{{ application.programmeChoices.length }} recorded</span
                        >
                      </div>
                      <EmhareProgrammeAssignment
                        v-if="can('ASSIGN_PROGRAMME')"
                        class="mt-3"
                        :application-id="application.id"
                        @assigned="programmeAssigned"
                      />

                      <div v-if="application.programmeChoices.length" class="mt-3 space-y-3">
                        <article
                          v-for="choice in application.programmeChoices"
                          :key="choice.id"
                          class="grid gap-3 rounded-lg border border-muted p-2 sm:grid-cols-[auto_1fr_auto] sm:items-center"
                          :class="{ 'opacity-50': outOfScope(choice.id) }"
                          :aria-disabled="outOfScope(choice.id) || undefined"
                        >
                          <span
                            class="flex size-9 items-center justify-center rounded-lg bg-primary/10 font-semibold text-primary"
                            >{{ choice.choiceRank }}</span
                          >
                          <div class="min-w-0">
                            <p class="font-medium text-highlighted">
                              {{ choice.programmeCode }} · {{ choice.programmeName }}
                            </p>
                            <UBadge
                              v-if="choice.choiceSource === 'ADMISSIONS_REASSIGNMENT'"
                              label="Admissions reassignment"
                              color="primary"
                              variant="soft"
                              size="sm"
                              class="mt-1"
                            />
                            <p class="mt-1 text-sm text-muted">
                              {{ choice.awardName }} · {{ choice.owningAcademicUnitName }}
                            </p>
                            <p v-if="choice.evaluationSummary" class="mt-2 text-sm text-muted">
                              {{ choice.evaluationSummary }}
                            </p>
                            <p v-if="choice.decisionReason" class="mt-1 text-sm text-error">
                              {{ choice.decisionReason }}
                            </p>
                            <p v-if="outOfScope(choice.id)" class="mt-1 text-sm text-muted">
                              Reviewed by another faculty.
                            </p>
                          </div>
                          <div class="flex flex-col items-end gap-2">
                            <EmhareStatusPill
                              :label="formatStatus(choice.choiceStatus)"
                              :tone="applicationStatusTone(choice.choiceStatus)"
                            />
                            <UButton
                              v-if="canReverse(choice.id)"
                              label="Reverse rejection"
                              icon="i-lucide-rotate-ccw"
                              size="sm"
                              color="warning"
                              variant="outline"
                              :loading="workflowActionLoading"
                              @click="reverseRejection(choice.id)"
                            />
                          </div>
                        </article>
                      </div>
                      <EmhareFeedbackState
                        v-else
                        state="empty"
                        title="No programme choices"
                        description="The applicant has not recorded a programme choice."
                      />
                    </UCard>
                  </section>

                  <section
                    v-if="reassignmentHistory.length"
                    aria-labelledby="reassignment-history-heading"
                  >
                    <UCard :ui="{ body: 'p-3 sm:p-3' }">
                      <div class="flex items-center gap-2">
                        <UIcon name="i-lucide-route" class="size-5 text-primary" />
                        <h2
                          id="reassignment-history-heading"
                          class="text-base font-semibold text-highlighted"
                        >
                          Programme reassignment history
                        </h2>
                      </div>
                      <p class="mt-1 text-sm text-muted">
                        Routing after an approved rejection, programmes assigned by Admissions and
                        reversed rejections.
                      </p>
                      <div class="mt-3 space-y-3">
                        <article
                          v-for="event in reassignmentHistory"
                          :key="event.id"
                          class="rounded-lg border border-muted p-4"
                        >
                          <div class="flex flex-wrap items-start justify-between gap-3">
                            <div>
                              <p class="font-medium text-highlighted">
                                {{ formatStatus(event.outcome) }}
                              </p>
                              <p class="mt-1 text-sm text-muted">
                                {{ programmeChoiceLabel(event.selectedProgrammeChoiceId) }}
                              </p>
                              <p v-if="assignmentReason(event.evidenceJson)" class="mt-1 text-sm">
                                {{ assignmentReason(event.evidenceJson) }}
                              </p>
                            </div>
                            <EmhareStatusPill
                              :label="
                                event.outcome === 'APPLICATION_REJECTED'
                                  ? 'No placement'
                                  : event.outcome === 'ADMISSIONS_ASSIGNMENT'
                                    ? 'Assigned'
                                    : event.outcome === 'REJECTION_REVERSED'
                                      ? 'Reopened'
                                      : 'Routed'
                              "
                              :tone="event.outcome === 'APPLICATION_REJECTED' ? 'error' : 'success'"
                            />
                          </div>
                          <p class="mt-3 text-xs text-muted">
                            {{
                              event.outcome === "ADMISSIONS_ASSIGNMENT"
                                ? "ADR-0034"
                                : event.outcome === "REJECTION_REVERSED"
                                  ? "ADR-0035"
                                  : "ADR-0020"
                            }}
                            · {{ formatDateTime(event.routedAt) }} · actor
                            {{ event.routedByUserId }}
                          </p>
                        </article>
                      </div>
                    </UCard>
                  </section>

                  <EmhareDecisionCorrections
                    v-if="
                      (auth.hasPermission('ADMISSIONS_DECISION_CORRECTION_REQUEST') ||
                        auth.hasPermission('ADMISSIONS_DECISION_CORRECTION_APPROVE')) &&
                      canReadApplication
                    "
                    :key="'corrections-' + application.id"
                    :application-id="application.id"
                    :application-status="application.status"
                    :can-request="auth.hasPermission('ADMISSIONS_DECISION_CORRECTION_REQUEST')"
                    :can-decide="auth.hasPermission('ADMISSIONS_DECISION_CORRECTION_APPROVE')"
                    @saved="loadApplication({ background: true })"
                  />
                  <EmhareChoiceChangeRequest
                    v-if="
                      auth.hasPermission('ADMISSIONS_CHOICE_CHANGE_DECIDE') && canReadApplication
                    "
                    :key="application.id"
                    :application-id="application.id"
                    staff
                    @saved="loadApplication({ background: true })"
                  />
                </template>
                <template #academics>
                  <EmhareSchoolAttendance
                    :application-id="applicationId"
                    :schools="workspace.schoolsAttended ?? []"
                    read-only
                  />
                  <section aria-labelledby="qualifications-heading">
                    <UCard :ui="{ body: 'p-3 sm:p-3' }">
                      <div class="flex items-center justify-between gap-3">
                        <div class="flex items-center gap-2">
                          <UIcon name="i-lucide-graduation-cap" class="size-5 text-primary" />
                          <h2
                            id="qualifications-heading"
                            class="text-base font-semibold text-highlighted"
                          >
                            Academic evidence
                          </h2>
                        </div>
                        <span class="text-sm text-muted"
                          >{{ workspace.qualifications.length }} sittings</span
                        >
                      </div>

                      <div v-if="workspace.qualifications.length" class="mt-3 space-y-3">
                        <article
                          v-for="qualification in workspace.qualifications"
                          :key="qualification.id"
                          class="overflow-hidden rounded-lg border border-muted"
                        >
                          <div
                            class="flex flex-wrap items-start justify-between gap-3 bg-elevated/50 px-4 py-3"
                          >
                            <div>
                              <p class="font-medium text-highlighted">
                                {{ formatStatus(qualification.level) }}
                              </p>
                              <p class="mt-1 text-sm text-muted">
                                {{
                                  qualification.examBody?.name ??
                                  qualification.institutionName ??
                                  "Institution not captured"
                                }}
                                <span v-if="qualification.yearWritten">
                                  · {{ qualification.yearWritten }}</span
                                >
                              </p>
                              <p
                                v-if="qualification.centreNumber || qualification.candidateNumber"
                                class="mt-1 font-mono text-xs text-muted"
                              >
                                {{ qualification.centreNumber ?? "No centre" }} ·
                                {{ qualification.candidateNumber ?? "No candidate number" }}
                              </p>
                            </div>
                            <div class="flex flex-wrap items-center justify-end gap-2">
                              <EmhareStatusPill
                                :label="formatStatus(qualification.verificationStatus)"
                                :tone="qualificationStatusTone(qualification.verificationStatus)"
                              />
                              <template
                                v-if="
                                  qualification.verificationStatus === 'CAPTURED' &&
                                  !isAcademicRecommendationProfile &&
                                  canVerifyQualifications
                                "
                                ><UButton
                                  label="Verify qualification"
                                  icon="i-lucide-shield-check"
                                  color="primary"
                                  size="xs"
                                  :loading="savingQualificationId === qualification.id"
                                  :disabled="verifyingAllDetails"
                                  @click="
                                    recordQualificationDecision(qualification, 'VERIFIED')
                                  " /><UButton
                                  label="Reject qualification"
                                  icon="i-lucide-circle-x"
                                  color="error"
                                  variant="outline"
                                  size="xs"
                                  :loading="savingQualificationId === qualification.id"
                                  :disabled="verifyingAllDetails"
                                  @click="recordQualificationDecision(qualification, 'REJECTED')"
                              /></template>
                            </div>
                          </div>
                          <div class="overflow-x-auto">
                            <EmharePaginatedTable
                              report="qualificationResults"
                              :report-filters="{
                                recordId: applicationId,
                                sittingId: qualification.id,
                              }"
                              :data="qualification.results"
                              :columns="[
                                { accessorKey: 'subjectNameSnapshot', header: 'Subject' },
                                { accessorKey: 'grade', header: 'Grade' },
                                { accessorKey: 'points', header: 'Points' },
                              ]"
                              :query-fields="{ points: ['pointsExclusionReason', 'points'] }"
                              ><template #grade-cell="{ row: { original: result } }"
                                ><div class="font-semibold text-highlighted">
                                  {{ result.grade }}
                                </div></template
                              >
                              <template #points-cell="{ row: { original: result } }"
                                ><div class="text-right text-muted">
                                  {{ result.pointsExclusionReason ?? result.points ?? "—" }}
                                </div></template
                              >
                              <template #empty>
                                No subject results captured.
                              </template></EmharePaginatedTable
                            >
                          </div>
                        </article>
                      </div>
                      <EmhareFeedbackState
                        v-else
                        state="empty"
                        title="No academic evidence"
                        description="No qualification sittings have been captured."
                      />
                    </UCard>
                  </section>
                </template>
                <template #supporting>
                  <section aria-labelledby="supporting-details-heading">
                    <UCard :ui="{ body: 'p-3 sm:p-3' }">
                      <div class="flex items-center gap-2">
                        <UIcon name="i-lucide-users-round" class="size-5 text-primary" />
                        <h2
                          id="supporting-details-heading"
                          class="text-base font-semibold text-highlighted"
                        >
                          Supporting details
                        </h2>
                      </div>

                      <div class="mt-3 grid gap-5 lg:grid-cols-2">
                        <div>
                          <h3 class="text-sm font-semibold text-highlighted">Next of kin</h3>
                          <div v-if="workspace.nextOfKin.length" class="mt-2 space-y-2">
                            <div
                              v-for="contact in workspace.nextOfKin"
                              :key="contact.id"
                              class="rounded-lg border border-muted p-3"
                            >
                              <div class="flex items-center justify-between gap-2">
                                <p class="font-medium text-highlighted">{{ contact.fullName }}</p>
                                <EmhareStatusPill
                                  v-if="contact.primary"
                                  label="Primary"
                                  tone="primary"
                                />
                              </div>
                              <p class="mt-1 text-sm text-muted">
                                {{ formatStatus(contact.relationshipCode) }} ·
                                {{ displayPhone(contact.phoneNumber) }}
                              </p>
                              <p v-if="contact.email" class="mt-1 text-sm text-muted">
                                {{ contact.email }}
                              </p>
                            </div>
                          </div>
                          <p v-else class="mt-2 text-sm text-muted">
                            No next-of-kin details captured.
                          </p>
                        </div>

                        <div>
                          <h3 class="text-sm font-semibold text-highlighted">Referees</h3>
                          <div v-if="workspace.referees.length" class="mt-2 space-y-2">
                            <div
                              v-for="referee in workspace.referees"
                              :key="referee.id"
                              class="rounded-lg border border-muted p-3"
                            >
                              <div class="flex items-center justify-between gap-2">
                                <p class="font-medium text-highlighted">{{ referee.fullName }}</p>
                                <EmhareStatusPill
                                  :label="refereeInvitationStatusLabel(referee.invitationStatus)"
                                  :tone="refereeInvitationStatusTone(referee.invitationStatus)"
                                />
                              </div>
                              <p class="mt-1 text-sm text-muted">
                                {{ referee.organisation
                                }}<span v-if="referee.positionTitle">
                                  · {{ referee.positionTitle }}</span
                                >
                              </p>
                              <p class="mt-1 text-sm text-muted">
                                {{ referee.email }}
                                <span v-if="referee.phoneNumber">
                                  · Mobile {{ displayPhone(referee.phoneNumber) }}</span
                                >
                                <span v-if="referee.workPhoneNumber">
                                  · Work {{ displayPhone(referee.workPhoneNumber) }}</span
                                >
                              </p>
                              <p
                                v-if="referee.postalAddress"
                                class="whitespace-pre-line text-sm text-muted"
                              >
                                {{ referee.postalAddress }}
                              </p>
                              <EmhareStatusPill
                                v-if="referee.verificationStatus !== 'PENDING'"
                                :label="formatStatus(referee.verificationStatus)"
                                :tone="
                                  referee.verificationStatus === 'REJECTED' ? 'error' : 'success'
                                "
                              />
                              <p v-if="referee.rejectionReason" class="mt-2 text-sm">
                                {{ referee.rejectionReason }}
                              </p>
                              <div
                                v-if="
                                  referee.invitationId &&
                                  (auth.hasPermission('ADMISSIONS_APPLICATION_REVIEW') ||
                                    (auth.hasPermission('ADMISSIONS_CASE_READ') &&
                                      auth.hasPermission('ADMISSIONS_REFERENCE_VERIFY')))
                                "
                                class="mt-2 flex flex-wrap gap-2"
                              >
                                <template
                                  v-if="
                                    referee.invitationStatus === 'SUBMITTED' &&
                                    referee.verificationStatus === 'PENDING'
                                  "
                                >
                                  <UButton
                                    label="Verify reference"
                                    variant="outline"
                                    :loading="workflowActionLoading"
                                    @click="reviewReference(referee, 'VERIFIED')"
                                  />
                                  <UButton
                                    v-if="application.status === 'DRAFT'"
                                    label="Reject reference"
                                    variant="outline"
                                    color="error"
                                    :loading="workflowActionLoading"
                                    @click="reviewReference(referee, 'REJECTED')"
                                  />
                                </template>
                                <UButton
                                  v-if="
                                    application.status === 'DRAFT' &&
                                    (referee.invitationStatus !== 'SUBMITTED' ||
                                      referee.verificationStatus === 'REJECTED')
                                  "
                                  label="Follow up with referee"
                                  variant="outline"
                                  :loading="workflowActionLoading"
                                  @click="reviewReference(referee, 'FOLLOW_UP')"
                                />
                              </div>
                              <div
                                v-if="referee.referenceComments != null"
                                class="mt-3 rounded-md bg-elevated p-3"
                                data-testid="confidential-reference-response"
                              >
                                <UButton
                                  v-if="referee.referenceDocumentId"
                                  label="Download reference letter"
                                  variant="outline"
                                  :loading="downloadingDocument"
                                  @click="downloadSelectedDocument(referee.referenceDocumentId)"
                                />
                                <div class="grid gap-3 sm:grid-cols-2">
                                  <div>
                                    <p class="text-xs uppercase text-muted">Relationship stated</p>
                                    <p class="mt-1 text-sm text-highlighted">
                                      {{ referee.referenceRelationshipToApplicant ?? "Not stated" }}
                                    </p>
                                  </div>
                                  <div>
                                    <p class="text-xs uppercase text-muted">Years known</p>
                                    <p class="mt-1 text-sm text-highlighted">
                                      {{ referee.yearsKnown ?? "Not stated" }}
                                    </p>
                                  </div>
                                  <div>
                                    <p class="text-xs uppercase text-muted">Recommendation</p>
                                    <p class="mt-1 text-sm font-medium text-highlighted">
                                      {{ formatStatus(referee.recommendation) }}
                                    </p>
                                  </div>
                                  <div>
                                    <p class="text-xs uppercase text-muted">Submitted</p>
                                    <p class="mt-1 text-sm text-highlighted">
                                      {{ formatDateTime(referee.referenceSubmittedAt) }}
                                    </p>
                                  </div>
                                </div>
                                <div class="mt-3 border-t border-muted pt-3">
                                  <p class="text-xs uppercase text-muted">Confidential reference</p>
                                  <p
                                    class="mt-1 whitespace-pre-wrap text-sm leading-6 text-highlighted"
                                  >
                                    {{ referee.referenceComments ?? "No comments provided." }}
                                  </p>
                                </div>
                              </div>
                            </div>
                          </div>
                          <p v-else class="mt-2 text-sm text-muted">
                            No referee details required or captured.
                          </p>
                        </div>
                      </div>

                      <div
                        v-if="workspace.employmentHistory.length"
                        class="mt-5 border-t border-muted pt-5"
                      >
                        <h3 class="text-sm font-semibold text-highlighted">Employment history</h3>
                        <div class="mt-2 grid gap-2 lg:grid-cols-2">
                          <div
                            v-for="employment in workspace.employmentHistory"
                            :key="employment.id"
                            class="rounded-lg border border-muted p-3"
                          >
                            <p class="font-medium text-highlighted">
                              {{ employment.positionTitle }}
                            </p>
                            <p class="mt-1 text-sm text-muted">{{ employment.employerName }}</p>
                            <p class="mt-1 text-xs text-muted">
                              {{ formatDate(employment.startedOn) }} –
                              {{ employment.current ? "Present" : formatDate(employment.endedOn) }}
                            </p>
                            <template
                              v-for="entry in workspace.documents.requirements.filter(
                                (row) =>
                                  row.requirementCode ===
                                    'EMPLOYMENT_RECORD_' + employment.id.toUpperCase() &&
                                  row.documentId,
                              )"
                              :key="entry.requirementCode"
                            >
                              <UButton
                                :label="entry.fileName || 'Open work experience document'"
                                variant="link"
                                @click="selectDocument(entry)"
                              />
                              <span class="text-sm text-muted">{{ entry.state }}</span>
                            </template>
                          </div>
                        </div>
                      </div>
                    </UCard>
                  </section>
                </template>
                <template #documents>
                  <UCard :ui="{ body: 'p-0 sm:p-0' }" data-testid="application-documents-panel">
                    <div class="border-b border-muted p-3">
                      <div class="flex items-start justify-between gap-3">
                        <div>
                          <div class="flex items-center gap-2">
                            <UIcon name="i-lucide-files" class="size-5 text-primary" />
                            <h2
                              id="documents-heading"
                              class="text-base font-semibold text-highlighted"
                            >
                              Documents
                            </h2>
                          </div>
                        </div>
                        <EmhareStatusPill
                          :label="
                            workspace.documents.requiredDocumentsVerified
                              ? 'Verified'
                              : `${documentCounts.pending + documentCounts.missing + documentCounts.rejected} outstanding`
                          "
                          :tone="
                            workspace.documents.requiredDocumentsVerified ? 'success' : 'warning'
                          "
                        />
                      </div>

                      <div class="mt-2 flex flex-wrap gap-3 text-xs">
                        <div class="flex items-baseline gap-1">
                          <p class="text-base font-semibold text-highlighted">
                            {{ documentCounts.uploaded }}
                          </p>
                          <p class="text-xs text-muted">Uploaded</p>
                        </div>
                        <div class="flex items-baseline gap-1">
                          <p class="text-base font-semibold text-warning">
                            {{ documentCounts.pending }}
                          </p>
                          <p class="text-xs text-muted">Pending</p>
                        </div>
                        <div class="flex items-baseline gap-1">
                          <p class="text-base font-semibold text-error">
                            {{ documentCounts.missing + documentCounts.rejected }}
                          </p>
                          <p class="text-xs text-muted">Needs action</p>
                        </div>
                      </div>
                    </div>

                    <div
                      v-if="workspace.documents.requirements.length"
                      class="max-h-60 overflow-y-auto border-b border-muted p-2"
                    >
                      <button
                        v-for="requirement in reviewDocumentRequirements"
                        :key="`${requirement.requirementCode}:${requirement.qualificationSittingId ?? requirement.applicationDocumentId}`"
                        type="button"
                        class="flex w-full items-center gap-3 rounded-lg border px-3 py-2.5 text-left transition-colors focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-primary"
                        :class="
                          selectedDocument?.requirementCode === requirement.requirementCode
                            ? 'border-primary bg-primary/5'
                            : 'border-transparent hover:border-muted hover:bg-elevated'
                        "
                        @click="selectDocument(requirement)"
                      >
                        <span
                          class="flex size-9 shrink-0 items-center justify-center rounded-md bg-elevated text-primary"
                        >
                          <UIcon
                            :name="
                              requirement.documentId
                                ? 'i-lucide-file-text'
                                : 'i-lucide-file-question'
                            "
                            class="size-4"
                          />
                        </span>
                        <span class="min-w-0 flex-1">
                          <span class="block truncate text-sm font-medium text-highlighted">{{
                            requirement.requirementName
                          }}</span>
                          <span class="mt-0.5 block truncate text-xs text-muted">{{
                            requirement.fileName ??
                            (requirement.required
                              ? "Required upload missing"
                              : "Optional upload missing")
                          }}</span>
                        </span>
                        <EmhareStatusPill
                          :label="formatStatus(requirement.state)"
                          :tone="documentStatusTone(requirement.state)"
                        />
                      </button>
                    </div>

                    <div v-if="selectedDocument" class="border-b border-muted p-3">
                      <div class="flex flex-wrap items-start justify-between gap-3">
                        <div class="min-w-0">
                          <p class="truncate font-medium text-highlighted">
                            {{ selectedDocument.fileName ?? selectedDocument.requirementName }}
                          </p>
                          <p class="mt-1 text-xs text-muted">
                            {{ selectedDocument.mimeType ?? "No uploaded file" }}
                          </p>
                        </div>
                        <div class="flex flex-wrap gap-1">
                          <UButton
                            v-if="
                              selectedDocument.state === 'PENDING' &&
                              !isAcademicRecommendationProfile &&
                              canVerifyDocuments
                            "
                            label="Verify"
                            icon="i-lucide-shield-check"
                            color="primary"
                            variant="soft"
                            size="xs"
                            :loading="savingDocumentDecision"
                            :disabled="verifyingAllDetails"
                            @click="verifySelectedDocument"
                          />
                          <UButton
                            v-if="
                              selectedDocument.state === 'PENDING' &&
                              !isAcademicRecommendationProfile &&
                              canVerifyDocuments
                            "
                            label="Reject"
                            icon="i-lucide-file-x-2"
                            color="error"
                            variant="soft"
                            size="xs"
                            :disabled="savingDocumentDecision || verifyingAllDetails"
                            @click="rejectSelectedDocument"
                          />
                          <UButton
                            v-if="documentDownload"
                            label="Expand preview"
                            icon="i-lucide-maximize-2"
                            color="neutral"
                            variant="soft"
                            size="xs"
                            @click="expandDocumentPreview"
                          />
                          <UButton
                            v-if="documentDownload"
                            label="Download"
                            aria-label="Download selected document"
                            icon="i-lucide-download"
                            color="neutral"
                            variant="ghost"
                            size="xs"
                            :loading="downloadingDocument"
                            @click="downloadSelectedDocument()"
                          />
                        </div>
                      </div>
                      <p
                        v-if="selectedDocument.rejectionReason"
                        class="mt-2 rounded-md bg-error/10 p-2 text-xs text-error"
                      >
                        {{ selectedDocument.rejectionReason }}
                      </p>
                    </div>

                    <div
                      class="relative min-h-64 border-t border-muted bg-[#edf1f5] p-2"
                      data-testid="document-preview"
                    >
                      <div
                        v-if="loadingDocumentPreview"
                        class="absolute inset-0 flex items-center justify-center"
                      >
                        <div class="text-center">
                          <UIcon
                            name="i-lucide-loader-circle"
                            class="mx-auto size-7 animate-spin text-primary"
                          />
                          <p class="mt-2 text-sm text-muted">Preparing secure preview…</p>
                        </div>
                      </div>

                      <UAlert
                        v-else-if="documentPreviewError"
                        class="m-4"
                        color="error"
                        variant="soft"
                        title="Preview unavailable"
                        :description="documentPreviewError"
                      />

                      <img
                        v-else-if="documentDownload && previewIsImage"
                        :src="documentDownload.downloadUrl"
                        :alt="selectedDocument?.requirementName ?? 'Application document'"
                        class="h-64 w-full rounded-md object-contain bg-white p-3 shadow-sm"
                      />

                      <iframe
                        v-else-if="documentDownload && previewIsPdf"
                        :src="documentDownload.downloadUrl"
                        :title="`${selectedDocument?.requirementName ?? 'Application document'} preview`"
                        class="h-64 w-full rounded-md border-0 bg-white shadow-sm"
                        data-testid="document-preview-frame"
                      />

                      <div
                        v-else-if="documentDownload"
                        class="flex min-h-64 items-center justify-center p-8 text-center"
                      >
                        <div>
                          <span
                            class="mx-auto flex size-14 items-center justify-center rounded-xl bg-primary/10 text-primary"
                          >
                            <UIcon name="i-lucide-file-down" class="size-7" />
                          </span>
                          <p class="mt-3 font-medium text-highlighted">
                            Inline preview is not available for this file type
                          </p>
                          <p class="mt-1 text-sm text-muted">
                            Download the file to review its contents.
                          </p>
                          <UButton
                            class="mt-3"
                            label="Download document"
                            icon="i-lucide-download"
                            color="primary"
                            variant="soft"
                            @click="downloadSelectedDocument()"
                          />
                        </div>
                      </div>

                      <div v-else class="flex min-h-64 items-center justify-center p-8 text-center">
                        <div>
                          <span
                            class="mx-auto flex size-14 items-center justify-center rounded-xl bg-elevated text-muted"
                          >
                            <UIcon
                              :name="selectedDocument ? 'i-lucide-file-question' : 'i-lucide-files'"
                              class="size-7"
                            />
                          </span>
                          <p class="mt-3 font-medium text-highlighted">
                            {{ selectedDocument ? "No file uploaded" : "No documents configured" }}
                          </p>
                          <p class="mt-1 text-sm text-muted">
                            {{
                              selectedDocument
                                ? "This requirement cannot be previewed until the applicant uploads evidence."
                                : "Document requirements will appear here when configured."
                            }}
                          </p>
                        </div>
                      </div>
                    </div>

                    <div
                      v-if="documentDownload"
                      class="border-t border-muted px-4 py-2.5 text-xs text-muted"
                    >
                      Secure preview expires {{ formatDateTime(documentDownload.expiresAt) }} ·
                      SHA-256 {{ documentDownload.checksumSha256.slice(0, 12) }}…
                    </div>
                  </UCard>
                </template>
                <template #sections>
                  <section aria-labelledby="sections-heading">
                    <UCard :ui="{ body: 'p-3 sm:p-3' }">
                      <div class="flex items-center justify-between gap-3">
                        <div class="flex items-center gap-2">
                          <UIcon name="i-lucide-list-checks" class="size-5 text-primary" />
                          <h2
                            id="sections-heading"
                            class="text-base font-semibold text-highlighted"
                          >
                            Application sections
                          </h2>
                        </div>
                        <span class="text-sm text-muted"
                          >{{ completedSections }}/{{ workspace.sections.length }} complete</span
                        >
                      </div>
                      <div class="mt-3 grid gap-2 md:grid-cols-2">
                        <div
                          v-for="section in workspace.sections"
                          :key="section.id"
                          class="rounded-lg border border-muted p-3"
                        >
                          <div class="flex items-center justify-between gap-2">
                            <p class="font-medium text-highlighted">{{ section.name }}</p>
                            <EmhareStatusPill
                              :label="formatStatus(section.status)"
                              :tone="sectionStatusTone(section.status)"
                            />
                          </div>
                          <p class="mt-1 text-sm text-muted">
                            {{
                              section.completionSummary ??
                              (section.required ? "Required section" : "Optional section")
                            }}
                          </p>
                        </div>
                      </div>
                    </UCard>
                  </section>
                </template>
                <template #offer>
                  <div
                    v-if="workItem?.offer"
                    class="space-y-3 rounded-lg border border-muted bg-default p-3"
                    data-testid="staff-offer-letter"
                  >
                    <section v-if="workItem.offer.conditions?.length" class="space-y-2">
                      <h3 class="font-semibold">Offer conditions</h3>
                      <div
                        v-for="condition in workItem.offer.conditions"
                        :key="condition.id"
                        class="rounded border border-muted p-3"
                      >
                        <p>{{ condition.description }}</p>
                        <p class="text-sm text-muted">
                          {{ condition.status }}
                          <span v-if="condition.dueDate">· Due {{ condition.dueDate }}</span>
                        </p>
                        <p v-if="condition.resolutionNotes" class="text-sm">
                          {{ condition.resolutionNotes }}
                        </p>
                        <div
                          v-if="
                            condition.status === 'PENDING' &&
                            ['SENT', 'ACCEPTED'].includes(workItem.offer.status) &&
                            !workItem.offer.amendmentPending &&
                            (auth.hasPermission('ADMISSIONS_APPLICATION_REVIEW') ||
                              auth.hasPermission('ADMISSIONS_OFFER_MANAGE'))
                          "
                          class="mt-2 flex gap-2"
                        >
                          <UButton
                            label="Verify condition"
                            :loading="workflowActionLoading"
                            @click="resolveOfferCondition(condition.id, 'SATISFIED')"
                          />
                          <UButton
                            label="Waive condition"
                            variant="outline"
                            :loading="workflowActionLoading"
                            @click="resolveOfferCondition(condition.id, 'WAIVED')"
                          />
                        </div>
                      </div>
                    </section>
                    <UButton
                      label="View document history"
                      v-if="!historyOpen"
                      variant="outline"
                      color="neutral"
                      @click="loadOfferHistory()"
                    />
                    <section v-else aria-label="Document history" class="space-y-2">
                      <UButton
                        label="Hide document history"
                        variant="outline"
                        color="neutral"
                        @click="historyOpen = false"
                      />
                      <p v-if="historyBusy" role="status">Loading document history…</p>
                      <p v-else-if="!historyRows.length">No document versions.</p>
                      <div
                        v-for="entry in historyRows"
                        :key="entry.id"
                        class="flex flex-wrap items-center gap-3 border-b border-muted py-2 text-sm"
                      >
                        <strong>Version {{ entry.version }}</strong
                        ><span>{{ formatStatus(entry.status) }}</span>
                        <span>{{ entry.documentNumber || entry.failureReason }}</span>
                        <UButton
                          v-if="entry.status === 'STORED' && entry.generatedDocumentId"
                          label="Download"
                          variant="ghost"
                          size="xs"
                          @click="openOfferDocument('attachment', entry.generatedDocumentId)"
                        />
                      </div>
                      <UPagination
                        v-if="historyTotal > 25"
                        :page="historyPage"
                        :items-per-page="25"
                        :total="historyTotal"
                        @update:page="loadOfferHistory"
                      />
                    </section>
                    <div class="grid gap-3 sm:grid-cols-3">
                      <div>
                        <p class="text-xs uppercase text-muted">Offer</p>
                        <p class="font-mono text-sm">
                          <EmhareCompactRecordLink
                            kind="admission-offers"
                            :record-id="workItem.offer.id"
                          >
                            {{ workItem.offer.offerNumber }}
                          </EmhareCompactRecordLink>
                        </p>
                      </div>
                      <div>
                        <p class="text-xs uppercase text-muted">Current PDF</p>
                        <p class="text-sm">
                          {{ latestStoredOfferDocument?.documentNumber ?? "Not generated" }}
                        </p>
                      </div>
                      <div>
                        <p class="text-xs uppercase text-muted">Portal / email</p>
                        <p class="text-sm">
                          {{
                            workItem.publications[0]
                              ? `Published · ${formatStatus(workItem.publications[0].emailStatus)}`
                              : "Not published"
                          }}
                        </p>
                      </div>
                    </div>
                    <EmhareOfferPostage
                      v-for="publication in workItem.publications"
                      :key="publication.id"
                      :offer-id="workItem.offer.id"
                      :publication="publication"
                      :address="profile?.postalAddress"
                      :can-record="
                        publication.current &&
                        workItem.offer.status !== 'WITHDRAWN' &&
                        auth.hasPermission('ADMISSIONS_OFFER_POSTAL_DISPATCH')
                      "
                      @saved="loadApplication({ background: true })"
                    />
                    <div v-if="latestStoredOfferDocument" class="flex flex-wrap justify-end gap-2">
                      <UButton
                        label="Preview offer letter"
                        icon="i-lucide-eye"
                        color="neutral"
                        variant="outline"
                        :loading="openingOfferDocument"
                        @click="openOfferDocument('inline')"
                      />
                      <UButton
                        label="Download offer letter"
                        icon="i-lucide-download"
                        color="neutral"
                        variant="outline"
                        :loading="openingOfferDocument"
                        @click="openOfferDocument('attachment')"
                      />
                    </div>
                    <UAlert
                      v-else
                      color="info"
                      variant="soft"
                      icon="i-lucide-file-clock"
                      title="Offer letter not available"
                      description="Generate and store the offer-letter PDF before previewing or downloading it."
                    />
                  </div>
                </template>

                <template #audit>
                  <section
                    aria-label="Audit history"
                    class="rounded-lg border border-muted bg-default"
                  >
                    <div class="flex flex-wrap items-center justify-between gap-2 p-3">
                      <h2 class="text-base font-semibold text-highlighted">Audit history</h2>
                      <UButton
                        v-if="canReadApplication"
                        :to="`/operations/register-records/applications/${application.id}?tab=audit`"
                        label="Full record audit"
                        icon="i-lucide-history"
                        size="sm"
                        variant="outline"
                      />
                    </div>
                    <ol
                      v-if="auditEvents.length"
                      class="divide-y divide-muted border-t border-muted"
                      aria-label="Status changes, newest first"
                    >
                      <li
                        v-for="event in auditEvents"
                        :key="event.id"
                        class="grid gap-1.5 p-3 sm:grid-cols-[10rem_minmax(0,1fr)]"
                      >
                        <time :datetime="event.changedAt" class="text-xs text-muted">{{
                          formatDateTime(event.changedAt)
                        }}</time>
                        <div class="min-w-0 space-y-1 text-sm break-words">
                          <p class="font-medium text-highlighted">
                            <span v-if="event.fromStatus" class="text-muted"
                              >{{ formatStatus(event.fromStatus) }} → </span
                            >{{ formatStatus(event.toStatus) }}
                          </p>
                          <p v-if="event.reason">{{ event.reason }}</p>
                          <p class="text-xs text-muted">
                            <template v-if="event.changedByUserId"
                              >Recorded by
                              {{
                                actorNames[event.changedByUserId] || event.changedByUserId
                              }}</template
                            >
                            <template v-else>Actor not recorded</template>
                          </p>
                        </div>
                      </li>
                    </ol>
                    <p v-else class="border-t border-muted p-3 text-sm text-muted">
                      No status changes recorded.
                    </p>
                  </section>
                </template>
              </UTabs>
            </section>
          </main>
        </div>
      </div>
    </template>
  </UDashboardPanel>
</template>
