// Author: Tinashe K
import { mount, flushPromises } from "@vue/test-utils";
import { expect, vi, beforeEach, it } from "vitest";
import NextAction from "../../components/domain/admissions/EmhareAdmissionsNextAction.vue";
import type { AdmissionsWorkItemCase } from "../../types/admissions";

const request = vi.fn();
beforeEach(() => {
  request.mockReset().mockResolvedValue(["Reviewer"]);
  vi.stubGlobal("useEmhareApi", () => ({ request }));
});
const terms = {
  offerType: "FIRM",
  acceptanceDeadline: "2027-02-02",
  commencementDate: "2027-03-03",
};
const review = { status: "OPEN", recommendationAcademicUnitId: "science" };
function item(stage: string, action: string, application = {}, extra = {}) {
  return {
    workspace: {
      application: { status: "SUBMITTED", programmeChoices: [], ...application },
      workflowProgress: { currentStageCode: stage },
    },
    availableActions: [action],
    documentVersions: [],
    publications: [],
    ...extra,
  } as unknown as AdmissionsWorkItemCase;
}
function render(record: AdmissionsWorkItemCase, checks = {}) {
  return mount(NextAction, {
    props: { item: record, checks },
    global: { stubs: { UButton: { props: ["label"], template: "<button>{{label}}</button>" } } },
  });
}
it.each([
  ["VERIFICATION", "verifyAllDetails", { all: true }, {}, {}],
  ["VERIFICATION", "recheckVerification", { qualifications: true }, {}, {}],
  ["ACADEMIC_REVIEW", "RECORD_ACADEMIC_RECOMMENDATION", {}, {}, { academicReview: review }],
  ["ADMISSION_DECISION", "RECORD_ADMISSION_DECISION", {}, {}, {}],
  ["OFFER", "UPDATE_OFFER", {}, {}, { offer: {} }],
  ["OFFER", "UPDATE_OFFER", {}, {}, { offer: { offerType: "FIRM" } }],
  ["OFFER", "UPDATE_OFFER", {}, {}, { offer: { ...terms, commencementDate: null } }],
  ["OFFER", "GENERATE_OFFER_DOCUMENT", {}, {}, { offer: terms }],
  [
    "OFFER",
    "PUBLISH_AND_SEND",
    {},
    {},
    { offer: { ...terms, currentDocumentVersionId: "letter" } },
  ],
  ["RESPONSE", "RETRY_EMAIL", {}, {}, { publications: [{ current: true, emailStatus: "FAILED" }] }],
] as const)(
  "offers one permitted action at %s for %s",
  async (stage, action, checks, application, extra) => {
    const wrapper = render(item(stage, action, application, extra), checks);
    await wrapper.get("button").trigger("click");
    expect(wrapper.emitted("perform")).toEqual([[action]]);
    expect(request).not.toHaveBeenCalled();
  },
);
it("limits the handoff to the claimed unit, removes stale names and handles unavailable assignments", async () => {
  const wrapper = render(
    item(
      "ACADEMIC_REVIEW",
      "",
      { researchCase: true },
      { academicReview: { ...review, status: "CLAIMED", claimedByUserId: "reviewer" } },
    ),
  );
  await flushPromises();
  expect(request).toHaveBeenCalledWith(
    "/api/core/admissions/action-staff?task=ACADEMIC_REVIEW&research=true&unit=science&claimant=reviewer",
  );
  expect(wrapper.text()).toContain("Reviewer");
  expect(wrapper.find("button").exists()).toBe(false);
  request.mockResolvedValueOnce([]);
  await wrapper.setProps({
    item: item("ACADEMIC_REVIEW", "", {}, { academicReview: { ...review, status: "RETURNED" } }),
  });
  await flushPromises();
  expect(wrapper.text()).toContain("Revise");
  expect(wrapper.text()).toContain("assignments");
  request.mockRejectedValueOnce(Error());
  await wrapper.setProps({ item: item("ADMISSION_DECISION", "") });
  await flushPromises();
  expect(wrapper.text()).toContain("unavailable");
  let finish!: (names: string[]) => void;
  request.mockReturnValueOnce(new Promise<string[]>((resolve) => (finish = resolve)));
  await wrapper.setProps({ item: item("VERIFICATION", "") });
  await wrapper.setProps({ item: item("OFFER", "", {}, { offer: terms }) });
  finish(["Old reviewer"]);
  await flushPromises();
  expect(wrapper.text()).not.toContain("Old reviewer");
  expect(wrapper.text()).toContain("Reviewer");
});
it.each([
  ["VERIFICATION", { status: "DRAFT" }, {}, "submit"],
  ["VERIFICATION", { paymentClearanceStatus: "UNRATED" }, {}, "exchange rate"],
  ["VERIFICATION", { paymentClearanceStatus: "PENDING" }, {}, "pay"],
  ["ACADEMIC_REVIEW", {}, {}, "routing"],
  ["OFFER", {}, {}, "draft"],
  ["OFFER", {}, { offer: terms, documentVersions: [{ status: "REQUESTED" }] }, "prepared"],
  ["RESPONSE", {}, { publications: [{ current: true, emailStatus: "DELIVERED" }] }, "applicant"],
  ["RESPONSE", {}, { offer: { status: "EXPIRED" } }, ""],
  ["RESPONSE", { status: "WITHDRAWN" }, {}, ""],
  ["UNKNOWN", {}, {}, ""],
] as const)("does not assign staff for %s %o %o", (stage, application, extra, expected) => {
  const wrapper = render(item(stage, "", application, extra));
  expect(wrapper.text()).toContain(expected);
  expect(wrapper.find("button").exists()).toBe(false);
  expect(request).not.toHaveBeenCalled();
});
it.each([
  [
    {
      paymentClearanceStatus: "PENDING",
      payment: { status: "PENDING", reference: "F", financePaymentReferenceId: "1" },
    },
    { payment: true },
    "payment-verification",
    "PAYMENT",
  ],
  [{}, { documents: true, pendingDocuments: true }, "reviewDocuments", "DOCUMENTS"],
  [
    {},
    { qualifications: true, pendingDocuments: true, pendingQualifications: true },
    "reviewQualifications",
    "DOCUMENTS",
  ],
] as const)(
  "provides a direct link to outstanding evidence or a permitted handoff %o %o",
  async (application, checks, target, task) => {
    const record = item("VERIFICATION", "", application);
    const wrapper = render(record, checks);
    if (target === "payment-verification")
      expect(wrapper.get("a").attributes("href")).toBe("#" + target);
    else {
      await wrapper.get("button").trigger("click");
      expect(wrapper.emitted("perform")).toEqual([[target]]);
    }
    expect(request).not.toHaveBeenCalled();
    await wrapper.setProps({ checks: { pendingDocuments: true } });
    expect(request).toHaveBeenCalledWith("/api/core/admissions/action-staff?task=" + task);
  },
);

it.each([
  ["ADMISSION_DECISION", "RECORD_ACADEMIC_RECOMMENDATION", "Make a recommendation"],
  ["ACADEMIC_REVIEW", "RECORD_ADMISSION_DECISION", "Decide on admission"],
])("offers the staff member's open programme action during %s", async (stage, action, label) => {
  const wrapper = render(item(stage, action, {}, { academicReview: review }));
  expect(wrapper.get("button").text()).toBe(label);
  await wrapper.get("button").trigger("click");
  expect(wrapper.emitted("perform")).toEqual([[action]]);
  expect(request).not.toHaveBeenCalled();
});

it("limits decision staff to the unit with a pending recommendation", async () => {
  render(
    item(
      "ADMISSION_DECISION",
      "",
      {},
      {
        programmeReviews: [{ review, recommendation: { reviewStatus: "PENDING" } }],
      },
    ),
  );
  await flushPromises();
  expect(request).toHaveBeenCalledWith(
    "/api/core/admissions/action-staff?task=ADMISSION_DECISION&unit=science",
  );
});
