<script setup lang="ts">
import {
  displayPhone,
  phoneNumber,
  validOptionalPhone,
} from "@emhare/portal-shell/utils/phone-number";
import EmhareQualificationStage from "@emhare/portal-shell/components/domain/admissions/EmhareQualificationStage.vue";
import {
  entryOptions,
  isQualificationStage,
  qualificationDraft,
  splitQualificationSections,
  stageRequest,
  type QualificationDraft,
} from "@emhare/portal-shell/utils/qualification-stage";

import {
  applicantDisplayNumber,
  formatNationalId,
  validNationalId,
} from "@emhare/portal-shell/utils/applicant-identity";
import type { StaffSponsorship } from "@emhare/portal-shell/types/admissions";
import { schoolCountryName } from "@emhare/portal-shell/utils/school-country";
import {
  expandDocumentEvidence,
  qualificationCertificateLabel,
} from "@emhare/portal-shell/utils/admissions-document-evidence";
// Author: Tinashe K
import Swal from "sweetalert2";
import type {
  AdmissionsApplicationSummary,
  ApplicantApplicationWorkspace,
  ApplicantEmploymentHistory,
  ApplicantNextOfKin,
  ApplicantQualificationResult,
  ApplicantQualificationSitting,
  ApplicantDocumentPrefill,
  ApplicantReferee,
  ApplicationWorkspaceSection,
  ApplicationDocumentRequirementState,
  ApplicationTypeOption,
  ProgrammeOption,
  QualificationReferenceData,
  IdentityName,
  IdentityNameCorrectionSummary,
} from "@emhare/portal-shell/types/admissions";
import type {
  UploadedDocumentDownload,
  UploadedDocumentSummary,
} from "@emhare/portal-shell/types/documents";
import type {
  ApplicationHostedCheckout,
  ApplicationPaymentOptions,
} from "@emhare/portal-shell/types/finance";
import { entryOptionSelectionsByProgramme } from "@emhare/portal-shell/utils/admissions-route";

import { registerRecordsById, requestRegisterPage } from "@emhare/portal-shell/utils/register-page";
import {
  applicationPaths,
  priorStudy,
  type FurtherStudy,
} from "@emhare/portal-shell/utils/portal-access";
const props = defineProps<{ study?: FurtherStudy }>();
const paths = applicationPaths(Boolean(props.study));

type CountryOption = {
  id: string;
  iso2Code: string;
  iso3Code: string;
  name: string;
  nationalityName: string;
};
type InlineEditorKind =
  "kin" | "employment" | "referee" | "qualification" | "result" | "document" | null;
type QualificationResultDraft = {
  clientId: number;
  subjectId: string;
  grade: string;
  principalSubject: boolean;
  expectedVersion: number;
};
type ProfessionalAchievementDraft = {
  type: string;
  title: string;
  organisation: string;
  achievedOn: string;
  description: string;
};
type ApplicationPaymentReconciliation = {
  status: "PENDING" | "PAID" | "EXPIRED" | "CANCELLED";
  workflowCleared: boolean;
};

const route = useRoute();
const router = useRouter();
const api = useEmhareApi();
const auth = useEmhareAuth();
const toast = useToast();
const { confirmAction, showError, showSuccess } = useEmhareConfirm();
const applicationId = computed(() => String(route.params.applicationId));

const workspace = ref<ApplicantApplicationWorkspace | null>(null);
const identityNameMismatch = ref<IdentityNameCorrectionSummary | null>(null);
const identityNameCorrectionWorking = ref(false);
const configuredRoute = ref<ApplicationTypeOption | null>(null);
const qualificationReferences = ref<QualificationReferenceData | null>(null);
const countries = ref<CountryOption[]>([]);
const loading = ref(true);
const working = ref(false);
const loadError = ref("");
const activeSectionCode = ref("");
const stageDraft = ref<QualificationDraft | null>(null);
const entryLabel = computed(
  () => entryOptions.find((item) => item.value === workspace.value?.application.entryType)?.label,
);
const declarationChecked = ref(false);
const declarationAttempted = ref(false);
const reviewWarnings = computed(() => {
  const current = workspace.value;
  if (!current) return [];
  const declaration = current.sections.find((section) => section.code === "REVIEW_DECLARATION");
  return current.missingRequirements.filter(
    (message) =>
      !message.startsWith(declaration?.name + ":") &&
      !/^(review and declaration|declaration):|review and accept the applicant declaration/i.test(
        message,
      ),
  );
});
const inlineEditor = ref<InlineEditorKind>(null);
const editingId = ref<string | null>(null);
const selectedSittingId = ref<string | null>(null);
const profileSaveState = ref<"saved" | "saving" | "dirty" | "error">("saved");
const lastSavedAt = ref("");
const sectionDraftBaseline = ref("");
const sectionError = ref("");
const fieldErrors = ref<Record<string, string>>({});
const savingSection = ref(false);
const selectedReviewDocument = ref<ApplicationDocumentRequirementState | null>(null);
const reviewDocumentDownload = ref<UploadedDocumentDownload | null>(null);
const loadingReviewDocumentId = ref<string | null>(null);
const reviewDocumentError = ref("");
const paymentOptions = ref<ApplicationPaymentOptions | null>(null);
const previewPaymentProofId = ref<string | null>(null);
const paymentProofDocuments = ref<UploadedDocumentSummary[]>([]);
const paymentProofTotal = ref(0);
const paymentProofPage = ref(1);
let proofGeneration = 0;
async function loadPaymentProofs(page: number) {
  const generation = ++proofGeneration;
  const id = workspace.value?.application.payment?.financePaymentReferenceId;
  if (!id) return;
  const result = await api.request<{ items: UploadedDocumentSummary[]; totalElements: number }>(
    `/api/documents/uploads?ownerType=FINANCE_RECORD&ownerId=${encodeURIComponent(id)}&documentTypeCode=PROOF_OF_PAYMENT&page=${page - 1}&size=25`,
  );
  if (generation !== proofGeneration) return;
  paymentProofDocuments.value = result.items;
  paymentProofTotal.value = result.totalElements;
  paymentProofPage.value = page;
}
async function changeProofPage(page: number) {
  try {
    await loadPaymentProofs(page);
  } catch (error) {
    await showError("Payment evidence could not be loaded", api.errorMessage(error));
  }
}
const paymentDetailsLoading = ref(false);
const paymentReconciliationLoading = ref(false);
const paymentProofForm = reactive<{ file: File | File[] | null }>({ file: null });
const paymentCheckout = ref<ApplicationHostedCheckout | null>(null);
const paymentCheckoutOpen = ref(false);
const paymentCheckoutFrame = ref<HTMLIFrameElement | null>(null);
const paymentCheckoutPanel = ref<HTMLElement | null>(null);
let paymentCheckoutRequestPosted = false;
let pendingPaymentReconciliationChecked = false;
const hydratedIdentityDocumentIds = new Set<string>();
let profileSaveTimer: ReturnType<typeof setTimeout> | null = null;
let applyingWorkspace = false;
let workspaceDisposed = false;

const profileForm = reactive({
  applicantCategoryCode: "",
  titleCode: "",
  firstName: "",
  middleNames: "",
  lastName: "",
  dateOfBirth: "",
  genderCode: "",
  maritalStatusCode: "",
  nationalIdNumber: "",
  passportNumber: "",
  countryId: "",
  nationalityCountryId: "",
  placeOfBirth: "",
  disabilityStatusCode: "",
  specialNeeds: "",
  sponsorTypeCode: "",
  staffSponsorship: null as StaffSponsorship | null,
  primaryEmail: "",
  primaryPhone: "",
  postalAddress: "",
  residentialAddress: "",
  expectedVersion: 0,
});
const kinForm = reactive({
  fullName: "",
  relationshipCode: "",
  phoneNumber: "",
  email: "",
  address: "",
  primary: false,
  expectedVersion: 0,
});
const employmentForm = reactive({
  employerName: "",
  positionTitle: "",
  startedOn: "",
  endedOn: "",
  current: false,
  responsibilities: "",
  expectedVersion: 0,
});
const refereeForm = reactive({
  fullName: "",
  title: "",
  organisation: "",
  positionTitle: "",
  expertise: "",
  relationshipToApplicant: "",
  email: "",
  phoneNumber: "",
  workPhoneNumber: "",
  postalAddress: "",
  expectedVersion: 0,
});
const qualificationEditorVersion = ref(0);
const qualificationForm = reactive({
  kind: "",
  level: "",
  examBodyId: "",
  institutionName: "",
  centreNumber: "",
  candidateNumber: "",
  yearWritten: null as number | null,
  durationMonths: null as number | null,
  countryId: "",
  documentId: "",
  awardTypeCode: "",
  qualificationName: "",
  expectedVersion: 0,
});
const resultForms = ref<QualificationResultDraft[]>([]);
let nextResultDraftId = 1;
const programmeIds = ref<string[]>([]);
const entryOptionIdsByProgramme = reactive<Record<string, string[]>>({});
const priorUzForm = reactive({
  previouslyStudiedAtUz: false,
  registrationNumber: "",
  enrolmentStartedOn: "",
  enrolmentEndedOn: "",
  previouslyAcceptedOffer: false,
  previouslyTookUpPlace: false,
});
const achievementsDeclaredNone = ref(false);
const achievementForms = ref<ProfessionalAchievementDraft[]>([]);
const documentForm = reactive<{ requirementCode: string; file: File | File[] | null }>({
  requirementCode: "",
  file: null,
});

const isDraft = computed(() => workspace.value?.application.status === "DRAFT");
// Admissions accepts a replacement for rejected evidence while a submitted application awaits review.
function canUploadEvidence(requirement: ApplicationDocumentRequirementState) {
  return (
    isDraft.value ||
    (workspace.value?.application.status === "SUBMITTED" && requirement.state === "REJECTED")
  );
}
const allDocumentRequirements = computed(() => workspace.value?.documents.requirements ?? []);
function employmentEvidence(employmentId: string) {
  return allDocumentRequirements.value.find(
    (row) => row.requirementCode === "EMPLOYMENT_RECORD_" + employmentId.toUpperCase(),
  );
}
const reviewDocumentRequirements = computed(() =>
  expandDocumentEvidence(allDocumentRequirements.value),
);
const personalEvidenceRequirements = computed(() =>
  allDocumentRequirements.value.filter(
    (requirement) =>
      requirement.captureSectionCode === "PERSONAL_DETAILS" ||
      ["NATIONAL_ID", "BIRTH_CERTIFICATE", "PASSPORT", "IDENTITY_DOCUMENT"].includes(
        requirement.requirementCode,
      ),
  ),
);
const supportingDocumentRequirements = computed(() =>
  allDocumentRequirements.value.filter(
    (requirement) => requirement.captureSectionCode === "SUPPORTING_DOCUMENTS",
  ),
);
const personalEvidenceReady = computed(
  () =>
    personalEvidenceRequirements.value.length === 0 ||
    personalEvidenceRequirements.value.every(
      (requirement) => !requirement.required || ["PENDING", "VERIFIED"].includes(requirement.state),
    ),
);
const personalFieldsDisabled = computed(() => !isDraft.value || !personalEvidenceReady.value);
const workspaceSections = computed(() =>
  (workspace.value?.sections ?? []).filter(
    (section) => section.code !== "DOCUMENTS" || supportingDocumentRequirements.value.length > 0,
  ),
);
const activeSection = computed(
  () => workspaceSections.value.find((section) => section.code === activeSectionCode.value) ?? null,
);
const referenceProgress = computed(() => {
  const referees = workspace.value?.referees ?? [];
  return {
    required: activeSection.value?.required ? Math.max(1, activeSection.value.minimumRecords) : 0,
    invited: referees.filter((referee) => referee.invitationStatus !== "NOT_SENT").length,
    received: referees.filter((referee) => referee.countsTowardsRequirement).length,
  };
});
const activeSectionIndex = computed(() =>
  workspaceSections.value.findIndex((section) => section.code === activeSectionCode.value),
);
const previousWorkspaceSection = computed(() =>
  activeSectionIndex.value > 0 ? workspaceSections.value[activeSectionIndex.value - 1] : null,
);
const nextWorkspaceSection = computed(() => {
  const nextIndex = activeSectionIndex.value + 1;
  return nextIndex >= 0 && nextIndex < workspaceSections.value.length
    ? workspaceSections.value[nextIndex]
    : null;
});
const nationalIdRequired = computed(() => profileForm.applicantCategoryCode === "LOCAL");
const identityFields = computed(() =>
  nationalIdRequired.value
    ? { "National ID number": profileForm.nationalIdNumber }
    : { "Passport number": profileForm.passportNumber },
);
function updateNationalId(value: unknown) {
  profileForm.nationalIdNumber = formatNationalId(String(value ?? ""));
  delete fieldErrors.value["National ID number"];
}
const otherDisability = computed(() => profileForm.disabilityStatusCode === "OTHER");

function updateDisabilityStatus(value: unknown) {
  const status = nullableString(value) ?? "";
  if (status !== profileForm.disabilityStatusCode) profileForm.specialNeeds = "";
  profileForm.disabilityStatusCode = status;
}

const requiredAdditionalDetails = computed(() => {
  const sponsorship = profileForm.staffSponsorship;
  return {
    ...((sponsorship?.staffMember || sponsorship?.staffDependant) && {
      "Staff employment code number": sponsorship.employeeNumber,
    }),
    ...(sponsorship?.staffDependant && {
      "Relationship to the staff member": sponsorship.relationship,
    }),
    ...(otherDisability.value && { "Specify other disability": profileForm.specialNeeds }),
  };
});

const profileReadyForAutosave = computed(() =>
  Boolean(
    nullableString(profileForm.applicantCategoryCode) &&
    nullableString(profileForm.titleCode) &&
    nullableString(profileForm.firstName) &&
    nullableString(profileForm.lastName) &&
    localDate(profileForm.dateOfBirth) &&
    nullableString(profileForm.genderCode) &&
    (!nationalIdRequired.value || validNationalId(profileForm.nationalIdNumber)) &&
    Object.values(identityFields.value).every((value) => nullableString(value)) &&
    nullableString(profileForm.countryId) &&
    nullableString(profileForm.nationalityCountryId) &&
    nullableString(profileForm.primaryEmail) &&
    phoneNumber(profileForm.primaryPhone) &&
    nullableString(profileForm.residentialAddress) &&
    Object.values(requiredAdditionalDetails.value).every((value) => value?.trim()),
  ),
);
const completedSectionCount = computed(
  () =>
    workspaceSections.value.filter((section) => ["COMPLETE", "VERIFIED"].includes(section.status))
      .length ?? 0,
);
const preDraftJourneySteps = computed(() => [
  {
    id: "APPLICATION_ROUTE",
    title: "Application route",

    icon: "i-lucide-map",
    required: true,
    disabled: true,
    status: "complete" as const,
  },
]);
const completedJourneyStepCount = computed(
  () => preDraftJourneySteps.value.length + completedSectionCount.value,
);
const progressPercentage = computed(() => {
  const total = applicationJourneySections.value.length;
  return total ? Math.round((completedJourneyStepCount.value / total) * 100) : 0;
});
const applicationJourneySections = computed(() => [
  ...preDraftJourneySteps.value,
  ...workspaceSections.value.map((section) => ({
    id: section.code,
    title: displaySectionName(section),

    icon:
      section.code === "PERSONAL_DETAILS"
        ? "i-lucide-contact-round"
        : section.code === "QUALIFICATIONS" || isQualificationStage(section.code)
          ? "i-lucide-graduation-cap"
          : section.code === "PROGRAMME_CHOICES"
            ? "i-lucide-list-ordered"
            : section.code === "DOCUMENTS"
              ? "i-lucide-folder-check"
              : section.code === "PAYMENT"
                ? "i-lucide-receipt-text"
                : section.code === "REVIEW_DECLARATION"
                  ? "i-lucide-file-check-2"
                  : "i-lucide-circle-dot",
    required: section.required,
    disabled: false,
    status: ["COMPLETE", "VERIFIED"].includes(section.status)
      ? ("complete" as const)
      : ["REJECTED", "CORRECTION_REQUIRED"].includes(section.status)
        ? ("attention" as const)
        : section.code === activeSectionCode.value
          ? ("current" as const)
          : ("pending" as const),
  })),
]);
const activeJourneyStepIndex = computed(
  () => preDraftJourneySteps.value.length + activeSectionIndex.value,
);
const selectedResultSitting = computed(
  () =>
    workspace.value?.qualifications.find((sitting) => sitting.id === selectedSittingId.value) ??
    null,
);
const resultQualificationLevel = computed(
  () => selectedResultSitting.value?.level ?? qualificationForm.level,
);
const activeSubjectCatalogueLevel = computed(() =>
  inlineEditor.value === "result" ? resultQualificationLevel.value : qualificationForm.level,
);
const resultBatchReady = computed(
  () =>
    resultForms.value.length > 0 &&
    resultForms.value.every((result) => Boolean(result.subjectId && result.grade)) &&
    new Set(resultForms.value.map((result) => result.subjectId)).size === resultForms.value.length,
);
const schoolQualification = computed(() => ["O_LEVEL", "A_LEVEL"].includes(qualificationForm.kind));
const qualificationAggregateReady = computed(
  () =>
    Boolean(qualificationForm.documentId) &&
    Boolean(qualificationForm.yearWritten) &&
    (schoolQualification.value
      ? Boolean(qualificationForm.examBodyId) &&
        Boolean(qualificationForm.institutionName) &&
        Boolean(qualificationForm.centreNumber) &&
        Boolean(qualificationForm.candidateNumber) &&
        resultBatchReady.value
      : Boolean(qualificationForm.qualificationName) &&
        Boolean(qualificationForm.institutionName) &&
        Boolean(qualificationForm.countryId) &&
        (qualificationForm.durationMonths ?? 0) > 0),
);
const eligibleProgrammes = ref<ProgrammeOption[]>([]);
const programmeItems = computed(() =>
  eligibleProgrammes.value.map((programme) => ({
    label: `${programme.code} · ${programme.name}`,
    value: programme.id,
    description: programme.programmeVersionCode
      ? `${programme.owningAcademicUnitName} · Curriculum ${programme.programmeVersionCode}`
      : programme.owningAcademicUnitName,
  })),
);
const uploadableRequirements = computed(
  () =>
    supportingDocumentRequirements.value
      .filter((requirement) => ["MISSING", "REJECTED"].includes(requirement.state))
      .map((requirement) => ({
        label: `${requirement.requirementName}${requirement.required ? " · Required" : ""}`,
        value: requirement.requirementCode,
      })) ?? [],
);
const reviewDocumentIsImage = computed(
  () => reviewDocumentDownload.value?.mimeType.startsWith("image/") ?? false,
);
const reviewDocumentIsPdf = computed(
  () => reviewDocumentDownload.value?.mimeType === "application/pdf",
);

onMounted(async () => {
  window.addEventListener("message", handlePaymentCheckoutMessage);
  await auth.loadUser();
  if (!auth.authenticated.value) return;
  await auth.syncCoreUser();
  await loadWorkspace(true);
});

onBeforeUnmount(() => {
  workspaceDisposed = true;
  window.removeEventListener("message", handlePaymentCheckoutMessage);
  if (profileSaveTimer) clearTimeout(profileSaveTimer);
});

watch(
  profileForm,
  () => {
    if (applyingWorkspace || !isDraft.value) return;
    profileSaveState.value = "dirty";
    for (const [label, value] of Object.entries(requiredAdditionalDetails.value)) {
      if (value?.trim()) delete fieldErrors.value[label];
    }
    if (profileSaveTimer) clearTimeout(profileSaveTimer);
    if (!profileReadyForAutosave.value) return;
    profileSaveTimer = setTimeout(saveProfile, 900);
  },
  { deep: true },
);

watch(paymentCheckoutOpen, (open) => {
  if (open) return;
  paymentCheckout.value = null;
  paymentCheckoutRequestPosted = false;
});

watch(
  () => qualificationForm.kind,
  (kind, previousKind) => {
    const selected = workspace.value?.qualificationTypes.find((option) => option.value === kind);
    if (!selected) return;
    qualificationForm.level = selected.level;
    qualificationForm.awardTypeCode = selected.awardTypeCode ?? "";
    if (!editingId.value && ["O_LEVEL", "A_LEVEL"].includes(kind) && kind !== previousKind) {
      resultForms.value = Array.from({ length: kind === "O_LEVEL" ? 8 : 3 }, () =>
        createResultDraft(),
      );
    } else if (!["O_LEVEL", "A_LEVEL"].includes(kind)) {
      resultForms.value = [];
    }
  },
);

// A proof chosen while another action is running uploads as soon as the page is idle. A file
// whose upload failed stays selected for the applicant but is not retried automatically.
let failedPaymentProof: File | null = null;
watch(
  () => [paymentProofForm.file, working.value] as const,
  ([value, busy]) => {
    const file = Array.isArray(value) ? value[0] : value;
    if (file && !busy && file !== failedPaymentProof) void uploadPaymentProof();
  },
);

