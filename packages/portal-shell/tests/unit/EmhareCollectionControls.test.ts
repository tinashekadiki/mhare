// Author: Tinashe K
import { nextTick } from "vue";
import { mount } from "@vue/test-utils";
import { it, vi, expect } from "vitest";
import { collectionQuery, collectionParams } from "../../utils/register-page";
import EmhareCollectionControls from "../../components/tables/EmhareCollectionControls.vue";
it("resets filters and sends the requested page and sort to the server", async () => {
  vi.useFakeTimers();
  try {
    const query = { ...collectionQuery(), page: 2 };
    const field = {
      props: ["modelValue", "items"],
      emits: ["update:modelValue"],
      template: "<input/>",
    };
    const view = mount(EmhareCollectionControls, {
      props: {
        label: "applications",
        total: 65,
        query,
        fields: { status: "Status" },
        statuses: ["IN_REVIEW"],
      },
      global: {
        stubs: {
          UInput: field,
          USelect: field,
          UButton: { template: "<button/>" },
          UPagination: {
            name: "UPagination",
            props: ["page"],
            emits: ["update:page"],
            template: "<nav/>",
          },
        },
      },
    });
    const last = () => view.emitted("change")?.at(-1)?.[0] as typeof query;
    const inputs = [
      "Search applications",
      "Filter applications by status",
      "Sort applications",
      "applications per page",
    ].map(
      (label) =>
        view.getComponent(`[aria-label="${label}"]`) as import("@vue/test-utils").VueWrapper,
    );
    inputs[0]!.vm.$emit("update:modelValue", " e ");
    await nextTick();
    await vi.advanceTimersByTimeAsync(100);
    inputs[0]!.vm.$emit("update:modelValue", " emh ");
    await nextTick();
    await vi.advanceTimersByTimeAsync(260);
    expect(view.emitted("change")).toHaveLength(1);
    expect(collectionParams(last())).toMatchObject({
      page: 0,
      search: "emh",
      "filter.status": undefined,
    });
    inputs[1]!.vm.$emit("update:modelValue", "IN_REVIEW");
    expect(collectionParams(last())).toMatchObject({ page: 0, "filter.status": "IN_REVIEW" });
    inputs[2]!.vm.$emit("update:modelValue", "status");
    expect(last()).toMatchObject({ page: 0, sort: "status" });
    await view.get("button").trigger("click");
    expect(last().direction).toBe("asc");
    await view.setProps({ query: last() });
    await view.get("button").trigger("click");
    expect(last().direction).toBe("desc");
    view.getComponent({ name: "UPagination" }).vm.$emit("update:page", 2);
    expect(last().page).toBe(1);
    inputs[3]!.vm.$emit("update:modelValue", 100);
    expect(last()).toMatchObject({ size: 100, page: 0 });
    await view.setProps({ query: last() });
    expect(view.find("nav").exists()).toBe(false);
    await view.setProps({ total: 1 });
    expect(view.find('[aria-label="applications per page"]').exists()).toBe(false);
    expect(view.text()).toContain("1 record");
    view.unmount();
  } finally {
    vi.useRealTimers();
  }
});
