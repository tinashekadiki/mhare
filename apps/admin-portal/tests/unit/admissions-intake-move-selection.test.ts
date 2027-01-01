// Author: Tinashe K
import { interactiveTableStubs } from "../../../../tests/unit/support/operational-page";
import { mount, flushPromises } from "@vue/test-utils";
import { defineComponent, ref } from "vue";
import { it, expect, vi } from "vitest";
import ApplicationsPage from "../../pages/operations/admissions/index.vue";
import WorkList from "@emhare/portal-shell/components/domain/admissions/EmhareAdmissionsWorkItems.vue";
import {
  clickButton,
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

it("combines headers with the intake filter, pages and ignores superseded responses", async () => {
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
    (wrapper.vm as any).intakeId = "february-2027";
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
      intakeId: "february-2027",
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
      previewPrintCount: () => Promise<void>;
      exportLetters: (format: string) => Promise<void>;
    };
    await clickButton(wrapper, "Print offer letters");
    api.request.mockClear();
    await vm.exportLetters("ZIP");
    await vm.previewPrintCount();
    expect(api.request).not.toHaveBeenCalled();
    const choices = wrapper.findAllComponents({ name: "EmhareRemoteSelect" });
    const setChoice = (label: string, value: string) =>
      choices
        .find((field) => field.attributes("aria-label") === label)!
        .vm.$emit("update:modelValue", value);
    setChoice("Intake", "a");
    await vm.previewPrintCount();
    expect(api.request).not.toHaveBeenCalled();
    setChoice("Programme", "b");
    api.request.mockResolvedValueOnce({ count: 1 });
    await flushPromises();
    await clickButton(wrapper, "Preview count");
    expect(vm.printCount).toBe(1);
    setChoice("Intake", "c");
    expect(vm.printCount).toBeNull();
    expect(vm.printProgrammeId).toBe("");
    setChoice("Intake", "a");
    setChoice("Programme", "b");
    api.request.mockResolvedValueOnce({ count: 4 });
    await vm.previewPrintCount();
    expect(vm.printCount).toBe(4);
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
    await flushPromises();
    await clickButton(wrapper, "Merged PDF");
    expect(vm.printOpen).toBe(true);
    expect(api.notify).toHaveBeenLastCalledWith(expect.objectContaining({ color: "error" }));
  } finally {
    wrapper.unmount();
    vi.unstubAllGlobals();
  }
});

it("starts across intakes, resets paging on an intake change and allows clearing it", async () => {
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
    expect(lastQuery().has("intakeId")).toBe(false);
    (wrapper.vm as any).page = 3;
    await wrapper.get('[aria-label="Filter by intake"]').setValue("august-2027");
    await flushPromises();
    expect(lastQuery().has("academicYearId")).toBe(false);
    expect(lastQuery().get("intakeId")).toBe("august-2027");
    expect(lastQuery().get("page")).toBe("0");
    await wrapper.get('[aria-label="Filter by intake"]').setValue("ALL");
    expect(lastQuery().has("intakeId")).toBe(false);
  } finally {
    wrapper.unmount();
    vi.unstubAllGlobals();
  }
});

