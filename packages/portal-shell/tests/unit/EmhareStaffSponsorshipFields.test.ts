// Author: Tinashe K
import { mount } from "@vue/test-utils";
import { defineComponent } from "vue";
import { expect, it } from "vitest";
import EmhareStaffSponsorshipFields from "../../components/domain/admissions/EmhareStaffSponsorshipFields.vue";
import type { StaffSponsorship } from "../../types/admissions";
it("keeps employment and dependency independent and clears only inapplicable details", async () => {
  const Field = defineComponent({
    props: ["label", "modelValue", "disabled"],
    emits: ["update:modelValue"],
    template: "<span>{{label}}</span>",
  });
  const wrapper = mount(EmhareStaffSponsorshipFields, {
    props: { modelValue: null },
    global: { stubs: { EmhareFormField: Field } },
  });
  async function set(label: string, value: unknown) {
    wrapper
      .findAllComponents(Field)
      .find((field) => field.props("label") === label)!
      .vm.$emit("update:modelValue", value);
    const model = wrapper.emitted("update:modelValue")!.at(-1)![0] as StaffSponsorship;
    await wrapper.setProps({ modelValue: model });
    return model;
  }
  const staff = "University staff member",
    dependant = "Dependant of a University staff member",
    employee = "Staff employment code number",
    relation = "Relationship to the staff member";
  expect(wrapper.findAllComponents(Field)).toHaveLength(2);
  expect((await set(staff, true)).staffDependant).toBeNull();
  await set(employee, "EC2777");
  await set(dependant, true);
  expect((await set(relation, "Child")).relationship).toBe("Child");
  expect((await set(staff, false)).employeeNumber).toBe("EC2777");
  expect((await set(relation, null)).relationship).toBeNull();
  await set(dependant, false);
  expect(wrapper.props("modelValue")!.employeeNumber).toBeNull();
  expect(wrapper.findAllComponents(Field)).toHaveLength(2);
  await wrapper.setProps({ disabled: true });
  expect(wrapper.findAllComponents(Field).every((field) => field.props("disabled") === true)).toBe(
    true,
  );
});
