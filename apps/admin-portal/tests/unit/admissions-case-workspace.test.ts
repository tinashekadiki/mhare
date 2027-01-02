// Author: Tinashe K
import { flushPromises, mount, type VueWrapper } from "@vue/test-utils";
import { defineComponent, reactive } from "vue";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import Swal from "sweetalert2";
import AdmissionsCase from "../../pages/operations/admissions/[applicationId].vue";
import { campusStubs } from "../../../../tests/unit/support/campus-page";
import { clickButton, operationalContext } from "../../../../tests/unit/support/operational-page";

vi.mock("sweetalert2", () => ({
  default: {
    fire: vi.fn(),
    getPopup: vi.fn(),
    getTitle: vi.fn(),
    showValidationMessage: vi.fn(),
    getHtmlContainer: vi.fn(),
  },
}));
const IdentityPanel = defineComponent({
  props: ["correction", "loading", "editable", "mode"],
  emits: ["approve", "reject"],
  template:
    '<section data-testid="identity-correction"><p>{{ correction.status }}</p><button @click="$emit(\'approve\')">Approve identity correction</button><button @click="$emit(\'reject\')">Reject identity correction</button></section>',
});
const caseAction = (name: string) =>
  defineComponent({
    name,
    props: ["canRecord"],
    emits: ["saved"],
    template: `<button @click="$emit('saved')">Save</button>`,
  });
const stubs = {
  EmhareIntakeMove: caseAction("EmhareIntakeMove"),
  EmhareApplicationWithdrawal: caseAction("EmhareApplicationWithdrawal"),
  EmhareDecisionCorrections: caseAction("EmhareDecisionCorrections"),
  EmhareChoiceChangeRequest: caseAction("EmhareChoiceChangeRequest"),
  EmhareAssistedApplicationEntry: caseAction("EmhareAssistedApplicationEntry"),
  EmhareProgrammeAssignment: defineComponent({
    name: "EmhareProgrammeAssignment",
    props: ["applicationId"],
    emits: ["assigned"],
    template: `<button @click="$emit('assigned')">Assign programme</button>`,
  }),
  ...campusStubs,
  UTabs: defineComponent({
    props: ["modelValue", "items"],
    emits: ["update:modelValue"],
    template: `<div><div role="tablist"><button role="tab" v-for="item in items" :key="item.slot" :aria-selected="modelValue===item.slot" @click="$emit('update:modelValue',item.slot)">{{item.label}}</button></div>
    <div role="tabpanel" v-for="item in items" :key="item.slot" v-show="modelValue===item.slot"><slot :name="item.slot"/></div></div>`,
  }),
  EmhareFormField: campusStubs.UInput,
  UPagination: defineComponent({
    emits: ["update:page"],
    template: `<button @click="$emit('update:page',2)">Next page</button>`,
  }),
  EmhareIdentityNameMismatchPanel: IdentityPanel,
  UDashboardToolbar: defineComponent({
    template: '<nav><slot name="left"/><slot name="right"/></nav>',
  }),
  EmhareFeedbackState: campusStubs.UAlert,
  EmhareDescriptionList: defineComponent({
    props: ["items"],
    template:
      '<dl><div v-for="item in items" :key="item.label"><dt>{{ item.label }}</dt><dd>{{ item.value }}</dd></div></dl>',
  }),
};
let context: ReturnType<typeof operationalContext>;
let wrapper: VueWrapper;
let workItem: any;
let route: {
  params: { applicationId: string | string[] | undefined };
  query: { academicReviewAssignmentId?: string | string[] };
};
let permissions: Set<string>;
let previewDownload: any;
const confirmAction = vi.fn();
const showSuccess = vi.fn();
function documentFixture(overrides = {}) {
  return {
    requirementCode: "ID",
    requirementName: "Identity evidence",
    required: true,
    state: "PENDING",
    documentId: "document",
    documentVersion: 7,
    fileName: "identity.pdf",
    mimeType: "application/pdf",
    rejectionReason: null,
    ...overrides,
  };
}
function qualificationFixture(overrides = {}) {
  return {
    id: "qualification",
    level: "A_LEVEL",
    verificationStatus: "CAPTURED",
    examBody: { name: "ZIMSEC" },
    institutionName: null,
    yearWritten: 2025,
    centreNumber: "CENTRE",
    candidateNumber: "CANDIDATE",
    version: 9,
    results: [
      { id: "math", subjectNameSnapshot: "Mathematics", grade: "A", points: 5 },
      { id: "science", subjectNameSnapshot: "Physics", grade: "B", points: null },
    ],
    ...overrides,
  };
}
function fixture() {
  return {
    workspace: {
      application: {
        id: "application",
        applicationNumber: "APP-001",
        applicantNumber: "A001",
        applicantName: "Ada Example",
        applicationTypeId: "type",
        applicationTypeName: "Undergraduate",
        intakeId: "intake",
        intakeCode: "AUG-2026",
        status: "UNDER_REVIEW",
        paymentClearanceStatus: "PAID",
        payment: { reference: "PAY-001" },
        calculatedTotalPoints: 14,
        programmeChoices: [
          {
            id: "choice",
            programmeId: "programme",
            programmeCode: "BSC",
            programmeName: "Science",
            awardName: "Bachelor",
            owningAcademicUnitName: "Science faculty",
            choiceRank: 1,
            choiceStatus: "REQUIRES_REVIEW",
            evaluationSummary: "Verified science evidence",
            decisionReason: "Pending final review",
          },
        ],
      },
      profile: {
        firstName: "Ada",
        middleNames: "Test",
        lastName: "Example",
        titleCode: "Ms",
        applicantNumber: "A001",
        applicantCategoryCode: "LOCAL",
        primaryEmail: "ada@example.test",
        primaryPhone: "0771234567",
        completenessPercentage: 100,
        dateOfBirth: "2006-01-01",
        genderCode: "FEMALE",
      },
      identityNameCorrection: null,
      readyForSubmission: true,
      missingRequirements: [],
      sections: [
        {
          id: "profile",
          name: "Personal details",
          code: "PROFILE",
          status: "COMPLETE",
          required: true,
          completionSummary: "Complete personal record",
        },
        { id: "docs", name: "Documents", code: "DOCUMENTS", status: "VERIFIED", required: true },
      ],
      qualifications: [qualificationFixture()],
      nextOfKin: [],
      referees: [],
      employmentHistory: [],
      documents: {
        requirements: [documentFixture()],
        pendingRequirementCodes: ["ID"],
        missingRequirementCodes: [],
        rejectedRequirementCodes: [],
        requiredDocumentsUploaded: true,
        requiredDocumentsVerified: false,
      },
      workflowProgress: {
        currentStageCode: "ACADEMIC_REVIEW",
        stages: [
          {
            code: "VERIFICATION",
            sequence: 1,
            label: "Verification",
            state: "COMPLETED",
            statusLabel: "Verified",
            detail: "Evidence checked",
            occurredAt: "2026-08-20T10:00:00Z",
          },
          {
            code: "ACADEMIC_REVIEW",
            sequence: 2,
            label: "Academic review",
            state: "CURRENT",
            statusLabel: "Under review",
            detail: "Academic threshold review",
          },
          {
            code: "OFFER",
            sequence: 3,
            label: "Offer",
            state: "LOCKED",
            statusLabel: "Waiting",
            detail: "Decision required",
          },
          {
            code: "REFERENCE",
            sequence: 4,
            label: "Reference",
            state: "NOT_APPLICABLE",
            statusLabel: "Not needed",
            detail: "No references required",
          },
        ],
      },
    },
    academicReview: { programmeChoiceId: "choice" },
    auditHistory: [
      { fromStatus: "UNDER_REVIEW", toStatus: "ELIGIBLE", reason: "Meets entry requirements" },
    ],
    reassignmentHistory: [],
    blockers: [],
    availableActions: [],
    offer: null,
    documentVersions: [],
    publications: [],
  };
}
beforeEach(() => {
  context = operationalContext();
  route = reactive({ params: { applicationId: "application" }, query: {} });
  permissions = new Set(["ADMISSIONS_SETUP_MANAGE", "ADMISSIONS_APPLICATION_REVIEW"]);
  vi.stubGlobal("useRoute", () => route);
  vi.stubGlobal("useHead", vi.fn());
  vi.stubGlobal("useEmhareAuth", () => ({
    hasPermission: (permission: string) => permissions.has(permission),
    hasRole: () => false,
  }));
  confirmAction.mockReset().mockResolvedValue(true);
  showSuccess.mockReset().mockResolvedValue(undefined);
  vi.stubGlobal("useEmhareConfirm", () => ({
    confirmAction,
    showSuccess,
    showError: context.showError,
  }));
  vi.mocked(Swal.fire)
    .mockReset()
    .mockResolvedValue({ isConfirmed: true, value: "  Evidence checked and approved  " } as any);
  for (const method of [Swal.getPopup, Swal.getTitle, Swal.getHtmlContainer])
    vi.mocked(method).mockReset().mockReturnValue(null);
  workItem = fixture();
  previewDownload = {
    documentId: "document",
    mimeType: "application/pdf",
    downloadUrl: "https://documents.example.test/identity",
    originalFileName: "identity.pdf",
    expiresAt: "2026-08-30T15:00:00Z",
    checksumSha256: "1234567890abcdef",
  };
  context.request.mockImplementation(async (path: string, options?: any) => {
    if (options?.method) {
      if (/\/uploads\/[^/]+\/(verify|reject)$/.test(path))
        workItem.workspace.documents.requirements[0].state = path.endsWith("verify")
          ? "VERIFIED"
          : "REJECTED";
      if (path.endsWith("document-generation"))
        return { id: "generated", documentVersion: 3, status: "QUEUED" };
      return {};
    }
    if (path.endsWith("/offers/offer/documents/generated")) {
      const version = workItem.documentVersions.find((row: any) => row.version === 3);
      return { version: 3, status: "REQUESTED", ...version, id: "generated" };
    }
    if (path.includes("/offers/offer/documents?"))
      return { items: workItem.documentVersions, totalElements: 26 };
    if (path.startsWith("/api/core/admissions/action-staff?")) return ["Officer"];
    if (path.startsWith("/api/admissions/work-items/")) return structuredClone(workItem);
    if (path.startsWith("/api/documents/")) return { ...previewDownload };
    throw new Error(`Unexpected request ${path}`);
  });
});
afterEach(() => {
  wrapper?.unmount();
  vi.useRealTimers();
  vi.restoreAllMocks();
  vi.unstubAllGlobals();
  document.body.innerHTML = "";
});
async function render() {
  wrapper = mount(AdmissionsCase, { global: { stubs } });
  await flushPromises();
  return wrapper;
}
function writes() {
  return context.request.mock.calls.filter(([, options]) => options?.method);
}
function enable(...actions: string[]) {
  workItem.availableActions = actions;
}
async function selectDocument(name: string) {
  const button = wrapper
    .findAll('[data-testid="application-documents-panel"] button')
    .find((button) => button.text().includes(name));
  expect(button).toBeDefined();
  await button!.trigger("click");
  await flushPromises();
}
function dialog(index = -1) {
  return vi.mocked(Swal.fire).mock.calls.at(index)![0] as any;
}
function offerFixture() {
  workItem.offer = { id: "offer", offerNumber: "OFFER-001" };
  workItem.documentVersions = [
    {
      id: "version",
      version: 3,
      status: "STORED",
      generatedDocumentId: "official",
      documentNumber: "LETTER-003",
    },
  ];
}
function previewTab() {
  const tab = {
    location: { href: "about:blank" },
    close: vi.fn(),
    opener: window as Window | null,
  };
  vi.spyOn(window, "open").mockReturnValue(tab as unknown as Window);
  return tab;
}