async function loadWorkspace(loadReferences = false) {
  loading.value = true;
  loadError.value = "";
  try {
    const loaded = await api.request<ApplicantApplicationWorkspace>(
      `/api/admissions/applications/${applicationId.value}/workspace`,
    );
    if (loadReferences) {
      [countries.value, eligibleProgrammes.value, configuredRoute.value] = await Promise.all([
        registerRecordsById<CountryOption>(api, "countries", [
          loaded.profile.countryId,
          loaded.profile.nationalityCountryId,
          ...loaded.qualifications.map((sitting) => sitting.countryId),
        ]),
        registerRecordsById<ProgrammeOption>(
          api,
          "/api/admissions/lookups/myProgrammes",
          loaded.application.programmeChoices.map((choice) => choice.programmeId),
          true,
          { applicationId: applicationId.value },
        ),
        loaded.sections?.length
          ? null
          : api.request<ApplicationTypeOption>(
              `/api/admissions/lookups/myRoute?applicationId=${encodeURIComponent(applicationId.value)}`,
            ),
      ]);
    }
    let currentWorkspace = loaded;
    if (!pendingPaymentReconciliationChecked && loaded.application.payment?.status === "PENDING") {
      pendingPaymentReconciliationChecked = true;
      try {
        const reconciliation = await requestPaymentReconciliation();
        if (reconciliation.workflowCleared) {
          currentWorkspace = await waitForPaymentProjection(loaded);
        }
      } catch {
        // Keep the payment page usable when a background status check is temporarily unavailable.
      }
    }
    applyWorkspace(currentWorkspace);
    if (
      loadReferences &&
      route.query?.section === "PAYMENT" &&
      workspaceSections.value.some((section) => section.code === "PAYMENT")
    )
      activeSectionCode.value = "PAYMENT";
    await hydrateExistingIdentityNameMismatch(currentWorkspace);
    await loadPaymentDetails();
    prepareInlineEditorForSection(activeSectionCode.value);
  } catch (error) {
    loadError.value = api.errorMessage(error, "The application workspace could not be loaded.");
  } finally {
    loading.value = false;
  }
}

async function loadPaymentDetails() {
  const payment = workspace.value?.application.payment;
  if (!workspace.value?.application.paymentRequired || !payment) {
    paymentOptions.value = null;
    proofGeneration++;
    paymentProofTotal.value = 0;
    paymentProofDocuments.value = [];
    return;
  }
  paymentDetailsLoading.value = true;
  try {
    const [options] = await Promise.all([
      api.request<ApplicationPaymentOptions>(
        `/api/finance/application-payment-references/by-application/${applicationId.value}/payment-options`,
      ),
      changeProofPage(1),
    ]);
    paymentOptions.value = options;
  } catch (error) {
    await showError("Payment options could not be loaded", api.errorMessage(error));
  } finally {
    paymentDetailsLoading.value = false;
  }
}

async function uploadPaymentProof() {
  const payment = workspace.value?.application.payment;
  const file = Array.isArray(paymentProofForm.file)
    ? paymentProofForm.file[0]
    : paymentProofForm.file;
  if (!payment || !file) return;
  working.value = true;
  try {
    const rejectedProof =
      paymentProofTotal.value > 25
        ? (
            await api.request<{ items: UploadedDocumentSummary[] }>(
              `/api/documents/uploads?ownerType=FINANCE_RECORD&ownerId=${encodeURIComponent(payment.financePaymentReferenceId)}&documentTypeCode=PROOF_OF_PAYMENT&status=REJECTED&page=0&size=1`,
            )
          ).items[0]
        : paymentProofDocuments.value.find(
            (document) => document.verificationStatus === "REJECTED",
          );
    const formData = new FormData();
    formData.append("ownerType", "FINANCE_RECORD");
    formData.append("ownerId", payment.financePaymentReferenceId);
    formData.append("documentTypeCode", "PROOF_OF_PAYMENT");
    if (rejectedProof) formData.append("replacesDocumentId", rejectedProof.id);
    formData.append("file", file);
    await api.request<UploadedDocumentSummary>("/api/documents/uploads", {
      method: "POST",
      body: formData,
    });
    paymentProofForm.file = null;
    await loadWorkspace();
    await showSuccess(
      "Proof of payment uploaded",
      "You can submit while Finance checks your payment. Complete the remaining sections and accept the declaration.",
    );
  } catch (error) {
    failedPaymentProof = file;
    await showError("Proof of payment could not be uploaded", api.errorMessage(error));
  } finally {
    working.value = false;
  }
}

async function startOnlinePayment() {
  if (!paymentOptions.value?.onlinePayment.available || !workspace.value?.application.payment)
    return;
  working.value = true;
  try {
    paymentCheckout.value = await api.request<ApplicationHostedCheckout>(
      `/api/finance/application-payment-references/by-application/${applicationId.value}/online-checkouts`,
      { method: "POST", body: { emailAddress: workspace.value.profile.primaryEmail } },
    );
    paymentCheckoutRequestPosted = false;
    paymentCheckoutOpen.value = true;
    await nextTick();
    paymentCheckoutPanel.value?.scrollIntoView({ behavior: "smooth", block: "start" });
  } catch (error) {
    await showError("Online payment could not be started", api.errorMessage(error));
  } finally {
    working.value = false;
  }
}

async function requestPaymentReconciliation(attemptId?: string) {
  return api.request<ApplicationPaymentReconciliation>(
    `/api/finance/application-payment-references/by-application/${applicationId.value}/online-checkouts/reconcile`,
    { method: "POST", body: attemptId ? { attemptId } : {} },
  );
}

async function waitForPaymentProjection(initialWorkspace: ApplicantApplicationWorkspace) {
  let latestWorkspace = initialWorkspace;
  for (let attemptNumber = 0; attemptNumber < 12; attemptNumber += 1) {
    if (attemptNumber > 0) {
      await new Promise((resolve) => setTimeout(resolve, 400));
    }
    latestWorkspace = await api.request<ApplicantApplicationWorkspace>(
      `/api/admissions/applications/${applicationId.value}/workspace`,
    );
    if (latestWorkspace.application.paymentClearanceStatus === "PAID") {
      return latestWorkspace;
    }
  }
  return latestWorkspace;
}

async function checkPaymentStatus() {
  paymentReconciliationLoading.value = true;
  try {
    const reconciliation = await requestPaymentReconciliation();
    if (!reconciliation.workflowCleared) {
      await showError(
        "Payment not yet confirmed",
        "The bank has not confirmed a completed payment yet. Please try again shortly.",
      );
      return;
    }
    const refreshedWorkspace = await waitForPaymentProjection(workspace.value!);
    applyWorkspace(refreshedWorkspace);
    await loadPaymentDetails();
    await showSuccess("Payment confirmed", "Your application fee has been cleared.");
  } catch (error) {
    await showError("Payment status could not be checked", api.errorMessage(error));
  } finally {
    paymentReconciliationLoading.value = false;
  }
}

function postPaymentRequestToCheckout() {
  const checkout = paymentCheckout.value;
  const checkoutWindow = paymentCheckoutFrame.value?.contentWindow;
  if (!checkout || !checkoutWindow || paymentCheckoutRequestPosted) return;
  const checkoutOrigin = new URL(checkout.embeddedCheckoutUrl).origin;
  const form = Object.entries(checkout.formParameters).map(([name, value]) => ({
    id: name,
    name,
    type: "hidden",
    value,
  }));
  checkoutWindow.postMessage(JSON.stringify({ form }), checkoutOrigin);
  paymentCheckoutRequestPosted = true;
}

async function handlePaymentCheckoutMessage(event: MessageEvent) {
  const checkout = paymentCheckout.value;
  if (
    !checkout ||
    event.source !== paymentCheckoutFrame.value?.contentWindow ||
    ![new URL(checkout.embeddedCheckoutUrl).origin, checkout.returnMessageOrigin].includes(
      event.origin,
    )
  )
    return;
  let result: Record<string, unknown>;
  try {
    const parsed = typeof event.data === "string" ? JSON.parse(event.data) : event.data;
    if (!parsed || typeof parsed !== "object" || Array.isArray(parsed)) return;
    result = parsed as Record<string, unknown>;
  } catch {
    return;
  }
  const status = String(result.Lite_Payment_Card_Status ?? "");
  if (!status) return;
  const expectedMerchantTrace = checkout.formParameters.Lite_Merchant_Trace;
  const returnedMerchantTrace = String(result.Lite_Merchant_Trace ?? "");
  if (returnedMerchantTrace && returnedMerchantTrace !== expectedMerchantTrace) return;

  if (status !== "0") {
    paymentCheckoutOpen.value = false;
    await loadWorkspace();
    await showError(
      "Payment was not completed",
      "No payment has been confirmed. You can try again or upload proof of a bank payment.",
    );
    return;
  }

  paymentReconciliationLoading.value = true;
  try {
    const reconciliation = await requestPaymentReconciliation(checkout.attemptId);
    paymentCheckoutOpen.value = false;
    if (!reconciliation.workflowCleared) {
      await showError(
        "Check payment status before retrying",
        "The bank response has not been verified yet. Use Check payment status to try again.",
      );
      return;
    }
    const refreshedWorkspace = await waitForPaymentProjection(workspace.value!);
    applyWorkspace(refreshedWorkspace);
    await loadPaymentDetails();
    await showSuccess("Payment confirmed", "Your application fee has been cleared.");
  } catch (error) {
    paymentCheckoutOpen.value = false;
    await showError(
      "Check payment status before retrying",
      api.errorMessage(
        error,
        "The bank response could not be verified yet. Use Check payment status to try again.",
      ),
    );
  } finally {
    paymentReconciliationLoading.value = false;
  }
}

function cancelOnlinePayment() {
  paymentCheckoutOpen.value = false;
}

function applyWorkspace(value: ApplicantApplicationWorkspace) {
  applyingWorkspace = true;
  const sections = splitQualificationSections(
    normaliseWorkspaceSections(value),
    value.application.entryType,
    value.qualifications,
  );
  workspace.value = { ...value, sections };
  if (value.identityNameCorrection || identityNameMismatch.value?.id) {
    identityNameMismatch.value = value.identityNameCorrection;
  }
  const profile = value.profile;
  Object.assign(profileForm, {
    applicantCategoryCode: profile.applicantCategoryCode,
    titleCode: profile.titleCode ?? "",
    firstName: profile.firstName,
    middleNames: profile.middleNames ?? "",
    lastName: profile.lastName,
    dateOfBirth: profile.dateOfBirth ?? "",
    genderCode: profile.genderCode ?? "",
    maritalStatusCode: profile.maritalStatusCode ?? "",
    nationalIdNumber: formatNationalId(profile.nationalIdNumber ?? ""),
    passportNumber: profile.passportNumber ?? "",
    countryId: profile.countryId ?? "",
    nationalityCountryId: profile.nationalityCountryId ?? "",
    placeOfBirth: profile.placeOfBirth ?? "",
    disabilityStatusCode: profile.disabilityStatusCode ?? "",
    specialNeeds: profile.specialNeeds ?? "",
    sponsorTypeCode: profile.sponsorTypeCode ?? "",
    staffSponsorship: profile.staffSponsorship ?? null,
    primaryEmail: profile.primaryEmail,
    primaryPhone: profile.primaryPhone ?? "",
    postalAddress: profile.postalAddress ?? "",
    residentialAddress: profile.residentialAddress ?? "",
    expectedVersion: profile.version,
  });
  programmeIds.value = value.application.programmeChoices
    .sort((a, b) => a.choiceRank - b.choiceRank)
    .map((choice) => choice.programmeId);
  Object.keys(entryOptionIdsByProgramme).forEach(
    (programmeId) => delete entryOptionIdsByProgramme[programmeId],
  );
  Object.assign(entryOptionIdsByProgramme, entryOptionSelectionsByProgramme(value));
  Object.assign(
    priorUzForm,
    value.priorUzDeclaration
      ? {
          previouslyStudiedAtUz: value.priorUzDeclaration.previouslyStudiedAtUz,
          registrationNumber: value.priorUzDeclaration.registrationNumber ?? "",
          enrolmentStartedOn: value.priorUzDeclaration.enrolmentStartedOn ?? "",
          enrolmentEndedOn: value.priorUzDeclaration.enrolmentEndedOn ?? "",
          previouslyAcceptedOffer: value.priorUzDeclaration.previouslyAcceptedOffer ?? false,
          previouslyTookUpPlace: value.priorUzDeclaration.previouslyTookUpPlace ?? false,
        }
      : priorStudy(props.study),
  );
  achievementsDeclaredNone.value = value.professionalAchievementsDeclaredNone;
  achievementForms.value = value.professionalAchievements.map((achievement) => ({
    type: achievement.type,
    title: achievement.title,
    organisation: achievement.organisation ?? "",
    achievedOn: achievement.achievedOn ?? "",
    description: achievement.description ?? "",
  }));
  if (
    !activeSectionCode.value ||
    !sections.some((section) => section.code === activeSectionCode.value)
  ) {
    activeSectionCode.value =
      sections.find((section) => !["COMPLETE", "VERIFIED"].includes(section.status))?.code ??
      sections[0]?.code ??
      "";
  }
  nextTick(() => {
    applyingWorkspace = false;
  });
}

function normaliseWorkspaceSections(
  value: ApplicantApplicationWorkspace,
): ApplicationWorkspaceSection[] {
  const sections = Array.isArray(value.sections) ? value.sections : [];
  const hasGeneralSupportingDocuments = value.documents.requirements.some(
    (requirement) => requirement.captureSectionCode === "SUPPORTING_DOCUMENTS",
  );
  if (sections.length) {
    return sections
      .filter(
        (section) =>
          (section.code !== "PAYMENT" || value.application.paymentRequired) &&
          (section.code !== "DOCUMENTS" || hasGeneralSupportingDocuments),
      )
      .sort((left, right) => left.sortOrder - right.sortOrder);
  }
  const configuredSections = configuredRoute.value?.sections;
  const sourceSections = configuredSections?.length
    ? configuredSections
    : fallbackApplicationSections(value);
  return sourceSections
    .filter(
      (section) =>
        (section.code !== "PAYMENT" || value.application.paymentRequired) &&
        (section.code !== "DOCUMENTS" || hasGeneralSupportingDocuments),
    )
    .sort((left, right) => left.sortOrder - right.sortOrder)
    .map((section) => ({
      id: `fallback-${section.code}`,
      code: section.code,
      name: section.name,
      required: section.required,
      repeatable: section.repeatable,
      minimumRecords: section.minimumRecords,
      sortOrder: section.sortOrder,
      ...sectionProgress(value, section.code, section.minimumRecords),
      version: 0,
    }));
}

function fallbackApplicationSections(value: ApplicantApplicationWorkspace) {
  const source = [
    {
      code: "PERSONAL_DETAILS",
      name: "Applicant details",
      required: true,
      repeatable: false,
      minimumRecords: 0,
      sortOrder: 10,
    },
    {
      code: "NEXT_OF_KIN",
      name: "Next of kin",
      required: true,
      repeatable: true,
      minimumRecords: 1,
      sortOrder: 20,
    },
    {
      code: "QUALIFICATIONS",
      name: "Qualifications",
      required: true,
      repeatable: true,
      minimumRecords: 1,
      sortOrder: 30,
    },
    {
      code: "PROGRAMME_CHOICES",
      name: "Programme choices",
      required: true,
      repeatable: true,
      minimumRecords: 1,
      sortOrder: 60,
    },
    {
      code: "DOCUMENTS",
      name: "Supporting documents",
      required: true,
      repeatable: true,
      minimumRecords: 0,
      sortOrder: 70,
    },
    {
      code: "PAYMENT",
      name: "Application fee",
      required: value.application.paymentRequired,
      repeatable: false,
      minimumRecords: 0,
      sortOrder: 80,
    },
    {
      code: "REVIEW_DECLARATION",
      name: "Review and declaration",
      required: true,
      repeatable: false,
      minimumRecords: 0,
      sortOrder: 90,
    },
  ];
  return source;
}

function sectionProgress(
  value: ApplicantApplicationWorkspace,
  code: string,
  minimumRecords: number,
): Pick<ApplicationWorkspaceSection, "status" | "completedAt" | "completionSummary"> {
  const minimum = Math.max(1, minimumRecords);
  if (code === "PERSONAL_DETAILS") {
    const complete = value.profile.missingRequiredFields.length === 0;
    return {
      status: complete ? "COMPLETE" : "IN_PROGRESS",
      completedAt: complete ? value.profile.updatedAt : null,
      completionSummary: complete
        ? "Applicant details complete."
        : value.profile.missingRequiredFields.join(", "),
    };
  }
  if (code === "NEXT_OF_KIN") return countSectionProgress(value.nextOfKin.length, minimum);
  if (code === "QUALIFICATIONS")
    return countSectionProgress(
      value.qualifications.filter((sitting) => sitting.results.length > 0).length,
      minimum,
    );
  if (code === "PRIOR_UZ_STUDY") return countSectionProgress(value.priorUzDeclaration ? 1 : 0, 1);
  if (code === "PROFESSIONAL_ACHIEVEMENTS")
    return countSectionProgress(
      value.professionalAchievementsDeclaredNone ? 1 : value.professionalAchievements.length,
      1,
    );
  if (code === "PROGRAMME_CHOICES")
    return countSectionProgress(value.application.programmeChoices.length, minimum);
  if (code === "DOCUMENTS") {
    return {
      status: value.documents.requiredDocumentsUploaded ? "COMPLETE" : "IN_PROGRESS",
      completedAt: null,
      completionSummary: value.documents.requiredDocumentsUploaded
        ? "Required documents uploaded."
        : "Required documents are missing or rejected.",
    };
  }
  if (code === "PAYMENT") {
    return {
      status:
        value.application.canEnterReview || value.readyForSubmission ? "COMPLETE" : "IN_PROGRESS",
      completedAt: null,
      completionSummary: value.application.canEnterReview
        ? "Application fee cleared."
        : value.readyForSubmission
          ? "Proof of payment uploaded. Finance verification is pending."
          : "Upload proof of payment or pay online before submitting.",
    };
  }
  if (code === "REVIEW_DECLARATION") {
    return {
      status: value.declarationAcceptedAt ? "COMPLETE" : "IN_PROGRESS",
      completedAt: value.declarationAcceptedAt,
      completionSummary: value.declarationAcceptedAt
        ? "Applicant declaration accepted."
        : "Review and accept the applicant declaration.",
    };
  }
  return { status: "IN_PROGRESS", completedAt: null, completionSummary: "Complete this section." };
}

function countSectionProgress(
  count: number,
  minimum: number,
): Pick<ApplicationWorkspaceSection, "status" | "completedAt" | "completionSummary"> {
  return {
    status: count >= minimum ? "COMPLETE" : "IN_PROGRESS",
    completedAt: null,
    completionSummary: `${count} of ${minimum} required record(s) captured.`,
  };
}

function displaySectionName(
  section: Pick<ApplicationWorkspaceSection, "code" | "name"> | null | undefined,
) {
  if (!section) return "";
  if (section.code === "PERSONAL_DETAILS") return "Applicant details";
  return section.code === "PROGRAMME_CHOICES" ? "Programme choices" : section.name;
}

function sectionDraftSnapshot() {
  if (stageDraft.value) return JSON.stringify(stageDraft.value);
  if (activeSectionCode.value === "PERSONAL_DETAILS") return JSON.stringify(profileRequestBody());
  if (activeSectionCode.value === "PRIOR_UZ_STUDY") return JSON.stringify(priorUzForm);
  if (activeSectionCode.value === "PROFESSIONAL_ACHIEVEMENTS")
    return JSON.stringify([achievementsDeclaredNone.value, achievementForms.value]);
  if (activeSectionCode.value === "PROGRAMME_CHOICES")
    return JSON.stringify([programmeIds.value, entryOptionIdsByProgramme]);
  const values = {
    kin: kinForm,
    employment: employmentForm,
    referee: refereeForm,
    qualification: [qualificationForm, resultForms.value],
    result: resultForms.value,
    document: null,
  };
  return JSON.stringify(inlineEditor.value ? values[inlineEditor.value] : null);
}
const sectionHasChanges = computed(() => sectionDraftSnapshot() !== sectionDraftBaseline.value);
const sectionCanSave = computed(
  () =>
    isDraft.value &&
    ((stageDraft.value &&
      !stageDraft.value.verified &&
      (activeSection.value?.required || !!stageDraft.value.kind)) ||
      [
        "PERSONAL_DETAILS",
        "PRIOR_UZ_STUDY",
        "PROFESSIONAL_ACHIEVEMENTS",
        "PROGRAMME_CHOICES",
      ].includes(activeSectionCode.value) ||
      ["kin", "employment", "referee", "qualification", "result"].includes(
        inlineEditor.value ?? "",
      )),
);
const sectionSaveDisabled = computed(
  () =>
    (inlineEditor.value === "qualification" && !qualificationAggregateReady.value) ||
    (inlineEditor.value === "result" && !resultBatchReady.value) ||
    (activeSectionCode.value === "PROGRAMME_CHOICES" && !programmeIds.value.length),
);
const sectionBusy = computed(
  () => working.value || savingSection.value || profileSaveState.value === "saving",
);

function rememberSectionDraft() {
  sectionDraftBaseline.value = sectionDraftSnapshot();
  sectionError.value = "";
  fieldErrors.value = {};
}

async function activateSection(sectionCode: string) {
  if (
    sectionCode === activeSectionCode.value ||
    !workspaceSections.value.some((section) => section.code === sectionCode)
  )
    return;
  if (sectionBusy.value) return;
  if (sectionHasChanges.value && !(await saveActiveSectionBeforeLeaving())) return;
  activeSectionCode.value = sectionCode;
  prepareInlineEditorForSection(sectionCode);
  nextTick(() => {
    const editor = document.getElementById("application-section-editor");
    editor?.scrollIntoView({ behavior: "instant", block: "start" });
    editor?.querySelector<HTMLElement>("h1")?.focus({ preventScroll: true });
  });
  // Finance can issue the reference after the draft opens, including during a section save.
  if (sectionCode === "PAYMENT" && !paymentOptions.value && !paymentDetailsLoading.value) {
    if (workspace.value?.application.payment) await loadPaymentDetails();
    else await loadWorkspace();
  }
}

