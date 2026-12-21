import { notifyTasksChanged } from "@emhare/portal-shell/utils/task-events";
vi.mock("@emhare/portal-shell/utils/task-events", () => ({ notifyTasksChanged: vi.fn() }));
import { assessmentFixtures } from "../../../../tests/unit/support/assessment-register";
// Author: Tinashe K
import { flushPromises, type VueWrapper } from "@vue/test-utils";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import CapturePage from "../../pages/operations/assessment-capture.vue";
import {
  clickButton,
  operationalContext,
  operationalStubs,
  renderOperationalPage,
  setField,
} from "../../../../tests/unit/support/operational-page";

const { fire } = vi.hoisted(() => ({ fire: vi.fn() }));
vi.mock("sweetalert2", () => ({ default: { fire } }));
let context: ReturnType<typeof operationalContext>;
let wrapper: VueWrapper;
let roster: any[];
const component = {
  id: "component",
  code: "TEST",
  name: "Test",
  weightPercent: 40,
  maximumMark: 100,
  captureOpensAt: "2026-08-01T00:00:00Z",
  captureClosesAt: "2026-12-01T00:00:00Z",
};
const offering = {
  id: "offering",
  moduleCode: "CSC101",
  moduleName: "Computing",
  academicPeriodId: "period-current",
  academicPeriodCode: "2026-S1",
  schemes: [
    { status: "DRAFT", components: [] },
    { status: "APPROVED", components: [component] },
  ],
};
const calculation = {
  id: "calculation",
  offeringId: "offering",
  status: "COMPLETED",
  initiatedAt: "2026-08-30T00:00:00Z",
  completeResultCount: 1,
  incompleteResultCount: 1,
  outcomes: [
    { rosterEntryId: "one", studentNumber: "R0001", complete: true, weightedTotal: 75 },
    {
      rosterEntryId: "two",
      studentNumber: "R0002",
      complete: false,
      missingComponentCodes: "EXAM",
    },
  ],
};

beforeEach(() => {
  vi.resetAllMocks();
  context = operationalContext();
  roster = [
    {
      rosterEntryId: "one",
      studentNumber: "R0001",
      status: "CAPTURED",
      score: 70,
      markId: "mark-one",
      markVersion: 4,
      revisionNumber: 1,
    },
    {
      rosterEntryId: "two",
      studentNumber: "R0002",
      status: "SUBMITTED",
      score: 60,
      markId: "mark-two",
      markVersion: 2,
      revisionNumber: 2,
    },
    {
      rosterEntryId: "three",
      studentNumber: "R0003",
      status: null,
      score: null,
      markId: null,
      markVersion: 0,
    },
  ];
  context.request.mockImplementation(async (path: string) => {
    if (path.endsWith("/offerings"))
      return [
        offering,
        { ...offering, id: "other-period", academicPeriodId: "other" },
        { ...offering, id: "unapproved", schemes: [] },
      ];
    if (path.endsWith("/roster")) return roster;
    if (path.includes("/calculation-jobs?")) return { items: [], totalElements: 0 };
    if (path.includes("/outcomes?")) return { items: calculation.outcomes, totalElements: 26 };
    if (path.endsWith("/calculation-jobs/calculation")) return calculation;
    if (path.endsWith("/calculation-jobs")) return calculation;
    return {};
  });
  fire.mockResolvedValue({ isConfirmed: true, value: " Evidence corrected " });
  assessmentFixtures(context.request);
});
afterEach(() => {
  wrapper?.unmount();
  vi.unstubAllGlobals();
});

async function openCapture() {
  wrapper = await renderOperationalPage(CapturePage);
  await setField(wrapper, "Module offering", "offering");
  await setField(wrapper, "Assessment component", "component");
}

