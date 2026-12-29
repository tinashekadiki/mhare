// Author: Tinashe K
import { interactiveTableStubs } from "../../../../tests/unit/support/operational-page";
import { mount, flushPromises } from "@vue/test-utils";
import { defineComponent, ref } from "vue";
import { it, expect, vi } from "vitest";
import WorkList from "../../pages/operations/admissions/index.vue";
import {
  operationalContext,
  operationalStubs,
} from "../../../../tests/unit/support/operational-page";

const move = defineComponent({
  props: ["cases"],
  emits: ["saved"],
  template:
    '<button @click="$emit(\'saved\')">Move {{cases.map(row=>row.applicationNumber).join(",")}}</button>',
});
it.each([true, false])(
  "shows selected cases only to a move officer, granted %s",
  async (allowed) => {
    const api = operationalContext();
    vi.stubGlobal("useRoute", () => ({ query: {} }));
    vi.stubGlobal("useEmhareAuth", () => ({
      hasPermission: (code: string) => code === "ADMISSIONS_INTAKE_MOVE" && allowed,
    }));
    vi.stubGlobal("useAcademicPeriodContext", () => ({
      ensureAcademicPeriods: vi.fn(),
      selectedAcademicPeriodId: ref(null),
      selectedAcademicYearId: ref(null),
    }));
    const cases = ["A1", "A2"].map((applicationNumber) => ({
      applicationNumber,
      applicationId: applicationNumber,
      intakeId: "intake",
      stage: "VERIFICATION",
      outcome: "SUBMITTED",
      paymentState: "PAID",
      blockers: applicationNumber === "A1" ? ["Payment required"] : [],
      lastActivityAt: "2027-02-01T00:00:00Z",
    }));
    const data = (content: typeof cases) => ({
      content,
      totalElements: content.length,
      totalPages: 1,
    });
    api.request.mockResolvedValue(data(cases));
    const wrapper = mount(WorkList, {
      global: { stubs: { ...operationalStubs, EmhareIntakeMove: move } },
    });
    try {
      await flushPromises();
      const boxes = wrapper.findAll('input[type="checkbox"]');
      expect(boxes).toHaveLength(allowed ? 2 : 0);
      if (allowed) {
        await boxes[0]!.setValue(true);
        await boxes[1]!.setValue(true);
        const panel = wrapper.getComponent(move);
        expect(panel.props("cases")).toEqual(cases);
        api.request.mockResolvedValue(data([cases[1]!]));
        panel.vm.$emit("saved");
        await flushPromises();
        expect(panel.props("cases")).toEqual([cases[1]]);
      } else expect(wrapper.findComponent(move).exists()).toBe(false);
    } finally {
      wrapper.unmount();
      vi.unstubAllGlobals();
    }
  },
);

it("combines headers with the page year filter, pages and ignores superseded responses", async () => {
  const api = operationalContext();
  vi.stubGlobal("useRoute", () => ({ query: { stage: "verification" } }));
  vi.stubGlobal("useEmhareAuth", () => ({ hasPermission: () => false }));
  vi.stubGlobal("useAcademicPeriodContext", () => ({
    ensureAcademicPeriods: vi.fn(),
    selectedAcademicPeriodId: ref(null),
    selectedAcademicYearId: ref("year"),
  }));
  const data = { content: [], totalElements: 51, totalPages: 3 };
  api.request.mockResolvedValue(data);
  const wrapper = mount(WorkList, {
    global: { stubs: { ...operationalStubs, ...interactiveTableStubs } },
  });
  try {
    await flushPromises();
    const vm = wrapper.vm as unknown as { page: number; load: () => Promise<void>; total: number };
    (wrapper.vm as any).academicYearId = "year";
    vm.page = 1;
    await vm.load();
    await wrapper.get('[aria-label="Filter Programme"]').trigger("click");
    await wrapper.get('input[aria-label="Filter Programme"]').setValue("M & E");
    await flushPromises();
    expect(vm.page).toBe(0);
    let finish!: (value: unknown) => void;
    api.request.mockReturnValueOnce(
      new Promise((resolve) => {
        finish = resolve;
      }),
    );
    await wrapper.get('[aria-label="Sort by Points"]').trigger("click");
    await wrapper.get('[aria-label="Sort by Points"]').trigger("click");
    await flushPromises();
    finish({ ...data, totalElements: 1 });
    await flushPromises();
    expect(vm.total).toBe(51);
    vm.page = 1;
    await vm.load();
    const query = new URL(api.request.mock.calls.at(-1)![0], "https://example.test").searchParams;
    expect(Object.fromEntries(query)).toMatchObject({
      sort: "points",
      direction: "desc",
      "filter.programmeName": "M & E",
      page: "1",
      academicYearId: "year",
      stage: "VERIFICATION",
    });
    await wrapper.get('[aria-label="Resize Points"]').trigger("keydown.right");
    expect(wrapper.get('[aria-label="Resize Points"]').attributes("aria-valuenow")).toBe("176");
    api.request.mockRejectedValueOnce(new Error("stale"));
    await Promise.all([vm.load(), vm.load()]);
    expect(vm.total).toBe(51);
    api.request.mockRejectedValueOnce(new Error("failed"));
    await vm.load();
    expect(vm.total).toBe(0);
  } finally {
    wrapper.unmount();
    vi.unstubAllGlobals();
  }
});

