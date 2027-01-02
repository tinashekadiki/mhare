// Author: Tinashe K
import { mount, flushPromises } from "@vue/test-utils";
import { it, expect, vi } from "vitest";
import Editor from "../../components/domain/operations/EmhareUserAssignments.vue";
const role = {
  roleBundleId: "role",
  roleCode: "STAFF",
  roleName: "Staff",
  id: "assignment",
  scopeBindings: { faculty: "science" },
  status: "ACTIVE",
  startsAt: "2020-01-01",
};
const version = {
  scopeSlots: [{ slotKey: "faculty", scopeType: "ACADEMIC_UNIT", required: true }],
  grants: [{}],
};
async function setup(items: any[] = [role], fail = false, confirmAction = vi.fn()) {
  vi.stubGlobal("useEmhareConfirm", () => ({ confirmAction }));
  const request = vi.fn(async (path: string) => {
    if (fail) throw Error("unavailable");
    if (path.includes("directAssignments")) return { items, totalElements: items.length };
    if (path.includes("governedRoleVersions")) return { items: [version] };
    return { items: [{ id: "science", name: "Science" }] };
  });
  vi.stubGlobal("useEmhareApi", () => ({ request }));
  const wrapper = mount(Editor, {
    props: { userId: "user", showEmpty: true },
    global: {
      stubs: {
        UButton: {
          props: ["label", "disabled"],
          template: '<button :disabled="disabled">{{label}}</button>',
        },
        UIcon: true,
        EmhareInfoTip: true,
        EmhareRemoteSelect: true,
      },
    },
  });
  await flushPromises();
  const click = async (label: string) => {
    await wrapper
      .findAll("button")
      .find((b) => b.text() === label)!
      .trigger("click");
    await flushPromises();
  };
  const state = () => wrapper.emitted("change")!.at(-1)![0] as any;
  return { wrapper, click, state, request };
}
it("stages scoped additions, edits and removals without mutations", async () => {
  const { click, wrapper, state, request } = await setup();
  expect(wrapper.text()).toContain("Science");
  await click("Add Roles");
  expect(state().invalid).toBe(true);
  const menus = () => wrapper.findAllComponents({ name: "EmhareRemoteSelect" });
  menus()[0]!.vm.$emit("update:modelValue", "role");
  await flushPromises();
  expect(state().invalid).toBe(true);
  menus()[1]!.vm.$emit("update:modelValue", "science");
  await flushPromises();
  expect(wrapper.text()).toContain("already");
  menus()[1]!.vm.$emit("update:modelValue", "commerce");
  await flushPromises();
  expect(state().invalid).toBe(false);
  expect(state().selections[0].scopeBindings).toEqual({ faculty: "commerce" });
  await click("Discard");
  await click("Edit");
  menus()[0]!.vm.$emit("update:modelValue", "arts");
  await flushPromises();
  expect(state().selections[0].assignmentId).toBe("assignment");
  await click("Undo");
  await click("Remove");
  expect(state().removals).toEqual(["assignment"]);
  await click("Undo");
  expect(state().removals).toEqual([]);
  expect(
    request.mock.calls.every(([path]) => path.includes("registers") || path.includes("lookups")),
  ).toBe(true);
});