describe("admissions case evidence and boundaries", () => {
  it.each([
    ["ADMISSIONS_CASE_READ", false, true],
    ["ADMISSIONS_APPLICATION_REVIEW", false, true],
    ["ADMISSIONS_RESEARCH_CASE_READ", true, true],
    ["ADMISSIONS_RESEARCH_CASE_READ", false, false],
  ] as const)(
    "limits case controls to readers with %s on research case %s",
    async (permission, researchCase, allowed) => {
      permissions = new Set([
        permission,
        "ADMISSIONS_INTAKE_MOVE",
        "ADMISSIONS_APPLICATION_WITHDRAW",
        "ADMISSIONS_DECISION_CORRECTION_APPROVE",
        "ADMISSIONS_CHOICE_CHANGE_DECIDE",
        "ADMISSIONS_DRAFT_ASSIST",
      ]);
      Object.assign(workItem.workspace.application, { researchCase, status: "DRAFT" });
      await render();
      expect(wrapper.getComponent(stubs.EmhareApplicationWithdrawal).props("canRecord")).toBe(
        allowed,
      );
      for (const action of [
        stubs.EmhareIntakeMove,
        stubs.EmhareChoiceChangeRequest,
        stubs.EmhareDecisionCorrections,
      ]) {
        expect(wrapper.findComponent(action).exists()).toBe(allowed);
      }
      if (permission !== "ADMISSIONS_CASE_READ") return;
      for (const action of [
        stubs.EmhareIntakeMove,
        stubs.EmhareApplicationWithdrawal,
        stubs.EmhareDecisionCorrections,
        stubs.EmhareChoiceChangeRequest,
        stubs.EmhareAssistedApplicationEntry,
      ]) {
        context.request.mockClear();
        await wrapper.getComponent(action).trigger("click");
        await flushPromises();
        expect(
          context.request.mock.calls.filter(([path]) =>
            path.startsWith("/api/admissions/work-items/"),
          ),
        ).toHaveLength(1);
      }
    },
  );

  it("labels system-added choices and presents the audited reassignment outcome", async () => {
    workItem.workspace.application.programmeChoices.push({
      ...workItem.workspace.application.programmeChoices[0],
      id: "reassigned-choice",
      programmeCode: "ALT",
      programmeName: "Alternative Programme",
      choiceRank: 2,
      choiceSource: "ADMISSIONS_REASSIGNMENT",
      choiceStatus: "UNDER_ACADEMIC_REVIEW",
    });
    workItem.reassignmentHistory = [
      {
        id: "routing-event",
        rejectedProgrammeChoiceId: "choice",
        selectedProgrammeChoiceId: "reassigned-choice",
        outcome: "INSTITUTION_ALTERNATIVE",
        evidenceJson: '{"policy":"ADR-0020"}',
        routedByUserId: "admissions-user",
        routedAt: "2026-09-01T10:00:00Z",
      },
    ];

    await render();

    expect(wrapper.text()).toContain("Admissions reassignment");
    expect(wrapper.text()).toContain("Programme reassignment history");
    expect(wrapper.text()).toContain("Institution Alternative");
    expect(wrapper.text()).toContain("ALT · Alternative Programme");
    expect(wrapper.text()).toContain("ADR-0020");
  });
  it("offers programme assignment only when Admissions may assign and refreshes the case", async () => {
    await render();
    expect(wrapper.findComponent(stubs.EmhareProgrammeAssignment).exists()).toBe(false);
    wrapper.unmount();

    enable("ASSIGN_PROGRAMME");
    await render();
    const assignment = wrapper.getComponent(stubs.EmhareProgrammeAssignment);
    expect(assignment.props("applicationId")).toBe(workItem.workspace.application.id);
    context.request.mockClear();
    await assignment.trigger("click");
    await flushPromises();
    expect(
      context.request.mock.calls.filter(([path]) => path.startsWith("/api/admissions/work-items/")),
    ).toHaveLength(1);
    expect(showSuccess).toHaveBeenCalledWith("Programme assigned");
  });
  it("shows the reason and policy for an Admissions programme assignment", async () => {
    workItem.workspace.application.programmeChoices.push({
      ...workItem.workspace.application.programmeChoices[0],
      id: "assigned-choice",
      programmeCode: "CS",
      programmeName: "Computer Science",
      choiceRank: 2,
      choiceSource: "ADMISSIONS_REASSIGNMENT",
      choiceStatus: "UNDER_ACADEMIC_REVIEW",
    });
    workItem.reassignmentHistory = [
      {
        id: "assignment-event",
        rejectedProgrammeChoiceId: "choice",
        selectedProgrammeChoiceId: "assigned-choice",
        outcome: "ADMISSIONS_ASSIGNMENT",
        evidenceJson: '{"policy":"ADR-0034","reason":"Applicant counselled to change."}',
        routedByUserId: "admissions-user",
        routedAt: "2027-01-01T10:00:00Z",
      },
      {
        id: "unreadable-event",
        rejectedProgrammeChoiceId: "choice",
        selectedProgrammeChoiceId: null,
        outcome: "APPLICATION_REJECTED",
        evidenceJson: "not json",
        routedByUserId: "admissions-user",
        routedAt: "2027-01-01T09:00:00Z",
      },
    ];

    await render();

    const history = wrapper.get('[aria-labelledby="reassignment-history-heading"]').text();
    expect(history).toContain("CS · Computer Science");
    expect(history).toContain("Applicant counselled to change.");
    expect(history).toContain("Assigned");
    expect(history).toContain("ADR-0034");
    expect(history).toContain("No placement");
  });
  it.each(["COMPLETED", "CURRENT"])(
    "uses recorded verification readiness after submission: %s",
    async (state) => {
      workItem.workspace.readyForSubmission = false;
      workItem.workspace.application.status = "UNDER_ACADEMIC_REVIEW";
      workItem.workspace.workflowProgress.stages[0].state = state;
      await render();
      const readiness = wrapper.get('[aria-labelledby="readiness-heading"]');
      expect(readiness.text()).toContain(
        state === "COMPLETED" ? "Application complete" : "Attention required",
      );
    },
  );

  it("shows the application number only once when Finance uses it as the payment reference", async () => {
    const { application, profile } = workItem.workspace;
    application.applicationNumber = "A2600002";
    application.payment.reference = "A2600002";
    profile.applicantNumber = "A000161";
    await render();
    expect(wrapper.text().match(/A2600002/g)).toHaveLength(1);
    expect(wrapper.text()).not.toContain("A000161");
    expect(wrapper.text()).toContain("Payment cleared");
  });

  it.each([
    ["VERIFICATION", "Documents"],
    ["ACADEMIC_REVIEW", "Academics"],
    ["ADMISSION_DECISION", "Programmes"],
    ["OFFER", "Programmes"],
    ["RESPONSE", "Audit"],
    ["OTHER", "Audit"],
  ])("navigates %s without changing eligibility or the current stage", async (code, label) => {
    const progress = workItem.workspace.workflowProgress;
    progress.stages[0].code = code;
    await render();
    const button = wrapper.findAll("aside button")[0]!;
    await button.trigger("click");
    await flushPromises();
    expect(button.attributes("aria-pressed")).toBe("true");
    expect(wrapper.get('[role="tab"][aria-selected="true"]').text()).toBe(label);
    expect(wrapper.get("main #workflow-action").classes()).toContain("ring-2");
    expect(progress.currentStageCode).toBe("ACADEMIC_REVIEW");
    expect(wrapper.find("[aria-current=step]").exists()).toBe(true);
  });
  it.each(["OFFER", "RESPONSE"])("opens the existing offer for %s", async (code) => {
    workItem.workspace.workflowProgress.stages[0].code = code;
    offerFixture();
    await render();
    await wrapper.findAll("aside button")[0]!.trigger("click");
    expect(wrapper.get('[role="tab"][aria-selected="true"]').text()).toBe("Offer");
  });
  it("places the workflow first and keeps the current action above every detail tab", async () => {
    workItem.workspace.documents.requirements = [];
    wrapper = mount(AdmissionsCase, { attachTo: document.body, global: { stubs } });
    await flushPromises();
    const main = wrapper.get("main");
    expect(wrapper.get("aside").element.nextElementSibling).toBe(main.element);
    expect(main.findAll('[role="tab"]').map((tab) => tab.text())).toEqual([
      "Personal Details",
      "Programmes",
      "Academics",
      "Supporting Details",
      "Documents",
      "Sections",
      "Audit",
    ]);
    expect(main.get('[data-testid="personal-details"]').isVisible()).toBe(true);
    expect(main.get('[data-testid="application-documents-panel"]').isVisible()).toBe(false);
    await clickButton(wrapper, "Documents");
    await clickButton(wrapper, "Refresh");
    expect(main.get('[data-testid="application-documents-panel"]').isVisible()).toBe(true);
    expect(main.get('[data-testid="next-admissions-action"]').isVisible()).toBe(true);
    expect(main.get('[data-testid="personal-details"]').isVisible()).toBe(false);
    route.params.applicationId = "other";
    await flushPromises();
    expect(wrapper.get('[role="tab"][aria-selected="true"]').text()).toBe("Personal Details");
  });
  it.each([true, false])(
    "shows the case audit and respects directory access=%s",
    async (allowed) => {
      if (allowed) permissions.add("CORE_AUDIT_READ");
      workItem.auditHistory = [
        {
          id: "event",
          fromStatus: "UNDER_REVIEW",
          toStatus: "ELIGIBLE",
          changedAt: "2026-12-29T23:11:20Z",
          changedByUserId: "officer",
          reason: "Evidence checked",
        },
        { id: "created", toStatus: "DRAFT", changedAt: "2026-12-28T20:11:20Z" },
      ];
      await render();
      expect(context.request).not.toHaveBeenCalledWith("/api/core/audit-actors?ids=officer");
      context.request.mockResolvedValueOnce({ officer: "Test Reviewer" });
      await clickButton(wrapper, "Audit");
      const audit = wrapper.get('[aria-label="Audit history"]');
      expect(audit.isVisible()).toBe(true);
      expect(audit.text()).toContain("Under Review");
      expect(audit.text()).toContain("Evidence checked");
      expect(audit.text()).toContain(allowed ? "Test Reviewer" : "officer");
      expect(audit.text()).toContain("Actor not recorded");
      expect(audit.findAll("time")).toHaveLength(2);
      expect(
        context.request.mock.calls.filter(([path]) => path.startsWith("/api/core/audit-actors")),
      ).toHaveLength(allowed ? 1 : 0);
    },
  );
  it("shows empty audit history and offers a separate tab for an existing letter", async () => {
    offerFixture();
    workItem.auditHistory = [];
    await render();
    await clickButton(wrapper, "Audit");
    expect(wrapper.get('[aria-label="Audit history"]').text()).toContain("No status changes");
    await clickButton(wrapper, "Offer");
    expect(wrapper.get('[data-testid="staff-offer-letter"]').isVisible()).toBe(true);
    workItem.offer = null;
    await clickButton(wrapper, "Refresh");
    expect(wrapper.get('[role="tab"][aria-selected="true"]').text()).toBe("Personal Details");
  });
  it.each([
    ["DOCUMENTS_APPLICATION_EVIDENCE_VERIFY", "Review documents", "Documents"],
    ["ADMISSIONS_QUALIFICATION_VERIFY", "Review qualifications", "Academics"],
  ])("opens the correct evidence tab for %s", async (permission, label, tab) => {
    permissions = new Set(["ADMISSIONS_CASE_READ", permission]);
    workItem.workspace.application.status = "SUBMITTED";
    const progress = workItem.workspace.workflowProgress;
    progress.currentStageCode = "VERIFICATION";
    progress.stages[0].state = "CURRENT";
    progress.stages[1].state = "PENDING";
    await render();
    await clickButton(wrapper, label);
    expect(wrapper.get('[role="tab"][aria-selected="true"]').text()).toBe(tab);
  });
  it("renders consolidated readiness, workflow stages, programme evidence and secure PDF", async () => {
    await render();
    const identity = wrapper.get('[aria-labelledby="applicant-name"]');
    expect(identity.text()).toContain("Ada Example");
    expect(identity.text()).toContain("+263 77 123 4567");
    const details = wrapper.get("[data-testid=personal-details]").text();
    expect(details).toContain("+263 77 123 4567");
    expect(details).toContain("ada@example.test");
    expect(identity.text()).not.toContain("PAY-001");
    expect(identity.text()).not.toContain("A001");
    expect(wrapper.text().match(/APP-001/g)).toHaveLength(1);
    expect(wrapper.text().split("AUG-2026")).toHaveLength(2);
    expect(wrapper.text()).not.toContain("All Admissions cases");
    expect(wrapper.get("main").find('[data-testid="next-admissions-action"]').exists()).toBe(true);
    expect(wrapper.find("aside [data-testid=application-workflow-progress]").exists()).toBe(true);
    expect(wrapper.get("[data-testid=personal-details] h2").text()).toContain(
      "Personal and contact details",
    );
    expect(wrapper.text()).toContain("Sections: 2/2");
    expect(wrapper.text()).toContain("Documents: 1/1");
    expect(wrapper.text()).toContain("Step 2 of 4");
    expect(wrapper.text()).toContain("Ms Ada Test Example");
    expect(wrapper.text()).toContain("Meets entry requirements");
    expect(wrapper.text()).toContain("Verified science evidence");
    expect(wrapper.text()).toContain("ZIMSEC points: 14");
    expect(wrapper.get('[data-testid="document-preview-frame"]').attributes("src")).toBe(
      previewDownload.downloadUrl,
    );
    expect(wrapper.text()).toContain("1234567890ab…");
    const requirements = wrapper
      .findAllComponents(campusStubs.UButton)
      .find((button) => button.props("label") === "Review programme requirements");
    expect(requirements!.vm.$attrs.to).toEqual({
      path: "/operations/programme-requirements",
      query: { programmeId: "programme", applicationTypeId: "type", intakeId: "intake" },
    });
  });
  it("does not fetch for absent IDs and resolves array route parameters", async () => {
    route.params.applicationId = [];
    await render();
    expect(context.request).not.toHaveBeenCalled();
    wrapper.unmount();
    route.params.applicationId = ["application", "ignored"];
    route.query.academicReviewAssignmentId = ["assignment", "ignored"];
    await render();
    expect(context.request).toHaveBeenCalledWith("/api/admissions/work-items/application");
    expect(wrapper.text()).toContain("Applicant profile for academic-unit recommendation");
    expect(
      wrapper
        .findAll("button")
        .find((button) => button.text() === "Back to recommendations")!
        .attributes("to"),
    ).toBe("/operations/admissions-recommendations");
  });
  it("refreshes when an existing application route changes and recovers load failures", async () => {
    context.request.mockRejectedValueOnce(new Error("Case unavailable"));
    await render();
    expect(wrapper.text()).toContain("Applicant application unavailable");
    expect(wrapper.text()).toContain("Case unavailable");
    await clickButton(wrapper, "Refresh");
    expect(wrapper.text()).toContain("Ada Example");
    route.params.applicationId = "second";
    await flushPromises();
    expect(context.request).toHaveBeenCalledWith("/api/admissions/work-items/second");
  });
  it("keeps the recommendation profile read-only for evidence and applicant corrections", async () => {
    route.query.academicReviewAssignmentId = "assignment";
    await render();
    for (const label of [
      "Request applicant correction",
      "Verify qualification",
      "Reject qualification",
      "Verify",
      "Reject",
    ])
      expect(wrapper.findAll("button").some((button) => button.text() === label)).toBe(false);
    expect(wrapper.findAll("button").some((button) => button.text() === "Expand preview")).toBe(
      true,
    );
  });
  it("honours server actions and review/setup permissions", async () => {
    permissions.clear();
    await render();
    expect(wrapper.text()).not.toContain("Review programme requirements");
    expect(wrapper.text()).not.toContain("Verify qualification");
    expect(wrapper.text()).not.toContain("Recalculate eligibility");
    enable("RECALCULATE_ELIGIBILITY", "RESOLVE_ELIGIBILITY");
    workItem.workspace.workflowProgress.currentStageCode = "VERIFICATION";
    await clickButton(wrapper, "Refresh");
    expect(wrapper.text()).not.toContain("Recalculate eligibility");
    expect(wrapper.text()).not.toContain("Resolve eligibility");
  });
  it("shows missing evidence, optional sections, incomplete profile and default workflow step", async () => {
    const workspace = workItem.workspace;
    workspace.application.status = "DRAFT";
    workspace.application.payment = null;
    workspace.application.calculatedTotalPoints = null;
    workspace.application.programmeChoices = [];
    workspace.profile = {
      ...workspace.profile,
      titleCode: null,
      middleNames: null,
      primaryPhone: null,
      dateOfBirth: null,
      completenessPercentage: 40,
    };
    workspace.readyForSubmission = false;
    workspace.missingRequirements = ["DOCUMENTS", "QUALIFICATIONS"];
    workspace.qualifications = [];
    workspace.sections = [
      { id: "missing", name: "Declaration", status: "CORRECTION_REQUIRED", required: true },
      { id: "optional", name: "Other evidence", status: "PENDING", required: false },
      {
        id: "rejected",
        name: "References",
        status: "REJECTED",
        completionSummary: "Reference rejected",
      },
    ];
    workspace.documents = {
      requirements: [],
      pendingRequirementCodes: [],
      missingRequirementCodes: [],
      rejectedRequirementCodes: [],
      requiredDocumentsUploaded: false,
      requiredDocumentsVerified: false,
    };
    workspace.workflowProgress.currentStageCode = "UNKNOWN";
    workItem.auditHistory = [];
    await render();
    for (const text of [
      "Attention required",
      "Outstanding requirements",
      "No academic evidence",
      "No programme choices",
      "No documents configured",
      "Required section",
      "Optional section",
      "Not captured",
      "ZIMSEC points: Pending submission",
      "Step 1 of 4",
    ])
      expect(wrapper.text()).toContain(text);
    expect(wrapper.find('[data-testid="recorded-eligibility"]').exists()).toBe(false);
    expect(wrapper.text()).not.toContain("Request applicant correction");
  });
  it.each([
    ["SUBMITTED", "PENDING", "info", "Payment pending"],
    ["ELIGIBLE", "WAIVED", "success", "Fee waived"],
    ["NOT_ELIGIBLE", "UNRATED", "error", "Rate pending"],
    ["DRAFT", "NOT_REQUIRED", "neutral", "Fee not required"],
  ] as const)(
    "projects %s and %s states with authoritative blockers",
    async (status, payment, tone, label) => {
      workItem.workspace.application.status = status;
      workItem.workspace.application.paymentClearanceStatus = payment;
      workItem.workspace.qualifications = [];
      workItem.auditHistory = [
        { fromStatus: "VERIFICATION", toStatus: "NOT_ELIGIBLE", reason: "Below subject minimum" },
      ];
      if (status !== "SUBMITTED") workItem.blockers = ["Qualification gap", "Document mismatch"];
      await render();
      expect(
        wrapper.findAll(`[data-tone="${tone}"]`).some(
          (pill) =>
            pill.text() ===
            status
              .toLowerCase()
              .replaceAll("_", " ")
              .replace(/(^|\s)\S/g, (value) => value.toUpperCase()),
        ),
      ).toBe(true);
      expect(wrapper.text()).toContain(label);
      expect(wrapper.text()).toContain(
        status === "SUBMITTED"
          ? "Automatic progression pending"
          : "Qualification gap · Document mismatch",
      );
      expect(wrapper.text()).toContain("Below subject minimum");
    },
  );
  it("renders contacts, confidential reference outcomes and employment histories", async () => {
    workItem.workspace.nextOfKin = [
      {
        id: "kin",
        fullName: "Kin One",
        primary: true,
        relationshipCode: "PARENT",
        phoneNumber: "0700",
        email: "kin@example.test",
      },
      { id: "kin2", fullName: "Kin Two", primary: false },
    ];
    workItem.workspace.referees = [
      "SUBMITTED",
      "OPENED",
      "SENT",
      "REVOKED",
      "EXPIRED",
      "NOT_SENT",
    ].map((status, index) => ({
      id: `ref-${index}`,
      fullName: `Referee ${index}`,
      organisation: "School",
      email: "ref@example.test",
      invitationStatus: status,
      positionTitle: index ? null : "Principal",
      phoneNumber: index ? null : "0701",
      workPhoneNumber: index ? null : "+263242000002",
      postalAddress: index ? null : "PO Box 2, Harare",
    }));
    workItem.workspace.referees.push({
      id: "complete",
      fullName: "Complete Referee",
      invitationStatus: "SUBMITTED",
      referenceRelationshipToApplicant: "Teacher",
      yearsKnown: 4,
      recommendation: "STRONGLY_RECOMMEND",
      referenceSubmittedAt: "2026-08-20T09:00:00Z",
      referenceComments: "Excellent scientific ability",
    });
    workItem.workspace.employmentHistory = [
      {
        id: "current",
        positionTitle: "Intern",
        employerName: "Current Employer",
        startedOn: "2026-01-01",
        current: true,
      },
      {
        id: "past",
        positionTitle: "Assistant",
        employerName: "Past Employer",
        startedOn: "2025-01-01",
        endedOn: "2025-12-31",
        current: false,
      },
    ];
    await render();
    for (const text of [
      "Kin One",
      "Primary",
      "Reference received",
      "Invitation opened",
      "Invitation sent",
      "Revoked",
      "Expired",
      "Not Sent",

      "+263 24 2000002",
      "PO Box 2, Harare",
      "Excellent scientific ability",
      "Strongly Recommend",
      "Present",
      "Past Employer",
    ])
      expect(wrapper.text()).toContain(text);
    expect(wrapper.findAll('[data-testid="confidential-reference-response"]')).toHaveLength(1);
  });
  it("shows qualification variants with institution and identity-number fallbacks", async () => {
    workItem.workspace.qualifications = [
      qualificationFixture({
        id: "one",
        verificationStatus: "VERIFIED",
        examBody: null,
        institutionName: "Named college",
        centreNumber: null,
        results: [],
      }),
      qualificationFixture({
        id: "two",
        verificationStatus: "REJECTED",
        examBody: null,
        institutionName: null,
        yearWritten: null,
        candidateNumber: null,
      }),
      qualificationFixture({ id: "three" }),
    ];
    await render();
    for (const text of [
      "Named college",
      "Institution not captured",
      "No centre",
      "No candidate number",
      "No subject results captured.",
    ])
      expect(wrapper.text()).toContain(text);
    expect(
      wrapper.findAll("button").filter((button) => button.text() === "Verify qualification"),
    ).toHaveLength(1);
  });
});

