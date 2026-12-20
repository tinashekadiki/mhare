// Author: Tinashe K
import { effectScope, nextTick, reactive, ref, watchEffect } from "vue";
import { flushPromises } from "@vue/test-utils";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { useCompactRegisterAction } from "../../composables/useCompactRegisterAction";
import { compactActionRule } from "../../utils/compact-register-actions";

const path = "/operations/core";
const route = reactive<{ path: string; query: Record<string, unknown> }>({ path, query: {} });
const records = ref<{ id: string; status?: string }[]>([]);
const hasPermission = vi.fn();
const showError = vi.fn();
const replace = vi.fn(async ({ query }) => {
  route.query = query;
});
let scope = effectScope();

beforeEach(() => {
  vi.resetAllMocks();
  scope = effectScope();
  route.query = {};
  records.value = [];
  hasPermission.mockReturnValue(true);
  replace.mockImplementation(async ({ query }) => {
    route.query = query;
  });
  vi.stubGlobal("useRoute", () => route);
  vi.stubGlobal("useRouter", () => ({ replace }));
  vi.stubGlobal("useEmhareAuth", () => ({ hasPermission }));
  vi.stubGlobal("useEmhareConfirm", () => ({ showError }));
  vi.stubGlobal("watchEffect", watchEffect);
});

afterEach(() => {
  scope.stop();
  vi.unstubAllGlobals();
});

describe("record-specific register actions", () => {
  it("requires the dedicated delete permission for academic units", () => {
    expect(compactActionRule("academic-units", "delete")).toEqual({
      permission: "ACADEMIC_SETUP_UNIT_DELETE",
      label: "Delete",
    });
  });

  it("waits for the exact record, selects its dataset, and consumes only the action query", async () => {
    const edit = vi.fn();
    const prepare = vi.fn();
    scope.run(() =>
      useCompactRegisterAction().bind("lookup-values", () => records.value, { edit }, prepare),
    );
    route.query = {
      recordKind: "lookup-values",
      recordId: "target",
      recordAction: "edit",
      recordScope: "parent",
      filter: "current",
    };
    records.value = [{ id: "other" }];
    await nextTick();
    expect(edit).not.toHaveBeenCalled();
    expect(prepare).toHaveBeenCalledWith("parent", "target");
    records.value = [{ id: "other" }, { id: "target" }];
    await flushPromises();
    expect(edit).toHaveBeenCalledExactlyOnceWith({ id: "target" });
    expect(replace).toHaveBeenCalledExactlyOnceWith({ path, query: { filter: "current" } });
  });

  it("calls the register's existing protected deletion handler on demand", async () => {
    const remove = vi.fn();
    records.value = [{ id: "target" }];
    scope.run(() =>
      useCompactRegisterAction().bind("countries", () => records.value, { delete: remove }),
    );
    route.query = { recordKind: "countries", recordId: "target", recordAction: "delete" };
    await flushPromises();
    expect(remove).toHaveBeenCalledExactlyOnceWith({ id: "target" });
  });

  it("ignores invalid, unauthorized and unsupported actions and enforces the row state", async () => {
    const edit = vi.fn();
    const remove = vi.fn();
    records.value = [{ id: "target", status: "APPROVED" }];
    scope.run(() =>
      useCompactRegisterAction().bind("notification-templates", () => records.value, {
        edit,
        delete: remove,
      }),
    );
    for (const query of [
      { recordKind: "another-register", recordId: "target", recordAction: "edit" },
      { recordKind: "notification-templates", recordId: ["target"], recordAction: "edit" },
      { recordKind: "notification-templates", recordId: "target", recordAction: "unknown" },
      { recordKind: "notification-templates", recordId: "target", recordAction: "delete" },
      { recordKind: "notification-templates", recordId: "target", recordAction: "edit" },
    ]) {
      route.query = query;
      await nextTick();
    }
    expect(edit).not.toHaveBeenCalled();
    expect(remove).not.toHaveBeenCalled();
    hasPermission.mockReturnValue(false);
    records.value = [{ id: "target", status: "DRAFT" }];
    await nextTick();
    expect(edit).not.toHaveBeenCalled();
    expect(compactActionRule("toString", "edit")).toBeUndefined();
  });

  it.each([
    [new Error("Workflow failed"), "Workflow failed"],
    ["Failed", ""],
  ])("reports %s without replaying the action", async (failure, message) => {
    const edit = vi.fn().mockRejectedValue(failure);
    records.value = [{ id: "target" }];
    scope.run(() =>
      useCompactRegisterAction().bind("academic-units", () => records.value, { edit }),
    );
    route.query = { recordKind: "academic-units", recordId: "target", recordAction: "edit" };
    await flushPromises();
    expect(showError).toHaveBeenCalledExactlyOnceWith("Record action could not be opened", message);
    expect(edit).toHaveBeenCalledTimes(1);
  });
});

it("rechecks platform permission and the current status before an existing workflow opens", async () => {
  const approve = vi.fn();
  scope.run(() =>
    useCompactRegisterAction().bindWorkflow("billing-events", () => records.value, { approve }),
  );
  for (const invalidQuery of [
    { recordKind: "billing-events", recordId: "wrong", recordAction: "publish" },
    { recordKind: "billing-events", recordId: ["row"], recordAction: "approve" },
    { recordKind: "billing-events", recordId: "row", recordAction: ["approve"] },
  ]) {
    route.query = invalidQuery;
    await flushPromises();
  }
  route.query = { recordKind: "billing-events", recordId: "row", recordAction: "approve" };
  records.value = [{ id: "row", status: "APPROVED" }];
  hasPermission.mockReturnValue(false);
  await flushPromises();
  expect(approve).not.toHaveBeenCalled();
  expect(showError).not.toHaveBeenCalled();

  hasPermission.mockReturnValue(true);
  route.query = { ...route.query };
  records.value = [{ id: "row", status: "INVOICED" }];
  await flushPromises();
  expect(approve).not.toHaveBeenCalled();
  expect(showError).toHaveBeenCalledWith(
    "Record action is unavailable",
    expect.stringContaining("changed"),
  );

  approve.mockRejectedValue(new Error("Failed to open"));
  route.query = { recordKind: "billing-events", recordId: "row", recordAction: "approve" };
  records.value = [{ id: "row", status: "PENDING_APPROVAL" }];
  await flushPromises();
  expect(approve).toHaveBeenCalledOnce();
  expect(showError).toHaveBeenLastCalledWith("Record action could not be opened", "Failed to open");
});
