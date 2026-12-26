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
function render(
  readOnly = false,
  countries = [
    { name: "Zimbabwe", iso2Code: "ZW" },
    { name: "South Africa", iso2Code: "ZA" },
  ],
) {
  return mount(EmhareSchoolAttendance, {
    props: {
      applicationId: "a1",
      schools: [school],
      countries,
      readOnly,
    },
    global: {
      stubs: {
        UModal: defineComponent({
          name: "UModal",
          props: ["title", "open"],
          template:
            '<section role="dialog"><h2>{{title}}</h2><slot name="body"/><slot name="footer"/></section>',
        }),
        UButton: defineComponent({
          props: ["label", "disabled"],
          template: '<button :disabled="disabled">{{label}}</button>',
        }),
        EmhareFormField: defineComponent({
          name: "EmhareFormField",
          props: ["modelValue", "label", "resource", "params", "type", "formatLabel"],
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
    expect(wrapper.get("li").text()).toContain("Zimbabwe");
    expect(wrapper.text()).toContain("1 Jan 2020 – Present");
    expect(wrapper.findAll("button")).toHaveLength(0);
  });
  it("displays country names for staff without the applicant country catalogue", async () => {
    const wrapper = render(true, []);
    expect(wrapper.get("li").text()).toContain("Zimbabwe");
    await wrapper.setProps({ schools: [{ ...school, countryCode: "XX" }] });
    expect(wrapper.text()).toContain("XX");
    await wrapper.setProps({ schools: [{ ...school, countryCode: "ZWE" }] });
    expect(wrapper.text()).toContain("ZWE");
  });
  it("closes the new school dialog without saving", async () => {
    const wrapper = render();
    await wrapper.setProps({ schools: [] });
    expect(wrapper.text()).toContain("No schools recorded");
    await button(wrapper, "Add school").trigger("click");
    wrapper.getComponent({ name: "UModal" }).vm.$emit("update:open", false);
    await flushPromises();
    expect(wrapper.find('[role="dialog"]').exists()).toBe(false);
    expect(request).not.toHaveBeenCalled();
  });
  it("uses configured country names and offers searchable two-letter country values", async () => {
    const wrapper = render(false, [{ name: "Republic of Zimbabwe", iso2Code: "ZW" }]);
    expect(wrapper.get("li").text()).toContain("Republic of Zimbabwe");
    await button(wrapper, "Edit").trigger("click");
    const country = wrapper
      .findAllComponents({ name: "EmhareFormField" })
      .find((field) => field.props("label") === "Country")!;
    expect(country.props("type")).toBe("searchable-select");
    expect(country.props("resource")).toBe("countries");
    expect(country.props("formatLabel")({ name: "Zimbabwe" })).toBe("Zimbabwe");
    expect(country.props("params")).toEqual({ byCode: true });
    expect(country.props("modelValue")).toBe("ZW");
  });
  it("adds a school without an examination, then edits using the saved version", async () => {
    const wrapper = render();
    await button(wrapper, "Add school").trigger("click");
    expect(wrapper.get('[role="dialog"]').text()).toContain("Add school");
    await wrapper.get('[aria-label="School name"]').setValue("West");
    await wrapper.get('[aria-label="Country"]').setValue("ZW");
    await wrapper.get('[aria-label="From"]').setValue("2014-01-01");
    expect(button(wrapper, "Save school").attributes("disabled")).toBeDefined();
    await wrapper.get('[aria-label="To"]').setValue("2013-05-01");
    expect(wrapper.text()).toContain("End date cannot be earlier");
    await wrapper.get('input[type="checkbox"]').setValue(true);
    request.mockResolvedValueOnce({ ...school, id: "s2", schoolName: "West" });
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
    expect(wrapper.get('input[type="checkbox"]').element).toHaveProperty("checked", true);
    await wrapper.get('input[type="checkbox"]').setValue(false);
    request.mockResolvedValueOnce({ ...school, countryCode: "ZA", version: 4 });
    await wrapper.get('[aria-label="Country"]').setValue("ZA");
    await wrapper.get('[aria-label="To"]').setValue("2021-12-01");
    await button(wrapper, "Save school").trigger("click");
    await flushPromises();
    expect(request).toHaveBeenLastCalledWith("/api/admissions/applications/a1/schools/s1", {
      method: "PUT",
      body: {
        schoolName: "East",
        countryCode: "ZA",
        startedOn: "2020-01-01",
        endedOn: "2021-12-01",
        expectedVersion: 3,
      },
    });
    expect(wrapper.emitted("saved")).toEqual([
      [[school, expect.objectContaining({ id: "s2", schoolName: "West" })]],
      [[expect.objectContaining({ id: "s1", version: 4, countryCode: "ZA" })]],
    ]);
    await wrapper.setProps({ schools: [{ ...school, countryCode: "ZA", endedOn: "2021-12-01" }] });
    expect(wrapper.get("li").text()).toContain("South Africa");
    expect(wrapper.get("li").text()).toContain("1 Jan 2020 – 1 Dec 2021");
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
    expect(wrapper.emitted("saved")).toEqual([[[]]]);
    request.mockRejectedValueOnce(new Error("refresh"));
    await button(wrapper, "Save school").trigger("click");
    await flushPromises();
    expect(showError).toHaveBeenCalled();
    await button(wrapper, "Cancel").trigger("click");
    expect(wrapper.find("input").exists()).toBe(false);
  });
});
