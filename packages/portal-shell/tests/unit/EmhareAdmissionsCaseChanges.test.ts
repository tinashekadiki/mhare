// Author: Tinashe K
import { mount, flushPromises } from "@vue/test-utils";
import { ref, computed, onMounted } from "vue";
import { expect, vi, beforeEach, it } from "vitest";
import EmhareCorrectionHandoffs from "../../components/domain/admissions/EmhareCorrectionHandoffs.vue";
import EmhareReturningStudentReviews from "../../components/domain/registry/EmhareReturningStudentReviews.vue";
import EmhareDecisionCorrections from "../../components/domain/admissions/EmhareDecisionCorrections.vue";
import EmhareIntakeMove from "../../components/domain/admissions/EmhareIntakeMove.vue";
const request = vi.fn(),
  confirmAction = vi.fn(),
  showError = vi.fn();
Object.assign(globalThis, { ref, computed, onMounted });
vi.stubGlobal("useEmhareApi", () => ({ request, errorMessage: String }));
vi.stubGlobal("useEmhareConfirm", () => ({ showError, confirmAction }));
const global = {
  stubs: {
    UButton: {
      props: ["label", "type", "disabled"],
      template: '<button :type="type" :disabled="disabled">{{label}}</button>',
    },
    UFormField: { template: "<label><slot/></label>" },
    EmhareFormField: {
      props: ["modelValue"],
      emits: ["update:modelValue"],
      template: `<textarea :value="modelValue" @input="$emit('update:modelValue',$event.target.value)"></textarea>`,
    },
    USelect: {
      props: ["modelValue", "items"],
      emits: ["update:modelValue"],
      template: `<select :value="modelValue" @change="$emit('update:modelValue',$event.target.value)"><option v-for="item in items" :value="item.value">{{item.label}}</option></select>`,
    },
  },
};
const evidence = "Original signed instruction and case record";
const cases = [
  { applicationId: "a", intakeId: "old", applicationNumber: "APP1" },
  { applicationId: "b", intakeId: "old", applicationNumber: "APP2" },
];
const pending = {
  id: "correction",
  state: "PENDING",
  originalStatus: "ACCEPTED",
  evidence,
  decisionReason: null,
};
const correction = (canRequest: boolean, canDecide: boolean, applicationStatus = "ACCEPTED") =>
  mount(EmhareDecisionCorrections, {
    props: { applicationId: "a", applicationStatus, canRequest, canDecide },
    global,
  });
