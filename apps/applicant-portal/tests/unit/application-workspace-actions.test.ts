// Author: Tinashe K
import {
  applicantFormOptions,
  applicantLookup,
} from "../../../../tests/unit/support/applicant-lookup";
import { flushPromises, mount, type VueWrapper } from "@vue/test-utils";
import { defineComponent, ref } from "vue";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import InlineFormComponent from "@emhare/portal-shell/components/forms/EmhareInlineRecordForm.vue";
import ApplicationWorkspace from "@emhare/portal-shell/components/self-service/admissions/EmhareApplicationWorkspace.vue";
import {
  clickButton,
  operationalContext,
  operationalStubs,
  setField,
} from "../../../../tests/unit/support/operational-page";

const FormField = defineComponent({
  props: [
    "label",
    "error",
    "type",
    "modelValue",
    "items",
    "resource",
    "params",
    "disabled",
    "readonly",
    "multiple",
  ],
  emits: ["update:modelValue", "selected"],
  computed: {
    remoteItems() {
      return applicantLookup(this.resource, this.params);
    },
  },
  components: {
    SelectControl: operationalStubs.USelect,
    InputControl: operationalStubs.UInput,
    ToggleControl: operationalStubs.UCheckbox,
  },
  template:
    '<label class="field" :data-label="label">{{ label }}{{error}}<SelectControl v-if="type===\'select\'||type===\'searchable-select\'" :model-value="multiple?modelValue[0]:modelValue" :items="items??remoteItems" :disabled="disabled" @update:model-value="$emit(\'update:modelValue\',multiple?[$event]:$event)"/><ToggleControl v-else-if="type===\'toggle\'" :model-value="modelValue" :disabled="disabled" @update:model-value="$emit(\'update:modelValue\',$event)"/><InputControl v-else :model-value="modelValue" :disabled="disabled" :readonly="readonly" :type="type===\'number\'?\'number\':\'text\'" @update:model-value="$emit(\'update:modelValue\',type===\'number\'?Number($event):$event)"/></label>',
});
const InlineForm = InlineFormComponent;
const EvidenceUploader = defineComponent({
  props: ["label", "documentTypeCode", "existingDocumentId", "disabled"],
  emits: ["uploaded", "extraction-ready"],
  template:
    "<section class=\"evidence\"><span>{{ label }}</span><button :disabled=\"disabled\" @click=\"$emit('uploaded',{id:'document',verificationStatus:'PENDING'})\">Upload {{label}}</button></section>",
});
const Stepper = defineComponent({
  props: ["steps", "currentStep"],
  emits: ["update:current-step"],
  template:
    '<nav class="steps"><button v-for="step in steps" :key="step.id" :data-state="step.status" @click="$emit(\'update:current-step\',step.id)">{{step.title}}</button></nav>',
});
const Feedback = defineComponent({
  props: ["title", "description", "actionLabel"],
  emits: ["action"],
  template:
    '<aside>{{title}} {{description}}<button v-if="actionLabel" @click="$emit(\'action\')">{{actionLabel}}</button></aside>',
});
let context: ReturnType<typeof operationalContext>;
let wrapper: VueWrapper;
const confirmAction = vi.fn(),
  showSuccess = vi.fn(),
  push = vi.fn();
let workspace: any;
async function nextSection() {
  await wrapper.findAll("footer button").at(-1)!.trigger("click");
  await flushPromises();
}

const sections = [
  ["PERSONAL_DETAILS", "Applicant details"],
  ["NEXT_OF_KIN", "Next of kin"],
  ["EMPLOYMENT_HISTORY", "Employment history"],
  ["REFEREES", "Referees"],
  ["PRIOR_UZ_STUDY", "Prior UZ study"],
  ["PROFESSIONAL_ACHIEVEMENTS", "Professional achievements"],
  ["QUALIFICATIONS", "Qualifications"],
  ["PROGRAMME_CHOICES", "Programme choices"],
  ["DOCUMENTS", "Supporting documents"],
  ["PAYMENT", "Application fee"],
  ["REVIEW_DECLARATION", "Review and declaration"],
];
function fixture() {
  return {
    ...applicantFormOptions,
    application: {
      id: "application",
      applicationNumber: "APP-001",
      applicantNumber: "A001",
      status: "DRAFT",
      applicationTypeId: "type",
      applicationTypeName: "Undergraduate",
      intakeId: "intake",
      intakeCode: "2026-S1",
      programmeChoices: [],
      paymentRequired: false,
      paymentClearanceStatus: "NOT_REQUIRED",
      canEnterReview: true,
      payment: null,
      calculatedTotalPoints: 10,
    },
    profile: {
      applicantCategoryCode: "LOCAL",
      titleCode: "Ms",
      firstName: "Test",
      lastName: "Applicant",
      primaryEmail: "applicant@example.test",
      dateOfBirth: "2000-01-01",
      genderCode: "FEMALE",
      nationalIdNumber: "123456789A12",
      countryId: "zw",
      nationalityCountryId: "zw",
      primaryPhone: "+263771234567",
      residentialAddress: "Harare",
      missingRequiredFields: [],
      updatedAt: "2026-08-01",
      version: 4,
    },
    sections: sections.map(([code, name], index) => ({
      id: code,
      code,
      name,
      required: true,
      repeatable: [
        "NEXT_OF_KIN",
        "EMPLOYMENT_HISTORY",
        "REFEREES",
        "QUALIFICATIONS",
        "PROGRAMME_CHOICES",
      ].includes(code!),
      minimumRecords: 1,
      sortOrder: index,
      status: "IN_PROGRESS",
      completionSummary: "Complete this section",
      version: 0,
    })),
    nextOfKin: [],
    employmentHistory: [],
    referees: [],
    qualifications: [],
    programmeEntryPreferences: [],
    professionalAchievements: [],
    professionalAchievementsDeclaredNone: false,
    priorUzDeclaration: null,
    identityNameCorrection: null,
    documents: {
      requirements: [],
      requiredDocumentsUploaded: true,
      requiredDocumentsVerified: false,
    },
    readyForSubmission: false,
    missingRequirements: ["Next of kin"],
    declarationAcceptedAt: null,
    declarationVersion: null,
  };
}
const logout = vi.fn();
beforeEach(() => {
  logout.mockClear();
  vi.resetAllMocks();
  context = operationalContext();
  workspace = fixture();
  confirmAction.mockResolvedValue(true);
  vi.stubGlobal("useRoute", () => ({ params: { applicationId: "application" } }));
  vi.stubGlobal("useRouter", () => ({ push }));
  vi.stubGlobal("useEmhareAuth", () => ({
    authenticated: ref(true),
    displayName: ref("Applicant Example"),
    logout,
    loadUser: vi.fn(),
    syncCoreUser: vi.fn(),
  }));
  vi.stubGlobal("useEmhareConfirm", () => ({
    confirmAction,
    showSuccess,
    showError: context.showError,
  }));
  context.request.mockImplementation(async (path: string, options?: { method?: string }) => {
    if (path.endsWith("/submission")) return structuredClone(workspace.application);
    if (options?.method || path.endsWith("/workspace")) return structuredClone(workspace);
    if (path.includes("/lookups/myProgrammes?"))
      return {
        items: [{ id: "programme", code: "HCS", name: "Computer Science", entryOptions: [] }],
      };
    if (path.includes("/lookups/myRoute?")) return null;
    if (path.includes("/lookups/countries?"))
      return {
        items: [{ id: "zw", iso2Code: "ZW", name: "Zimbabwe", nationalityName: "Zimbabwean" }],
      };
    if (path.includes("/lookups/grades?"))
      return { items: ["A", "B", "C", "D", "F"].map((name) => ({ name, id: name })) };
    if (path.includes("/registers/myOffers?")) return { items: [] };
    if (path.includes("/start-options"))
      return {
        applicationTypes: [],
        routes: [
          {
            applicationTypeId: "type",
            intakeId: "intake",
            programmes: [
              {
                id: "programme",
                code: "HCS",
                name: "Computer Science",
                minimumEntryOptionCount: 0,
                maximumEntryOptionCount: 0,
                entryOptions: [],
              },
            ],
          },
        ],
      };
    if (path === "/api/admissions/qualification-reference-data")
      return {
        examBodies: [{ id: "zimsec", code: "ZIMSEC", name: "ZIMSEC" }],
        oLevelGrades: ["A", "B", "C", "D", "F"].map((grade) => ({ grade })),
        aLevelGrades: ["A", "B", "C", "D", "E", "U"].map((grade) => ({ grade })),
        oLevelSubjects: [{ id: "maths", code: "MAT", name: "Mathematics" }],
        aLevelSubjects: [{ id: "physics", code: "PHY", name: "Physics" }],
        otherSubjects: [],
      };
    if (path === "/api/core/reference/countries")
      return [{ id: "zw", iso2Code: "ZW", name: "Zimbabwe", nationalityName: "Zimbabwean" }];
    return [];
  });
});
afterEach(() => {
  wrapper?.unmount();
  vi.clearAllTimers();
  vi.useRealTimers();
  vi.unstubAllGlobals();
});
async function render(study?: import("@emhare/portal-shell/utils/portal-access").FurtherStudy) {
  wrapper = mount(ApplicationWorkspace, {
    props: { study },
    global: {
      stubs: {
        ...operationalStubs,
        EmhareZimSwitchPayment: {
          emits: ["confirmed"],
          template: '<button class="zim-test" @click="$emit(\'confirmed\')">ZimSwitch</button>',
        },
        EmhareSchoolAttendance: defineComponent({
          name: "EmhareSchoolAttendance",
          props: ["schools"],
          emits: ["saved"],
          template: '<div class="schools">{{schools.length}}</div>',
        }),
        EmhareTopNav: defineComponent({
          template: '<nav><slot name="meta"/><slot name="actions"/></nav>',
        }),
        EmhareVerticalStepper: Stepper,
        EmhareChoiceChangeRequest: {
          emits: ["saved"],
          template: `<button @click="$emit('saved')">Change choice</button>`,
        },
        EmhareApplicationWithdrawal: {
          emits: ["saved"],
          template: `<button @click="$emit('saved')">Withdraw</button>`,
        },
        EmhareFeedbackState: Feedback,
        EmhareInlineRecordForm: InlineForm,
        EmhareFormField: FormField,
        EmhareFormSection: operationalStubs.UCard,
        EmhareEvidenceUploader: EvidenceUploader,
        EmhareEvidencePreview: {
          props: ["documentId"],
          template: "<output class='file-preview'>{{documentId}}</output>",
        },
        EmhareDraftSaveIndicator: true,
        EmhareIdentityNameMismatchPanel: true,
        EmhareReviewField: defineComponent({
          props: ["label", "value"],
          template: "<p>{{label}}: {{value}}</p>",
        }),
        UProgress: true,
        USeparator: true,
      },
    },
  });
  await flushPromises();
}
async function section(name: string) {
  await clickButton(wrapper, name);
}
it("keeps the steps above the application actions and refreshes after each action", async () => {
  workspace.application.status = "UNDER_REVIEW";
  await render();
  const sidebar = wrapper.get("aside");
  expect(sidebar.text().indexOf("Progress")).toBeLessThan(sidebar.text().indexOf("Change choice"));
  expect(sidebar.text()).not.toContain("Withdraw");
  context.request.mockClear();
  await clickButton(wrapper, "Change choice");
  expect(context.request.mock.calls.some(([path]) => path.endsWith("/workspace"))).toBe(true);
});