describe("admissions workflow decisions through staff actions", () => {
  function chooseDecision(code: string, note = "") {
    vi.mocked(Swal.fire).mockImplementationOnce((async (options: any) => {
      const form = document.createElement("div");
      form.innerHTML = options.html;
      vi.mocked(Swal.getHtmlContainer).mockReturnValue(form);
      expect([...form.querySelectorAll("legend")].map((legend) => legend.textContent)).toEqual([
        "Programme",
        "Decision",
      ]);
      expect(form.textContent).toContain("Note (optional)");
      expect(options.preConfirm()).toBe(false);
      expect(Swal.showValidationMessage).toHaveBeenCalledWith("Select a decision.");
      const choice = form.querySelector<HTMLInputElement>(`input[value="${code}"]`)!;
      choice.checked = true;
      form.querySelector("textarea")!.value = note;
      return { isConfirmed: true, value: options.preConfirm() };
    }) as any);
  }

  it("never exposes eligibility actions on a legacy case", async () => {
    enable("RESOLVE_ELIGIBILITY", "RECALCULATE_ELIGIBILITY");
    await render();
    expect(wrapper.text()).not.toMatch(
      /Resolve eligibility|Recalculate eligibility|Recorded eligibility/,
    );
    expect(writes()).toHaveLength(0);
  });
  it.each([
    [
      "RECORD_ACADEMIC_RECOMMENDATION",
      "Record recommendation",
      "RECOMMEND_ADMIT",
      "academic-recommendation",
      "recommendation",
    ],
    ["RECORD_ADMISSION_DECISION", "Record final decision", "ADMIT", "decision", "decision"],
  ] as const)(
    "records %s from a single dialog with a short note or no note",
    async (action, label, outcome, suffix, field) => {
      enable(action);
      workItem.academicReview = null;
      await render();
      for (const note of ["  ", "  OK  ", "  Evidence checked  "]) {
        vi.mocked(Swal.fire).mockClear();
        chooseDecision(outcome, note);
        await clickButton(wrapper, label);
        expect(Swal.fire).toHaveBeenCalledTimes(1);
        const reason = writes().at(-1)![1].body.reason;
        expect(reason.length).toBeGreaterThanOrEqual(10);
        if (note.trim() === "OK") expect(reason).toContain(" OK");
        if (note.trim() === "Evidence checked") expect(reason).toBe("Evidence checked");
        expect(writes().at(-1)).toEqual([
          `/api/admissions/applications/application/choices/choice/${suffix}`,
          { method: "POST", body: { [field]: outcome, reason } },
        ]);
      }
    },
  );
  it("returns to the queue when a saved decision closes the last programme in scope", async () => {
    const navigate = vi.fn();
    vi.stubGlobal("navigateTo", navigate);
    enable("RECORD_ADMISSION_DECISION");
    await render();
    chooseDecision("ADMIT");
    context.request.mockResolvedValueOnce({}).mockRejectedValueOnce({ response: { status: 403 } });
    await clickButton(wrapper, "Record final decision");
    expect(showSuccess).toHaveBeenCalledWith("Admission decision recorded");
    expect(navigate).toHaveBeenCalledWith("/operations/admissions");
    expect(context.showError).not.toHaveBeenCalled();
  });

  it("does not report a rejected decision request as saved", async () => {
    enable("RECORD_ADMISSION_DECISION");
    await render();
    chooseDecision("ADMIT");
    context.request.mockRejectedValueOnce({ response: { status: 403 } });
    await clickButton(wrapper, "Record final decision");
    expect(showSuccess).not.toHaveBeenCalled();
    expect(context.showError).toHaveBeenCalled();
  });

  it.each([
    ["RECOMMEND_ADMIT", "ADMIT", "Accept the academic recommendation to admit."],
    ["RECOMMEND_REJECT", "REJECT", "Accept the academic recommendation to reject."],
    ["RECOMMEND_REJECT", "ADMIT", "Programme requirements met on review."],
    ["RECOMMEND_ADMIT", "REJECT", "Programme requirements not met on review."],
  ])(
    "uses the visible decision basis for %s and %s when the note is blank",
    async (recommendation, decision, reason) => {
      enable("RECORD_ADMISSION_DECISION");
      workItem.academicRecommendation = { recommendation };
      await render();
      chooseDecision(decision);
      await clickButton(wrapper, "Record final decision");
      expect(dialog().html).toContain(reason);
      expect(writes()[0]![1].body).toEqual({ decision, reason });
    },
  );
  it("does not submit a cancelled decision", async () => {
    enable("RESOLVE_ELIGIBILITY", "RECORD_ACADEMIC_RECOMMENDATION", "RECORD_ADMISSION_DECISION");
    await render();
    for (const label of ["Record recommendation", "Record final decision"]) {
      vi.mocked(Swal.fire).mockResolvedValueOnce({ isConfirmed: false } as any);
      await clickButton(wrapper, label);
    }
    expect(writes()).toHaveLength(0);
  });
  it("returns an academic recommendation with an actionable audited reason", async () => {
    enable("RETURN_ACADEMIC_RECOMMENDATION");
    workItem.academicReview = null;
    workItem.workspace.application.programmeChoices[0].choiceStatus = "ELIGIBLE";
    await render();
    vi.mocked(Swal.fire).mockImplementationOnce((async (options: any) => {
      const form = document.createElement("div");
      form.innerHTML = options.html;
      vi.mocked(Swal.getHtmlContainer).mockReturnValue(form);
      const textarea = form.querySelector<HTMLTextAreaElement>("#workflow-return-reason")!;
      textarea.value = "short";
      expect(options.preConfirm()).toBe(false);
      expect(Swal.showValidationMessage).toHaveBeenCalledWith("Record at least 10 characters.");
      textarea.value = "  Recheck the verified grades  ";
      return { isConfirmed: true, value: options.preConfirm() };
    }) as any);
    await clickButton(wrapper, "Return to academic reviewer");
    expect(writes()[0]).toEqual([
      "/api/admissions/applications/application/choices/choice/academic-recommendation/return",
      { method: "POST", body: { reason: "Recheck the verified grades" } },
    ]);
  });

  describe("concurrent faculty selection (ADR-0035)", () => {
    function programmes() {
      workItem.workspace.application.programmeChoices.push(
        {
          ...workItem.workspace.application.programmeChoices[0],
          id: "second",
          programmeCode: "ENG",
          programmeName: "Engineering",
          owningAcademicUnitName: "Engineering faculty",
          choiceRank: 2,
          choiceStatus: "UNDER_ACADEMIC_REVIEW",
          decisionReason: null,
        },
        {
          ...workItem.workspace.application.programmeChoices[0],
          id: "third",
          programmeCode: "LAW",
          programmeName: "Law",
          owningAcademicUnitName: "Law faculty",
          choiceRank: 3,
          choiceStatus: "REJECTED",
          decisionReason: "Programme requirements not met on review.",
        },
      );
      workItem.workspace.application.programmeChoices[0].choiceStatus = "UNDER_ACADEMIC_REVIEW";
      const review = (id: string) => ({
        id: `review-${id}`,
        programmeChoiceId: id,
        status: "OPEN",
      });
      workItem.programmeReviews = [
        {
          programmeChoiceId: "choice",
          choiceRank: 1,
          programmeCode: "BSC",
          programmeName: "Science",
          owningAcademicUnitName: "Science faculty",
          choiceStatus: "UNDER_ACADEMIC_REVIEW",
          review: review("choice"),
          recommendation: { recommendation: "RECOMMEND_REJECT" },
          inScope: true,
          actions: ["RECORD_ACADEMIC_RECOMMENDATION", "RECORD_ADMISSION_DECISION"],
        },
        {
          programmeChoiceId: "second",
          choiceRank: 2,
          programmeCode: "ENG",
          programmeName: "Engineering",
          owningAcademicUnitName: "Engineering faculty",
          choiceStatus: "UNDER_ACADEMIC_REVIEW",
          review: review("second"),
          recommendation: { recommendation: "RECOMMEND_ADMIT" },
          inScope: false,
          actions: ["RECORD_ADMISSION_DECISION"],
        },
        {
          programmeChoiceId: "third",
          choiceRank: 3,
          programmeCode: "LAW",
          programmeName: "Law",
          owningAcademicUnitName: "Law faculty",
          choiceStatus: "REJECTED",
          review: null,
          recommendation: null,
          inScope: true,
          actions: ["REVERSE_PROGRAMME_REJECTION"],
        },
      ];
    }

    function fillDialog(programme: string | null, code: string) {
      vi.mocked(Swal.fire).mockImplementationOnce((async (options: any) => {
        const form = document.createElement("div");
        form.innerHTML = options.html;
        vi.mocked(Swal.getHtmlContainer).mockReturnValue(form);
        (globalThis as any).lastForm = form;
        if (programme) {
          expect(options.preConfirm()).toBe(false);
          expect(Swal.showValidationMessage).toHaveBeenCalledWith("Select a programme.");
          form.querySelector<HTMLInputElement>(`input[value="${programme}"]`)!.checked = true;
        }
        form.querySelector<HTMLInputElement>(`input[value="${code}"]`)!.checked = true;
        return { isConfirmed: true, value: options.preConfirm() };
      }) as any);
    }

    it("greys out another faculty's programme and offers reversal on a rejected one", async () => {
      programmes();
      await render();
      const rows = wrapper
        .findAll("#programme-choices-heading ~ * article, article")
        .filter((row) => row.text().includes("Engineering"));
      expect(rows[0]!.classes()).toContain("opacity-50");
      expect(rows[0]!.attributes("aria-disabled")).toBe("true");
      expect(wrapper.text()).toContain("Reviewed by another faculty.");
      expect(
        wrapper.findAll("button").filter((b) => b.text() === "Reverse rejection"),
      ).toHaveLength(1);
    });

    it("lets the reviewer pick only their own open programme for a recommendation", async () => {
      programmes();
      enable("RECORD_ACADEMIC_RECOMMENDATION");
      await render();
      fillDialog(null, "RECOMMEND_ADMIT");
      await clickButton(wrapper, "Record recommendation");
      const form = (globalThis as any).lastForm as HTMLElement;
      const own = form.querySelector<HTMLInputElement>('input[value="choice"]')!;
      const other = form.querySelector<HTMLInputElement>('input[value="second"]')!;
      expect(own.checked).toBe(true);
      expect(other.disabled).toBe(true);
      expect(other.closest("label")!.className).toContain("opacity-50");
      expect(form.textContent).toContain("Engineering faculty · another faculty");
      expect(form.querySelector('input[value="third"]')).toBeNull();
      expect(writes()[0]![0]).toBe(
        "/api/admissions/applications/application/choices/choice/academic-recommendation",
      );
    });

    it("requires choosing the programme for a final decision and uses its recommendation", async () => {
      programmes();
      enable("RECORD_ADMISSION_DECISION");
      await render();
      fillDialog("second", "ADMIT");
      await clickButton(wrapper, "Record final decision");
      expect(writes()[0]).toEqual([
        "/api/admissions/applications/application/choices/second/decision",
        {
          method: "POST",
          body: { decision: "ADMIT", reason: "Accept the academic recommendation to admit." },
        },
      ]);
      const form = (globalThis as any).lastForm as HTMLElement;
      // Central Admissions may decide another faculty's programme.
      expect(form.querySelector<HTMLInputElement>('input[value="second"]')!.disabled).toBe(false);
    });

    it("shows an own programme awaiting its recommendation as unavailable for the decision", async () => {
      programmes();
      workItem.programmeReviews[0].actions = [];
      enable("RECORD_ADMISSION_DECISION");
      await render();
      fillDialog(null, "ADMIT");
      await clickButton(wrapper, "Record final decision");
      const form = (globalThis as any).lastForm as HTMLElement;
      expect(form.textContent).toContain("Not available for this action yet");
      expect(form.textContent).toContain("Accept the academic recommendation to admit.");
      expect(writes()[0]![0]).toBe(
        "/api/admissions/applications/application/choices/second/decision",
      );
    });

    it("returns a chosen programme's recommendation", async () => {
      programmes();
      workItem.programmeReviews[0].actions = ["RETURN_ACADEMIC_RECOMMENDATION"];
      workItem.programmeReviews[1].actions = ["RETURN_ACADEMIC_RECOMMENDATION"];
      enable("RETURN_ACADEMIC_RECOMMENDATION");
      await render();
      vi.mocked(Swal.fire).mockImplementationOnce((async (options: any) => {
        const form = document.createElement("div");
        form.innerHTML = options.html;
        vi.mocked(Swal.getHtmlContainer).mockReturnValue(form);
        expect(options.preConfirm()).toBe(false);
        expect(Swal.showValidationMessage).toHaveBeenCalledWith("Select a programme.");
        form.querySelector<HTMLInputElement>('input[value="second"]')!.checked = true;
        form.querySelector<HTMLTextAreaElement>("textarea")!.value = "Recheck the grades please";
        return { isConfirmed: true, value: options.preConfirm() };
      }) as any);
      await clickButton(wrapper, "Return to academic reviewer");
      expect(writes()[0]![0]).toBe(
        "/api/admissions/applications/application/choices/second/academic-recommendation/return",
      );
    });

    it("reverses a rejection with a required reason and refreshes the case", async () => {
      programmes();
      await render();
      vi.mocked(Swal.fire).mockImplementationOnce((async (options: any) => {
        const form = document.createElement("div");
        form.innerHTML = options.html;
        vi.mocked(Swal.getHtmlContainer).mockReturnValue(form);
        expect(form.textContent).toContain("LAW · Law returns to faculty selection");
        const reason = form.querySelector<HTMLTextAreaElement>("#reversal-reason")!;
        reason.value = "short";
        expect(options.preConfirm()).toBe(false);
        expect(Swal.showValidationMessage).toHaveBeenCalledWith("Record at least 10 characters.");
        reason.value = "  Senate upheld the appeal.  ";
        return { isConfirmed: true, value: options.preConfirm() };
      }) as any);
      await clickButton(wrapper, "Reverse rejection");
      expect(writes()[0]).toEqual([
        "/api/admissions/applications/application/choices/third/rejection-reversal",
        { method: "POST", body: { reason: "Senate upheld the appeal." } },
      ]);
      expect(showSuccess).toHaveBeenCalledWith("Rejection reversed");
    });

    it("keeps the reversal recoverable when cancelled or refused", async () => {
      programmes();
      await render();
      vi.mocked(Swal.fire).mockResolvedValueOnce({ isConfirmed: false } as any);
      await clickButton(wrapper, "Reverse rejection");
      expect(writes()).toHaveLength(0);
      vi.mocked(Swal.fire).mockResolvedValueOnce({
        isConfirmed: true,
        value: "Senate upheld the appeal.",
      } as any);
      context.request.mockRejectedValueOnce(new Error("An offer exists"));
      await clickButton(wrapper, "Reverse rejection");
      expect(context.showError).toHaveBeenCalledWith("Rejection not reversed", expect.any(String));
      expect(wrapper.findAll("button").some((b) => b.text() === "Reverse rejection")).toBe(true);
    });

    it("presents a reversed rejection in the routing history", async () => {
      workItem.reassignmentHistory = [
        {
          id: "reversal",
          rejectedProgrammeChoiceId: "choice",
          selectedProgrammeChoiceId: "choice",
          outcome: "REJECTION_REVERSED",
          evidenceJson: '{"policy":"ADR-0034","reason":"Senate upheld the appeal."}',
          routedByUserId: "admissions-user",
          routedAt: "2026-09-01T10:00:00Z",
        },
      ];
      await render();
      expect(wrapper.text()).toContain("Rejection Reversed");
      expect(wrapper.text()).toContain("Reopened");
      expect(wrapper.text()).toContain("ADR-0035");
      expect(wrapper.text()).toContain("Senate upheld the appeal.");
    });
  });
  it.each([true, false])("handles correction to draft confirmed=%s", async (confirmed) => {
    await render();
    vi.mocked(Swal.fire).mockResolvedValueOnce({
      isConfirmed: confirmed,
      value: "  Correct the identity number  ",
    } as any);
    await clickButton(wrapper, "Request applicant correction");
    expect(dialog().inputValidator("short")).toContain("required correction");
    expect(dialog().inputValidator("Correct the identity number")).toBeUndefined();
    if (confirmed) {
      expect(writes()[0]).toEqual([
        "/api/admissions/applications/application/return-to-draft",
        { method: "POST", body: { reason: "Correct the identity number" } },
      ]);
      expect(showSuccess).toHaveBeenCalledWith("Application returned to draft", expect.any(String));
    } else expect(writes()).toHaveLength(0);
  });
  it("keeps correction available after failure", async () => {
    await render();
    context.request.mockRejectedValueOnce(new Error("Locked by decision"));
    await clickButton(wrapper, "Request applicant correction");
    expect(context.showError).toHaveBeenCalledWith(
      "Application could not be returned to draft",
      "Locked by decision",
    );
  });
  it.each([
    ["Verify qualification", "VERIFIED", undefined],
    ["Reject qualification", "REJECTED", "  Unreadable result evidence  "],
  ] as const)("records %s with version and normalized evidence", async (label, decision, value) => {
    await render();
    vi.mocked(Swal.fire).mockResolvedValueOnce({ isConfirmed: true, value } as any);
    await clickButton(wrapper, label);
    expect(writes()[0]).toEqual([
      "/api/admissions/applications/application/qualifications/qualification/decision",
      { method: "POST", body: { decision, reason: value?.trim() || null, expectedVersion: 9 } },
    ]);
    expect(dialog().inputValidator("short")).toBe(
      decision === "REJECTED"
        ? "Record at least 10 characters explaining what must be corrected."
        : undefined,
    );
    expect(dialog().inputValidator("Detailed evidence checked")).toBeUndefined();
    expect(showSuccess).toHaveBeenCalledWith(
      decision === "VERIFIED" ? "Qualification verified" : "Qualification rejected",
      expect.any(String),
    );
  });
  it("does not decide cancelled qualifications and recovers conflicts", async () => {
    await render();
    vi.mocked(Swal.fire).mockResolvedValueOnce({ isConfirmed: false } as any);
    await clickButton(wrapper, "Reject qualification");
    expect(writes()).toHaveLength(0);
    context.request.mockRejectedValueOnce(new Error("Stale qualification"));
    await clickButton(wrapper, "Verify qualification");
    expect(context.showError).toHaveBeenCalledWith(
      "Qualification decision could not be recorded",
      "Stale qualification",
    );
  });
  it.each(["approve", "reject"] as const)(
    "audits identity correction %s and surfaces server failures",
    async (decision) => {
      workItem.workspace.identityNameCorrection = { id: "correction", status: "REQUESTED" };
      await render();
      const label =
        decision === "approve" ? "Approve identity correction" : "Reject identity correction";
      await clickButton(wrapper, label);
      expect(writes()[0]).toEqual([
        `/api/admissions/identity-name-corrections/correction/${decision}`,
        { method: "POST", body: { reason: "Evidence checked and approved" } },
      ]);
      expect(dialog().inputValidator("short")).toContain("audit trail");
      expect(dialog().inputValidator("Identity document checked")).toBeUndefined();
      expect(showSuccess).toHaveBeenCalledWith(
        decision === "approve" ? "Official name synchronized" : "Name correction rejected",
        expect.any(String),
      );
      context.request.mockRejectedValueOnce(new Error("Identity lock"));
      await clickButton(wrapper, label);
      expect(context.showError).toHaveBeenCalledWith(
        decision === "approve"
          ? "Official name could not be synchronized"
          : "Correction could not be rejected",
        "Identity lock",
      );
    },
  );
  it("cancels identity correction and ignores stale resolved child events", async () => {
    workItem.workspace.identityNameCorrection = { id: "correction", status: "REQUESTED" };
    await render();
    vi.mocked(Swal.fire).mockResolvedValueOnce({ isConfirmed: false } as any);
    await clickButton(wrapper, "Approve identity correction");
    expect(writes()).toHaveLength(0);
    workItem.workspace.identityNameCorrection.status = "APPROVED";
    await clickButton(wrapper, "Refresh");
    vi.mocked(Swal.fire).mockClear();
    wrapper.findComponent(IdentityPanel).vm.$emit("approve");
    await flushPromises();
    expect(Swal.fire).not.toHaveBeenCalled();
    expect(writes()).toHaveLength(0);
  });
});

