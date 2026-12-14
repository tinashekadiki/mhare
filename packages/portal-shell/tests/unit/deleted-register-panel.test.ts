// Author: Tinashe K
import { mount } from "@vue/test-utils";
import { ref } from "vue";
import { expect, it } from "vitest";
import DeletedRegisterPanel from "../../components/tables/EmhareDeletedRegisterPanel.vue";
import RecordStatusSelect from "../../components/tables/EmhareRecordStatusSelect.vue";
import RecordLink from "../../components/domain/EmhareCompactRecordLink.vue";

const stubs = {
  EmhareRegisterPanel: {
    props: ["title"],
    template: "<section><h2>{{ title }}</h2><slot /></section>",
  },
  EmharePaginatedTable: {
    props: ["data", "recordColumn"],
    template:
      '<div><span>{{ recordColumn }}</span><slot v-if="data.length" name="status-cell" /><slot v-else name="empty" /></div>',
  },
  EmhareStatusPill: { props: ["label"], template: "<span>{{ label }}</span>" },
  UAlert: { props: ["title"], template: '<p role="alert">{{ title }}</p>' },
  USelect: {
    props: ["items", "modelValue"],
    emits: ["update:modelValue"],
    template:
      '<select :value="modelValue" @change="$emit(\'update:modelValue\', $event.target.value)"><option v-for="item in items" :value="item.value">{{ item.label }}</option></select>',
  },
  NuxtLink: { props: ["to"], template: '<a :href="to"><slot /></a>' },
};

it("renders a deleted register with its status, link column, empty state and errors", async () => {
  const wrapper = mount(DeletedRegisterPanel, {
    props: {
      title: "Deleted Modules",
      kind: "modules",
      columns: [],
      rows: [{ id: "module" }],
      loading: false,
      error: "",
    },
    global: { stubs },
  });
  expect(wrapper.text()).toContain("Deleted Modules");
  expect(wrapper.text()).toContain("name");
  expect(wrapper.text()).toContain("Deleted");
  await wrapper.setProps({ rows: [], recordColumn: "moduleName" });
  expect(wrapper.text()).toContain("moduleName");
  expect(wrapper.text()).toContain("No deleted records.");
  await wrapper.setProps({ error: "Deleted Modules could not be loaded." });
  expect(wrapper.get('[role="alert"]').text()).toBe("Deleted Modules could not be loaded.");
});

it("offers current, deleted and combined status choices", async () => {
  const status = ref<"current" | "deleted" | "all">("current");
  const wrapper = mount(RecordStatusSelect, {
    props: {
      modelValue: status.value,
      "onUpdate:modelValue": (value) => (status.value = value),
    },
    global: { stubs },
  });
  expect(wrapper.findAll("option").map((option) => option.text())).toEqual([
    "Current records",
    "Deleted",
    "All including deleted",
  ]);
  await wrapper.get("select").setValue("deleted");
  expect(status.value).toBe("deleted");
});

it("keeps explicit archive visibility on the deleted record link", () => {
  const wrapper = mount(RecordLink, {
    props: { kind: "modules", recordId: "example", deleted: true },
    global: { stubs },
  });
  expect(wrapper.get("a").attributes("href")).toBe(
    "/operations/register-records/modules/example?includeDeleted=true",
  );
});