const recordCases = [
  {
    section: "Next of kin",
    resource: "next-of-kin",
    collection: "nextOfKin",
    record: {
      id: "record",
      fullName: "Parent",
      relationshipCode: "PARENT",
      phoneNumber: "+263771111111",
      email: null,
      address: null,
      primary: true,
      version: 5,
    },
    fields: { "Full name": "Guardian", Relationship: "GUARDIAN", "Phone number": "+263772222222" },
  },
  {
    section: "Employment history",
    resource: "employment-history",
    collection: "employmentHistory",
    record: {
      id: "record",
      employerName: "Employer",
      positionTitle: "Assistant",
      startedOn: "2020-01-01",
      endedOn: null,
      current: true,
      responsibilities: null,
      version: 5,
    },
    fields: { Employer: "University", Position: "Researcher", "Started on": "2026-01-01" },
  },
  {
    section: "Referees",
    resource: "referees",
    collection: "referees",
    record: {
      id: "record",
      fullName: "Dr Referee",
      organisation: "University",
      positionTitle: "Lecturer",
      email: "referee@example.test",
      title: null,
      phoneNumber: null,
      expertise: "Research",
      relationshipToApplicant: "Supervisor",
      invitationStatus: "NOT_SENT",
      version: 3,
    },
    fields: {
      "Full name": "Professor Referee",
      Organisation: "University",
      Position: "Professor",
      Email: "professor@example.test",
      "Relationship to applicant": "Supervisor",
      "Area of expertise": "Research",
    },
  },
];