function prepareInlineEditorForSection(sectionCode: string) {
  inlineEditor.value = null;
  editingId.value = null;
  stageDraft.value =
    isQualificationStage(sectionCode) && workspace.value
      ? qualificationDraft(workspace.value, sectionCode)
      : null;
  const previous = props.study?.completed[0];
  if (
    previous &&
    sectionCode === "SECOND_QUALIFICATION" &&
    stageDraft.value &&
    !stageDraft.value.schoolId &&
    !stageDraft.value.kind
  ) {
    Object.assign(stageDraft.value, {
      schoolName: "University of Zimbabwe",
      qualificationName: previous.name,
      from: previous.startedOn.slice(0, 4),
      to: previous.endedOn.slice(0, 4),
      awardYear: previous.endedOn.slice(0, 4),
    });
  }
  declarationAttempted.value = false;
  declarationChecked.value = false;
  if (isDraft.value) {
    const singleEntry = activeSection.value?.repeatable === false;
    if (
      sectionCode === "NEXT_OF_KIN" &&
      (singleEntry ||
        (workspace.value?.nextOfKin.length ?? 0) <
          Math.max(1, activeSection.value?.minimumRecords ?? 1))
    )
      openKin(singleEntry ? workspace.value?.nextOfKin[0] : undefined);
    else if (
      sectionCode === "EMPLOYMENT_HISTORY" &&
      (singleEntry ||
        (workspace.value?.employmentHistory.length ?? 0) <
          Math.max(1, activeSection.value?.minimumRecords ?? 1))
    )
      openEmployment(singleEntry ? workspace.value?.employmentHistory[0] : undefined);
    else if (
      sectionCode === "REFEREES" &&
      (singleEntry ||
        (workspace.value?.referees.length ?? 0) <
          Math.max(1, activeSection.value?.minimumRecords ?? 1))
    )
      openReferee(singleEntry ? workspace.value?.referees[0] : undefined);
    else if (
      sectionCode === "QUALIFICATIONS" &&
      (singleEntry ||
        (workspace.value?.qualifications.length ?? 0) <
          Math.max(1, activeSection.value?.minimumRecords ?? 1))
    )
      openQualification(singleEntry ? workspace.value?.qualifications[0] : undefined);
    else if (
      sectionCode === "PROFESSIONAL_ACHIEVEMENTS" &&
      !achievementsDeclaredNone.value &&
      !achievementForms.value.length
    )
      addAchievement();
  }
  rememberSectionDraft();
}

async function activatePreviousSection() {
  if (previousWorkspaceSection.value) await activateSection(previousWorkspaceSection.value.code);
}

function validateRequiredFields(fields: Record<string, unknown>) {
  fieldErrors.value = Object.fromEntries(
    Object.entries(fields)
      .filter(([, value]) => value == null || String(value).trim() === "")
      .map(([label]) => [label, `${label} is required.`]),
  );
  if (!Object.keys(fieldErrors.value).length) return true;
  sectionError.value = "Complete the highlighted fields.";
  nextTick(() =>
    document
      .querySelector<HTMLElement>('#application-section-editor [aria-invalid="true"]')
      ?.focus(),
  );
  return false;
}

async function saveActiveSectionBeforeLeaving(force = false): Promise<boolean> {
  if (!isDraft.value) return true;
  if (sectionBusy.value) return false;
  sectionError.value = "";
  savingSection.value = true;
  try {
    if (activeSectionCode.value === "PERSONAL_DETAILS") {
      if (!personalEvidenceReady.value) {
        sectionError.value = "Upload the required identity documents first.";
        return false;
      }
      if (!profileReadyForAutosave.value) {
        validateRequiredFields({
          Title: profileForm.titleCode,
          "First name": profileForm.firstName,
          "Last name": profileForm.lastName,
          "Date of birth": localDate(profileForm.dateOfBirth),
          Gender: profileForm.genderCode,
          ...identityFields.value,
          "Country of residence": profileForm.countryId,
          Nationality: profileForm.nationalityCountryId,
          Email: profileForm.primaryEmail,
          "Phone number": profileForm.primaryPhone,
          "Residential address": profileForm.residentialAddress,
          ...requiredAdditionalDetails.value,
        });
        if (
          nationalIdRequired.value &&
          profileForm.nationalIdNumber &&
          !validNationalId(profileForm.nationalIdNumber)
        ) {
          fieldErrors.value["National ID number"] =
            "Enter a national ID such as 63-123456-A-01 or 63-1234567-A-01.";
          sectionError.value = "Complete the highlighted fields.";
        }
        profileSaveState.value = "dirty";
        return false;
      }
      if (profileSaveTimer) {
        clearTimeout(profileSaveTimer);
        profileSaveTimer = null;
      }
      if (profileSaveState.value !== "saved") await saveProfile();
      return profileSaveState.value === "saved";
    }
    if (!force && !sectionHasChanges.value) return true;
    if (stageDraft.value && workspace.value) {
      if (!sectionHasChanges.value && (stageDraft.value.schoolId || !activeSection.value?.required))
        return true;
      const body = stageRequest(stageDraft.value, workspace.value.qualificationTypes);
      if (typeof body === "string") {
        sectionError.value = body;
        return false;
      }
      try {
        const saved = await api.request<ApplicantApplicationWorkspace>(
          `/api/admissions/applications/${applicationId.value}/qualification-stage`,
          { method: "PUT", body },
        );
        applyWorkspace(saved);
        prepareInlineEditorForSection(activeSectionCode.value);
        return true;
      } catch (error) {
        sectionError.value = api.errorMessage(error, "The qualification could not be saved.");
        return false;
      }
    }
    if (
      ["kin", "employment", "referee", "qualification", "result"].includes(inlineEditor.value ?? "")
    )
      return await saveInlineRecord();
    if (activeSectionCode.value === "PROGRAMME_CHOICES") return await saveProgrammeChoices();
    if (activeSectionCode.value === "PRIOR_UZ_STUDY") return await savePriorUzDeclaration();
    if (activeSectionCode.value === "PROFESSIONAL_ACHIEVEMENTS")
      return await saveProfessionalAchievements();
    return true;
  } finally {
    savingSection.value = false;
  }
}

const canAddQualification = computed(
  () => isDraft.value && inlineEditor.value === "qualification" && activeSection.value?.repeatable,
);
const optionalQualificationDraft = computed(
  () =>
    canAddQualification.value &&
    !editingId.value &&
    (workspace.value?.qualifications.length ?? 0) >=
      Math.max(1, activeSection.value?.minimumRecords ?? 1),
);

async function saveAndAddQualification() {
  if (!(await saveActiveSectionBeforeLeaving(true))) return;
  if (!inlineEditor.value) openQualification();
  focusInlineEditor(true);
  toast.add({ title: "Qualification saved", color: "success", icon: "i-lucide-check" });
}

async function activateNextSection() {
  const next = nextWorkspaceSection.value;
  if (
    !(await saveActiveSectionBeforeLeaving(
      sectionCanSave.value && !optionalQualificationDraft.value,
    ))
  )
    return;
  if (next) await activateSection(next.code);
}

async function saveProfile() {
  if (!isDraft.value || profileSaveState.value === "saving" || !profileReadyForAutosave.value)
    return;
  profileSaveState.value = "saving";
  const submittedProfile = profileRequestBody();
  try {
    const updated = await api.request<ApplicantApplicationWorkspace>(
      `/api/admissions/applications/${applicationId.value}/profile`,
      {
        method: "PUT",
        body: submittedProfile,
      },
    );
    if (workspaceDisposed) return;
    const changedDuringSave =
      JSON.stringify(profileRequestBody()) !== JSON.stringify(submittedProfile);
    const latestProfile = { ...profileForm };
    applyWorkspace(updated);
    if (changedDuringSave) {
      Object.assign(profileForm, latestProfile, { expectedVersion: updated.profile.version });
      profileSaveState.value = "dirty";
      if (profileReadyForAutosave.value) profileSaveTimer = setTimeout(saveProfile, 900);
    } else {
      profileSaveState.value = "saved";
      rememberSectionDraft();
    }
    lastSavedAt.value = new Date().toLocaleTimeString([], { hour: "2-digit", minute: "2-digit" });
  } catch (error) {
    profileSaveState.value = "error";
    await showError("Profile could not be saved", api.errorMessage(error));
  }
}

async function saveDraft() {
  const saved = await saveActiveSectionBeforeLeaving(true);
  if (saved) toast.add({ title: "Saved", color: "success", icon: "i-lucide-check" });
}

function cancelSectionChanges() {
  if (profileSaveTimer) {
    clearTimeout(profileSaveTimer);
    profileSaveTimer = null;
  }
  if (workspace.value) applyWorkspace(workspace.value);
  profileSaveState.value = "saved";
  prepareInlineEditorForSection(activeSectionCode.value);
}

async function signOut() {
  if (sectionHasChanges.value && !(await saveActiveSectionBeforeLeaving())) {
    const discard = await confirmAction({
      title: "Sign out without saving?",
      text: "Your latest changes could not be saved. You can stay and finish this step.",
      confirmButtonText: "Sign out",
      cancelButtonText: "Stay on this page",
    });
    if (!discard) return;
  }
  await auth.logout();
}

function nullableBody<T extends Record<string, unknown>>(value: T) {
  return Object.fromEntries(
    Object.entries(value).map(([key, fieldValue]) => [key, fieldValue === "" ? null : fieldValue]),
  );
}

function nullableString(value: unknown) {
  if (typeof value === "string") return value === "" ? null : value;
  if (value && typeof value === "object" && "value" in value && typeof value.value === "string") {
    return value.value === "" ? null : value.value;
  }
  return null;
}

function localDate(value: unknown) {
  const text =
    nullableString(value) ??
    (value &&
    typeof value === "object" &&
    "toString" in value &&
    typeof value.toString === "function"
      ? value.toString()
      : null);
  return text && /^\d{4}-\d{2}-\d{2}$/.test(text) ? text : null;
}

function profileRequestBody() {
  return {
    applicantCategoryCode: nullableString(profileForm.applicantCategoryCode),
    titleCode: nullableString(profileForm.titleCode),
    firstName: nullableString(profileForm.firstName),
    lastName: nullableString(profileForm.lastName),
    middleNames: nullableString(profileForm.middleNames),
    dateOfBirth: localDate(profileForm.dateOfBirth),
    genderCode: nullableString(profileForm.genderCode),
    maritalStatusCode: nullableString(profileForm.maritalStatusCode),
    nationalIdNumber: nationalIdRequired.value
      ? nullableString(profileForm.nationalIdNumber)
      : null,
    passportNumber: nationalIdRequired.value ? null : nullableString(profileForm.passportNumber),
    countryId: nullableString(profileForm.countryId),
    nationalityCountryId: nullableString(profileForm.nationalityCountryId),
    placeOfBirth: nullableString(profileForm.placeOfBirth),
    disabilityStatusCode: nullableString(profileForm.disabilityStatusCode),
    specialNeeds: nullableString(profileForm.specialNeeds),
    sponsorTypeCode: nullableString(profileForm.sponsorTypeCode),
    ...(profileForm.staffSponsorship && { staffSponsorship: profileForm.staffSponsorship }),
    primaryEmail: nullableString(profileForm.primaryEmail),
    primaryPhone: phoneNumber(profileForm.primaryPhone)?.number ?? null,
    postalAddress: nullableString(profileForm.postalAddress),
    residentialAddress: nullableString(profileForm.residentialAddress),
    expectedVersion: Number(profileForm.expectedVersion),
  };
}

function openKin(record?: ApplicantNextOfKin) {
  editingId.value = record?.id ?? null;
  Object.assign(
    kinForm,
    record
      ? {
          ...record,
          email: record.email ?? "",
          address: record.address ?? "",
          expectedVersion: record.version,
        }
      : {
          fullName: "",
          relationshipCode: "",
          phoneNumber: "",
          email: "",
          address: "",
          primary: false,
          expectedVersion: 0,
        },
  );
  inlineEditor.value = "kin";
  rememberSectionDraft();
  focusInlineEditor(record != null);
}

function openEmployment(record?: ApplicantEmploymentHistory) {
  editingId.value = record?.id ?? null;
  Object.assign(
    employmentForm,
    record
      ? {
          ...record,
          endedOn: record.endedOn ?? "",
          responsibilities: record.responsibilities ?? "",
          expectedVersion: record.version,
        }
      : {
          employerName: "",
          positionTitle: "",
          startedOn: "",
          endedOn: "",
          current: false,
          responsibilities: "",
          expectedVersion: 0,
        },
  );
  inlineEditor.value = "employment";
  rememberSectionDraft();
  focusInlineEditor(record != null);
}

function openReferee(record?: ApplicantReferee) {
  editingId.value = record?.id ?? null;
  Object.assign(
    refereeForm,
    record
      ? {
          ...record,
          title: record.title ?? "",
          positionTitle: record.positionTitle ?? "",
          phoneNumber: record.phoneNumber ?? "",
          workPhoneNumber: record.workPhoneNumber ?? "",
          postalAddress: record.postalAddress ?? "",
          expectedVersion: record.version,
        }
      : {
          fullName: "",
          title: "",
          organisation: "",
          positionTitle: "",
          expertise: "",
          relationshipToApplicant: "",
          email: "",
          phoneNumber: "",
          workPhoneNumber: "",
          postalAddress: "",
          expectedVersion: 0,
        },
  );
  inlineEditor.value = "referee";
  rememberSectionDraft();
  focusInlineEditor(record != null);
}

const schoolLookupError = ref("");
const qualificationSchools = computed(() => workspace.value?.schoolsAttended ?? []);
const savedSchoolItems = computed(() => [
  ...qualificationSchools.value.map((school) => ({
    label: school.schoolName + " · " + schoolCountryName(school.countryCode, countries.value),
    value: school.id,
  })),
  { label: "Enter another institution", value: "manual" },
]);

const matchingSchoolId = computed(() => {
  const country = countries.value.find((item) => item.id === qualificationForm.countryId);
  return qualificationSchools.value.find(
    (school) =>
      school.schoolName === qualificationForm.institutionName &&
      school.countryCode === country?.iso2Code,
  )?.id;
});

function rememberQualificationCountry(country?: CountryOption) {
  if (country && !countries.value.some((item) => item.id === country.id))
    countries.value.push(country);
}

async function qualificationCountry(key: "iso2Code" | "iso3Code", code: string) {
  const known = countries.value.find((item) => item[key] === code);
  if (known) return known;
  const page = await requestRegisterPage<CountryOption>(
    api,
    "countries",
    { [key]: code, size: 1 },
    true,
  );
  const country = page.items.find((item) => item[key] === code);
  rememberQualificationCountry(country);
  return country;
}

async function useQualificationSchool(id: unknown) {
  schoolLookupError.value = "";
  if (id === "manual") {
    qualificationForm.institutionName = "";
    qualificationForm.countryId = "";
    return;
  }
  const school = qualificationSchools.value.find((item) => item.id === id);
  if (!school) return;
  working.value = true;
  try {
    const country = await qualificationCountry("iso2Code", school.countryCode);
    if (!country) throw new Error("Unknown school country");
    qualificationForm.institutionName = school.schoolName;
    qualificationForm.countryId = country.id;
  } catch {
    schoolLookupError.value =
      "Could not find the school country. Try again or enter the details below.";
  } finally {
    working.value = false;
  }
}

async function editSavedQualification(sitting: ApplicantQualificationSitting) {
  if (
    sectionHasChanges.value &&
    !(await confirmAction({
      title: "Discard unsaved qualification changes?",
      text: "Opening this qualification will replace your current draft.",
      confirmButtonText: "Discard changes",
      destructive: true,
    }))
  )
    return;
  openQualification(sitting);
}

function openQualification(record?: ApplicantQualificationSitting) {
  qualificationEditorVersion.value++;
  schoolLookupError.value = "";
  editingId.value = record?.id ?? null;
  const firstType = workspace.value?.qualificationTypes[0];
  const previousAward = firstType?.awardTypeCode ? props.study?.completed[0] : undefined;
  const kind = record?.awardTypeCode ?? record?.level ?? firstType?.value ?? "";
  Object.assign(
    qualificationForm,
    record
      ? {
          kind,
          level: record.level,
          examBodyId: record.examBody?.id ?? "",
          institutionName: record.institutionName ?? "",
          centreNumber: record.centreNumber ?? "",
          candidateNumber: record.candidateNumber ?? "",
          yearWritten: record.yearWritten ?? null,
          durationMonths: record.durationMonths ?? null,
          countryId: record.countryId ?? "",
          documentId: record.documentId ?? "",
          awardTypeCode: record.awardTypeCode ?? "",
          qualificationName: record.qualificationName ?? "",
          expectedVersion: record.version,
        }
      : {
          kind,
          level: firstType?.level ?? "",
          examBodyId: "",
          institutionName: previousAward ? "University of Zimbabwe" : "",
          centreNumber: "",
          candidateNumber: "",
          yearWritten: previousAward ? Number(previousAward.endedOn.slice(0, 4)) : null,
          durationMonths: null,
          countryId: "",
          documentId: "",
          awardTypeCode: "",
          qualificationName: previousAward?.name ?? "",
          expectedVersion: 0,
        },
  );
  resultForms.value = record?.results.length
    ? record.results.map((result) => createResultDraft(result))
    : Array.from({ length: kind === "A_LEVEL" ? 3 : kind === "O_LEVEL" ? 8 : 0 }, () =>
        createResultDraft(),
      );
  inlineEditor.value = "qualification";
  nextTick(rememberSectionDraft);
  focusInlineEditor(record != null);
}

function openResult(sitting: ApplicantQualificationSitting, record?: ApplicantQualificationResult) {
  selectedSittingId.value = sitting.id;
  editingId.value = record?.id ?? null;
  resultForms.value = [createResultDraft(record)];
  if (
    resultForms.value[0]!.grade &&
    qualificationReferences.value &&
    !gradeItemsForQualificationLevel(sitting.level).includes(resultForms.value[0]!.grade)
  ) {
    resultForms.value[0]!.grade = "";
  }
  inlineEditor.value = "result";
  rememberSectionDraft();
  focusInlineEditor(true);
}

function createResultDraft(record?: ApplicantQualificationResult): QualificationResultDraft {
  return {
    clientId: nextResultDraftId++,
    subjectId: record?.subject?.id ?? "",
    grade: record?.grade ?? "",
    principalSubject: record?.principalSubject ?? false,
    expectedVersion: record?.version ?? 0,
  };
}

function addResultDraft() {
  if (resultForms.value.length >= 20) return;
  resultForms.value.push(createResultDraft());
}

function removeResultDraft(index: number) {
  if (resultForms.value.length === 1) return;
  resultForms.value.splice(index, 1);
}

function otherSubjectIds(index: number) {
  return resultForms.value
    .filter((_, i) => i !== index)
    .map((row) => row.subjectId)
    .filter(Boolean)
    .join(",");
}

function qualificationEvidenceTypeCode() {
  return qualificationForm.kind;
}

function normalizeExtractedPersonalValue(field: string, value: string) {
  const normalized = value.trim();
  if (field === "genderCode") {
    const gender = normalized.toUpperCase();
    if (gender === "M" || gender === "MALE") return "MALE";
    if (gender === "F" || gender === "FEMALE") return "FEMALE";
  }
  if (field === "dateOfBirth") {
    const dateParts = normalized.match(/^(\d{1,2})[\/-](\d{1,2})[\/-](\d{4})$/);
    if (dateParts) {
      return `${dateParts[3]}-${dateParts[2]!.padStart(2, "0")}-${dateParts[1]!.padStart(2, "0")}`;
    }
  }
  if (field === "nationalIdNumber") return formatNationalId(normalized);
  if (field === "passportNumber") {
    return normalized.toUpperCase();
  }
  return normalized;
}

