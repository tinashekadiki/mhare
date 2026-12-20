// Author: Tinashe K
import "../../../../tests/unit/support/academic-lookup";
import { compactRecordActionRoute } from "../../../../tests/unit/support/compact-record-action-route";
import { flushPromises, type VueWrapper } from "@vue/test-utils";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import Swal from "sweetalert2";
import Timetables from "../../pages/operations/exam-timetables.vue";
import {
  clickButton,
  operationalContext,
  renderOperationalPage,
  setField,
} from "../../../../tests/unit/support/operational-page";

vi.mock("sweetalert2", () => ({ default: { fire: vi.fn() } }));
const fire = vi.mocked(Swal.fire);
let context: ReturnType<typeof operationalContext>;
let wrapper: VueWrapper;
const session = {
  id: "session",
  academicPeriodId: "period-current",
  academicPeriodCode: "2026-S1",
  code: "MAIN",
  name: "Main exams",
  status: "APPROVED",
};
const run = (status: string) => ({
  id: status,
  examSessionId: "session",
  runNumber: `RUN-${status}`,
  sessionCode: "MAIN",
  sessionName: "Main exams",
  status,
  generatedAt: "2026-08-20T10:00:00Z",
  generationPolicy: { algorithm: "DETERMINISTIC" },
  candidateCount: 20,
  timetableEntryCount: 1,
  moduleCount: 1,
  conflictCount: status === "REJECTED" ? 2 : 0,
  version: 4,
  generatedByUserId: "generator",
  reviewedByUserId: status === "GENERATED" ? null : "reviewer",
  approvedByUserId: ["APPROVED", "PUBLISHED"].includes(status) ? "approver" : null,
  publishedByUserId: status === "PUBLISHED" ? "publisher" : null,
  entries: [
    {
      id: "entry",
      moduleCode: "CSC101",
      moduleName: "Programming",
      candidateCount: 20,
      slotCode: "AM",
      startsAt: "2026-09-01T08:00:00Z",
      endsAt: "2026-09-01T11:00:00Z",
      venues: [{ id: "venue", venueCode: "HALL", allocatedCapacity: 20 }],
    },
  ],
});
let runs: ReturnType<typeof run>[];
beforeEach(() => {
  vi.stubGlobal("useCompactRegisterAction", () => ({ bind: vi.fn(), bindWorkflow: vi.fn() }));
  vi.resetAllMocks();
  vi.stubGlobal("useRoute", () => ({ query: {} }));
  context = operationalContext();
  runs = ["GENERATED", "REVIEWED", "APPROVED", "PUBLISHED", "REJECTED"].map(run);
  context.request.mockImplementation(async (path: string, options?: { method?: string }) => {
    if (options?.method) return {};
    const url = new URL(path, "http://localhost");
    const status = url.searchParams.get("status");
    const id = url.searchParams.get("id");
    const term = url.searchParams.get("search")?.toLowerCase() ?? "";
    if (url.pathname === "/api/timetabling/runs/register") {
      const filtered = runs.filter(
        (run) =>
          (!id || id === run.id) &&
          (!status || status === "ALL" || run.status === status) &&
          run.runNumber.toLowerCase().includes(term),
      );
      return {
        items: filtered.map((run) => ({ ...run, entries: [] })),
        totalElements: filtered.length,
      };
    }
    if (url.pathname === "/api/timetabling/runs/summary")
      return { GENERATED: 112, REVIEWED: 5, APPROVED: 2, PUBLISHED: 10 };
    if (url.pathname.endsWith("/entries"))
      return { items: run("GENERATED").entries, totalElements: 65 };
    if (url.pathname === "/api/timetabling/lookups/approvedExamSessions")
      return { items: [session], totalElements: 1 };
    throw new Error(path);
  });
  fire.mockResolvedValue({ isConfirmed: true, value: "  Independently verified  " } as never);
});
afterEach(() => {
  wrapper?.unmount();
  vi.unstubAllGlobals();
});
async function render() {
  wrapper = await renderOperationalPage(Timetables);
  await flushPromises();
}
const transitions = [
  { label: "Review", status: "GENERATED", action: "review" },
  { label: "Approve", status: "REVIEWED", action: "approve" },
  { label: "Publish", status: "APPROVED", action: "publish" },
  { label: "Reject", status: "GENERATED", action: "reject" },
];