describe("Applicant workspace public actions", () => {
  it.each([
    ["Qualifications", "Upload the qualification document"],
    ["Programme choices", "Choose at least one programme"],
    ["Prior UZ study", "Complete the highlighted fields"],
    ["Professional achievements", "Enter an achievement title"],
  ])("keeps incomplete %s on screen when Next is selected", async (sectionName, message) => {
    await render();
    await section(sectionName);
    if (sectionName === "Prior UZ study")
      await setField(wrapper, "I previously studied at UZ", true);
    await nextSection();
    expect(wrapper.get("h1").text()).toBe(sectionName);
    expect(wrapper.text()).toContain(message);
    expect(context.request.mock.calls.some(([, options]) => options?.method)).toBe(false);
  });
  it("asks for required identity documents before saving", async () => {
    workspace.documents.requirements = [
      {
        requirementCode: "NATIONAL_ID",
        requirementName: "National ID",
        captureSectionCode: "PERSONAL_DETAILS",
        state: "MISSING",
        required: true,
        documentId: null,
      },
    ];
    await render();
    await nextSection();
    expect(wrapper.text()).toContain("Upload the required identity documents first.");
    expect(wrapper.get("h1").text()).toBe("Applicant details");
  });
  it.each(recordCases)(
    "offers additional $section entries only when repeatable",
    async (scenario) => {
      workspace[scenario.collection] = [scenario.record];
      await render();
      await section(scenario.section);
      expect(wrapper.find("#inline-record-editor").exists()).toBe(false);
      await wrapper
        .findAll("button")
        .find((button) => button.text().startsWith("Add another"))!
        .trigger("click");
      await flushPromises();
      for (const [label, value] of Object.entries(scenario.fields))
        await setField(wrapper, label, value);
      if (scenario.section === "Next of kin") {
        await setField(wrapper, "Email", "contact@example.test");
        await setField(wrapper, "Address", "Harare");
      }
      if (scenario.section === "Referees") await setField(wrapper, "Title", "Dr");
      await clickButton(wrapper, "Save");
      expect(context.request).toHaveBeenCalledWith(
        `/api/admissions/applications/application/${scenario.resource}`,
        expect.objectContaining({ method: "POST" }),
      );
    },
  );
  it("shows how many current referee invitations and qualifying responses the applicant has", async () => {
    workspace.sections.find(
      (section: { code: string }) => section.code === "REFEREES",
    ).minimumRecords = 2;
    workspace.referees = [
      { invitationStatus: "SUBMITTED", countsTowardsRequirement: true },
      {
        invitationStatus: "SUBMITTED",
        countsTowardsRequirement: false,
        verificationStatus: "REJECTED",
      },
      { invitationStatus: "EXPIRED", countsTowardsRequirement: false },
      { invitationStatus: "NOT_SENT", countsTowardsRequirement: false },
    ].map((state, index) => ({ ...recordCases[2]!.record, id: String(index), ...state }));
    await render();
    await section("Referees");
    expect(wrapper.text()).toContain("1 of 2 required references received");
    expect(wrapper.text()).toContain("Invitations sent: 3");
    expect(wrapper.text()).toContain("Send a fresh invitation or nominate another referee.");
    await clickButton(wrapper, "Withdraw nomination");
    expect(context.request).toHaveBeenCalledWith(
      "/api/admissions/applications/application/referees/0?expectedVersion=3",
      { method: "DELETE" },
    );
  });

  it("shows the saved referee and all supplied contact channels on the draft review", async () => {
    workspace.referees = [
      {
        ...recordCases[2]!.record,
        verificationStatus: "PENDING",
        phoneNumber: "+263771000001",
        workPhoneNumber: "+263242000002",
        postalAddress: "PO Box 12, Harare",
      },
    ];
    await render();
    await section("Review and declaration");
    expect(wrapper.text()).toContain("Mobile number: +263 77 100 0001");
    expect(wrapper.text()).toContain("Work telephone: +263 24 2000002");
    expect(wrapper.text()).toContain("Postal address: PO Box 12, Harare");
  });

  it("edits referee mobile, work telephone and postal address independently", async () => {
    workspace.referees = [
      {
        ...recordCases[2]!.record,
        phoneNumber: "+263771000001",
        workPhoneNumber: "+263242000002",
        postalAddress: "PO Box 1, Harare",
      },
    ];
    await render();
    await section("Referees");
    await clickButton(wrapper, "Edit");
    expect(
      (wrapper.get('[data-label="Work telephone"] input').element as HTMLInputElement).value,
    ).toBe("+263242000002");
    await setField(wrapper, "Postal address", "PO Box 2, Harare");
    await clickButton(wrapper, "Save");
    expect(context.request).toHaveBeenCalledWith(
      "/api/admissions/applications/application/referees/record",
      {
        method: "PUT",
        body: expect.objectContaining({
          phoneNumber: "+263771000001",
          workPhoneNumber: "+263242000002",
          postalAddress: "PO Box 2, Harare",
        }),
      },
    );
  });
  it("cancels the pending autosave when profile changes are discarded", async () => {
    await render();
    await setField(wrapper, "Phone number", "+263771111111");
    await clickButton(wrapper, "Cancel");
    expect(
      (wrapper.get('[data-label="Phone number"] input').element as HTMLInputElement).value,
    ).toBe(workspace.profile.primaryPhone);
    expect(context.request.mock.calls.some(([, options]) => options?.method)).toBe(false);
    expect(wrapper.text()).not.toContain("Unsaved changes");
  });

  it("does not overwrite edits made while a profile save is pending", async () => {
    await render();
    let finishSave!: (value: any) => void;
    context.request.mockImplementationOnce(
      () =>
        new Promise((resolve) => {
          finishSave = resolve;
        }),
    );
    await setField(wrapper, "Phone number", "+263771111111");
    await wrapper
      .findAll("button")
      .find((button) => button.text() === "Save")!
      .trigger("click");
    await flushPromises();
    await setField(wrapper, "Phone number", "+263772222222");
    finishSave({
      ...workspace,
      profile: { ...workspace.profile, primaryPhone: "+263771111111", version: 5 },
    });
    await flushPromises();
    expect(
      (wrapper.get('[data-label="Phone number"] input').element as HTMLInputElement).value,
    ).toBe("+263772222222");
    await clickButton(wrapper, "Save");
    expect(context.request).toHaveBeenLastCalledWith(
      "/api/admissions/applications/application/profile",
      expect.objectContaining({
        body: expect.objectContaining({ primaryPhone: "+263772222222", expectedVersion: 5 }),
      }),
    );
  });
  it("saves a no-previous-study declaration on Next without an extra save click", async () => {
    await render();
    await section("Prior UZ study");
    await nextSection();
    expect(context.request).toHaveBeenCalledWith(
      "/api/admissions/applications/application/prior-uz-declaration",
      { method: "PUT", body: { previouslyStudiedAtUz: false } },
    );
    expect(wrapper.get("h1").text()).toBe("Professional achievements");
  });
  it("leaves qualification and achievement choices empty when the server returns no options", async () => {
    workspace.qualificationTypes = [];
    workspace.achievementTypes = [];
    await render();
    await section("Qualifications");
    expect(wrapper.get('[data-label="Qualification type"]').text()).not.toContain("O Level");
    await section("Professional achievements");
    expect(wrapper.get('[data-label="Achievement type"]').text()).not.toContain("Award");
  });
  it("shows the first achievement form immediately and saves it on Next", async () => {
    await render();
    await section("Professional achievements");
    await setField(wrapper, "Title", "Research award");
    await nextSection();
    expect(context.request).toHaveBeenCalledWith(
      "/api/admissions/applications/application/professional-achievements",
      expect.objectContaining({
        body: expect.objectContaining({
          achievements: [expect.objectContaining({ title: "Research award" })],
        }),
      }),
    );
    expect(wrapper.get("h1").text()).toBe("Qualifications");
  });
  it("keeps invalid contact fields visible and supports cancelling before leaving", async () => {
    await render();
    await section("Next of kin");
    await setField(wrapper, "Full name", "Unsaved person");
    await section("Qualifications");
    expect(wrapper.get("h1").text()).toBe("Next of kin");
    expect(wrapper.text()).toContain("Complete the highlighted fields.");
    await clickButton(wrapper, "Cancel");
    await section("Qualifications");
    expect(wrapper.get("h1").text()).toBe("Qualifications");
  });
  it("lets the applicant stay or sign out when an incomplete step cannot be saved", async () => {
    await render();
    await section("Next of kin");
    await setField(wrapper, "Full name", "Unsaved person");
    confirmAction.mockResolvedValueOnce(false);
    await clickButton(wrapper, "Sign out");
    expect(confirmAction).toHaveBeenCalledWith(
      expect.objectContaining({ title: "Sign out without saving?" }),
    );
    expect(logout).not.toHaveBeenCalled();
    await clickButton(wrapper, "Sign out");
    expect(logout).toHaveBeenCalledOnce();
  });
  it("saves contact edits before signing out", async () => {
    await render();
    await section("Next of kin");
    for (const [label, value] of Object.entries(recordCases[0]!.fields))
      await setField(wrapper, label, value);
    expect(wrapper.get("nav").text()).toContain("Applicant Example");
    expect(wrapper.text()).not.toContain("Return to applications");
    await clickButton(wrapper, "Sign out");
    expect(context.request).toHaveBeenCalledWith(
      "/api/admissions/applications/application/next-of-kin",
      expect.objectContaining({ method: "POST" }),
    );
    expect(logout).toHaveBeenCalledOnce();
  });

  it.each(recordCases)("saves $section before moving to the next step", async (scenario) => {
    await render();
    await section(scenario.section);
    for (const [label, value] of Object.entries(scenario.fields))
      await setField(wrapper, label, value);
    const heading = wrapper.get("h1").text();
    await wrapper.findAll("footer button").at(-1)!.trigger("click");
    await flushPromises();
    expect(context.request).toHaveBeenCalledWith(
      `/api/admissions/applications/application/${scenario.resource}`,
      expect.objectContaining({ method: "POST" }),
    );
    expect(wrapper.get("h1").text()).not.toBe(heading);
  });
  it("keeps unsaved contact details when Next fails", async () => {
    await render();
    await section("Next of kin");
    await setField(wrapper, "Full name", "My parent");
    await setField(wrapper, "Relationship", "PARENT");
    await setField(wrapper, "Phone number", "+263771234567");
    context.request.mockRejectedValueOnce(new Error("Connection lost"));
    await wrapper.findAll("footer button").at(-1)!.trigger("click");
    await flushPromises();
    expect(wrapper.get("h1").text()).toBe("Next of kin");
    expect((wrapper.get('[data-label="Full name"] input').element as HTMLInputElement).value).toBe(
      "My parent",
    );
    expect(context.notify).not.toHaveBeenCalled();
  });
  it("opens an existing single-entry contact for editing without an Add action", async () => {
    workspace.nextOfKin = [recordCases[0]!.record];
    workspace.sections.find((item: any) => item.code === "NEXT_OF_KIN").repeatable = false;
    await render();
    await section("Next of kin");
    expect((wrapper.get('[data-label="Full name"] input').element as HTMLInputElement).value).toBe(
      "Parent",
    );
    expect(wrapper.findAll("button").some((button) => /Add another/.test(button.text()))).toBe(
      false,
    );
  });
  it("saves unsaved programme choices when continuing", async () => {
    await render();
    await section("Programme choices");
    wrapper
      .findAllComponents(FormField)
      .find((field) => field.props("label") === "Programme choices")!
      .vm.$emit("update:modelValue", ["programme"]);
    await flushPromises();
    await wrapper.findAll("footer button").at(-1)!.trigger("click");
    await flushPromises();
    expect(context.request).toHaveBeenCalledWith(
      "/api/admissions/applications/application/programme-choices",
      expect.objectContaining({
        method: "PUT",
        body: { choices: [{ programmeId: "programme", entryOptionIds: [] }] },
      }),
    );
  });

  it("enforces the snapshotted programme-choice minimum before saving", async () => {
    workspace.sections.find((item: any) => item.code === "PROGRAMME_CHOICES").minimumRecords = 2;
    await render();
    await section("Programme choices");
    wrapper
      .findAllComponents(FormField)
      .find((field) => field.props("label") === "Programme choices")!
      .vm.$emit("update:modelValue", ["programme"]);
    await flushPromises();
    await nextSection();

    expect(wrapper.get("h1").text()).toBe("Programme choices");
    expect(wrapper.text()).toContain("Choose at least 2 distinct Programmes.");
    expect(context.request.mock.calls.some(([, options]) => options?.method === "PUT")).toBe(false);
  });

  it.each(recordCases)(
    "creates $section through the inline form and resets after save",
    async (scenario) => {
      await render();
      await section(scenario.section);
      for (const [label, value] of Object.entries(scenario.fields))
        await setField(wrapper, label, value);
      await clickButton(wrapper, "Save");
      expect(context.request).toHaveBeenCalledWith(
        `/api/admissions/applications/application/${scenario.resource}`,
        { method: "POST", body: expect.objectContaining({ expectedVersion: 0 }) },
      );
      expect(context.notify).toHaveBeenCalledWith(expect.objectContaining({ title: "Saved" }));
      expect(
        (
          wrapper.get(
            `#inline-record-editor [data-label="${Object.keys(scenario.fields)[0]}"] input`,
          ).element as HTMLInputElement
        ).value,
      ).toBe("");
    },
  );
  it.each(recordCases)("edits $section and cancels back to a new-record form", async (scenario) => {
    workspace[scenario.collection] = [scenario.record];
    await render();
    await section(scenario.section);
    await clickButton(wrapper, "Edit");
    expect(wrapper.find("#inline-record-editor").exists()).toBe(true);
    await clickButton(wrapper, "Save");
    expect(context.request).toHaveBeenCalledWith(
      `/api/admissions/applications/application/${scenario.resource}/record`,
      expect.objectContaining({
        method: "PUT",
        body: expect.objectContaining({ expectedVersion: scenario.record.version }),
      }),
    );
    await clickButton(wrapper, "Edit");
    await clickButton(wrapper, "Cancel");
    expect(wrapper.find("#inline-record-editor").exists()).toBe(false);
  });
  it.each(recordCases)(
    "keeps failed $section edits visible and reports the backend error",
    async (scenario) => {
      await render();
      await section(scenario.section);
      for (const [label, value] of Object.entries(scenario.fields))
        await setField(wrapper, label, value);
      context.request.mockRejectedValueOnce(new Error("Version conflict"));
      await clickButton(wrapper, "Save");
      expect(context.showError).toHaveBeenCalledWith(
        "Record could not be saved",
        "Version conflict",
      );
      expect(context.notify).not.toHaveBeenCalled();
    },
  );
  it("confirms removal with the version and handles cancellation and failures", async () => {
    workspace.nextOfKin = [recordCases[0]!.record];
    await render();
    await section("Next of kin");
    confirmAction.mockResolvedValueOnce(false);
    await clickButton(wrapper, "Remove");
    expect(context.request.mock.calls.some(([, options]) => options?.method === "DELETE")).toBe(
      false,
    );
    context.request.mockRejectedValueOnce(new Error("Conflict"));
    await clickButton(wrapper, "Remove");
    expect(context.showError).toHaveBeenCalledWith("Record could not be removed", "Conflict");
    await clickButton(wrapper, "Remove");
    expect(context.request).toHaveBeenCalledWith(
      "/api/admissions/applications/application/next-of-kin/record?expectedVersion=5",
      { method: "DELETE" },
    );
  });
  it.each(["NOT_SENT", "SENT", "EXPIRED", "REVOKED", "SUBMITTED"])(
    "shows the correct referee invitation action for %s",
    async (status) => {
      workspace.referees = [
        {
          ...recordCases[2]!.record,
          invitationStatus: status,
          invitedAt: status === "NOT_SENT" ? null : "2026-08-01",
          referenceSubmittedAt: status === "SUBMITTED" ? "2026-08-02" : null,
        },
      ];
      await render();
      await section("Referees");
      if (status === "SUBMITTED") {
        expect(wrapper.text()).toContain("Reference received");
        expect(
          wrapper
            .findAll("button")
            .some((button) => ["Resend", "Send invitation"].includes(button.text())),
        ).toBe(false);
      } else {
        await clickButton(wrapper, status === "NOT_SENT" ? "Send invitation" : "Resend");
        expect(context.request).toHaveBeenCalledWith(
          "/api/admissions/applications/application/referees/record/invitation?expectedVersion=3",
          { method: "POST" },
        );
      }
    },
  );
  it("reports referee delivery errors without removing the nomination", async () => {
    workspace.referees = [recordCases[2]!.record];
    await render();
    await section("Referees");
    context.request.mockRejectedValueOnce(new Error("Delivery unavailable"));
    await clickButton(wrapper, "Send invitation");
    expect(context.showError).toHaveBeenCalledWith(
      "Reference invitation could not be sent",
      "Delivery unavailable",
    );
    expect(wrapper.text()).toContain("Dr Referee");
  });
  it("saves the permanent number and completed programme dates for a returning student", async () => {
    await render({
      eligible: true,
      studentNumber: "R270123A",
      completed: [{ name: "Science", code: "BSC", startedOn: "2022-01-03", endedOn: "2026-12-05" }],
    });
    await section("Prior UZ study");
    await clickButton(wrapper, "Save");
    expect(context.request).toHaveBeenCalledWith(
      "/api/admissions/applications/application/prior-uz-declaration",
      {
        method: "PUT",
        body: expect.objectContaining({
          previouslyStudiedAtUz: true,
          registrationNumber: "R270123A",
          enrolmentStartedOn: "2022-01-03",
          enrolmentEndedOn: "2026-12-05",
          previouslyTookUpPlace: true,
        }),
      },
    );
  });
  it.each([false, true])(
    "saves the prior-UZ declaration with previously-studied=%s",
    async (previous) => {
      await render();
      await section("Prior UZ study");
      if (previous) {
        await setField(wrapper, "I previously studied at UZ", true);
        await setField(wrapper, "Previous registration number", "R123");
        await setField(wrapper, "Enrolment started", "2020-01-01");
        await setField(wrapper, "I accepted the previous offer", true);
      }
      await clickButton(wrapper, "Save");
      expect(context.request).toHaveBeenCalledWith(
        "/api/admissions/applications/application/prior-uz-declaration",
        {
          method: "PUT",
          body: previous
            ? expect.objectContaining({
                previouslyStudiedAtUz: true,
                registrationNumber: "R123",
                enrolmentEndedOn: null,
                previouslyAcceptedOffer: true,
              })
            : { previouslyStudiedAtUz: false },
        },
      );
    },
  );
  it.each([false, true])("saves explicit achievements or a none declaration: %s", async (none) => {
    await render();
    await section("Professional achievements");
    if (none) await setField(wrapper, "I have no professional achievements to declare", true);
    else {
      await setField(wrapper, "Title", "Research award");
      await clickButton(wrapper, "Add achievement");
      await clickButton(wrapper, "Remove", 1);
    }
    await clickButton(wrapper, "Save");
    expect(context.request).toHaveBeenCalledWith(
      "/api/admissions/applications/application/professional-achievements",
      {
        method: "PUT",
        body: {
          declaredNone: none,
          achievements: none
            ? []
            : [
                expect.objectContaining({
                  type: "AWARD",
                  title: "Research award",
                  organisation: null,
                  description: null,
                }),
              ],
        },
      },
    );
  });
  it("confirms before replacing an unsaved qualification and displays saved outcomes", async () => {
    workspace.qualifications = [
      {
        id: "old",
        level: "A_LEVEL",
        examBody: null,
        institutionName: "North",
        countryId: "zw",
        yearWritten: 2023,
        candidateNumber: "123",
        results: [
          {
            id: "old-result",
            subject: { id: "physics" },
            subjectNameSnapshot: "Physics",
            grade: "B",
            points: null,
            pointsExclusionReason: "Excluded",
            version: 0,
          },
        ],
        verificationStatus: "REJECTED",
        version: 0,
      },
    ];
    await render();
    await section("Qualifications");
    expect(wrapper.text()).toContain("North · Zimbabwe");
    expect(wrapper.text()).toContain("Excluded");
    await clickButton(wrapper, "Add another qualification");
    await clickButton(wrapper, "Upload O level Certificate(s)");
    await setField(wrapper, "School or institution", "In progress");
    confirmAction.mockResolvedValueOnce(false).mockResolvedValueOnce(true);
    await clickButton(wrapper, "Edit");
    expect(wrapper.get('[data-label="School or institution"] input').element).toHaveProperty(
      "value",
      "In progress",
    );
    await clickButton(wrapper, "Edit");
    expect(confirmAction).toHaveBeenCalledTimes(2);
    expect(wrapper.text()).toContain("Edit qualification");
  });
  it("keeps a qualification draft when the school list changes and copies a saved school independently", async () => {
    await render();
    await section("Qualifications");
    await setField(wrapper, "Qualification type", "DIPLOMA");
    await clickButton(wrapper, "Upload Certificate");
    await setField(wrapper, "Year written", "2023");
    const schools = wrapper.getComponent({ name: "EmhareSchoolAttendance" });
    const school = {
      id: "east",
      schoolName: "East College",
      countryCode: "ZW",
      startedOn: "2021-01-01",
      endedOn: null,
      version: 0,
    };
    schools.vm.$emit("saved", [school]);
    await flushPromises();
    expect(wrapper.get(".schools").text()).toBe("1");
    expect(wrapper.get('[data-label="Year written"] input').element).toHaveProperty(
      "value",
      "2023",
    );
    await setField(wrapper, "Use a saved school", "east");
    expect(wrapper.get('[data-label="School or institution"] input').element).toHaveProperty(
      "value",
      "East College",
    );
    expect(wrapper.get('[data-label="Country"] select').element).toHaveProperty("value", "zw");
    await setField(wrapper, "School or institution", "East Campus");
    expect(schools.props("schools")).toEqual([school]);
    await setField(wrapper, "Use a saved school", "manual");
    expect(wrapper.get('[data-label="School or institution"] input').element).toHaveProperty(
      "value",
      "",
    );
    await setField(wrapper, "Use a saved school", "east");
    schools.vm.$emit("saved", []);
    await flushPromises();
    expect(wrapper.find('[data-label="Use a saved school"]').exists()).toBe(false);
    expect(wrapper.get('[data-label="School or institution"] input').element).toHaveProperty(
      "value",
      "East College",
    );
  });
  it("saves a qualification and opens another without reusing evidence or blocking Next", async () => {
    await render();
    await section("Qualifications");
    const addNext = () =>
      wrapper.findAll("button").find((button) => button.text() === "Save and add another");
    expect(addNext()).toBeDefined();
    expect(addNext()!.attributes("disabled")).toBeDefined();
    await setField(wrapper, "Qualification type", "DIPLOMA");
    await clickButton(wrapper, "Upload Certificate");
    await setField(wrapper, "Qualification title", "Accounting");
    await setField(wrapper, "School or institution", "East College");
    await setField(wrapper, "Year written", "2024");
    await setField(wrapper, "Qualification duration (months)", "24");
    await setField(wrapper, "Country", "zw");
    expect(addNext()!.attributes("disabled")).toBeUndefined();
    context.request.mockRejectedValueOnce(new Error("Failed to save"));
    await clickButton(wrapper, "Save and add another");
    expect(wrapper.get('[data-label="Qualification title"] input').element).toHaveProperty(
      "value",
      "Accounting",
    );
    workspace.qualifications = [
      {
        id: "east",
        level: "DIPLOMA",
        qualificationName: "Accounting",
        yearWritten: 2024,
        verificationStatus: "CAPTURED",
        results: [],
        version: 0,
      },
    ];
    await clickButton(wrapper, "Save and add another");
    expect(wrapper.get("h1").text()).toBe("Qualifications");
    expect(wrapper.text()).toMatch(/Accounting\s+· 2024/);
    expect(wrapper.text()).toContain("Upload evidence to continue");
    expect(wrapper.text()).toContain("Add qualification");
    expect(addNext()!.attributes("disabled")).toBeDefined();
    expect(wrapper.text()).not.toContain("Unsaved changes");
    await clickButton(wrapper, "Next");
    expect(wrapper.get("h1").text()).toBe("Programme choices");
    expect(
      context.request.mock.calls.filter(([path]) =>
        String(path).endsWith("/qualification-aggregates"),
      ),
    ).toHaveLength(2);
  });
  it("does not offer another qualification on a single-entry route", async () => {
    workspace.sections.find((item: any) => item.code === "QUALIFICATIONS").repeatable = false;
    await render();
    await section("Qualifications");
    expect(wrapper.text()).not.toContain("Save and add another");
  });
  it("resolves a country outside the profile, keeping manual entries on a failed lookup", async () => {
    workspace.schoolsAttended = [
      { id: "north", schoolName: "North High", countryCode: "BW" },
      { id: "south", schoolName: "South High", countryCode: "ZA" },
    ];
    await render();
    await section("Qualifications");
    await clickButton(wrapper, "Upload O level Certificate(s)");
    await setField(wrapper, "School or institution", "Manual");
    await setField(wrapper, "Use a saved school", "north");
    expect(wrapper.text()).toContain("Could not find the school country");
    expect(wrapper.get('[data-label="School or institution"] input').element).toHaveProperty(
      "value",
      "Manual",
    );
    context.request.mockRejectedValueOnce(new Error("unavailable"));
    await setField(wrapper, "Use a saved school", "south");
    expect(wrapper.text()).toContain("Could not find the school country");
    context.request.mockResolvedValueOnce({
      items: [{ id: "bw-id", iso2Code: "BW", name: "Botswana" }],
    });
    await setField(wrapper, "Use a saved school", "north");
    expect(context.request).toHaveBeenCalledWith(expect.stringContaining("iso2Code=BW"));
    expect(wrapper.get('[data-label="School or institution"] input').element).toHaveProperty(
      "value",
      "North High",
    );
    expect(wrapper.text()).not.toContain("Could not find the school country");
  });
  it.each(["DIPLOMA", "CERTIFICATE", "DEGREE", "MASTERS", "PROFESSIONAL", "OTHER"])(
    "saves %s evidence with the correct eligibility-level mapping",
    async (kind) => {
      await render();
      await section("Qualifications");
      await setField(wrapper, "Qualification type", kind);
      expect(
        wrapper
          .findAll("button")
          .find((button) => button.text() === "Save")!
          .attributes("disabled"),
      ).toBeDefined();
      await clickButton(wrapper, "Upload Certificate");
      await setField(wrapper, "Qualification title", "Advanced qualification");
      await setField(wrapper, "School or institution", "University");
      await setField(wrapper, "Year written", "2024");
      await setField(wrapper, "Qualification duration (months)", "24");
      const save = wrapper.findAll("button").find((button) => button.text() === "Save")!;
      expect(save.attributes("disabled")).toBeDefined();
      await setField(wrapper, "Country", "zw");
      expect(save.attributes("disabled")).toBeUndefined();
      await clickButton(wrapper, "Save");
      expect(context.request).toHaveBeenCalledWith(
        "/api/admissions/applications/application/qualification-aggregates",
        {
          method: "POST",
          body: expect.objectContaining({
            level: kind === "CERTIFICATE" ? "OTHER" : kind === "MASTERS" ? "DEGREE" : kind,
            awardTypeCode: kind,
            yearWritten: 2024,
            countryId: "zw",
            documentId: "document",
            durationMonths: 24,
            results: [],
          }),
        },
      );
    },
  );
  it.each(["O_LEVEL", "A_LEVEL"])(
    "captures %s subjects only after evidence upload and keeps one final row",
    async (level) => {
      await render();
      await section("Qualifications");
      await setField(wrapper, "Qualification type", level);
      await clickButton(
        wrapper,
        level === "O_LEVEL" ? "Upload O level Certificate(s)" : "Upload A level Certificate(s)",
      );
      expect(wrapper.findAll('[data-label="Subject"]')).toHaveLength(level === "O_LEVEL" ? 8 : 3);
      while (wrapper.findAll('[aria-label^="Remove subject"]').length)
        await wrapper.find('[aria-label^="Remove subject"]').trigger("click");
      await setField(wrapper, "Exam body", "zimsec");
      await setField(wrapper, "School or institution", "Example School");
      await setField(wrapper, "Year written", "2024");
      await setField(wrapper, "Centre number", "C100");
      await setField(wrapper, "Candidate number", "A001");
      await setField(wrapper, "Subject", level === "O_LEVEL" ? "maths" : "physics");
      const recordedGrade = level === "A_LEVEL" ? "U" : "F";
      expect(wrapper.get('[data-label="Grade"]').text()).toContain(recordedGrade);
      await setField(wrapper, "Grade", recordedGrade);
      if (level === "A_LEVEL") await setField(wrapper, "Principal subject", true);
      await clickButton(wrapper, "Save");
      expect(context.request).toHaveBeenCalledWith(
        "/api/admissions/applications/application/qualification-aggregates",
        {
          method: "POST",
          body: expect.objectContaining({
            level,
            documentId: "document",
            examBodyId: "zimsec",
            yearWritten: 2024,
            results: [
              {
                subjectId: level === "O_LEVEL" ? "maths" : "physics",
                grade: recordedGrade,
                principalSubject: level === "A_LEVEL",
              },
            ],
          }),
        },
      );
    },
  );
  it("bounds school result rows at twenty and prevents duplicate subject selection", async () => {
    await render();
    await section("Qualifications");
    await clickButton(wrapper, "Upload O level Certificate(s)");
    await setField(wrapper, "Subject", "maths");
    expect(wrapper.findAll('[data-label="Subject"]')[1]!.text()).not.toContain("Mathematics");
    for (let count = 8; count < 20; count++) await clickButton(wrapper, "Add another subject");
    expect(wrapper.findAll('[data-label="Subject"]')).toHaveLength(20);
    expect(
      wrapper.findAll("button").some((button) => button.text() === "Add another subject"),
    ).toBe(false);
  });
  it.each(["Prior UZ study", "Professional achievements"])(
    "reports declaration errors in %s",
    async (name) => {
      await render();
      await section(name);
      if (name === "Professional achievements")
        await setField(wrapper, "I have no professional achievements to declare", true);
      context.request.mockRejectedValueOnce(new Error("Invalid evidence"));
      await clickButton(wrapper, name === "Prior UZ study" ? "Save" : "Save");
      expect(context.showError).toHaveBeenCalledWith(
        expect.stringContaining("could not be saved"),
        "Invalid evidence",
      );
      expect(showSuccess).not.toHaveBeenCalled();
    },
  );
  it("requires confirmation for declaration and submission and preserves failure feedback", async () => {
    workspace.readyForSubmission = true;
    workspace.missingRequirements = [];
    await render();
    await section("Review and declaration");
    confirmAction.mockResolvedValueOnce(false);
    await clickButton(wrapper, "Accept declaration");
    expect(context.request.mock.calls.some(([, options]) => options?.method)).toBe(false);
    context.request.mockRejectedValueOnce(new Error("Missing requirement"));
    await clickButton(wrapper, "Accept declaration");
    expect(context.showError).toHaveBeenCalledWith(
      "Declaration could not be recorded",
      "Missing requirement",
    );
    await clickButton(wrapper, "Accept declaration");
    expect(context.request).toHaveBeenCalledWith(
      "/api/admissions/applications/application/declaration",
      { method: "PUT", body: { accepted: true, declarationVersion: "2026.1" } },
    );
    confirmAction.mockResolvedValueOnce(false);
    await clickButton(wrapper, "Submit application");
    expect(push).not.toHaveBeenCalled();
    context.request.mockRejectedValueOnce(new Error("Payment required"));
    await clickButton(wrapper, "Submit application");
    expect(context.showError).toHaveBeenCalledWith(
      "Application could not be submitted",
      "Payment required",
    );
    await clickButton(wrapper, "Submit application");
    expect(context.request).toHaveBeenCalledWith(
      "/api/admissions/applications/application/submission",
      { method: "POST" },
    );
    expect(showSuccess).toHaveBeenCalledWith(
      "Application submitted",
      "Admissions can now review your application.",
    );
    expect(push).toHaveBeenCalledWith("/");
  });
  it("renders submitted records read-only and never offers draft capture", async () => {
    workspace.application.status = "SUBMITTED";
    workspace.nextOfKin = [recordCases[0]!.record];
    workspace.employmentHistory = [recordCases[1]!.record];
    workspace.referees = [recordCases[2]!.record];
    await render();
    for (const scenario of recordCases) {
      await section(scenario.section);
      expect(wrapper.find("#inline-record-editor").exists()).toBe(false);
      expect(wrapper.findAll("button").some((button) => button.text() === "Edit")).toBe(false);
    }
    expect(wrapper.findAll("button").some((button) => button.text() === "Save")).toBe(false);
    expect(wrapper.get("nav").text()).toContain("Applicant Example");
    expect(wrapper.text()).not.toContain("Return to applications");
    await clickButton(wrapper, "Sign out");
    expect(logout).toHaveBeenCalledOnce();
  });
  it("lets a submitted applicant replace only rejected evidence", async () => {
    workspace.application.status = "SUBMITTED";
    workspace.documents.requirements = [
      ["NATIONAL_ID", "National ID", "PERSONAL_DETAILS", "VERIFIED"],
      ["BIRTH_CERTIFICATE", "Birth Certificate", "PERSONAL_DETAILS", "REJECTED"],
      ["TRANSCRIPT", "Transcript", "SUPPORTING_DOCUMENTS", "PENDING"],
      ["MEDICAL_REPORT", "Medical report", "SUPPORTING_DOCUMENTS", "REJECTED"],
    ].map(([requirementCode, requirementName, captureSectionCode, state]) => ({
      requirementCode,
      requirementName,
      captureSectionCode,
      state,
      required: true,
      documentId: `${requirementCode}-document`,
      rejectionReason: state === "REJECTED" ? "Upload a certified copy" : null,
    }));
    await render();
    const uploadEnabled = () =>
      Object.fromEntries(
        wrapper
          .findAllComponents(EvidenceUploader)
          .map((uploader) => [uploader.props("label"), !uploader.props("disabled")]),
      );
    expect(uploadEnabled()).toEqual({ "National ID": false, "Birth Certificate": true });
    await section("Supporting documents");
    expect(uploadEnabled()).toEqual({ Transcript: false, "Medical report": true });
  });
  it("recovers workspace load failures via Retry and hides unconfigured fee/document steps", async () => {
    context.request.mockRejectedValueOnce(new Error("Service unavailable"));
    await render();
    expect(wrapper.text()).toContain("Service unavailable");
    await clickButton(wrapper, "Retry");
    expect(wrapper.text()).toContain("Undergraduate · 2026-S1");
    expect(wrapper.get(".steps").text()).not.toContain("Application fee");
    expect(wrapper.get(".steps").text()).not.toContain("Supporting documents");
  });
});

