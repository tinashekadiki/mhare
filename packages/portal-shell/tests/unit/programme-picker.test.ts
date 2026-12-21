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
    expect(wrapper.findAll("[data-programme-option]")).toHaveLength(25);
    await wrapper.get('button[aria-label="Next programme page"]').trigger("click");
    await wrapper.get('input[value="26"]').setValue(true);
    await search.setValue("  aPPlied   stat  ");
    await wrapper.get('input[value="613"]').setValue(true);
    await search.setValue("pg026");
    expect((wrapper.get('input[value="26"]').element as HTMLInputElement).checked).toBe(true);
    await wrapper.get('input[value="26"]').setValue(false);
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
    const wrapper = render(["34"], programmes.slice(0, 34));
    await wrapper.get('button[aria-label="Select programmes on this page"]').trigger("click");
    expect(wrapper.props("modelValue")).toHaveLength(26);
    await wrapper.get('button[aria-label="Next programme page"]').trigger("click");
    expect(wrapper.findAll("[data-programme-option]")).toHaveLength(9);
    await wrapper.get('button[aria-label="Select programmes on this page"]').trigger("click");
    expect(wrapper.props("modelValue")).toHaveLength(34);
    await wrapper.get('button[aria-label="Remove programmes on this page"]').trigger("click");
    expect(wrapper.props("modelValue")).toHaveLength(25);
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

it("loads a single eligible page, finds remote programmes and bulk selects up to 100 matching records", async () => {
  const { vi } = await import("vitest");
  const { flushPromises } = await import("@vue/test-utils");
  vi.useFakeTimers();
  const rows = programmes
    .slice(0, 40)
    .map((item) => ({ id: item.value, name: item.label, programmeLevelId: "level" }));
  const request = vi.fn(async (path: string) => ({
    items: rows.slice(0, Number(new URL(path, "https://example.test").searchParams.get("size"))),
    totalElements: 40,
  }));
  vi.stubGlobal("useEmhareApi", () => ({ request }));
  const wrapper = mount(ProgrammePicker, {
    props: {
      params: { status: "ACTIVE" },
      label: "Specific Programmes",
      modelValue: [],
      "onUpdate:modelValue": (ids: string[]) => {
        void wrapper.setProps({ modelValue: ids });
      },
    },
  });
  await flushPromises();
  expect(wrapper.findAll("[data-programme-option]")).toHaveLength(25);
  await wrapper.get('input[type="search"]').setValue("pg");
  await vi.advanceTimersByTimeAsync(300);
  expect(request).toHaveBeenLastCalledWith(expect.stringContaining("status=ACTIVE&search=pg"));
  await wrapper.get('[aria-label="Select all matching programmes"]').trigger("click");
  await flushPromises();
  expect(wrapper.text()).toContain("40 selected");
  expect(wrapper.emitted("selected")?.at(-1)?.[0]).toHaveLength(40);
  await wrapper.get('input[type="search"]').setValue("different");
  await vi.advanceTimersByTimeAsync(300);
  await wrapper.get('input[type="search"]').setValue("pg");
  await vi.advanceTimersByTimeAsync(300);
  expect(wrapper.findAll("[data-programme-option]")).toHaveLength(25);
  await wrapper.get('[aria-label="Remove all matching programmes"]').trigger("click");
  await flushPromises();
  expect(wrapper.text()).toContain("0 selected");
  wrapper.unmount();
  vi.useRealTimers();
  vi.unstubAllGlobals();
});
it("discards old programme pages and selected IDs after a scope change, and retries failures", async () => {
  const { vi } = await import("vitest");
  const { flushPromises } = await import("@vue/test-utils");
  const oldPage = Promise.withResolvers<any>();
  const oldIds = Promise.withResolvers<any>();
  const active = { id: "2", code: "ACT", name: "Current" };
  const request = vi
    .fn()
    .mockReturnValueOnce(oldPage.promise)
    .mockReturnValueOnce(oldIds.promise)
    .mockRejectedValueOnce(Error("unavailable"))
    .mockResolvedValueOnce({ items: [active] })
    .mockResolvedValueOnce({ items: [active], totalElements: 30 })
    .mockRejectedValueOnce(Error("bulk unavailable"));
  vi.stubGlobal("useEmhareApi", () => ({ request }));
  const wrapper = mount(ProgrammePicker, {
    props: { params: { status: "DRAFT" }, label: "Programmes", modelValue: ["old"] },
  });
  await wrapper.setProps({ params: { status: "ACTIVE" }, modelValue: ["2", "missing"] });
  oldPage.resolve({ items: [], totalElements: 0 });
  oldIds.resolve({ items: [{ id: "old" }] });
  await flushPromises();
  expect(wrapper.emitted("selected")).toEqual([[[active]]]);
  await wrapper.get('[role="alert"] button').trigger("click");
  await flushPromises();
  expect(wrapper.text()).toContain("ACT · Current");
  await wrapper.get('[aria-label="Select all matching programmes"]').trigger("click");
  await flushPromises();
  expect(wrapper.find('[role="alert"]').exists()).toBe(true);
  expect(wrapper.emitted("update:modelValue")).toBeUndefined();
  await wrapper.setProps({ disabled: true });
  expect(request).toHaveBeenCalledTimes(6);
  wrapper.unmount();
  vi.unstubAllGlobals();
});