beforeEach(() => {
  vi.resetAllMocks();
  confirmAction.mockResolvedValue(true);
});
it("retains the correction identifier across an ambiguous request and refreshes the history", async () => {
  request.mockResolvedValueOnce([]);
  const view = correction(true, false);
  await flushPromises();
  await view.get("form").trigger("submit");
  expect(request).toHaveBeenCalledTimes(1);
  await view.get("textarea").setValue(evidence);
  request.mockRejectedValueOnce(Error("connection lost"));
  await view.get("form").trigger("submit");
  await flushPromises();
  expect(showError).toHaveBeenCalledOnce();
  const attempt = request.mock.calls[1];
  request.mockResolvedValueOnce(pending).mockResolvedValueOnce([pending]);
  await view.get("form").trigger("submit");
  await flushPromises();
  expect(request.mock.calls[2]).toEqual(attempt);
  expect(view.emitted("saved")).toHaveLength(1);
  expect(view.text()).toContain("PENDING");
  expect(view.find("form").exists()).toBe(false);
});
it.each([true, false])("confirms and saves a checker decision (approve %s)", async (approve) => {
  request.mockResolvedValueOnce([pending]);
  const view = correction(false, true);
  await flushPromises();
  await view.get("textarea").setValue(evidence);
  const button = view.findAll("button")[approve ? 0 : 1]!;
  confirmAction.mockResolvedValueOnce(false);
  await button.trigger("click");
  await flushPromises();
  expect(request).toHaveBeenCalledTimes(1);
  request
    .mockResolvedValueOnce({})
    .mockResolvedValueOnce([
      { ...pending, state: approve ? "AWAITING_REGISTRY" : "REJECTED", decisionReason: evidence },
    ]);
  await button.trigger("click");
  await flushPromises();
  expect(request).toHaveBeenCalledWith(
    "/api/admissions/applications/a/decision-corrections/correction/decision",
    { method: "POST", body: { approve, reason: evidence } },
  );
  expect(view.text()).toContain(approve ? "Awaiting Registry decision" : "REJECTED");
  expect(view.find("button").exists()).toBe(false);
});
it("handles unreadable and ineligible correction cases", async () => {
  request.mockRejectedValueOnce(Error("forbidden"));
  const failed = correction(true, true);
  await flushPromises();
  expect(showError).toHaveBeenCalledOnce();
  expect(failed.text()).toBe("");
  request.mockResolvedValueOnce([]);
  const draft = correction(true, false, "DRAFT");
  await flushPromises();
  expect(draft.text()).toBe("");
});
it("preserves per-case move identifiers and displays independent outcomes", async () => {
  request.mockResolvedValueOnce([
    { intakeId: "old", name: "Origin" },
    { intakeId: "next", name: "Destination" },
  ]);
  const view = mount(EmhareIntakeMove, { props: { cases }, global });
  await view.get("button").trigger("click");
  await flushPromises();
  expect(view.text()).not.toContain("Origin");
  await view.get("select").setValue("next");
  await view.get("textarea").setValue(evidence);
  confirmAction.mockResolvedValueOnce(false);
  await view.get("form").trigger("submit");
  await flushPromises();
  expect(request).toHaveBeenCalledTimes(1);
  request.mockRejectedValueOnce(Error("timeout"));
  await view.get("form").trigger("submit");
  await flushPromises();
  const attempt = request.mock.calls[1];
  request.mockResolvedValueOnce([
    { applicationId: "a", movement: { movementId: "m" }, problem: null },
    { applicationId: "b", movement: null, problem: "Registry must decide" },
  ]);
  await view.get("form").trigger("submit");
  await flushPromises();
  expect(request.mock.calls[2]).toEqual(attempt);
  expect(view.text()).toContain("APP2 · Registry must decide");
  expect(view.text()).toContain("APP1 · Moved");
  expect(view.emitted("saved")).toHaveLength(1);
});
it("lets the operator cancel and handles an empty intake catalogue and catalogue outage", async () => {
  request.mockRejectedValueOnce(Error("unavailable")).mockResolvedValueOnce([]);
  const view = mount(EmhareIntakeMove, { props: { cases }, global });
  await view.get("button").trigger("click");
  await flushPromises();
  expect(showError).toHaveBeenCalledOnce();
  await view.get("button").trigger("click");
  await flushPromises();
  expect(view.text()).toContain("no other open intake");
  await view.get("form").trigger("submit");
  expect(request).toHaveBeenCalledTimes(2);
  await view
    .findAll("button")
    .find((button) => button.text() === "Cancel")!
    .trigger("click");
  expect(view.find("form").exists()).toBe(false);
  await view.setProps({ cases: [] });
  expect(view.find("button").exists()).toBe(false);
});

