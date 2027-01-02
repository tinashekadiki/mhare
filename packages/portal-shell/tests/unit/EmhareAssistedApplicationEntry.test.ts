// Author: Tinashe K
import { mount, flushPromises } from "@vue/test-utils";
import { computed, defineComponent, ref } from "vue";
import { beforeEach, describe, it, expect, vi } from "vitest";
import EmhareAssistedApplicationEntry from "../../components/domain/admissions/EmhareAssistedApplicationEntry.vue";
import type { ApplicantApplicationWorkspace } from "../../types/admissions";

const request = vi.fn();
const showError = vi.fn();
Object.assign(globalThis, { ref, computed });
vi.stubGlobal("useEmhareApi", () => ({ request, errorMessage: String }));
vi.stubGlobal("useEmhareConfirm", () => ({ showError }));
const workspace = {
  application: { id: "case-1", programmeChoices: [{ id: "choice-2", programmeId: "programme" }] },
  profile: { id: "applicant", userId: "owner", firstName: "Rudo", version: 3 },
  programmeEntryPreferences: [{ programmeChoiceId: "choice-2", entryOptionId: "honours" }],
  qualifications: [
    {
      id: "sitting",
      level: "O_LEVEL",
      institutionName: "High School",
      version: 2,
      documentId: "evidence",
      results: [{ subject: { id: "maths" }, grade: "F", principalSubject: false }],
    },
  ],
} as unknown as ApplicantApplicationWorkspace;
function render() {
  return mount(EmhareAssistedApplicationEntry, {
    props: { workspace },
    global: {
      stubs: {
        EmhareFormField: defineComponent({
          name: "EmhareFormField",
          props: ["label", "modelValue", "disabled", "params"],
          emits: ["update:modelValue"],
          template:
            '<input :aria-label="label" :value="modelValue" :disabled="disabled" @input="$emit(\'update:modelValue\',$event.target.value)" />',
        }),
        UButton: defineComponent({
          props: ["label", "disabled"],
          template: '<button :disabled="disabled">{{ label }}</button>',
        }),
        UCheckbox: true,
        EmhareEvidenceUploader: true,
        EmhareStaffSponsorshipFields: true,
      },
    },
  });
}
const source = "Applicant's signed paper application";
describe("staff-assisted draft entry", () => {
  beforeEach(() => vi.clearAllMocks());
  it("records the supplied profile source, retains the version and keeps a failed edit open", async () => {
    const wrapper = render();

    await wrapper.get("button").trigger("click");
    await flushPromises();
    await wrapper.get('[aria-label="First name"]').setValue("Rufaro");
    await wrapper.get('[aria-label="Source of this entry"]').setValue(source);
    request.mockRejectedValueOnce(new Error("Version changed"));
    await wrapper.get("form").trigger("submit");
    await flushPromises();
    expect(showError).toHaveBeenCalled();
    expect(wrapper.get('[aria-label="First name"]').element).toHaveProperty("value", "Rufaro");
    request.mockResolvedValueOnce({});
    await wrapper.get("form").trigger("submit");
    await flushPromises();
    expect(request).toHaveBeenLastCalledWith(
      "/api/admissions/applications/case-1/assisted-entry/profile",
      {
        method: "PUT",
        body: {
          source,
          profile: { firstName: "Rufaro", expectedVersion: 3, staffSponsorship: null },
        },
      },
    );
    expect(wrapper.emitted("saved")).toHaveLength(1);
  });
  it("saves original ranked programme and entry preferences with their source", async () => {
    const wrapper = render();
    request.mockResolvedValueOnce({
      items: [
        {
          id: "programme",
          code: "ABC",
          name: "Programme",
          academicUnit: "Science",
          entryOptions: [{ id: "honours", name: "Honours" }],
        },
      ],
    });
    await wrapper.findAll("button")[2]!.trigger("click");
    await flushPromises();
    await wrapper.get('[aria-label="Source of this entry"]').setValue(source);
    await wrapper.get("form").trigger("submit");
    await flushPromises();
    expect(request).toHaveBeenLastCalledWith(
      "/api/admissions/applications/case-1/programme-choices/staff-amendment",
      {
        method: "PUT",
        body: {
          choices: [{ programmeId: "programme", entryOptionIds: ["honours"] }],
          changeReason: source,
        },
      },
    );
  });
  it("excludes saved subjects from added rows and retains the current choice", async () => {
    const wrapper = render();
    await wrapper.findAll("button")[1]!.trigger("click");
    await wrapper.get('[aria-label="Qualification record"]').setValue("sitting");
    await wrapper
      .findAll("button")
      .find((button) => button.text() === "Add subject")!
      .trigger("click");
    const fields = wrapper
      .findAllComponents({ name: "EmhareFormField" })
      .filter((field) => field.props("label") === "Subject");
    expect(fields[1]!.props("params")).toEqual({ level: "O_LEVEL", excludeIds: "maths" });
    await wrapper.findAll('[aria-label="Subject"]')[1]!.setValue("english");
    expect(fields[0]!.props("params")).toEqual({ level: "O_LEVEL", excludeIds: "english" });
  });
  it("preserves failing grades, the sitting version and linked evidence without assigning A Level principal status to O Level results", async () => {
    const wrapper = render();

    await wrapper.findAll("button")[1]!.trigger("click");
    await flushPromises();
    await wrapper.get('[aria-label="Qualification record"]').setValue("sitting");
    await wrapper.get('[aria-label="Source of this entry"]').setValue(source);
    await wrapper.get("form").trigger("submit");
    await flushPromises();
    expect(request).toHaveBeenLastCalledWith(
      "/api/admissions/applications/case-1/assisted-entry/qualifications",
      {
        method: "POST",
        body: {
          source,
          sittingId: "sitting",
          qualification: expect.objectContaining({
            expectedVersion: 2,
            level: "O_LEVEL",
            documentId: "evidence",
            results: [{ subjectId: "maths", grade: "F", principalSubject: false }],
          }),
        },
      },
    );
  });
});

