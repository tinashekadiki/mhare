// Author: Tinashe K
import { flushPromises, mount } from "@vue/test-utils";
import { computed, defineComponent, ref } from "vue";
import { beforeEach, describe, expect, it, vi } from "vitest";
import EmhareProgrammeAssignment from "../../components/domain/admissions/EmhareProgrammeAssignment.vue";

Object.assign(globalThis, { ref, computed });
const request = vi.fn(),
  confirmAction = vi.fn(),
  showError = vi.fn();
vi.stubGlobal("useEmhareApi", () => ({ request, errorMessage: String }));
vi.stubGlobal("useEmhareConfirm", () => ({ confirmAction, showError }));

const programme = {
  id: "programme",
  code: "CS",
  name: "Computer Science",
  minimumEntryOptionSelections: 1,
  maximumEntryOptionSelections: 2,
  entryOptions: [
    { id: "day", code: "DAY", name: "Day study" },
    { id: "evening", code: "EVE", name: "Evening study" },
  ],
};
const stubs = {
  UButton: defineComponent({
    props: ["label", "disabled", "type"],
    template: `<button :type="type || 'button'" :disabled="disabled">{{ label }}</button>`,
  }),
  UFormField: { template: "<label><slot /></label>" },
  EmhareRemoteSelect: defineComponent({
    name: "EmhareRemoteSelect",
    props: ["modelValue", "resource", "params"],
    emits: ["update:modelValue", "selected"],
    template: `<div data-testid="programme-select" />`,
  }),
  UCheckbox: defineComponent({
    props: ["label", "modelValue"],
    emits: ["update:modelValue"],
    template: `<input type="checkbox" :aria-label="label" :checked="modelValue" @change="$emit('update:modelValue', $event.target.checked)" />`,
  }),
  EmhareFormField: defineComponent({
    props: ["modelValue"],
    emits: ["update:modelValue"],
    template: `<textarea :value="modelValue" @input="$emit('update:modelValue', $event.target.value)" />`,
  }),
};

function render() {
  return mount(EmhareProgrammeAssignment, {
    props: { applicationId: "case" },
    global: { stubs },
  });
}
async function fill(view: ReturnType<typeof render>, record: unknown = programme) {
  await view.get("button").trigger("click");
  const select = view.getComponent(stubs.EmhareRemoteSelect);
  expect(select.props("resource")).toBe("/api/admissions/lookups/assignableProgrammes");
  expect(select.props("params")).toEqual({ applicationId: "case" });
  select.vm.$emit("update:modelValue", "programme");
  select.vm.$emit("selected", record);
  await flushPromises();
  await view.get("textarea").setValue("Applicant counselled to change programme.");
}
const submit = (view: ReturnType<typeof render>) =>
  view.findAll("button").find((button) => button.text() === "Review assignment")!;

describe("programme assignment", () => {
  beforeEach(() => vi.clearAllMocks());

  it("requires the entry-option rules and a reason before assigning after confirmation", async () => {
    const view = render();
    await fill(view);
    expect(submit(view).attributes("disabled")).toBeDefined();
    const [day, evening] = view.findAll('input[type="checkbox"]');
    await day!.setValue(true);
    await evening!.setValue(true);
    await evening!.setValue(false);
    expect(submit(view).attributes("disabled")).toBeUndefined();
    confirmAction.mockResolvedValue(true);
    request.mockResolvedValue({});

    await view.get("form").trigger("submit");
    await flushPromises();

    expect(confirmAction).toHaveBeenCalledWith(
      expect.objectContaining({ confirmButtonText: "Assign programme" }),
    );
    expect(request).toHaveBeenCalledWith("/api/admissions/applications/case/programme-assignment", {
      method: "POST",
      body: {
        programmeId: "programme",
        entryOptionIds: ["day"],
        reason: "Applicant counselled to change programme.",
      },
    });
    expect(view.emitted("assigned")).toHaveLength(1);
    expect(view.find("form").exists()).toBe(false);
  });

  it("stays open when the officer cancels or the server refuses", async () => {
    const view = render();
    await fill(view, {
      ...programme,
      minimumEntryOptionSelections: 0,
      maximumEntryOptionSelections: 0,
    });
    expect(view.find('input[type="checkbox"]').exists()).toBe(false);
    confirmAction.mockResolvedValueOnce(false);
    await view.get("form").trigger("submit");
    await flushPromises();
    expect(request).not.toHaveBeenCalled();

    confirmAction.mockResolvedValueOnce(true);
    request.mockRejectedValueOnce(
      new Error("A programme cannot be assigned after an offer exists."),
    );
    await view.get("form").trigger("submit");
    await flushPromises();
    expect(showError).toHaveBeenCalledWith(
      "Programme not assigned",
      "Error: A programme cannot be assigned after an offer exists.",
    );
    expect(view.emitted("assigned")).toBeUndefined();
    expect(view.find("form").exists()).toBe(true);
  });

  it("does nothing without a programme and can be cancelled", async () => {
    const view = render();
    await view.get("button").trigger("click");
    await view.get("form").trigger("submit");
    expect(confirmAction).not.toHaveBeenCalled();
    view.getComponent(stubs.EmhareRemoteSelect).vm.$emit("selected", undefined);
    await view
      .findAll("button")
      .find((button) => button.text() === "Cancel")!
      .trigger("click");
    expect(view.find("form").exists()).toBe(false);
  });
});
