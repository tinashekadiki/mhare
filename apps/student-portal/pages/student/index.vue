<script setup lang="ts">
import { displayPhone, validOptionalPhone } from "@emhare/portal-shell/utils/phone-number";
import EmhareRemoteSelect from "@emhare/portal-shell/components/forms/EmhareRemoteSelect.vue";

definePageMeta({ public: false });

import type { TableColumn } from "@nuxt/ui";
import Swal from "sweetalert2";
import { registrationCatalogueUrl } from "@emhare/portal-shell/utils/registration-catalogue";
import type {
  AcademicPeriodSummary,
  RegistrationCatalogue,
} from "@emhare/portal-shell/types/academic";
import type {
  RegisteredModuleSummary,
  RegistrationAccessSummary,
  RegistrationSummary,
  StudentIdentityCardSummary,
  StudentProgrammeEnrolmentSummary,
  StudentWorkspaceSummary,
} from "@emhare/portal-shell/types/student-records";
import type {
  OfficialDocumentDownload,
  UploadedDocumentSummary,
} from "@emhare/portal-shell/types/documents";

const auth = useEmhareAuth();
const api = useEmhareApi();
const toast = useToast();
const { confirmAction, showError } = useEmhareConfirm();
const { semesterItems, studyPeriodLabel, toProgrammePeriodNumber, yearOfStudyItems } =
  useProgrammeStudyPeriod();

const activeSection = ref("OVERVIEW");
const loading = ref(true);
const loadError = ref("");
const workspace = ref<StudentWorkspaceSummary | null>(null);
type RegistrationPeriod = Pick<
  RegistrationSummary,
  "programmeEnrolmentId" | "academicPeriodId" | "programmePeriodNumber" | "status"
>;
type RegistrationPage = {
  items: RegistrationSummary[];
  totalElements: number;
  counts: Record<string, number>;
  context: {
    periods: RegistrationPeriod[];
    latestConfirmed: RegistrationSummary | null;
    confirmedCredits: number;
  } | null;
};
const registrations = ref<RegistrationSummary[]>([]);
const registrationTotal = ref(0);
const previousPeriods = ref<RegistrationPeriod[]>([]);
const previousConfirmed = ref<RegistrationSummary | null>(null);
const previousCredits = ref(0);
const previousCount = ref(0);
const registeredPeriods = computed(() => [...registrations.value, ...previousPeriods.value]);
const confirmedOnPage = computed(() =>
  registrations.value.filter((item) => item.status === "CONFIRMED"),
);
const visibleCredits = computed(() =>
  confirmedOnPage.value.reduce((total, item) => total + Number(item.totalCredits), 0),
);

function registrationPage(page: number, size: number, query: Record<string, string>) {
  const params = new URLSearchParams({ page: String(page), size: String(size), ...query });
  return api.request<RegistrationPage>(`/api/student-records/registrations/mine?${params}`);
}

async function loadRegistrations() {
  const result = await registrationPage(0, 25, { includeContext: "true" });
  registrations.value = result.items;
  registrationTotal.value = result.totalElements;
  const firstPagePeriods = new Set(result.items.map((row) => row.academicPeriodId));
  previousPeriods.value = result.context!.periods.filter(
    (row) => !firstPagePeriods.has(row.academicPeriodId),
  );
  previousConfirmed.value = result.context!.latestConfirmed;
  previousCredits.value = Number(result.context!.confirmedCredits) - visibleCredits.value;
  previousCount.value = (result.counts.CONFIRMED ?? 0) - confirmedOnPage.value.length;
}
const identityCards = ref<StudentIdentityCardSummary[]>([]);
const portraitDocuments = ref<UploadedDocumentSummary[]>([]);
const registrationDrawerOpen = ref(false);
const profileDrawerOpen = ref(false);
const registrationDetailsOpen = ref(false);
const selectedRegistration = ref<RegistrationSummary | null>(null);
const registrationCatalogue = ref<RegistrationCatalogue | null>(null);
const registrationAccess = ref<RegistrationAccessSummary | null>(null);
const loadingCatalogue = ref(false);
const savingRegistration = ref(false);
const savingProfile = ref(false);
const identityCardWorking = ref(false);
const portraitFile = ref<File | null>(null);
const submittingRegistrationId = ref<string | null>(null);
const refreshingClearanceId = ref<string | null>(null);
const registrationFormError = ref("");
const catalogueRequestSequence = ref(0);

const registrationForm = reactive({
  programmeEnrolmentId: "",
  academicPeriodId: "",
  yearOfStudy: 1,
  semesterNumber: 1,
  selectedElectiveCurriculumModuleIds: [] as string[],
});

const profileForm = reactive({
  primaryPhone: "",
  postalAddress: "",
  residentialAddress: "",
  emergencyContactName: "",
  emergencyContactRelationship: "",
  emergencyContactPhone: "",
  emergencyContactEmail: "",
  nextOfKinName: "",
  nextOfKinRelationship: "",
  nextOfKinPhone: "",
  nextOfKinEmail: "",
  nextOfKinAddress: "",
  medicalInformation: "",
});

const sectionItems = [
  { label: "Overview", value: "OVERVIEW", icon: "i-lucide-layout-dashboard" },
  { label: "My profile", value: "PROFILE", icon: "i-lucide-contact-round" },
  { label: "My ID card", value: "IDENTITY_CARD", icon: "i-lucide-id-card" },
  { label: "Registrations", value: "REGISTRATIONS", icon: "i-lucide-clipboard-check" },
  { label: "Payment methods", value: "PAYMENT_METHODS", icon: "i-lucide-credit-card" },
  { label: "My Modules", value: "MODULES", icon: "i-lucide-book-open-check" },
];

const enrolmentColumns: TableColumn<StudentProgrammeEnrolmentSummary>[] = [
  { accessorKey: "programmeCode", header: "Programme" },
  { accessorKey: "programmeName", header: "Programme name" },
  { accessorKey: "commencementDate", header: "Commenced" },
  { accessorKey: "status", header: "Status" },
];

const registrationColumns: TableColumn<RegistrationSummary>[] = [
  { accessorKey: "academicPeriodName", header: "Academic period" },
  { accessorKey: "programmeCode", header: "Programme" },
  { accessorKey: "programmePeriodNumber", header: "Study stage" },
  { accessorKey: "totalCredits", header: "Credits" },
  { accessorKey: "status", header: "Status" },
  { id: "actions", header: "Actions" },
];

const moduleColumns: TableColumn<RegisteredModuleSummary>[] = [
  { accessorKey: "moduleCode", header: "Module code" },
  { accessorKey: "moduleName", header: "Module" },
  { accessorKey: "curriculumModuleType", header: "Requirement" },
  { accessorKey: "creditValue", header: "Credits" },
  { accessorKey: "minimumMarkRequired", header: "Pass mark" },
];

