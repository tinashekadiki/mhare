// Author: Tinashe K

import { flushPromises, mount } from "@vue/test-utils";
import { defineComponent } from "vue";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import EmhareProgrammeCurriculumVersions from "../../components/domain/academic/EmhareProgrammeCurriculumVersions.vue";
import type { ProgrammeSummary } from "../../types/academic";
import { clickButton, operationalContext } from "../../../../tests/unit/support/operational-page";
import { registerStubs } from "../../../../tests/unit/support/register-page";

const programme = {
  id: "computing",
  code: "BSC",
  name: "Bachelor of Computing",
} as ProgrammeSummary;

const version = {
  id: "current",
  versionCode: "Current",
  status: "APPROVED",
  effectiveFrom: "2026-12-11",
  effectiveTo: null,
  curriculumModuleCount: 1,
  totalCredits: 12,
};
const versionsPath = "/api/academic/programmes/computing/versions";
const curriculumPath = (id: string) => `/api/academic/programme-versions/${id}/curriculum`;

function render() {
  return mount(EmhareProgrammeCurriculumVersions, {
    props: { programme },
    global: {
      stubs: {
        ...registerStubs,
        EmhareRecordDrawer: defineComponent({
          props: ["open", "title"],
          emits: ["close"],
          template:
            '<section v-if="open" role="dialog"><h2>{{ title }}</h2><button @click="$emit(\'close\')">Close dialog</button><slot name="body"/><slot name="footer"/></section>',
        }),
        UAlert: defineComponent({
          props: ["title", "description", "actions"],
          template:
            '<aside>{{ title }} {{ description }}<button v-for="action in actions" @click="action.onClick">{{ action.label }}</button></aside>',
        }),
      },
    },
  });
}

describe("Programme curriculum versions", () => {
  beforeEach(() => {
    vi.useFakeTimers({ toFake: ["Date"] });
    vi.setSystemTime(new Date("2026-12-10T22:00:00Z"));
  });

  afterEach(() => {
    vi.useRealTimers();
    vi.unstubAllGlobals();
  });

  it("uses the Harare date with inclusive effective bounds and opens an inactive version", async () => {
    const { request } = operationalContext();
    request
      .mockResolvedValueOnce([
        version,
        { ...version, id: "ends-today", versionCode: "Ends today", effectiveTo: "2026-12-11" },
        { ...version, id: "expired", versionCode: "Expired", effectiveTo: "2026-12-10" },
        { ...version, id: "future", versionCode: "Future", effectiveFrom: "2026-12-12" },
        { ...version, id: "draft", versionCode: "Draft", status: "DRAFT" },
        { ...version, id: "retired", versionCode: "Retired", status: "RETIRED" },
      ])
      .mockResolvedValueOnce([
        { id: "module", moduleCode: "CSC201", moduleName: "Databases", periodNumber: 4 },
      ]);
    const wrapper = render();
    await flushPromises();

    expect(request).toHaveBeenCalledWith(versionsPath);
    expect(
      wrapper.findAll("[data-record-id]").map((row) => row.attributes("data-record-id")),
    ).toEqual(["current", "ends-today"]);
    await clickButton(wrapper, "Inactive");
    expect(
      wrapper.findAll("[data-record-id]").map((row) => row.attributes("data-record-id")),
    ).toEqual(["expired", "future", "retired"]);

    await wrapper.get('button[aria-label="Open version Retired"]').trigger("click");
    await flushPromises();
    expect(request).toHaveBeenCalledWith(curriculumPath("retired"), {
      signal: expect.any(AbortSignal),
    });
    const details = wrapper.get('[role="dialog"]');
    expect(details.text()).toContain("Curriculum version Retired");
    expect(details.text()).toContain("Databases");
    expect(details.text()).toContain("Year 2 · Semester 2");
    await clickButton(wrapper, "Back to versions");
    expect(wrapper.find('[role="dialog"]').exists()).toBe(false);
    expect(wrapper.find('[data-record-id="retired"]').exists()).toBe(true);
    wrapper.unmount();
  });

  it("retries a failed version list and presents a failed Module request in the detail view", async () => {
    const { request } = operationalContext();
    request
      .mockRejectedValueOnce(new Error("Version request failed"))
      .mockResolvedValueOnce([version])
      .mockRejectedValueOnce(new Error("Module request failed"));
    const wrapper = render();
    await flushPromises();
    expect(wrapper.text()).toContain("Version request failed");

    await clickButton(wrapper, "Retry");
    await wrapper.get('button[aria-label="Open version Current"]').trigger("click");
    await flushPromises();
    expect(wrapper.get('[role="dialog"]').text()).toContain("Module request failed");
    wrapper.unmount();
  });

  it("shows empty tabs and lets staff close a version with no Modules", async () => {
    const { request } = operationalContext();
    request
      .mockResolvedValueOnce([{ ...version, status: "DRAFT", effectiveTo: "2026-12-31" }])
      .mockResolvedValueOnce([]);
    const wrapper = render();
    await flushPromises();
    expect(wrapper.text()).toContain("No active curriculum versions.");
    await clickButton(wrapper, "Draft");
    await wrapper.get('button[aria-label="Open version Current"]').trigger("click");
    await flushPromises();
    expect(wrapper.get('[role="dialog"]').text()).toContain("No Modules in this version.");
    expect(wrapper.get('[role="dialog"]').text()).toContain("Import curriculum Modules");
    await clickButton(wrapper, "Close dialog");
    expect(wrapper.find('[role="dialog"]').exists()).toBe(false);
    wrapper.unmount();
  });

  it("discards a version's Module response after closing it and opening another", async () => {
    const { request } = operationalContext();
    let completePrevious: (modules: unknown[]) => void = () => {};
    const previousRequest = new Promise((resolve) => {
      completePrevious = resolve;
    });
    request
      .mockResolvedValueOnce([version, { ...version, id: "second", versionCode: "Second" }])
      .mockReturnValueOnce(previousRequest)
      .mockResolvedValueOnce([{ id: "new-module", moduleName: "New Module", periodNumber: 1 }]);
    const wrapper = render();
    await flushPromises();
    await wrapper.get('button[aria-label="Open version Current"]').trigger("click");
    await flushPromises();
    await clickButton(wrapper, "Back to versions");
    expect(request.mock.calls[1]?.[1].signal.aborted).toBe(true);
    await wrapper.get('button[aria-label="Open version Second"]').trigger("click");
    await flushPromises();

    completePrevious([{ id: "old-module", moduleName: "Old Module", periodNumber: 1 }]);
    await flushPromises();
    expect(wrapper.get('[role="dialog"]').text()).toContain("New Module");
    expect(wrapper.get('[role="dialog"]').text()).not.toContain("Old Module");
    wrapper.unmount();
  });
});
