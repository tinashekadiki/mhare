// Author: Tinashe K
import { mount } from "@vue/test-utils";
import { describe, expect, it } from "vitest";
import ProgrammePicker from "../../components/forms/EmhareProgrammePicker.vue";

const programmes = Array.from({ length: 620 }, (_, index) => ({
  value: String(index + 1),
  label:
    "PG" +
    String(index + 1).padStart(3, "0") +
    " · " +
    (index === 612 ? "Applied Statistics" : "Environmental Studies"),
}));
function render(selected: string[] = [], items = programmes, disabled = false) {
  const wrapper = mount(ProgrammePicker, {
    props: {
      items,
      modelValue: selected,
      label: "Specific Programmes",
      disabled,
      "onUpdate:modelValue": (value: string[]) => {
        void wrapper.setProps({ modelValue: value });
      },
    },
  });
  return wrapper;
}
describe("Programme selection", () => {
  it("searches the whole eligible catalogue by name or code and retains choices across searches", async () => {
    const wrapper = render();
    const search = wrapper.get('input[type="search"]');
    expect(wrapper.findAll("[data-programme-option]")).toHaveLength(10);
    await wrapper.get('button[aria-label="Next programme page"]').trigger("click");
    await wrapper.get('input[value="11"]').setValue(true);
    await search.setValue("  aPPlied   stat  ");
    await wrapper.get('input[value="613"]').setValue(true);
    await search.setValue("pg011");
    expect((wrapper.get('input[value="11"]').element as HTMLInputElement).checked).toBe(true);
    await wrapper.get('input[value="11"]').setValue(false);
    await search.setValue("");
    await wrapper.get('[aria-label="Show selected programmes only"]').setValue(true);
    expect(wrapper.findAll("[data-programme-option]")).toHaveLength(1);
    expect(wrapper.find('input[value="613"]').exists()).toBe(true);
    await wrapper.get('input[value="613"]').setValue(false);
    expect(wrapper.text()).toContain("No selected programmes");
    await wrapper.get('[aria-label="Show selected programmes only"]').setValue(false);
    await search.setValue("unavailable");
    expect(wrapper.text()).toContain("No matching programmes");
  });
  it("adds or removes the visible page without losing choices on other pages and clamps the last page", async () => {
    const wrapper = render(["19"], programmes.slice(0, 19));
    await wrapper.get('button[aria-label="Select programmes on this page"]').trigger("click");
    expect(wrapper.props("modelValue")).toHaveLength(11);
    await wrapper.get('button[aria-label="Next programme page"]').trigger("click");
    expect(wrapper.findAll("[data-programme-option]")).toHaveLength(9);
    await wrapper.get('button[aria-label="Select programmes on this page"]').trigger("click");
    expect(wrapper.props("modelValue")).toHaveLength(19);
    await wrapper.get('button[aria-label="Remove programmes on this page"]').trigger("click");
    expect(wrapper.props("modelValue")).toHaveLength(10);
    await wrapper.get('button[aria-label="Previous programme page"]').trigger("click");
    await wrapper.get('button[aria-label="Next programme page"]').trigger("click");
    await wrapper.setProps({ items: programmes.slice(0, 5) });
    expect(wrapper.text()).toContain("1–5 of 5");
  });
  it("selects all matches across pages without clearing selections outside the search", async () => {
    const wrapper = render(["613"]);
    await wrapper.get('input[type="search"]').setValue("pg1");
    await wrapper.get('button[aria-label="Select all matching programmes"]').trigger("click");
    expect(wrapper.props("modelValue")).toHaveLength(101);
    expect(wrapper.props("modelValue")).toContain("199");
    await wrapper.get('input[type="search"]').setValue("Environmental");
    expect(
      wrapper.get('button[aria-label="Select all matching programmes"]').attributes("disabled"),
    ).toBeDefined();
    await wrapper.get('input[type="search"]').setValue("pg1");
    await wrapper.get('button[aria-label="Remove all matching programmes"]').trigger("click");
    expect(wrapper.props("modelValue")).toEqual(["613"]);
  });
  it("keeps the existing 500-mapping limit while allowing search and removal", async () => {
    const wrapper = render(programmes.slice(0, 499).map((p) => p.value));
    const search = wrapper.get('input[type="search"]');
    await search.setValue("PG5");
    expect(
      wrapper.get('button[aria-label="Select programmes on this page"]').attributes("disabled"),
    ).toBeDefined();
    await wrapper.get('input[value="500"]').setValue(true);
    expect(wrapper.props("modelValue")).toHaveLength(500);
    expect(wrapper.get('input[value="501"]').attributes("disabled")).toBeDefined();
    await wrapper.get('input[value="500"]').setValue(false);
    expect(wrapper.props("modelValue")).toHaveLength(499);
    await wrapper.setProps({ disabled: true });
    expect(wrapper.get("fieldset").attributes("disabled")).toBeDefined();
    await wrapper.setProps({ disabled: false, items: [] });
    await search.setValue("");
    expect(wrapper.text()).toContain("No eligible programmes");
  });
});
