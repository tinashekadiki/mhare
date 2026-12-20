// Author: Tinashe K
import { lookupPage } from "../../../../tests/unit/support/academic-lookup";
import { interactiveTableStubs } from "../../../../tests/unit/support/operational-page";
import { operationalStubs } from "../../../../tests/unit/support/operational-page";
import { flushPromises, mount } from "@vue/test-utils";
import { computed, defineComponent, onMounted, reactive, ref, watch } from "vue";
import { beforeEach, describe, expect, it, vi } from "vitest";
import AcademicRegistrationRules from "../../pages/operations/academic-registration-rules.vue";

const { fire } = vi.hoisted(() => ({ fire: vi.fn() }));
vi.mock("sweetalert2", () => ({ default: { fire } }));
const request = vi.fn();
const showError = vi.fn();
const notify = vi.fn();
const hasPermission = vi.fn(() => true);

const overview = ref({
  programmes: [{ id: "programme-1", code: "BCS", name: "Computer Science" }],
  academicPeriods: [{ id: "period-1", code: "2026-S1", name: "Semester 1", status: "OPEN" }],
});

async function render() {
  const wrapper = mount(AcademicRegistrationRules, {
    global: {
      stubs: {
        ...interactiveTableStubs,
        UDashboardPanel: defineComponent({
          template: "<main><slot name='header'/><slot name='body'/><slot/></main>",
        }),
        UDashboardNavbar: defineComponent({
          template: "<header><slot name='leading'/><slot name='right'/></header>",
        }),
        UDashboardSidebarCollapse: true,
        UButton: defineComponent({
          props: ["label"],
          emits: ["click"],
          template: "<button @click='$emit(`click`)'>{{label}}</button>",
        }),
        UFormField: defineComponent({ template: "<label><slot/></label>" }),
        UInput: operationalStubs.UInput,
        USelect: true,
        USelectMenu: operationalStubs.USelectMenu,
        UTextarea: true,
        EmhareStatusPill: true,
        EmhareRecordDrawer: defineComponent({
          props: ["open"],
          template: "<aside v-if='open'><slot name='body'/><slot name='footer'/></aside>",
        }),
      },
    },
  });
  await flushPromises();
  return wrapper;
}

beforeEach(() => {
  vi.resetAllMocks();
  for (const [name, value] of Object.entries({ computed, onMounted, reactive, ref, watch }))
    vi.stubGlobal(name, value);
  vi.stubGlobal("defineOptions", vi.fn());
  vi.stubGlobal("definePageMeta", vi.fn());
  vi.stubGlobal("useEmhareApi", () => ({
    request,
    errorMessage: (error: Error) => error.message,
  }));
  vi.stubGlobal("useEmhareAuth", () => ({ hasPermission }));
  vi.stubGlobal("useEmhareConfirm", () => ({ showError }));
  vi.stubGlobal("useToast", () => ({ add: notify }));
  request.mockImplementation(async (url: string, options?: { method?: string }) => {
    if (options?.method === "POST") return {};
    if (url.includes("programmeVersions"))
      return lookupPage(url, {
        programmeVersions: [{ id: "version-1", versionCode: "2026", status: "APPROVED" }],
      });
    if (url.includes("curriculumModules"))
      return lookupPage(url, {
        curriculumModules: [
          { id: "curriculum-1", moduleCode: "CSC201", moduleName: "Algorithms", periodNumber: 2 },
          { id: "curriculum-2", moduleCode: "CSC101", moduleName: "Programming", periodNumber: 1 },
        ],
      });
    if (url.includes("registrationRequirements"))
      return lookupPage(url, { registrationRequirements: [] });
    if (url.includes("registrationOfferings"))
      return lookupPage(url, { registrationOfferings: [] });
    return lookupPage(url, overview.value);
  });
});

