// Author: Tinashe K
import { mount, flushPromises } from "@vue/test-utils";
import { defineComponent, ref, computed } from "vue";
import { describe, it, expect, vi, beforeEach } from "vitest";
import EmhareSchoolAttendance from "../../components/domain/admissions/EmhareSchoolAttendance.vue";

const request = vi.fn();
const confirmAction = vi.fn();
const showError = vi.fn();
Object.assign(globalThis, { ref, computed });
vi.stubGlobal("useEmhareApi", () => ({ request, errorMessage: String }));
vi.stubGlobal("useEmhareConfirm", () => ({ confirmAction, showError }));
const school = {
  id: "s1",
  schoolName: "East",
  countryCode: "ZW",
  startedOn: "2020-01-01",
  endedOn: null,
  version: 3,
};
function render(readOnly = false) {
  return mount(EmhareSchoolAttendance, {
    props: {
      applicationId: "a1",
      schools: [school],
      countries: [{ name: "Zimbabwe", iso2Code: "ZW" }],
      readOnly,
    },
    global: {
      stubs: {
        UButton: defineComponent({
          props: ["label", "disabled"],
          template: '<button :disabled="disabled">{{label}}</button>',
        }),
        EmhareFormField: defineComponent({
          props: ["modelValue", "label"],
          emits: ["update:modelValue"],
          template:
            '<input :aria-label="label" :value="modelValue" @input="$emit(\'update:modelValue\', $event.target.value)" />',
        }),
      },
    },
  });
}
function button(wrapper: ReturnType<typeof render>, label: string) {
  return wrapper.findAll("button").find((item) => item.text() === label)!;
}
describe("school attendance", () => {
  beforeEach(() => {
    vi.resetAllMocks();
  });
  it("shows dated history and offers no edit actions during review", () => {
    const wrapper = render(true);
    expect(wrapper.text()).toContain("East");
    expect(wrapper.text()).toContain("Present");
    expect(wrapper.findAll("button")).toHaveLength(0);
  });
  it("adds a school without an examination, then edits using the saved version", async () => {
    const wrapper = render();
    await button(wrapper, "Add school").trigger("click");
    await wrapper.get('[aria-label="School name"]').setValue("West");
    await wrapper.get('[aria-label="Country"]').setValue("ZW");
    await wrapper.get('[aria-label="From"]').setValue("2014-01-01");
    await button(wrapper, "Save school").trigger("click");
    await flushPromises();
    expect(request).toHaveBeenCalledWith("/api/admissions/applications/a1/schools", {
      method: "POST",
      body: {
        schoolName: "West",
        countryCode: "ZW",
        startedOn: "2014-01-01",
        endedOn: null,
        expectedVersion: 0,
      },
    });
    await button(wrapper, "Edit").trigger("click");
    await wrapper.get('[aria-label="To"]').setValue("2021-12-01");
    await button(wrapper, "Save school").trigger("click");
    await flushPromises();
    expect(request).toHaveBeenLastCalledWith("/api/admissions/applications/a1/schools/s1", {
      method: "PUT",
      body: {
        schoolName: "East",
        countryCode: "ZW",
        startedOn: "2020-01-01",
        endedOn: "2021-12-01",
        expectedVersion: 3,
      },
    });
    expect(wrapper.emitted("saved")).toHaveLength(2);
  });
  it("confirms removal and retains the edit on save failure", async () => {
    const wrapper = render();
    confirmAction.mockResolvedValueOnce(false).mockResolvedValueOnce(true);
    await button(wrapper, "Remove").trigger("click");
    await flushPromises();
    expect(request).not.toHaveBeenCalled();
    await button(wrapper, "Remove").trigger("click");
    await flushPromises();
    expect(request).toHaveBeenCalledWith(
      "/api/admissions/applications/a1/schools/s1?expectedVersion=3",
      { method: "DELETE" },
    );
    await button(wrapper, "Edit").trigger("click");
    request.mockRejectedValueOnce(new Error("refresh"));
    await button(wrapper, "Save school").trigger("click");
    await flushPromises();
    expect(showError).toHaveBeenCalled();
    await button(wrapper, "Cancel").trigger("click");
    expect(wrapper.find("input").exists()).toBe(false);
  });
});