describe("capturing an applicant's new qualifications", () => {
  it.each([
    ["A_LEVEL", "A_LEVEL"],
    ["MASTERS", "DEGREE"],
    ["CERTIFICATE", "OTHER"],
    ["DIPLOMA", "DIPLOMA"],
  ])("retains %s and submits its academic level and evidence", async (kind, level) => {
    request.mockReset();
    const wrapper = render();
    const field = (label: string) => wrapper.get('[aria-label="' + label + '"]');
    const button = (label: string) =>
      wrapper.findAll("button").find((button) => button.text() === label)!;
    await button("Enter qualifications").trigger("click");
    await flushPromises();
    await field("Qualification type").setValue(kind);
    await field("School or awarding institution").setValue("Example institution");
    await field("Year written or awarded").setValue("2024");
    if (kind === "A_LEVEL") {
      await field("Examination board").setValue("board");
      await field("Centre number").setValue("C101");
      await field("Candidate number").setValue("N193");
      await button("Add subject").trigger("click");
      await button("Remove subject").trigger("click");
      await field("Subject").setValue("maths");
      await field("Grade").setValue("B");
    } else {
      await field("Qualification title").setValue("Engineering");
      await field("Duration in months").setValue("24");
    }
    await field("Source of this entry").setValue(source);
    expect(button("Save assisted entry").attributes("disabled") !== undefined).toBe(true);
    await wrapper
      .findComponent({ name: "EmhareEvidenceUploader" })
      .vm.$emit("uploaded", { id: "document-1" });
    await flushPromises();
    await wrapper.get("form").trigger("submit");
    await flushPromises();
    const saved = request.mock.calls.at(-1)!;
    expect(saved[1].body).toMatchObject({
      sittingId: null,
      source,
      qualification: {
        level,
        awardTypeCode: kind === "A_LEVEL" ? null : kind,
        documentId: "document-1",
        results:
          kind === "A_LEVEL" ? [{ subjectId: "maths", grade: "B", principalSubject: true }] : [],
      },
    });
    wrapper.unmount();
  });
});