it.each(["registry", "finance"] as const)(
  "checks a linked record, cancellation and retry for the %s reviewer",
  async (owner) => {
    const reference = "00000000-0000-4000-8000-000000000001";
    const row = {
      id: "handoff",
      applicationNumber: "A02",
      originalStatus: "CONVERTED",
      evidence,
      decisionReason: evidence,
      registryAction: owner === "finance" ? "NO_CHANGE" : null,
    };
    request.mockResolvedValueOnce([row]);
    const view = mount(EmhareCorrectionHandoffs, { props: { owner }, global });
    await flushPromises();
    await view.get("button").trigger("click");
    const form = view.get("form");
    await form.trigger("submit");
    expect(request).toHaveBeenCalledTimes(1);
    const action = owner === "registry" ? "REGISTRATION_AMENDMENT" : "CREDIT_NOTE";
    await view.get("select").setValue(action);
    await view.findAll("textarea")[1]!.setValue(evidence);
    await view.findAll("textarea")[0]!.setValue("invalid");
    await form.trigger("submit");
    expect(confirmAction).not.toHaveBeenCalled();
    await view.findAll("textarea")[0]!.setValue(reference);
    confirmAction.mockResolvedValueOnce(false);
    await form.trigger("submit");
    await flushPromises();
    request.mockRejectedValueOnce(Error("original records conflict"));
    await form.trigger("submit");
    await flushPromises();
    expect(showError).toHaveBeenCalledOnce();
    request.mockResolvedValueOnce({ state: "RECONCILED" }).mockResolvedValueOnce([]);
    await form.trigger("submit");
    await flushPromises();
    expect(request).toHaveBeenCalledWith(
      "/api/admissions/correction-handoffs/" + owner + "/handoff",
      { method: "POST", body: { action, reason: evidence, recordId: reference } },
    );
    expect(view.text()).toContain("No cases awaiting");
  },
);
it("confirms a decision to retain an existing enrolment and paginates", async () => {
  const rows = Array.from({ length: 25 }, (_, i) => ({
    id: String(i),
    applicationNumber: String(i),
    originalStatus: "CONVERTED",
    evidence,
    decisionReason: evidence,
  }));
  request.mockResolvedValueOnce(rows);
  const view = mount(EmhareCorrectionHandoffs, { props: { owner: "registry" }, global });
  await flushPromises();
  const click = (label: string) =>
    view
      .findAll("button")
      .find((b) => b.text() === label)!
      .trigger("click");
  request.mockResolvedValueOnce([]);
  await click("Next");
  await flushPromises();
  request.mockResolvedValueOnce(rows);
  await click("Previous");
  await flushPromises();
  await click("Review outcome");
  await click("Cancel");
  await click("Review outcome");
  await view.get("select").setValue("NO_CHANGE");
  await view.get("textarea").setValue(evidence);
  request
    .mockResolvedValueOnce({ state: "AWAITING_FINANCE" })
    .mockRejectedValueOnce(Error("unavailable"));
  await view.get("form").trigger("submit");
  await flushPromises();
  expect(showError).toHaveBeenCalledOnce();
  expect(request).toHaveBeenCalledWith("/api/admissions/correction-handoffs/registry/0", {
    method: "POST",
    body: { action: "NO_CHANGE", recordId: null, reason: evidence },
  });
});
it("uses the verified permanent number and lets Registry resolve a failed verification", async () => {
  request.mockRejectedValueOnce(Error("unavailable"));
  const view = mount(EmhareReturningStudentReviews, { global });
  await flushPromises();
  expect(view.get("[role=alert]").text()).toContain("unavailable");
  const item = {
    id: "r1",
    applicationNumber: "A1",
    applicantName: "Applicant",
    programmeName: "Arts",
    declaredStudentNumber: null,
  };
  const click = (label: string) =>
    view
      .findAll("button")
      .find((b) => b.text() === label)!
      .trigger("click");
  request.mockResolvedValueOnce([item]);
  await click("Refresh identity reviews");
  await flushPromises();
  await click("Review identity");
  await view.get("form").trigger("submit");
  expect(request).toHaveBeenCalledTimes(2);
  await click("Cancel");
  await click("Review identity");
  await view.findAll("textarea")[0]!.setValue("R01");
  await view.findAll("textarea")[1]!.setValue(evidence);
  request.mockRejectedValueOnce(Error("student identity conflicts"));
  await view.get("form").trigger("submit");
  await flushPromises();
  expect(showError).toHaveBeenCalledOnce();
  request.mockResolvedValueOnce({}).mockResolvedValueOnce([]);
  await view.get("form").trigger("submit");
  await flushPromises();
  expect(request).toHaveBeenCalledWith(
    "/api/student-records/conversions/identity-reviews/r1/verify",
    { method: "POST", body: { permanentNumber: "R01", evidence } },
  );
  expect(view.emitted("verified")).toHaveLength(1);
});
