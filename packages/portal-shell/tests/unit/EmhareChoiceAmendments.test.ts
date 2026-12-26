// Author: Tinashe K
import { mount, flushPromises } from "@vue/test-utils";
import { ref, computed, onMounted } from "vue";
import { vi, it, expect, beforeEach } from "vitest";
import ChoiceRequest from "../../components/domain/admissions/EmhareChoiceChangeRequest.vue";
import ChoicePeriod from "../../components/domain/admissions/EmhareChoiceChangePeriod.vue";
Object.assign(globalThis, { ref, computed, onMounted });
const request = vi.fn(),
  showError = vi.fn();
vi.stubGlobal("useEmhareApi", () => ({ request, errorMessage: String }));
vi.stubGlobal("useEmhareConfirm", () => ({ showError }));
const global = {
  stubs: {
    EmhareCollectionControls: true,
    UButton: {
      props: ["type", "label", "disabled"],
      template: '<button :type="type" :disabled="disabled">{{label}}</button>',
    },
    EmhareFormField: {
      props: ["modelValue", "label", "items", "type", "multiple"],
      emits: ["update:modelValue"],
      template: `<select v-if="type==='select'" :aria-label="label" :multiple="multiple" :value="modelValue" @change="$emit('update:modelValue',multiple?Array.from($event.target.selectedOptions).map(o=>o.value):$event.target.value)"><option v-for="item in items" :value="item.value">{{item.label}}</option></select><textarea v-else :aria-label="label" :value="modelValue" @input="$emit('update:modelValue',$event.target.value)"></textarea>`,
    },
  },
};
const reason = "Verified application change memo";
const first = {
  id: "first",
  name: "Arts",
  code: "BA",
  academicUnit: "Languages",
  entryOptions: [{ id: "option", name: "French" }],
};
const second = {
  id: "second",
  name: "Physics",
  code: "BSc",
  academicUnit: "Science",
  entryOptions: [],
};
const current = [{ programmeId: first.id, entryOptionIds: ["option"] }];
const state = {
  canRequest: true,
  maximumChoices: 2,
  totalElements: 1,
  options: [first, second],
  current,
  history: [],
};
const proposal = {
  id: "change1",
  original: current,
  requested: [{ programmeId: "missing", entryOptionIds: ["old-option"] }],
  requestReason: reason,
  decisionReason: null,
  outcome: "PENDING",
};
beforeEach(() => vi.resetAllMocks());
it("edits the ranked preferences without changing the original or losing the request on retry", async () => {
  request.mockResolvedValueOnce(state);
  const view = mount(ChoiceRequest, { props: { applicationId: "case1" }, global });
  await flushPromises();
  const click = (label: string) =>
    view
      .findAll("button")
      .find((b) => b.text() === label)!
      .trigger("click");
  await click("Request a choice change");
  await click("Cancel");
  await click("Request a choice change");
  expect(view.find('[aria-label="Entry preferences in rank order"]').exists()).toBe(true);
  await click("Add preference");
  await view.get('[aria-label="Preference 2"]').setValue("second");
  await view.get('[aria-label="Preference 1"]').setValue("second");
  await view
    .findAll("button")
    .find((button) => button.text() === "Remove preference")!
    .trigger("click");
  await view.get("form").trigger("submit");
  expect(request).toHaveBeenCalledTimes(1);
  await view.get("textarea").setValue(reason);
  request
    .mockRejectedValueOnce(Error("network interruption"))
    .mockResolvedValueOnce({})
    .mockResolvedValueOnce({ ...state, canRequest: false, history: [proposal] });
  await view.get("form").trigger("submit");
  await flushPromises();
  await view.get("form").trigger("submit");
  await flushPromises();
  expect(request.mock.calls[1]).toEqual(request.mock.calls[2]);
  expect(request.mock.calls[1]![1].body.choices).toEqual([
    { programmeId: "second", entryOptionIds: [] },
  ]);
  expect(current[0]!.entryOptionIds).toEqual(["option"]);
  expect(view.text()).toContain("French");
  expect(view.text()).toContain("missing · old-option");
  expect(view.emitted("saved")).toHaveLength(1);
});
it.each([true, false])("submits the scoped reviewer decision (approved %s)", async (approve) => {
  request.mockResolvedValueOnce({ ...state, canRequest: false, history: [proposal] });
  const view = mount(ChoiceRequest, { props: { applicationId: "case1", staff: true }, global });
  await flushPromises();
  expect(request).toHaveBeenCalledWith(
    expect.stringContaining(
      "/api/admissions/applications/case1/choice-changes/review?page=0&size=25",
    ),
  );
  await view.get("textarea").setValue(reason);
  request.mockResolvedValueOnce({}).mockResolvedValueOnce({
    ...state,
    canRequest: false,
    history: [{ ...proposal, outcome: approve ? "APPROVED" : "REJECTED", decisionReason: reason }],
  });
  await view.findAll("button")[approve ? 0 : 1]!.trigger("click");
  await flushPromises();
  expect(request).toHaveBeenCalledWith(
    "/api/admissions/applications/case1/choice-changes/change1/decision",
    { method: "POST", body: { approved: approve, reason } },
  );
  expect(view.find("button").exists()).toBe(false);
});
it("keeps inactive applicants out of the amendment form and reports lookup errors", async () => {
  request
    .mockRejectedValueOnce(Error("denied"))
    .mockResolvedValueOnce({ ...state, canRequest: false });
  const firstView = mount(ChoiceRequest, { props: { applicationId: "case1" }, global });
  await flushPromises();
  expect(showError).toHaveBeenCalledOnce();
  expect(firstView.text()).toBe("");
  const inactive = mount(ChoiceRequest, { props: { applicationId: "case2" }, global });
  await flushPromises();
  expect(inactive.text()).toBe("");
});
it("persists dated and closed windows with the version returned by Admissions", async () => {
  const page = mount(ChoicePeriod, { props: { intakeId: "intake" }, global });
  const click = (label: string) =>
    page
      .findAll("button")
      .find((b) => b.text() === label)!
      .trigger("click");
  request.mockRejectedValueOnce(Error("denied"));
  await click("Programme choice-change period");
  await flushPromises();
  expect(showError).toHaveBeenCalledOnce();
  const window = { opensAt: null, closesAt: null, version: null };
  request.mockResolvedValueOnce(window);
  await click("Programme choice-change period");
  await flushPromises();
  await click("Cancel");
  request.mockResolvedValueOnce(window);
  await click("Programme choice-change period");
  await flushPromises();
  expect(page.find("textarea").exists()).toBe(false);
  await page.findAll("input")[0]!.setValue("2026-12-01T10:00");
  expect(page.findAll("button")[0]!.attributes("disabled")).toBeDefined();
  await page.findAll("input")[1]!.setValue("2026-12-02T10:00");
  request.mockRejectedValueOnce(Error("stale")).mockResolvedValueOnce({});
  await click("Save period");
  await flushPromises();
  expect(showError).toHaveBeenCalledTimes(2);
  await click("Save period");
  await flushPromises();
  const saved = request.mock.calls.at(-1)![1].body;
  expect(saved).not.toHaveProperty("reason");
  expect(saved.opensAt).toBe(new Date("2026-12-01T10:00").toISOString());
  request.mockResolvedValueOnce({ ...saved, version: 1 });
  await click("Programme choice-change period");
  await flushPromises();
  await page.findAll("input")[0]!.setValue("");
  await page.findAll("input")[1]!.setValue("");
  await page.get("textarea").setValue(reason);
  request.mockResolvedValueOnce({});
  await click("Save period");
  await flushPromises();
  expect(request.mock.calls.at(-1)![1].body).toEqual({
    opensAt: null,
    closesAt: null,
    expectedVersion: 1,
    reason,
  });
});