it("expands and collapses programmes independently for each application", async () => {
  const api = operationalContext();
  vi.stubGlobal("useRoute", () => ({ query: {} }));
  vi.stubGlobal("useEmhareAuth", () => ({ hasPermission: () => true }));
  api.request.mockResolvedValue({
    content: ["ONE", "TWO", "SINGLE"].map((id) => ({
      applicationId: id,
      applicationNumber: "APP-" + id,
      selectionChoices: (id === "SINGLE" ? [1] : [1, 2, 3]).map((rank) => ({
        choiceRank: rank,
        programmeCode: id + rank,
        programmeName: "Programme " + rank,
      })),
      paymentState: "PAID",
      stage: "ACADEMIC_REVIEW",
      outcome: "UNDER_ACADEMIC_REVIEW",
      blockers: [],
    })),
    totalElements: 3,
  });
  const wrapper = mount(WorkList, {
    props: { selection: true },
    global: { stubs: { ...operationalStubs, EmhareRemoteSelect: true, EmhareInfoTip: true } },
  });
  try {
    await flushPromises();
    expect(wrapper.text()).toContain("ONE1");
    expect(wrapper.text()).toContain("TWO1");
    expect(wrapper.text()).toContain("SINGLE1");
    expect(wrapper.text()).not.toContain("ONE2");
    expect(wrapper.find('[aria-label="Show all choices for APP-SINGLE"]').exists()).toBe(false);
    const first = wrapper.get('[aria-label="Show all choices for APP-ONE"]');
    const second = wrapper.get('[aria-label="Show all choices for APP-TWO"]');
    expect(first.attributes("aria-expanded")).toBe("false");
    expect(first.attributes("icon")).toBe("i-lucide-plus");
    const requests = api.request.mock.calls.length;
    await first.trigger("click");
    expect(first.attributes("aria-expanded")).toBe("true");
    expect(first.attributes("icon")).toBe("i-lucide-minus");
    expect(wrapper.text()).toContain("ONE2");
    expect(wrapper.text()).toContain("ONE3");
    expect(wrapper.text()).not.toContain("TWO2");
    await second.trigger("click");
    expect(wrapper.text()).toContain("ONE3");
    await wrapper.get('[aria-label="Collapse choices for APP-ONE"]').trigger("click");
    expect(wrapper.text()).not.toContain("ONE2");
    expect(wrapper.text()).toContain("TWO3");
    expect(api.request.mock.calls.length).toBe(requests);
    await (wrapper.vm as any).load();
    expect(wrapper.text()).not.toContain("TWO3");
  } finally {
    wrapper.unmount();
    vi.unstubAllGlobals();
  }
});

it("limits faculty selection to the current branch and exports the same filters across pages", async () => {
  const api = operationalContext();
  vi.stubGlobal("useRoute", () => ({ query: {} }));
  vi.stubGlobal("useEmhareAuth", () => ({
    hasPermission: (code: string) => code === "ADMISSIONS_ACADEMIC_UNIT_RECOMMEND",
  }));
  api.request.mockResolvedValue({
    content: [
      {
        applicationId: "case",
        applicationNumber: "APP",
        applicantNumber: "A793526",
        choiceRank: 2,
        selectionChoices: [
          { choiceRank: 2, programmeCode: "BEDHSMPA", programmeName: "Physics" },
          { choiceRank: 3, programmeCode: "BEDMWK", programmeName: "Metal Technology" },
        ],
        paymentState: "PAID",
        stage: "ACADEMIC_REVIEW",
        outcome: "UNDER_ACADEMIC_REVIEW",
        blockers: [],
      },
    ],
    totalElements: 72,
  });
  const wrapper = mount(WorkList, {
    props: { selection: true },
    global: { stubs: { ...operationalStubs, EmhareRemoteSelect: true, EmhareInfoTip: true } },
  });
  const click = vi.spyOn(HTMLAnchorElement.prototype, "click").mockImplementation(() => {});
  try {
    await flushPromises();
    const vm = wrapper.vm as any;
    const filter = wrapper
      .findAllComponents({ name: "EmhareRemoteSelect" })
      .find((select) => select.attributes("aria-label") === "Selection list intake")!;
    expect(filter.props("resource")).toBe("intakes");
    expect(filter.props("items")).toEqual([{ label: "All intakes", value: "ALL" }]);
    const format = filter.props("formatLabel");
    expect(format({ code: "FEB2027", name: "February 2027" })).toBe("February 2027");
    expect(format({ code: "AUG2027", name: "" })).toBe("AUG2027");
    const lists = () =>
      api.request.mock.calls.filter((call) => !String(call[0]).includes("/choices"));
    expect(lists().at(-1)![0]).toContain("selection=true");
    expect(wrapper.text()).toContain("Choice 2");
    expect(wrapper.html()).not.toContain("Previous choice outcome");
    expect(wrapper.text()).not.toContain("Choice 3");
    expect(wrapper.text()).not.toContain("BEDMWK");
    await wrapper.get('[aria-label="Show all choices for APP"]').trigger("click");
    expect(wrapper.text()).toContain("Choice 3");
    expect(wrapper.text()).toContain("BEDHSMPA");
    expect(wrapper.text()).toContain("BEDMWK");
    expect(wrapper.text()).toContain("APP");
    expect(wrapper.text()).not.toContain("A793526");
    const fields = () => wrapper.findAllComponents({ name: "EmhareRemoteSelect" });
    fields()
      .find((field) => field.attributes("aria-label") === "Academic unit 1")!
      .vm.$emit("selected", { id: "science", hasChildren: true });
    await flushPromises();
    expect(vm.unitLevels).toBe(2);
    vm.selectUnit(1, { id: "maths", hasChildren: false });
    const programme = fields().find((field) => field.attributes("aria-label") === "Programme")!;
    programme.vm.$emit("update:modelValue", "ALL");
    expect(vm.programmeId).toBe("");
    programme.vm.$emit("update:modelValue", "HFM");
    filter.vm.$emit("update:modelValue", "february-2027");
    vm.outcome = "UNDER_ACADEMIC_REVIEW";
    vm.page = 2;
    await flushPromises();
    const listed = new URL(lists().at(-1)![0], "https://test").searchParams;
    api.request.mockResolvedValueOnce(new Blob(["pdf"]));
    await Promise.all([vm.downloadSelection(), vm.downloadSelection()]);
    const downloaded = new URL(api.request.mock.calls.at(-1)![0], "https://test");
    expect(downloaded.pathname).toBe("/api/admissions/work-items/selection/pdf");
    listed.delete("page");
    listed.delete("size");
    expect(Object.fromEntries(downloaded.searchParams)).toEqual(Object.fromEntries(listed));
    expect(Object.fromEntries(listed)).toMatchObject({
      academicUnitId: "maths",
      programmeId: "HFM",
      intakeId: "february-2027",
    });
    expect(click).toHaveBeenCalledOnce();
    vm.selectUnit(0, undefined);
    await flushPromises();
    expect(vm.unitLevels).toBe(1);
    expect(vm.programmeId).toBe("");
    expect(vm.page).toBe(0);
    api.request.mockRejectedValueOnce(Error());
    await vm.downloadSelection();
    expect(api.notify).toHaveBeenCalledWith(expect.objectContaining({ color: "error" }));
  } finally {
    click.mockRestore();
    wrapper.unmount();
    vi.unstubAllGlobals();
  }
});