describe("admissions document evidence review", () => {
  it("previews and verifies each qualification attachment using its own document version", async () => {
    workItem.workspace.documents.requirements = [
      documentFixture({
        requirementCode: "ACADEMIC_QUALIFICATIONS",
        requirementName: "Qualification evidence",
        documentId: null,
        evidenceDocuments: ["O Level", "A Level"].map((label, index) => ({
          label,
          qualificationSittingId: `sitting-${index}`,
          documentId: `certificate-${index}`,
          state: "PENDING",
          fileName: `${label}.png`,
          mimeType: "image/png",
          documentVersion: index + 3,
        })),
      }),
    ];
    const original = context.request.getMockImplementation()!;
    context.request.mockImplementation(async (path: string, options?: any) => {
      if (path.endsWith("/verify")) {
        const evidence = workItem.workspace.documents.requirements[0].evidenceDocuments.find(
          (item: any) => path.includes(item.documentId),
        );
        evidence.state = "VERIFIED";
        return {};
      }
      return original(path, options);
    });
    await render();
    for (const [index, label] of ["O Level", "A Level"].entries()) {
      await selectDocument(label);
      expect(context.request).toHaveBeenCalledWith(
        `/api/documents/uploads/certificate-${index}/download?disposition=inline`,
      );
      await clickButton(wrapper, "Verify");
      expect(writes().at(-1)).toEqual([
        `/api/documents/uploads/certificate-${index}/verify`,
        {
          method: "POST",
          body: { expectedVersion: index + 3, comment: "Evidence checked and approved" },
        },
      ]);
    }
  });
  it("switches among missing, rejected and uploaded evidence with clear preview states", async () => {
    workItem.workspace.documents.requirements.push(
      documentFixture({
        requirementCode: "MISSING",
        requirementName: "Missing certificate",
        documentId: null,
        state: "MISSING",
        fileName: null,
        mimeType: null,
        required: false,
      }),
      documentFixture({
        requirementCode: "REJECTED",
        requirementName: "Rejected evidence",
        documentId: "rejected",
        state: "REJECTED",
        rejectionReason: "Please upload a readable copy",
      }),
    );
    await render();
    await selectDocument("Missing certificate");
    expect(wrapper.text()).toContain("Optional upload missing");
    expect(wrapper.text()).toContain("No file uploaded");
    expect(wrapper.find('[data-testid="document-preview-frame"]').exists()).toBe(false);
    await selectDocument("Rejected evidence");
    expect(wrapper.text()).toContain("Please upload a readable copy");
    expect(wrapper.findAll("button").some((button) => button.text() === "Verify")).toBe(false);
    await selectDocument("Identity evidence");
    expect(wrapper.findAll("button").some((button) => button.text() === "Verify")).toBe(true);
  });
  it("recovers preview errors and handles missing files without network calls", async () => {
    const original = context.request.getMockImplementation()!;
    context.request.mockImplementation(async (path: string, options?: any) => {
      if (path.includes("uploads/")) throw new Error("Preview access expired");
      return original(path, options);
    });
    await render();
    expect(wrapper.text()).toContain("Preview unavailable");
    expect(wrapper.text()).toContain("Preview access expired");
    context.request.mockImplementation(original);
    await selectDocument("Identity evidence");
    expect(wrapper.text()).not.toContain("Preview access expired");
    workItem.workspace.documents.requirements = [
      documentFixture({ documentId: null, state: "MISSING", fileName: null }),
    ];
    await clickButton(wrapper, "Refresh");
    expect(wrapper.text()).toContain("Required upload missing");
    expect(wrapper.text()).toContain("No file uploaded");
  });
  it("keeps already-loaded evidence during refresh and clears previews when requirements disappear", async () => {
    await render();
    const previewCalls = () =>
      context.request.mock.calls.filter(([path]) => path.includes("disposition=inline"));
    expect(previewCalls()).toHaveLength(1);
    await clickButton(wrapper, "Refresh");
    expect(previewCalls()).toHaveLength(1);
    workItem.workspace.documents.requirements = [];
    await clickButton(wrapper, "Refresh");
    expect(wrapper.text()).toContain("No documents configured");
    expect(wrapper.find('[data-testid="document-preview-frame"]').exists()).toBe(false);
  });
  it("selects fallback uploaded evidence when pending files are absent", async () => {
    workItem.workspace.documents.requirements = [documentFixture({ state: "VERIFIED" })];
    workItem.workspace.documents.requiredDocumentsVerified = true;
    await render();
    expect(wrapper.find('[data-testid="document-preview-frame"]').exists()).toBe(true);
    expect(wrapper.findAll("button").some((button) => button.text() === "Verify")).toBe(false);
  });
  it.each([
    ["Verify", "verify", undefined],
    ["Reject", "reject", "  Replace unreadable evidence  "],
  ] as const)(
    "records %s with optimistic version and waits for projected decision",
    async (label, action, value) => {
      await render();
      vi.mocked(Swal.fire).mockResolvedValueOnce({ isConfirmed: true, value } as any);
      await clickButton(wrapper, label);
      expect(writes()[0]).toEqual([
        `/api/documents/uploads/document/${action}`,
        {
          method: "POST",
          body:
            action === "verify"
              ? { expectedVersion: 7, comment: null }
              : { expectedVersion: 7, reason: "Replace unreadable evidence" },
        },
      ]);
      expect(showSuccess).toHaveBeenCalledWith(
        action === "verify" ? "Document verified" : "Replacement requested",
        expect.any(String),
      );
      expect(wrapper.findAll("button").some((button) => button.text() === "Verify")).toBe(false);
      if (action === "reject") {
        expect(dialog().inputValidator("short")).toContain("10 characters");
        expect(dialog().inputValidator("Readable replacement required")).toBeUndefined();
      }
    },
  );
  it.each(["Verify", "Reject"])("preserves evidence when %s is cancelled", async (label) => {
    await render();
    vi.mocked(Swal.fire).mockResolvedValueOnce({ isConfirmed: false } as any);
    await clickButton(wrapper, label);
    expect(writes()).toHaveLength(0);
    expect(showSuccess).not.toHaveBeenCalled();
  });
  it("ignores pending-state actions without an uploaded document", async () => {
    workItem.workspace.documents.requirements = [documentFixture({ documentId: null })];
    await render();
    await clickButton(wrapper, "Verify");
    await clickButton(wrapper, "Reject");
    expect(Swal.fire).not.toHaveBeenCalled();
    expect(writes()).toHaveLength(0);
  });
  it("keeps document decisions recoverable after version conflicts", async () => {
    await render();
    context.request.mockRejectedValueOnce(new Error("Document version changed"));
    await clickButton(wrapper, "Verify");
    expect(context.showError).toHaveBeenCalledWith(
      "Document decision could not be recorded",
      "Document version changed",
    );
    expect(wrapper.findAll("button").some((button) => button.text() === "Verify")).toBe(true);
  });
  it("retries eventual document projection before reporting verification", async () => {
    vi.useFakeTimers();
    await render();
    const original = context.request.getMockImplementation()!;
    let projectedReads = 0;
    context.request.mockImplementation(async (path: string, options?: any) => {
      if (path.endsWith("/verify")) return {};
      if (path.startsWith("/api/admissions/work-items/")) {
        projectedReads++;
        if (projectedReads === 2) workItem.workspace.documents.requirements[0].state = "VERIFIED";
      }
      return original(path, options);
    });
    await clickButton(wrapper, "Verify");
    expect(showSuccess).not.toHaveBeenCalled();
    await vi.advanceTimersByTimeAsync(200);
    await flushPromises();
    expect(projectedReads).toBe(2);
    expect(showSuccess).toHaveBeenCalledWith("Document verified", expect.any(String));
  });
  it("downloads secure evidence with the original filename and isolates download errors", async () => {
    let clicked: HTMLAnchorElement | undefined;
    vi.spyOn(HTMLAnchorElement.prototype, "click").mockImplementation(function (
      this: HTMLAnchorElement,
    ) {
      clicked = this;
    });
    await render();
    await clickButton(wrapper, "Download");
    expect(context.request).toHaveBeenCalledWith("/api/documents/uploads/document/download");
    expect(clicked?.download).toBe("identity.pdf");
    expect(clicked?.rel).toBe("noopener noreferrer");
    expect(clicked?.href).toBe(previewDownload.downloadUrl);
    context.request.mockRejectedValueOnce(new Error("Download expired"));
    await clickButton(wrapper, "Download");
    expect(context.showError).toHaveBeenCalledWith(
      "Document could not be downloaded",
      "Download expired",
    );
  });
  it.each(["image/png", "application/pdf", "application/octet-stream"])(
    "expands %s evidence in a safe document container",
    async (mimeType) => {
      previewDownload.mimeType = mimeType;
      workItem.workspace.documents.requirements[0].fileName = null;
      await render();
      const popup = document.createElement("div");
      const heading = document.createElement("h2");
      const container = document.createElement("div");
      const host = document.createElement("div");
      host.dataset.expandedDocumentPreview = "";
      container.append(host);
      popup.append(heading, container);
      vi.mocked(Swal.getPopup).mockReturnValue(popup);
      vi.mocked(Swal.getTitle).mockReturnValue(heading);
      vi.mocked(Swal.getHtmlContainer).mockReturnValue(container);
      await clickButton(wrapper, "Expand preview");
      expect(dialog().title).toBe("Identity evidence");
      dialog().didOpen();
      if (mimeType.startsWith("image/")) {
        expect(wrapper.find('[data-testid="document-preview"] img').exists()).toBe(true);
        expect(host.querySelector("img")?.alt).toBe("Identity evidence expanded preview");
      } else if (mimeType === "application/pdf") {
        expect(host.querySelector("iframe")?.src).toBe(previewDownload.downloadUrl);
        dialog().willClose();
        expect(host.querySelector("iframe")?.src).toBe("about:blank");
      } else {
        expect(wrapper.text()).toContain("Inline preview is not available for this file type");
        expect(host.textContent).toContain("Download the document to review it.");
        vi.spyOn(HTMLAnchorElement.prototype, "click").mockImplementation(() => {});
        await clickButton(wrapper, "Download document");
        expect(context.request).toHaveBeenCalledWith("/api/documents/uploads/document/download");
      }
    },
  );
  it("tolerates preview dialog teardown before its host is mounted", async () => {
    await render();
    await clickButton(wrapper, "Expand preview");
    expect(() => dialog().didOpen()).not.toThrow();
    expect(() => dialog().willClose()).not.toThrow();
  });
});

