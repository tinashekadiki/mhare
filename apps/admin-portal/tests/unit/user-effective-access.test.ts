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