it("filters and downloads by the choices present in the selection list", async () => {
  const api = operationalContext();
  vi.stubGlobal("useRoute", () => ({ query: {} }));
  vi.stubGlobal("useEmhareAuth", () => ({ hasPermission: () => true }));
  let choices: unknown = [
    { value: 1, label: "Choice 1", applications: 4 },
    { value: 2, label: "Choice 2", applications: 1 },
  ];
  let disposition: string | null =
    'attachment; filename="Faculty selection - HCS Computer Science - Department of Computing - Faculty of Science - Choice 2.pdf"';
  api.request.mockImplementation(async (path: string, options?: any) => {
    if (path.includes("/selection/choices")) {
      if (choices instanceof Error) throw choices;
      return choices;
    }
    if (path.includes("/selection/pdf")) {
      options.onResponse({
        response: {
          headers: new Headers(disposition ? { "content-disposition": disposition } : {}),
        },
      });
      return new Blob(["pdf"]);
    }
    return { content: [], totalElements: 5 };
  });
  const wrapper = mount(WorkList, {
    props: { selection: true },
    global: { stubs: { ...operationalStubs, EmhareRemoteSelect: true, EmhareInfoTip: true } },
  });
  const names: string[] = [];
  const click = vi.spyOn(HTMLAnchorElement.prototype, "click").mockImplementation(function (
    this: HTMLAnchorElement,
  ) {
    names.push(this.download);
  });
  try {
    await flushPromises();
    const vm = wrapper.vm as any;
    expect(vm.choiceItems).toEqual([
      { value: 1, label: "Choice 1 (4)" },
      { value: 2, label: "Choice 2 (1)" },
    ]);
    vm.choiceRanks = [2];
    await flushPromises();
    expect(
      new URL(api.request.mock.calls.at(-1)![0], "https://test").searchParams.get("choiceRanks"),
    ).toBe("2");
    await vm.downloadSelection();
    const pdf = api.request.mock.calls.find((call) => String(call[0]).includes("/pdf"))![0];
    expect(new URL(pdf, "https://test").searchParams.get("choiceRanks")).toBe("2");
    expect(names.at(-1)).toBe(
      "Faculty selection - HCS Computer Science - Department of Computing - Faculty of Science - Choice 2.pdf",
    );
    disposition = "attachment; filename*=UTF-8''Faculty%20selection%20-%20Facult%C3%A9.pdf";
    await vm.downloadSelection();
    expect(names.at(-1)).toBe("Faculty selection - Facult\u00e9.pdf");
    disposition = "attachment; filename*=UTF-8''%E0%A4%A.pdf";
    await vm.downloadSelection();
    expect(names.at(-1)).toBe("faculty-selection.pdf");
    disposition = null;
    await vm.downloadSelection();
    expect(names.at(-1)).toBe("faculty-selection.pdf");

    // Narrowing to a programme without choice 2 drops it and reloads the choices for that scope.
    choices = [{ value: 1, label: "Choice 1", applications: 3 }];
    vm.programmeId = "HCS";
    await flushPromises();
    const lookup = api.request.mock.calls
      .filter((call) => String(call[0]).includes("/choices"))
      .at(-1)![0];
    expect(new URL(lookup, "https://test").searchParams.get("programmeId")).toBe("HCS");
    expect(vm.choiceRanks).toEqual([]);
    expect(vm.filters().has("choiceRanks")).toBe(false);
    choices = { unexpected: true };
    vm.intakeId = "FEB2027";
    await flushPromises();
    expect(vm.choiceItems).toEqual([]);
    choices = new Error("offline");
    vm.selectUnit(0, { id: "science", hasChildren: false });
    await flushPromises();
    expect(vm.choiceItems).toEqual([]);
    expect(
      wrapper.findAllComponents({ name: "USelectMenu" }).length +
        wrapper.findAll('[aria-label="Choices"]').length,
    ).toBeGreaterThan(0);
  } finally {
    click.mockRestore();
    wrapper.unmount();
    vi.unstubAllGlobals();
  }
});