const activeEnrolmentCount = computed(() => workspace.value?.activeProgrammeEnrolmentCount ?? 0);
const selectedEnrolment = ref<StudentProgrammeEnrolmentSummary | null>(null);
function enrolmentPage(page: number, size: number, query: Record<string, string>) {
  const params = new URLSearchParams({ page: String(page), size: String(size), ...query });
  return api.request<{ items: StudentProgrammeEnrolmentSummary[]; totalElements: number }>(
    `/api/student-records/me/registers/programmeEnrolments?${params}`,
  );
}
const academicSetup = useAcademicSetup();
const academicOverview = academicSetup.overview;
const selectedProgramme = computed(
  () =>
    academicOverview.value?.programmes.find(
      (programme) => programme.id === selectedEnrolment.value?.programmeId,
    ) ?? null,
);
const yearOfStudyOptions = computed(() =>
  yearOfStudyItems(selectedProgramme.value?.maximumDurationPeriods ?? 2),
);
function enrolmentLabel(enrolment: StudentProgrammeEnrolmentSummary) {
  return `${enrolment.programmeCode} · ${enrolment.programmeName} · ${formatDate(enrolment.commencementDate)}`;
}
const openAcademicPeriods = computed(() =>
  (academicOverview.value?.academicPeriods ?? [])
    .filter((period) => period.status === "OPEN")
    .sort((left, right) => left.startDate.localeCompare(right.startDate)),
);
const availableAcademicPeriods = computed(() => {
  return availableAcademicPeriodsFor(registrationForm.programmeEnrolmentId);
});
function availableAcademicPeriodsFor(programmeEnrolmentId?: string) {
  const registeredPeriodIds = new Set(
    registeredPeriods.value
      .filter(
        (registration) =>
          registration.programmeEnrolmentId === programmeEnrolmentId &&
          registration.status !== "CANCELLED",
      )
      .map((registration) => registration.academicPeriodId),
  );
  return openAcademicPeriods.value.filter((period) => !registeredPeriodIds.has(period.id));
}
const excludedPeriods = computed(() =>
  registeredPeriods.value
    .filter(
      (row) =>
        row.programmeEnrolmentId === registrationForm.programmeEnrolmentId &&
        row.status !== "CANCELLED",
    )
    .map((row) => row.academicPeriodId)
    .join(","),
);
const academicPeriodItems = computed(() =>
  availableAcademicPeriods.value.map((period) => ({
    label: `${period.code} · ${period.name}`,
    value: period.id,
    description: `${formatDate(period.startDate)} – ${formatDate(period.endDate)}`,
  })),
);
const programmePeriodNumber = computed(() =>
  toProgrammePeriodNumber(registrationForm.yearOfStudy, registrationForm.semesterNumber),
);
const compulsoryModules = computed(
  () =>
    registrationCatalogue.value?.modules.filter((module) => module.moduleType === "COMPULSORY") ??
    [],
);
const electiveModules = computed(
  () =>
    registrationCatalogue.value?.modules.filter((module) => module.moduleType !== "COMPULSORY") ??
    [],
);
const electiveItems = computed(() =>
  electiveModules.value.map((module) => ({
    label: `${module.moduleCode} · ${module.moduleName}`,
    value: module.curriculumModuleId,
    description: `${Number(module.creditValue).toFixed(2)} credits · ${module.moduleType.toLowerCase()}`,
  })),
);
const registrationFormReady = computed(() =>
  Boolean(
    registrationForm.programmeEnrolmentId &&
    registrationForm.academicPeriodId &&
    registrationCatalogue.value &&
    registrationCatalogue.value.modules.length &&
    registrationAccess.value?.allowed &&
    !loadingCatalogue.value,
  ),
);
const registrationStartGuidance = computed(() => {
  const instructions: string[] = [];
  if (!activeEnrolmentCount.value)
    instructions.push("Registry must activate your programme enrolment before you can register.");
  if (!availableAcademicPeriods.value.length)
    instructions.push(
      openAcademicPeriods.value.length
        ? "You already have a registration for every open academic period."
        : "Registry must open an academic period for student registration.",
    );
  return instructions;
});
const registrationFormGuidance = computed(() => {
  const instructions: string[] = [];
  if (!registrationForm.programmeEnrolmentId)
    instructions.push("Select your active programme enrolment.");
  if (!registrationForm.academicPeriodId) instructions.push("Select an open academic period.");
  if (loadingCatalogue.value)
    instructions.push("Wait for the curriculum Module catalogue to finish loading.");
  else if (!registrationCatalogue.value?.modules.length)
    instructions.push(
      "Registry must attach active Modules to the applicable approved curriculum version.",
    );
  if (registrationAccess.value && !registrationAccess.value.allowed)
    instructions.push(registrationAccess.value.explanation);
  return instructions;
});
const latestConfirmedRegistration = computed(
  () => confirmedOnPage.value[0] ?? previousConfirmed.value,
);
const currentModules = computed(() => latestConfirmedRegistration.value?.modules ?? []);
const totalConfirmedCredits = computed(() => visibleCredits.value + previousCredits.value);
const currentIdentityCard = computed(() =>
  identityCards.value.find((card) => ["REQUESTED", "GENERATING", "ISSUED"].includes(card.status)),
);
const latestIdentityCard = computed(() => identityCards.value[0] ?? null);
const verifiedPortrait = computed(() =>
  portraitDocuments.value.find(
    (document) =>
      document.documentTypeCode === "STUDENT_PHOTO" && document.verificationStatus === "VERIFIED",
  ),
);
const pendingPortrait = computed(() =>
  portraitDocuments.value.find(
    (document) =>
      document.documentTypeCode === "STUDENT_PHOTO" && document.verificationStatus === "PENDING",
  ),
);

onMounted(loadWorkspace);

watch(
  () => [
    registrationForm.programmeEnrolmentId,
    registrationForm.academicPeriodId,
    registrationForm.yearOfStudy,
    registrationForm.semesterNumber,
  ],
  () => {
    const timer = window.setTimeout(() => void loadRegistrationCatalogue(), 250);
    onWatcherCleanup(() => window.clearTimeout(timer));
  },
);

async function loadWorkspace() {
  loading.value = true;
  loadError.value = "";
  try {
    await auth.syncCoreUser();
    const [studentWorkspace] = await Promise.all([
      api.request<StudentWorkspaceSummary>("/api/student-records/me"),
      loadRegistrations(),
    ]);
    workspace.value = studentWorkspace;
    await academicSetup.ensureOverview({
      programmes: studentWorkspace.defaultProgrammeEnrolment
        ? [studentWorkspace.defaultProgrammeEnrolment.programmeId]
        : [],
      academicPeriods: {
        status: "OPEN",
        sort: "startDate",
        size: Math.min(100, registeredPeriods.value.length + 1),
      },
    });
    const [cards, portraits] = await Promise.all([
      api.request<StudentIdentityCardSummary[]>("/api/student-records/identity-cards/mine"),
      Promise.all(
        ["PENDING", "VERIFIED", "REJECTED"].map((status) =>
          api.request<{ items: UploadedDocumentSummary[] }>(
            `/api/documents/uploads?ownerType=STUDENT&ownerId=${encodeURIComponent(studentWorkspace.id)}&documentTypeCode=STUDENT_PHOTO&status=${status}&page=0&size=1`,
          ),
        ),
      ),
    ]);
    identityCards.value = cards;
    portraitDocuments.value = portraits.flatMap((page) => page.items);
  } catch (error) {
    loadError.value = api.errorMessage(error, "The student workspace could not be loaded.");
  } finally {
    loading.value = false;
  }
}

function capturePortraitFile(event: Event) {
  const input = event.target as HTMLInputElement;
  portraitFile.value = input.files?.[0] ?? null;
}

