import { applicantFormOptions } from "../../../../tests/unit/support/applicant-lookup";
// Author: Tinashe K

import { flushPromises, shallowMount } from "@vue/test-utils";
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref, watch } from "vue";
import { beforeEach, describe, expect, it, vi } from "vitest";
import type { ApplicantQualificationSitting } from "@emhare/portal-shell/types/admissions";

const request = vi.fn();
const errorMessage = vi.fn(() => "Document access failed.");
const showError = vi.fn();

vi.stubGlobal("ref", ref);
vi.stubGlobal("useEmhareApi", () => ({ request, errorMessage }));
vi.stubGlobal("useEmhareConfirm", () => ({ showError }));
Object.assign(globalThis, { computed, nextTick, onBeforeUnmount, onMounted, reactive, watch });
vi.stubGlobal("definePageMeta", vi.fn());

const topNavigationStub = {
  template: '<nav><slot name="meta"/><slot name="actions"/><slot/></nav>',
};
const buttonStub = {
  props: ["label", "loading"],
  emits: ["click"],
  template:
    '<button type="button" :data-label="label" @click="$emit(\'click\')">{{ label }}</button>',
};

describe("Applicant offer-letter access", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    vi.stubGlobal("useRoute", () => ({ params: { applicationId: "application-1" } }));
    vi.stubGlobal("useRouter", () => ({ push: vi.fn() }));
    vi.stubGlobal("useToast", () => ({ add: vi.fn() }));
    vi.stubGlobal("useEmhareAuth", () => ({
      authenticated: ref(false),
      displayName: ref("Applicant Example"),
      loadUser: vi.fn(async () => undefined),
      syncCoreUser: vi.fn(async () => undefined),
    }));
    vi.stubGlobal("useEmhareConfirm", () => ({
      confirmAction: vi.fn(),
      showError,
      showSuccess: vi.fn(),
    }));
  });

  it("omits letter actions from the application workspace and preserves qualification editing", async () => {
    const ApplicantApplicationPage = (
      await import("@emhare/portal-shell/components/self-service/admissions/EmhareApplicationWorkspace.vue")
    ).default;
    const wrapper = shallowMount(ApplicantApplicationPage, {
      global: {
        stubs: {
          EmhareTopNav: topNavigationStub,
          UButton: buttonStub,
        },
      },
    });
    const viewModel = wrapper.vm as unknown as {
      openQualification: (record?: ApplicantQualificationSitting) => void;
      qualificationForm: {
        level: string;
        durationMonths: number | null;
      };
    };

    expect(wrapper.text()).not.toMatch(/preview offer letter|download offer letter/i);
    expect(wrapper.vm).not.toHaveProperty("loadApplicationOffer");

    viewModel.openQualification({
      id: "qualification-1",
      level: "DEGREE",
      examBody: null,
      institutionName: "University of Zimbabwe",
      centreNumber: null,
      candidateNumber: null,
      yearWritten: 2025,
      durationMonths: 48,
      countryId: null,
      documentId: null,
      verificationStatus: "CAPTURED",
      verifiedByUserId: null,
      verifiedAt: null,
      rejectionReason: null,
      results: [],
      version: 1,
    });
    await nextTick();
    expect(viewModel.qualificationForm).toMatchObject({ level: "DEGREE", durationMonths: 48 });

    viewModel.openQualification({
      id: "qualification-2",
      level: "DIPLOMA",
      examBody: null,
      institutionName: "University of Zimbabwe",
      centreNumber: null,
      candidateNumber: null,
      yearWritten: 2024,
      durationMonths: null,
      countryId: null,
      documentId: null,
      verificationStatus: "CAPTURED",
      verifiedByUserId: null,
      verifiedAt: null,
      rejectionReason: null,
      results: [],
      version: 2,
    });
    expect(viewModel.qualificationForm).toMatchObject({ level: "DIPLOMA", durationMonths: null });

    Object.assign(viewModel, {
      workspace: {
        ...applicantFormOptions,
        application: { status: "DRAFT", applicantCategoryCode: "MATURE_ENTRY" },
        documents: { requirements: [] },
        sections: [],
        qualifications: [],
        profile: {},
      },
    });
    viewModel.openQualification();
    await nextTick();
    expect(viewModel.qualificationForm).toMatchObject({ level: "O_LEVEL", durationMonths: null });
  });

  it("maps editable qualification OCR proposals into the aggregate form", async () => {
    const ApplicantApplicationPage = (
      await import("@emhare/portal-shell/components/self-service/admissions/EmhareApplicationWorkspace.vue")
    ).default;
    const wrapper = shallowMount(ApplicantApplicationPage);
    const viewModel = wrapper.vm as unknown as {
      applyDocumentPrefill: (documentId: string, qualificationLevel?: string) => Promise<void>;
      openQualification: (record?: ApplicantQualificationSitting) => void;
      qualificationReferences: {
        examBodies: Array<{ id: string; code: string; name: string; scienceSubject: null }>;
        oLevelGrades: Array<{ grade: string }>;
        aLevelGrades: Array<{ grade: string }>;
        oLevelSubjects: never[];
        aLevelSubjects: never[];
        otherSubjects: never[];
      };
      countries: Array<{
        id: string;
        iso2Code: string;
        iso3Code: string;
        name: string;
        nationalityName: string;
      }>;
      qualificationForm: {
        examBodyId: string;
        institutionName: string;
        yearWritten: number;
        centreNumber: string;
        candidateNumber: string;
        countryId: string;
      };
      resultForms: Array<{
        subjectId: string;
        grade: string;
        principalSubject: boolean;
      }>;
    };
    viewModel.qualificationReferences = {
      examBodies: [{ id: "zimsec-id", code: "ZIMSEC", name: "ZIMSEC", scienceSubject: null }],
      oLevelGrades: [{ grade: "A" }, { grade: "B" }],
      aLevelGrades: [{ grade: "A" }, { grade: "B" }],
      oLevelSubjects: [],
      aLevelSubjects: [],
      otherSubjects: [],
    };
    viewModel.countries.push({
      id: "zimbabwe-id",
      iso2Code: "ZW",
      iso3Code: "ZWE",
      name: "Zimbabwe",
      nationalityName: "Zimbabwean",
    });
    request.mockResolvedValueOnce({
      documentId: "document-1",
      extractionStatus: "COMPLETED",
      manualEntryAllowed: true,
      personalFields: {
        examBodyCode: " zimsec ",
        schoolOrInstitution: " Chinhoyi High School ",
        yearWritten: "2024",
        centreNumber: " 080120 ",
        candidateNumber: " 5035 ",
        countryCode: "ZWE",
      },
      qualificationResults: [
        {
          subjectId: "biology-id",
          subjectName: "Biology",
          grade: "A",
          confirmationRequired: false,
          candidateSubjects: ["Biology"],
        },
        {
          subjectId: "ambiguous-id",
          subjectName: "Mathematics",
          grade: "Z",
          confirmationRequired: true,
          candidateSubjects: ["Mathematics", "Pure Mathematics"],
        },
      ],
      identityNameMismatch: null,
      warnings: [],
    });

    await viewModel.applyDocumentPrefill("document-1", "A_LEVEL");

    expect(viewModel.qualificationForm).toMatchObject({
      examBodyId: "zimsec-id",
      institutionName: "Chinhoyi High School",
      yearWritten: 2024,
      centreNumber: "080120",
      candidateNumber: "5035",
      countryId: "zimbabwe-id",
    });
    expect(viewModel.resultForms).toMatchObject([
      { subjectId: "biology-id", grade: "A", principalSubject: true },
      { subjectId: "", grade: "", principalSubject: true },
    ]);

    viewModel.qualificationForm.examBodyId = "existing-exam-body";
    viewModel.qualificationForm.institutionName = "Existing School";
    viewModel.qualificationForm.centreNumber = "existing-centre";
    viewModel.qualificationForm.candidateNumber = "existing-candidate";
    viewModel.qualificationForm.countryId = "existing-country";
    request.mockResolvedValueOnce({
      documentId: "document-2",
      extractionStatus: "COMPLETED",
      manualEntryAllowed: true,
      personalFields: {
        examBodyCode: 42,
        schoolOrInstitution: 42,
        yearWritten: 1800,
        centreNumber: 42,
        candidateNumber: 42,
        countryCode: "GBR",
      },
      qualificationResults: [],
      identityNameMismatch: null,
      warnings: [],
    });

    await viewModel.applyDocumentPrefill("document-2", "O_LEVEL");

    expect(viewModel.qualificationForm).toMatchObject({
      examBodyId: "existing-exam-body",
      institutionName: "Existing School",
      centreNumber: "existing-centre",
      candidateNumber: "existing-candidate",
      countryId: "existing-country",
    });
    expect(viewModel.resultForms).toHaveLength(2);
  });

  it("requires a country and a positive duration before submitting non-school evidence", async () => {
    const Page = (
      await import("@emhare/portal-shell/components/self-service/admissions/EmhareApplicationWorkspace.vue")
    ).default;
    const wrapper = shallowMount(Page);
    const vm = wrapper.vm as unknown as {
      qualificationForm: Record<string, unknown>;
      qualificationAggregateReady: boolean;
    };
    Object.assign(vm.qualificationForm, {
      kind: "MASTERS",
      documentId: "evidence",
      yearWritten: 2024,
      qualificationName: "MSc",
      institutionName: "University",
      durationMonths: 24,
      countryId: "",
    });
    expect(vm.qualificationAggregateReady).toBe(false);
    vm.qualificationForm.countryId = "country";
    expect(vm.qualificationAggregateReady).toBe(true);
    for (const invalidDuration of [null, 0, -1]) {
      vm.qualificationForm.durationMonths = invalidDuration;
      expect(vm.qualificationAggregateReady).toBe(false);
    }
    wrapper.unmount();
  });

  it("keeps applicant-entered O Level sitting metadata when OCR proposes a different year (UAT-ADM-003)", async () => {
    const ApplicantApplicationPage = (
      await import("@emhare/portal-shell/components/self-service/admissions/EmhareApplicationWorkspace.vue")
    ).default;
    const wrapper = shallowMount(ApplicantApplicationPage);
    const viewModel = wrapper.vm as unknown as {
      applyDocumentPrefill: (documentId: string, qualificationLevel?: string) => Promise<void>;
      openQualification: (record?: ApplicantQualificationSitting) => void;
      saveInlineRecord: () => Promise<boolean>;
      qualificationForm: {
        kind: string;
        examBodyId: string;
        institutionName: string;
        yearWritten: number | null;
        centreNumber: string;
        candidateNumber: string;
        documentId: string;
      };
      qualificationReferences: { oLevelGrades: Array<{ grade: string }> };
      resultForms: Array<{ subjectId: string; grade: string; principalSubject: boolean }>;
    };

    viewModel.qualificationReferences = { oLevelGrades: [{ grade: "A" }, { grade: "B" }] };
    Object.assign(viewModel, {
      workspace: {
        ...applicantFormOptions,
        application: { status: "DRAFT", applicantCategoryCode: "MATURE_ENTRY" },
        documents: { requirements: [] },
        sections: [],
        qualifications: [],
        profile: {},
      },
    });
    viewModel.openQualification();
    expect(viewModel.qualificationForm.yearWritten).toBeNull();

    Object.assign(viewModel.qualificationForm, {
      examBodyId: "zimsec-id",
      institutionName: "Chinhoyi High School",
      yearWritten: 2018,
      centreNumber: "080120",
      candidateNumber: "5035",
      documentId: "document-1",
    });
    request.mockResolvedValueOnce({
      documentId: "document-1",
      extractionStatus: "COMPLETED",
      manualEntryAllowed: true,
      personalFields: {
        examBodyCode: "ZIMSEC",
        schoolOrInstitution: "OCR School",
        yearWritten: "2026",
        centreNumber: "999999",
        candidateNumber: "0001",
      },
      qualificationResults: Array.from({ length: 8 }, (_, index) => ({
        subjectId: `subject-${index}`,
        subjectName: `Subject ${index}`,
        grade: "A",
        confirmationRequired: false,
        candidateSubjects: [`Subject ${index}`],
      })),
      identityNameMismatch: null,
      warnings: [],
    });

    await viewModel.applyDocumentPrefill("document-1", "O_LEVEL");

    expect(viewModel.qualificationForm).toMatchObject({
      institutionName: "Chinhoyi High School",
      yearWritten: 2018,
      centreNumber: "080120",
      candidateNumber: "5035",
    });
    expect(viewModel.resultForms).toHaveLength(8);

    request.mockResolvedValueOnce(undefined);
    await viewModel.saveInlineRecord().catch(() => false);
    const aggregateCall = request.mock.calls.find(([path]) =>
      String(path).includes("/qualification-aggregates"),
    );
    expect(aggregateCall?.[1]).toMatchObject({
      method: "POST",
      body: {
        level: "O_LEVEL",
        institutionName: "Chinhoyi High School",
        yearWritten: 2018,
        centreNumber: "080120",
        candidateNumber: "5035",
        documentId: "document-1",
      },
    });
    expect((aggregateCall?.[1] as { body: { results: unknown[] } }).body.results).toHaveLength(8);
  });
});