it("opens the selection tab independently of the central verification queue", async () => {
  const api = operationalContext();
  vi.stubGlobal("useRoute", () => ({ query: { stage: "eligibility" } }));
  vi.stubGlobal("useEmhareAuth", () => ({
    hasPermission: (code: string) => code === "ADMISSIONS_APPLICATION_REVIEW",
  }));
  api.request.mockResolvedValue({
    content: [1, 3].map((choiceRank) => ({
      applicationId: "case" + choiceRank,
      applicationNumber: "ID" + choiceRank,
      choiceRank,
      stage: "ADMISSION_DECISION",
      outcome: "UNDER_ACADEMIC_REVIEW",
      paymentState: "PAID",
      blockers: [],
    })),
    totalElements: 5010,
  });
  const wrapper = mount(ApplicationsPage, {
    global: {
      stubs: {
        ...operationalStubs,
        EmhareRemoteSelect: true,
        EmhareInfoTip: true,
        UCheckbox: true,
      },
    },
  });
  try {
    await flushPromises();
    const vm = wrapper.getComponent(WorkList).vm as any;
    expect(vm.stage).toBe("VERIFICATION");
    expect(wrapper.text()).not.toContain("Download selection list");
    expect(wrapper.find("u-checkbox-stub").exists()).toBe(false);
    expect(vm.filters().has("selection")).toBe(false);
    const tab = (await import("../../pages/operations/admissions/faculty-selection.vue")).default;
    const faculty = mount(tab, {
      global: { stubs: { ...operationalStubs, EmhareRemoteSelect: true, EmhareInfoTip: true } },
    });
    try {
      await flushPromises();
      const active = faculty.getComponent(WorkList).vm as any;
      expect(active.stage).toBe("ALL");
      expect(faculty.text()).toContain("Narrow the list");
      expect(faculty.text()).toContain("Choice 3");
      expect(faculty.find('[aria-label="Stage"]').exists()).toBe(false);
      active.search = "  Alice ";
      expect(active.filters().get("search")).toBe("Alice");
      expect(active.filters().get("selection")).toBe("true");
      expect(vm.filters().has("selection")).toBe(false);
    } finally {
      faculty.unmount();
    }
  } finally {
    wrapper.unmount();
    vi.unstubAllGlobals();
  }
});