describe("admissions offer document operations", () => {
  it.each(["", "Complete the final examination"])(
    "saves offer terms with condition text %s",
    async (conditions) => {
      offerFixture();
      enable("UPDATE_OFFER");
      await render();
      const type = document.createElement("select");
      type.id = "offer-type";
      const option = document.createElement("option");
      option.value = "CONDITIONAL";
      type.append(option);
      const textarea = document.createElement("textarea");
      textarea.id = "offer-conditions";
      textarea.value = conditions;
      document.body.append(type, textarea);
      vi.mocked(Swal.fire).mockImplementationOnce(
        async (options: any) => ({ isConfirmed: true, value: options.preConfirm() }) as any,
      );
      await clickButton(wrapper, "Edit offer terms");
      expect(writes()[0]).toEqual([
        "/api/admissions/offers/offer",
        { method: "PUT", body: { offerType: "CONDITIONAL", conditionsText: conditions || null } },
      ]);
      expect(dialog().html).toContain("AUG-2026");
    },
  );
  it.each([{ isConfirmed: false }, { isConfirmed: true, value: null }])(
    "leaves offer terms unchanged when dialog returns %j",
    async (result) => {
      offerFixture();
      enable("UPDATE_OFFER");
      await render();
      vi.mocked(Swal.fire).mockResolvedValueOnce(result as any);
      await clickButton(wrapper, "Edit offer terms");
      expect(writes()).toHaveLength(0);
    },
  );
  it("reports offer update errors and uses intake fallback in terms", async () => {
    offerFixture();
    enable("UPDATE_OFFER");
    workItem.workspace.application.intakeCode = null;
    await render();
    vi.mocked(Swal.fire).mockResolvedValueOnce({
      isConfirmed: true,
      value: { type: "FIRM", conditions: "" },
    } as any);
    context.request.mockRejectedValueOnce(new Error("Offer locked"));
    await clickButton(wrapper, "Edit offer terms");
    expect(dialog().html).toContain("the intake");
    expect(context.showError).toHaveBeenCalledWith(
      "Offer terms could not be saved",
      "Offer locked",
    );
  });
  it("confirms publication and audits email retries", async () => {
    offerFixture();
    enable("PUBLISH_AND_SEND", "RETRY_EMAIL");
    workItem.publications = [{ emailStatus: "FAILED" }];
    await render();
    expect(wrapper.text()).toContain("Published · Failed");
    confirmAction.mockResolvedValueOnce(false);
    await clickButton(wrapper, "Publish and send");
    expect(writes()).toHaveLength(0);
    await clickButton(wrapper, "Publish and send");
    expect(writes()[0]).toEqual([
      "/api/admissions/offers/offer/publish-and-send",
      { method: "POST" },
    ]);
    await clickButton(wrapper, "Retry email");
    expect(writes()[1]).toEqual([
      "/api/admissions/offers/offer/email-retry",
      { method: "POST", body: { reason: "Evidence checked and approved" } },
    ]);
    expect(dialog().inputValidator("short")).toContain("10 characters");
    expect(dialog().inputValidator("Retry delivery after bounce")).toBeUndefined();
  });
  it("cancels email retries and recommendation returns", async () => {
    offerFixture();
    enable("RETRY_EMAIL", "RETURN_ACADEMIC_RECOMMENDATION");
    await render();
    vi.mocked(Swal.fire).mockResolvedValue({ isConfirmed: false } as any);
    await clickButton(wrapper, "Retry email");
    await clickButton(wrapper, "Return to academic reviewer");
    expect(writes()).toHaveLength(0);
  });
  it.each([
    ["Preview offer letter", "inline"],
    ["Download offer letter", "attachment"],
  ] as const)(
    "opens %s from the stored document without retaining opener access",
    async (label, disposition) => {
      offerFixture();
      const tab = previewTab();
      await render();
      await clickButton(wrapper, label);
      expect(context.request).toHaveBeenCalledWith(
        `/api/documents/official/download?disposition=${disposition}`,
      );
      expect(tab.opener).toBeNull();
      expect(tab.location.href).toBe(previewDownload.downloadUrl);
      expect(tab.close).not.toHaveBeenCalled();
    },
  );
  it("handles popup blocking before fetching the official PDF", async () => {
    offerFixture();
    vi.spyOn(window, "open").mockReturnValue(null);
    await render();
    await clickButton(wrapper, "Preview offer letter");
    expect(context.showError).toHaveBeenCalledWith(
      "Offer letter could not be opened",
      expect.stringContaining("blocked"),
    );
    expect(context.request).not.toHaveBeenCalledWith(
      "/api/documents/official/download?disposition=inline",
    );
  });
  it("closes a failed official-document tab and reports missing stored letters", async () => {
    offerFixture();
    const tab = previewTab();
    await render();
    context.request.mockRejectedValueOnce(new Error("Official file unavailable"));
    await clickButton(wrapper, "Preview offer letter");
    expect(tab.close).toHaveBeenCalledOnce();
    expect(context.showError).toHaveBeenCalledWith(
      "Offer letter could not be opened",
      "Official file unavailable",
    );
    workItem.documentVersions = [{ status: "FAILED", generatedDocumentId: null }];
    await clickButton(wrapper, "Refresh");
    expect(wrapper.text()).toContain("Offer letter not available");
    expect(
      wrapper.findAll("button").some((button) => button.text() === "Preview offer letter"),
    ).toBe(false);
  });
  it("generates a stored offer letter and redirects the tab to its secure URL", async () => {
    offerFixture();
    enable("GENERATE_OFFER_DOCUMENT");
    const tab = previewTab();
    await render();
    await clickButton(wrapper, "Generate and preview offer letter");
    expect(writes()[0]).toEqual([
      "/api/admissions/offers/offer/document-generation",
      { method: "POST" },
    ]);
    expect(tab.location.href).toBe(previewDownload.downloadUrl);
    expect(tab.opener).toBeNull();
  });
  it("reports blocked previews after successful generation without discarding the stored PDF", async () => {
    offerFixture();
    enable("GENERATE_OFFER_DOCUMENT");
    vi.spyOn(window, "open").mockReturnValue(null);
    await render();
    await clickButton(wrapper, "Generate and preview offer letter");
    expect(context.showError).toHaveBeenCalledWith(
      "Offer letter generated",
      expect.stringContaining("blocked"),
    );
    expect(wrapper.text()).toContain("Preview offer letter");
  });
  it.each(["Renderer rejected template", null])(
    "reports failed offer generation with reason %s and closes its tab",
    async (failureReason) => {
      offerFixture();
      enable("GENERATE_OFFER_DOCUMENT");
      workItem.documentVersions[0].status = "FAILED";
      workItem.documentVersions[0].failureReason = failureReason;
      const tab = previewTab();
      await render();
      await clickButton(wrapper, "Generate and preview offer letter");
      expect(context.showError).toHaveBeenCalledWith(
        "Offer letter could not be generated",
        failureReason || "The offer-letter PDF generation failed.",
      );
      expect(tab.close).toHaveBeenCalledOnce();
    },
  );
  it("rejects a stored generation without a document reference", async () => {
    offerFixture();
    enable("GENERATE_OFFER_DOCUMENT");
    workItem.documentVersions[0].generatedDocumentId = null;
    const tab = previewTab();
    await render();
    await clickButton(wrapper, "Generate and preview offer letter");
    expect(context.showError).toHaveBeenCalledWith(
      "Offer letter could not be generated",
      "The generated offer letter was stored without a document reference.",
    );
    expect(tab.close).toHaveBeenCalledOnce();
  });
  it("polls a queued generation until its exact version is stored", async () => {
    vi.useFakeTimers();
    offerFixture();
    enable("GENERATE_OFFER_DOCUMENT");
    workItem.documentVersions = [{ version: 1, status: "STORED", generatedDocumentId: "old" }];
    const tab = previewTab();
    await render();
    await clickButton(wrapper, "Generate and preview offer letter");
    expect(tab.location.href).toBe("about:blank");
    workItem.documentVersions.push({
      version: 3,
      status: "STORED",
      generatedDocumentId: "official",
    });
    await vi.advanceTimersByTimeAsync(1000);
    await flushPromises();
    expect(tab.location.href).toBe(previewDownload.downloadUrl);
    expect(context.showError).not.toHaveBeenCalled();
  });
  it("ends bounded polling when PDF generation never finishes", async () => {
    vi.useFakeTimers();
    offerFixture();
    enable("GENERATE_OFFER_DOCUMENT");
    workItem.documentVersions = [];
    const tab = previewTab();
    await render();
    await clickButton(wrapper, "Generate and preview offer letter");
    await vi.advanceTimersByTimeAsync(30000);
    await flushPromises();
    expect(context.showError).toHaveBeenCalledWith(
      "Offer letter could not be generated",
      "The offer letter is still being generated. Select Retry to check its status.",
    );
    expect(tab.close).toHaveBeenCalledOnce();
    expect(
      context.request.mock.calls.filter(
        ([path]) => path === "/api/admissions/work-items/application",
      ),
    ).toHaveLength(1);
    expect(
      context.request.mock.calls.filter(([path]) =>
        path.endsWith("/offers/offer/documents/generated"),
      ),
    ).toHaveLength(30);
  });
  it("lets staff inspect history and cancels pending checks on navigation", async () => {
    vi.useFakeTimers();
    offerFixture();
    enable("GENERATE_OFFER_DOCUMENT");
    workItem.documentVersions = [];
    const tab = previewTab();
    await render();
    await clickButton(wrapper, "View document history");
    expect(context.request).toHaveBeenCalledWith(
      "/api/admissions/work-items/application/offers/offer/documents?page=0&size=25",
    );
    await clickButton(wrapper, "Generate and preview offer letter");
    expect((wrapper.vm as any).workflowActionLoading).toBe(false);
    route.params.applicationId = "other";
    await flushPromises();
    await vi.advanceTimersByTimeAsync(1800);
    expect(tab.close).toHaveBeenCalledOnce();
    expect(writes()).toHaveLength(1);
    expect(
      context.request.mock.calls.filter(([path]) => path.endsWith("/documents/generated")),
    ).toHaveLength(1);
  });
  it("resumes a pending document on opening the case without repeating generation", async () => {
    vi.useFakeTimers();
    offerFixture();
    enable("GENERATE_OFFER_DOCUMENT");
    workItem.documentVersions = [{ id: "generated", version: 3, status: "REQUESTED" }];
    await render();
    expect(wrapper.get('[data-testid="next-admissions-action"]').text()).toContain(
      "Preparing offer letter version 3",
    );
    workItem.documentVersions[0].status = "STORED";
    workItem.documentVersions[0].generatedDocumentId = "official";
    await vi.advanceTimersByTimeAsync(1000);
    await flushPromises();
    expect(wrapper.text()).toContain("Offer letter version 3 is ready");
    expect(writes()).toHaveLength(0);
  });
  it("rechecks one interrupted status request without issuing a second generation command", async () => {
    offerFixture();
    enable("GENERATE_OFFER_DOCUMENT");
    const tab = previewTab();
    const normal = context.request.getMockImplementation()!;
    let reads = 0;
    context.request.mockImplementation(async (path: string, options?: any) => {
      if (path.endsWith("/documents/generated") && ++reads === 1) throw Error("Disconnected");
      return normal(path, options);
    });
    await render();
    await clickButton(wrapper, "Generate and preview offer letter");
    expect(tab.close).toHaveBeenCalledOnce();
    expect(wrapper.text()).toContain("Disconnected");
    await clickButton(wrapper, "Retry");
    expect(writes()).toHaveLength(1);
    expect(reads).toBe(2);
    expect(wrapper.text()).toContain("Offer letter version 3 is ready");
  });
  it("clears a failed status check when a manual case refresh confirms completion", async () => {
    offerFixture();
    enable("GENERATE_OFFER_DOCUMENT");
    workItem.documentVersions = [{ id: "generated", version: 3, status: "REQUESTED" }];
    const normal = context.request.getMockImplementation()!;
    context.request.mockImplementation(async (path: string, options?: any) => {
      if (path.endsWith("/documents/generated")) throw Error("Status unavailable");
      return normal(path, options);
    });
    await render();
    expect(wrapper.text()).toContain("Status unavailable");
    workItem.documentVersions[0].status = "STORED";
    workItem.documentVersions[0].generatedDocumentId = "official";
    await clickButton(wrapper, "Refresh");
    expect(wrapper.text()).not.toContain("Status unavailable");
    expect(wrapper.text()).toContain("Offer letter version 3 is ready");
    expect(writes()).toHaveLength(0);
  });
  it("retains paging controls and exposes history retrieval errors", async () => {
    offerFixture();
    await render();
    const vm = wrapper.vm as unknown as { loadOfferHistory: (page: number) => Promise<void> };
    await vm.loadOfferHistory(2);
    expect(context.request).toHaveBeenCalledWith(
      "/api/admissions/work-items/application/offers/offer/documents?page=1&size=25",
    );
    context.request.mockRejectedValueOnce(Error("History unavailable"));
    await vm.loadOfferHistory(1);
    expect(context.showError).toHaveBeenCalledWith(
      "Document history unavailable",
      "History unavailable",
    );
    await clickButton(wrapper, "Hide document history");
    expect(wrapper.text()).toContain("View document history");
  });
  it.each([true, false])(
    "discards a superseded case refresh after navigation, rejected=%s",
    async (rejected) => {
      offerFixture();
      await render();
      const oldCase = structuredClone(workItem);
      const pending = Promise.withResolvers<unknown>();
      context.request.mockReturnValueOnce(pending.promise);
      await clickButton(wrapper, "Refresh");
      workItem.offer.offerNumber = "REPLACEMENT-CASE";
      route.params.applicationId = "replacement";
      await flushPromises();
      if (rejected) pending.reject(Error("Superseded case failed"));
      else pending.resolve(oldCase);
      await flushPromises();
      expect(wrapper.text()).toContain("REPLACEMENT-CASE");
      expect(wrapper.text()).not.toContain("Superseded case failed");
      expect(wrapper.text()).not.toContain("OFFER-001");
    },
  );
  it.each([true, false])(
    "drops obsolete document history after the offer changes, rejected=%s",
    async (rejected) => {
      offerFixture();
      await render();
      const oldHistory = Promise.withResolvers<unknown>();
      context.request.mockReturnValueOnce(oldHistory.promise);
      await clickButton(wrapper, "View document history");
      workItem.offer = { id: "reissued", offerNumber: "OFFER-002" };
      workItem.documentVersions = [];
      await clickButton(wrapper, "Refresh");
      context.request.mockResolvedValueOnce({ items: [], totalElements: 0 });
      await clickButton(wrapper, "View document history");
      if (rejected) oldHistory.reject(Error("Expired request"));
      else
        oldHistory.resolve({
          items: [{ version: 5, status: "STORED", documentNumber: "OLD-LETTER" }],
          totalElements: 1,
        });
      await flushPromises();
      expect(context.showError).not.toHaveBeenCalled();
      expect(wrapper.text()).not.toContain("OLD-LETTER");
      expect(wrapper.text()).toContain("No document versions.");
    },
  );
  it.each([
    "document-generation",
    "documents/generated",
    "documents/official/download?disposition=inline",
  ])("prevents a delayed %s response from opening another case's letter", async (endpoint) => {
    offerFixture();
    enable("GENERATE_OFFER_DOCUMENT");
    const tab = previewTab();
    const normal = context.request.getMockImplementation()!;
    const pending = Promise.withResolvers<unknown>();
    context.request.mockImplementation((path: string, options?: unknown) =>
      path.endsWith(endpoint) ? pending.promise : normal(path, options),
    );
    await render();
    await clickButton(wrapper, "Generate and preview offer letter");
    expect(context.request.mock.calls.some(([path]) => path.endsWith(endpoint))).toBe(true);
    workItem.offer = null;
    workItem.documentVersions = [];
    route.params.applicationId = "new-case";
    await flushPromises();
    pending.resolve({
      id: "generated",
      status: "STORED",
      generatedDocumentId: "old",
      downloadUrl: "https://example.org/old-letter",
    });
    await flushPromises();
    expect(tab.close).toHaveBeenCalledOnce();
    expect(tab.location.href).toBe("about:blank");
    expect(context.showError).not.toHaveBeenCalled();
    expect(writes()).toHaveLength(1);
  });
  it("ignores a failed status read after leaving the case", async () => {
    offerFixture();
    enable("GENERATE_OFFER_DOCUMENT");
    const tab = previewTab();
    const pending = Promise.withResolvers<unknown>();
    await render();
    context.request.mockResolvedValueOnce({ id: "generated" }).mockReturnValueOnce(pending.promise);
    await clickButton(wrapper, "Generate and preview offer letter");
    route.params.applicationId = "new-case";
    await flushPromises();
    pending.reject(Error("Obsolete failure"));
    await flushPromises();
    expect(context.showError).not.toHaveBeenCalled();
    expect(tab.close).toHaveBeenCalledOnce();
  });
  it("rejects a mismatched stored letter even if it carries a working document reference", async () => {
    offerFixture();
    enable("GENERATE_OFFER_DOCUMENT");
    const tab = previewTab();
    await render();
    context.request.mockResolvedValueOnce({ id: "generated" }).mockResolvedValueOnce({
      id: "someone-else",
      status: "STORED",
      generatedDocumentId: "other-file",
    });
    await clickButton(wrapper, "Generate and preview offer letter");
    expect(context.showError).toHaveBeenCalledWith(
      "Offer letter could not be generated",
      "The returned document reference does not match this request.",
    );
    expect(context.request).not.toHaveBeenCalledWith(expect.stringContaining("other-file"));
    expect(tab.close).toHaveBeenCalledOnce();
  });
  it.each(["Template is invalid", null])(
    "reports a failed refresh after an interrupted poll, reason=%s",
    async (failureReason) => {
      offerFixture();
      enable("GENERATE_OFFER_DOCUMENT");
      workItem.documentVersions = [{ id: "generated", version: 3, status: "REQUESTED" }];
      const normal = context.request.getMockImplementation()!;
      context.request.mockImplementation(async (path: string, options?: unknown) => {
        if (path.endsWith("/documents/generated")) throw Error("Disconnected");
        return normal(path, options);
      });
      await render();
      workItem.documentVersions[0] = {
        id: "generated",
        version: 3,
        status: "FAILED",
        failureReason,
      };
      await clickButton(wrapper, "Refresh");
      expect(wrapper.text()).toContain(failureReason || "The offer-letter PDF generation failed.");
      expect(wrapper.text()).not.toContain("Disconnected");
      expect(writes()).toHaveLength(0);
    },
  );
  it("refreshes the open history once and preserves the stored PDF when preview fails", async () => {
    offerFixture();
    enable("GENERATE_OFFER_DOCUMENT");
    const tab = previewTab();
    const normal = context.request.getMockImplementation()!;
    context.request.mockImplementation(async (path: string, options?: unknown) => {
      if (path.endsWith("download?disposition=inline")) throw Error("Preview unavailable");
      return normal(path, options);
    });
    await render();
    await clickButton(wrapper, "View document history");
    await clickButton(wrapper, "Generate and preview offer letter");
    expect(
      context.request.mock.calls.filter(([path]) => path.includes("offer/documents?page=")),
    ).toHaveLength(2);
    expect(context.showError).toHaveBeenCalledWith(
      "Offer letter could not be opened",
      "Preview unavailable",
    );
    expect(wrapper.text()).toContain("Offer letter version 3 is ready");
    expect(tab.close).toHaveBeenCalledOnce();
  });
  it("downloads the chosen historical PDF and shows a reason for failed versions", async () => {
    offerFixture();
    const tab = previewTab();
    await render();
    context.request.mockResolvedValueOnce({
      items: [
        { id: "failed", version: 2, status: "FAILED", failureReason: "Old template error" },
        {
          id: "earlier",
          version: 1,
          status: "STORED",
          generatedDocumentId: "old-file",
          documentNumber: "LETTER-001",
        },
      ],
      totalElements: 2,
    });
    await clickButton(wrapper, "View document history");
    const history = wrapper.get('[aria-label="Document history"]');
    expect(history.text()).toContain("Old template error");
    expect(history.text()).toContain("LETTER-001");
    await history
      .findAll("button")
      .find((button) => button.text() === "Download")!
      .trigger("click");
    await flushPromises();
    expect(context.request).toHaveBeenCalledWith(
      "/api/documents/old-file/download?disposition=attachment",
    );
    expect(tab.location.href).toBe(previewDownload.downloadUrl);
  });
  it("ignores stale server offer actions when no offer exists", async () => {
    enable("UPDATE_OFFER", "GENERATE_OFFER_DOCUMENT", "PUBLISH_AND_SEND", "RETRY_EMAIL");
    await render();
    for (const label of [
      "Edit offer terms",
      "Generate and preview offer letter",
      "Publish and send",
      "Retry email",
    ])
      await clickButton(wrapper, label);
    expect(writes()).toHaveLength(0);
    expect(Swal.fire).not.toHaveBeenCalled();
    expect(confirmAction).not.toHaveBeenCalled();
  });
});