async function uploadPortrait() {
  if (!workspace.value || !portraitFile.value) return;
  identityCardWorking.value = true;
  try {
    const rejectedPortrait = portraitDocuments.value.find(
      (document) =>
        document.documentTypeCode === "STUDENT_PHOTO" && document.verificationStatus === "REJECTED",
    );
    const body = new FormData();
    body.append("ownerType", "STUDENT");
    body.append("ownerId", workspace.value.id);
    body.append("documentTypeCode", "STUDENT_PHOTO");
    if (rejectedPortrait) body.append("replacesDocumentId", rejectedPortrait.id);
    body.append("file", portraitFile.value);
    await api.request<UploadedDocumentSummary>("/api/documents/uploads", {
      method: "POST",
      body,
    });
    portraitFile.value = null;
    await loadWorkspace();
    await Swal.fire({
      icon: "success",
      title: "Portrait uploaded",
      text: "Documents staff must verify the portrait before it can be linked to your official card.",
      confirmButtonColor: "#005baa",
    });
  } catch (error) {
    await showError("Portrait could not be uploaded", api.errorMessage(error));
  } finally {
    identityCardWorking.value = false;
  }
}

async function linkVerifiedPortrait() {
  if (!workspace.value || !verifiedPortrait.value) return;
  identityCardWorking.value = true;
  try {
    workspace.value = await api.request<StudentWorkspaceSummary>("/api/student-records/me/photo", {
      method: "PUT",
      body: {
        photoDocumentId: verifiedPortrait.value.id,
        expectedVersion: workspace.value.version ?? 0,
      },
    });
    toast.add({
      title: "Verified portrait linked",
      description: "You can now request your official student identity card.",
      color: "success",
      icon: "i-lucide-user-round-check",
    });
  } catch (error) {
    await showError("Portrait could not be linked", api.errorMessage(error));
  } finally {
    identityCardWorking.value = false;
  }
}

async function requestIdentityCard() {
  if (!workspace.value || !workspace.value.photoDocumentId || currentIdentityCard.value) return;
  const confirmed = await confirmAction({
    title: "Request an official student identity card?",
    text: "A duplex PDF card will be generated from your verified portrait and current programme record.",
    confirmButtonText: "Request ID card",
    icon: "question",
  });
  if (!confirmed) return;
  identityCardWorking.value = true;
  try {
    const created = await api.request<StudentIdentityCardSummary>(
      "/api/student-records/identity-cards/mine",
      { method: "POST", body: { reason: "Student requested first or replacement issue." } },
    );
    identityCards.value = [created, ...identityCards.value];
    toast.add({
      title: "Identity card requested",
      description: "Documents and Reporting is generating the official PDF.",
      color: "success",
      icon: "i-lucide-id-card",
    });
  } catch (error) {
    await showError("Identity card could not be requested", api.errorMessage(error));
  } finally {
    identityCardWorking.value = false;
  }
}

async function downloadIdentityCard(card: StudentIdentityCardSummary) {
  if (!card.generatedDocumentId) return;
  identityCardWorking.value = true;
  try {
    const download = await api.request<OfficialDocumentDownload>(
      `/api/documents/${card.generatedDocumentId}/student-download?disposition=inline`,
    );
    window.open(download.downloadUrl, "_blank", "noopener,noreferrer");
  } catch (error) {
    await showError("Identity card could not be opened", api.errorMessage(error));
  } finally {
    identityCardWorking.value = false;
  }
}

async function reportIdentityCardUnavailable(card: StudentIdentityCardSummary) {
  const statusResult = await Swal.fire({
    icon: "warning",
    title: "Report card unavailable",
    input: "select",
    inputOptions: { LOST: "Lost", STOLEN: "Stolen" },
    inputPlaceholder: "Select what happened",
    showCancelButton: true,
    confirmButtonText: "Continue",
    confirmButtonColor: "#b42318",
    inputValidator: (value) => (!value ? "Select lost or stolen." : undefined),
  });
  if (!statusResult.isConfirmed || !statusResult.value) return;
  const reasonResult = await Swal.fire({
    icon: "warning",
    title: `Report card ${String(statusResult.value).toLowerCase()}`,
    input: "textarea",
    inputLabel: "What happened?",
    inputPlaceholder: "Record when and where the card became unavailable",
    showCancelButton: true,
    confirmButtonText: "Report and invalidate card",
    confirmButtonColor: "#b42318",
    inputValidator: (value) => (!value?.trim() ? "A reason is required." : undefined),
  });
  if (!reasonResult.isConfirmed || !reasonResult.value?.trim()) return;
  identityCardWorking.value = true;
  try {
    const updated = await api.request<StudentIdentityCardSummary>(
      `/api/student-records/identity-cards/mine/${card.id}/unavailable`,
      {
        method: "POST",
        body: { status: statusResult.value, reason: reasonResult.value.trim() },
      },
    );
    const index = identityCards.value.findIndex((item) => item.id === updated.id);
    if (index >= 0) identityCards.value.splice(index, 1, updated);
    await Swal.fire({
      icon: "success",
      title: "Card invalidated",
      text: "You may now request a replacement card with a new version number.",
      confirmButtonColor: "#005baa",
    });
  } catch (error) {
    await showError("Card could not be reported", api.errorMessage(error));
  } finally {
    identityCardWorking.value = false;
  }
}

function openProfileDrawer() {
  if (!workspace.value) return;
  Object.assign(profileForm, {
    primaryPhone: workspace.value.primaryPhone ?? "",
    postalAddress: workspace.value.postalAddress ?? "",
    residentialAddress: workspace.value.residentialAddress ?? "",
    emergencyContactName: workspace.value.emergencyContactName ?? "",
    emergencyContactRelationship: workspace.value.emergencyContactRelationship ?? "",
    emergencyContactPhone: workspace.value.emergencyContactPhone ?? "",
    emergencyContactEmail: workspace.value.emergencyContactEmail ?? "",
    nextOfKinName: workspace.value.nextOfKinName ?? "",
    nextOfKinRelationship: workspace.value.nextOfKinRelationship ?? "",
    nextOfKinPhone: workspace.value.nextOfKinPhone ?? "",
    nextOfKinEmail: workspace.value.nextOfKinEmail ?? "",
    nextOfKinAddress: workspace.value.nextOfKinAddress ?? "",
    medicalInformation: workspace.value.medicalInformation ?? "",
  });
  profileDrawerOpen.value = true;
}

async function saveProfile() {
  if (
    ![
      profileForm.primaryPhone,
      profileForm.emergencyContactPhone,
      profileForm.nextOfKinPhone,
    ].every(validOptionalPhone)
  )
    return;
  if (!workspace.value) return;
  savingProfile.value = true;
  try {
    workspace.value = await api.request<StudentWorkspaceSummary>(
      "/api/student-records/me/profile",
      {
        method: "PUT",
        body: { ...profileForm, expectedVersion: workspace.value.version ?? 0 },
      },
    );
    profileDrawerOpen.value = false;
    toast.add({
      title: "Student profile updated",
      description: "Your contact, emergency, next-of-kin, and wellbeing details were saved.",
      color: "success",
      icon: "i-lucide-badge-check",
    });
  } catch (error) {
    await showError("Profile could not be updated", api.errorMessage(error));
  } finally {
    savingProfile.value = false;
  }
}

