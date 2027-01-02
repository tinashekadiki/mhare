// Author: Tinashe K

import { splitQualificationSections } from "@emhare/portal-shell/utils/qualification-stage";
import type {
  ApplicationEntryType,
  AdmissionsApplicationSummary,
  ApplicationSectionOption,
  ApplicationStartOptions,
  ApplicationTypeOption,
} from "@emhare/portal-shell/types/admissions";

type ApplicationStartStepCode = "APPLICATION_ROUTE";

type StartAvailability = Pick<ApplicationStartOptions, "applicantCategories"> & { open: boolean };
/** Owns the authenticated application-start state machine and governed route selection. */
export function useApplicationStartJourney(applicationsPath = "/applications") {
  const auth = useEmhareAuth();
  const api = useEmhareApi();
  const { showError } = useEmhareConfirm();

  const startOptions = ref<StartAvailability | null>(null);
  const loadingOptions = ref(false);
  const creatingApplication = ref(false);
  const attemptedCreate = ref(false);
  const pageError = ref("");
  const activeStartStep = ref<ApplicationStartStepCode>("APPLICATION_ROUTE");
  const form = reactive({
    entryType: "NORMAL" as ApplicationEntryType,
    applicantCategoryCode: "",
    intakeId: "",
    applicationTypeId: "",
  });

  const applicantCategoryItems = ref<{ label: string; value: string }[]>([]);
  const selectedApplicationType = ref<ApplicationTypeOption | null>(null);
  function applyApplicationType(type?: ApplicationTypeOption) {
    selectedApplicationType.value = type ?? null;
  }
  const completionSections = computed(() => {
    const applicationType = selectedApplicationType.value;
    const sections = applicationType?.sections?.length
      ? applicationType.sections
      : defaultCompletionSections(applicationType ?? undefined);
    return splitQualificationSections(
      sections,
      applicationType?.entryTypeRequired ? form.entryType : null,
    )
      .filter((section) => section.code !== "PAYMENT" || applicationType?.fee.required)
      .map((section) => ({
        ...section,
        name:
          section.code === "PERSONAL_DETAILS"
            ? "Applicant details"
            : section.code === "PROGRAMME_CHOICES"
              ? "Programme choices"
              : section.name,
        description:
          section.code === "PAYMENT"
            ? "Payment confirmation"
            : section.required
              ? "Required before submission"
              : "Complete when applicable",
      }));
  });
  const routeComplete = computed(() =>
    Boolean(form.applicantCategoryCode && form.applicationTypeId && form.intakeId),
  );
  const startStepDefinitions = computed(() => [
    {
      id: "APPLICATION_ROUTE" as const,
      title: "Application route",
      description: "Application type and intake",
      icon: "i-lucide-map",
      required: true,
      disabled: false,
      complete: routeComplete.value,
    },
  ]);
  const activeStartStepDefinition = computed(
    () =>
      startStepDefinitions.value.find((step) => step.id === activeStartStep.value) ??
      startStepDefinitions.value[0],
  );
  const activeStartStepTitle = computed(
    () => activeStartStepDefinition.value?.title ?? "Application route",
  );
  const activeStartStepDescription = computed(
    () => activeStartStepDefinition.value?.description ?? "Application type and intake",
  );
  const activeStartStepIndex = computed(() =>
    startStepDefinitions.value.findIndex((step) => step.id === activeStartStep.value),
  );
  const applicationJourneySteps = computed(() => [
    ...startStepDefinitions.value.map((step) => ({
      ...step,
      status: step.complete
        ? ("complete" as const)
        : step.id === activeStartStep.value
          ? ("current" as const)
          : ("pending" as const),
    })),
    ...completionSections.value.map((section) => ({
      id: section.code,
      title: section.name,
      description: section.description,
      icon: journeySectionIcon(section.code),
      required: section.required,
      status: "pending" as const,
      disabled: true,
    })),
  ]);
  const completedStartStepCount = computed(
    () => startStepDefinitions.value.filter((step) => step.complete).length,
  );
  const applicationProgressPercentage = computed(() => {
    const total = applicationJourneySteps.value.length;
    return total ? Math.round((completedStartStepCount.value / total) * 100) : 0;
  });
  const startStepValidationMessage = computed(() =>
    !routeComplete.value
      ? "Choose an applicant category, an open application type, and an intake."
      : "",
  );

  onMounted(async () => {
    await auth.loadUser();
    if (!auth.authenticated.value) return;
    await auth.syncCoreUser();
    await loadStartOptions();
  });
  watch(
    () => form.applicantCategoryCode,
    async (categoryCode, previousCategoryCode) => {
      if (!auth.authenticated.value || categoryCode === previousCategoryCode) return;
      form.entryType = "NORMAL";
      selectedApplicationType.value = null;
      Object.assign(form, { applicationTypeId: "", intakeId: "" });
      activeStartStep.value = "APPLICATION_ROUTE";
      await loadStartOptions();
    },
  );
  function selectApplicationType(applicationTypeId: string) {
    if (form.applicationTypeId !== applicationTypeId) {
      form.intakeId = "";
      form.entryType = "NORMAL";
      selectedApplicationType.value = null;
    }
    form.applicationTypeId = applicationTypeId;
    attemptedCreate.value = false;
  }

  function selectApplicationStep(stepId: string) {
    if (stepId !== "APPLICATION_ROUTE") return;
    activeStartStep.value = stepId;
    attemptedCreate.value = false;
  }

  async function continueStartJourney() {
    attemptedCreate.value = true;
    if (startStepValidationMessage.value) return;
    await createApplication();
  }

  async function loadStartOptions() {
    if (loadingOptions.value) return;
    loadingOptions.value = true;
    pageError.value = "";
    try {
      if (!applicantCategoryItems.value.length) {
        const categories = await api.request<ApplicationStartOptions["applicantCategories"]>(
          "/api/admissions/applications/applicant-categories",
        );
        applicantCategoryItems.value = categories.map(({ code, label }) => ({
          label,
          value: code,
        }));
        if (!categories.length) {
          pageError.value = "No active applicant categories are available.";
          return;
        }
        form.applicantCategoryCode = categories[0]!.code;
      }
      startOptions.value = await api.request<StartAvailability>(
        `/api/admissions/lookups/startAvailability?applicantCategoryCode=${encodeURIComponent(form.applicantCategoryCode)}`,
      );
    } catch (error) {
      pageError.value = api.errorMessage(error, "Application routes could not be loaded.");
    } finally {
      loadingOptions.value = false;
    }
  }

  async function createApplication() {
    attemptedCreate.value = true;
    if (!routeComplete.value) return;
    creatingApplication.value = true;
    try {
      const application = await api.request<AdmissionsApplicationSummary>(
        "/api/admissions/applications",
        {
          method: "POST",
          body: {
            applicantCategoryCode: form.applicantCategoryCode,
            intakeId: form.intakeId,
            applicationTypeId: form.applicationTypeId,
            ...(selectedApplicationType.value?.entryTypeRequired
              ? { entryType: form.entryType }
              : {}),
            programmeIds: [],
          },
        },
      );
      await navigateTo(`${applicationsPath}/${application.id}`);
    } catch (error) {
      await showError("Application could not be started", api.errorMessage(error));
    } finally {
      creatingApplication.value = false;
    }
  }

  return {
    auth,
    startOptions,
    loadingOptions,
    creatingApplication,
    attemptedCreate,
    pageError,
    activeStartStep,
    form,
    applicantCategoryItems,
    applyApplicationType,
    selectedApplicationType,

    activeStartStepTitle,
    activeStartStepDescription,
    activeStartStepIndex,
    applicationJourneySteps,
    completedStartStepCount,
    applicationProgressPercentage,
    startStepValidationMessage,
    selectApplicationType,
    selectApplicationStep,
    continueStartJourney,
    loadStartOptions,
  };
}

