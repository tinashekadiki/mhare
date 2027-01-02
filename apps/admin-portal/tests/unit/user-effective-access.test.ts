// Author: Tinashe K
import { flushPromises, mount } from "@vue/test-utils";
import { computed, ref, watch } from "vue";
import { afterEach, beforeEach, expect, it, vi } from "vitest";
import EmhareUserEffectiveAccess from "@emhare/portal-shell/components/domain/operations/EmhareUserEffectiveAccess.vue";
import { operationalStubs } from "../../../../tests/unit/support/operational-page";
const request = vi.fn();
const access = {
  grants: [
    {
      permissionName: "Review applications",
      roleName: "Reviewer",
      scopeType: "ACADEMIC_UNIT",
      scopeId: "faculty",
      groupPath: "/staff",
    },
    { permissionName: "View payments", roleName: "Finance", scopeType: "INSTITUTION" },
    { permissionName: "Update profile", roleName: "Applicant", scopeType: "SELF" },
  ],
  conflicts: [{ message: "Separate maker and checker duties." }],
};
beforeEach(() => {
  request.mockReset();
  Object.entries({ computed, ref, watch, useEmhareApi: () => ({ request }) }).forEach(
    ([key, value]) => vi.stubGlobal(key, value),
  );
});
afterEach(() => vi.unstubAllGlobals());
function mountUser() {
  return mount(EmhareUserEffectiveAccess, {
    props: { userId: "one" },
    global: { stubs: operationalStubs },
  });
}
it("shows only the chosen account, including inherited scopes, conflicts and searchable names", async () => {
  request
    .mockResolvedValueOnce(access)
    .mockResolvedValueOnce({ items: [{ id: "faculty", name: "Science" }] });
  const view = mountUser();
  await flushPromises();
  expect(request).toHaveBeenCalledWith("/api/core/users/one/effective-access");
  for (const value of ["Science", "/staff", "Institution-wide", "Own records", "Separate maker"])
    expect(view.text()).toContain(value);
  await view.get("input").setValue("science");
  expect(view.text()).toContain("Review applications");
  expect(view.text()).not.toContain("Finance");
  await view.get("input").setValue("not found");
  expect(view.text()).toContain("No matching permissions");
  view.unmount();
});
it("discards late replies, clears failures and allows retry", async () => {
  const pending = Promise.withResolvers<typeof access>();
  request.mockReturnValueOnce(pending.promise).mockRejectedValueOnce(new Error("offline"));
  const view = mountUser();
  await view.setProps({ userId: "two" });
  await flushPromises();
  pending.resolve(access);
  await flushPromises();
  expect(view.text()).not.toContain("Reviewer");
  expect(view.text()).toContain("Retry");
  request.mockResolvedValueOnce({ grants: [], conflicts: [] });
  await view.get("button").trigger("click");
  await flushPromises();
  expect(view.text()).toContain("No active permissions");
  view.unmount();
});
it("retains the exact scope reference when the academic lookup is unavailable", async () => {
  request.mockResolvedValueOnce(access).mockRejectedValueOnce(Error("offline"));
  const view = mountUser();
  await flushPromises();
  expect(view.text()).toContain("faculty");
  view.unmount();
});

