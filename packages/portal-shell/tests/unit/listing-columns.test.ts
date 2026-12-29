// Author: Tinashe K
import { describe, expect, it, vi } from "vitest";
import { mount, flushPromises } from "@vue/test-utils";
import { ref, defineComponent } from "vue";
import { listingFields, useListingColumns, type ListingRow } from "../../utils/listing-columns";
import Picker from "../../components/tables/EmhareListingColumns.vue";
const columns = [
  { key: "name", label: "Name" },
  { key: "code", label: "Code", hidden: true },
];
const data = [
  {
    name: "First",
    programmeId: "p1",
    programmeName: "Existing",
    programmeChoices: [{ programmeCode: "A" }, { programmeCode: "B" }],
    userId: "u1",
    creditValue: 0,
    active: false,
    credentialName: "secret",
    password: "secret",
    token: "secret",
    nationalIdNumber: "secret",
    unknown: { name: "secret" },
  },
];
function setup(source: ListingRow[] = data, request = vi.fn(), subject = "", initial?: string[]) {
  const rows = ref(source);
  const state = ref<string[] | undefined>(initial);
  const change = vi.fn();
  const view = useListingColumns(
    () => columns,
    () => rows.value,
    () => state.value,
    () => "",
    change,
    { request },
    () => subject,
    () => false,
  );
  return { view, change, state, rows, request };
}
describe("Shared listing controls", () => {
  it("selects permitted scalar and nested fields without leaking other values", () => {
    const fields = listingFields(data, columns, "", () => false);
    expect(fields.map((f) => f.key)).toEqual(
      expect.arrayContaining([
        "extra_creditValue",
        "extra_active",
        "extra_programmeName",
        "list_programmeChoices_programmeCode",
        "link_programmeId_status",
      ]),
    );
    expect(fields.map((f) => f.key).join(" ")).not.toMatch(
      /secret|credential|nationalId|unknown|password|token|userId|link_programmeId_name/,
    );
    const { view } = setup();
    expect(view.read(data[0]!, "extra_creditValue")).toBe("0");
    expect(view.read(data[0]!, "extra_active")).toBe("No");
    expect(view.read(data[0]!, "list_programmeChoices_programmeCode")).toBe("A, B");
    expect(view.read({}, "list_programmeChoices_programmeCode")).toBe("—");
    expect(view.read({}, "unknown")).toBe("—");
  });
  it("fetches only selected related fields, batches the visible page and ignores obsolete responses", async () => {
    let resolve!: (value: unknown) => void;
    const request = vi
      .fn()
      .mockImplementationOnce(
        () =>
          new Promise((done) => {
            resolve = done;
          }),
      )
      .mockResolvedValue({ items: [{ id: "p2", status: "ACTIVE", code: "ABC" }] });
    const { view, rows } = setup([...data, ...data], request);
    expect(request).not.toHaveBeenCalled();
    view.select(["name", "link_programmeId_status", "link_programmeId_code"]);
    await flushPromises();
    expect(request).toHaveBeenCalledTimes(1);
    expect(request.mock.calls[0]![0]).toBe("/api/academic/lookups/programmes?page=0&size=1&ids=p1");
    expect(view.loading.value).toBe(true);
    rows.value = [{ programmeId: "p2" }];
    await flushPromises();
    resolve({ items: [{ id: "p1", status: "INACTIVE" }] });
    await flushPromises();
    expect(view.read(rows.value[0]!, "link_programmeId_status")).toBe("ACTIVE");
    expect(view.read(rows.value[0]!, "link_programmeId_code")).toBe("ABC");
    expect(view.read(data[0]!, "link_programmeId_code")).toBe("—");
    view.select([]);
    await flushPromises();
    expect(view.visible.value).toEqual(["name"]);
    expect(request).toHaveBeenCalledTimes(2);
  });
  it("honours saved views, scopes preferences to the account and retries failed lookups", async () => {
    const request = vi
      .fn()
      .mockRejectedValueOnce(new Error("private"))
      .mockResolvedValue({ items: [] });
    const { view, state } = setup(data, request, "one");
    view.select(["name", "link_programmeId_status"]);
    await flushPromises();
    expect(view.failed.value).toBe(true);
    view.retry();
    await flushPromises();
    expect(view.failed.value).toBe(false);
    expect(setup(data, request, "one").view.visible.value).toEqual([
      "name",
      "link_programmeId_status",
    ]);
    expect(setup(data, request, "two").view.visible.value).toEqual(["name"]);
    state.value = ["code"];
    expect(view.visible.value).toEqual(["code"]);
    state.value = ["unknown"];
    expect(view.visible.value).toEqual(["name"]);
    view.select([]);
    expect(setup(data, request, "one").view.visible.value).toEqual(["name"]);
  });
  it("filters fields by source, protects the last column, and can restore defaults", async () => {
    const menu = mount(Picker, {
      props: {
        fields: listingFields(data, columns, "", () => false),
        visible: ["name"],
        loading: false,
        failed: true,
      },
      global: {
        stubs: {
          UIcon: true,
          UPopover: defineComponent({ template: '<div><slot/><slot name="content"/></div>' }),
        },
      },
    });
    expect(menu.get('input[aria-label="Name"]').attributes("disabled")).toBeDefined();
    await menu.get("input[type=search]").setValue("programme status");
    await menu.get('input[aria-label="Programme status"]').setValue(true);
    expect(menu.emitted("select")![0]).toEqual([["name", "link_programmeId_status"]]);
    await menu.setProps({ visible: ["name", "code"] });
    await menu.get("input[type=search]").setValue("");
    await menu.get('input[aria-label="Name"]').setValue(false);
    expect(menu.emitted("select")![1]).toEqual([["code"]]);
    await menu.get("input[type=search]").setValue("unmatched");
    expect(menu.text()).toContain("No matching columns");
    await menu.get("[data-reset]").trigger("click");
    expect(menu.emitted("select")![2]).toEqual([[]]);
    await menu.get("[role=alert] button").trigger("click");
    expect(menu.emitted("retry")).toHaveLength(1);
  });
});