describe("Applicant payment and profile readiness", () => {
  async function embeddedCheckout() {
    configurePayment();
    await render();
    await section("Application fee");
    await clickButton(wrapper, "Pay USD 20 now");
    const frame = wrapper.get("iframe");
    const checkoutWindow = { postMessage: vi.fn() };
    Object.defineProperty(frame.element, "contentWindow", {
      value: checkoutWindow,
      configurable: true,
    });
    return { frame, checkoutWindow };
  }
  async function checkoutMessage(
    source: unknown,
    data: unknown,
    origin = "https://checkout.example.test",
  ) {
    window.dispatchEvent(new MessageEvent("message", { source: source as Window, origin, data }));
    await flushPromises();
  }

  it("posts the checkout form once and only to the configured payment origin", async () => {
    const { frame, checkoutWindow } = await embeddedCheckout();
    await frame.trigger("load");
    await frame.trigger("load");
    expect(checkoutWindow.postMessage).toHaveBeenCalledExactlyOnceWith(
      JSON.stringify({
        form: [
          {
            id: "Lite_Merchant_Trace",
            name: "Lite_Merchant_Trace",
            type: "hidden",
            value: "trace",
          },
          { id: "amount", name: "amount", type: "hidden", value: "20.00" },
        ],
      }),
      "https://checkout.example.test",
    );
  });

  it.each([
    "wrong-window",
    "wrong-origin",
    "invalid-json",
    "null",
    "array",
    "no-status",
    "wrong-trace",
  ])("ignores %s payment messages", async (scenario) => {
    const { checkoutWindow } = await embeddedCheckout();
    const body =
      scenario === "invalid-json"
        ? "{"
        : scenario === "null"
          ? null
          : scenario === "array"
            ? []
            : scenario === "no-status"
              ? {}
              : {
                  Lite_Payment_Card_Status: "0",
                  Lite_Merchant_Trace: scenario === "wrong-trace" ? "foreign-trace" : "trace",
                };
    context.request.mockClear();
    await checkoutMessage(
      scenario === "wrong-window" ? window : checkoutWindow,
      body,
      scenario === "wrong-origin"
        ? "https://attacker.example.test"
        : "https://checkout.example.test",
    );
    expect(context.request).not.toHaveBeenCalled();
    expect(showSuccess).not.toHaveBeenCalled();
    expect(wrapper.find("iframe").exists()).toBe(true);
  });

  it.each(["declined", "pending", "unavailable", "paid"])(
    "handles a trusted %s checkout response through Finance reconciliation",
    async (status) => {
      const { checkoutWindow } = await embeddedCheckout();
      if (status === "unavailable")
        context.request.mockRejectedValueOnce(new Error("Finance unavailable"));
      if (status === "paid") {
        workspace.application.paymentClearanceStatus = "PAID";
        context.request.mockResolvedValueOnce({ status: "PAID", workflowCleared: true });
      }
      await checkoutMessage(
        checkoutWindow,
        JSON.stringify({
          Lite_Payment_Card_Status: status === "declined" ? "5" : "0",
          Lite_Merchant_Trace: "trace",
        }),
        "http://localhost:3001",
      );
      expect(wrapper.find("iframe").exists()).toBe(false);
      if (status === "declined")
        expect(context.showError).toHaveBeenCalledWith(
          "Payment was not completed",
          expect.any(String),
        );
      else {
        expect(context.request).toHaveBeenCalledWith(
          "/api/finance/application-payment-references/by-application/application/online-checkouts/reconcile",
          { method: "POST", body: { attemptId: "attempt" } },
        );
        if (status === "paid") {
          expect(showSuccess).toHaveBeenCalledWith(
            "Payment confirmed",
            "Your application fee has been cleared.",
          );
          expect(wrapper.text()).toContain("Application fee confirmed");
        } else
          expect(context.showError).toHaveBeenCalledWith(
            "Check payment status before retrying",
            expect.any(String),
          );
      }
    },
  );

  function configurePayment(
    available = true,
    proofs: Record<string, unknown>[] = [],
    zimSwitch = false,
  ) {
    Object.assign(workspace.application, {
      paymentRequired: true,
      paymentClearanceStatus: "PENDING",
      canEnterReview: false,
      payment: {
        reference: "PAY-001",
        financePaymentReferenceId: "finance-reference",
        currencyCode: "USD",
        amountDue: 20,
        baseAmountDue: 20,
        status: "CREATED",
        ratingStatus: "RATED",
      },
    });
    const original = context.request.getMockImplementation()!;
    context.request.mockImplementation(async (path: string, options?: { method?: string }) => {
      if (path.endsWith("/payment-options"))
        return {
          zimSwitch,
          onlinePayment: { available, availabilityMessage: "Payments temporarily unavailable" },
        };
      if (path.startsWith("/api/documents/uploads?"))
        return { items: proofs, totalElements: proofs.length };
      if (path.endsWith("/reconcile")) return { status: "PENDING", workflowCleared: false };
      if (path.endsWith("/online-checkouts"))
        return {
          attemptId: "attempt",
          embeddedCheckoutUrl: "https://checkout.example.test/payment",
          returnMessageOrigin: "http://localhost:3001",
          formParameters: { Lite_Merchant_Trace: "trace", amount: "20.00" },
        };
      return original(path, options);
    });
  }
  it("loads online methods when saving programme choices first returns the fee reference", async () => {
    workspace.application.paymentRequired = true;
    workspace.application.paymentClearanceStatus = "PENDING";
    await render();
    await section("Programme choices");
    wrapper
      .findAllComponents(FormField)
      .find((field) => field.props("label") === "Programme choices")!
      .vm.$emit("update:modelValue", ["programme"]);
    await flushPromises();
    configurePayment(true, [], true);
    workspace.application.programmeChoices = [{ programmeId: "programme", choiceRank: 1 }];
    await nextSection();

    expect(wrapper.get("h1").text()).toBe("Application fee");
    expect(wrapper.text()).toContain("Pay USD 20 now");
    expect(wrapper.find(".zim-test").exists()).toBe(true);
    expect(
      context.request.mock.calls.filter(([url]) => url.endsWith("/payment-options")),
    ).toHaveLength(1);
    expect(context.request.mock.calls.filter(([url]) => url.endsWith("/workspace"))).toHaveLength(
      1,
    );
  });

  it("shows that methods are loading while Finance answers after a section save", async () => {
    workspace.application.paymentRequired = true;
    workspace.application.paymentClearanceStatus = "PENDING";
    workspace.application.programmeChoices = [{ programmeId: "programme", choiceRank: 1 }];
    await render();
    await section("Programme choices");
    configurePayment();
    const request = context.request.getMockImplementation()!;
    const pending = Promise.withResolvers<{ onlinePayment: { available: boolean } }>();
    context.request.mockImplementation((path: string, options?: { method?: string }) =>
      path.endsWith("/payment-options") ? pending.promise : request(path, options),
    );
    await nextSection();
    expect(wrapper.find('[aria-label="Loading payment methods"]').exists()).toBe(true);
    pending.resolve({ onlinePayment: { available: true } });
    await flushPromises();
    expect(wrapper.find('[aria-label="Loading payment methods"]').exists()).toBe(false);
    expect(wrapper.text()).toContain("Pay USD 20 now");
  });

  it("keeps online methods available when payment evidence cannot be retrieved", async () => {
    configurePayment();
    const request = context.request.getMockImplementation()!;
    context.request.mockImplementation(async (path: string, options?: { method?: string }) => {
      if (path.includes("ownerType=FINANCE_RECORD")) throw new Error("Storage unavailable");
      return request(path, options);
    });
    await render();
    await section("Application fee");
    expect(wrapper.text()).toContain("Pay USD 20 now");
    expect(context.showError).toHaveBeenCalledWith(
      "Payment evidence could not be loaded",
      "Storage unavailable",
    );
  });

  it("checks for a late fee reference when the applicant opens the fee step directly", async () => {
    workspace.application.paymentRequired = true;
    workspace.application.paymentClearanceStatus = "PENDING";
    await render();
    configurePayment();
    await section("Application fee");
    expect(wrapper.text()).toContain("Pay USD 20 now");
    expect(
      context.request.mock.calls.filter(([url]) => url.endsWith("/payment-options")),
    ).toHaveLength(1);
  });

  it("submits with pending bank proof and explains that review awaits clearance", async () => {
    configurePayment(true, [
      {
        id: "proof",
        documentTypeCode: "PROOF_OF_PAYMENT",
        originalFileName: "bank.pdf",
        verificationStatus: "PENDING",
        uploadedAt: "2026-08-01",
      },
    ]);
    workspace.sections = [];
    workspace.readyForSubmission = true;
    workspace.missingRequirements = [];
    workspace.declarationAcceptedAt = "2026-08-01";
    await render();
    await section("Review and declaration");
    const steps = wrapper.findComponent(Stepper).props("steps") as any[];
    expect(steps.find((step) => step.id === "PAYMENT").status).toBe("complete");
    expect(wrapper.text()).toContain("You can submit while Finance checks your payment.");
    await clickButton(wrapper, "Submit application");
    expect(context.request).toHaveBeenCalledWith(
      "/api/admissions/applications/application/submission",
      { method: "POST" },
    );
    expect(showSuccess).toHaveBeenCalledWith(
      "Application submitted",
      "You can track your application from the dashboard.",
    );
    expect(push).toHaveBeenCalledWith("/");
  });
  it.each(["PAID", "UNRATED", "PENDING"])(
    "renders truthful fee guidance for %s",
    async (status) => {
      configurePayment();
      workspace.application.paymentClearanceStatus = status;
      await render();
      await section("Application fee");
      expect(wrapper.text()).toContain(
        status === "PAID"
          ? "Your application fee has been paid"
          : status === "UNRATED"
            ? "confirm the exchange rate"
            : "Confirmation appears here after payment",
      );
      if (status === "PAID")
        expect(
          wrapper.findAll("button").some((button) => button.text().startsWith("Pay USD")),
        ).toBe(false);
    },
  );
  it("opens payment directly from the dashboard for an outstanding submitted fee", async () => {
    configurePayment();
    workspace.application.status = "SUBMITTED";
    vi.stubGlobal("useRoute", () => ({
      params: { applicationId: "application" },
      query: { section: "PAYMENT" },
    }));
    await render();
    expect(wrapper.text()).toContain("Pay by card with iVeri");
    expect(wrapper.text()).not.toContain("PAY-001");
  });
  it("reloads the application after a ZimSwitch confirmation", async () => {
    configurePayment(false, [], true);
    await render();
    await section("Application fee");
    context.request.mockClear();
    await wrapper.get(".zim-test").trigger("click");
    await flushPromises();
    expect(context.request.mock.calls.some(([url]) => url.endsWith("/workspace"))).toBe(true);
  });
  it("does not advertise checkout when the configured provider is unavailable", async () => {
    configurePayment(false);
    await render();
    await section("Application fee");
    expect(wrapper.text()).not.toContain("Pay online");
    expect(wrapper.text()).not.toContain("Payments temporarily unavailable");
    expect(wrapper.findAll("button").some((button) => button.text().startsWith("Pay USD"))).toBe(
      false,
    );
  });
  it("creates and cancels embedded checkout without claiming a payment", async () => {
    configurePayment();
    await render();
    await section("Application fee");
    await clickButton(wrapper, "Pay USD 20 now");
    expect(context.request).toHaveBeenCalledWith(
      "/api/finance/application-payment-references/by-application/application/online-checkouts",
      { method: "POST", body: { emailAddress: "applicant@example.test" } },
    );
    expect(wrapper.get("iframe").attributes("src")).toBe("https://checkout.example.test/payment");
    await clickButton(wrapper, "Cancel payment");
    expect(wrapper.find("iframe").exists()).toBe(false);
    expect(showSuccess).not.toHaveBeenCalled();
  });
  it("reports checkout creation errors without hiding retry controls", async () => {
    configurePayment();
    await render();
    await section("Application fee");
    context.request.mockRejectedValueOnce(new Error("Gateway unavailable"));
    await clickButton(wrapper, "Pay USD 20 now");
    expect(context.showError).toHaveBeenCalledWith(
      "Online payment could not be started",
      "Gateway unavailable",
    );
    expect(wrapper.find("iframe").exists()).toBe(false);
  });
  it.each(["pending", "error", "paid"])(
    "reconciles %s against Finance instead of trusting a browser success",
    async (status) => {
      configurePayment();
      await render();
      await section("Application fee");
      if (status === "error") context.request.mockRejectedValueOnce(new Error("Unavailable"));
      else if (status === "paid") {
        workspace.application.paymentClearanceStatus = "PAID";
        context.request.mockResolvedValueOnce({ status: "PAID", workflowCleared: true });
      }
      await clickButton(wrapper, "Check payment status");
      expect(context.request).toHaveBeenCalledWith(
        "/api/finance/application-payment-references/by-application/application/online-checkouts/reconcile",
        { method: "POST", body: {} },
      );
      if (status === "paid") {
        expect(wrapper.text()).toContain("Application fee confirmed");
        expect(showSuccess).toHaveBeenCalledWith(
          "Payment confirmed",
          "Your application fee has been cleared.",
        );
      } else {
        expect(context.showError).toHaveBeenCalledWith(
          status === "error" ? "Payment status could not be checked" : "Payment not yet confirmed",
          expect.any(String),
        );
        expect(showSuccess).not.toHaveBeenCalled();
      }
    },
  );
  it.each([false, true])(
    "uploads Finance-owned proof with rejected-evidence replacement=%s",
    async (replacing) => {
      configurePayment(
        true,
        replacing
          ? [
              {
                id: "old-proof",
                documentTypeCode: "PROOF_OF_PAYMENT",
                originalFileName: "old.pdf",
                uploadedAt: "2026-08-01",
                verificationStatus: "REJECTED",
                rejectionReason: "Illegible",
              },
            ]
          : [],
      );
      await render();
      await section("Application fee");
      if (replacing) {
        expect(wrapper.find(".file-preview").exists()).toBe(false);
        await clickButton(wrapper, "Preview payment evidence");
        expect(wrapper.get(".file-preview").text()).toBe("old-proof");
        await clickButton(wrapper, "Close payment preview");
        expect(wrapper.find(".file-preview").exists()).toBe(false);
      }
      const field = wrapper
        .findAllComponents(FormField)
        .find((field) => field.props("label") === "Proof of payment")!;
      const proof = new File(["evidence"], "proof.pdf", { type: "application/pdf" });
      field.vm.$emit("update:modelValue", replacing ? [proof] : proof);
      await flushPromises();
      const upload = context.request.mock.calls.find(
        ([path, options]) => path === "/api/documents/uploads" && options?.method === "POST",
      )!;
      const form = upload[1].body as FormData;
      expect(form.get("ownerType")).toBe("FINANCE_RECORD");
      expect(form.get("ownerId")).toBe("finance-reference");
      expect(form.get("documentTypeCode")).toBe("PROOF_OF_PAYMENT");
      expect(form.get("replacesDocumentId")).toBe(replacing ? "old-proof" : null);
      expect(showSuccess).toHaveBeenCalledWith(
        "Proof of payment uploaded",
        expect.stringContaining("You can submit while Finance checks your payment."),
      );
    },
  );
  it("reports proof upload failure and keeps the selected evidence available", async () => {
    configurePayment();
    await render();
    await section("Application fee");
    context.request.mockRejectedValueOnce(new Error("Storage unavailable"));
    const field = wrapper
      .findAllComponents(FormField)
      .find((field) => field.props("label") === "Proof of payment")!;
    field.vm.$emit("update:modelValue", new File(["evidence"], "proof.pdf"));
    await flushPromises();
    expect(context.showError).toHaveBeenCalledWith(
      "Proof of payment could not be uploaded",
      "Storage unavailable",
    );
    expect(field.props("modelValue")).toBeInstanceOf(File);
    expect(
      context.request.mock.calls.filter(
        ([path, options]) => path === "/api/documents/uploads" && options?.method === "POST",
      ),
    ).toHaveLength(1);
  });
  it("saves profile changes before continuing and carries the current version", async () => {
    await render();
    await setField(wrapper, "Phone number", "+263771999999");
    await nextSection();
    expect(context.request).toHaveBeenCalledWith(
      "/api/admissions/applications/application/profile",
      {
        method: "PUT",
        body: expect.objectContaining({
          primaryPhone: "+263771999999",
          expectedVersion: 4,
          middleNames: null,
        }),
      },
    );
    expect(wrapper.get("h1").text()).toBe("Next of kin");
    await clickButton(wrapper, "Save");
    expect(wrapper.text()).toContain("Complete the highlighted fields.");
    expect(context.notify).not.toHaveBeenCalled();
    await clickButton(wrapper, "Back");
    expect(wrapper.find('.field[data-label="First name"]').exists()).toBe(true);
  });
  it("keeps an incomplete or failed profile on the same step", async () => {
    await render();
    await setField(wrapper, "Phone number", "");
    await nextSection();
    expect(wrapper.find("#inline-record-editor").exists()).toBe(false);
    await setField(wrapper, "Phone number", "+263771999999");
    context.request.mockRejectedValueOnce(new Error("Duplicate identity"));
    await nextSection();
    expect(context.showError).toHaveBeenCalledWith(
      "Profile could not be saved",
      "Duplicate identity",
    );
    expect(wrapper.find("#inline-record-editor").exists()).toBe(false);
    await clickButton(wrapper, "Save");
    expect(context.notify).toHaveBeenCalledWith(expect.objectContaining({ title: "Saved" }));
  });
  it("unlocks identity capture on stored evidence without waiting for OCR", async () => {
    workspace.documents.requirements = [
      {
        requirementCode: "NATIONAL_ID",
        requirementName: "National ID",
        captureSectionCode: "PERSONAL_DETAILS",
        state: "MISSING",
        required: true,
        documentId: null,
      },
    ];
    await render();
    expect(wrapper.text()).toContain("Upload the required identity evidence to continue");
    await clickButton(wrapper, "Upload National ID");
    expect(wrapper.text()).not.toContain("Upload the required identity evidence to continue");
    expect(context.request.mock.calls.some(([path]) => path.includes("prefill"))).toBe(false);
  });
});

