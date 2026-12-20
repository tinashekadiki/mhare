// Author: Tinashe K
import "../../../../tests/unit/support/academic-lookup";
import { flushPromises, mount, type VueWrapper } from "@vue/test-utils";
import { ref } from "vue";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import CorrectionsPage from "../../pages/operations/result-corrections.vue";
import type {
  PublishedResultSummary,
  PublishedResultAmendmentSummary,
  ResultCorrectionSource,
} from "../../../../packages/portal-shell/types/assessment";
import {
  clickButton,
  operationalContext,
  setField,
} from "../../../../tests/unit/support/operational-page";
import { registerStubs } from "../../../../tests/unit/support/register-page";
const { confirm } = vi.hoisted(() => ({ confirm: vi.fn() }));
vi.mock("sweetalert2", () => ({ default: { fire: confirm } }));
let wrapper: VueWrapper,
  context: ReturnType<typeof operationalContext>,
  results: PublishedResultSummary[],
  amendments: PublishedResultAmendmentSummary[],
  sources: ResultCorrectionSource[],
  failPath: string | undefined;
const profile = ref<{ user: { id: string } } | null>({ user: { id: "independent" } }),
  stamp = "2026-08-01T08:00:00Z";
const result: PublishedResultSummary = {
  id: "published",
  resultBatchId: "batch",
  moduleResultId: "result",
  studentId: "student",
  studentNumber: "R260001",
  moduleId: "module",
  moduleCode: "CSC101",
  moduleName: "Computing",
  academicPeriodId: "period-current",
  academicPeriodCode: "2026-S1",
  finalMark: 60,
  grade: "B",
  remark: "PASS",
  publicationVersion: 1,
  supersedesPublishedResultId: null,
  resultAmendmentId: null,
  publishedByUserId: "publisher",
  publishedAt: stamp,
};
const source: ResultCorrectionSource = {
  moduleResultId: "replacement",
  resultBatchId: "new-batch",
  batchNumber: "BATCH-002",
  courseworkMark: 30,
  examinationMark: 50,
  finalMark: 80,
  grade: "A",
  remark: "PASS",
  approvedAt: stamp,
};
const amendment: PublishedResultAmendmentSummary = {
  id: "amendment",
  amendmentNumber: "AMD-001",
  originalPublishedResultId: "published",
  originalPublicationVersion: 1,
  replacementResultBatchId: "new-batch",
  replacementModuleResultId: "replacement",
  studentNumber: "R260001",
  moduleCode: "CSC101",
  moduleName: "Computing",
  academicPeriodCode: "2026-S1",
  originalFinalMark: 60,
  originalGrade: "B",
  originalRemark: "PASS",
  proposedFinalMark: 80,
  proposedGrade: "A",
  proposedRemark: "PASS",
  requestReason: "Approved source amendment",
  status: "REQUESTED",
  version: 8,
  requestedByUserId: "requester",
  requestedAt: stamp,
  reviewedByUserId: "reviewer",
  reviewedAt: null,
  reviewReason: null,
  approvedByUserId: "approver",
  approvedAt: null,
  approvalReason: null,
  appliedByUserId: null,
  appliedAt: null,
  rejectedByUserId: null,
  rejectedAt: null,
  rejectionReason: null,
};
beforeEach(() => {
  vi.resetAllMocks();
  context = operationalContext();
  vi.stubGlobal("useAcademicPeriodContext", () => ({
    selectedAcademicPeriodId: context.selectedAcademicPeriodId,
    ensureAcademicPeriods: vi.fn(),
  }));
  profile.value = { user: { id: "independent" } };
  vi.stubGlobal("useEmhareAuth", () => ({
    currentUserProfile: profile,
    isCurrentActor: (actor?: string | null) => Boolean(actor && actor === profile.value?.user.id),
    canCheckRecord: (...actors: Array<string | null>) =>
      Boolean(profile.value && !actors.includes(profile.value.user.id)),
  }));
  results = [result];
  amendments = [amendment];
  sources = [source];
  failPath = undefined;
  confirm.mockResolvedValue({ isConfirmed: true, value: "  Board reviewed evidence  " });
  context.request.mockImplementation(async (path: string, options?: { method?: string }) => {
    if (path.split("?")[0] === failPath) throw new Error("Unavailable");
    if (options?.method) return {};
    if (path.includes("/published-results?")) {
      const periodId = new URL(path, "http://localhost").searchParams.get("academicPeriodId");
      const scopedResults = results.filter((r) => !periodId || r.academicPeriodId === periodId);
      return {
        content: structuredClone(scopedResults),
        page: 0,
        size: 25,
        totalElements: scopedResults.length,
        totalPages: scopedResults.length ? 1 : 0,
      };
    }
    if (path.includes("/correction-sources?"))
      return {
        items: sources.map((row) => ({ ...row, id: row.moduleResultId })),
        totalElements: sources.length,
      };
    if (path.includes("/published-result-amendments?")) {
      const current = amendments.filter(
        (row) =>
          !path.includes("academicPeriodId=period-current") || row.academicPeriodCode === "2026-S1",
      );
      return {
        content: structuredClone(current),
        totalElements: current.length,
        counts: { REQUESTED: 50 },
      };
    }
    throw new Error(`Unexpected ${path}`);
  });
});
afterEach(() => {
  wrapper?.unmount();
  vi.restoreAllMocks();
  vi.unstubAllGlobals();
});
async function render() {
  wrapper = mount(CorrectionsPage, { global: { stubs: registerStubs } });
  await flushPromises();
}
const writes = () => context.request.mock.calls.filter(([, options]) => options?.method);
describe("append-only result correction controls", () => {
  it("keeps the newest period results and ignores stale responses and errors", async () => {
    await render();
    const view = wrapper.vm as unknown as Record<string, any>;
    await view.loadResultPage(1, 25, { sort: "moduleCode" });
    expect(context.request).toHaveBeenLastCalledWith(
      expect.stringContaining("academicPeriodId=period-current"),
    );
    context.request.mockClear();
    await Promise.all([view.load(), view.load()]);
    expect(context.request).toHaveBeenCalledTimes(2);
    let finish!: (value: unknown) => void;
    let fail!: (value: Error) => void;
    context.request.mockReturnValueOnce(new Promise((resolve) => (finish = resolve)));
    const older = view.load();
    await flushPromises();
    context.request.mockReturnValueOnce(new Promise((_, reject) => (fail = reject)));
    const newer = view.load();
    await flushPromises();
    context.request
      .mockResolvedValueOnce({ content: [result], size: 25, totalElements: 1 })
      .mockResolvedValueOnce({
        content: [amendment],
        totalElements: 1,
        counts: { REVIEWED: 3, APPROVED: 4, APPLIED: 5 },
      });
    await view.load();
    finish({ content: [], size: 25, totalElements: 0 });
    fail(new Error("stale"));
    await Promise.all([older, newer]);
    expect(context.showError).not.toHaveBeenCalled();
    expect(view.queueCounts).toEqual({ review: 0, approval: 3, application: 4, applied: 5 });
    expect(view.publishedResultPage.totalElements).toBe(1);
  });
  it("shows original/replacement evidence and scopes both queues to the selected period", async () => {
    results.push({ ...result, id: "other", studentNumber: "OTHER", academicPeriodId: "other" });
    amendments.push({
      ...amendment,
      id: "other",
      studentNumber: "OTHER",
      academicPeriodCode: "OTHER",
    });
    await render();
    expect(wrapper.text()).toContain("Permanent original");
    expect(wrapper.text()).toContain("50");
    const queue = wrapper.findAllComponents(registerStubs.EmharePaginatedTable)[1]!;
    await queue.props("loadPage")(1, 25, { "filter.status": "APPROVED" });
    expect(context.request).toHaveBeenCalledWith(expect.stringContaining("filter.status=APPROVED"));
    expect(wrapper.text()).toContain("60% · B");
    expect(wrapper.text()).toContain("80% · A");
    expect(wrapper.text()).not.toContain("OTHER");
    expect(wrapper.text()).toContain("1 current published result");
    context.selectedAcademicPeriodId.value = null;
    await flushPromises();
    expect(wrapper.text()).toContain("2 current published results");
  });
  it("searches by trimmed student number and retries failed queue reads", async () => {
    failPath = "/api/results/published-result-amendments";
    await render();
    expect(context.showError).toHaveBeenCalledWith(
      "Published result controls could not be loaded",
      "Unavailable",
    );
    expect(wrapper.text()).toContain("No current published results");
    failPath = undefined;
    await setField(wrapper, "Student number", " R260001 ");
    await clickButton(wrapper, "Search");
    expect(context.request).toHaveBeenCalledWith(
      "/api/results/published-results?studentNumber=R260001&page=0&size=25&academicPeriodId=period-current",
    );
    await wrapper.get('[data-label="Student number"] input').trigger("keyup.enter");
    expect(wrapper.text()).toContain("AMD-001");
  });
  it.each(["empty", "error"])(
    "does not open a correction without approved evidence: %s",
    async (outcome) => {
      sources = [];
      await render();
      if (outcome === "error")
        failPath = "/api/results/published-results/published/correction-sources";
      await clickButton(wrapper, "Request correction");
      expect(context.showError).toHaveBeenCalledWith(
        outcome === "error"
          ? "Correction sources could not be loaded"
          : "No approved replacement evidence",
        expect.any(String),
      );
      expect(wrapper.find('[role="dialog"]').exists()).toBe(false);
    },
  );
  it("requires a replacement and reason, then links rather than modifies the original result", async () => {
    await render();
    await clickButton(wrapper, "Request correction");
    expect(context.request).toHaveBeenCalledWith(
      "/api/results/published-results/published/correction-sources?page=0&size=1",
    );
    expect(wrapper.text()).toContain("v1 remains permanent");
    await clickButton(wrapper, "Submit correction request");
    await setField(wrapper, "Approved replacement result batch", "replacement");
    await clickButton(wrapper, "Submit correction request");
    expect(writes()).toHaveLength(0);
    await setField(wrapper, "Correction reason", "  Board-approved recalculation  ");
    await clickButton(wrapper, "Submit correction request");
    expect(writes()[0]).toEqual([
      "/api/results/published-result-amendments",
      {
        method: "POST",
        body: {
          originalPublishedResultId: "published",
          replacementModuleResultId: "replacement",
          reason: "Board-approved recalculation",
        },
      },
    ]);
    expect(context.notify).toHaveBeenCalledWith(
      expect.objectContaining({ title: "Result correction requested" }),
    );
  });
  it("preserves failed corrections and resets cancelled requests", async () => {
    await render();
    await clickButton(wrapper, "Request correction");
    await setField(wrapper, "Approved replacement result batch", "replacement");
    await setField(wrapper, "Correction reason", "Audited reason");
    failPath = "/api/results/published-result-amendments";
    await clickButton(wrapper, "Submit correction request");
    expect(context.showError).toHaveBeenCalledWith(
      "Result correction could not be requested",
      "Unavailable",
    );
    expect(wrapper.find('[role="dialog"]').exists()).toBe(true);
    await clickButton(wrapper, "Cancel");
    await clickButton(wrapper, "Request correction");
    expect(wrapper.get('[data-label="Correction reason"] input').element).toHaveProperty(
      "value",
      "",
    );
  });
  it.each([
    ["REQUESTED", "requester", "requester cannot review"],
    ["REVIEWED", "requester", "requester and reviewer cannot approve"],
    ["REVIEWED", "reviewer", "requester and reviewer cannot approve"],
    ["APPROVED", "approver", "approver cannot release"],
  ] as const)("requires %s handoff for %s", async (status, actor, message) => {
    amendments = [{ ...amendment, status }];
    profile.value = { user: { id: actor } };
    await render();
    expect(wrapper.text()).toContain(message);
    expect(wrapper.findAll("button").map((button) => button.text())).not.toContain(
      "Record independent review",
    );
    expect(wrapper.findAll("button").map((button) => button.text())).not.toContain(
      "Approve correction",
    );
    expect(wrapper.findAll("button").map((button) => button.text())).not.toContain(
      "Release corrected version",
    );
  });
  it.each([
    ["REQUESTED", "Record independent review", "review"],
    ["REVIEWED", "Approve correction", "approve"],
    ["APPROVED", "Release corrected version", "apply"],
    ["REQUESTED", "Reject", "reject"],
  ] as const)(
    "records %s %s with independent authority and optimistic version",
    async (status, button, action) => {
      amendments = [{ ...amendment, status }];
      await render();
      confirm.mockResolvedValueOnce({ isConfirmed: false });
      await clickButton(wrapper, button);
      confirm.mockResolvedValueOnce({ isConfirmed: true, value: " " });
      await clickButton(wrapper, button);
      expect(writes()).toHaveLength(0);
      const options = confirm.mock.calls[0]![0];
      expect(options.inputValidator(" ")).toBeTruthy();
      expect(options.inputValidator("Approved evidence")).toBeUndefined();
      failPath = `/api/results/published-result-amendments/amendment/${action}`;
      await clickButton(wrapper, button);
      expect(context.showError).toHaveBeenCalledWith(
        "Correction decision could not be recorded",
        "Unavailable",
      );
      failPath = undefined;
      await clickButton(wrapper, button);
      expect(writes()[1]).toEqual([
        `/api/results/published-result-amendments/amendment/${action}`,
        { method: "POST", body: { expectedVersion: 8, reason: "Board reviewed evidence" } },
      ]);
      expect(context.notify).toHaveBeenCalledWith(
        expect.objectContaining({
          title:
            action === "apply"
              ? "Corrected result version released"
              : `Correction ${action} recorded`,
        }),
      );
    },
  );
  it.each(["APPLIED", "REJECTED"] as const)(
    "retains final %s corrections without mutation controls",
    async (status) => {
      amendments = [{ ...amendment, status }];
      profile.value = null;
      await render();
      expect(wrapper.text()).toContain(status);
      expect(wrapper.findAll("button").map((button) => button.text())).not.toContain("Reject");
      expect(wrapper.text()).not.toContain("Handoff required");
    },
  );
});