describe("verify all applicant details", () => {
  it("verifies each distinct pending document and captured sitting after one confirmation", async () => {
    workItem.workspace.documents.requirements.push(documentFixture({ requirementCode: "ALSO_ID" }));
    await render();
    await clickButton(wrapper, "Verify all details");
    expect(Swal.fire).toHaveBeenCalledTimes(1);
    expect(
      writes().filter(([path]) => path === "/api/documents/uploads/document/verify"),
    ).toHaveLength(1);
    expect(writes()).toContainEqual([
      "/api/admissions/applications/application/qualifications/qualification/decision",
      {
        method: "POST",
        body: { decision: "VERIFIED", reason: "Evidence checked and approved", expectedVersion: 9 },
      },
    ]);
  });

  it("makes no changes when the evidence confirmation is cancelled", async () => {
    vi.mocked(Swal.fire).mockResolvedValue({ isConfirmed: false } as any);
    await render();
    await clickButton(wrapper, "Verify all details");
    expect(writes()).toEqual([]);
  });

  it("does not expose bulk verification to a reviewer without application review permission", async () => {
    permissions.delete("ADMISSIONS_APPLICATION_REVIEW");
    await render();
    expect(wrapper.text()).not.toContain("Verify all details");
  });
});

describe("bulk verification recovery", () => {
  it("leaves missing and rejected evidence unchanged and verifies only captured sittings", async () => {
    workItem.workspace.documents.requirements = [
      documentFixture({ state: "MISSING", documentId: null }),
      documentFixture({ state: "REJECTED", documentId: "rejected" }),
    ];
    workItem.workspace.qualifications.push(
      qualificationFixture({ id: "verified", verificationStatus: "VERIFIED" }),
    );
    vi.mocked(Swal.fire).mockResolvedValue({ isConfirmed: true, value: "" } as any);
    await render();
    await clickButton(wrapper, "Verify all details");
    expect(writes()).toEqual([
      [
        "/api/admissions/applications/application/qualifications/qualification/decision",
        { method: "POST", body: { decision: "VERIFIED", reason: null, expectedVersion: 9 } },
      ],
      ["/api/admissions/applications/application/verification/recheck", { method: "POST" }],
    ]);
  });

  it("stops on a rejected write, refreshes saved decisions and reports partial completion", async () => {
    const original = context.request.getMockImplementation()!;
    context.request.mockImplementation(async (path, options) => {
      if (String(path).endsWith("/decision"))
        throw new Error("Evidence changed; refresh before retrying.");
      return original(path, options);
    });
    await render();
    await clickButton(wrapper, "Verify all details");
    expect(workItem.workspace.documents.requirements[0].state).toBe("VERIFIED");
    expect(writes().some(([path]) => String(path).endsWith("verification/recheck"))).toBe(false);
    expect(context.showError).toHaveBeenCalledWith(
      "Verification could not be completed",
      expect.stringContaining("completed decisions are retained"),
    );
    expect(showSuccess).not.toHaveBeenCalled();
  });

  it.each(["SUBMITTED", "UNDER_REVIEW", "ELIGIBLE"])(
    "retries interrupted %s progression without reverifying evidence",
    async (status) => {
      workItem.workspace.application.status = status;
      workItem.workspace.qualifications = [
        qualificationFixture({ verificationStatus: "VERIFIED" }),
      ];
      workItem.workspace.documents.requirements = [documentFixture({ state: "VERIFIED" })];
      await render();
      expect(wrapper.text()).not.toContain("Verify all details");
      await clickButton(wrapper, "Recheck progression");
      expect(writes()).toEqual([
        ["/api/admissions/applications/application/verification/recheck", { method: "POST" }],
      ]);
    },
  );

  it("does not verify withdrawn applications or academic recommendation workspaces", async () => {
    workItem.workspace.application.status = "WITHDRAWN";
    await render();
    expect(wrapper.text()).not.toContain("Verify all details");
    wrapper.unmount();
    workItem.workspace.application.status = "SUBMITTED";
    route.query.academicReviewAssignmentId = "review";
    await render();
    expect(wrapper.text()).not.toContain("Verify all details");
    expect(wrapper.text()).not.toContain("Recheck progression");
  });
});