function openRegistrationDrawer() {
  void selectEnrolment(workspace.value?.defaultProgrammeEnrolment);
  registrationDrawerOpen.value = true;
}
async function selectEnrolment(firstEnrolment?: StudentProgrammeEnrolmentSummary | null) {
  selectedEnrolment.value = firstEnrolment ?? null;
  const firstPeriod = currentOrNextOpenPeriod(availableAcademicPeriodsFor(firstEnrolment?.id));
  const nextPeriodNumber = nextProgrammePeriodNumber(firstEnrolment?.id);
  const nextStudyStage = fromInternalPeriod(nextPeriodNumber);
  Object.assign(registrationForm, {
    programmeEnrolmentId: firstEnrolment?.id ?? "",
    academicPeriodId: firstPeriod?.id ?? "",
    yearOfStudy: nextStudyStage.yearOfStudy,
    semesterNumber: nextStudyStage.semesterNumber,
    selectedElectiveCurriculumModuleIds: [],
  });
  registrationCatalogue.value = null;
  registrationAccess.value = null;
  registrationFormError.value = "";
  if (firstEnrolment && !selectedProgramme.value) {
    try {
      await academicSetup.ensureOverview({ programmes: [firstEnrolment.programmeId] });
    } catch (error) {
      registrationFormError.value = api.errorMessage(error);
    }
  }
}

function nextProgrammePeriodNumber(programmeEnrolmentId?: string) {
  const latestRegistration = registeredPeriods.value.find(
    (registration) =>
      registration.programmeEnrolmentId === programmeEnrolmentId &&
      registration.status !== "CANCELLED",
  );
  if (!latestRegistration) return 1;
  return latestRegistration.status === "CONFIRMED"
    ? latestRegistration.programmePeriodNumber + 1
    : latestRegistration.programmePeriodNumber;
}

function fromInternalPeriod(periodNumber: number) {
  return {
    yearOfStudy: Math.ceil(periodNumber / 2),
    semesterNumber: ((periodNumber - 1) % 2) + 1,
  };
}

async function loadRegistrationCatalogue() {
  const requestSequence = ++catalogueRequestSequence.value;
  registrationCatalogue.value = null;
  registrationAccess.value = null;
  registrationForm.selectedElectiveCurriculumModuleIds = [];
  registrationFormError.value = "";
  const enrolment = selectedEnrolment.value;
  if (!registrationDrawerOpen.value || !enrolment || !registrationForm.academicPeriodId) return;
  loadingCatalogue.value = true;
  try {
    const [loadedCatalogue, access] = await Promise.all([
      api.request<RegistrationCatalogue>(
        registrationCatalogueUrl(
          registrationForm.academicPeriodId,
          enrolment,
          programmePeriodNumber.value,
        ),
      ),
      api.request<RegistrationAccessSummary>(
        `/api/student-records/registrations/mine/access?programmeEnrolmentId=${encodeURIComponent(enrolment.id)}&academicPeriodId=${encodeURIComponent(registrationForm.academicPeriodId)}&programmePeriodNumber=${programmePeriodNumber.value}`,
      ),
    ]);
    if (requestSequence === catalogueRequestSequence.value) {
      registrationCatalogue.value = loadedCatalogue;
      registrationAccess.value = access;
    }
  } catch (error) {
    if (requestSequence === catalogueRequestSequence.value) {
      registrationFormError.value = api.errorMessage(
        error,
        "No approved curriculum is available for this programme and study stage.",
      );
    }
  } finally {
    if (requestSequence === catalogueRequestSequence.value) {
      loadingCatalogue.value = false;
    }
  }
}

async function createRegistration() {
  if (!registrationFormReady.value) return;
  savingRegistration.value = true;
  registrationFormError.value = "";
  try {
    const created = await api.request<RegistrationSummary>(
      "/api/student-records/registrations/mine",
      {
        method: "POST",
        body: {
          programmeEnrolmentId: registrationForm.programmeEnrolmentId,
          academicPeriodId: registrationForm.academicPeriodId,
          programmePeriodNumber: programmePeriodNumber.value,
          selectedElectiveCurriculumModuleIds: registrationForm.selectedElectiveCurriculumModuleIds,
        },
      },
    );
    registrationTotal.value++;
    registrations.value = [created, ...registrations.value];
    if (registrations.value.length > 25) await loadRegistrations();
    registrationDrawerOpen.value = false;
    activeSection.value = "REGISTRATIONS";
    toast.add({
      title: "Draft registration created",
      description: "Review the Modules, then complete registration for automatic approval.",
      color: "success",
      icon: "i-lucide-clipboard-check",
    });
  } catch (error) {
    registrationFormError.value = api.errorMessage(error, "Registration could not be created.");
  } finally {
    savingRegistration.value = false;
  }
}

async function submitRegistration(registration: RegistrationSummary) {
  if (submittingRegistrationId.value) return;
  const confirmed = await confirmAction({
    title: `Complete registration for ${registration.academicPeriodName}?`,
    text: "I confirm that my selected Modules are correct. Registration will be automatically approved when validation succeeds; no staff approval is needed.",
    confirmButtonText: "Accept declaration and complete",
    icon: "question",
  });
  if (!confirmed) return;
  submittingRegistrationId.value = registration.id;
  try {
    const updated = await api.request<RegistrationSummary>(
      `/api/student-records/registrations/mine/${registration.id}/complete`,
      {
        method: "POST",
        body: { expectedVersion: registration.version, declarationAccepted: true },
      },
    );
    await replaceRegistration(updated);
    toast.add({
      title: "Registration completed",
      description: "Your registration is automatically approved and your Modules are confirmed.",
      color: "success",
      icon: "i-lucide-send",
    });
  } catch (error) {
    await showError("Registration could not be completed", api.errorMessage(error));
  } finally {
    submittingRegistrationId.value = null;
  }
}

async function refreshFinancialClearance(registration: RegistrationSummary) {
  if (refreshingClearanceId.value) return;
  refreshingClearanceId.value = registration.id;
  try {
    const updated = await api.request<RegistrationSummary>(
      `/api/student-records/registrations/mine/${registration.id}/refresh-financial-clearance`,
      { method: "POST" },
    );
    await replaceRegistration(updated);
    toast.add({
      title: "Finance clearance requested",
      description:
        "Finance will evaluate your current USD account balance against the active policy.",
      color: "success",
      icon: "i-lucide-shield-check",
    });
  } catch (error) {
    await showError("Finance clearance could not be refreshed", api.errorMessage(error));
  } finally {
    refreshingClearanceId.value = null;
  }
}

function openRegistrationDetails(registration: RegistrationSummary) {
  selectedRegistration.value = registration;
  registrationDetailsOpen.value = true;
}

async function replaceRegistration(updated: RegistrationSummary) {
  const index = registrations.value.findIndex((registration) => registration.id === updated.id);
  if (index >= 0) registrations.value.splice(index, 1, updated);
  else await loadRegistrations();
  if (selectedRegistration.value?.id === updated.id) selectedRegistration.value = updated;
}

function currentOrNextOpenPeriod(periods: AcademicPeriodSummary[]) {
  const today = new Date().toISOString().slice(0, 10);
  return (
    periods.find((period) => period.startDate <= today && period.endDate >= today) ??
    periods.find((period) => period.startDate > today) ??
    periods[0]
  );
}

function statusTone(status: string) {
  if (status === "ACTIVE" || status === "CONFIRMED" || status === "ISSUED")
    return "success" as const;
  if (
    status === "DRAFT" ||
    status === "SUBMITTED" ||
    status === "ACADEMIC_APPROVED" ||
    status === "REQUESTED" ||
    status === "GENERATING"
  )
    return "info" as const;
  if (
    status === "REJECTED" ||
    status === "SUSPENDED" ||
    status === "WITHDRAWN" ||
    status === "LOST" ||
    status === "STOLEN" ||
    status === "FAILED" ||
    status === "CANCELLED"
  )
    return "error" as const;
  return "neutral" as const;
}