it("pages unscoped results on demand and sends the selected period before paging", async () => {
  const first = { ...result, id: "outside", studentNumber: "OTHER", academicPeriodId: "other" };
  const next = { ...result, id: "current", studentNumber: "CURRENT" };
  context.request.mockImplementation(async (path: string) => {
    if (path.includes("amendments?")) return { content: [], totalElements: 0, counts: {} };
    if (path.includes("academicPeriodId=period-current"))
      return { content: [next], page: 0, size: 25, totalElements: 1, totalPages: 1 };
    const page = Number(new URL(path, "http://localhost").searchParams.get("page"));
    return { content: page ? [next] : [first], page, size: 25, totalPages: 2, totalElements: 26 };
  });
  context.selectedAcademicPeriodId.value = null;
  await render();
  expect(context.request).not.toHaveBeenCalledWith(expect.stringContaining("page=1"));
  const table = wrapper.getComponent(registerStubs.EmharePaginatedTable);
  expect(table.props("totalRecords")).toBe(26);
  expect(await table.props("loadPage")(1, 25, { sort: "moduleCode" })).toEqual({
    items: [next],
    totalElements: 26,
  });
  expect(context.request).toHaveBeenCalledWith(expect.stringContaining("sort=moduleCode"));
  context.request.mockClear();
  context.selectedAcademicPeriodId.value = "period-current";
  await flushPromises();
  expect(context.request).not.toHaveBeenCalledWith(expect.stringContaining("page=1"));
  expect(wrapper.text()).toContain("CURRENT");
  expect(wrapper.text()).not.toContain("OTHER");
  expect(table.props("totalRecords")).toBe(1);
});