async function applyDocumentPrefill(documentId: string, qualificationLevel?: string) {
  try {
    const query = qualificationLevel
      ? `?qualificationLevel=${encodeURIComponent(qualificationLevel)}`
      : "";
    const prefill = await api.request<ApplicantDocumentPrefill>(
      `/api/admissions/applications/${applicationId.value}/documents/${documentId}/prefill${query}`,
      { cache: "no-store" },
    );
    if (qualificationLevel) {
      const fields = prefill.personalFields;
      const examBodyCode =
        typeof fields.examBodyCode === "string" ? fields.examBodyCode.trim().toUpperCase() : "";
      if (examBodyCode && !qualificationForm.examBodyId) {
        qualificationForm.examBodyId =
          (
            qualificationReferences.value?.examBodies ??
            (
              await requestRegisterPage<{ id: string; code: string }>(
                api,
                "/api/admissions/lookups/examBodies",
                { code: examBodyCode, size: 1 },
              )
            ).items
          ).find((examBody) => examBody.code.toUpperCase() === examBodyCode)?.id ?? "";
      }
      if (typeof fields.schoolOrInstitution === "string" && !qualificationForm.institutionName) {
        qualificationForm.institutionName = fields.schoolOrInstitution.trim();
      }
      const extractedYear = Number(fields.yearWritten);
      if (
        !qualificationForm.yearWritten &&
        Number.isInteger(extractedYear) &&
        extractedYear >= 1900 &&
        extractedYear <= 2100
      ) {
        qualificationForm.yearWritten = extractedYear;
      }
      if (typeof fields.centreNumber === "string" && !qualificationForm.centreNumber) {
        qualificationForm.centreNumber = fields.centreNumber.trim();
      }
      if (typeof fields.candidateNumber === "string" && !qualificationForm.candidateNumber) {
        qualificationForm.candidateNumber = fields.candidateNumber.trim();
      }
      const countryCode =
        typeof fields.countryCode === "string" ? fields.countryCode.trim().toUpperCase() : "";
      if (!qualificationForm.countryId && countryCode) {
        const country = await qualificationCountry("iso3Code", countryCode);
        if (!qualificationForm.countryId && country) qualificationForm.countryId = country.id;
      }
      if (prefill.qualificationResults.length) {
        const proposals = prefill.qualificationResults.slice(0, 20);
        const validGrades = qualificationReferences.value
          ? gradeItemsForQualificationLevel(qualificationLevel)
          : (
              await registerRecordsById<{ id: string }>(
                api,
                "/api/admissions/lookups/grades",
                proposals.map((row) => row.grade),
                true,
                { level: qualificationLevel },
              )
            ).map((row) => row.id);
        resultForms.value = proposals.map((proposal) => ({
          clientId: nextResultDraftId++,
          subjectId: proposal.confirmationRequired ? "" : (proposal.subjectId ?? ""),
          grade: validGrades.includes(proposal.grade) ? proposal.grade : "",
          principalSubject: qualificationLevel === "A_LEVEL",
          expectedVersion: 0,
        }));
      }
    } else {
      identityNameMismatch.value = prefill.identityNameMismatch;
      const fields = prefill.personalFields;
      const assignableFields = [
        "middleNames",
        "dateOfBirth",
        "genderCode",
        "nationalIdNumber",
        "passportNumber",
        "placeOfBirth",
      ] as const;
      for (const field of assignableFields) {
        const proposal = fields[field];
        if (typeof proposal === "string" && proposal && !profileForm[field]) {
          profileForm[field] = normalizeExtractedPersonalValue(field, proposal);
        }
      }
    }
    if (prefill.warnings.length) {
      toast.add({
        title: "Check the extracted details",
        description: prefill.warnings.join(" "),
        color: "warning",
        icon: "i-lucide-triangle-alert",
      });
    }
  } catch (error) {
    toast.add({
      title: "Enter the details manually",
      description: api.errorMessage(
        error,
        "The uploaded file is safe, but no prefill is available.",
      ),
      color: "warning",
      icon: "i-lucide-pencil-line",
    });
  }
}

async function hydrateExistingIdentityNameMismatch(value: ApplicantApplicationWorkspace) {
  if (value.identityNameCorrection) return;
  const identityDocument = value.documents.requirements.find(
    (requirement) =>
      requirement.documentId &&
      (requirement.captureSectionCode === "PERSONAL_DETAILS" ||
        ["NATIONAL_ID", "BIRTH_CERTIFICATE", "PASSPORT", "IDENTITY_DOCUMENT"].includes(
          requirement.requirementCode,
        )),
  );
  if (!identityDocument?.documentId || hydratedIdentityDocumentIds.has(identityDocument.documentId))
    return;
  hydratedIdentityDocumentIds.add(identityDocument.documentId);
  await applyDocumentPrefill(identityDocument.documentId);
}

function handlePersonalEvidenceUploaded(
  requirement: ApplicationDocumentRequirementState,
  document: UploadedDocumentSummary,
) {
  if (identityNameMismatch.value?.documentId !== document.id) {
    identityNameMismatch.value = null;
  }
  requirement.state = "PENDING";
  requirement.rejectionReason = null;
  requirement.documentId = document.id;
  requirement.fileName = document.originalFileName;
  requirement.mimeType = document.mimeType;
  requirement.checksumSha256 = document.checksumSha256;
  requirement.documentVersion = document.version;
}

function replaceIdentityDocument() {
  const correction = identityNameMismatch.value;
  if (!correction) return;
  const evidenceRegion = document.querySelector<HTMLElement>(
    `[data-evidence-document-id="${correction.documentId}"]`,
  );
  evidenceRegion?.scrollIntoView({ behavior: "smooth", block: "center" });
  evidenceRegion?.querySelector<HTMLInputElement>('input[type="file"]')?.click();
}

async function correctIdentityOcrReading(name: IdentityName) {
  const correction = identityNameMismatch.value;
  if (!correction) return;
  identityNameCorrectionWorking.value = true;
  try {
    const savedCorrection = await api.request<IdentityNameCorrectionSummary>(
      `/api/admissions/applications/${applicationId.value}/identity-name-correction/ocr-reading`,
      {
        method: "PUT",
        body: {
          documentId: correction.documentId,
          firstName: name.firstName,
          middleNames: name.middleNames,
          lastName: name.lastName,
        },
      },
    );
    const registered = savedCorrection.registeredName;
    const documentReading = savedCorrection.documentName;
    const namesMatch =
      registered.firstName.trim().toLocaleUpperCase() ===
        documentReading.firstName.trim().toLocaleUpperCase() &&
      registered.lastName.trim().toLocaleUpperCase() ===
        documentReading.lastName.trim().toLocaleUpperCase();
    identityNameMismatch.value = namesMatch ? null : savedCorrection;
    await showSuccess(
      "OCR reading corrected",
      "The document reading was saved without changing your registered account name.",
    );
  } catch (error) {
    await showError("OCR reading could not be saved", api.errorMessage(error));
  } finally {
    identityNameCorrectionWorking.value = false;
  }
}

async function handlePersonalExtractionReady(extraction: { documentId: string }) {
  await applyDocumentPrefill(extraction.documentId);
}

function handleQualificationEvidenceUploaded(document: UploadedDocumentSummary) {
  qualificationForm.documentId = document.id;
}

async function handleQualificationExtractionReady(extraction: { documentId: string }) {
  await applyDocumentPrefill(extraction.documentId, qualificationForm.level);
}

function focusInlineEditor(shouldFocus: boolean) {
  if (!shouldFocus) return;
  nextTick(() =>
    document
      .getElementById("inline-record-editor")
      ?.scrollIntoView({ behavior: "smooth", block: "start" }),
  );
}

function gradeItemsForQualificationLevel(level: string | null | undefined): string[] {
  const catalogue = qualificationReferences.value;
  const values = level === "O_LEVEL" ? catalogue?.oLevelGrades : catalogue?.aLevelGrades;
  return values?.map((value) => value.grade) ?? [];
}

async function saveInlineRecord(): Promise<boolean> {
  const required =
    inlineEditor.value === "kin"
      ? {
          "Full name": kinForm.fullName,
          Relationship: kinForm.relationshipCode,
          "Phone number": kinForm.phoneNumber,
        }
      : inlineEditor.value === "employment"
        ? {
            Employer: employmentForm.employerName,
            Position: employmentForm.positionTitle,
            "Started on": localDate(employmentForm.startedOn),
          }
        : inlineEditor.value === "referee"
          ? {
              "Full name": refereeForm.fullName,
              Organisation: refereeForm.organisation,
              Email: refereeForm.email,
              Position: refereeForm.positionTitle,
              "Relationship to applicant": refereeForm.relationshipToApplicant,
              "Area of expertise": refereeForm.expertise,
            }
          : {};
  if (!validateRequiredFields(required)) return false;
  if (inlineEditor.value === "kin" && !phoneNumber(kinForm.phoneNumber)) return false;
  if (
    inlineEditor.value === "referee" &&
    ![refereeForm.phoneNumber, refereeForm.workPhoneNumber].every(validOptionalPhone)
  )
    return false;
  if (inlineEditor.value === "qualification" && !qualificationAggregateReady.value) {
    sectionError.value = "Upload the qualification document and complete its details and subjects.";
    return false;
  }
  if (inlineEditor.value === "result" && !resultBatchReady.value) {
    sectionError.value = "Choose a subject and grade for every row.";
    return false;
  }
  working.value = true;
  try {
    let path = "";
    let body: Record<string, unknown> = {};
    const savedEditor = inlineEditor.value;
    const savedSittingId = selectedSittingId.value;
    if (inlineEditor.value === "kin") {
      path = `/api/admissions/applications/${applicationId.value}/next-of-kin${editingId.value ? `/${editingId.value}` : ""}`;
      body = nullableBody(kinForm);
    } else if (inlineEditor.value === "employment") {
      path = `/api/admissions/applications/${applicationId.value}/employment-history${editingId.value ? `/${editingId.value}` : ""}`;
      body = nullableBody(employmentForm);
    } else if (inlineEditor.value === "referee") {
      path = `/api/admissions/applications/${applicationId.value}/referees${editingId.value ? `/${editingId.value}` : ""}`;
      body = nullableBody(refereeForm);
    } else if (inlineEditor.value === "qualification") {
      path = `/api/admissions/applications/${applicationId.value}/qualification-aggregates${editingId.value ? `/${editingId.value}` : ""}`;
      body = {
        level: qualificationForm.level,
        examBodyId: nullableString(qualificationForm.examBodyId),
        institutionName: nullableString(qualificationForm.institutionName),
        centreNumber: nullableString(qualificationForm.centreNumber),
        candidateNumber: nullableString(qualificationForm.candidateNumber),
        yearWritten: qualificationForm.yearWritten ? Number(qualificationForm.yearWritten) : null,
        durationMonths: qualificationForm.durationMonths,
        countryId: nullableString(qualificationForm.countryId),
        documentId: qualificationForm.documentId,
        awardTypeCode: nullableString(qualificationForm.awardTypeCode),
        qualificationName: nullableString(qualificationForm.qualificationName),
        expectedVersion: Number(qualificationForm.expectedVersion),
        results: resultForms.value.map((result) => ({
          subjectId: result.subjectId,
          grade: result.grade,
          principalSubject: result.principalSubject,
        })),
      };
    } else if (inlineEditor.value === "result" && selectedSittingId.value) {
      if (editingId.value) {
        path = `/api/admissions/applications/${applicationId.value}/qualifications/${selectedSittingId.value}/results/${editingId.value}`;
        const result = resultForms.value[0]!;
        body = {
          subjectId: result.subjectId,
          grade: result.grade,
          principalSubject: result.principalSubject,
          expectedVersion: result.expectedVersion,
        };
      } else {
        path = `/api/admissions/applications/${applicationId.value}/qualifications/${selectedSittingId.value}/results/batch`;
        body = {
          results: resultForms.value.map((result) => ({
            subjectId: result.subjectId,
            grade: result.grade,
            principalSubject: result.principalSubject,
          })),
        };
      }
    } else return false;
    const updated = await api.request<ApplicantApplicationWorkspace>(path, {
      method: editingId.value ? "PUT" : "POST",
      body,
    });
    applyWorkspace(updated);
    if (savedEditor === "result" && savedSittingId) {
      const updatedSitting = updated.qualifications.find(
        (sitting) => sitting.id === savedSittingId,
      );
      if (updatedSitting) openResult(updatedSitting);
      else openQualification();
    } else {
      prepareInlineEditorForSection(activeSectionCode.value);
    }
    rememberSectionDraft();
    return true;
  } catch (error) {
    await showError("Record could not be saved", api.errorMessage(error));
    return false;
  } finally {
    working.value = false;
  }
}

async function resendRefereeInvitation(record: ApplicantReferee) {
  working.value = true;
  try {
    const updated = await api.request<ApplicantApplicationWorkspace>(
      `/api/admissions/applications/${applicationId.value}/referees/${record.id}/invitation?expectedVersion=${record.version}`,
      { method: "POST" },
    );
    applyWorkspace(updated);
    toast.add({
      title: "Reference invitation sent",
      description: `A new secure reference request was sent to ${record.email}.`,
      color: "success",
      icon: "i-lucide-mail-check",
    });
  } catch (error) {
    await showError("Reference invitation could not be sent", api.errorMessage(error));
  } finally {
    working.value = false;
  }
}

async function removeRecord(
  kind: "next-of-kin" | "employment-history" | "referees" | "qualifications",
  id: string,
  version: number,
) {
  const confirmed = await confirmAction({
    title: "Remove this draft record?",
    text: "This entry will be removed from your application.",
    confirmButtonText: "Remove",
    destructive: true,
  });
  if (!confirmed) return;
  try {
    const updated = await api.request<ApplicantApplicationWorkspace>(
      `/api/admissions/applications/${applicationId.value}/${kind}/${id}?expectedVersion=${version}`,
      { method: "DELETE" },
    );
    applyWorkspace(updated);
    prepareInlineEditorForSection(activeSectionCode.value);
  } catch (error) {
    await showError("Record could not be removed", api.errorMessage(error));
  }
}

async function saveProgrammeChoices(): Promise<boolean> {
  const minimumProgrammeChoices = Math.max(1, activeSection.value?.minimumRecords ?? 1);
  if (programmeIds.value.length < minimumProgrammeChoices) {
    sectionError.value =
      minimumProgrammeChoices === 1
        ? "Choose at least one programme."
        : `Choose at least ${minimumProgrammeChoices} distinct Programmes.`;
    return false;
  }
  working.value = true;
  try {
    applyWorkspace(
      await api.request<ApplicantApplicationWorkspace>(
        `/api/admissions/applications/${applicationId.value}/programme-choices`,
        {
          method: "PUT",
          body: {
            choices: programmeIds.value.map((programmeId) => ({
              programmeId,
              entryOptionIds: entryOptionIdsByProgramme[programmeId] ?? [],
            })),
          },
        },
      ),
    );
    rememberSectionDraft();
    return true;
  } catch (error) {
    await showError("Programme choices could not be saved", api.errorMessage(error));
    return false;
  } finally {
    working.value = false;
  }
}

async function savePriorUzDeclaration(): Promise<boolean> {
  if (
    priorUzForm.previouslyStudiedAtUz &&
    !validateRequiredFields({
      "Previous registration number": priorUzForm.registrationNumber,
      "Enrolment started": localDate(priorUzForm.enrolmentStartedOn),
    })
  )
    return false;
  working.value = true;
  try {
    applyWorkspace(
      await api.request<ApplicantApplicationWorkspace>(
        `/api/admissions/applications/${applicationId.value}/prior-uz-declaration`,
        {
          method: "PUT",
          body: priorUzForm.previouslyStudiedAtUz
            ? nullableBody(priorUzForm)
            : { previouslyStudiedAtUz: false },
        },
      ),
    );
    rememberSectionDraft();
    return true;
  } catch (error) {
    await showError("Prior UZ declaration could not be saved", api.errorMessage(error));
    return false;
  } finally {
    working.value = false;
  }
}

function addAchievement() {
  achievementsDeclaredNone.value = false;
  achievementForms.value.push({
    type: workspace.value?.achievementTypes[0]?.value ?? "",
    title: "",
    organisation: "",
    achievedOn: "",
    description: "",
  });
}

async function saveProfessionalAchievements(): Promise<boolean> {
  if (
    !achievementsDeclaredNone.value &&
    (!achievementForms.value.length ||
      achievementForms.value.some((achievement) => !achievement.title.trim()))
  ) {
    sectionError.value = "Enter an achievement title, or select that you have none to declare.";
    return false;
  }
  working.value = true;
  try {
    applyWorkspace(
      await api.request<ApplicantApplicationWorkspace>(
        `/api/admissions/applications/${applicationId.value}/professional-achievements`,
        {
          method: "PUT",
          body: {
            declaredNone: achievementsDeclaredNone.value,
            achievements: achievementsDeclaredNone.value
              ? []
              : achievementForms.value.map((achievement) => nullableBody(achievement)),
          },
        },
      ),
    );
    rememberSectionDraft();
    return true;
  } catch (error) {
    await showError("Professional achievements could not be saved", api.errorMessage(error));
    return false;
  } finally {
    working.value = false;
  }
}

function openDocumentUpload(requirement?: ApplicationDocumentRequirementState) {
  documentForm.requirementCode =
    requirement?.requirementCode ?? uploadableRequirements.value[0]?.value ?? "";
  documentForm.file = null;
  inlineEditor.value = "document";
  focusInlineEditor(requirement != null);
}

async function uploadDocument() {
  const file = Array.isArray(documentForm.file) ? documentForm.file[0] : documentForm.file;
  const requirement = workspace.value?.documents.requirements.find(
    (item) => item.requirementCode === documentForm.requirementCode,
  );
  if (!file || !requirement) return;
  working.value = true;
  try {
    const formData = new FormData();
    formData.append("ownerType", "APPLICATION");
    formData.append("ownerId", applicationId.value);
    formData.append("documentTypeCode", requirement.requirementCode);
    if (requirement.state === "REJECTED" && requirement.documentId)
      formData.append("replacesDocumentId", requirement.documentId);
    formData.append("file", file);
    const uploaded = await api.request<UploadedDocumentSummary>("/api/documents/uploads", {
      method: "POST",
      body: formData,
    });
    await api.request(`/api/admissions/applications/${applicationId.value}/documents`, {
      method: "POST",
      body: { documentId: uploaded.id, requirementCode: requirement.requirementCode },
    });
    await loadWorkspace();
    await showSuccess(
      "Document uploaded",
      "The evidence is pending independent staff verification.",
    );
  } catch (error) {
    await showError("Document could not be uploaded", api.errorMessage(error));
  } finally {
    working.value = false;
  }
}

async function acceptDeclaration() {
  const confirmed = await confirmAction({
    title: "Accept the declaration?",
    text: "You confirm that the application is complete and the information supplied is accurate.",
    confirmButtonText: "Accept declaration",
  });
  if (!confirmed) return;
  try {
    applyWorkspace(
      await api.request<ApplicantApplicationWorkspace>(
        `/api/admissions/applications/${applicationId.value}/declaration`,
        {
          method: "PUT",
          body: { accepted: true, declarationVersion: "2026.1" },
        },
      ),
    );
  } catch (error) {
    await showError("Declaration could not be recorded", api.errorMessage(error));
  }
}

async function submitApplication() {
  if (!workspace.value) return;
  const needsDeclaration =
    !workspace.value.declarationAcceptedAt && !workspace.value.readyForSubmission;
  if (needsDeclaration && !declarationChecked.value) {
    declarationAttempted.value = true;
    return;
  }
  if (reviewWarnings.value.length) return;
  const confirmed = await confirmAction({
    title: "Submit this application?",
    text: "You cannot edit your application after submission. Check that your details and documents are correct.",
    confirmButtonText: "Submit application",
  });
  if (!confirmed) return;
  working.value = true;
  try {
    if (needsDeclaration) {
      applyWorkspace(
        await api.request<ApplicantApplicationWorkspace>(
          `/api/admissions/applications/${applicationId.value}/declaration`,
          { method: "PUT", body: { accepted: true, declarationVersion: "2026.1" } },
        ),
      );
    }
    if (!workspace.value.readyForSubmission) return;
    const submitted = await api.request<AdmissionsApplicationSummary>(
      `/api/admissions/applications/${applicationId.value}/submission`,
      { method: "POST" },
    );
    await showSuccess(
      "Application submitted",
      submitted.canEnterReview
        ? "Admissions can now review your application."
        : "You can track your application from the dashboard.",
    );
    await router.push(paths.home);
  } catch (error) {
    await showError("Application could not be submitted", api.errorMessage(error));
  } finally {
    working.value = false;
  }
}

async function previewApplicationDocument(requirement: ApplicationDocumentRequirementState) {
  if (!requirement.documentId) return;
  selectedReviewDocument.value = requirement;
  reviewDocumentDownload.value = null;
  reviewDocumentError.value = "";
  loadingReviewDocumentId.value = requirement.documentId;
  try {
    reviewDocumentDownload.value = await api.request<UploadedDocumentDownload>(
      `/api/documents/uploads/${requirement.documentId}/download?disposition=inline`,
    );
    nextTick(() =>
      document
        .getElementById("application-document-preview")
        ?.scrollIntoView({ behavior: "smooth", block: "center" }),
    );
  } catch (error) {
    reviewDocumentError.value = api.errorMessage(
      error,
      "The document preview could not be loaded.",
    );
  } finally {
    loadingReviewDocumentId.value = null;
  }
}

function closeApplicationDocumentPreview() {
  selectedReviewDocument.value = null;
  reviewDocumentDownload.value = null;
  reviewDocumentError.value = "";
}

function downloadReviewDocument() {
  if (!reviewDocumentDownload.value) return;
  const link = window.document.createElement("a");
  link.href = reviewDocumentDownload.value.downloadUrl;
  link.target = "_blank";
  link.rel = "noopener noreferrer";
  link.download = reviewDocumentDownload.value.originalFileName;
  link.click();
}

const profileLabels = ref(new Map<string, string>());
const labelLoadFailed = ref(false);
const labelRetry = ref(0);

watch([activeSectionCode, workspace, labelRetry], async ([section, current], _, onCleanup) => {
  labelLoadFailed.value = false;
  if (!current || !["NEXT_OF_KIN", "REVIEW_DECLARATION"].includes(section)) return;
  const { profile, nextOfKin } = current;
  const selected: Record<string, (string | null | undefined)[]> = {
    NEXT_OF_KIN_RELATIONSHIPS: nextOfKin.map((contact) => contact.relationshipCode),
  };
  if (section === "REVIEW_DECLARATION") {
    selected.APPLICANT_CATEGORIES = [profile.applicantCategoryCode];
    selected.TITLES = [profile.titleCode];
    selected.GENDERS = [profile.genderCode];
    selected.MARITAL_STATUSES = [profile.maritalStatusCode];
    selected.DISABILITY_STATUSES = [profile.disabilityStatusCode];
  }
  let stale = false;
  onCleanup(() => {
    stale = true;
  });
  const labels = new Map<string, string>();
  let failed = false;
  await Promise.all(
    Object.entries(selected).map(async ([dataset, codes]) => {
      try {
        const options = await registerRecordsById<{ id: string; name: string }>(
          api,
          `/api/core/lookups/applicantProfile/${dataset}`,
          codes,
        );
        for (const option of options) labels.set(`${dataset}:${option.id}`, option.name);
      } catch {
        failed = true;
      }
    }),
  );
  if (stale) return;
  profileLabels.value = labels;
  labelLoadFailed.value = failed;
});