it("shows pending, inactive and scheduled assignments without edit actions", async () => {
  const { wrapper } = await setup([
    {
      ...role,
      id: "a",
      pendingAction: "REVOKE_ASSIGNMENT",
      scopeBindings: { campus: "INSTITUTION" },
    },
    {
      ...role,
      id: "b",
      pendingAction: "EDIT_ASSIGNMENT",
      scopeBindings: { owner: "SELF", campus: "INSTITUTION" },
    },
    { ...role, id: "c", status: "PENDING_APPROVAL", scopeBindings: { faculty: "missing" } },
    { ...role, id: "d", status: "REVOKED" },
    { ...role, id: "e", status: "REJECTED" },
    { ...role, id: "f", startsAt: "2099-01-01" },
    { ...role, id: "g", endsAt: "2021-01-01" },
  ]);
  for (const label of [
    "Removal awaiting approval",
    "Institution-wide",
    "Own records",
    "Edit awaiting approval",
    "Pending approval",
    "Academic unit unavailable",
    "Revoked",
    "Rejected",
    "Scheduled",
    "Expired",
  ])
    expect(wrapper.text()).toContain(label);
  expect(wrapper.findAll("button").map((b) => b.text())).toEqual(["Add Roles", "Remove"]);
});
it("retains existing scope and dates until changed, including a pinned version", async () => {
  const { wrapper, click, state, request } = await setup([
    { ...role, roleVersionId: "definition", endsAt: "2099-01-01T10:10:17Z" },
  ]);
  await click("Edit");
  expect(request.mock.calls.at(-1)![0]).toContain("ids=definition");
  expect(state().selections).toEqual([]);
  const date = wrapper.get("input");
  await date.setValue("2021-01-02T10:00");
  expect(state().invalid).toBe(true);
  await date.setValue("2099-02-02T10:00");
  expect(state().selections[0].endsAt).toBe(new Date("2099-02-02T10:00").toISOString());
  await date.setValue("");
  expect(state().selections[0].endsAt).toBeNull();
  await click("Undo");
  await click("Edit");
  wrapper.findComponent({ name: "EmhareRemoteSelect" }).vm.$emit("update:modelValue", "arts");
  await flushPromises();
  expect(state().selections[0].endsAt).toBe("2099-01-01T10:10:17Z");
});
it("retries failed lookups, handles empty versions and never submits a stale scope", async () => {
  const { wrapper, click, state, request } = await setup([], true);
  expect(wrapper.text()).toContain("Could not load assignments");
  request.mockResolvedValueOnce({ items: [], totalElements: 0 });
  await click("Retry");
  expect(wrapper.text()).toContain("No direct assignments or active permissions.");
  await wrapper.setProps({ showEmpty: false });
  expect(wrapper.text()).not.toContain("No direct assignments or active permissions.");
  expect(wrapper.find('[role="table"]').exists()).toBe(false);
  await click("Add Roles");
  const menu = wrapper.findComponent({ name: "EmhareRemoteSelect" });
  menu.vm.$emit("update:modelValue", "role");
  await flushPromises();
  expect(wrapper.text()).toContain("Could not load this role");
  request.mockResolvedValueOnce({ items: [], totalElements: 0 });
  await click("Retry");
  expect(state().invalid).toBe(true);
  expect(wrapper.text()).toContain("published role");
  request.mockResolvedValueOnce({ items: [version] });
  menu.vm.$emit("update:modelValue", "role");
  menu.vm.$emit("update:modelValue", "");
  await flushPromises();
  expect(wrapper.text()).toContain("Select a role first");
  request.mockResolvedValueOnce({
    items: [
      {
        ...version,
        scopeSlots: [
          { slotKey: "all", scopeType: "INSTITUTION", required: true },
          ...version.scopeSlots,
        ],
      },
    ],
  });
  menu.vm.$emit("update:modelValue", "mixed");
  await flushPromises();
  expect(wrapper.text()).toContain("Institution-wide");
  const unit = wrapper.findAllComponents({ name: "EmhareRemoteSelect" })[1]!;
  unit.vm.$emit("update:modelValue", "science");
  await flushPromises();
  expect(state().selections[0].scopeBindings).toEqual({ all: "INSTITUTION", faculty: "science" });
  unit.vm.$emit("update:modelValue", "");
  await flushPromises();
  expect(state().invalid).toBe(true);
});
it("holds the current page while edits are pending", async () => {
  const { wrapper, click } = await setup(
    Array.from({ length: 26 }, (_, index) => ({ ...role, id: String(index) })),
  );
  await click("Next");
  expect(wrapper.text()).toContain("Page 2 of 2");
  await click("Previous");
  await click("Add Roles");
  expect(wrapper.text()).toContain("Save or undo");
  await click("Next");
  expect(wrapper.text()).toContain("Page 1 of 2");
});

