// Author: Tinashe K
import { flushPromises, shallowMount } from "@vue/test-utils";
import { afterEach, expect, it, vi } from "vitest";
import ResultBatches from "../../pages/operations/result-batches.vue";
import {
  operationalContext,
  renderOperationalPage,
  clickButton,
} from "../../../../tests/unit/support/operational-page";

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

it("opens the selected batch's Module results and keeps workflow actions on eligible rows", async () => {
  const context = operationalContext();
  vi.stubGlobal("useRoute", () => ({ query: {} }));
  vi.stubGlobal("useAcademicPeriodContext", () => ({
    selectedAcademicPeriodId: context.selectedAcademicPeriodId,
    ensureAcademicPeriods: vi.fn(),
  }));
  vi.stubGlobal("useCompactRegisterAction", () => ({ bindWorkflow: vi.fn() }));
  context.request
    .mockResolvedValueOnce({
      items: ["DRAFT", "MODERATED", "APPROVED", "PUBLISHED"].map((status, index) => ({
        id: "batch-" + index,
        batchNumber: "R" + index,
        status,
      })),
      totalElements: 4,
    })
    .mockResolvedValueOnce({
      items: [{ id: "result", studentNumber: "REG01", finalMark: 73 }],
      totalElements: 1,
    });
  const wrapper = await renderOperationalPage(ResultBatches);
  try {
    expect(wrapper.findAll("table")).toHaveLength(1);
    expect(wrapper.get('[data-record-id="batch-3"]').text()).not.toContain("Publish results");
    await clickButton(wrapper, "View Module results", 1);
    expect(context.request).toHaveBeenLastCalledWith(expect.stringContaining("parentId=batch-1"));
    expect(wrapper.findAll("table")).toHaveLength(2);
    expect(wrapper.get('[data-record-id="result"]').text()).toContain("REG01");
    expect(wrapper.get('[data-record-id="result"]').text()).toContain("73");
    confirm.mockResolvedValueOnce({ isConfirmed: false });
    await clickButton(wrapper, "Submit for moderation");
    expect(confirm).toHaveBeenCalledOnce();
    expect(context.request).toHaveBeenCalledTimes(2);
  } finally {
    wrapper.unmount();
  }
});