describe("Exam timetable governance", () => {
  it("shows current-period allocation evidence and only actions allowed by each state", async () => {
    await render();
    expect(wrapper.text()).not.toContain("RUN-FOREIGN");
    expect(context.request).toHaveBeenCalledWith(
      expect.stringContaining("academicPeriodId=period-current"),
    );
    expect(wrapper.text()).toContain("Review queue117");
    expect(wrapper.text()).not.toContain("CSC101");
    await clickButton(wrapper, "View entries");
    expect(wrapper.text()).toContain("CSC101");
    expect(wrapper.text()).toContain("HALL · 20");
    expect(wrapper.text()).toContain("reviewer reviewer");
    expect(wrapper.text()).toContain("publisher publisher");
    expect(wrapper.findAll("button").filter((button) => button.text() === "Reject")).toHaveLength(
      3,
    );
    const view = wrapper.vm as unknown as Record<string, any>;
    const result = await view.loadPage(2, 25, {
      search: "run-published",
      sort: "sessionCode",
      "filter.status": "PUBLISHED",
    });
    expect(result.items.map((r: any) => r.runNumber)).toEqual(["RUN-PUBLISHED"]);
    expect(context.request).toHaveBeenCalledWith(
      expect.stringContaining(
        "page=2&size=25&search=run-published&sort=sessionCode&filter.status=PUBLISHED",
      ),
    );
    await view.loadEntryPage(1, 25, { search: "HALL" });
    expect(context.request).toHaveBeenCalledWith(
      "/api/timetabling/runs/GENERATED/entries?page=1&size=25&search=HALL",
    );
    await clickButton(wrapper, "Hide entries");
    expect(wrapper.text()).not.toContain("CSC101");
    await wrapper.get("select").setValue("REJECTED");
    await flushPromises();
    expect(wrapper.text()).toContain("RUN-REJECTED");
    expect(wrapper.text()).not.toContain("RUN-PUBLISHED");
    context.selectedAcademicPeriodId.value = null;
    runs = [];
    await flushPromises();
    expect(wrapper.text()).toContain("No timetable runs match");
  });
  it.each(transitions)(
    "records $action with immutable identity, trimmed reason and expected version",
    async (scenario) => {
      await render();
      await clickButton(wrapper, scenario.label);
      expect(context.request).toHaveBeenCalledWith(
        `/api/timetabling/runs/${scenario.status}/${scenario.action}`,
        { method: "POST", body: { reason: "Independently verified", expectedVersion: 4 } },
      );
      const validator = (
        fire.mock.calls[0]![0] as unknown as { inputValidator: (value: string) => unknown }
      ).inputValidator;
      expect(validator(" ")).toBe("A workflow reason is required.");
      expect(validator("Evidence")).toBeUndefined();
      expect(context.notify).toHaveBeenCalled();
    },
  );
  it.each([
    { isConfirmed: false, value: "Reason" },
    { isConfirmed: true, value: "" },
    { isConfirmed: true, value: "  " },
    { isConfirmed: true },
  ])("does not advance a run without confirmation and a reason: %j", async (result) => {
    fire.mockResolvedValue(result as never);
    await render();
    await clickButton(wrapper, "Review");
    expect(context.request.mock.calls.some(([, options]) => options?.method)).toBe(false);
  });
  it("requires an approved session and explicit confirmation before generation", async () => {
    await render();
    await clickButton(wrapper, "Generate timetable");
    await clickButton(wrapper, "Generate timetable", 1);
    expect(fire).not.toHaveBeenCalled();
    expect(
      wrapper
        .get('[role="dialog"] select')
        .findAll("option")
        .map((option) => option.attributes("value")),
    ).toEqual(["", "session"]);
    await setField(wrapper, "Approved exam session", "session");
    fire.mockResolvedValueOnce({ isConfirmed: false } as never);
    await clickButton(wrapper, "Generate timetable", 1);
    expect(context.request).not.toHaveBeenCalledWith(
      "/api/timetabling/runs",
      expect.objectContaining({ method: "POST" }),
    );
    await clickButton(wrapper, "Generate timetable", 1);
    expect(context.request).toHaveBeenCalledWith("/api/timetabling/runs", {
      method: "POST",
      body: { examSessionId: "session" },
    });
    expect(wrapper.find('[role="dialog"]').exists()).toBe(false);
  });
  it.each(transitions)(
    "reports a failed $action without a success notification",
    async (scenario) => {
      await render();
      context.request.mockRejectedValueOnce(new Error("Independent actor required"));
      await clickButton(wrapper, scenario.label);
      expect(context.showError).toHaveBeenCalledWith(
        expect.stringContaining("failed"),
        "Independent actor required",
      );
      expect(context.notify).not.toHaveBeenCalled();
    },
  );
  it("keeps failed generation open for correction and supports cancellation", async () => {
    await render();
    await clickButton(wrapper, "Generate timetable");
    await setField(wrapper, "Approved exam session", "session");
    context.request.mockRejectedValueOnce(new Error("Candidate clash"));
    await clickButton(wrapper, "Generate timetable", 1);
    expect(context.showError).toHaveBeenCalledWith(
      "Timetable could not be generated",
      "Candidate clash",
    );
    expect(wrapper.find('[role="dialog"]').exists()).toBe(true);
    await clickButton(wrapper, "Cancel");
    expect(wrapper.find('[role="dialog"]').exists()).toBe(false);
  });
  it("reports load errors and recovers through Refresh", async () => {
    context.request.mockRejectedValueOnce(new Error("Unavailable"));
    await render();
    expect(context.showError).toHaveBeenCalledWith(
      "Exam timetables could not be loaded",
      "Unavailable",
    );
    await clickButton(wrapper, "Refresh");
    expect(wrapper.text()).toContain("RUN-GENERATED");
  });
});