it("previews a new role without saving it and clears the preview on scope changes", async () => {
  const { wrapper, request, click } = await setup([]);
  await click("Add Roles");
  const menus = () => wrapper.findAllComponents({ name: "EmhareRemoteSelect" });
  menus()[0]!.vm.$emit("update:modelValue", "new-role");
  await flushPromises();
  menus()[1]!.vm.$emit("update:modelValue", "science");
  await flushPromises();
  request.mockResolvedValueOnce({
    grants: [{ capabilityCode: "READ", roleCode: "STAFF", scopeType: "INSTITUTION" }],
    conflicts: [{ message: "Check duties" }],
  } as any);
  await click("Preview");
  expect(wrapper.text()).toContain("Check duties");
  expect(request).toHaveBeenCalledWith("/api/core/authorization/effective-access/simulations", {
    method: "POST",
    body: { userId: "user", roleBundleId: "new-role", scopeBindings: { faculty: "science" } },
  });
  menus()[1]!.vm.$emit("update:modelValue", "arts");
  await flushPromises();
  expect(wrapper.text()).not.toContain("Check duties");
  request.mockRejectedValueOnce(new Error("offline"));
  await click("Preview");
  expect(wrapper.text()).toContain("Preview unavailable");
});
it("ignores a delayed preview when the proposed assignment is discarded", async () => {
  const { wrapper, click, request } = await setup([]);
  await click("Add Roles");
  const menus = () => wrapper.findAllComponents({ name: "EmhareRemoteSelect" });
  menus()[0]!.vm.$emit("update:modelValue", "new-role");
  await flushPromises();
  menus()[1]!.vm.$emit("update:modelValue", "science");
  await flushPromises();
  const pending = Promise.withResolvers<any>();
  request.mockReturnValueOnce(pending.promise);
  await click("Preview");
  await click("Discard");
  pending.resolve({ conflicts: [{ message: "Stale conflict" }], grants: [] });
  await flushPromises();
  expect(wrapper.text()).not.toContain("Stale conflict");
});

it("stages every kind of direct removal and keeps pending grants read only", async () => {
  const { wrapper, click, state, request } = await setup([
    {
      ...role,
      originalOnly: true,
      id: "officer",
      roleName: "Admissions Officer",
      scopeBindings: { scope: "INSTITUTION" },
    },
    role,
    { ...role, originalOnly: true, id: "pending", pendingAction: "REVOKE_ASSIGNMENT" },
  ]);
  expect(request.mock.calls[0]![0]).toContain("userId=user");
  const actions = () => wrapper.findAll("button").map((b) => b.text());
  expect(actions().filter((label) => label === "Edit")).toHaveLength(1);
  expect(actions().filter((label) => label === "Remove")).toHaveLength(2);
  await click("Remove");
  expect(state()).toMatchObject({ originalRemovals: ["officer"], removals: [], invalid: false });
  await click("Undo");
  expect(state().originalRemovals ?? []).toEqual([]);
  await click("Remove");
  await click("Remove");
  expect(state()).toMatchObject({
    originalRemovals: ["officer"],
    removals: ["assignment"],
    selections: [],
  });
});
it("confirms bulk removal, skips pending and past assignments and allows undo", async () => {
  const confirmAction = vi.fn().mockResolvedValueOnce(false).mockResolvedValueOnce(true);
  const { wrapper, click, state } = await setup(
    [
      role,
      { ...role, id: "officer", originalOnly: true },
      { ...role, id: "pending", pendingAction: "EDIT_ASSIGNMENT" },
      { ...role, id: "past", status: "REVOKED" },
    ],
    false,
    confirmAction,
  );
  await click("Remove all");
  expect(state().removals).toEqual([]);
  await click("Remove all");
  expect(confirmAction).toHaveBeenCalledTimes(2);
  expect(state()).toMatchObject({ originalRemovals: ["officer"], removals: ["assignment"] });
  expect(wrapper.text()).not.toContain("Remove all");
  await click("Undo");
  expect(state().removals).toEqual([]);
  expect(state().originalRemovals).toEqual(["officer"]);
});

it("shows the assignment status alongside removal requests and prevents repeat submissions", async () => {
  const { wrapper, state } = await setup([
    { ...role, pendingAction: "REVOKE_ASSIGNMENT" },
    { ...role, id: "future", startsAt: "2099-01-01", pendingAction: "REVOKE_ASSIGNMENT" },
    { ...role, id: "past", endsAt: "2021-01-01", pendingAction: "REVOKE_ASSIGNMENT" },
  ]);
  const rows = wrapper.findAll('[role="row"]').slice(1);
  for (const [index, label] of ["Active", "Scheduled", "Expired"].entries()) {
    expect(rows[index]!.text()).toContain(label);
    expect(rows[index]!.text()).toContain("Removal awaiting approval");
    expect(rows[index]!.find("button").exists()).toBe(false);
  }
  expect(rows[0]!.getComponent({ name: "EmhareInfoTip" }).props("text")).toContain(
    "Roles & Permissions",
  );
  expect(state().removals).toEqual([]);
});