describe("confidential reference duties and offer conditions", () => {
  function nominatedReferee(invitationStatus = "SUBMITTED", verificationStatus = "PENDING") {
    workItem.workspace.application.status = "DRAFT";
    workItem.workspace.referees = [
      {
        id: "referee",
        fullName: "Research supervisor",
        invitationId: "invitation",
        invitationVersion: 4,
        invitationStatus,
        verificationStatus,
        organisation: "Research Institute",
        email: "supervisor@example.test",
        referenceComments: invitationStatus === "SUBMITTED" ? "Confidential evaluation" : null,
        rejectionReason: verificationStatus === "REJECTED" ? "Missing evidence" : null,
      },
    ];
  }

  it.each([
    ["Verify reference", "SUBMITTED", "PENDING", "VERIFIED", "review"],
    ["Reject reference", "SUBMITTED", "PENDING", "REJECTED", "review"],
    ["Follow up with referee", "SENT", "PENDING", null, "follow-up"],
    ["Follow up with referee", "SUBMITTED", "REJECTED", null, "follow-up"],
  ] as const)(
    "saves %s for a %s/%s invitation",
    async (button, invitation, verification, decision, endpoint) => {
      nominatedReferee(invitation, verification);
      permissions = new Set(["ADMISSIONS_CASE_READ", "ADMISSIONS_REFERENCE_VERIFY"]);
      await render();
      vi.mocked(Swal.fire).mockResolvedValueOnce({ isConfirmed: false } as any);
      await clickButton(wrapper, button);
      expect(writes()).toHaveLength(0);
      await clickButton(wrapper, button);
      expect(writes()).toEqual([
        [
          "/api/admissions/applications/application/reference-invitations/invitation/" + endpoint,
          {
            method: "POST",
            body: {
              expectedVersion: 4,
              ...(decision ? { decision, note: "Evidence checked and approved" } : {}),
            },
          },
        ],
      ]);
      if (decision) {
        expect(dialog().inputValidator(" ")).toBe(
          decision === "REJECTED" ? "Enter a rejection reason." : undefined,
        );
        expect(dialog().inputValidator("Evidence checked")).toBeUndefined();
      }
    },
  );

  it.each([["ADMISSIONS_CASE_READ"], ["ADMISSIONS_REFERENCE_VERIFY"]])(
    "requires both case and reference duties with %s",
    async (permission) => {
      nominatedReferee();
      permissions = new Set([permission]);
      await render();
      expect(wrapper.text()).not.toContain("Verify reference");
      expect(wrapper.text()).not.toContain("Reject reference");
    },
  );

  function pendingCondition(status = "SENT") {
    offerFixture();
    workItem.offer.status = status;
    workItem.offer.conditions = [
      {
        id: "transcript",
        description: "Supply transcript",
        status: "PENDING",
        dueDate: "2027-01-12",
        resolutionNotes: null,
      },
    ];
  }

  it.each([
    ["Verify condition", "SENT", "SATISFIED", "Evidence checked"],
    ["Waive condition", "ACCEPTED", "WAIVED", "Authority and reason for waiver"],
  ])("records %s against the specific condition", async (button, status, resolution, label) => {
    pendingCondition(status);
    permissions = new Set(["ADMISSIONS_OFFER_MANAGE"]);
    await render();
    expect(wrapper.text()).toContain("2027-01-12");
    vi.mocked(Swal.fire).mockResolvedValueOnce({ isConfirmed: false } as any);
    await clickButton(wrapper, button);
    expect(writes()).toHaveLength(0);
    await clickButton(wrapper, button);
    expect(dialog().inputLabel).toBe(label);
    expect(dialog().inputValidator(" ")).toMatch(/evidence or authority/);
    expect(dialog().inputValidator("Evidence checked")).toBeUndefined();
    expect(writes()).toEqual([
      [
        "/api/admissions/offers/offer/conditions/transcript/resolve",
        { method: "POST", body: { resolution, notes: "Evidence checked and approved" } },
      ],
    ]);
  });

  it.each([
    ["APPROVED", "PENDING", false, true],
    ["SENT", "WAIVED", false, true],
    ["ACCEPTED", "PENDING", true, true],
    ["SENT", "PENDING", false, false],
  ] as const)(
    "hides resolution for %s/%s amendment %s with review duty %s",
    async (offerStatus, conditionStatus, amendment, authorised) => {
      pendingCondition(offerStatus);
      workItem.offer.conditions[0].status = conditionStatus;
      workItem.offer.conditions[0].resolutionNotes = "Decision on file";
      workItem.offer.amendmentPending = amendment;
      if (!authorised) permissions = new Set(["ADMISSIONS_CASE_READ"]);
      await render();
      expect(wrapper.text()).toContain("Decision on file");
      expect(wrapper.text()).not.toContain("Waive condition");
    },
  );

  it("preserves each existing deadline when a second condition is added and dated", async () => {
    pendingCondition("DRAFT");
    workItem.offer.offerType = "CONDITIONAL";
    enable("UPDATE_OFFER");
    await render();
    vi.mocked(Swal.fire).mockImplementationOnce(async (options: any) => {
      document.body.insertAdjacentHTML("beforeend", options.html);
      options.didOpen();
      const descriptions = document.querySelector<HTMLTextAreaElement>("#offer-conditions")!;
      const type = document.querySelector<HTMLSelectElement>("#offer-type")!;
      expect(descriptions.value).toBe("Supply transcript");
      type.value = "FIRM";
      type.dispatchEvent(new Event("change"));
      expect(descriptions.disabled).toBe(true);
      type.value = "CONDITIONAL";
      type.dispatchEvent(new Event("change"));
      descriptions.value += "\nNew reference\nUndated evidence";
      descriptions.dispatchEvent(new Event("input"));
      const dates = document.querySelectorAll<HTMLInputElement>("#offer-condition-due-dates input");
      expect(dates[0]!.value).toBe("2027-01-12");
      dates[1]!.value = "2027-01-20";
      dates[1]!.dispatchEvent(new Event("input"));
      return { isConfirmed: true, value: options.preConfirm() } as any;
    });
    await clickButton(wrapper, "Edit offer terms");
    expect(writes()[0]![1].body.conditions).toEqual([
      { description: "Supply transcript", dueDate: "2027-01-12" },
      { description: "New reference", dueDate: "2027-01-20" },
      { description: "Undated evidence", dueDate: null },
    ]);
  });
});