it.each(transitions)(
  "opens the existing timetable %s control for its exact run",
  async ({ status, action }) => {
    fire.mockResolvedValue({ isConfirmed: false } as never);
    compactRecordActionRoute("exam-timetable-runs", status, undefined, action);
    await render();
    expect(fire).toHaveBeenCalledOnce();
    expect(context.request.mock.calls.some(([, options]) => options?.method)).toBe(false);
  },
);

it("discards superseded session and entry lookups, showing only current errors", async () => {
  await render();
  const view = wrapper.vm as unknown as Record<string, any>;
  let finish!: (response: unknown) => void;
  let fail!: (error: Error) => void;
  context.request.mockReturnValueOnce(new Promise((resolve) => (finish = resolve)));
  const older = view.load();
  context.request.mockReturnValueOnce(new Promise((_, reject) => (fail = reject)));
  const newer = view.load();
  await view.load();
  finish({ items: [], totalElements: 0 });
  fail(new Error("Earlier period"));
  await Promise.all([older, newer]);
  expect(view.totalRecords).toBe(5);
  expect(view.loading).toBe(false);
  context.request.mockReturnValueOnce(new Promise((resolve) => (finish = resolve)));
  const generated = view.toggleEntries("GENERATED");
  context.request.mockReturnValueOnce(new Promise((_, reject) => (fail = reject)));
  const approved = view.toggleEntries("APPROVED");
  await view.toggleEntries("REVIEWED");
  finish({ items: [], totalElements: 0 });
  fail(new Error("Previous timetable"));
  await Promise.all([generated, approved]);
  expect(view.entryTotal).toBe(65);
  expect(context.showError).not.toHaveBeenCalled();
  context.request.mockRejectedValueOnce(new Error("Unavailable"));
  await view.toggleEntries("APPROVED");
  expect(context.showError).toHaveBeenCalledWith(
    "Timetable entries could not be loaded",
    "Unavailable",
  );
  expect(view.expandedRunId).toBe("");
});
it("reports a rejected direct run lookup without opening an action", async () => {
  compactRecordActionRoute("exam-timetable-runs", "GENERATED", undefined, "review");
  context.request.mockRejectedValueOnce(new Error("Run unavailable"));
  await render();
  expect(context.showError).toHaveBeenCalledWith(
    "Timetable run could not be opened",
    "Run unavailable",
  );
  expect(fire).not.toHaveBeenCalled();
});
it("ignores a stale direct run after route selection is cleared", async () => {
  const route = compactRecordActionRoute("exam-timetable-runs", "GENERATED", undefined, "review");
  let finish!: (response: unknown) => void;
  context.request.mockReturnValueOnce(new Promise((resolve) => (finish = resolve)));
  await render();
  route.query.recordId = null;
  await flushPromises();
  finish({ items: [run("GENERATED")], totalElements: 1 });
  await flushPromises();
  expect((wrapper.vm as unknown as Record<string, any>).linkedRun).toEqual([]);
  expect(fire).not.toHaveBeenCalled();
});
