// Author: Tinashe K
import { mount, flushPromises } from "@vue/test-utils";
import { ref, computed, reactive } from "vue";
import { vi, it, expect, beforeEach } from "vitest";
import EmhareProgrammeOfferDates from "../../components/domain/academic/EmhareProgrammeOfferDates.vue";
const request = vi.fn(),
  showError = vi.fn();
Object.assign(globalThis, { ref, computed, reactive });
vi.stubGlobal("useEmhareApi", () => ({ request, errorMessage: String }));
vi.stubGlobal("useEmhareConfirm", () => ({ showError }));
const catalogue = {
  registrationDate: "2027-02-01",
  orientationDate: null,
  commencementDate: null,
  programmes: [{ programmeId: "p", programmeCode: "A", programmeName: "Arts" }],
  programmeOfferDates: [
    {
      programmeId: "p",
      registrationDate: "2027-02-03",
      orientationDate: null,
      commencementDate: null,
      version: 3,
    },
  ],
};
function mountEditor() {
  return mount(EmhareProgrammeOfferDates, {
    props: { intakeId: "intake" },
    global: {
      stubs: {
        UButton: {
          props: ["label", "disabled"],
          template: '<button :disabled="disabled">{{label}}</button>',
        },
        EmhareFormField: {
          props: ["label", "modelValue"],
          emits: ["update:modelValue"],
          template:
            '<input :aria-label="label" :value="modelValue" @input="$emit(\'update:modelValue\',$event.target.value)">',
        },
      },
    },
  });
}
beforeEach(() => {
  request.mockReset();
  showError.mockClear();
});
it("shows the inherited and current dates and restores inheritance with an audited reason", async () => {
  const view = mountEditor();
  request.mockResolvedValue({ ...catalogue, exception: catalogue.programmeOfferDates[0] });
  await view.get("button").trigger("click");
  await flushPromises();
  await view.get('[aria-label="Offered programme"]').setValue("p");
  await flushPromises();
  expect(request).toHaveBeenCalledWith("/api/academic/intakes/intake/offer-dates?programmeId=p");
  expect(view.text()).toContain("2027-02-01");
  const date = view.get<HTMLInputElement>('[aria-label="Registration exception"]');
  expect(date.element.value).toBe("2027-02-03");
  await date.setValue("");
  await view
    .get('[aria-label="Reason for changing programme dates"]')
    .setValue("Use the agreed intake calendar");
  await view.findAll("button")[1]!.trigger("click");
  await flushPromises();
  expect(request).toHaveBeenCalledWith("/api/academic/intakes/intake/programmes/p/offer-dates", {
    method: "PUT",
    body: {
      expectedVersion: 3,
      reason: "Use the agreed intake calendar",
      registrationDate: null,
      orientationDate: null,
      commencementDate: null,
    },
  });
  await view.get("button").trigger("click");
  expect(view.find("input").exists()).toBe(false);
});
it("leaves the editor closed when the catalogue is unavailable", async () => {
  request.mockRejectedValue(Error("Unavailable"));
  const view = mountEditor();
  await view.get("button").trigger("click");
  await flushPromises();
  expect(showError).toHaveBeenCalled();
  expect(view.find("input").exists()).toBe(false);
});