function profileLabel(dataset: string, code?: string | null) {
  return profileLabels.value.get(`${dataset}:${code}`) ?? code;
}

function countryName(countryId: string | null | undefined) {
  if (!countryId) return null;
  const country = countries.value.find((item) => item.id === countryId);
  return country ? `${country.iso2Code} · ${country.name}` : countryId;
}

function formatReviewDate(value: string | null | undefined) {
  if (!value) return null;
  const date = /^\d{4}-\d{2}-\d{2}$/.test(value) ? new Date(`${value}T00:00:00`) : new Date(value);
  return Number.isNaN(date.getTime())
    ? value
    : new Intl.DateTimeFormat("en-ZW", { dateStyle: "medium" }).format(date);
}

function yesOrNo(value: boolean | null | undefined) {
  return value ? "Yes" : "No";
}

function sectionTone(status: string) {
  if (["COMPLETE", "VERIFIED"].includes(status)) return "success" as const;
  if (["REJECTED", "CORRECTION_REQUIRED"].includes(status)) return "error" as const;
  if (status === "IN_PROGRESS") return "warning" as const;
  return "neutral" as const;
}

function attendancePeriod(sitting: ApplicantQualificationSitting) {
  const school = qualificationSchools.value.find(
    (record) => record.id === sitting.schoolAttendanceId,
  );
  if (!school) return null;
  return school.startedOn.slice(0, 4) + " – " + (school.endedOn?.slice(0, 4) ?? "Present");
}
function formatStatus(value: string) {
  return value
    .toLowerCase()
    .replaceAll("_", " ")
    .replace(/(^|\s)\S/g, (character) => character.toUpperCase());
}
</script>