describe("assessment capture workspace", () => {
  it("offers only approved schemes in the selected period and resets selection when scope changes", async () => {
    await openCapture();
    expect(
      wrapper
        .findAll("select")[0]!
        .findAll("option")
        .map((option) => option.attributes("value")),
    ).toEqual(["", "offering"]);
    expect(wrapper.text()).toContain("Capture window:");
    expect(wrapper.text()).toContain("NOT CAPTURED");
    expect(wrapper.findAll("tbody input")[1]!.attributes("disabled")).toBeDefined();
    context.selectedAcademicPeriodId.value = "other";
    await flushPromises();
    expect(wrapper.find("tbody").exists()).toBe(false);
    expect(
      context.request.mock.calls.filter(([path]) => path.includes("lookups/approvedOfferings?")),
    ).toHaveLength(2);
  });

  it("searches the roster through the server and clears searches without losing the register", async () => {
    await openCapture();
    const input = wrapper.get('input[placeholder="Search roster"]');
    await input.setValue("R0002");
    await vi.waitFor(() =>
      expect(context.request).toHaveBeenCalledWith(expect.stringContaining("search=R0002")),
    );
    await input.setValue("");
    await vi.waitFor(() =>
      expect(context.request).toHaveBeenLastCalledWith(
        expect.stringMatching(/registers\/roster\?page=0&size=25&parentId=component/),
      ),
    );
  });

  it("saves only editable entered marks with optimistic versions and refreshes their state", async () => {
    await openCapture();
    await wrapper.findAll("tbody input")[0]!.setValue("72");
    await wrapper.findAll("tbody input")[2]!.setValue("0");
    await clickButton(wrapper, "Save captured marks");
    expect(context.request).toHaveBeenCalledWith(
      "/api/assessment-results/components/component/marks",
      {
        method: "POST",
        body: {
          captureMethod: "MANUAL",
          marks: [
            { rosterEntryId: "one", score: 72, expectedVersion: 4 },
            { rosterEntryId: "three", score: 0, expectedVersion: 0 },
          ],
        },
      },
    );
    expect(context.notify).toHaveBeenCalledWith(
      expect.objectContaining({ description: "2 marks remain editable until submission." }),
    );
  });

  it("handles one editable mark and refuses empty capture submissions", async () => {
    await openCapture();
    await clickButton(wrapper, "Save captured marks");
    expect(context.notify).toHaveBeenCalledWith(
      expect.objectContaining({ description: "1 mark remain editable until submission." }),
    );
    roster = [];
    await setField(wrapper, "Assessment component", "");
    await setField(wrapper, "Assessment component", "component");
    expect(wrapper.text()).toContain("No eligible students");
    await clickButton(wrapper, "Save captured marks");
    expect(context.showError).toHaveBeenCalledWith("No marks to save", expect.any(String));
  });

  it.each([true, false])(
    "requires confirmation before locking a mark: confirmed=%s",
    async (confirmed) => {
      await openCapture();
      fire.mockResolvedValue({ isConfirmed: confirmed });
      await clickButton(wrapper, "Submit");
      expect(
        context.request.mock.calls.some(([path]) => path.includes("/submit?expectedVersion=4")),
      ).toBe(confirmed);
      expect(
        wrapper
          .findAll("button")
          .find((button) => button.text() === "Submit")
          ?.attributes("aria-busy"),
      ).toBe("false");
    },
  );

  it("requires a persisted mark before submission or amendment", async () => {
    roster[0].markId = null;
    roster[1].markId = null;
    await openCapture();
    await clickButton(wrapper, "Submit");
    await clickButton(wrapper, "Request amendment");
    expect(fire).not.toHaveBeenCalled();
  });

  it("requests an amendment with a bounded score and trimmed supporting reason", async () => {
    await openCapture();
    fire
      .mockResolvedValueOnce({ isConfirmed: true, value: "65" })
      .mockResolvedValueOnce({ isConfirmed: true, value: " Corrected source sheet " });
    await clickButton(wrapper, "Request amendment");
    const scoreValidator = fire.mock.calls[0]![0].inputValidator;
    for (const value of ["", "-1", "101"]) expect(scoreValidator(value)).toContain("within");
    for (const value of ["0", "100"]) expect(scoreValidator(value)).toBeUndefined();
    const reasonValidator = fire.mock.calls[1]![0].inputValidator;
    expect(reasonValidator(" ")).toContain("required");
    expect(reasonValidator("Evidence")).toBeUndefined();
    expect(context.request).toHaveBeenCalledWith(
      "/api/assessment-results/marks/mark-two/amendments",
      { method: "POST", body: { proposedScore: 65, reason: "Corrected source sheet" } },
    );
  });

  it.each(["score-cancel", "reason-cancel", "reason-empty", "reason-missing"])(
    "does not mutate after %s",
    async (mode) => {
      await openCapture();
      fire
        .mockResolvedValueOnce({ isConfirmed: mode !== "score-cancel", value: "65" })
        .mockResolvedValueOnce({
          isConfirmed: mode !== "reason-cancel",
          value: mode === "reason-missing" ? undefined : " ",
        });
      await clickButton(wrapper, "Request amendment");
      expect(context.request.mock.calls.some(([path]) => path.endsWith("/amendments"))).toBe(false);
    },
  );

  it("reopens the linked run rather than the latest for that offering", async () => {
    vi.stubGlobal("useRoute", () => ({ query: { job: "calculation", offeringId: "offering" } }));
    wrapper = await renderOperationalPage(CapturePage);
    expect(wrapper.text()).toContain("75%");
    expect(context.request).toHaveBeenCalledWith(
      expect.stringMatching(/calculation-jobs\/calculation$/),
    );
    expect(context.request).not.toHaveBeenCalledWith(expect.stringContaining("calculation-jobs?"));
    expect(context.request.mock.calls.some(([, options]) => options?.method === "POST")).toBe(
      false,
    );
    expect(context.notify).not.toHaveBeenCalled();
  });
  it("supports an explicit retry after opening a failed calculation in Tasks", async () => {
    vi.stubGlobal("useRoute", () => ({ query: { job: "calculation", offeringId: "offering" } }));
    const original = context.request.getMockImplementation()!;
    context.request.mockImplementation(async (path: string, options?: any) =>
      path.endsWith("/calculation-jobs/calculation")
        ? { ...calculation, status: "FAILED" }
        : original(path, options),
    );
    wrapper = await renderOperationalPage(CapturePage);
    expect(wrapper.text()).toContain("No results were committed");
    await clickButton(wrapper, "Retry");
    expect(context.request).toHaveBeenCalledWith(
      expect.stringContaining("/offerings/offering/calculation-jobs"),
      { method: "POST" },
    );
    expect(wrapper.text()).toContain("75%");
  });
  it("refuses to show run evidence from an unrelated offering", async () => {
    vi.stubGlobal("useRoute", () => ({ query: { job: "calculation", offeringId: "different" } }));
    wrapper = await renderOperationalPage(CapturePage);
    expect(wrapper.text()).toContain("Could not retrieve");
    expect(context.request).not.toHaveBeenCalledWith(expect.stringContaining("/outcomes?"));
  });
  it("polls background calculations and fetches results from a separate paged register", async () => {
    await openCapture();
    vi.useFakeTimers();
    try {
      context.request.mockResolvedValueOnce({ ...calculation, status: "RUNNING", outcomes: [] });
      await clickButton(wrapper, "Run aggregate calculation");
      expect(notifyTasksChanged).toHaveBeenCalledOnce();
      expect(wrapper.text()).not.toContain("75%");
      await vi.advanceTimersByTimeAsync(2000);
      await flushPromises();
      expect(notifyTasksChanged).toHaveBeenCalledTimes(2);
      expect(wrapper.text()).toContain("75%");
      expect(context.request).toHaveBeenCalledWith(
        expect.stringContaining("/calculation-jobs/calculation/outcomes?page=0&size=25"),
      );
      await wrapper
        .findAllComponents(operationalStubs.EmharePaginatedTable)
        .at(-1)!
        .props("loadPage")(1, 25, {});
      await vi.advanceTimersByTimeAsync(400);
      expect(context.request).toHaveBeenCalledWith(expect.stringContaining("/outcomes?page=1"));
    } finally {
      vi.useRealTimers();
    }
  });

  it("stops status polling after leaving the offering", async () => {
    await openCapture();
    vi.useFakeTimers();
    try {
      context.request.mockResolvedValueOnce({ ...calculation, status: "RUNNING", outcomes: [] });
      await clickButton(wrapper, "Run aggregate calculation");
      context.selectedAcademicPeriodId.value = "other";
      await vi.advanceTimersByTimeAsync(2000);
      expect(context.request).not.toHaveBeenCalledWith(
        expect.stringMatching(/calculation-jobs\/calculation$/),
      );
    } finally {
      vi.useRealTimers();
    }
  });

  it("reopens completed evidence from history without reporting a new completion", async () => {
    wrapper = await renderOperationalPage(CapturePage);
    context.request.mockResolvedValueOnce({ items: [calculation], totalElements: 1 });
    await setField(wrapper, "Module offering", "offering");
    expect(context.request).toHaveBeenCalledWith(
      expect.stringContaining("calculation-jobs?page=0&size=1&offeringId=offering"),
    );
    expect(wrapper.text()).toContain("Missing EXAM");
    expect(context.notify).not.toHaveBeenCalled();
    expect(context.request.mock.calls.some(([, options]) => options?.method === "POST")).toBe(
      false,
    );
  });

  it.each(["submission", "outcomes"] as const)(
    "ignores stale %s responses and errors after switching periods",
    async (stage) => {
      for (const fail of [false, true]) {
        context.selectedAcademicPeriodId.value = "period-current";
        await openCapture();
        let finish!: () => void;
        const pending = new Promise((resolve, reject) => {
          finish = () =>
            fail
              ? reject(new Error("old offering"))
              : resolve(
                  stage === "submission"
                    ? calculation
                    : { items: calculation.outcomes, totalElements: 2 },
                );
        });
        if (stage === "outcomes") context.request.mockResolvedValueOnce(calculation);
        context.request.mockReturnValueOnce(pending);
        await clickButton(wrapper, "Run aggregate calculation");
        expect(context.request.mock.calls.at(-1)![0]).toContain(
          stage === "outcomes" ? "/outcomes?" : "/offerings/offering/calculation-jobs",
        );
        context.selectedAcademicPeriodId.value = "other";
        await flushPromises();
        finish();
        await flushPromises();
        expect(wrapper.text()).not.toContain("Calculation evidence");
        expect(wrapper.text()).not.toContain("Could not retrieve");
        expect(context.showError).not.toHaveBeenCalled();
        expect(context.notify).not.toHaveBeenCalled();
        wrapper.unmount();
      }
    },
  );

  it("retries a failed run and dismisses status while keeping the evidence", async () => {
    await openCapture();
    context.request.mockResolvedValueOnce({ ...calculation, status: "FAILED" });
    await clickButton(wrapper, "Run aggregate calculation");
    expect(wrapper.text()).toContain("No results were committed");
    await clickButton(wrapper, "Retry");
    expect(wrapper.text()).toContain("75%");
    await wrapper.get('button[aria-label="Dismiss"]').trigger("click");
    expect(wrapper.text()).not.toContain("Calculating results");
    expect(wrapper.text()).toContain("75%");
  });
  it("retries failed evidence reads without submitting another calculation", async () => {
    await openCapture();
    context.request.mockResolvedValueOnce(calculation).mockRejectedValueOnce(new Error("Offline"));
    await clickButton(wrapper, "Run aggregate calculation");
    expect(wrapper.text()).toContain("Could not retrieve");
    await clickButton(wrapper, "Retry");
    expect(wrapper.text()).toContain("75%");
    expect(
      context.request.mock.calls.filter(([, options]) => options?.method === "POST"),
    ).toHaveLength(1);
  });
  it("guides old backend users to refresh before retrying", async () => {
    await openCapture();
    context.request.mockRejectedValueOnce({ statusCode: 404 });
    await clickButton(wrapper, "Run aggregate calculation");
    expect(context.showError).toHaveBeenCalledWith(
      "Aggregate calculation could not run",
      expect.stringContaining("Refresh"),
    );
  });
  it.each([0, 1])(
    "shows immutable calculation evidence and warns for %s incomplete results",
    async (incomplete) => {
      await openCapture();
      context.request.mockResolvedValueOnce({ ...calculation, incompleteResultCount: incomplete });
      await clickButton(wrapper, "Run aggregate calculation");
      expect(wrapper.text()).toContain("75%");
      expect(wrapper.text()).toContain("Missing EXAM");
      expect(context.notify).toHaveBeenCalledWith(
        expect.objectContaining({ color: incomplete ? "warning" : "success" }),
      );
    },
  );

  it.each([
    ["Save captured marks", "Marks could not be saved"],
    ["Submit", "Mark could not be submitted"],
    ["Request amendment", "Amendment request could not be recorded"],
    ["Run aggregate calculation", "Aggregate calculation could not run"],
  ])("surfaces API failures for %s without success notification", async (button, title) => {
    await openCapture();
    context.request.mockRejectedValueOnce(new Error("Service unavailable"));
    await clickButton(wrapper, button);
    expect(context.showError).toHaveBeenCalledWith(title, "Service unavailable");
    expect(context.notify).not.toHaveBeenCalled();
  });

  it("reports roster loading failures and supports refresh", async () => {
    wrapper = await renderOperationalPage(CapturePage);
    await clickButton(wrapper, "Refresh");
    await setField(wrapper, "Module offering", "offering");
    context.request.mockRejectedValueOnce(new Error("Roster offline"));
    await setField(wrapper, "Assessment component", "component");
    expect(context.showError).toHaveBeenCalledWith(
      "Mark capture roster could not be loaded",
      "Roster offline",
    );
  });
});