describe("legacy employment evidence and applicant-visible declarations", () => {
  it.each(["DRAFT", "SUBMITTED"])(
    "shows only the employer's linked evidence in %s",
    async (status) => {
      workspace.application.status = status;
      workspace.employmentHistory = [
        recordCases[1]!.record,
        { ...recordCases[1]!.record, id: "second", employerName: "Second employer" },
      ];
      workspace.documents.requirements = [
        {
          requirementCode: "EMPLOYMENT_RECORD_RECORD",
          requirementName: "Work experience evidence",
          state: "VERIFIED",
          documentId: "proof",
          fileName: "employer.pdf",
          required: false,
        },
      ];
      await render();
      await section("Employment history");
      if (status === "DRAFT") {
        const proof = wrapper
          .findAllComponents(EvidenceUploader)
          .filter((child) => child.props("label") === "Work experience document");
        expect(proof).toHaveLength(1);
        expect(proof[0]!.props("documentTypeCode")).toBe("EMPLOYMENT_RECORD_RECORD");
        expect(proof[0]!.props("existingDocumentId")).toBe("proof");
        const previous = context.request.mock.calls.filter(([path]) =>
          path.endsWith("/workspace"),
        ).length;
        proof[0]!.vm.$emit("uploaded", { id: "new-proof" });
        await flushPromises();
        expect(
          context.request.mock.calls.filter(([path]) => path.endsWith("/workspace")).length,
        ).toBeGreaterThan(previous);
      } else {
        expect(wrapper.text()).toContain("employer.pdf · VERIFIED");
        expect(wrapper.text()).not.toContain("Upload Work experience document");
      }
    },
  );
  it.each([true, false])("keeps own employment independent of dependency %s", async (member) => {
    Object.assign(workspace.application, { ageAtApplication: 24, applicationDate: "2027-01-03" });
    workspace.profile.staffSponsorship = {
      staffMember: member,
      staffDependant: !member,
      employeeNumber: "UZ-015",
      relationship: "Parent",
    };
    await render();
    await section("Review and declaration");
    expect(wrapper.text()).toContain("University staff member: " + (member ? "Yes" : "No"));
    expect(wrapper.text()).toContain("Staff dependant: " + (!member ? "Yes" : "No"));
    expect(wrapper.text()).toContain("UZ-015");
    expect(wrapper.text()).toContain("Parent");
    expect(wrapper.text()).toMatch(/Age on .*24/);
  });
  it.each(["VERIFIED", "REJECTED"])(
    "shows the nominee's %s status to the applicant",
    async (verificationStatus) => {
      workspace.referees = [
        { ...recordCases[2]!.record, invitationStatus: "SUBMITTED", verificationStatus },
      ];
      await render();
      await section("Referees");
      expect(wrapper.text()).toMatch(
        verificationStatus === "VERIFIED" ? /Reference verified/ : /another referee/,
      );
    },
  );
});
