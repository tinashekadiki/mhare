// Author: Tinashe K
import { flushPromises, shallowMount } from "@vue/test-utils";
import { afterEach, expect, it, vi } from "vitest";
import ResultBatches from "../../pages/operations/result-batches.vue";
import { operationalContext } from "../../../../tests/unit/support/operational-page";

const { confirm } = vi.hoisted(() => ({ confirm: vi.fn() }));
vi.mock("sweetalert2", () => ({ default: { fire: confirm } }));
afterEach(() => {
  vi.unstubAllGlobals();
  vi.resetAllMocks();
});
it.each([
  ["DRAFT", "submit"],
  ["SUBMITTED", "moderate"],
  ["MODERATED", "approve"],
  ["APPROVED", "publish"],
])("limits the %s batch prompt to evidence required at that stage", async (status, action) => {
  const context = operationalContext();
  vi.stubGlobal("useRoute", () => ({ query: {} }));
  vi.stubGlobal("useAcademicPeriodContext", () => ({
    selectedAcademicPeriodId: context.selectedAcademicPeriodId,
    ensureAcademicPeriods: vi.fn(),
  }));
  const bindWorkflow = vi.fn();
  vi.stubGlobal("useCompactRegisterAction", () => ({ bindWorkflow }));
  context.request.mockResolvedValue({ items: [], totalElements: 0 });
  const wrapper = shallowMount(ResultBatches);
  try {
    await flushPromises();
    const move = bindWorkflow.mock.calls[0]![2][action!];
    const batch = { id: "new", batchNumber: "R1", status, version: 5 };
    context.request.mockClear();
    confirm.mockResolvedValueOnce({ isConfirmed: false });
    await move(batch);
    expect(context.request).not.toHaveBeenCalled();
    const options = confirm.mock.calls[0]![0];
    if (action === "submit") {
      expect(options.input).toBeUndefined();
      confirm.mockResolvedValueOnce({ isConfirmed: true, value: true });
    } else {
      expect(options.inputValidator("  ")).toBeTruthy();
      expect(options.inputValidator("Decision evidence")).toBeUndefined();
      confirm.mockResolvedValueOnce({ isConfirmed: true, value: "  " });
      await move(batch);
      expect(context.request).not.toHaveBeenCalled();
      confirm.mockResolvedValueOnce({ isConfirmed: true, value: "  Decision evidence " });
    }
    await move(batch);
    expect(context.request).toHaveBeenCalledWith("/api/results/batches/new/" + action, {
      method: "POST",
      body: { expectedVersion: 5, ...(action === "submit" ? {} : { reason: "Decision evidence" }) },
    });
  } finally {
    wrapper.unmount();
  }
});
