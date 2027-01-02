// Author: Tinashe K
import { mount } from "@vue/test-utils";
import { expect, it } from "vitest";
import EmharePhoneInput from "../../components/forms/EmharePhoneInput.vue";

function render(modelValue = "", zimbabweMobileOnly = false) {
  const wrapper = mount(EmharePhoneInput, {
    props: {
      modelValue,
      label: "Contact",
      zimbabweMobileOnly,
      "onUpdate:modelValue": (value: string) => {
        void wrapper.setProps({ modelValue: value });
      },
    },
    global: {
      stubs: {
        UFormField: {
          props: ["error"],
          template: '<div><slot/><span v-if="error" role="alert">{{error}}</span></div>',
        },
        UInput: {
          props: ["modelValue"],
          emits: ["update:modelValue"],
          template:
            '<input :value="modelValue" @input="$emit(\'update:modelValue\', $event.target.value)">',
        },
      },
    },
  });
  return wrapper;
}

it("defaults to Zimbabwe, preserves typing, groups on blur and clears optional numbers", async () => {
  const field = render();
  expect(field.get("select").element.value).toBe("ZW");
  expect(field.text()).toContain("+263");
  const input = field.get("input");
  await input.setValue("0771234567");
  expect(input.element.value).toBe("0771234567");
  expect(field.props("modelValue")).toBe("+263771234567");
  await input.trigger("blur");
  expect(input.element.value).toBe("77 123 4567");
  await input.setValue("");
  await input.trigger("blur");
  expect(field.props("modelValue")).toBe("");
  expect(field.find('[role="alert"]').exists()).toBe(false);
});

it("handles pasted international numbers, a new country and external changes", async () => {
  const field = render("+263771234567");
  const input = field.get("input");
  await input.setValue("0044 20 7946 0958");
  await input.trigger("blur");
  expect(field.props("modelValue")).toBe("+442079460958");
  expect(field.get("select").element.value).toBe("GB");
  expect(input.element.value).toBe("20 7946 0958");
  await input.setValue("");
  await field.get("select").setValue("ZA");
  await input.setValue("0821234567");
  expect(field.props("modelValue")).toBe("+27821234567");
  await input.trigger("blur");
  await field.setProps({ modelValue: "0771234567" });
  expect(field.get("select").element.value).toBe("ZW");
  await field.setProps({ modelValue: undefined });
  expect(input.element.value).toBe("");
});

it("never reuses a valid number after an invalid edit", async () => {
  const field = render("+263771234567");
  const input = field.get("input");
  await input.setValue("123");
  await input.trigger("blur");
  expect(field.props("modelValue")).toBe("123");
  expect(field.get('[role="alert"]').text()).toMatch(/valid phone number/);
  await field.get("select").setValue("GB");
  expect(field.props("modelValue")).toContain("+44");
  await input.setValue("+263771234567");
  await input.trigger("blur");
  expect(field.find('[role="alert"]').exists()).toBe(false);
});

it("displays a global service number without a second country code", async () => {
  const field = render();
  const input = field.get("input");
  await input.setValue("+80012345678");
  await input.trigger("blur");
  expect(field.props("modelValue")).toBe("+80012345678");
  expect(input.element.value).toBe("+800 1234 5678");
  expect(field.find("select").exists()).toBe(false);
  await input.setValue("");
  expect(field.find("select").exists()).toBe(true);
});

it("locks EcoCash to Zimbabwe mobiles", async () => {
  const field = render("", true);
  expect(field.get("select").attributes("disabled")).toBeDefined();
  const input = field.get("input");
  for (const value of ["0242303211", "+27821234567"]) {
    await input.setValue(value);
    await input.trigger("blur");
    expect(field.get('[role="alert"]').text()).toContain("Zimbabwean mobile");
  }
  await input.setValue("0771234567");
  await input.trigger("blur");
  expect(field.find('[role="alert"]').exists()).toBe(false);
});