function formatDate(value?: string | null) {
  if (!value) return "Not captured";
  return new Intl.DateTimeFormat("en-ZW", { dateStyle: "medium" }).format(
    new Date(`${value}T00:00:00`),
  );
}
</script>

<template>
  <div data-emhare-workspace class="min-h-screen bg-emhare-canvas">
    <div id="emhare-route-content" class="contents">
      <header class="border-b border-emhare-border bg-white">
        <UContainer class="flex min-h-16 items-center justify-between gap-4">
          <EmhareProductBrand appearance="portal" />
          <div class="flex min-w-0 items-center gap-3">
            <div class="hidden min-w-0 text-right sm:block">
              <p class="truncate text-sm font-medium text-highlighted">
                {{ auth.displayName.value }}
              </p>
              <p class="text-xs text-muted">{{ workspace?.studentNumber ?? "Student account" }}</p>
            </div>
            <UButton
              label="Sign out"
              icon="i-lucide-log-out"
              color="neutral"
              variant="outline"
              @click="auth.logout"
            />
          </div>
        </UContainer>
      </header>

      <main>
        <UContainer class="space-y-5 py-5 sm:py-7">
          <EmharePageHeader
            title="Student workspace"
            description="Registration, approved Modules, and the institutional student record linked to your account."
            icon="i-lucide-graduation-cap"
            :badge="workspace?.studentNumber"
          >
            <template #actions>
              <UButton
                label="Admissions"
                to="/student/admissions"
                icon="i-lucide-graduation-cap"
                variant="outline"
              />
              <UButton
                label="Refresh"
                icon="i-lucide-refresh-cw"
                color="neutral"
                variant="outline"
                :loading="loading"
                @click="loadWorkspace"
              />
              <EmhareGuidedActionButton
                label="Start registration"
                icon="i-lucide-clipboard-plus"
                guidance-title="Registration is not open yet"
                :guidance-instructions="registrationStartGuidance"
                @click="openRegistrationDrawer"
              />
            </template>
          </EmharePageHeader>

          <EmhareFeedbackState
            v-if="loading"
            state="loading"
            title="Loading student workspace"
            description="Retrieving the governed student record and registrations."
          />
          <EmhareFeedbackState
            v-else-if="loadError"
            state="error"
            title="Student workspace unavailable"
            :description="loadError"
          >
            <UButton label="Try again" icon="i-lucide-refresh-cw" @click="loadWorkspace" />
          </EmhareFeedbackState>

          <template v-else-if="workspace">
            <UAlert
              v-if="!['ACTIVE', 'GRADUATED'].includes(workspace.status)"
              color="warning"
              variant="soft"
              icon="i-lucide-shield-alert"
              title="Student account is not active"
              :description="`Current status: ${workspace.status}. Registration remains unavailable until Registry completes activation.`"
            />

            <div class="grid gap-3 sm:grid-cols-2 xl:grid-cols-4">
              <EmhareKpiCard
                label="Student number"
                :value="workspace.studentNumber"
                hint="Institutional identifier"
                icon="i-lucide-id-card"
                tone="primary"
              />
              <EmhareKpiCard
                label="Active programmes"
                :value="activeEnrolmentCount"
                hint="Current programme enrolments"
                icon="i-lucide-graduation-cap"
                tone="success"
              />
              <EmhareKpiCard
                label="Confirmed registrations"
                :value="confirmedOnPage.length + previousCount"
                hint="Approved academic periods"
                icon="i-lucide-badge-check"
                tone="success"
              />
              <EmhareKpiCard
                label="Confirmed credits"
                :value="totalConfirmedCredits.toFixed(2)"
                hint="Across confirmed registrations"
                icon="i-lucide-sigma"
                tone="warning"
              />
            </div>

            <div class="emhare-panel overflow-x-auto p-1">
              <UTabs
                class="min-w-max"
                :ui="{ label: 'whitespace-nowrap', trigger: 'shrink-0' }"
                v-model="activeSection"
                :items="sectionItems"
                :content="false"
                value-key="value"
                color="primary"
                variant="pill"
              />
            </div>

            <section
              v-if="activeSection === 'OVERVIEW'"
              class="grid gap-5 xl:grid-cols-[0.8fr_1.2fr]"
            >
              <UCard>
                <template #header>
                  <div>
                    <h2 class="font-semibold text-highlighted">Student identity</h2>
                    <p class="text-sm text-muted">Read-only information governed by Registry.</p>
                  </div>
                </template>
                <EmhareDescriptionList
                  :items="[
                    {
                      label: 'Full name',
                      value: [workspace.firstName, workspace.middleNames, workspace.lastName]
                        .filter(Boolean)
                        .join(' '),
                    },
                    { label: 'Student number', value: workspace.studentNumber },
                    { label: 'Email', value: workspace.primaryEmail },
                    { label: 'Phone', value: displayPhone(workspace.primaryPhone) },
                    { label: 'Date of birth', value: formatDate(workspace.dateOfBirth) },
                    { label: 'Account status', value: workspace.status },
                  ]"
                />
              </UCard>

              <UCard :ui="{ body: 'p-0' }">
                <template #header>
                  <div>
                    <h2 class="font-semibold text-highlighted">Programme enrolments</h2>
                    <p class="text-sm text-muted">Current and historical programme assignments.</p>
                  </div>
                </template>
                <EmharePaginatedTable
                  :data="workspace.programmeEnrolments"
                  :load-page="enrolmentPage"
                  :total-records="workspace.programmeEnrolmentCount"
                  :columns="enrolmentColumns"
                >
                  <template #programmeCode-cell="{ row }"
                    ><span class="font-mono font-semibold text-primary">{{
                      row.original.programmeCode
                    }}</span></template
                  >
                  <template #commencementDate-cell="{ row }">{{
                    formatDate(row.original.commencementDate)
                  }}</template>
                  <template #status-cell="{ row }"
                    ><div class="flex flex-col items-start gap-1">
                      <EmhareStatusPill
                        :label="row.original.status"
                        :tone="statusTone(row.original.status)"
                      /><span
                        v-if="row.original.automaticallyConfirmed"
                        class="text-xs font-medium text-success"
                        >Automatically approved</span
                      >
                    </div></template
                  >
                  <template #empty
                    ><div class="py-10 text-center text-sm text-muted">
                      No programme enrolments are linked to this student.
                    </div></template
                  >
                </EmharePaginatedTable>
              </UCard>
            </section>

            <section v-else-if="activeSection === 'PROFILE'" class="grid gap-5 xl:grid-cols-2">
              <UCard>
                <template #header>
                  <div class="flex items-start justify-between gap-3">
                    <div>
                      <h2 class="font-semibold text-highlighted">Contact and addresses</h2>
                      <p class="text-sm text-muted">Keep Registry able to reach you.</p>
                    </div>
                    <UButton
                      label="Update profile"
                      icon="i-lucide-pencil-line"
                      color="primary"
                      variant="soft"
                      @click="openProfileDrawer"
                    />
                  </div>
                </template>
                <EmhareDescriptionList
                  :items="[
                    { label: 'Primary phone', value: displayPhone(workspace.primaryPhone) },
                    { label: 'Postal address', value: workspace.postalAddress },
                    { label: 'Residential address', value: workspace.residentialAddress },
                    { label: 'Student type', value: workspace.studentType ?? 'REGULAR' },
                    { label: 'Specialisation', value: workspace.currentSpecialisation },
                    { label: 'Expected graduation', value: workspace.expectedGraduationYear },
                  ]"
                />
              </UCard>

              <UCard>
                <template #header>
                  <div>
                    <h2 class="font-semibold text-highlighted">Emergency and wellbeing</h2>
                    <p class="text-sm text-muted">
                      Confidential operational information available to authorised staff.
                    </p>
                  </div>
                </template>
                <EmhareDescriptionList
                  :items="[
                    { label: 'Emergency contact', value: workspace.emergencyContactName },
                    { label: 'Relationship', value: workspace.emergencyContactRelationship },
                    {
                      label: 'Emergency phone',
                      value: displayPhone(workspace.emergencyContactPhone),
                    },
                    { label: 'Next of kin', value: workspace.nextOfKinName },
                    { label: 'Next-of-kin phone', value: displayPhone(workspace.nextOfKinPhone) },
                    { label: 'Medical information', value: workspace.medicalInformation },
                  ]"
                />
              </UCard>
            </section>

            <section
              v-else-if="activeSection === 'IDENTITY_CARD'"
              class="grid gap-5 xl:grid-cols-2"
            >
              <UCard>
                <template #header>
                  <div>
                    <p class="text-xs font-semibold uppercase tracking-wide text-primary">
                      Governed portrait
                    </p>
                    <h2 class="mt-1 font-semibold text-highlighted">Student card photograph</h2>
                    <p class="text-sm text-muted">
                      Upload a clear JPG or PNG portrait. Documents staff verify it before the card
                      can be issued.
                    </p>
                  </div>
                </template>
                <UAlert
                  v-if="workspace.photoDocumentId"
                  color="success"
                  variant="soft"
                  icon="i-lucide-user-round-check"
                  title="Verified portrait linked"
                  description="This governed portrait will be embedded in new card versions."
                />
                <UAlert
                  v-else-if="pendingPortrait"
                  color="warning"
                  variant="soft"
                  icon="i-lucide-clock-3"
                  title="Portrait awaiting verification"
                  :description="pendingPortrait.originalFileName"
                />
                <UAlert
                  v-else-if="verifiedPortrait"
                  color="info"
                  variant="soft"
                  icon="i-lucide-link"
                  title="Verified portrait ready to link"
                  :description="verifiedPortrait.originalFileName"
                />
                <div v-if="!workspace.photoDocumentId" class="mt-5 space-y-4">
                  <UButton
                    v-if="verifiedPortrait"
                    label="Link verified portrait"
                    icon="i-lucide-link"
                    :loading="identityCardWorking"
                    @click="linkVerifiedPortrait"
                  />
                  <template v-else-if="!pendingPortrait">
                    <UFormField
                      label="Portrait image"
                      description="JPG or PNG only. Use a recent front-facing photograph."
                      required
                    >
                      <input
                        type="file"
                        accept="image/jpeg,image/png"
                        class="block w-full rounded-md border border-muted bg-default px-3 py-2 text-sm"
                        @change="capturePortraitFile"
                      />
                    </UFormField>
                    <UButton
                      label="Upload portrait for verification"
                      icon="i-lucide-upload"
                      :disabled="!portraitFile"
                      :loading="identityCardWorking"
                      @click="uploadPortrait"
                    />
                  </template>
                </div>
              </UCard>

              <UCard>
                <template #header>
                  <div class="flex items-start justify-between gap-3">
                    <div>
                      <p class="text-xs font-semibold uppercase tracking-wide text-primary">
                        Official document
                      </p>
                      <h2 class="mt-1 font-semibold text-highlighted">My student identity card</h2>
                      <p class="text-sm text-muted">
                        Each issue is versioned, auditable, and generated by Documents and
                        Reporting.
                      </p>
                    </div>
                    <EmhareStatusPill
                      v-if="latestIdentityCard"
                      :label="latestIdentityCard.status"
                      :tone="statusTone(latestIdentityCard.status)"
                    />
                  </div>
                </template>

                <template v-if="latestIdentityCard">
                  <div class="rounded-xl bg-[#005b41] p-5 text-white shadow-sm">
                    <p class="text-xs font-semibold uppercase tracking-[0.16em] text-white/75">
                      University of Zimbabwe
                    </p>
                    <p class="mt-4 text-lg font-semibold">
                      {{ latestIdentityCard.cardholderName }}
                    </p>
                    <p class="mt-1 font-mono text-sm text-white/90">
                      {{ latestIdentityCard.studentNumber }}
                    </p>
                    <p class="mt-4 text-sm">{{ latestIdentityCard.programmeName }}</p>
                    <p class="mt-1 text-xs text-white/75">
                      {{ latestIdentityCard.academicUnitName }}
                    </p>
                    <div class="mt-5 flex items-end justify-between gap-3 text-xs text-white/75">
                      <span>{{ latestIdentityCard.cardNumber }}</span>
                      <span>Valid until {{ formatDate(latestIdentityCard.expiryDate) }}</span>
                    </div>
                  </div>
                  <p class="mt-4 text-sm text-muted">{{ latestIdentityCard.statusReason }}</p>
                  <div class="mt-5 flex flex-wrap gap-2">
                    <UButton
                      v-if="latestIdentityCard.status === 'ISSUED'"
                      label="Open official PDF"
                      icon="i-lucide-file-down"
                      :loading="identityCardWorking"
                      @click="downloadIdentityCard(latestIdentityCard)"
                    />
                    <UButton
                      v-if="latestIdentityCard.status === 'ISSUED'"
                      label="Report lost or stolen"
                      icon="i-lucide-shield-alert"
                      color="error"
                      variant="outline"
                      :loading="identityCardWorking"
                      @click="reportIdentityCardUnavailable(latestIdentityCard)"
                    />
                    <UButton
                      v-if="
                        ['LOST', 'STOLEN', 'EXPIRED', 'CANCELLED', 'FAILED'].includes(
                          latestIdentityCard.status,
                        )
                      "
                      label="Request replacement"
                      icon="i-lucide-refresh-cw"
                      :disabled="!workspace.photoDocumentId"
                      :loading="identityCardWorking"
                      @click="requestIdentityCard"
                    />
                  </div>
                </template>
                <EmhareFeedbackState
                  v-else
                  state="empty"
                  title="No student identity card yet"
                  description="Link a verified portrait, then request the first official card."
                />
                <UButton
                  v-if="!latestIdentityCard"
                  class="mt-5"
                  label="Request first ID card"
                  icon="i-lucide-id-card"
                  :disabled="!workspace.photoDocumentId"
                  :loading="identityCardWorking"
                  @click="requestIdentityCard"
                />
              </UCard>
            </section>

            <EmharePaymentMethods v-else-if="activeSection === 'PAYMENT_METHODS'" />
            <section v-else-if="activeSection === 'REGISTRATIONS'">
              <UCard :ui="{ body: 'p-0' }">
                <template #header>
                  <div class="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
                    <div>
                      <h2 class="font-semibold text-highlighted">Registration history</h2>
                      <p class="text-sm text-muted">
                        Complete your draft for automatic approval. Historical registration
                        decisions remain visible.
                      </p>
                    </div>
                    <EmhareGuidedActionButton
                      label="Start registration"
                      icon="i-lucide-clipboard-plus"
                      guidance-title="Registration is not open yet"
                      :guidance-instructions="registrationStartGuidance"
                      @click="openRegistrationDrawer"
                    />
                  </div>
                </template>
                <EmharePaginatedTable
                  :data="registrations"
                  :columns="registrationColumns"
                  :load-page="registrationPage"
                  :total-records="registrationTotal"
                  sticky
                >
                  <template #programmeCode-cell="{ row }"
                    ><span class="font-mono font-semibold text-primary">{{
                      row.original.programmeCode
                    }}</span></template
                  >
                  <template #programmePeriodNumber-cell="{ row }"
                    ><span class="whitespace-nowrap">{{
                      studyPeriodLabel(row.original.programmePeriodNumber)
                    }}</span></template
                  >
                  <template #totalCredits-cell="{ row }">{{
                    Number(row.original.totalCredits).toFixed(2)
                  }}</template>
                  <template #status-cell="{ row }"
                    ><EmhareStatusPill
                      :label="row.original.status"
                      :tone="statusTone(row.original.status)"
                  /></template>
                  <template #actions-cell="{ row }">
                    <div class="flex items-center justify-end gap-2">
                      <UButton
                        :aria-label="`View ${row.original.academicPeriodName} registration`"
                        icon="i-lucide-eye"
                        color="neutral"
                        variant="ghost"
                        @click="openRegistrationDetails(row.original)"
                      />
                      <UButton
                        v-if="
                          row.original.financialClearanceRequestSequence > 0 &&
                          ['DRAFT', 'SUBMITTED', 'ACADEMIC_APPROVED'].includes(row.original.status)
                        "
                        label="Refresh Finance clearance"
                        :aria-label="`Refresh Finance clearance for ${row.original.academicPeriodName}`"
                        icon="i-lucide-shield-check"
                        color="neutral"
                        variant="soft"
                        :loading="refreshingClearanceId === row.original.id"
                        @click="refreshFinancialClearance(row.original)"
                      />
                      <UButton
                        v-if="
                          ['DRAFT', 'SUBMITTED', 'ACADEMIC_APPROVED'].includes(row.original.status)
                        "
                        label="Complete registration"
                        :aria-label="`Complete ${row.original.academicPeriodName} registration`"
                        icon="i-lucide-send"
                        color="primary"
                        variant="soft"
                        :loading="submittingRegistrationId === row.original.id"
                        @click="submitRegistration(row.original)"
                      />
                    </div>
                  </template>
                  <template #empty
                    ><div class="py-12 text-center">
                      <UIcon name="i-lucide-clipboard-x" class="mx-auto size-8 text-muted" />
                      <p class="mt-3 font-medium text-highlighted">No registration history</p>
                      <p class="mt-1 text-sm text-muted">
                        Start registration when an academic period is open.
                      </p>
                    </div></template
                  >
                </EmharePaginatedTable>
              </UCard>
            </section>

            <section v-else>
              <UCard :ui="{ body: 'p-0' }">
                <template #header>
                  <div>
                    <h2 class="font-semibold text-highlighted">My confirmed Modules</h2>
                    <p class="text-sm text-muted">
                      {{
                        latestConfirmedRegistration
                          ? `${latestConfirmedRegistration.academicPeriodName} · ${studyPeriodLabel(latestConfirmedRegistration.programmePeriodNumber)}`
                          : "Modules appear as soon as you complete registration."
                      }}
                    </p>
                  </div>
                </template>
                <EmharePaginatedTable :data="currentModules" :columns="moduleColumns">
                  <template #moduleCode-cell="{ row }"
                    ><span class="font-mono font-semibold text-primary">{{
                      row.original.moduleCode
                    }}</span></template
                  >
                  <template #curriculumModuleType-cell="{ row }"
                    ><EmhareStatusPill
                      :label="row.original.curriculumModuleType"
                      :tone="
                        row.original.curriculumModuleType === 'COMPULSORY' ? 'info' : 'neutral'
                      "
                  /></template>
                  <template #creditValue-cell="{ row }">{{
                    Number(row.original.creditValue).toFixed(2)
                  }}</template>
                  <template #minimumMarkRequired-cell="{ row }">{{
                    row.original.minimumMarkRequired == null
                      ? "Institution rule"
                      : `${Number(row.original.minimumMarkRequired).toFixed(2)}%`
                  }}</template>
                  <template #empty
                    ><div class="py-12 text-center">
                      <UIcon name="i-lucide-book-dashed" class="mx-auto size-8 text-muted" />
                      <p class="mt-3 font-medium text-highlighted">No confirmed Modules</p>
                      <p class="mt-1 text-sm text-muted">
                        Review your Modules and complete registration to populate this register
                        automatically.
                      </p>
                    </div></template
                  >
                </EmharePaginatedTable>
              </UCard>
            </section>
          </template>
        </UContainer>
      </main>
    </div>

    <div
      id="emhare-main-workspace"
      class="pointer-events-none fixed inset-0 z-50"
      aria-live="polite"
    />
  </div>

  <EmhareRecordDrawer
    v-model:open="profileDrawerOpen"
    presentation="page"
    title="Update my student profile"
    description="Your official name, email, status, and student type remain governed by Registry."
    width="xl"
  >
    <template #body>
      <form id="student-profile-form" class="space-y-5" @submit.prevent="saveProfile">
        <div class="grid gap-4 sm:grid-cols-2">
          <EmhareFormField label="Primary phone" type="phone" v-model="profileForm.primaryPhone" />
          <UFormField label="Postal address"
            ><UInput v-model="profileForm.postalAddress" class="w-full"
          /></UFormField>
          <UFormField label="Residential address" class="sm:col-span-2"
            ><UInput v-model="profileForm.residentialAddress" class="w-full"
          /></UFormField>
        </div>

        <div class="border-t border-muted pt-5">
          <h3 class="font-semibold text-highlighted">Emergency contact</h3>
          <div class="mt-4 grid gap-4 sm:grid-cols-2">
            <UFormField label="Full name"
              ><UInput v-model="profileForm.emergencyContactName" class="w-full"
            /></UFormField>
            <UFormField label="Relationship"
              ><UInput v-model="profileForm.emergencyContactRelationship" class="w-full"
            /></UFormField>
            <EmhareFormField
              label="Phone"
              type="phone"
              v-model="profileForm.emergencyContactPhone"
            />
            <UFormField label="Email"
              ><UInput v-model="profileForm.emergencyContactEmail" type="email" class="w-full"
            /></UFormField>
          </div>
        </div>

        <div class="border-t border-muted pt-5">
          <h3 class="font-semibold text-highlighted">Next of kin</h3>
          <div class="mt-4 grid gap-4 sm:grid-cols-2">
            <UFormField label="Full name"
              ><UInput v-model="profileForm.nextOfKinName" class="w-full"
            /></UFormField>
            <UFormField label="Relationship"
              ><UInput v-model="profileForm.nextOfKinRelationship" class="w-full"
            /></UFormField>
            <EmhareFormField label="Phone" type="phone" v-model="profileForm.nextOfKinPhone" />
            <UFormField label="Email"
              ><UInput v-model="profileForm.nextOfKinEmail" type="email" class="w-full"
            /></UFormField>
            <UFormField label="Address" class="sm:col-span-2"
              ><UInput v-model="profileForm.nextOfKinAddress" class="w-full"
            /></UFormField>
          </div>
        </div>

        <UFormField
          label="Medical information"
          description="Capture only information the institution needs for your safety and support."
        >
          <UTextarea v-model="profileForm.medicalInformation" :rows="4" class="w-full" />
        </UFormField>
      </form>
    </template>
    <template #footer>
      <div class="flex justify-end gap-3">
        <UButton
          label="Cancel"
          color="neutral"
          variant="outline"
          @click="profileDrawerOpen = false"
        />
        <UButton
          label="Save profile"
          icon="i-lucide-save"
          type="submit"
          form="student-profile-form"
          :loading="savingProfile"
        />
      </div>
    </template>
  </EmhareRecordDrawer>

  <EmhareRecordDrawer
    v-model:open="registrationDrawerOpen"
    title="Start academic registration"
    description="Select the academic period and study stage. Compulsory Modules are included automatically."
    width="xl"
  >
    <template #body>
      <form id="student-registration-form" class="space-y-5" @submit.prevent="createRegistration">
        <EmhareErrorSummary
          :errors="registrationFormError ? [registrationFormError] : []"
          title="Registration cannot continue"
        />

        <div class="grid gap-4 sm:grid-cols-2">
          <UFormField label="Programme enrolment" required class="sm:col-span-2">
            <EmhareRemoteSelect
              role="combobox"
              aria-label="Programme enrolment"
              v-model="registrationForm.programmeEnrolmentId"
              resource="/api/student-records/me/lookups/programmeEnrolments"
              :format-label="enrolmentLabel"
              @selected="selectEnrolment"
              class="w-full"
            />
          </UFormField>
          <UFormField label="Academic period" required class="sm:col-span-2">
            <EmhareRemoteSelect
              role="combobox"
              aria-label="Academic period"
              v-model="registrationForm.academicPeriodId"
              resource="academicPeriods"
              :params="{ status: 'OPEN', excludeIds: excludedPeriods }"
              :lookup="false"
              @selected="academicSetup.remember('academicPeriods', $event)"
              class="w-full"
            />
          </UFormField>
          <UFormField label="Year of study" required>
            <USelectMenu
              role="combobox"
              aria-label="Year of study"
              v-model="registrationForm.yearOfStudy"
              :items="yearOfStudyOptions"
              value-key="value"
              class="w-full"
            />
          </UFormField>
          <UFormField label="Semester" required>
            <USelect
              v-model="registrationForm.semesterNumber"
              :items="semesterItems"
              value-key="value"
              class="w-full"
            />
          </UFormField>
        </div>

        <EmhareFeedbackState
          v-if="loadingCatalogue"
          state="loading"
          title="Validating approved curriculum"
          description="Loading the Modules available for this study stage."
        />

        <template v-else-if="registrationCatalogue">
          <UAlert
            v-if="registrationAccess"
            :color="
              registrationAccess.allowed
                ? registrationAccess.registrationType === 'LATE'
                  ? 'warning'
                  : 'success'
                : 'error'
            "
            variant="soft"
            icon="i-lucide-calendar-check-2"
            :title="
              registrationAccess.allowed
                ? `${registrationAccess.registrationType === 'LATE' ? 'Late' : 'Normal'} registration access`
                : 'Registration window unavailable'
            "
            :description="registrationAccess.explanation"
          />
          <UAlert
            color="info"
            variant="soft"
            icon="i-lucide-calendar-range"
            :title="`${registrationCatalogue.academicPeriodCode} · ${registrationCatalogue.academicPeriodName}`"
            :description="`${studyPeriodLabel(registrationCatalogue.periodNumber)} · ${registrationCatalogue.programmeCode} · curriculum ${registrationCatalogue.programmeVersionCode}`"
          />

          <div>
            <h3 class="text-sm font-semibold text-highlighted">Compulsory Modules</h3>
            <p class="mt-1 text-xs text-muted">
              These Modules are governed by the approved curriculum and cannot be removed.
            </p>
            <div class="mt-3 space-y-2">
              <div
                v-for="module in compulsoryModules"
                :key="module.curriculumModuleId"
                class="flex items-start justify-between gap-4 rounded-md border border-muted bg-elevated/40 p-3"
              >
                <div>
                  <p class="text-sm font-medium text-highlighted">
                    <span class="font-mono text-primary">{{ module.moduleCode }}</span> ·
                    {{ module.moduleName }}
                  </p>
                  <p class="mt-1 text-xs text-muted">
                    {{ Number(module.creditValue).toFixed(2) }} credits
                  </p>
                </div>
                <EmhareStatusPill label="Included" tone="success" />
              </div>
            </div>
          </div>

          <div v-if="electiveItems.length">
            <UFormField
              label="Elective Modules"
              description="Select only the electives you intend to register."
            >
              <UCheckboxGroup
                v-model="registrationForm.selectedElectiveCurriculumModuleIds"
                :items="electiveItems"
                class="mt-2"
              />
            </UFormField>
          </div>
        </template>
      </form>
    </template>
    <template #footer>
      <div class="flex w-full items-center justify-end gap-3">
        <UButton
          label="Cancel"
          color="neutral"
          variant="ghost"
          :disabled="savingRegistration"
          @click="registrationDrawerOpen = false"
        />
        <EmhareGuidedActionButton
          type="submit"
          form="student-registration-form"
          label="Create draft registration"
          icon="i-lucide-clipboard-plus"
          :loading="savingRegistration"
          guidance-title="Registration details are incomplete"
          :guidance-instructions="registrationFormGuidance"
        />
      </div>
    </template>
  </EmhareRecordDrawer>

  <EmhareRecordDrawer
    v-model:open="registrationDetailsOpen"
    title="Registration details"
    description="Governed status, programme context, and registered Modules."
    width="xl"
  >
    <template #body>
      <template v-if="selectedRegistration">
        <EmhareDescriptionList
          :items="[
            { label: 'Academic period', value: selectedRegistration.academicPeriodName },
            {
              label: 'Study stage',
              value: studyPeriodLabel(selectedRegistration.programmePeriodNumber),
            },
            {
              label: 'Programme',
              value: `${selectedRegistration.programmeCode} · ${selectedRegistration.programmeName}`,
            },
            { label: 'Registration type', value: selectedRegistration.registrationType },
            { label: 'Status', value: selectedRegistration.status },
            { label: 'Total credits', value: Number(selectedRegistration.totalCredits).toFixed(2) },
            {
              label: 'Finance clearance requests',
              value: String(selectedRegistration.financialClearanceRequestSequence),
            },
            {
              label: 'Last Finance request',
              value: selectedRegistration.financialClearanceRequestedAt
                ? new Date(selectedRegistration.financialClearanceRequestedAt).toLocaleString()
                : 'Not required',
            },
          ]"
        />
        <UAlert
          color="neutral"
          variant="soft"
          icon="i-lucide-message-square-text"
          title="Latest status reason"
          :description="selectedRegistration.statusReason"
        />
        <div>
          <h3 class="mb-3 text-sm font-semibold text-highlighted">Registered Modules</h3>
          <EmharePaginatedTable :data="selectedRegistration.modules" :columns="moduleColumns">
            <template #moduleCode-cell="{ row }"
              ><span class="font-mono font-semibold text-primary">{{
                row.original.moduleCode
              }}</span></template
            >
            <template #creditValue-cell="{ row }">{{
              Number(row.original.creditValue).toFixed(2)
            }}</template>
            <template #minimumMarkRequired-cell="{ row }">{{
              row.original.minimumMarkRequired == null
                ? "Institution rule"
                : `${Number(row.original.minimumMarkRequired).toFixed(2)}%`
            }}</template>
          </EmharePaginatedTable>
        </div>
      </template>
    </template>
    <template #footer>
      <div class="flex w-full justify-end">
        <UButton
          label="Close"
          color="neutral"
          variant="outline"
          @click="registrationDetailsOpen = false"
        />
      </div>
    </template>
  </EmhareRecordDrawer>
</template>