it("queues offer bundles only once and makes errors recoverable", async () => {
  const api = operationalContext();
  vi.stubGlobal("useAcademicPeriodContext", () => ({
    ensureAcademicPeriods: vi.fn(),
    selectedAcademicPeriodId: ref(null),
    selectedAcademicYearId: ref(null),
  }));
  vi.stubGlobal("useRoute", () => ({ query: {} }));
  vi.stubGlobal("useEmhareAuth", () => ({ hasPermission: () => true }));
  api.request.mockResolvedValue({ content: [], totalElements: 0 });
  const wrapper = mount(WorkList, {
    global: { stubs: { ...operationalStubs, EmhareRemoteSelect: true } },
  });
  try {
    await flushPromises();
    const vm = wrapper.vm as unknown as {
      printOpen: boolean;
      printCount: number | null;
      printIntakeId: string;
      printProgrammeId: string;
      exportLetters: (format: string) => Promise<void>;
    };
    vm.printOpen = true;
    api.request.mockClear();
    await vm.exportLetters("ZIP");
    vm.printIntakeId = "a";
    vm.printProgrammeId = "b";
    vm.printCount = 4;
    await Promise.all([vm.exportLetters("ZIP"), vm.exportLetters("ZIP")]);
    expect(
      api.request.mock.calls.filter(([path]) => path.includes("/offer-letters/jobs")),
    ).toHaveLength(1);
    expect(api.request).toHaveBeenCalledWith(
      "/api/documents/offer-letters/jobs?intakeId=a&programmeId=b&format=ZIP",
      { method: "POST", retry: 0 },
    );
    expect(vm.printOpen).toBe(false);
    expect(api.notify).toHaveBeenCalledOnce();
    vm.printOpen = true;
    api.request.mockRejectedValueOnce(new Error("unavailable"));
    await vm.exportLetters("MERGED_PDF");
    expect(vm.printOpen).toBe(true);
    expect(api.notify).toHaveBeenLastCalledWith(expect.objectContaining({ color: "error" }));
  } finally {
    wrapper.unmount();
    vi.unstubAllGlobals();
  }
});

it("starts across years, resets paging on a local year change and allows clearing it", async () => {
  const api = operationalContext();
  vi.stubGlobal("useRoute", () => ({ query: {} }));
  vi.stubGlobal("useEmhareAuth", () => ({ hasPermission: () => false }));
  const period = vi.fn(() => ({
    selectedAcademicPeriodId: ref("stored"),
    selectedAcademicYearId: ref("old"),
    ensureAcademicPeriods: vi.fn(),
  }));
  vi.stubGlobal("useAcademicPeriodContext", period);
  api.request.mockResolvedValue({ content: [], totalElements: 0 });
  const wrapper = mount(WorkList, {
    global: { stubs: { ...operationalStubs, EmhareRemoteSelect: operationalStubs.UInput } },
  });
  try {
    await flushPromises();
    expect(period).not.toHaveBeenCalled();
    const lastQuery = () =>
      new URL(api.request.mock.calls.at(-1)![0], "https://example.test").searchParams;
    expect(lastQuery().has("academicYearId")).toBe(false);
    (wrapper.vm as any).page = 3;
    await wrapper.get('[aria-label="Academic year"]').setValue("year-two");
    await flushPromises();
    expect(lastQuery().get("academicYearId")).toBe("year-two");
    expect(lastQuery().get("page")).toBe("0");
    await wrapper.get('[aria-label="Academic year"]').setValue("ALL");
    expect(lastQuery().has("academicYearId")).toBe(false);
  } finally {
    wrapper.unmount();
    vi.unstubAllGlobals();
  }
});