it("preserves unsaved marks while paging and sends filters to the database after a reset", async () => {
  await openCapture();
  const table = wrapper.getComponent(operationalStubs.EmharePaginatedTable);
  const query = {
    sort: [{ key: "score", direction: "desc" }],
    filters: [{ key: "studentNumber", value: "R00" }],
  };
  table.vm.$emit("update:page", 3);
  await vi.waitFor(() =>
    expect(context.request).toHaveBeenLastCalledWith(expect.stringContaining("page=2&size=25")),
  );
  table.vm.$emit("update:pageSize", 50);
  await vi.waitFor(() =>
    expect(context.request).toHaveBeenLastCalledWith(expect.stringContaining("page=0&size=50")),
  );
  table.vm.$emit("update:columnsQuery", query);
  await vi.waitFor(() =>
    expect(context.request).toHaveBeenLastCalledWith(
      expect.stringContaining("sort=score&direction=desc&filter.studentNumber=R00"),
    ),
  );
  const calls = context.request.mock.calls.length;
  const mark = wrapper.findAll("tbody input")[0]!;
  await mark.setValue("72");
  table.vm.$emit("update:page", 4);
  table.vm.$emit("update:pageSize", 100);
  table.vm.$emit("update:columnsQuery", {});
  await flushPromises();
  expect(wrapper.text()).toContain("Save the marks on this page");
  expect(context.request).toHaveBeenCalledTimes(calls);
  expect(table.attributes("page")).toBe("1");
  expect(table.attributes("page-size")).toBe("50");
});