it("remembers the last selection when the parent initializes its default keys", () => {
  const first = setup(data, vi.fn(), "document-account", ["name"]);
  first.view.select(["code"]);
  const restored = setup(data, vi.fn(), "document-account", ["name"]);
  expect(restored.view.visible.value).toEqual(["code"]);
  restored.state.value = ["name"];
  expect(restored.view.visible.value).toEqual(["name"]);
  restored.view.select([]);
});
it("supports parent units and controlled staff lookups only with permission", () => {
  const fields = listingFields(
    [
      {
        parentId: "p",
        uploadedByUserId: "u",
        programmeId: "a",
        programmeName: "abc",
        programme: { status: "OPEN", secret: "hidden" },
      },
    ],
    [...columns, { key: "programmeName", label: "Programme" }],
    "academic-units",
    (permission) => permission === "CORE_USER_MANAGE",
  );
  const identifiers = fields.map((f) => f.key);
  expect(identifiers).toContain("link_parentId_code");
  expect(identifiers).toContain("link_uploadedByUserId_name");
  expect(identifiers).not.toContain("list_programme_secret");
  expect(identifiers).not.toContain("link_programmeId_name");
  expect(listingFields([{ parentId: "p" }], columns, "other", () => true)).toHaveLength(2);
});
it("keeps unavailable and malformed stored preferences from breaking the table", () => {
  const store = vi
    .spyOn(Storage.prototype, "getItem")
    .mockReturnValueOnce("123")
    .mockReturnValueOnce("{");
  const write = vi.spyOn(Storage.prototype, "setItem").mockImplementation(() => {
    throw Error("unavailable");
  });
  try {
    expect(setup([], vi.fn(), "first").view.visible.value).toEqual(["name"]);
    const table = setup([], vi.fn(), "second");
    table.view.select(["code"]);
    expect(table.view.visible.value).toEqual(["code"]);
  } finally {
    store.mockRestore();
    write.mockRestore();
  }
});