<template>
  <div data-emhare-workspace class="applicant-workspace min-h-screen bg-emhare-canvas">
    <EmhareTopNav
      :home-to="paths.home"
      :breadcrumbs="[
        { label: 'Applications', to: paths.home },
        { label: workspace ? applicantDisplayNumber(workspace.application) : 'Application' },
      ]"
    >
      <template #meta>
        <EmhareDraftSaveIndicator
          v-if="isDraft && activeSectionCode === 'PERSONAL_DETAILS'"
          :state="profileSaveState"
          :saved-at="lastSavedAt"
        />
        <EmhareStatusPill
          v-if="workspace && !isDraft"
          :label="formatStatus(workspace.application.status)"
          tone="info"
        />
      </template>
      <template #actions>
        <span
          class="min-w-0 max-w-52 flex-1 truncate text-sm font-medium text-emhare-ink sm:flex-auto"
          >{{ auth.displayName.value }}</span
        >
        <UButton
          label="Sign out"
          icon="i-lucide-log-out"
          color="primary"
          variant="outline"
          :disabled="sectionBusy"
          @click="signOut"
        />
      </template>
    </EmhareTopNav>

    <main class="mx-auto max-w-[80rem] px-4 py-8 sm:px-6 sm:py-10">
      <EmhareFeedbackState v-if="loading" state="loading" title="Loading application" />
      <EmhareFeedbackState
        v-else-if="loadError"
        state="error"
        title="Application unavailable"
        :description="loadError"
        action-label="Retry"
        @action="loadWorkspace(true)"
      />

      <div
        v-else-if="workspace"
        class="grid min-w-0 grid-cols-[minmax(0,1fr)] gap-6 lg:grid-cols-[16rem_minmax(0,1fr)] lg:items-start lg:gap-8"
      >
        <aside class="min-w-0 lg:sticky lg:top-20 lg:self-start">
          <div class="mb-4 rounded-xl border border-slate-200 bg-white p-4">
            <div class="flex items-center justify-between text-sm">
              <span class="font-semibold text-slate-700">Progress</span>
              <span class="font-semibold text-uzazure-700">{{ progressPercentage }}%</span>
            </div>
            <UProgress class="mt-2" :model-value="progressPercentage" color="primary" size="sm" />
            <p class="mt-2 text-xs text-slate-500">
              {{ completedJourneyStepCount }} of {{ applicationJourneySections.length }} steps
              complete
            </p>
          </div>
          <EmhareVerticalStepper
            :steps="applicationJourneySections"
            :current-step="activeSectionCode"
            label="Application process"
            @update:current-step="activateSection"
          />
          <div class="mt-5">
            <EmhareChoiceChangeRequest
              v-if="
                [
                  'UNDER_REVIEW',
                  'ELIGIBLE',
                  'NOT_ELIGIBLE',
                  'UNDER_ACADEMIC_REVIEW',
                  'ADMITTED',
                  'REJECTED',
                  'OFFERED',
                  'ACCEPTED',
                  'CONVERTED',
                ].includes(workspace.application.status)
              "
              :key="workspace.application.id"
              :application-id="workspace.application.id"
              @saved="loadWorkspace()"
            />
          </div>
        </aside>

        <section
          id="application-section-editor"
          class="emhare-panel min-w-0"
          :class="activeSectionCode === 'QUALIFICATIONS' ? 'overflow-clip' : 'overflow-hidden'"
        >
          <div
            class="flex flex-wrap items-start justify-between gap-3 border-b border-slate-100 px-6 py-5 sm:px-8"
          >
            <div>
              <p
                data-testid="application-context"
                class="mb-1 text-xs font-bold tracking-[0.14em] text-uzazure-700 uppercase"
              >
                {{ workspace.application.applicationTypeName }}
                <span class="mx-1 text-uzorange-600" aria-hidden="true">·</span>
                {{ workspace.application.intakeCode }}
                <template v-if="entryLabel"
                  ><span class="mx-1 text-uzorange-600" aria-hidden="true">·</span
                  >{{ entryLabel }} entry</template
                >
              </p>
              <div class="flex items-center gap-2">
                <h1 tabindex="-1" class="text-xl font-semibold text-highlighted outline-none">
                  {{ displaySectionName(activeSection) }}
                </h1>
                <EmhareStatusPill
                  v-if="activeSection"
                  :label="formatStatus(activeSection.status)"
                  :tone="sectionTone(activeSection.status)"
                />
              </div>
            </div>
          </div>

          <div class="p-6 sm:p-8">
            <UAlert
              v-if="sectionError"
              class="mb-5"
              color="error"
              variant="soft"
              :title="sectionError"
              role="alert"
            />
            <div v-if="labelLoadFailed" class="mb-4 text-sm text-amber-800" role="alert">
              Some lookup labels could not be loaded. Saved codes are shown instead.
              <UButton label="Retry" variant="link" size="sm" @click="labelRetry++" />
            </div>
            <div v-if="activeSectionCode === 'PERSONAL_DETAILS'" class="space-y-8">
              <section v-if="personalEvidenceRequirements.length" class="space-y-4">
                <div>
                  <h2 class="text-base font-semibold text-highlighted">Identity documents</h2>
                  <p class="mt-1 text-sm text-slate-500">
                    Upload your documents, then check your details.
                  </p>
                </div>
                <div class="grid gap-4">
                  <div
                    v-for="requirement in personalEvidenceRequirements"
                    class="min-w-0"
                    :key="requirement.requirementCode"
                    :data-evidence-document-id="requirement.documentId"
                  >
                    <EmhareEvidenceUploader
                      :application-id="applicationId"
                      :document-type-code="requirement.requirementCode"
                      :label="requirement.requirementName"
                      :required="requirement.required"
                      :description="requirement.rejectionReason ?? undefined"
                      :existing-document-id="requirement.documentId"
                      :existing-state="requirement.state"
                      link-to-requirement
                      :disabled="!canUploadEvidence(requirement)"
                      @uploaded="
                        (document) => handlePersonalEvidenceUploaded(requirement, document)
                      "
                      @extraction-ready="handlePersonalExtractionReady"
                    />
                  </div>
                </div>
              </section>

              <EmhareIdentityNameMismatchPanel
                v-if="identityNameMismatch"
                :correction="identityNameMismatch"
                :loading="identityNameCorrectionWorking"
                :editable="isDraft"
                @replace="replaceIdentityDocument"
                @corrected="correctIdentityOcrReading"
              />

              <UAlert
                v-if="!personalEvidenceReady"
                color="primary"
                variant="soft"
                icon="i-lucide-lock-keyhole"
                title="Upload the required identity evidence to continue"
              />

              <div
                v-show="personalEvidenceReady || !isDraft"
                :inert="personalFieldsDisabled"
                :aria-disabled="personalFieldsDisabled"
                :class="personalFieldsDisabled ? 'pointer-events-none opacity-60' : ''"
                class="space-y-8"
              >
                <EmhareFormSection title="Identity">
                  <EmhareFormField
                    v-model="profileForm.titleCode"
                    type="select"
                    label="Title"
                    resource="/api/core/lookups/applicantProfile/TITLES"
                    required
                    :disabled="!isDraft"
                    :error="fieldErrors['Title']"
                  />
                  <EmhareFormField
                    :model-value="profileForm.firstName"
                    :readonly="true"
                    label="First name"
                    required
                    :disabled="!isDraft"
                    :error="fieldErrors['First name']"
                  />
                  <EmhareFormField
                    :model-value="profileForm.lastName"
                    :readonly="true"
                    label="Last name"
                    required
                    :disabled="!isDraft"
                    :error="fieldErrors['Last name']"
                  />
                  <EmhareFormField
                    v-model="profileForm.middleNames"
                    label="Middle names"
                    :disabled="!isDraft"
                    :error="fieldErrors['Middle names']"
                  />
                  <EmhareFormField
                    v-model="profileForm.dateOfBirth"
                    type="date"
                    label="Date of birth"
                    required
                    :disabled="!isDraft"
                    :error="fieldErrors['Date of birth']"
                  />
                  <EmhareFormField
                    v-model="profileForm.genderCode"
                    type="select"
                    label="Gender"
                    resource="/api/core/lookups/applicantProfile/GENDERS"
                    required
                    :disabled="!isDraft"
                    :error="fieldErrors['Gender']"
                  />
                  <EmhareFormField
                    v-model="profileForm.maritalStatusCode"
                    type="select"
                    label="Marital status"
                    resource="/api/core/lookups/applicantProfile/MARITAL_STATUSES"
                    :disabled="!isDraft"
                    :error="fieldErrors['Marital status']"
                  />
                  <EmhareFormField
                    v-if="nationalIdRequired"
                    :model-value="profileForm.nationalIdNumber"
                    @update:model-value="updateNationalId"
                    placeholder="63-123456-A-01"
                    label="National ID number"
                    required
                    :disabled="!isDraft"
                    :error="fieldErrors['National ID number']"
                  />
                  <EmhareFormField
                    v-else
                    v-model="profileForm.passportNumber"
                    label="Passport number"
                    required
                    :disabled="!isDraft"
                    :error="fieldErrors['Passport number']"
                  />
                </EmhareFormSection>

                <EmhareFormSection title="Residency and contact">
                  <EmhareFormField
                    v-model="profileForm.countryId"
                    type="searchable-select"
                    label="Country of residence"
                    resource="countries"
                    required
                    :disabled="!isDraft"
                    :error="fieldErrors['Country of residence']"
                  />
                  <EmhareFormField
                    v-model="profileForm.nationalityCountryId"
                    type="searchable-select"
                    label="Nationality"
                    resource="countries"
                    required
                    :disabled="!isDraft"
                    :error="fieldErrors['Nationality']"
                  />
                  <EmhareFormField
                    v-model="profileForm.primaryEmail"
                    type="email"
                    label="Email"
                    required
                    :disabled="!isDraft"
                    :error="fieldErrors['Email']"
                  />
                  <EmhareFormField
                    v-model="profileForm.primaryPhone"
                    type="phone"
                    label="Phone number"
                    required
                    :disabled="!isDraft"
                    :error="fieldErrors['Phone number']"
                  />
                  <EmhareFormField
                    v-model="profileForm.residentialAddress"
                    class="md:col-span-2"
                    type="textarea"
                    label="Residential address"
                    required
                    :disabled="!isDraft"
                    :error="fieldErrors['Residential address']"
                  />
                  <EmhareFormField
                    v-model="profileForm.postalAddress"
                    class="md:col-span-2"
                    type="textarea"
                    label="Postal address"
                    :disabled="!isDraft"
                    :error="fieldErrors['Postal address']"
                  />
                </EmhareFormSection>

                <EmhareFormSection title="Additional information">
                  <EmhareStaffSponsorshipFields
                    v-model="profileForm.staffSponsorship"
                    :errors="fieldErrors"
                    :disabled="!isDraft"
                  />
                  <EmhareFormField
                    :model-value="profileForm.disabilityStatusCode"
                    @update:model-value="updateDisabilityStatus"
                    type="select"
                    label="Disability status"
                    resource="/api/core/lookups/applicantProfile/DISABILITY_STATUSES"
                    :disabled="!isDraft"
                    :error="fieldErrors['Disability status']"
                  />
                  <EmhareFormField
                    v-if="otherDisability"
                    v-model="profileForm.specialNeeds"
                    class="md:col-span-2"
                    type="textarea"
                    label="Specify other disability"
                    required
                    :disabled="!isDraft"
                    :error="fieldErrors['Specify other disability']"
                  />
                </EmhareFormSection>
              </div>
            </div>

            <div v-else-if="activeSectionCode === 'NEXT_OF_KIN'" class="space-y-4">
              <UButton
                v-if="isDraft && !inlineEditor && activeSection?.repeatable"
                label="Add another contact"
                icon="i-lucide-plus"
                color="neutral"
                variant="outline"
                class="min-h-11"
                @click="openKin()"
              />
              <EmhareInlineRecordForm
                embedded
                v-if="isDraft && inlineEditor === 'kin'"
                :title="editingId ? 'Edit next of kin' : 'Next of kin details'"
                :show-cancel="Boolean(editingId)"
                :busy="working"
                @cancel="openKin()"
                @submit="saveInlineRecord"
              >
                <div class="grid gap-4 md:grid-cols-2">
                  <EmhareFormField
                    v-model="kinForm.fullName"
                    class="md:col-span-2"
                    label="Full name"
                    required
                    :error="fieldErrors['Full name']"
                  />
                  <EmhareFormField
                    v-model="kinForm.relationshipCode"
                    type="select"
                    label="Relationship"
                    resource="/api/core/lookups/applicantProfile/NEXT_OF_KIN_RELATIONSHIPS"
                    required
                    :error="fieldErrors['Relationship']"
                  />
                  <EmhareFormField
                    v-model="kinForm.phoneNumber"
                    type="phone"
                    label="Phone number"
                    required
                    :error="fieldErrors['Phone number']"
                  />
                  <EmhareFormField
                    v-model="kinForm.email"
                    type="email"
                    label="Email"
                    :error="fieldErrors['Email']"
                  />
                  <EmhareFormField
                    v-model="kinForm.address"
                    class="md:col-span-2"
                    type="textarea"
                    label="Address"
                    :error="fieldErrors['Address']"
                  />
                </div>
              </EmhareInlineRecordForm>
              <h2
                v-if="workspace.nextOfKin.length && (!isDraft || activeSection?.repeatable)"
                class="pt-2 text-base font-semibold text-highlighted"
              >
                Saved next of kin
              </h2>
              <EmharePaginatedCollection
                v-if="workspace.nextOfKin.length && (!isDraft || activeSection?.repeatable)"
                :items="workspace.nextOfKin"
                :show-pagination="workspace.nextOfKin.length > 5"
                :initial-page-size="5"
                v-slot="{ items }"
              >
                <div class="space-y-3">
                  <div
                    v-for="record in items"
                    :key="record.id"
                    class="flex flex-wrap items-center justify-between gap-3 rounded-lg border border-muted p-4"
                  >
                    <div>
                      <p class="font-medium">
                        {{ record.fullName }}
                        <UBadge
                          v-if="record.primary"
                          label="Primary"
                          color="primary"
                          variant="soft"
                        />
                      </p>
                      <p class="text-sm text-muted">
                        {{ profileLabel("NEXT_OF_KIN_RELATIONSHIPS", record.relationshipCode) }} ·
                        {{ displayPhone(record.phoneNumber) }}
                      </p>
                    </div>
                    <div v-if="isDraft" class="flex gap-2">
                      <UButton
                        icon="i-lucide-pencil"
                        label="Edit"
                        color="neutral"
                        variant="ghost"
                        @click="openKin(record)"
                      /><UButton
                        icon="i-lucide-trash-2"
                        label="Remove"
                        color="error"
                        variant="ghost"
                        @click="removeRecord('next-of-kin', record.id, record.version)"
                      />
                    </div>
                  </div>
                </div>
              </EmharePaginatedCollection>
            </div>

            <div v-else-if="activeSectionCode === 'EMPLOYMENT_HISTORY'" class="space-y-4">
              <UButton
                v-if="isDraft && !inlineEditor && activeSection?.repeatable"
                label="Add another employment"
                icon="i-lucide-plus"
                color="neutral"
                variant="outline"
                class="min-h-11"
                @click="openEmployment()"
              />
              <EmhareInlineRecordForm
                embedded
                v-if="isDraft && inlineEditor === 'employment'"
                :title="editingId ? 'Edit employment' : 'Employment details'"
                :show-cancel="Boolean(editingId)"
                :busy="working"
                @cancel="openEmployment()"
                @submit="saveInlineRecord"
              >
                <div class="grid gap-4 md:grid-cols-2">
                  <EmhareFormField
                    v-model="employmentForm.employerName"
                    label="Employer"
                    required
                    :error="fieldErrors['Employer']"
                  />
                  <EmhareFormField
                    v-model="employmentForm.positionTitle"
                    label="Position"
                    required
                    :error="fieldErrors['Position']"
                  />
                  <EmhareFormField
                    v-model="employmentForm.startedOn"
                    type="date"
                    label="Started on"
                    required
                    :error="fieldErrors['Started on']"
                  />
                  <EmhareFormField
                    v-model="employmentForm.current"
                    type="toggle"
                    label="Current employment"
                    :error="fieldErrors['Current employment']"
                  />
                  <EmhareFormField
                    v-if="!employmentForm.current"
                    v-model="employmentForm.endedOn"
                    type="date"
                    label="Ended on"
                    :error="fieldErrors['Ended on']"
                  />
                  <div class="md:col-span-2">
                    <EmhareFormField
                      v-model="employmentForm.responsibilities"
                      type="textarea"
                      label="Responsibilities"
                      :error="fieldErrors['Responsibilities']"
                    />
                  </div>
                </div>
              </EmhareInlineRecordForm>
              <h2
                v-if="workspace.employmentHistory.length && (!isDraft || activeSection?.repeatable)"
                class="pt-2 text-base font-semibold text-highlighted"
              >
                Saved employment history
              </h2>
              <EmharePaginatedCollection
                v-if="workspace.employmentHistory.length && (!isDraft || activeSection?.repeatable)"
                :items="workspace.employmentHistory"
                :show-pagination="workspace.employmentHistory.length > 5"
                :initial-page-size="5"
                v-slot="{ items }"
                ><div class="space-y-3">
                  <div
                    v-for="record in items"
                    :key="record.id"
                    class="flex items-center justify-between gap-3 rounded-lg border border-muted p-4"
                  >
                    <div>
                      <p class="font-medium">
                        {{ record.positionTitle }} · {{ record.employerName }}
                      </p>
                      <p class="text-sm text-muted">
                        {{ record.startedOn }} – {{ record.current ? "Current" : record.endedOn }}
                      </p>
                      <EmhareEvidenceUploader
                        v-if="isDraft && employmentEvidence(record.id)"
                        :application-id="workspace.application.id"
                        :document-type-code="employmentEvidence(record.id)!.requirementCode"
                        label="Work experience document"
                        :required="false"
                        :existing-document-id="employmentEvidence(record.id)?.documentId"
                        :existing-state="employmentEvidence(record.id)?.state"
                        link-to-requirement
                        @uploaded="loadWorkspace()"
                      />
                      <p v-else-if="employmentEvidence(record.id)?.fileName" class="mt-2 text-sm">
                        {{ employmentEvidence(record.id)?.fileName }} ·
                        {{ employmentEvidence(record.id)?.state }}
                      </p>
                    </div>
                    <UButton
                      v-if="isDraft"
                      icon="i-lucide-pencil"
                      label="Edit"
                      color="neutral"
                      variant="ghost"
                      @click="openEmployment(record)"
                    />
                  </div></div
              ></EmharePaginatedCollection>
            </div>

            <div v-else-if="activeSectionCode === 'REFEREES'" class="space-y-4">
              <p aria-live="polite" class="text-sm">
                <strong v-if="referenceProgress.required"
                  >{{ referenceProgress.received }} of {{ referenceProgress.required }} required
                  references received</strong
                >
                <strong v-else>{{ referenceProgress.received }} references received</strong>
                <span class="ml-2 text-muted"
                  >Invitations sent: {{ referenceProgress.invited }}</span
                >
              </p>
              <UButton
                v-if="isDraft && !inlineEditor && activeSection?.repeatable"
                label="Add another referee"
                icon="i-lucide-plus"
                color="neutral"
                variant="outline"
                class="min-h-11"
                @click="openReferee()"
              />
              <EmhareInlineRecordForm
                embedded
                v-if="isDraft && inlineEditor === 'referee'"
                :title="editingId ? 'Edit referee' : 'Referee details'"
                :description="
                  editingId
                    ? 'Changing the email address sends a new invitation.'
                    : 'Saving sends a reference request to this email address.'
                "
                :show-cancel="Boolean(editingId)"
                :busy="working"
                @cancel="openReferee()"
                @submit="saveInlineRecord"
              >
                <div class="grid gap-4 md:grid-cols-2">
                  <EmhareFormField
                    v-model="refereeForm.title"
                    label="Title"
                    :error="fieldErrors['Title']"
                  />
                  <EmhareFormField
                    v-model="refereeForm.fullName"
                    class="md:col-span-2"
                    label="Full name"
                    required
                    :error="fieldErrors['Full name']"
                  />
                  <EmhareFormField
                    v-model="refereeForm.organisation"
                    class="md:col-span-2"
                    label="Organisation"
                    required
                    :error="fieldErrors['Organisation']"
                  />
                  <EmhareFormField
                    v-model="refereeForm.positionTitle"
                    label="Position"
                    required
                    :error="fieldErrors['Position']"
                  />
                  <EmhareFormField
                    v-model="refereeForm.relationshipToApplicant"
                    label="Relationship to applicant"
                    required
                    :error="fieldErrors['Relationship to applicant']"
                  />
                  <div class="md:col-span-2">
                    <EmhareFormField
                      v-model="refereeForm.expertise"
                      type="textarea"
                      label="Area of expertise"
                      required
                      :error="fieldErrors['Area of expertise']"
                    />
                  </div>
                  <EmhareFormField
                    v-model="refereeForm.email"
                    type="email"
                    label="Email"
                    required
                    :error="fieldErrors['Email']"
                  />
                  <EmhareFormField
                    v-model="refereeForm.phoneNumber"
                    type="phone"
                    label="Mobile number"
                  />
                  <EmhareFormField
                    v-model="refereeForm.workPhoneNumber"
                    type="phone"
                    label="Work telephone"
                  />
                  <EmhareFormField
                    v-model="refereeForm.postalAddress"
                    class="md:col-span-2"
                    type="textarea"
                    label="Postal address"
                  />
                </div>
              </EmhareInlineRecordForm>
              <h2
                v-if="workspace.referees.length"
                class="pt-2 text-base font-semibold text-highlighted"
              >
                Saved referees
              </h2>
              <EmharePaginatedCollection
                v-if="workspace.referees.length"
                :items="workspace.referees"
                :show-pagination="workspace.referees.length > 5"
                :initial-page-size="5"
                v-slot="{ items }"
              >
                <div class="space-y-3">
                  <div
                    v-for="record in items"
                    :key="record.id"
                    class="flex flex-col gap-3 rounded-lg border border-muted p-4 sm:flex-row sm:items-center sm:justify-between"
                  >
                    <div>
                      <p class="font-medium">{{ record.fullName }}</p>
                      <p class="text-sm text-muted">
                        {{ record.organisation }} · {{ record.email }}
                      </p>
                      <p
                        v-if="record.verificationStatus === 'REJECTED'"
                        class="mt-1 font-medium text-error"
                      >
                        A replacement reference is required. Send a fresh invitation or nominate
                        another referee.
                      </p>
                      <p
                        v-else-if="
                          record.invitationStatus === 'EXPIRED' ||
                          record.invitationStatus === 'REVOKED' ||
                          (record.invitationStatus === 'SUBMITTED' &&
                            record.countsTowardsRequirement === false)
                        "
                        class="mt-1 text-sm text-warning"
                      >
                        Send a fresh invitation or nominate another referee.
                      </p>
                      <p v-else-if="record.verificationStatus === 'VERIFIED'" class="mt-1 text-sm">
                        Reference verified
                      </p>
                      <p v-if="record.invitedAt" class="mt-1 text-xs text-muted">
                        {{
                          record.invitationStatus === "SUBMITTED"
                            ? "Reference received"
                            : "Invitation sent"
                        }}
                        · {{ formatReviewDate(record.referenceSubmittedAt || record.invitedAt) }}
                      </p>
                    </div>
                    <div class="flex flex-wrap items-center gap-2">
                      <EmhareStatusPill
                        :label="
                          record.invitationStatus === 'SUBMITTED'
                            ? 'Reference received'
                            : formatStatus(record.invitationStatus)
                        "
                        :tone="
                          record.invitationStatus === 'SUBMITTED'
                            ? 'success'
                            : record.invitationStatus === 'EXPIRED' ||
                                record.invitationStatus === 'REVOKED'
                              ? 'error'
                              : 'warning'
                        "
                      />
                      <UButton
                        v-if="
                          isDraft &&
                          (record.invitationStatus !== 'SUBMITTED' ||
                            record.verificationStatus === 'REJECTED' ||
                            record.countsTowardsRequirement === false)
                        "
                        icon="i-lucide-send"
                        :label="
                          record.invitationStatus === 'NOT_SENT' ? 'Send invitation' : 'Resend'
                        "
                        color="primary"
                        variant="soft"
                        :loading="working"
                        @click="resendRefereeInvitation(record)"
                      />
                      <UButton
                        v-if="isDraft"
                        icon="i-lucide-pencil"
                        label="Edit"
                        color="neutral"
                        variant="ghost"
                        @click="openReferee(record)"
                      />
                      <UButton
                        v-if="isDraft"
                        label="Withdraw nomination"
                        color="error"
                        variant="ghost"
                        @click="removeRecord('referees', record.id, record.version)"
                      />
                    </div>
                  </div>
                </div>
              </EmharePaginatedCollection>
            </div>

            <div v-else-if="activeSectionCode === 'PRIOR_UZ_STUDY'" class="space-y-5">
              <EmhareFormField
                v-model="priorUzForm.previouslyStudiedAtUz"
                type="toggle"
                label="I previously studied at UZ"
                :disabled="!isDraft"
                :error="fieldErrors['I previously studied at UZ']"
              />
              <div v-if="priorUzForm.previouslyStudiedAtUz" class="grid gap-4 md:grid-cols-2">
                <EmhareFormField
                  v-model="priorUzForm.registrationNumber"
                  label="Previous registration number"
                  required
                  :disabled="!isDraft"
                  :error="fieldErrors['Previous registration number']"
                />
                <EmhareFormField
                  v-model="priorUzForm.enrolmentStartedOn"
                  type="date"
                  label="Enrolment started"
                  required
                  :disabled="!isDraft"
                  :error="fieldErrors['Enrolment started']"
                />
                <EmhareFormField
                  v-model="priorUzForm.enrolmentEndedOn"
                  type="date"
                  label="Enrolment ended"
                  :disabled="!isDraft"
                  :error="fieldErrors['Enrolment ended']"
                />
                <EmhareFormField
                  v-model="priorUzForm.previouslyAcceptedOffer"
                  type="toggle"
                  label="I accepted the previous offer"
                  :disabled="!isDraft"
                  :error="fieldErrors['I accepted the previous offer']"
                />
                <EmhareFormField
                  v-model="priorUzForm.previouslyTookUpPlace"
                  type="toggle"
                  label="I took up the previous place"
                  :disabled="!isDraft"
                  :error="fieldErrors['I took up the previous place']"
                />
              </div>
            </div>

            <div v-else-if="activeSectionCode === 'PROFESSIONAL_ACHIEVEMENTS'" class="space-y-5">
              <EmhareFormField
                v-model="achievementsDeclaredNone"
                type="toggle"
                label="I have no professional achievements to declare"
                :disabled="!isDraft"
                :error="fieldErrors['I have no professional achievements to declare']"
              />
              <div v-if="!achievementsDeclaredNone" class="space-y-4">
                <article
                  v-for="(achievement, index) in achievementForms"
                  :key="index"
                  class="rounded-lg border border-muted p-4"
                >
                  <div class="grid gap-4 md:grid-cols-2">
                    <EmhareFormField
                      v-model="achievement.type"
                      type="select"
                      label="Achievement type"
                      :items="workspace.achievementTypes"
                      required
                      :disabled="!isDraft"
                      :error="fieldErrors['Achievement type']"
                    />
                    <EmhareFormField
                      v-model="achievement.title"
                      label="Title"
                      required
                      :disabled="!isDraft"
                      :error="fieldErrors['Title']"
                    />
                    <EmhareFormField
                      v-model="achievement.organisation"
                      label="Organisation"
                      :disabled="!isDraft"
                      :error="fieldErrors['Organisation']"
                    />
                    <EmhareFormField
                      v-model="achievement.achievedOn"
                      type="date"
                      label="Date"
                      :disabled="!isDraft"
                      :error="fieldErrors['Date']"
                    />
                    <div class="md:col-span-2">
                      <EmhareFormField
                        v-model="achievement.description"
                        type="textarea"
                        label="Description"
                        :disabled="!isDraft"
                        :error="fieldErrors['Description']"
                      />
                    </div>
                  </div>
                  <div v-if="isDraft" class="mt-3 flex justify-end">
                    <UButton
                      label="Remove"
                      icon="i-lucide-trash-2"
                      color="error"
                      variant="ghost"
                      @click="achievementForms.splice(index, 1)"
                    />
                  </div>
                </article>
                <UButton
                  v-if="isDraft"
                  label="Add achievement"
                  icon="i-lucide-plus"
                  color="neutral"
                  variant="outline"
                  @click="addAchievement"
                />
              </div>
            </div>

            <EmhareQualificationStage
              v-else-if="stageDraft"
              :key="activeSectionCode"
              v-model="stageDraft"
              :workspace="workspace"
              :code="activeSectionCode"
              :disabled="!isDraft || sectionBusy"
            />
            <div v-else-if="activeSectionCode === 'QUALIFICATIONS'" class="space-y-5">
              <EmhareSchoolAttendance
                :application-id="applicationId"
                :schools="workspace.schoolsAttended ?? []"
                :countries="countries"
                :read-only="!isDraft"
                @saved="workspace.schoolsAttended = $event"
              />
              <div class="flex flex-wrap items-center justify-between gap-3">
                <div class="flex items-center gap-2">
                  <h2 class="text-base font-semibold text-highlighted">
                    Qualifications and results
                  </h2>
                  <UBadge
                    color="neutral"
                    variant="subtle"
                    :label="`${workspace.qualifications.length} saved`"
                  />
                </div>
                <UButton
                  v-if="isDraft && !inlineEditor && activeSection?.repeatable"
                  label="Add another qualification"
                  icon="i-lucide-plus"
                  color="neutral"
                  variant="outline"
                  class="min-h-11"
                  @click="openQualification()"
                />
              </div>
              <EmharePaginatedCollection
                v-if="workspace.qualifications.length"
                :items="workspace.qualifications"
                :show-pagination="workspace.qualifications.length > 5"
                :initial-page-size="5"
                v-slot="{ items }"
              >
                <div class="space-y-4">
                  <article
                    v-for="sitting in items"
                    :key="sitting.id"
                    class="overflow-hidden rounded-lg border border-muted"
                  >
                    <header
                      class="flex flex-wrap items-center justify-between gap-3 bg-muted/30 p-4"
                    >
                      <div class="min-w-0 flex-1 basis-60 [overflow-wrap:anywhere]">
                        <p class="font-semibold text-highlighted">
                          {{
                            sitting.qualificationName ||
                            formatStatus(sitting.awardTypeCode || sitting.level)
                          }}
                          <template v-if="sitting.yearWritten">
                            · {{ sitting.yearWritten }}</template
                          >
                        </p>
                        <p class="text-sm text-muted">
                          {{
                            [
                              sitting.institutionName,
                              countries.find((country) => country.id === sitting.countryId)?.name,
                            ]
                              .filter(Boolean)
                              .join(" · ")
                          }}
                        </p>
                        <p
                          v-if="sitting.examBody || sitting.candidateNumber"
                          class="mt-1 text-sm text-muted"
                        >
                          {{
                            [
                              sitting.examBody?.name,
                              sitting.candidateNumber && "Candidate " + sitting.candidateNumber,
                            ]
                              .filter(Boolean)
                              .join(" · ")
                          }}
                        </p>
                      </div>
                      <div class="flex items-center gap-2">
                        <EmhareStatusPill
                          :label="formatStatus(sitting.verificationStatus)"
                          :tone="
                            sitting.verificationStatus === 'VERIFIED'
                              ? 'success'
                              : sitting.verificationStatus === 'REJECTED'
                                ? 'error'
                                : 'warning'
                          "
                        /><UButton
                          v-if="isDraft && activeSection?.repeatable"
                          :disabled="sectionBusy"
                          icon="i-lucide-pencil"
                          label="Edit"
                          color="neutral"
                          variant="ghost"
                          @click="editSavedQualification(sitting)"
                        />
                      </div>
                    </header>
                    <div class="grid gap-px bg-muted sm:grid-cols-2">
                      <div
                        v-for="result in sitting.results"
                        :key="result.id"
                        class="flex min-w-0 items-center justify-between gap-3 bg-default px-4 py-2 [overflow-wrap:anywhere]"
                      >
                        <div>
                          <span class="font-medium">{{ result.subjectNameSnapshot }}</span
                          ><span class="ml-3 text-sm text-muted"
                            >Grade {{ result.grade
                            }}<template v-if="result.points != null">
                              · {{ result.points }} points</template
                            ><template v-else-if="result.pointsExclusionReason">
                              · {{ result.pointsExclusionReason }}</template
                            ></span
                          >
                        </div>
                      </div>
                      <p
                        v-if="!sitting.results.length"
                        class="col-span-full bg-default p-4 text-sm text-muted"
                      >
                        No subject results captured.
                      </p>
                    </div>
                  </article>
                </div>
              </EmharePaginatedCollection>
              <EmhareInlineRecordForm
                embedded
                v-if="isDraft && inlineEditor === 'qualification'"
                class="scroll-mt-24"
                :title="editingId ? 'Edit qualification' : 'Add qualification'"
                :show-cancel="Boolean(editingId)"
                :busy="working"
                :submit-disabled="!qualificationAggregateReady"
                @cancel="openQualification()"
                @submit="saveInlineRecord"
              >
                <div class="space-y-5">
                  <div class="flex items-center justify-between gap-3">
                    <h3 class="text-base font-semibold text-highlighted">
                      {{ editingId ? "Edit qualification" : "Add qualification" }}
                    </h3>
                    <UBadge label="Draft" color="warning" variant="subtle" />
                  </div>
                  <EmhareFormField
                    v-model="qualificationForm.kind"
                    @update:model-value="qualificationForm.documentId = ''"
                    type="select"
                    label="Qualification type"
                    :items="workspace.qualificationTypes"
                    required
                    :disabled="Boolean(editingId)"
                    :error="fieldErrors['Qualification type']"
                  />
                  <EmhareEvidenceUploader
                    :key="`${qualificationEditorVersion}:${qualificationForm.kind}`"
                    :linked-document-ids="
                      workspace.qualifications.map((record) => record.documentId)
                    "
                    :application-id="applicationId"
                    :document-type-code="qualificationEvidenceTypeCode()"
                    :label="qualificationCertificateLabel(qualificationForm.kind)"
                    :existing-document-id="qualificationForm.documentId || null"
                    :existing-state="qualificationForm.documentId ? 'PENDING' : 'MISSING'"
                    @uploaded="handleQualificationEvidenceUploaded"
                    @extraction-ready="handleQualificationExtractionReady"
                  />

                  <UAlert
                    v-if="!qualificationForm.documentId"
                    color="primary"
                    variant="soft"
                    icon="i-lucide-lock-keyhole"
                    title="Upload evidence to continue"
                  />

                  <div v-else class="grid gap-4 md:grid-cols-2">
                    <div v-if="qualificationSchools.length" class="col-span-full space-y-1">
                      <EmhareFormField
                        type="select"
                        label="Use a saved school"
                        placeholder="Choose a school"
                        :model-value="matchingSchoolId ?? ''"
                        :items="savedSchoolItems"
                        :disabled="working"
                        :error="schoolLookupError || undefined"
                        @update:model-value="useQualificationSchool"
                      />
                      <p class="text-sm text-muted">
                        Choose a school to fill in its name and country. Changes below apply only to
                        this qualification.
                      </p>
                    </div>
                    <EmhareFormField
                      v-model="qualificationForm.institutionName"
                      label="School or institution"
                      required
                      :disabled="working"
                      @update:model-value="schoolLookupError = ''"
                      :error="fieldErrors['School or institution']"
                    />
                    <EmhareFormField
                      v-model="qualificationForm.countryId"
                      :required="!schoolQualification"
                      type="searchable-select"
                      label="Country"
                      resource="countries"
                      :disabled="working"
                      @selected="rememberQualificationCountry"
                      @update:model-value="schoolLookupError = ''"
                      :error="fieldErrors['Country']"
                    />
                    <EmhareFormField
                      v-if="schoolQualification"
                      v-model="qualificationForm.examBodyId"
                      type="searchable-select"
                      label="Exam body"
                      resource="/api/admissions/lookups/examBodies"
                      required
                      :error="fieldErrors['Exam body']"
                    />
                    <EmhareFormField
                      v-else
                      v-model="qualificationForm.qualificationName"
                      label="Qualification title"
                      required
                      :error="fieldErrors['Qualification title']"
                    />
                    <EmhareFormField
                      v-model="qualificationForm.yearWritten"
                      type="number"
                      label="Year written"
                      :grouping="false"
                      :min="1900"
                      :max="2200"
                      required
                      :error="fieldErrors['Year written']"
                    />
                    <EmhareFormField
                      v-if="!schoolQualification"
                      v-model="qualificationForm.durationMonths"
                      type="number"
                      label="Qualification duration (months)"
                      :min="1"
                      required
                      :error="fieldErrors['Qualification duration (months)']"
                    />
                    <EmhareFormField
                      v-model="qualificationForm.centreNumber"
                      label="Centre number"
                      :required="schoolQualification"
                      :error="fieldErrors['Centre number']"
                    />
                    <EmhareFormField
                      v-model="qualificationForm.candidateNumber"
                      label="Candidate number"
                      :required="schoolQualification"
                      :error="fieldErrors['Candidate number']"
                    />
                  </div>

                  <div v-if="schoolQualification && qualificationForm.documentId" class="space-y-4">
                    <div class="flex items-center justify-between gap-3">
                      <div>
                        <h3 class="font-semibold text-highlighted">Subject results</h3>
                      </div>
                      <UBadge
                        :label="`${resultForms.length}/20`"
                        color="primary"
                        variant="subtle"
                      />
                    </div>
                    <div
                      v-for="(result, resultIndex) in resultForms"
                      :key="result.clientId"
                      class="rounded-lg border border-muted bg-default p-4"
                    >
                      <div class="mb-4 flex items-center justify-between gap-3">
                        <p class="font-medium text-highlighted">Subject {{ resultIndex + 1 }}</p>
                        <UButton
                          v-if="resultForms.length > 1"
                          :aria-label="`Remove subject ${resultIndex + 1}`"
                          icon="i-lucide-trash-2"
                          color="error"
                          variant="ghost"
                          @click="removeResultDraft(resultIndex)"
                        />
                      </div>
                      <div class="grid gap-4 md:grid-cols-2">
                        <EmhareFormField
                          v-model="result.subjectId"
                          type="searchable-select"
                          label="Subject"
                          resource="/api/admissions/lookups/subjects"
                          :params="{
                            level: activeSubjectCatalogueLevel,
                            excludeIds: otherSubjectIds(resultIndex),
                          }"
                          required
                          :error="fieldErrors['Subject']"
                        />
                        <EmhareFormField
                          v-model="result.grade"
                          type="select"
                          label="Grade"
                          resource="/api/admissions/lookups/grades"
                          :params="{ level: activeSubjectCatalogueLevel }"
                          required
                          :error="fieldErrors['Grade']"
                        />
                        <EmhareFormField
                          v-if="qualificationForm.kind === 'A_LEVEL'"
                          v-model="result.principalSubject"
                          type="toggle"
                          label="Principal subject"
                          :error="fieldErrors['Principal subject']"
                        />
                      </div>
                    </div>
                    <UButton
                      v-if="resultForms.length < 20"
                      label="Add another subject"
                      icon="i-lucide-plus"
                      color="neutral"
                      variant="outline"
                      @click="addResultDraft"
                    />
                  </div>
                </div>
              </EmhareInlineRecordForm>
            </div>

            <div v-else-if="activeSectionCode === 'PROGRAMME_CHOICES'" class="space-y-5">
              <p class="text-sm text-muted">Choose programmes in order of preference.</p>
              <EmhareFormField
                v-model="programmeIds"
                type="multi-select"
                label="Programme choices"
                resource="/api/admissions/lookups/myProgrammes"
                :params="{ applicationId }"
                @selected="eligibleProgrammes = $event"
                required
                :disabled="!isDraft"
                placeholder="Search programmes"
                :error="fieldErrors['Programme choices']"
              />
              <ol class="space-y-3">
                <li
                  v-for="(programmeId, index) in programmeIds"
                  :key="programmeId"
                  class="rounded-lg border border-muted px-4 py-3"
                >
                  <div class="flex items-start gap-3">
                    <UBadge :label="String(index + 1)" color="primary" />
                    <div>
                      <p class="font-medium">
                        {{ programmeItems.find((item) => item.value === programmeId)?.label }}
                      </p>
                      <p class="mt-0.5 text-sm text-muted">
                        {{ programmeItems.find((item) => item.value === programmeId)?.description }}
                      </p>
                    </div>
                  </div>
                  <div
                    v-if="
                      eligibleProgrammes.find((programme) => programme.id === programmeId)
                        ?.entryOptions.length
                    "
                    class="mt-4 pl-10"
                  >
                    <EmhareFormField
                      v-model="entryOptionIdsByProgramme[programmeId]"
                      type="multi-select"
                      label="Specialization or entry preferences"
                      :items="
                        eligibleProgrammes
                          .find((programme) => programme.id === programmeId)
                          ?.entryOptions.map((option) => ({
                            label: `${option.code} · ${option.name}`,
                            value: option.id,
                          })) ?? []
                      "
                      :required="
                        Boolean(
                          eligibleProgrammes.find((programme) => programme.id === programmeId)
                            ?.minimumEntryOptionSelections,
                        )
                      "
                      :disabled="!isDraft"
                      :error="fieldErrors['Specialization or entry preferences']"
                    />
                    <p class="mt-1 text-xs text-muted">
                      Select between
                      {{
                        eligibleProgrammes.find((programme) => programme.id === programmeId)
                          ?.minimumEntryOptionSelections
                      }}
                      and
                      {{
                        eligibleProgrammes.find((programme) => programme.id === programmeId)
                          ?.maximumEntryOptionSelections
                      }}
                      option(s), in preference order.
                    </p>
                  </div>
                </li>
              </ol>
            </div>

            <div v-else-if="activeSectionCode === 'DOCUMENTS'" class="space-y-4">
              <template v-if="supportingDocumentRequirements.length">
                <div class="grid gap-4">
                  <EmhareEvidenceUploader
                    v-for="requirement in supportingDocumentRequirements"
                    :key="requirement.requirementCode"
                    :application-id="applicationId"
                    :document-type-code="requirement.requirementCode"
                    :label="requirement.requirementName"
                    :required="requirement.required"
                    :description="requirement.rejectionReason ?? undefined"
                    :existing-document-id="requirement.documentId"
                    :existing-state="requirement.state"
                    link-to-requirement
                    :disabled="!canUploadEvidence(requirement)"
                    @uploaded="(document) => handlePersonalEvidenceUploaded(requirement, document)"
                  />
                </div>
              </template>
              <EmhareFeedbackState
                v-else
                state="empty"
                title="Document requirements unavailable"
                description="Document requirements are unavailable. Please contact Admissions."
              />
            </div>

            <div v-else-if="activeSectionCode === 'PAYMENT'" class="space-y-4">
              <UAlert
                v-if="!workspace.application.paymentRequired"
                color="success"
                variant="soft"
                icon="i-lucide-circle-check"
                title="No application fee required"
              />
              <template v-else>
                <section class="overflow-hidden rounded-lg border border-default bg-default">
                  <div
                    class="grid gap-5 px-5 py-5 sm:grid-cols-[minmax(0,1fr)_auto] sm:items-center sm:px-6"
                  >
                    <div class="flex items-center gap-4">
                      <span
                        class="flex size-11 shrink-0 items-center justify-center rounded-xl bg-primary/10 text-primary"
                      >
                        <UIcon name="i-lucide-receipt-text" class="size-5" />
                      </span>
                      <div class="min-w-0">
                        <p class="text-sm font-medium text-slate-500">Application fee</p>
                        <p class="mt-1 text-2xl font-bold tracking-tight text-slate-950">
                          {{
                            workspace.application.payment
                              ? `${workspace.application.payment.currencyCode} ${workspace.application.payment.amountDue}`
                              : "Pending"
                          }}
                        </p>
                      </div>
                    </div>
                    <div class="grid gap-1 sm:text-right">
                      <EmhareStatusPill
                        class="mt-1 sm:ml-auto"
                        :label="formatStatus(workspace.application.paymentClearanceStatus)"
                        :tone="
                          workspace.application.paymentClearanceStatus === 'PAID'
                            ? 'success'
                            : 'warning'
                        "
                      />
                    </div>
                  </div>
                </section>

                <UAlert
                  v-if="workspace.application.paymentClearanceStatus === 'UNRATED'"
                  color="warning"
                  variant="soft"
                  icon="i-lucide-badge-dollar-sign"
                  title="Awaiting an effective exchange rate"
                  description="Finance must confirm the exchange rate before clearing this payment."
                />

                <template
                  v-if="
                    workspace.application.payment?.status === 'PAID' ||
                    workspace.application.paymentClearanceStatus === 'PAID'
                  "
                >
                  <UAlert
                    v-if="workspace.application.paymentClearanceStatus === 'PAID'"
                    color="success"
                    variant="soft"
                    icon="i-lucide-circle-check"
                    title="Application fee confirmed"
                    description="Your application fee has been paid."
                  />
                  <EmhareApplicationReceipt :application-id="applicationId" />
                </template>

                <template
                  v-else-if="
                    workspace.application.paymentClearanceStatus === 'PENDING' &&
                    workspace.application.payment
                  "
                >
                  <section
                    v-if="paymentCheckoutOpen && paymentCheckout"
                    ref="paymentCheckoutPanel"
                    class="scroll-mt-6 overflow-hidden rounded-2xl border border-primary/25 bg-white shadow-sm"
                  >
                    <header
                      class="flex flex-wrap items-start justify-between gap-4 border-b border-slate-200 bg-primary/5 px-5 py-4 sm:px-6"
                    >
                      <div class="flex items-start gap-3">
                        <span
                          class="flex size-10 shrink-0 items-center justify-center rounded-xl bg-primary text-white"
                        >
                          <UIcon name="i-lucide-lock-keyhole" class="size-5" />
                        </span>
                        <div>
                          <p class="text-xs font-bold uppercase tracking-[0.16em] text-primary">
                            Secure card payment
                          </p>
                          <h2 class="mt-1 text-lg font-semibold text-slate-950">
                            Pay {{ workspace.application.payment?.currencyCode }}
                            {{ workspace.application.payment?.amountDue }}
                          </h2>
                          <p class="mt-1 text-sm text-slate-600">
                            Complete the payment form below without leaving your application.
                          </p>
                        </div>
                      </div>
                      <UButton
                        color="neutral"
                        variant="ghost"
                        icon="i-lucide-x"
                        label="Cancel payment"
                        @click="cancelOnlinePayment"
                      />
                    </header>
                    <div class="bg-slate-50 p-3 sm:p-5">
                      <div class="overflow-hidden rounded-xl border border-slate-200 bg-white">
                        <iframe
                          ref="paymentCheckoutFrame"
                          :src="paymentCheckout.embeddedCheckoutUrl"
                          title="Secure card payment"
                          class="h-[46rem] min-h-[40rem] w-full border-0 bg-white"
                          allow="payment"
                          @load="postPaymentRequestToCheckout"
                        />
                      </div>
                    </div>
                    <footer
                      class="flex items-center gap-2 border-t border-slate-200 px-5 py-3 text-xs text-slate-500 sm:px-6"
                    >
                      <UIcon name="i-lucide-shield-check" class="size-4 text-primary" />
                      Card details are handled securely by the bank and are not stored by eMhare.
                    </footer>
                  </section>

                  <USkeleton
                    v-else-if="paymentDetailsLoading"
                    role="status"
                    aria-label="Loading payment methods"
                    class="h-24 w-full"
                  />
                  <section
                    v-else-if="paymentOptions?.onlinePayment.available"
                    class="overflow-hidden rounded-lg border border-default bg-default"
                  >
                    <div
                      class="grid gap-6 p-5 sm:p-6 lg:grid-cols-[minmax(0,1fr)_auto] lg:items-center"
                    >
                      <div>
                        <div class="flex items-start gap-4">
                          <EmharePaymentMethodLogo
                            v-if="paymentOptions.logos?.IVERI"
                            :document-id="paymentOptions.logos.IVERI"
                            name="iVeri"
                          />
                          <span
                            v-else
                            class="flex size-11 shrink-0 items-center justify-center rounded-xl bg-primary text-white shadow-sm"
                          >
                            <UIcon name="i-lucide-credit-card" class="size-5" />
                          </span>
                          <div>
                            <h2 class="mt-1 text-lg font-semibold text-slate-950">Pay online</h2>
                            <p class="mt-1 max-w-xl text-sm leading-6 text-slate-600">
                              Pay by card with iVeri. Confirmation appears here after payment.
                            </p>
                          </div>
                        </div>
                      </div>
                      <div class="lg:min-w-48">
                        <UButton
                          block
                          size="lg"
                          icon="i-lucide-lock-keyhole"
                          :label="`Pay ${workspace.application.payment.currencyCode} ${workspace.application.payment.amountDue} now`"
                          :loading="working"
                          @click="startOnlinePayment"
                        />
                        <UButton
                          class="mt-2"
                          block
                          color="neutral"
                          variant="outline"
                          icon="i-lucide-refresh-cw"
                          label="Check payment status"
                          :loading="paymentReconciliationLoading"
                          @click="checkPaymentStatus"
                        />
                      </div>
                    </div>
                  </section>

                  <EmhareZimSwitchPayment
                    v-if="!paymentCheckoutOpen && paymentOptions?.zimSwitch"
                    :key="'switch-' + applicationId"
                    :application-id="applicationId"
                    :logo-document-id="paymentOptions?.logos?.ZIMSWITCH"
                    @confirmed="loadWorkspace()"
                  />
                  <EmhareEcoCashPayment
                    v-if="
                      !paymentCheckoutOpen &&
                      paymentOptions?.ecoCash &&
                      (paymentOptions.ecoCash.available || paymentOptions.ecoCash.state)
                    "
                    :key="applicationId"
                    :application-id="applicationId"
                    :initial-status="paymentOptions.ecoCash"
                    :logo-document-id="paymentOptions.logos?.ECOCASH"
                    :amount-label="
                      workspace.application.payment?.currencyCode +
                      ' ' +
                      workspace.application.payment?.amountDue
                    "
                    @confirmed="loadWorkspace()"
                  />

                  <div
                    v-if="
                      !paymentCheckoutOpen &&
                      (paymentOptions?.onlinePayment.available ||
                        paymentOptions?.ecoCash?.available ||
                        paymentOptions?.zimSwitch)
                    "
                    class="flex items-center gap-4 py-1"
                    aria-hidden="true"
                  >
                    <span class="h-px flex-1 bg-slate-200" />
                    <span class="text-xs font-bold uppercase tracking-[0.16em] text-slate-400"
                      >Or pay by bank transfer</span
                    >
                    <span class="h-px flex-1 bg-slate-200" />
                  </div>

                  <section
                    v-if="!paymentCheckoutOpen"
                    class="rounded-2xl border border-slate-200 bg-slate-50/70 p-5 sm:p-6"
                  >
                    <div
                      class="grid gap-5 lg:grid-cols-[minmax(0,0.8fr)_minmax(0,1.2fr)] lg:items-end"
                    >
                      <div>
                        <div class="flex items-center gap-3">
                          <span
                            class="flex size-10 shrink-0 items-center justify-center rounded-xl bg-white text-slate-600 shadow-sm ring-1 ring-slate-200"
                          >
                            <UIcon name="i-lucide-landmark" class="size-5" />
                          </span>
                          <div>
                            <h2 class="font-semibold text-slate-900">Already paid by bank?</h2>
                            <p class="mt-1 text-sm leading-6 text-slate-600">
                              Upload your deposit or transfer receipt. Finance will verify it
                              separately.
                            </p>
                          </div>
                        </div>
                      </div>
                      <div class="grid gap-3">
                        <EmhareFormField
                          v-model="paymentProofForm.file"
                          type="drop-file"
                          label="Proof of payment"
                          description="PDF, PNG, or JPEG"
                          accept=".pdf,.png,.jpg,.jpeg,application/pdf,image/png,image/jpeg"
                          required
                          :error="fieldErrors['Proof of payment']"
                        />
                      </div>
                    </div>
                  </section>
                </template>

                <section
                  v-if="paymentProofDocuments.length"
                  class="overflow-hidden rounded-xl border border-muted"
                >
                  <header class="border-b border-muted bg-elevated/40 px-5 py-4">
                    <h2 class="font-semibold text-highlighted">Uploaded payment evidence</h2>
                    <p class="mt-1 text-sm text-muted">
                      Finance reviews this evidence separately from application documents.
                    </p>
                  </header>
                  <div class="divide-y divide-muted">
                    <UPagination
                      v-if="paymentProofTotal > 25"
                      :total="paymentProofTotal"
                      :items-per-page="25"
                      :page="paymentProofPage"
                      @update:page="changeProofPage"
                    />
                    <div
                      v-for="document in paymentProofDocuments"
                      :key="document.id"
                      class="flex flex-wrap items-center justify-between gap-3 px-5 py-4"
                    >
                      <div>
                        <p class="font-medium text-highlighted">{{ document.originalFileName }}</p>
                        <p class="mt-1 text-sm text-muted">
                          Uploaded {{ formatReviewDate(document.uploadedAt)
                          }}<template v-if="document.rejectionReason">
                            · {{ document.rejectionReason }}</template
                          >
                        </p>
                      </div>
                      <EmhareStatusPill
                        :label="formatStatus(document.verificationStatus)"
                        :tone="
                          document.verificationStatus === 'VERIFIED'
                            ? 'success'
                            : document.verificationStatus === 'REJECTED'
                              ? 'error'
                              : 'warning'
                        "
                      />
                      <UButton
                        :label="
                          previewPaymentProofId === document.id
                            ? 'Close payment preview'
                            : 'Preview payment evidence'
                        "
                        color="primary"
                        variant="link"
                        @click="
                          previewPaymentProofId =
                            previewPaymentProofId === document.id ? null : document.id
                        "
                      />
                      <EmhareEvidencePreview
                        v-if="previewPaymentProofId === document.id"
                        class="w-full min-w-0"
                        :document-id="document.id"
                        label="Payment evidence"
                      />
                    </div>
                  </div>
                </section>
              </template>
            </div>

            <div v-else-if="activeSectionCode === 'REVIEW_DECLARATION'" class="space-y-6">
              <UAlert
                v-if="workspace.readyForSubmission && workspace.application.canEnterReview"
                color="success"
                variant="soft"
                icon="i-lucide-circle-check"
                title="Ready for submission"
              />
              <UAlert
                v-else-if="workspace.readyForSubmission"
                color="warning"
                variant="soft"
                icon="i-lucide-clock"
                title="You can submit while Finance checks your payment."
              />
              <ul
                v-if="reviewWarnings.length"
                class="space-y-2 rounded-lg border border-warning/40 bg-warning/5 p-4 text-sm"
                role="alert"
              >
                <li v-for="requirement in reviewWarnings" :key="requirement">{{ requirement }}</li>
              </ul>

              <section class="overflow-hidden rounded-xl border border-muted">
                <header
                  class="flex items-center gap-3 border-b border-muted bg-elevated/40 px-5 py-4"
                >
                  <UIcon name="i-lucide-file-text" class="size-5 text-primary" />
                  <div>
                    <h2 class="font-semibold text-highlighted">Application overview</h2>
                  </div>
                </header>
                <dl class="grid gap-x-6 gap-y-5 p-5 md:grid-cols-2">
                  <EmhareReviewField
                    label="Application type"
                    :value="workspace.application.applicationTypeName"
                  />
                  <EmhareReviewField v-if="entryLabel" label="Entry type" :value="entryLabel" />
                  <EmhareReviewField label="Intake" :value="workspace.application.intakeCode" />

                  <EmhareReviewField
                    :label="entryLabel ? 'Best 3 A Level points' : 'Calculated total points'"
                    :value="workspace.application.calculatedTotalPoints"
                  />
                </dl>
              </section>

              <section class="overflow-hidden rounded-xl border border-muted">
                <header
                  class="flex items-center gap-3 border-b border-muted bg-elevated/40 px-5 py-4"
                >
                  <UIcon name="i-lucide-contact-round" class="size-5 text-primary" />
                  <div>
                    <h2 class="font-semibold text-highlighted">Applicant details</h2>
                  </div>
                </header>
                <dl class="grid gap-x-6 gap-y-5 p-5 md:grid-cols-2">
                  <EmhareReviewField
                    label="Title"
                    :value="profileLabel('TITLES', workspace.profile.titleCode)"
                  />
                  <EmhareReviewField label="First name" :value="workspace.profile.firstName" />
                  <EmhareReviewField label="Middle names" :value="workspace.profile.middleNames" />
                  <EmhareReviewField label="Last name" :value="workspace.profile.lastName" />
                  <EmhareReviewField
                    v-if="workspace.application.ageAtApplication != null"
                    :label="`Age on ${formatReviewDate(workspace.application.applicationDate ?? null)}`"
                    :value="String(workspace.application.ageAtApplication)"
                  />
                  <EmhareReviewField
                    label="Date of birth"
                    :value="formatReviewDate(workspace.profile.dateOfBirth)"
                  />
                  <EmhareReviewField
                    label="Gender"
                    :value="profileLabel('GENDERS', workspace.profile.genderCode)"
                  />
                  <EmhareReviewField
                    label="Marital status"
                    :value="profileLabel('MARITAL_STATUSES', workspace.profile.maritalStatusCode)"
                  />
                  <EmhareReviewField
                    v-if="nationalIdRequired"
                    label="National ID number"
                    :value="profileForm.nationalIdNumber"
                  />
                  <EmhareReviewField
                    v-else
                    label="Passport number"
                    :value="workspace.profile.passportNumber"
                  />
                  <EmhareReviewField
                    label="Country of residence"
                    :value="countryName(workspace.profile.countryId)"
                  />
                  <EmhareReviewField
                    label="Nationality"
                    :value="countryName(workspace.profile.nationalityCountryId)"
                  />
                  <EmhareReviewField
                    label="Place of birth"
                    :value="workspace.profile.placeOfBirth"
                  />
                  <EmhareReviewField
                    label="Sponsor type"
                    :value="
                      workspace.profile.sponsorTypeCode
                        ? formatStatus(workspace.profile.sponsorTypeCode)
                        : null
                    "
                  />
                  <EmhareReviewField
                    label="University staff member"
                    :value="
                      workspace.profile.staffSponsorship?.staffMember == null
                        ? null
                        : workspace.profile.staffSponsorship.staffMember
                          ? 'Yes'
                          : 'No'
                    "
                  />
                  <EmhareReviewField
                    label="Staff dependant"
                    :value="
                      workspace.profile.staffSponsorship?.staffDependant == null
                        ? null
                        : workspace.profile.staffSponsorship.staffDependant
                          ? 'Yes'
                          : 'No'
                    "
                  />
                  <EmhareReviewField
                    v-if="workspace.profile.staffSponsorship?.employeeNumber"
                    label="Staff employment code number"
                    :value="workspace.profile.staffSponsorship.employeeNumber"
                  />
                  <EmhareReviewField
                    v-if="workspace.profile.staffSponsorship?.relationship"
                    label="Relationship to the staff member"
                    :value="workspace.profile.staffSponsorship.relationship"
                  />
                  <EmhareReviewField label="Email" :value="workspace.profile.primaryEmail" />
                  <EmhareReviewField
                    label="Phone number"
                    :value="displayPhone(workspace.profile.primaryPhone)"
                  />
                  <EmhareReviewField
                    label="Residential address"
                    :value="workspace.profile.residentialAddress"
                    wide
                  />
                  <EmhareReviewField
                    label="Postal address"
                    :value="workspace.profile.postalAddress"
                    wide
                  />
                  <EmhareReviewField
                    label="Disability status"
                    :value="
                      profileLabel('DISABILITY_STATUSES', workspace.profile.disabilityStatusCode)
                    "
                  />
                  <EmhareReviewField
                    v-if="workspace.profile.specialNeeds"
                    :label="
                      workspace.profile.disabilityStatusCode === 'OTHER'
                        ? 'Other disability'
                        : 'Support requirements'
                    "
                    :value="workspace.profile.specialNeeds"
                  />
                </dl>
              </section>

              <section class="overflow-hidden rounded-xl border border-muted">
                <header
                  class="flex items-center gap-3 border-b border-muted bg-elevated/40 px-5 py-4"
                >
                  <UIcon name="i-lucide-users-round" class="size-5 text-primary" />
                  <div>
                    <h2 class="font-semibold text-highlighted">Next of kin</h2>
                    <p class="text-sm text-muted">
                      {{ workspace.nextOfKin.length }} contact record{{
                        workspace.nextOfKin.length === 1 ? "" : "s"
                      }}
                      supplied.
                    </p>
                  </div>
                </header>
                <div class="divide-y divide-muted">
                  <dl
                    v-for="record in workspace.nextOfKin"
                    :key="record.id"
                    class="grid gap-x-6 gap-y-4 p-5 md:grid-cols-2"
                  >
                    <EmhareReviewField label="Full name" :value="record.fullName" />
                    <EmhareReviewField
                      label="Relationship"
                      :value="profileLabel('NEXT_OF_KIN_RELATIONSHIPS', record.relationshipCode)"
                    />
                    <EmhareReviewField
                      label="Phone number"
                      :value="displayPhone(record.phoneNumber)"
                    />
                    <EmhareReviewField label="Email" :value="record.email" />
                    <EmhareReviewField label="Address" :value="record.address" />
                    <EmhareReviewField label="Primary contact" :value="yesOrNo(record.primary)" />
                  </dl>
                  <p v-if="!workspace.nextOfKin.length" class="p-5 text-sm text-muted">
                    No next-of-kin records supplied.
                  </p>
                </div>
              </section>

              <section
                v-if="workspace.employmentHistory.length"
                class="overflow-hidden rounded-xl border border-muted"
              >
                <header
                  class="flex items-center gap-3 border-b border-muted bg-elevated/40 px-5 py-4"
                >
                  <UIcon name="i-lucide-briefcase-business" class="size-5 text-primary" />
                  <div>
                    <h2 class="font-semibold text-highlighted">Employment history</h2>
                    <p class="text-sm text-muted">
                      Employment records included in this application.
                    </p>
                  </div>
                </header>
                <div class="divide-y divide-muted">
                  <dl
                    v-for="record in workspace.employmentHistory"
                    :key="record.id"
                    class="grid gap-x-6 gap-y-4 p-5 md:grid-cols-2"
                  >
                    <EmhareReviewField label="Employer" :value="record.employerName" />
                    <EmhareReviewField label="Position" :value="record.positionTitle" />
                    <EmhareReviewField
                      label="Started"
                      :value="formatReviewDate(record.startedOn)"
                    />
                    <EmhareReviewField
                      label="Ended"
                      :value="
                        record.current ? 'Current employment' : formatReviewDate(record.endedOn)
                      "
                    />
                    <EmhareReviewField
                      label="Responsibilities"
                      :value="record.responsibilities"
                      wide
                    />
                  </dl>
                </div>
              </section>

              <section
                v-if="workspace.sections.some((section) => section.code === 'PRIOR_UZ_STUDY')"
                class="overflow-hidden rounded-xl border border-muted"
              >
                <header
                  class="flex items-center gap-3 border-b border-muted bg-elevated/40 px-5 py-4"
                >
                  <UIcon name="i-lucide-landmark" class="size-5 text-primary" />
                  <div>
                    <h2 class="font-semibold text-highlighted">Previous UZ study</h2>
                  </div>
                </header>
                <dl
                  v-if="workspace.priorUzDeclaration?.previouslyStudiedAtUz"
                  class="grid gap-x-6 gap-y-4 p-5 md:grid-cols-2"
                >
                  <EmhareReviewField
                    label="Previous registration number"
                    :value="workspace.priorUzDeclaration.registrationNumber"
                  />
                  <EmhareReviewField
                    label="Enrolment started"
                    :value="formatReviewDate(workspace.priorUzDeclaration.enrolmentStartedOn)"
                  />
                  <EmhareReviewField
                    label="Enrolment ended"
                    :value="formatReviewDate(workspace.priorUzDeclaration.enrolmentEndedOn)"
                  />
                  <EmhareReviewField
                    label="Previous offer accepted"
                    :value="yesOrNo(workspace.priorUzDeclaration.previouslyAcceptedOffer)"
                  />
                  <EmhareReviewField
                    label="Previous place taken up"
                    :value="yesOrNo(workspace.priorUzDeclaration.previouslyTookUpPlace)"
                  />
                </dl>
                <p v-else-if="workspace.priorUzDeclaration" class="p-5 text-sm text-muted">
                  No previous UZ study declared.
                </p>
                <p v-else class="p-5 text-sm text-warning">
                  Prior UZ study declaration is incomplete.
                </p>
              </section>

              <section
                v-if="
                  workspace.sections.some((section) => section.code === 'PROFESSIONAL_ACHIEVEMENTS')
                "
                class="overflow-hidden rounded-xl border border-muted"
              >
                <header
                  class="flex items-center gap-3 border-b border-muted bg-elevated/40 px-5 py-4"
                >
                  <UIcon name="i-lucide-award" class="size-5 text-primary" />
                  <div>
                    <h2 class="font-semibold text-highlighted">Professional achievements</h2>
                  </div>
                </header>
                <div v-if="workspace.professionalAchievements.length" class="divide-y divide-muted">
                  <dl
                    v-for="achievement in workspace.professionalAchievements"
                    :key="achievement.id"
                    class="grid gap-x-6 gap-y-4 p-5 md:grid-cols-2"
                  >
                    <EmhareReviewField label="Type" :value="formatStatus(achievement.type)" />
                    <EmhareReviewField label="Title" :value="achievement.title" />
                    <EmhareReviewField label="Organisation" :value="achievement.organisation" />
                    <EmhareReviewField
                      label="Date"
                      :value="formatReviewDate(achievement.achievedOn)"
                    />
                    <EmhareReviewField label="Description" :value="achievement.description" wide />
                  </dl>
                </div>
                <p
                  v-else-if="workspace.professionalAchievementsDeclaredNone"
                  class="p-5 text-sm text-muted"
                >
                  No professional achievements declared.
                </p>
                <p v-else class="p-5 text-sm text-warning">
                  Professional achievements declaration is incomplete.
                </p>
              </section>

              <section
                v-if="workspace.referees.length"
                class="overflow-hidden rounded-xl border border-muted"
              >
                <header
                  class="flex items-center gap-3 border-b border-muted bg-elevated/40 px-5 py-4"
                >
                  <UIcon name="i-lucide-user-round-check" class="size-5 text-primary" />
                  <div>
                    <h2 class="font-semibold text-highlighted">Referees</h2>
                    <p class="text-sm text-muted">References supplied for this application.</p>
                  </div>
                </header>
                <div class="divide-y divide-muted">
                  <dl
                    v-for="record in workspace.referees"
                    :key="record.id"
                    class="grid gap-x-6 gap-y-4 p-5 md:grid-cols-2"
                  >
                    <EmhareReviewField
                      label="Full name"
                      :value="[record.title, record.fullName].filter(Boolean).join(' ')"
                    />
                    <EmhareReviewField label="Organisation" :value="record.organisation" />
                    <EmhareReviewField label="Position" :value="record.positionTitle" />
                    <EmhareReviewField
                      label="Verification status"
                      :value="formatStatus(record.verificationStatus)"
                    />
                    <EmhareReviewField label="Email" :value="record.email" />
                    <EmhareReviewField
                      label="Mobile number"
                      :value="displayPhone(record.phoneNumber)"
                    />
                    <EmhareReviewField
                      label="Work telephone"
                      :value="displayPhone(record.workPhoneNumber)"
                    />
                    <EmhareReviewField label="Postal address" :value="record.postalAddress" wide />
                  </dl>
                </div>
              </section>

              <section class="overflow-hidden rounded-xl border border-muted">
                <header
                  class="flex items-center gap-3 border-b border-muted bg-elevated/40 px-5 py-4"
                >
                  <UIcon name="i-lucide-graduation-cap" class="size-5 text-primary" />
                  <div>
                    <h2 class="font-semibold text-highlighted">Qualifications and results</h2>
                  </div>
                </header>
                <div class="divide-y divide-muted">
                  <article
                    v-for="sitting in workspace.qualifications"
                    :key="sitting.id"
                    class="p-5"
                  >
                    <div class="flex flex-wrap items-start justify-between gap-3">
                      <div>
                        <h3 class="font-semibold text-highlighted">
                          {{ formatStatus(sitting.awardTypeCode || sitting.level) }} ·
                          {{
                            sitting.qualificationName ??
                            sitting.examBody?.name ??
                            sitting.institutionName ??
                            "Qualification sitting"
                          }}
                        </h3>
                        <p class="mt-1 text-sm text-muted">
                          {{ sitting.yearWritten ?? "Year not supplied" }}
                          <template v-if="!entryLabel">
                            · Candidate {{ sitting.candidateNumber ?? "not supplied" }}</template
                          >
                        </p>
                      </div>
                      <EmhareStatusPill
                        :label="formatStatus(sitting.verificationStatus)"
                        :tone="
                          sitting.verificationStatus === 'VERIFIED'
                            ? 'success'
                            : sitting.verificationStatus === 'REJECTED'
                              ? 'error'
                              : 'warning'
                        "
                      />
                    </div>
                    <dl class="mt-4 grid gap-x-6 gap-y-4 md:grid-cols-2">
                      <EmhareReviewField
                        label="School or institution"
                        :value="sitting.institutionName"
                      />
                      <EmhareReviewField label="Country" :value="countryName(sitting.countryId)" />
                      <template v-if="entryLabel">
                        <EmhareReviewField label="Attendance" :value="attendancePeriod(sitting)" />
                        <EmhareReviewField
                          v-if="sitting.durationMonths"
                          label="Duration (months)"
                          :value="sitting.durationMonths"
                        />
                      </template>
                      <template v-else>
                        <EmhareReviewField label="Centre number" :value="sitting.centreNumber" />
                        <EmhareReviewField
                          label="Candidate number"
                          :value="sitting.candidateNumber"
                        />
                      </template>
                    </dl>
                    <div
                      v-if="!entryLabel || sitting.results.length"
                      class="mt-5 overflow-hidden rounded-lg border border-muted"
                    >
                      <div
                        class="grid grid-cols-[minmax(0,1fr)_5rem_6rem] gap-3 bg-elevated/60 px-4 py-2 text-xs font-semibold uppercase tracking-wide text-muted"
                      >
                        <span>Subject</span><span>Grade</span><span>Points</span>
                      </div>
                      <div
                        v-for="result in sitting.results"
                        :key="result.id"
                        class="grid grid-cols-[minmax(0,1fr)_5rem_6rem] gap-3 border-t border-muted px-4 py-3 text-sm"
                      >
                        <span class="font-medium text-highlighted"
                          >{{ result.subjectNameSnapshot
                          }}<span v-if="result.examBody" class="block text-xs text-muted"
                            >{{ result.examBody.name }} · {{ result.yearWritten }}</span
                          ><span
                            v-if="result.principalSubject && !entryLabel"
                            class="ml-2 text-xs text-primary"
                            >Principal</span
                          ></span
                        ><span>{{ result.grade }}</span
                        ><span>{{ result.pointsExclusionReason ?? result.points ?? "—" }}</span>
                      </div>
                      <p
                        v-if="!sitting.results.length"
                        class="border-t border-muted px-4 py-3 text-sm text-muted"
                      >
                        No subject results supplied.
                      </p>
                    </div>
                  </article>
                  <p v-if="!workspace.qualifications.length" class="p-5 text-sm text-muted">
                    No qualification sittings supplied.
                  </p>
                </div>
              </section>

              <section class="overflow-hidden rounded-xl border border-muted">
                <header
                  class="flex items-center gap-3 border-b border-muted bg-elevated/40 px-5 py-4"
                >
                  <UIcon name="i-lucide-list-ordered" class="size-5 text-primary" />
                  <div>
                    <h2 class="font-semibold text-highlighted">Programme choices</h2>
                  </div>
                </header>
                <ol class="divide-y divide-muted">
                  <li
                    v-for="choice in workspace.application.programmeChoices"
                    :key="choice.id"
                    class="flex items-start gap-4 p-5"
                  >
                    <UBadge :label="String(choice.choiceRank)" color="primary" />
                    <div>
                      <h3 class="font-semibold text-highlighted">
                        {{ choice.programmeCode }} · {{ choice.programmeName }}
                      </h3>
                      <p class="mt-1 text-sm text-muted">
                        {{ choice.awardName }} · {{ choice.owningAcademicUnitName
                        }}{{
                          choice.programmeVersionCode
                            ? ` · Curriculum ${choice.programmeVersionCode}`
                            : ""
                        }}
                      </p>
                    </div>
                  </li>
                  <li
                    v-if="!workspace.application.programmeChoices.length"
                    class="p-5 text-sm text-muted"
                  >
                    No programme choices supplied.
                  </li>
                </ol>
              </section>

              <section class="overflow-hidden rounded-xl border border-muted">
                <header
                  class="flex items-center gap-3 border-b border-muted bg-elevated/40 px-5 py-4"
                >
                  <UIcon name="i-lucide-folder-check" class="size-5 text-primary" />
                  <div>
                    <h2 class="font-semibold text-highlighted">Supporting documents</h2>
                    <p class="text-sm text-muted">
                      Review every uploaded file before accepting the declaration.
                    </p>
                  </div>
                </header>
                <div class="divide-y divide-muted">
                  <div
                    v-for="requirement in reviewDocumentRequirements"
                    :key="`${requirement.requirementCode}:${requirement.qualificationSittingId ?? requirement.applicationDocumentId}`"
                    class="flex flex-wrap items-center justify-between gap-4 p-5"
                  >
                    <div>
                      <h3 class="font-medium text-highlighted">
                        {{ requirement.requirementName }}
                        <span v-if="requirement.required" class="text-error">*</span>
                      </h3>
                      <p class="mt-1 text-sm text-muted">
                        {{ requirement.fileName ?? "No file uploaded"
                        }}<template v-if="requirement.mimeType">
                          · {{ requirement.mimeType }}</template
                        >
                      </p>
                      <p v-if="requirement.rejectionReason" class="mt-1 text-sm text-error">
                        {{ requirement.rejectionReason }}
                      </p>
                    </div>
                    <div class="flex items-center gap-2">
                      <EmhareStatusPill
                        :label="formatStatus(requirement.state)"
                        :tone="
                          requirement.state === 'VERIFIED'
                            ? 'success'
                            : requirement.state === 'PENDING'
                              ? 'warning'
                              : 'error'
                        "
                      />
                      <UButton
                        v-if="requirement.documentId"
                        :aria-label="`Preview ${requirement.requirementName}`"
                        label="Preview"
                        icon="i-lucide-eye"
                        color="neutral"
                        variant="outline"
                        :loading="loadingReviewDocumentId === requirement.documentId"
                        @click="previewApplicationDocument(requirement)"
                      />
                    </div>
                  </div>
                  <p v-if="!workspace.documents.requirements.length" class="p-5 text-sm text-muted">
                    No documents listed.
                  </p>
                </div>

                <div
                  v-if="selectedReviewDocument"
                  id="application-document-preview"
                  class="border-t border-muted bg-elevated/20"
                >
                  <div
                    class="flex flex-wrap items-center justify-between gap-3 border-b border-muted px-5 py-3"
                  >
                    <div>
                      <p class="font-medium text-highlighted">
                        {{ selectedReviewDocument.requirementName }}
                      </p>
                      <p class="text-sm text-muted">{{ selectedReviewDocument.fileName }}</p>
                    </div>
                    <div class="flex items-center gap-2">
                      <UButton
                        v-if="reviewDocumentDownload"
                        label="Download"
                        icon="i-lucide-download"
                        color="neutral"
                        variant="outline"
                        @click="downloadReviewDocument"
                      /><UButton
                        aria-label="Close document preview"
                        icon="i-lucide-x"
                        color="neutral"
                        variant="ghost"
                        @click="closeApplicationDocumentPreview"
                      />
                    </div>
                  </div>
                  <UAlert
                    v-if="reviewDocumentError"
                    class="m-5"
                    color="error"
                    variant="soft"
                    title="Preview unavailable"
                    :description="reviewDocumentError"
                  />
                  <img
                    v-else-if="reviewDocumentDownload && reviewDocumentIsImage"
                    :src="reviewDocumentDownload.downloadUrl"
                    :alt="selectedReviewDocument.requirementName"
                    class="h-[32rem] w-full object-contain p-4"
                  />
                  <iframe
                    v-else-if="reviewDocumentDownload && reviewDocumentIsPdf"
                    :src="reviewDocumentDownload.downloadUrl"
                    :title="`${selectedReviewDocument.requirementName} preview`"
                    class="h-[32rem] w-full border-0 bg-white"
                  />
                  <div
                    v-else-if="reviewDocumentDownload"
                    class="flex min-h-48 items-center justify-center p-8 text-center"
                  >
                    <div>
                      <UIcon name="i-lucide-file-down" class="mx-auto size-8 text-primary" />
                      <p class="mt-3 font-medium text-highlighted">
                        Inline preview is unavailable for this file type
                      </p>
                      <UButton
                        class="mt-4"
                        label="Download document"
                        icon="i-lucide-download"
                        @click="downloadReviewDocument"
                      />
                    </div>
                  </div>
                </div>
              </section>

              <section class="overflow-hidden rounded-xl border border-muted">
                <header
                  class="flex items-center gap-3 border-b border-muted bg-elevated/40 px-5 py-4"
                >
                  <UIcon name="i-lucide-receipt-text" class="size-5 text-primary" />
                  <div>
                    <h2 class="font-semibold text-highlighted">Application fee</h2>
                  </div>
                </header>
                <dl class="grid gap-x-6 gap-y-5 p-5 md:grid-cols-2">
                  <EmhareReviewField
                    label="Fee required"
                    :value="yesOrNo(workspace.application.paymentRequired)"
                  />
                  <EmhareReviewField
                    label="Clearance status"
                    :value="formatStatus(workspace.application.paymentClearanceStatus)"
                  />
                  <EmhareReviewField
                    label="Paid at"
                    :value="formatReviewDate(workspace.application.payment?.paidAt)"
                  />
                  <EmhareReviewField
                    v-if="workspace.application.paymentWaiverReason"
                    label="Waiver reason"
                    :value="workspace.application.paymentWaiverReason"
                    wide
                  />
                </dl>
                <div v-if="paymentProofDocuments.length" class="border-t border-muted px-5 py-4">
                  <p class="text-xs font-medium uppercase tracking-wide text-muted">
                    Proof of payment
                  </p>
                  <div class="mt-3 space-y-2">
                    <UPagination
                      v-if="paymentProofTotal > 25"
                      :total="paymentProofTotal"
                      :items-per-page="25"
                      :page="paymentProofPage"
                      @update:page="changeProofPage"
                    />
                    <div
                      v-for="document in paymentProofDocuments"
                      :key="document.id"
                      class="flex flex-wrap items-center justify-between gap-3 rounded-lg border border-muted px-4 py-3"
                    >
                      <div>
                        <p class="font-medium text-highlighted">{{ document.originalFileName }}</p>
                        <p class="text-sm text-muted">
                          Uploaded {{ formatReviewDate(document.uploadedAt) }}
                        </p>
                      </div>
                      <EmhareStatusPill
                        :label="formatStatus(document.verificationStatus)"
                        :tone="
                          document.verificationStatus === 'VERIFIED'
                            ? 'success'
                            : document.verificationStatus === 'REJECTED'
                              ? 'error'
                              : 'warning'
                        "
                      />
                    </div>
                  </div>
                </div>
              </section>

              <div class="rounded-lg border border-muted p-4">
                <h2 class="font-semibold">Declaration</h2>
                <p class="mt-2 text-sm text-muted">
                  I declare that the information and evidence supplied are complete and accurate. I
                  understand that material misrepresentation may invalidate the application or any
                  resulting offer.
                </p>
                <div class="mt-4">
                  <EmhareStatusPill
                    v-if="workspace.declarationAcceptedAt"
                    label="Declaration accepted"
                    tone="success"
                  />
                  <label
                    v-else-if="isDraft && entryLabel"
                    class="flex items-center gap-2 text-sm font-medium"
                  >
                    <input
                      type="checkbox"
                      class="size-4 accent-uzazure-800"
                      v-model="declarationChecked"
                      :disabled="working"
                    />
                    I accept the declaration
                  </label>
                  <UButton
                    v-else-if="isDraft"
                    label="Accept declaration"
                    icon="i-lucide-signature"
                    @click="acceptDeclaration"
                  />
                  <p
                    v-if="
                      declarationAttempted &&
                      !declarationChecked &&
                      !workspace.declarationAcceptedAt
                    "
                    role="alert"
                    class="mt-2 text-sm text-error"
                  >
                    Accept the declaration before submitting.
                  </p>
                </div>
              </div>
              <div class="flex justify-end">
                <UButton
                  v-if="isDraft && (!study || study.eligible)"
                  label="Submit application"
                  icon="i-lucide-send"
                  color="primary"
                  variant="solid"
                  size="lg"
                  :loading="working"
                  :disabled="working"
                  @click="submitApplication"
                />
              </div>
            </div>

            <EmhareFeedbackState
              v-else
              state="empty"
              title="Section unavailable"
              description="This section is unavailable. Please contact Admissions."
            />
          </div>

          <footer
            class="sticky bottom-0 z-10 flex flex-wrap items-center gap-3 border-t border-default bg-default px-6 py-4 sm:px-8"
          >
            <UButton
              v-if="previousWorkspaceSection"
              label="Back"
              icon="i-lucide-arrow-left"
              color="neutral"
              variant="ghost"
              class="min-h-11"
              :disabled="sectionBusy"
              @click="activatePreviousSection"
            />
            <span class="mr-auto text-sm text-muted" role="status">{{
              sectionHasChanges && isDraft ? "Unsaved changes" : ""
            }}</span>
            <UButton
              v-if="isDraft && (sectionHasChanges || editingId || optionalQualificationDraft)"
              label="Cancel"
              color="neutral"
              variant="ghost"
              class="min-h-11"
              :disabled="sectionBusy"
              @click="cancelSectionChanges"
            />
            <div
              class="ml-auto flex flex-wrap items-center justify-end gap-2"
              :class="{ 'w-full sm:w-auto': canAddQualification }"
            >
              <UButton
                v-if="sectionCanSave"
                label="Save"
                icon="i-lucide-save"
                color="neutral"
                variant="outline"
                class="min-h-11"
                :loading="sectionBusy"
                :disabled="sectionSaveDisabled"
                @click="saveDraft"
              />
              <UButton
                v-if="canAddQualification"
                label="Save and add another"
                icon="i-lucide-plus"
                variant="outline"
                class="order-last min-h-11 w-full justify-center sm:order-none sm:w-auto"
                :disabled="sectionBusy || sectionSaveDisabled"
                @click="saveAndAddQualification"
              />
              <UButton
                v-if="nextWorkspaceSection"
                :label="sectionCanSave && sectionHasChanges ? 'Save and next' : 'Next'"
                color="primary"
                variant="solid"
                trailing-icon="i-lucide-arrow-right"
                class="min-h-11"
                :disabled="sectionBusy"
                @click="activateNextSection"
              />
            </div>
          </footer>
        </section>
      </div>
    </main>
  </div>
</template>

<style scoped>
.applicant-workspace :deep(button[role="switch"]) {
  position: relative;
  min-height: 0;
  min-width: 0;
  margin-block: 0.75rem;
}
.applicant-workspace :deep(button[role="switch"]::after) {
  content: "";
  position: absolute;
  inset: -0.75rem -0.25rem;
}
.applicant-workspace :deep(input:not([type="checkbox"]):not([type="file"])),
.applicant-workspace :deep(button[role="combobox"]),
.applicant-workspace :deep(button[aria-haspopup="listbox"]) {
  min-height: 2.75rem;
}
@media (max-width: 639px) {
  .applicant-workspace :deep(input),
  .applicant-workspace :deep(textarea) {
    font-size: 1rem;
  }
}
</style>
