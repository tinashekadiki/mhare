// Author: Tinashe K
import { flushPromises, mount } from "@vue/test-utils";
import { defineComponent, ref } from "vue";
import { afterEach, expect, it, vi } from "vitest";
import Requirements from "../../pages/operations/programme-requirements/index.vue";
import {
  interactiveTableStubs,
  operationalContext,
  operationalStubs,
} from "../../../../tests/unit/support/operational-page";

afterEach(() => {
  vi.useRealTimers();
  vi.unstubAllGlobals();
});

it("combines year, status, search and column filters on the server and clears stale rows on error", async () => {
  const api = operationalContext();
  vi.stubGlobal("useRoute", () => ({ query: {} }));
  vi.stubGlobal("useAcademicSetup", () => ({
    overview: ref({ programmes: [], intakes: [] }),
    ensureOverview: vi.fn(),
  }));
  const draft = {
    id: "rule-1",
    programmeId: "BSC",
    applicationTypeId: "UG",
    intakeId: null,
    versionCode: "2027.2",
    effectiveFrom: "2027-01-01",
    minimumTotalPoints: 0,
    status: "DRAFT",
    requiresEnglish: true,
    requiresMathematics: false,
    requiresScience: true,
    requiresMathematicsOrScience: false,
    subjectRequirements: [{}],
    maleCutoffPoints: 0,
  };
  const page = {
    items: [
      draft,
      {
        ...draft,
        id: "rule-2",
        status: "APPROVED",
        requiresEnglish: false,
        requiresMathematics: true,
        requiresScience: false,
        requiresMathematicsOrScience: true,
        subjectRequirements: null,
        qualificationGroups: [{}],
        femaleCutoffPoints: 8,
      },
    ],
    totalElements: 52,
  };
  const queries: URLSearchParams[] = [];
  api.request.mockImplementation(async (path: string) => {
    if (path.includes("/lookups/")) return { items: [] };
    queries.push(new URL(path, "https://example.test").searchParams);
    return page;
  });
  const wrapper = mount(Requirements, {
    global: {
      stubs: {
        ...operationalStubs,
        ...interactiveTableStubs,
        UPopover: defineComponent({ template: '<div><slot/><slot name="content"/></div>' }),
        EmhareRemoteSelect: operationalStubs.UInput,
        EmhareRowAction: operationalStubs.UButton,
      },
    },
  });
  try {
    await flushPromises();
    expect(wrapper.get("table").text()).toContain("2027.2");
    expect(
      wrapper.findAll("button").filter((b) => b.text() === "Approve requirements"),
    ).toHaveLength(1);
    for (const input of wrapper.findAll("input[type=checkbox]")) {
      if (!(input.element as HTMLInputElement).checked) await input.setValue(true);
    }
    expect(wrapper.get("table").text()).toContain("No end date");
    expect(wrapper.get("table").text()).toContain("Not set");
    expect(wrapper.get("table").text()).toContain("Yes");
    expect(wrapper.get("table").text()).toContain("No");
    await wrapper.get("nav button:last-child").trigger("click");
    await flushPromises();
    expect(queries.at(-1)?.get("page")).toBe("1");
    await wrapper.get('[aria-label="Requirement status"]').setValue("DRAFT");
    await wrapper.get('[aria-label="Academic year"]').setValue("year");
    await wrapper.get('[aria-label="Filter Programme"]').trigger("click");
    await wrapper.get('input[aria-label="Filter Programme"]').setValue("BSC");
    vi.useFakeTimers();
    await wrapper.get('[aria-label="Search programme requirements"]').setValue("  UG ");
    await vi.advanceTimersByTimeAsync(301);
    expect(Object.fromEntries(queries.at(-1)!)).toMatchObject({
      page: "0",
      size: "25",
      academicYearId: "year",
      status: "DRAFT",
      search: "UG",
      "filter.programme": "BSC",
    });
    await wrapper.get("nav button:last-child").trigger("click");
    await wrapper.get('[aria-label="Search programme requirements"]').setValue("BACC");
    await vi.advanceTimersByTimeAsync(301);
    expect(queries.at(-1)?.get("page")).toBe("0");
    vi.useRealTimers();
    const pending = Promise.withResolvers<typeof page>();
    api.request.mockReturnValueOnce(pending.promise);
    await wrapper.get('[aria-label="Academic year"]').setValue("older");
    await wrapper.get('[aria-label="Academic year"]').setValue("ALL");
    pending.resolve({ items: [], totalElements: 0 });
    await flushPromises();
    expect(wrapper.get("table").text()).toContain("2027.2");
    api.request.mockRejectedValueOnce(Error("Unavailable"));
    await wrapper.get('[aria-label="Academic year"]').setValue("unknown");
    await flushPromises();
    expect(wrapper.text()).toContain("Unavailable");
    expect(wrapper.get("table").text()).not.toContain("2027.2");
  } finally {
    wrapper.unmount();
  }
});