it.each([true, false])(
  "ignores a stale roster when changing the selected period, failure=%s",
  async (failed) => {
    await openCapture();
    const pending = Promise.withResolvers<any>();
    context.request.mockReturnValueOnce(pending.promise);
    wrapper.getComponent(operationalStubs.EmharePaginatedTable).vm.$emit("update:page", 2);
    await vi.waitFor(() =>
      expect(context.request).toHaveBeenLastCalledWith(expect.stringContaining("page=1&size=25")),
    );
    context.selectedAcademicPeriodId.value = null;
    await flushPromises();
    if (failed) pending.reject(new Error("Old service response"));
    else pending.resolve({ items: roster, totalElements: 3 });
    await flushPromises();
    expect(context.showError).not.toHaveBeenCalled();
    expect(wrapper.find("tbody").exists()).toBe(false);
  },
);

it("does not overwrite an edit started while the search delay was running", async () => {
  await openCapture();
  const calls = context.request.mock.calls.length;
  const input = wrapper.get('input[placeholder="Search roster"]');
  await input.setValue("R0001");
  await wrapper.findAll("tbody input")[0]!.setValue("84");
  await new Promise((resolve) => setTimeout(resolve, 300));
  expect(context.request).toHaveBeenCalledTimes(calls);
  expect(wrapper.text()).toContain("Save the marks on this page");
});