function defaultCompletionSections(
  applicationType?: Pick<ApplicationTypeOption, "requiresEmploymentHistory" | "requiresReferees">,
): ApplicationSectionOption[] {
  const sections: ApplicationSectionOption[] = [
    section("PERSONAL_DETAILS", "Applicant details", 10),
    section("NEXT_OF_KIN", "Next of kin", 20, true, 1),
    section("QUALIFICATIONS", "Qualifications", 30, true, 1),
  ];
  if (applicationType?.requiresEmploymentHistory) {
    sections.push(section("EMPLOYMENT_HISTORY", "Employment history", 40, true, 1));
  }
  if (applicationType?.requiresReferees) {
    sections.push(section("REFEREES", "Referees", 50, true, 2));
  }
  return sections.concat([
    section("PROGRAMME_CHOICES", "Programme choices", 60, true, 1),
    section("DOCUMENTS", "Supporting documents", 70, true),
    section("PAYMENT", "Application fee", 80, false, 0, false),
    section("REVIEW_DECLARATION", "Review and declaration", 90),
  ]);
}

function section(
  code: string,
  name: string,
  sortOrder: number,
  repeatable = false,
  minimumRecords = 0,
  required = true,
): ApplicationSectionOption {
  return { code, name, required, repeatable, minimumRecords, sortOrder };
}

function journeySectionIcon(code: string) {
  return (
    {
      PERSONAL_DETAILS: "i-lucide-contact-round",
      QUALIFICATIONS: "i-lucide-graduation-cap",
      O_LEVEL: "i-lucide-graduation-cap",
      A_LEVEL: "i-lucide-graduation-cap",
      SECOND_QUALIFICATION: "i-lucide-graduation-cap",
      PROGRAMME_CHOICES: "i-lucide-list-ordered",
      DOCUMENTS: "i-lucide-folder-check",
      PAYMENT: "i-lucide-receipt-text",
      REVIEW_DECLARATION: "i-lucide-file-check-2",
    }[code] ?? "i-lucide-circle-dot"
  );
}
