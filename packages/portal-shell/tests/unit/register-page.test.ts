import { flushPromises, mount } from "@vue/test-utils";
import { defineComponent } from "vue";
import { afterEach, expect, it, vi } from "vitest";
import { requestRegisterPage, registerRecordsById } from "../../utils/register-page";
import EmhareRemoteSelect from "../../components/forms/EmhareRemoteSelect.vue";

afterEach(() => {
  vi.useRealTimers();
  vi.unstubAllGlobals();
});
it("uses bounded server queries and only hydrates supplied unique IDs", async () => {
  const api = { request: vi.fn().mockResolvedValue({ items: [{ id: "a" }], totalElements: 1 }) };
  expect(await registerRecordsById(api, "modules", [])).toEqual([]);
  await requestRegisterPage(api, "modules", {
    search: "F & G",
    deleted: false,
    status: null,
    page: 0,
  });
  expect(api.request).toHaveBeenCalledWith(
    "/api/academic/registers/modules?page=0&size=25&search=F+%26+G&deleted=false",
  );
  expect(await registerRecordsById(api, "modules", ["a", "a", undefined, ""])).toEqual([
    { id: "a" },
  ]);
  expect(api.request).toHaveBeenLastCalledWith("/api/academic/lookups/modules?page=0&size=1&ids=a");
});
const menu = defineComponent({
  props: ["items", "loading"],
  setup: () => ({ ui: { value: () => "value", placeholder: () => "placeholder" } }),
  template: "<div><slot :ui='ui'/><slot name='content-bottom'/></div>",
});
it("waits for open, debounces, ignores stale replies, pages and retains the selection", async () => {
  vi.useFakeTimers();
  let finish!: (result: unknown) => void;
  const row = { id: "a", code: "COMP", name: "Computing" };
  const request = vi
    .fn()
    .mockImplementationOnce(
      () =>
        new Promise((resolve) => {
          finish = resolve;
        }),
    )
    .mockResolvedValueOnce({ items: [row], totalElements: 26 })
    .mockResolvedValueOnce({ items: [{ id: "b", name: "B" }], totalElements: 26 });
  vi.stubGlobal("useEmhareApi", () => ({ request }));
  const wrapper = mount(EmhareRemoteSelect, {
    props: { resource: "modules", modelValue: "" },
    global: { stubs: { USelectMenu: menu } },
  });
  const select = wrapper.getComponent(menu);
  expect(request).not.toHaveBeenCalled();
  select.vm.$emit("update:open", true);
  await flushPromises();
  select.vm.$emit("update:searchTerm", "co");
  select.vm.$emit("update:searchTerm", "comp");
  await vi.advanceTimersByTimeAsync(300);
  expect(request).toHaveBeenCalledTimes(2);
  expect(request).toHaveBeenLastCalledWith(
    "/api/academic/lookups/modules?page=0&size=25&search=comp",
  );
  finish({ items: [], totalElements: 0 });
  await flushPromises();
  expect(select.props("items")).toEqual([{ label: "COMP · Computing", value: "a" }]);
  select.vm.$emit("update:modelValue", "a");
  expect(wrapper.emitted("selected")?.[0]).toEqual([row]);
  await wrapper.setProps({ modelValue: "a" });
  await wrapper.get("button").trigger("click");
  await flushPromises();
  expect(select.props("items")).toEqual([{ label: "B", value: "b" }]);
  expect(wrapper.text()).toContain("COMP · Computing");
  request.mockResolvedValueOnce({ items: [row], totalElements: 26 });
  await wrapper.get("button").trigger("click");
  await flushPromises();
  expect(request).toHaveBeenLastCalledWith(
    "/api/academic/lookups/modules?page=0&size=25&search=comp",
  );
  select.vm.$emit("update:open", false);
  await flushPromises();
  expect(select.props("items")).toHaveLength(1);
  wrapper.unmount();
});
it("hydrates a multi-select, preserves fixed choices, and retries failed lookups", async () => {
  const request = vi
    .fn()
    .mockResolvedValueOnce({ items: [{ id: "v", versionCode: "2027", status: "DRAFT" }] })
    .mockRejectedValueOnce(Error("offline"))
    .mockResolvedValue({
      items: [{ id: "c", moduleCode: "C", moduleName: "Module" }],
      totalElements: 1,
    });
  vi.stubGlobal("useEmhareApi", () => ({ request }));
  const wrapper = mount(EmhareRemoteSelect, {
    props: {
      resource: "programmeVersions",
      multiple: true,
      modelValue: ["v"],
      lookup: false,
      params: { programmeId: "p" },
      items: [{ label: "All", value: "ALL" }],
    },
    global: { stubs: { USelectMenu: menu } },
  });
  await flushPromises();
  const select = wrapper.getComponent(menu);
  expect(select.props("items")).toEqual([
    { label: "All", value: "ALL" },
    { label: "2027 · DRAFT", value: "v" },
  ]);
  select.vm.$emit("update:open", true);
  await flushPromises();
  expect(wrapper.get('[role="alert"]').text()).toContain("Retry");
  await wrapper.get("button").trigger("click");
  await flushPromises();
  expect(select.props("items")).toContainEqual({ label: "C · Module", value: "c" });
  select.vm.$emit("update:modelValue", ["v", "c"]);
  expect(wrapper.emitted("selected")?.[0]?.[0]).toHaveLength(2);
  select.vm.$emit("update:modelValue", undefined);
  expect(wrapper.emitted("update:modelValue")?.at(-1)).toEqual([[]]);
  wrapper.unmount();
});
it("hydrates visible references across the ID limit and uses the selected domain", async () => {
  const request = vi.fn().mockResolvedValue({ items: [], totalElements: 0 });
  await registerRecordsById(
    { request },
    "programmes",
    Array.from({ length: 101 }, (_, index) => String(index)),
  );
  expect(request).toHaveBeenCalledTimes(2);
  expect(request).toHaveBeenLastCalledWith(
    "/api/academic/lookups/programmes?page=0&size=1&ids=100",
  );
  const signal = new AbortController().signal;
  await requestRegisterPage(
    { request },
    "studentEnrolments",
    { activeStudent: true },
    true,
    signal,
  );
  expect(request).toHaveBeenLastCalledWith(
    "/api/student-records/conversions/lookups/studentEnrolments?page=0&size=25&activeStudent=true",
    { signal },
  );
});
it("isolates form selections, updates cached labels and drops superseded scopes", async () => {
  const { useAcademicSetup } = await import("../../composables/useAcademicSetup");
  const first = Promise.withResolvers<any>();
  const request = vi
    .fn()
    .mockReturnValueOnce(first.promise)
    .mockResolvedValue({ items: [{ id: "b" }] });
  vi.stubGlobal("useEmhareApi", () => ({ request }));
  const form = useAcademicSetup();
  const other = useAcademicSetup();
  form.remember("modules", undefined);
  form.remember("modules", { id: "a", name: "old" } as any);
  form.remember("modules", { id: "a", name: "new" } as any);
  expect(form.overview.value.modules).toEqual([{ id: "a", name: "new" }]);
  expect(other.overview.value.modules).toEqual([]);
  const old = form.ensureOverview({ modules: { code: "old" } });
  await form.ensureOverview({ modules: ["b"] });
  first.resolve({ items: [{ id: "old" }] });
  await old;
  expect(form.overview.value.modules).toEqual([{ id: "b" }]);
});
it("keeps selected labels out of unrelated search results and ignores stale failures", async () => {
  const pending = Promise.withResolvers<any>();
  const stale = Promise.withResolvers<any>();
  const request = vi
    .fn()
    .mockReturnValueOnce(pending.promise)
    .mockResolvedValueOnce({ items: [{ id: "b", name: "Biology" }] })
    .mockReturnValueOnce(stale.promise)
    .mockResolvedValue({ items: [{ id: "c", name: "Chemistry" }], totalElements: 1 });
  vi.stubGlobal("useEmhareApi", () => ({ request }));
  const wrapper = mount(EmhareRemoteSelect, {
    props: { resource: "modules", modelValue: "a" },
    global: { stubs: { USelectMenu: menu } },
  });
  const select = wrapper.getComponent(menu);
  await wrapper.setProps({ modelValue: "b" });
  pending.reject(Error("old hydration"));
  await flushPromises();
  expect(select.props("items")).toEqual([{ value: "b", label: "Biology" }]);
  select.vm.$emit("update:open", true);
  await flushPromises();
  select.vm.$emit("update:open", false);
  await flushPromises();
  select.vm.$emit("update:open", true);
  stale.reject(Error("late"));
  await flushPromises();
  expect(wrapper.find('[role="alert"]').exists()).toBe(false);
  expect(select.props("items")).toEqual([{ value: "c", label: "Chemistry" }]);
  select.vm.$emit("update:modelValue", null);
  expect(wrapper.emitted("update:modelValue")?.at(-1)).toEqual([""]);
  wrapper.unmount();
});
it("routes scoped register endpoints and labels domain-specific records", async () => {
  const request = vi
    .fn()
    .mockResolvedValue({ items: [{ id: "a", room: "Block B" }], totalElements: 1 });
  vi.stubGlobal("useEmhareApi", () => ({ request }));
  const wrapper = mount(EmhareRemoteSelect, {
    props: {
      resource: "/api/accommodation/lookups/rooms",
      modelValue: "a",
      formatLabel: (item: { room: string }) => item.room,
    },
    global: { stubs: { USelectMenu: menu } },
  });
  await flushPromises();
  expect(request).toHaveBeenCalledWith("/api/accommodation/lookups/rooms?page=0&size=1&ids=a");
  expect(wrapper.text()).toContain("Block B");
  await requestRegisterPage({ request }, "roles");
  expect(request).toHaveBeenLastCalledWith("/api/core/registers/roles?page=0&size=25");
});
it("keeps the chosen faculty when the menu closes before the selection event", async () => {
  const faculty = { id: "science", name: "Faculty of Science" };
  vi.stubGlobal("useEmhareApi", () => ({
    request: vi.fn().mockResolvedValue({ items: [faculty], totalElements: 1 }),
  }));
  const wrapper = mount(EmhareRemoteSelect, {
    props: { resource: "academicUnits" },
    global: { stubs: { USelectMenu: menu } },
  });
  const select = wrapper.getComponent(menu);
  select.vm.$emit("update:open", true);
  await flushPromises();
  select.vm.$emit("update:open", false);
  await flushPromises();
  select.vm.$emit("update:modelValue", faculty.id);
  expect(wrapper.emitted("selected")?.[0]).toEqual([faculty]);
  await wrapper.setProps({ resource: "governedRoles" });
  select.vm.$emit("update:modelValue", faculty.id);
  expect(wrapper.emitted("selected")?.[1]).toEqual([undefined]);
});