describe("academic registration rules workspace", () => {
  it("loads curriculum rules and renders active and draft governance evidence", async () => {
    request.mockImplementation(async (url: string) => {
      if (url.includes("programmeVersions"))
        return lookupPage(url, {
          programmeVersions: [
            { id: "version-draft", versionCode: "2025", status: "DRAFT" },
            { id: "version-approved", versionCode: "2026", status: "APPROVED" },
          ],
        });
      if (url.includes("curriculumModules"))
        return lookupPage(url, {
          curriculumModules: [
            { id: "curriculum-1", moduleCode: "CSC201", moduleName: "Algorithms", periodNumber: 2 },
            {
              id: "curriculum-2",
              moduleCode: "CSC101",
              moduleName: "Programming",
              periodNumber: 1,
            },
          ],
        });
      if (url.includes("registrationRequirements"))
        return lookupPage(url, {
          registrationRequirements: [
            {
              id: "requirement-draft",
              version: 0,
              moduleCode: "CSC201",
              requiredModuleCode: "CSC101",
              requirementType: "PREREQUISITE",
              minimumMark: 50,
              status: "DRAFT",
            },
            {
              id: "requirement-active",
              version: 1,
              moduleCode: "CSC301",
              requiredModuleCode: "CSC201",
              requirementType: "COREQUISITE",
              minimumMark: null,
              status: "ACTIVE",
            },
          ],
        });
      if (url.includes("registrationOfferings"))
        return lookupPage(url, {
          registrationOfferings: [
            {
              id: "offering-draft",
              version: 0,
              moduleCode: "CSC201",
              capacityLimit: null,
              timetableSlotsJson: "[]",
              status: "DRAFT",
            },
            {
              id: "offering-active",
              version: 1,
              moduleCode: "CSC101",
              capacityLimit: 30,
              timetableSlotsJson:
                '[{\"dayOfWeek\":\"MONDAY\",\"startsAt\":\"08:00\",\"endsAt\":\"10:00\"}]',
              status: "ACTIVE",
            },
            {
              id: "offering-invalid",
              version: 1,
              moduleCode: "CSC999",
              capacityLimit: 1,
              timetableSlotsJson: "invalid",
              status: "ACTIVE",
            },
          ],
        });
      return lookupPage(url, overview.value);
    });

    const wrapper = await render();
    const vm = wrapper.vm as unknown as Record<string, any>;

    expect(vm.selectedVersionId).toBe("version-approved");
    expect(wrapper.text()).toContain("Pass mark ≥ 50%");
    expect(wrapper.text()).toContain("Selected together");
    expect(wrapper.text()).toContain("Not limited");
    expect(wrapper.text()).toContain("No timetable slots");
    expect(wrapper.text()).toContain("Monday 08:00–10:00");
    expect(wrapper.text()).toContain("Invalid timetable evidence");

    fire.mockResolvedValue({ isConfirmed: false });
    for (const button of wrapper
      .findAll("button")
      .filter((candidate) => candidate.text() === "Activate")) {
      await button.trigger("click");
    }
  });

  it("hides maker and checker actions without matching capabilities", async () => {
    hasPermission.mockReturnValue(false);

    const wrapper = await render();
    const labels = wrapper.findAll("button").map((button) => button.text());

    expect(labels).not.toContain("Add requirement");
    expect(labels).not.toContain("Add offering policy");
    expect(labels).not.toContain("Activate");
  });

  it.each([
    ["programmes", "Academic registration rules could not be loaded"],
    ["programmeVersions", "Programme versions could not be loaded"],
  ])("reports request failure for %s", async (resource, message) => {
    request.mockImplementation(async (url: string) => {
      if (url.includes("/" + resource + "?")) throw new Error("Unavailable");
      return lookupPage(url, overview.value);
    });
    const wrapper = await render();
    expect(showError).toHaveBeenCalledWith(message, "Unavailable");
    wrapper.unmount();
  });
  it("refreshes curriculum without offerings when no academic period is selected", async () => {
    const wrapper = await render();
    const vm = wrapper.vm as unknown as Record<string, any>;
    request.mockClear();
    await wrapper.get('[aria-label="Academic period"]').setValue("");
    expect(vm.selectedAcademicPeriodId).toBeFalsy();
    await flushPromises();

    expect(vm.offerings.items).toEqual([]);
    expect(
      request.mock.calls.some(([url]) => String(url).includes("/registers/registrationOfferings")),
    ).toBe(false);

    request.mockClear();
    await wrapper.get('[aria-label="Curriculum version"]').setValue("");
    expect(vm.selectedVersionId).toBeFalsy();
    await vm.loadRules();
    expect(request.mock.calls.filter(([, options]) => options?.method === "POST")).toEqual([]);
  });

  it("reports a rule refresh failure without leaving the workspace loading", async () => {
    const wrapper = await render();
    const vm = wrapper.vm as unknown as Record<string, any>;
    request.mockRejectedValueOnce(new Error("Catalogue unavailable."));

    await vm.loadRules();

    expect(showError).toHaveBeenCalledWith(
      "Registration rules could not be refreshed",
      "Catalogue unavailable.",
    );
    expect(vm.loading).toBe(false);
  });

  it("opens clean requirement and offering drawers and governs timetable slots", async () => {
    const wrapper = await render();
    const vm = wrapper.vm as unknown as Record<string, any>;

    vm.openRequirementDrawer();
    vm.openOfferingDrawer();
    await flushPromises();
    await wrapper.findAll('select[aria-label="Module"]').at(-1)!.setValue("curriculum-2");
    expect(vm.offeringForm.curriculumModuleId).toBe("curriculum-2");
    vm.addTimetableSlot();

    expect(vm.requirementForm.curriculumModuleId).toBe("curriculum-1");
    expect(vm.requirementForm.requiredCurriculumModuleId).toBe("curriculum-2");
    expect(vm.requirementDrawerOpen).toBe(true);
    expect(vm.offeringDrawerOpen).toBe(true);
    expect(vm.offeringForm.timetableSlots).toHaveLength(2);
    vm.removeTimetableSlot(0);
    expect(vm.offeringForm.timetableSlots).toHaveLength(1);

    await flushPromises();
    for (const button of wrapper
      .findAll("button")
      .filter((candidate) => candidate.text() === "Cancel")) {
      await button.trigger("click");
    }
    expect(vm.requirementDrawerOpen).toBe(false);
    expect(vm.offeringDrawerOpen).toBe(false);
  });

  it("does not create incomplete requirement or offering policies", async () => {
    const wrapper = await render();
    const vm = wrapper.vm as unknown as Record<string, any>;
    request.mockClear();
    Object.assign(vm.requirementForm, { curriculumModuleId: "", requiredCurriculumModuleId: "" });
    await vm.createRequirement();
    vm.selectedAcademicPeriodId = "";
    vm.offeringForm.curriculumModuleId = "curriculum-1";
    await vm.createOffering();

    expect(request.mock.calls.filter(([, options]) => options?.method === "POST")).toEqual([]);
  });

  it("creates a draft prerequisite from the approved curriculum", async () => {
    const wrapper = await render();
    const vm = wrapper.vm as unknown as Record<string, any>;
    Object.assign(vm.requirementForm, {
      curriculumModuleId: "curriculum-1",
      requiredCurriculumModuleId: "curriculum-2",
      requirementType: "PREREQUISITE",
      minimumMark: 50,
      reason: "Curriculum committee approved the prerequisite.",
    });

    await vm.createRequirement();

    expect(request).toHaveBeenCalledWith(
      "/api/academic/registration-rules/requirements",
      expect.objectContaining({
        method: "POST",
        body: expect.objectContaining({
          curriculumModuleId: "curriculum-1",
          requiredCurriculumModuleId: "curriculum-2",
          minimumMark: 50,
        }),
      }),
    );
    expect(notify).toHaveBeenCalledWith(
      expect.objectContaining({ title: "Draft Module requirement created" }),
    );
    expect(vm.saving).toBe(false);
  });

  it("creates a corequisite without a pass-mark requirement", async () => {
    const wrapper = await render();
    const vm = wrapper.vm as unknown as Record<string, any>;
    Object.assign(vm.requirementForm, {
      curriculumModuleId: "curriculum-1",
      requiredCurriculumModuleId: "curriculum-2",
      requirementType: "COREQUISITE",
      minimumMark: 75,
      reason: "Modules must be selected together.",
    });

    await vm.createRequirement();

    expect(request).toHaveBeenCalledWith(
      "/api/academic/registration-rules/requirements",
      expect.objectContaining({ body: expect.objectContaining({ minimumMark: null }) }),
    );
  });

  it("creates a period-specific capacity and timetable policy", async () => {
    const wrapper = await render();
    const vm = wrapper.vm as unknown as Record<string, any>;
    Object.assign(vm.offeringForm, {
      curriculumModuleId: "curriculum-1",
      capacityLimit: 30,
      reason: "Laboratory capacity confirmed.",
    });

    await vm.createOffering();

    expect(request).toHaveBeenCalledWith(
      "/api/academic/registration-rules/offerings",
      expect.objectContaining({
        method: "POST",
        body: expect.objectContaining({
          curriculumModuleId: "curriculum-1",
          academicPeriodId: "period-1",
          capacityLimit: 30,
        }),
      }),
    );
    expect(notify).toHaveBeenCalledWith(
      expect.objectContaining({ title: "Draft Module offering policy created" }),
    );
  });

  it("reports requirement and offering creation failures", async () => {
    const wrapper = await render();
    const vm = wrapper.vm as unknown as Record<string, any>;
    Object.assign(vm.requirementForm, {
      curriculumModuleId: "curriculum-1",
      requiredCurriculumModuleId: "curriculum-2",
    });
    request.mockRejectedValueOnce(new Error("Duplicate requirement."));
    await vm.createRequirement();
    expect(showError).toHaveBeenCalledWith(
      "Module requirement could not be created",
      "Duplicate requirement.",
    );

    Object.assign(vm.offeringForm, { curriculumModuleId: "curriculum-1" });
    request.mockRejectedValueOnce(new Error("Offering conflict."));
    await vm.createOffering();
    expect(showError).toHaveBeenCalledWith(
      "Module offering policy could not be created",
      "Offering conflict.",
    );
    expect(vm.saving).toBe(false);
  });

  it("uses SweetAlert before independently activating a rule", async () => {
    const wrapper = await render();
    const vm = wrapper.vm as unknown as Record<string, any>;
    fire.mockResolvedValue({ isConfirmed: true });

    await vm.activate("requirements", { id: "rule-1", version: 0 });

    expect(request).toHaveBeenCalledWith(
      "/api/academic/registration-rules/requirements/rule-1/activate",
      { method: "POST", body: { expectedVersion: 0 } },
    );
  });

  it("activates offering policies and reports stale activation failures", async () => {
    const wrapper = await render();
    const vm = wrapper.vm as unknown as Record<string, any>;
    fire.mockResolvedValueOnce({ isConfirmed: true });
    await vm.activate("offerings", { id: "offering-1", version: 2 });
    expect(request).toHaveBeenCalledWith(
      "/api/academic/registration-rules/offerings/offering-1/activate",
      { method: "POST", body: { expectedVersion: 2 } },
    );

    fire.mockResolvedValueOnce({ isConfirmed: true });
    request.mockRejectedValueOnce(new Error("Stale policy."));
    await vm.activate("offerings", { id: "offering-1", version: 2 });
    expect(showError).toHaveBeenCalledWith(
      "Policy activation could not be recorded",
      "Stale policy.",
    );
    expect(vm.saving).toBe(false);
  });

  it("cancels dismissed activation and formats policy evidence", async () => {
    const wrapper = await render();
    const vm = wrapper.vm as unknown as Record<string, any>;
    request.mockClear();
    fire.mockResolvedValueOnce({ isConfirmed: false });
    await vm.activate("requirements", { id: "rule-1", version: 0 });
    expect(request).not.toHaveBeenCalled();

    expect(vm.slotsLabel("[]")).toBe("No timetable slots");
    expect(
      vm.slotsLabel('[{\"dayOfWeek\":\"TUESDAY\",\"startsAt\":\"10:00\",\"endsAt\":\"12:00\"}]'),
    ).toBe("Tuesday 10:00–12:00");
    expect(vm.slotsLabel("invalid")).toBe("Invalid timetable evidence");
    expect(vm.title("COREQUISITE")).toBe("Corequisite");
    vm.requirementForm.curriculumModuleId = "curriculum-1";
    expect(vm.requiredModuleParams.excludeId).toBe("curriculum-1");
  });

  it("does not select missing programmes, periods, versions or modules", async () => {
    request.mockResolvedValue({ items: [], totalElements: 0 });
    const wrapper = await render();
    const vm = wrapper.vm as any;
    expect(vm.selectedProgrammeId).toBe("");
    expect(vm.selectedAcademicPeriodId).toBe("");
    vm.selectedProgrammeId = "empty";
    await flushPromises();
    expect(vm.selectedVersionId).toBe("");
    expect(
      request.mock.calls.some(
        ([url]) =>
          url.includes("programmeVersions") &&
          url.includes("programmeId=empty") &&
          !url.includes("status="),
      ),
    ).toBe(true);
    vm.openRequirementDrawer();
    vm.openOfferingDrawer();
    expect(vm.requirementForm).toMatchObject({
      curriculumModuleId: "",
      requiredCurriculumModuleId: "",
    });
    expect(vm.offeringForm.curriculumModuleId).toBe("");
    wrapper.unmount();
  });
  it("clears a self-referential prerequisite and reports only current rule errors", async () => {
    const wrapper = await render();
    const vm = wrapper.vm as any;
    vm.openRequirementDrawer();
    vm.requirementForm.curriculumModuleId = vm.requirementForm.requiredCurriculumModuleId;
    await flushPromises();
    expect(vm.requirementForm.requiredCurriculumModuleId).toBe("");
    request.mockRejectedValueOnce(new Error("offline"));
    await vm.loadRules();
    await vm.loadRules();
    await flushPromises();
    expect(showError).toHaveBeenCalledTimes(1);
    expect(vm.loadError).toBe("");
    await wrapper.get('input[aria-label="Search requirements and offerings"]').setValue("CSC");
    await new Promise((resolve) => setTimeout(resolve, 275));
    await flushPromises();
    expect(
      request.mock.calls.some(
        ([path]) => path.includes("registrationRequirements?") && path.includes("search=CSC"),
      ),
    ).toBe(true);
    wrapper.unmount();
  });
  it.each([true, false])("ignores obsolete programme versions (error=%s)", async (rejected) => {
    const wrapper = await render();
    const vm = wrapper.vm as any;
    let complete = () => {};
    request.mockImplementation((url: string) =>
      url.includes("programmeVersions")
        ? new Promise((resolve, reject) => {
            complete = () =>
              rejected ? reject(new Error("offline")) : resolve({ items: [{ id: "obsolete" }] });
          })
        : Promise.resolve({ items: [] }),
    );
    vm.selectedProgrammeId = "expired";
    await flushPromises();
    vm.selectedProgrammeId = "";
    await flushPromises();
    complete();
    await flushPromises();
    expect(vm.selectedVersionId).toBe("");
    expect(showError).not.toHaveBeenCalled();
    wrapper.unmount();
  });
});