it.each([
  ["ADMISSIONS_APPLICATION_REVIEW", true],
  ["ADMISSIONS_CASE_READ", false],
  ["ADMISSIONS_REPORT_EXPORT", true],
] as const)(
  "shows final outcomes with scoped downloads for %s",
  async (permission, exportAllowed) => {
    const api = operationalContext();
    vi.stubGlobal("useRoute", () => ({ query: { stage: "verification" } }));
    vi.stubGlobal("useEmhareAuth", () => ({
      hasPermission: (value: string) => value === permission,
    }));
    api.request.mockResolvedValue({
      content: [
        {
          applicationId: "app",
          applicationNumber: "A-01",
          applicantName: "Student Example",
          registrationNumber: "R270001A",
          outcome: "ACCEPTED",
          outcomeDate: "2027-01-01",
          programmeName: "Computing",
          intakeCode: "AUG2027",
        },
        {
          applicationId: "two",
          applicationNumber: "A-02",
          applicantName: "Second Example",
          registrationNumber: null,
          outcome: "CONVERTED",
          outcomeDate: null,
        },
        {
          applicationId: "three",
          applicationNumber: "A-03",
          outcome: "REJECTED",
          programmeCode: "BIO\nCHEM",
          programmeName: "Biology\nChemistry",
          programmes: "BIO · Biology\nCHEM · Chemistry",
          outcomeDate: "2027-01-01",
        },
      ],
      totalElements: 45,
    });
    const tab = (await import("../../pages/operations/admissions/outcomes-report.vue")).default;
    const wrapper = mount(tab, {
      global: { stubs: { ...operationalStubs, EmhareRemoteSelect: true, EmhareInfoTip: true } },
    });
    const click = vi.spyOn(HTMLAnchorElement.prototype, "click").mockImplementation(() => {});
    try {
      await flushPromises();
      const vm = wrapper.getComponent(WorkList).vm as any;
      const base = "/api/admissions/work-items/outcomes";
      expect(api.request.mock.calls.at(-1)![0]).toBe(base + "?page=0&size=25");
      expect(wrapper.text()).toContain("R270001A");
      expect(wrapper.text()).toContain("45 applications");
      expect(wrapper.text()).toContain("Biology");
      expect(wrapper.text()).toContain("Chemistry");
      expect(wrapper.find('[aria-label="Choices"]').exists()).toBe(false);
      await wrapper.get('[aria-label="Outcome"]').setValue("ACCEPTED");
      expect(vm.filters().get("outcome")).toBe("ACCEPTED");
      await wrapper.get('[aria-label="Outcome"]').setValue("ALL");
      expect(vm.filters().has("outcome")).toBe(false);
      await flushPromises();
      vm.total = 1;
      await flushPromises();
      expect(wrapper.text()).toContain("1 application");
      expect(wrapper.text()).toContain("A-02");
      expect(wrapper.text().includes("Download outcomes")).toBe(exportAllowed);
      expect(wrapper.find('[aria-label="Stage"]').exists()).toBe(false);
      expect(wrapper.text()).not.toContain("Print offer letters");
      expect(
        wrapper.findAllComponents({ name: "EmhareRemoteSelect" }).map((c) => c.props("resource")),
      ).toEqual([base + "/units", base + "/programmes", "intakes"]);
      if (exportAllowed) {
        vm.selectUnit(0, { id: "science", hasChildren: true });
        vm.programmeId = "cs";
        vm.intakeId = "aug";
        vm.page = 1;
        await flushPromises();
        await wrapper.get('[aria-label="Outcome"]').setValue("REJECTED");
        await flushPromises();
        expect(vm.page).toBe(0);
        expect(vm.filters().has("choiceRanks")).toBe(false);
        await wrapper.get('[aria-label="Download format"]').setValue("xlsx");
        api.request.mockResolvedValueOnce(new Blob(["xlsx"]));
        await vm.downloadSelection();
        const url = new URL(api.request.mock.calls.at(-1)![0], "https://test");
        expect(url.pathname).toBe(base + "/xlsx");
        expect(Object.fromEntries(url.searchParams)).toEqual({
          academicUnitId: "science",
          programmeId: "cs",
          intakeId: "aug",
          outcome: "REJECTED",
        });
        expect(click).toHaveBeenCalledOnce();
        api.request.mockRejectedValueOnce(Error());
        await vm.downloadSelection();
        expect(api.notify).toHaveBeenCalledWith(expect.objectContaining({ color: "error" }));
      }
    } finally {
      click.mockRestore();
      wrapper.unmount();
      vi.unstubAllGlobals();
    }
  },
);