describe("application payment verification", () => {
  const financePath = "/api/finance/application-payment-references";
  const fee = {
    id: "finance-id",
    applicationId: "application",
    reference: "PAY/001",
    amountDue: 20,
    currencyCode: "USD",
    ratingStatus: "RATED",
    status: "PENDING",
    workflowCleared: false,
  };
  const attempt = { id: "mobile", reference: "PAY/001/2", phoneEnding: "1234", state: "PENDING" };
  beforeEach(() => {
    workItem.workspace.documents.requirements = [];
    workItem.workspace.workflowProgress.currentStageCode = "VERIFICATION";
    workItem.workspace.workflowProgress.stages[0].state = "CURRENT";
    workItem.workspace.workflowProgress.stages[1].state = "PENDING";
    permissions.add("FINANCE_APPLICATION_PAYMENT_READ");
    permissions.add("FINANCE_APPLICATION_PAYMENT_CONFIRM");
    Object.assign(workItem.workspace.application, {
      status: "SUBMITTED",
      paymentRequired: true,
      paymentClearanceStatus: "PENDING",
      payment: { ...fee, financePaymentReferenceId: fee.id },
    });
  });

  it.each([
    "reader",
    "confirm only",
    "recommendation",
    "WAIVED",
    "NOT_REQUIRED",
    "PAID",
    "EXPIRED",
    "missing",
  ])("does not offer payment verification for %s", async (scenario) => {
    const application = workItem.workspace.application;
    if (scenario === "reader") permissions.delete("FINANCE_APPLICATION_PAYMENT_CONFIRM");
    else if (scenario === "confirm only") permissions.delete("FINANCE_APPLICATION_PAYMENT_READ");
    else if (scenario === "recommendation") route.query.academicReviewAssignmentId = "assignment";
    else if (scenario === "missing") application.payment = null;
    else if (scenario === "EXPIRED") application.payment.status = scenario;
    else application.paymentClearanceStatus = scenario;
    await render();
    expect(wrapper.text()).not.toContain("Verify payment");
    const handoff = ["reader", "confirm only", "recommendation"].includes(scenario);
    expect(context.request.mock.calls.map(([path]) => path)).toEqual([
      "/api/admissions/work-items/application",
      ...(handoff ? ["/api/core/admissions/action-staff?task=PAYMENT"] : []),
    ]);
  });

  async function openPayment(options: { proofError?: boolean; mobileError?: boolean } = {}) {
    await render();
    context.request.mockResolvedValueOnce(fee);
    if (options.proofError) context.request.mockRejectedValueOnce(Error("denied"));
    else
      context.request.mockResolvedValueOnce({
        items: [{ id: "proof", originalFileName: "statement.pdf", verificationStatus: "PENDING" }],
        totalElements: 1,
      });
    if (options.mobileError) context.request.mockRejectedValueOnce(Error("offline"));
    else
      context.request.mockResolvedValueOnce({
        items: [{ ...attempt, reference: "PAY/0019", phoneEnding: "9999" }, attempt],
      });
    await clickButton(wrapper, "Verify payment");
  }

  async function fillStatement(amount = "20") {
    const form = wrapper.get('[role="dialog"] form');
    const inputs = form.findAll("input");
    for (const [index, value] of [" BANK-42 ", amount, "usd", "2026-12-01T13:00"].entries())
      await inputs[index]!.setValue(value);
    return form;
  }

  it("reviews evidence and posts only a matching statement entry for this application", async () => {
    await openPayment();
    expect(context.request).toHaveBeenCalledWith(financePath + "/lookup?reference=PAY%2F001");
    expect(context.request).toHaveBeenCalledWith(
      expect.stringMatching(
        /uploads\?.*ownerType=FINANCE_RECORD&ownerId=finance-id&documentTypeCode=PROOF_OF_PAYMENT/,
      ),
    );
    expect(wrapper.text()).toContain("statement.pdf");
    expect(wrapper.text()).not.toContain(fee.reference);
    expect(wrapper.text().match(/APP-001/g)).toHaveLength(1);
    expect(writes()).toHaveLength(0);
    const form = await fillStatement("19");
    await form.trigger("submit");
    expect(confirmAction).not.toHaveBeenCalled();
    await form.findAll("input")[1]!.setValue("20");
    confirmAction.mockResolvedValueOnce(false);
    await form.trigger("submit");
    await flushPromises();
    expect(writes()).toHaveLength(0);
    expect(confirmAction).toHaveBeenCalledWith(
      expect.objectContaining({
        text: "Ada Example · USD 20 · Bank transaction BANK-42",
      }),
    );
    context.request.mockRejectedValueOnce(Error("Already used"));
    await form.trigger("submit");
    await flushPromises();
    expect(context.showError).toHaveBeenCalledWith("Application fee payments", "Already used");
    context.request.mockResolvedValueOnce({ ...fee, status: "PAID", workflowCleared: true });
    workItem.workspace.application.paymentClearanceStatus = "PAID";
    await form.trigger("submit");
    await flushPromises();
    expect(writes().at(-1)).toEqual([
      financePath + "/reconciled-payments",
      {
        method: "POST",
        body: {
          applicationId: "application",
          providerCode: "BANK_TRANSFER",
          amount: 20,
          currencyCode: "USD",
          paidAt: new Date("2026-12-01T13:00").toISOString(),
          providerTransactionReference: "BANK-42",
          providerEventFingerprint: "manual-bank-BANK-42",
        },
      },
    ]);
    expect(context.request).toHaveBeenLastCalledWith("/api/admissions/work-items/application");
    expect(wrapper.text()).toContain("Payment cleared");
    expect(wrapper.text()).not.toContain("Verify payment");
  });

  it("checks only an existing EcoCash attempt and waits for Admissions clearance", async () => {
    await openPayment({ proofError: true });
    expect(wrapper.text()).toContain("1234");
    expect(wrapper.text()).not.toContain("9999");
    expect(wrapper.text()).toContain("Proof of payment could not be loaded");
    context.request.mockResolvedValueOnce({ state: "RECONCILIATION_REQUIRED" });
    await clickButton(wrapper, "Check with EcoCash");
    expect(wrapper.text()).toContain("reconciliation required");
    context.request.mockResolvedValueOnce({ state: "CONFIRMED" });
    await clickButton(wrapper, "Check with EcoCash");
    expect(writes()).toEqual(
      Array(2).fill([financePath + "/ecocash-reconciliation/mobile/check", { method: "POST" }]),
    );
    expect(wrapper.text()).toContain("Payment pending");
    expect(wrapper.text()).not.toContain("Confirm bank payment");
    expect(wrapper.text()).toContain("Finance confirmed payment");
  });

  it("allows paging through older proof without posting and clears the form on close", async () => {
    await render();
    context.request
      .mockResolvedValueOnce(fee)
      .mockResolvedValueOnce({
        items: [{ id: "new", originalFileName: "latest.pdf" }],
        totalElements: 2,
      })
      .mockResolvedValueOnce({ items: [] });
    await clickButton(wrapper, "Verify payment");
    expect(wrapper.text()).toContain("latest.pdf");
    context.request.mockResolvedValueOnce({
      items: [{ id: "old", originalFileName: "earlier.pdf", verificationStatus: "REJECTED" }],
      totalElements: 2,
    });
    await clickButton(wrapper, "Next page");
    expect(context.request).toHaveBeenCalledWith(
      expect.stringContaining("/uploads?page=1&size=1&ownerType=FINANCE_RECORD&ownerId=finance-id"),
    );
    expect(wrapper.text()).toContain("earlier.pdf · REJECTED");
    expect(wrapper.text()).not.toContain("latest.pdf");
    wrapper.getComponent(campusStubs.UModal).vm.$emit("update:open", false);
    await flushPromises();
    expect(wrapper.text()).not.toContain("Confirm bank payment");
    expect(writes()).toHaveLength(0);
  });

  it("does not report success on a pending bank response", async () => {
    await openPayment();
    const form = await fillStatement();
    context.request.mockResolvedValueOnce(fee);
    await form.trigger("submit");
    await flushPromises();
    expect(context.showError).toHaveBeenCalledWith(
      "Application fee payments",
      "Finance has not confirmed this payment. Check the reference before retrying.",
    );
    expect(wrapper.text()).not.toContain("Finance confirmed payment");
  });

  it("still permits statement matching when EcoCash is unavailable", async () => {
    await openPayment({ mobileError: true });
    expect(wrapper.text()).toContain("EcoCash attempts could not be loaded");
    expect(wrapper.text()).toContain("Confirm bank payment");
    expect(wrapper.text()).not.toContain("Check with EcoCash");
  });

  it("does not assume a payment when the provider is unavailable or reports a failed attempt", async () => {
    await render();
    context.request
      .mockResolvedValueOnce(fee)
      .mockResolvedValueOnce({ items: [], totalElements: 0 })
      .mockResolvedValueOnce({ items: [{ ...attempt, reference: fee.reference }] });
    await clickButton(wrapper, "Verify payment");
    expect(wrapper.text()).toContain("No proof of payment is visible");
    context.request.mockRejectedValueOnce(Error("unavailable"));
    await clickButton(wrapper, "Check with EcoCash");
    expect(context.showError).toHaveBeenCalledWith("EcoCash check failed", "unavailable");
    context.request.mockResolvedValueOnce({ state: "FAILED" });
    await clickButton(wrapper, "Check with EcoCash");
    expect(wrapper.text()).toContain("EcoCash · failed");
    expect(wrapper.text()).not.toContain("Check with EcoCash");
    expect(wrapper.text()).toContain("Payment pending");
  });

  it("keeps the bank form closed for a stale reference", async () => {
    await render();
    context.request.mockResolvedValueOnce({ ...fee, status: "CANCELLED" });
    await clickButton(wrapper, "Verify payment");
    expect(context.showError).toHaveBeenCalledWith(
      "Cannot verify payment",
      "This payment reference is closed.",
    );
    expect(wrapper.text()).not.toContain("Confirm bank payment");
  });

  it("does not confirm twice or post a stale decision after navigating away", async () => {
    await openPayment();
    const form = await fillStatement();
    let finish!: (accepted: boolean) => void;
    confirmAction.mockReturnValueOnce(
      new Promise<boolean>((resolve) => {
        finish = resolve;
      }),
    );
    await form.trigger("submit");
    await form.trigger("submit");
    expect(confirmAction).toHaveBeenCalledOnce();
    route.params.applicationId = "next";
    await flushPromises();
    finish(true);
    await flushPromises();
    expect(writes()).toHaveLength(0);
  });

  it("prevents reconciliation against another application or reference", async () => {
    await render();
    for (const invalid of [{ applicationId: "other" }, { id: "other" }, { reference: "other" }]) {
      context.request.mockResolvedValueOnce({ ...fee, ...invalid });
      await clickButton(wrapper, "Verify payment");
      expect(wrapper.text()).not.toContain("Confirm bank payment");
      expect(context.showError).toHaveBeenCalled();
    }
    expect(writes()).toHaveLength(0);
  });

  it("refreshes a reference already paid in Finance without posting or clearing an unrated fee", async () => {
    workItem.workspace.application.paymentClearanceStatus = "UNRATED";
    await render();
    context.request.mockResolvedValueOnce({ ...fee, status: "PAID", ratingStatus: "UNRATED" });
    await clickButton(wrapper, "Verify payment");
    expect(context.request).toHaveBeenLastCalledWith("/api/admissions/work-items/application");
    expect(wrapper.text()).toContain("effective exchange rate");
    expect(wrapper.text()).not.toContain("Confirm bank payment");
    expect(writes()).toHaveLength(0);
  });
});
