// Author: Tinashe K

import { flushPromises, mount } from "@vue/test-utils";
import { defineComponent } from "vue";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import EmhareProgrammeCurriculumVersions from "../../components/domain/academic/EmhareProgrammeCurriculumVersions.vue";
import type { ProgrammeSummary } from "../../types/academic";
import { notifyCurriculumVersionApproved } from "../../utils/curriculum-version-updates";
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
const versionsPath =
  "/api/academic/registers/programmeVersions?page=0&size=25&programmeId=computing&versionTab=";
const curriculumPath = (id: string) =>
  `/api/academic/registers/curriculumModules?page=0&size=25&programmeVersionId=${id}`;
function page(...items: unknown[]) {
  return { items, totalElements: items.length };
}

function render(initialVersionId?: string) {
  return mount(EmhareProgrammeCurriculumVersions, {
    props: { programme, initialVersionId },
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

  it("requests active and inactive version scopes and opens an inactive version", async () => {
    const { request } = operationalContext();
    request
      .mockResolvedValueOnce(
        page(version, {
          ...version,
          id: "ends-today",
          versionCode: "Ends today",
          effectiveTo: "2026-12-11",
        }),
      )
      .mockResolvedValueOnce(
        page(
          { ...version, id: "expired", versionCode: "Expired", effectiveTo: "2026-12-10" },
          { ...version, id: "future", versionCode: "Future", effectiveFrom: "2026-12-12" },
          { ...version, id: "retired", versionCode: "Retired", status: "RETIRED" },
        ),
      )
      .mockResolvedValueOnce(
        page({ id: "module", moduleCode: "CSC201", moduleName: "Databases", periodNumber: 4 }),
      );
    const wrapper = render();
    await flushPromises();

    expect(request).toHaveBeenCalledWith(versionsPath + "active", {
      signal: expect.any(AbortSignal),
    });
    expect(
      wrapper.findAll("[data-record-id]").map((row) => row.attributes("data-record-id")),
    ).toEqual(["current", "ends-today"]);
    await clickButton(wrapper, "Inactive");
    expect(request).toHaveBeenCalledWith(versionsPath + "inactive", {
      signal: expect.any(AbortSignal),
    });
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
      .mockResolvedValueOnce(page(version))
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
      .mockResolvedValueOnce(page())
      .mockResolvedValueOnce(page({ ...version, status: "DRAFT", effectiveTo: "2026-12-31" }))
      .mockResolvedValueOnce(page());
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

  it("refreshes a version approved elsewhere when the existing window regains focus", async () => {
    vi.stubGlobal("BroadcastChannel", undefined);
    const { request } = operationalContext();
    request.mockResolvedValueOnce(page());
    const wrapper = render();
    await flushPromises();
    expect(wrapper.text()).toContain("No active curriculum versions.");

    request.mockResolvedValue(page(version));
    notifyCurriculumVersionApproved(programme.id);
    window.dispatchEvent(new Event("focus"));
    await flushPromises();

    expect(wrapper.find('[data-record-id="current"]').exists()).toBe(true);
    wrapper.unmount();
    window.dispatchEvent(new Event("focus"));
    expect(request).toHaveBeenCalledTimes(2);
  });

  it("shows an approval notification without reopening the selected curriculum version", async () => {
    const { request } = operationalContext();
    request.mockImplementation(async (path: string) => {
      if (path.includes("curriculumModules")) return page();
      return page({ ...version, status: "DRAFT" });
    });
    const wrapper = render(version.id);
    await flushPromises();
    expect(wrapper.get('[role="dialog"]').text()).toContain("Curriculum version Current");
    expect(wrapper.find('[data-record-id="current"]').exists()).toBe(true);

    request.mockImplementation(async (path: string) =>
      path.includes("versionTab=draft") ? page() : page(version),
    );
    notifyCurriculumVersionApproved(programme.id);
    await vi.waitFor(() => expect(request).toHaveBeenCalledTimes(5));
    await flushPromises();

    expect(wrapper.get('[role="dialog"]').text()).toContain("Curriculum version Current");
    expect(wrapper.text()).toContain("No draft curriculum versions.");
    await clickButton(wrapper, "Back to versions");
    await clickButton(wrapper, "Active");
    expect(wrapper.find('[data-record-id="current"]').exists()).toBe(true);
    wrapper.unmount();
  });

  it.each(["resolves", "rejects"])(
    "ignores an older version request that %s after refresh",
    async (outcome) => {
      const { request } = operationalContext();
      let finishOldRequest = () => {};
      request
        .mockReturnValueOnce(
          new Promise((resolve, reject) => {
            finishOldRequest = () =>
              outcome === "resolves"
                ? resolve(page({ ...version, status: "DRAFT" }))
                : reject(new Error("Obsolete request failed"));
          }),
        )
        .mockResolvedValueOnce(page(version));
      const wrapper = render();

      window.dispatchEvent(new Event("focus"));
      await flushPromises();
      finishOldRequest();
      await flushPromises();

      expect(request.mock.calls[0]?.[1].signal.aborted).toBe(true);
      expect(wrapper.find('[data-record-id="current"]').exists()).toBe(true);
      expect(wrapper.text()).not.toContain("Obsolete request failed");
      wrapper.unmount();
    },
  );

  it("discards a version's Module response after closing it and opening another", async () => {
    const { request } = operationalContext();
    let completePrevious: (modules: ReturnType<typeof page>) => void = () => {};
    const previousRequest = new Promise((resolve) => {
      completePrevious = resolve;
    });
    request
      .mockResolvedValueOnce(page(version, { ...version, id: "second", versionCode: "Second" }))
      .mockReturnValueOnce(previousRequest)
      .mockResolvedValueOnce(page({ id: "new-module", moduleName: "New Module", periodNumber: 1 }));
    const wrapper = render();
    await flushPromises();
    await wrapper.get('button[aria-label="Open version Current"]').trigger("click");
    await flushPromises();
    await clickButton(wrapper, "Back to versions");
    expect(request.mock.calls[1]?.[1].signal.aborted).toBe(true);
    await wrapper.get('button[aria-label="Open version Second"]').trigger("click");
    await flushPromises();

    completePrevious(page({ id: "old-module", moduleName: "Old Module", periodNumber: 1 }));
    await flushPromises();
    expect(wrapper.get('[role="dialog"]').text()).toContain("New Module");
    expect(wrapper.get('[role="dialog"]').text()).not.toContain("Old Module");
    wrapper.unmount();
  });
});