const direct = {
  roleName: "Admissions Officer",
  groupPath: null,
  scopeType: "INSTITUTION",
  permissionName: "Approve admission offers",
};
it("shows one read-only role per source and scope and preserves permission provenance", async () => {
  request.mockResolvedValueOnce({
    grants: [
      direct,
      { ...direct, permissionName: "Dispatch admission offers" },
      { ...direct },
      { ...direct, groupPath: "/staff" },
      { ...direct, groupPath: "/registry" },
      { ...direct, scopeType: "SELF" },
    ],
    conflicts: [],
  });
  const view = mount(EmhareUserEffectiveAccess, {
    props: { userId: "one", panel: "roles" },
    global: { stubs: operationalStubs },
  });
  await flushPromises();
  expect(view.findAll("tbody tr")).toHaveLength(4);
  const row = view.get("tbody tr");
  expect(row.text()).toContain("Admissions Officer");
  expect(row.text()).toContain("Direct");
  expect(view.text()).not.toContain("Legacy");
  expect(row.text()).toContain("Institution-wide");
  expect(view.text()).toContain("Own records");
  expect(view.text()).toContain("Group · /staff");
  expect(view.text()).toContain("Group · /registry");
  expect(view.find("button").exists()).toBe(false);
  await view.setProps({ panel: "effective" });
  expect(view.findAll("tbody tr")).toHaveLength(5);
  expect(view.text()).not.toContain("Legacy");
  await view.get("input").setValue("legacy");
  expect(view.text()).toContain("No matching permissions");
  await view.get("input").setValue("direct");
  expect(view.findAll("tbody tr")).toHaveLength(3);
  expect(view.get("tbody tr").text()).toContain("Direct");
  expect(request).toHaveBeenCalledTimes(1);
  view.unmount();
});

it("withholds the empty state until access is verified, including on retry", async () => {
  request
    .mockRejectedValueOnce(new Error("offline"))
    .mockResolvedValueOnce({ grants: [], conflicts: [] });
  const view = mount(EmhareUserEffectiveAccess, {
    props: { userId: "one", panel: "roles" },
    slots: { assignments: ({ showEmpty }) => (showEmpty ? "No assignments" : "") },
    global: { stubs: operationalStubs },
  });
  expect(view.text()).not.toContain("No assignments");
  await flushPromises();
  expect(view.text()).toContain("Could not verify");
  expect(view.text()).not.toContain("No assignments");
  await view.get("button").trigger("click");
  await flushPromises();
  expect(view.text()).toContain("No assignments");
  expect(view.text()).not.toContain("Active roles");
  view.unmount();
});

it("distinguishes direct grants from group paths when the directory lookup fails", async () => {
  request.mockResolvedValueOnce(access).mockResolvedValueOnce({ items: [] });
  const view = mountUser();
  await flushPromises();
  await view.setProps({ panel: "roles" });
  expect(view.findAll("tbody tr")).toHaveLength(3);
  expect(view.text()).toContain("Group · /staff");
  expect(view.text()).toContain("faculty");
  expect(view.text()).not.toContain("Legacy");
  expect(view.text()).toContain("Direct");
  view.unmount();
});

it("lists direct roles only in the editor and keeps group roles, the full report and permissions", async () => {
  request.mockResolvedValueOnce({
    grants: [
      direct,
      { ...direct, groupPath: "/staff" },
      { ...direct, groupPath: "/staff", permissionName: "Read applications" },
      { ...direct, groupPath: "/staff", scopeType: "SELF" },
    ],
    conflicts: [],
  });
  const view = mount(EmhareUserEffectiveAccess, {
    props: { userId: "one", panel: "roles" },
    slots: { assignments: "<div>Direct assignments</div>" },
    global: { stubs: { ...operationalStubs, EmhareTableReport: true } },
  });
  await flushPromises();
  expect(view.findAll("tbody tr")).toHaveLength(2);
  expect(view.text()).toContain("Group roles");
  expect(view.text()).toContain("Direct assignments");
  expect(view.text()).toContain("Group · /staff");
  expect(view.text()).toContain("Own records");
  expect(view.getComponent({ name: "EmhareTableReport" }).props()).toMatchObject({
    resource: "activeRoles",
    criteria: { recordId: "one" },
    total: 3,
  });
  await view.setProps({ panel: "effective" });
  expect(view.findAll("tbody tr")).toHaveLength(4);
  expect(view.text()).toContain("Direct");
  view.unmount();
});

it("omits the summary table when the editor covers all roles", async () => {
  request.mockResolvedValueOnce({ grants: [direct], conflicts: [] });
  const view = mount(EmhareUserEffectiveAccess, {
    props: { userId: "one", panel: "roles" },
    slots: { assignments: "<div>Admissions Officer</div>" },
    global: { stubs: operationalStubs },
  });
  await flushPromises();
  expect(view.find("table").exists()).toBe(false);
  expect(view.text()).toBe("Admissions Officer");
  view.unmount();
});
