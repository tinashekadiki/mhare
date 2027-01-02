// Author: Tinashe K
import { lookupPage } from "../../../../tests/unit/support/academic-lookup";
import { interactiveTableStubs } from "../../../../tests/unit/support/operational-page";
import { operationalStubs } from "../../../../tests/unit/support/operational-page";
import { enableAutoUnmount, flushPromises, mount } from "@vue/test-utils";
import { computed, defineComponent, onMounted, reactive, ref, watch } from "vue";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import ProgrammeRules from "@emhare/portal-shell/components/domain/academic/EmhareProgrammeRegistrationRules.vue";
import AcademicRegistrationRules from "../../pages/operations/academic-registration-rules.vue";

enableAutoUnmount(afterEach);

const { fire } = vi.hoisted(() => ({ fire: vi.fn() }));
vi.mock("sweetalert2", () => ({ default: { fire } }));
const request = vi.fn();
const showError = vi.fn();
const notify = vi.fn();
const hasPermission = vi.fn(() => true);

const route = reactive({ query: {} as { programmeId?: string } });

const overview = ref({
  programmes: [{ id: "programme-1", code: "BCS", name: "Computer Science", status: "ACTIVE" }],
  academicPeriods: [{ id: "period-1", code: "2026-S1", name: "Semester 1", status: "OPEN" }],
});

const global = {
  stubs: {
    ...interactiveTableStubs,
    NuxtLink: defineComponent({ props: ["to"], template: "<a><slot/></a>" }),
    UDashboardPanel: defineComponent({
      template: "<main><slot name='header'/><slot name='body'/><slot/></main>",
    }),
    EmhareCompactRecordLink: defineComponent({ inheritAttrs: false, template: "<slot/>" }),
    UTabs: defineComponent({
      inheritAttrs: false,
      props: ["modelValue", "items"],
      emits: ["update:modelValue"],
      template: `<nav><button v-for="item in items" :key="item.value" role="tab"
            @click="$emit('update:modelValue', item.value)">{{ item.label }}</button></nav>
            <slot name="content" :item="items.find(item => item.value === modelValue)"/>`,
    }),
    UButton: defineComponent({
      props: ["label"],
      emits: ["click"],
      template: "<button @click='$emit(`click`)'>{{label}}</button>",
    }),
    UFormField: defineComponent({ template: "<label><slot/></label>" }),
    UPopover: operationalStubs.UPopover,
    UInput: operationalStubs.UInput,
    USelect: operationalStubs.USelect,
    USelectMenu: operationalStubs.USelectMenu,
    UTextarea: true,
    EmhareStatusPill: true,
    EmhareRecordDrawer: defineComponent({
      props: ["open"],
      template: "<aside v-if='open'><slot name='body'/><slot name='footer'/></aside>",
    }),
  },
};
async function renderRegister() {
  const wrapper = mount(AcademicRegistrationRules, { attachTo: document.body, global });
  await flushPromises();
  return wrapper;
}

async function render(
  programme: { id: string; code: string; name: string } = overview.value.programmes[0]!,
) {
  const wrapper = mount(ProgrammeRules, { props: { programme }, attachTo: document.body, global });
  await flushPromises();
  return wrapper;
}

async function switchTab(wrapper: Awaited<ReturnType<typeof render>>, label: string) {
  const tab = wrapper.findAll('[role="tab"]').find((button) => button.text() === label);
  expect(tab, label).toBeDefined();
  await tab!.trigger("click");
  await flushPromises();
}

beforeEach(() => {
  vi.resetAllMocks();
  route.query = {};
  vi.stubGlobal("useRoute", () => route);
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
  it("starts with a searchable programme register and waits for selection before fetching rules", async () => {
    const wrapper = await renderRegister();
    expect(wrapper.get("table").text()).toContain("Computer Science");
    expect(wrapper.find('[role="tab"]').exists()).toBe(false);
    expect(wrapper.find('[aria-label="Curriculum version"]').exists()).toBe(false);
    expect(request.mock.calls.map(([url]) => url)).toEqual([
      expect.stringContaining("/registers/programmes?"),
    ]);
    await wrapper.get('[aria-label="Search programmes"]').setValue("BCS");
    await vi.waitFor(() => expect(request.mock.calls.at(-1)?.[0]).toContain("search=BCS"));
  });

  it("opens the chosen row, returns to its filtered register, and handles a missing programme", async () => {
    const navigate = vi.fn();
    vi.stubGlobal("navigateTo", navigate);
    const wrapper = await renderRegister();
    const page = wrapper.vm as any;
    page.selectProgramme(new Event("click"), { original: overview.value.programmes[0] });
    expect(navigate).toHaveBeenCalledWith({
      path: "/operations/academic-registration-rules",
      query: { programmeId: "programme-1" },
    });
    route.query = { programmeId: "programme-1" };
    await flushPromises();
    expect(wrapper.get("h1").text()).toBe("BCS · Computer Science");
    expect(request.mock.calls.some(([path]) => path.includes("programmeId=programme-1"))).toBe(
      true,
    );
    route.query = {};
    await flushPromises();
    expect(wrapper.find('[role="tab"]').exists()).toBe(false);
    expect(
      request.mock.calls.filter(([path]) => path.includes("/registers/programmes?")),
    ).toHaveLength(1);
    route.query = { programmeId: "unknown" };
    await flushPromises();
    expect(wrapper.get('[role="alert"]').text()).toBe("Programme not found.");
  });

  it("distinguishes empty and filtered programme registers", async () => {
    request.mockResolvedValue({ items: [], totalElements: 0 });
    const wrapper = await renderRegister();
    expect(wrapper.text()).toContain("No programmes available.");
    await wrapper.get('[aria-label="Search programmes"]').setValue("Unknown");
    await vi.waitFor(() => expect(wrapper.text()).toContain("No matching programmes."));
  });
  it("lets staff retry a failed programme list", async () => {
    request.mockRejectedValueOnce(new Error("Catalogue unavailable"));
    const wrapper = await renderRegister();
    expect(wrapper.get('[role="alert"]').text()).toContain("Catalogue unavailable");
    await wrapper.get('[role="alert"] button').trigger("click");
    await flushPromises();
    expect(wrapper.text()).toContain("Computer Science");
  });

  it("reports errors for direct links without selecting the first programme", async () => {
    route.query = { programmeId: "unavailable" };
    request.mockRejectedValueOnce(new Error("Programme unavailable"));
    const wrapper = await renderRegister();
    expect(wrapper.get('[role="alert"]').text()).toBe("Programme unavailable");
    expect(request.mock.calls[0]![0]).toContain("id=unavailable");
    route.query = {};
    await flushPromises();
    expect(wrapper.get("table").text()).toContain("Computer Science");
  });

  it.each([true, false])("ignores stale programme lookups on return (error=%s)", async (failed) => {
    const pending = Promise.withResolvers<unknown>();
    request.mockReturnValueOnce(pending.promise);
    route.query = { programmeId: "old" };
    const wrapper = await renderRegister();
    expect(wrapper.text()).toContain("Loading programme");
    route.query = {};
    await flushPromises();
    if (failed) pending.reject(new Error("offline"));
    else pending.resolve({ items: overview.value.programmes });
    await flushPromises();
    expect((wrapper.vm as any).selectedProgramme).toBeUndefined();
    expect((wrapper.vm as any).programmeError).toBe("");
  });

  it("keeps each table's search, filters and draft action in its own tab", async () => {
    const wrapper = await render();
    expect(wrapper.findAll("table")).toHaveLength(1);
    expect(wrapper.find(".emhare-page-banner").exists()).toBe(false);
    expect(wrapper.find('[aria-label="Academic period"]').exists()).toBe(false);
    expect(wrapper.text()).toContain("Add requirement");
    expect(wrapper.text()).not.toContain("Actions");
    expect(wrapper.text()).not.toContain("Add offering policy");
    expect(request.mock.calls.some(([path]) => path.includes("registrationOfferings"))).toBe(false);
    await wrapper.get('[aria-label="Search requirements"]').setValue("CSC");
    await vi.waitFor(() => expect(wrapper.text()).toContain("No matching requirements"));
    await switchTab(wrapper, "Offering policies");
    expect(wrapper.findAll("table")).toHaveLength(1);
    expect(wrapper.text()).toContain("Add offering policy");
    expect(wrapper.text()).not.toContain("Add requirement");
    expect(wrapper.get<HTMLSelectElement>('[aria-label="Academic period"]').element.value).toBe(
      "period-1",
    );
    const offeringSearch = wrapper.get<HTMLInputElement>('[aria-label="Search offering policies"]');
    expect(offeringSearch.element.value).toBe("");
    request.mockClear();
    await offeringSearch.setValue("MAT");
    await vi.waitFor(() => expect(wrapper.text()).toContain("No matching offering policies"));
    expect(request.mock.calls.map(([path]) => path)).toEqual([
      expect.stringMatching(/registrationOfferings.*academicPeriodId=period-1.*search=MAT/),
    ]);
    await switchTab(wrapper, "Module requirements");
    expect(wrapper.get<HTMLInputElement>('[aria-label="Search requirements"]').element.value).toBe(
      "CSC",
    );
    expect(wrapper.get("h1").text()).toBe("BCS · Computer Science");
    expect(wrapper.find('[aria-label="Programme"]').exists()).toBe(false);
    await switchTab(wrapper, "Offering policies");
    expect(
      wrapper.get<HTMLInputElement>('[aria-label="Search offering policies"]').element.value,
    ).toBe("MAT");
    wrapper.unmount();
  });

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
    expect(wrapper.text()).toContain("Actions");
    expect(wrapper.text()).toContain("Pass mark ≥ 50%");
    expect(wrapper.text()).toContain("Selected together");
    expect(wrapper.text()).not.toContain("Timetable");
    fire.mockResolvedValue({ isConfirmed: false });
    await wrapper.get('[aria-label="Activate"]').trigger("click");
    expect(fire).toHaveBeenCalledWith(
      expect.objectContaining({ title: "Activate this Module requirement?" }),
    );
    await switchTab(wrapper, "Offering policies");
    expect(wrapper.text()).not.toContain("Selected together");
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
    expect(wrapper.text()).not.toContain("Actions");
    await switchTab(wrapper, "Offering policies");
    expect(wrapper.text()).not.toContain("Add offering policy");
    expect(wrapper.text()).not.toContain("Actions");
    expect(labels).not.toContain("Activate");
  });

  it.each([["programmeVersions", "Programme versions could not be loaded"]])(
    "reports request failure for %s",
    async (resource, message) => {
      request.mockImplementation(async (url: string) => {
        if (url.includes("/" + resource + "?")) throw new Error("Unavailable");
        return lookupPage(url, overview.value);
      });
      const wrapper = await render();
      expect(showError).toHaveBeenCalledWith(message, "Unavailable");
      wrapper.unmount();
    },
  );
  it("refreshes curriculum without offerings when no academic period is selected", async () => {
    const wrapper = await render();
    const vm = wrapper.vm as unknown as Record<string, any>;
    await switchTab(wrapper, "Offering policies");
    request.mockClear();
    await wrapper.get('[aria-label="Academic period"]').setValue("");
    expect(vm.selectedAcademicPeriodId).toBeFalsy();
    await flushPromises();

    expect(vm.offerings.items).toEqual([]);
    expect(wrapper.text()).toContain("Select an academic period");
    expect(wrapper.get("table").isVisible()).toBe(false);
    expect(
      wrapper
        .findAll("button")
        .find((button) => button.text() === "Add offering policy")!
        .attributes("disabled"),
    ).toBeDefined();
    expect(
      request.mock.calls.some(([url]) => String(url).includes("/registers/registrationOfferings")),
    ).toBe(false);

    request.mockClear();
    await wrapper.get('[aria-label="Curriculum version"]').setValue("");
    expect(vm.selectedVersionId).toBeFalsy();
    await vm.loadRules();
    expect(request.mock.calls.filter(([, options]) => options?.method === "POST")).toEqual([]);
  });

  it("keeps requirements usable when the suggested period fails to load", async () => {
    const wrapper = await render();
    request.mockRejectedValueOnce(new Error("Period service unavailable"));
    await switchTab(wrapper, "Offering policies");
    expect(showError).toHaveBeenCalledWith(
      "Academic periods could not be loaded",
      "Period service unavailable",
    );
    expect(wrapper.text()).toContain("Select an academic period");
    expect(wrapper.get("table").isVisible()).toBe(false);
    await switchTab(wrapper, "Module requirements");
    expect(wrapper.text()).toContain("No requirements for this curriculum.");
    wrapper.unmount();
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

    await switchTab(wrapper, "Offering policies");
    vm.openRequirementDrawer();
    vm.openOfferingDrawer();
    await flushPromises();
    await wrapper.findAll('select[aria-label="Module"]').at(-1)!.setValue("curriculum-2");
    expect(vm.offeringForm.curriculumModuleId).toBe("curriculum-2");
    await wrapper.get('[aria-label="Day of week"]').setValue("TUESDAY");
    await wrapper.get('[aria-label="Start time"]').setValue("09:00");
    await wrapper.get('[aria-label="End time"]').setValue("11:00");
    await wrapper.get('input[placeholder="Unlimited"]').setValue("30");
    expect(vm.offeringForm.capacityLimit).toBe(30);
    expect(vm.offeringForm.timetableSlots).toEqual([
      { dayOfWeek: "TUESDAY", startsAt: "09:00", endsAt: "11:00" },
    ]);
    await wrapper
      .findAll("button")
      .find((button) => button.text() === "Add slot")!
      .trigger("click");

    expect(vm.requirementForm.curriculumModuleId).toBe("curriculum-1");
    expect(vm.requirementForm.requiredCurriculumModuleId).toBe("curriculum-2");
    expect(vm.requirementDrawerOpen).toBe(true);
    expect(vm.offeringDrawerOpen).toBe(true);
    expect(vm.offeringForm.timetableSlots).toHaveLength(2);
    await wrapper.findAll('[aria-label="Remove timetable slot"]')[0]!.trigger("click");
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
    await switchTab(wrapper, "Offering policies");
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

    await switchTab(wrapper, "Offering policies");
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
    const wrapper = await render({ id: "empty", code: "AEROV", name: "Engineering" });
    const vm = wrapper.vm as any;
    expect(vm.selectedAcademicPeriodId).toBe("");
    expect(vm.selectedVersionId).toBe("");
    expect(wrapper.text()).toContain("No curriculum versions");
    expect(wrapper.get("table").isVisible()).toBe(false);
    expect(wrapper.get('[aria-label="Search requirements"]').isVisible()).toBe(false);
    expect(wrapper.text()).toContain("Open curriculum");
    expect(
      wrapper
        .findAll("button")
        .find((button) => button.text() === "Add requirement")!
        .attributes("disabled"),
    ).toBeDefined();
    expect(
      request.mock.calls.some(
        ([url]) =>
          url.includes("programmeVersions") &&
          url.includes("programmeId=empty") &&
          !url.includes("status="),
      ),
    ).toBe(true);
    await switchTab(wrapper, "Offering policies");
    vm.openRequirementDrawer();
    vm.openOfferingDrawer();
    expect(vm.requirementForm).toMatchObject({
      curriculumModuleId: "",
      requiredCurriculumModuleId: "",
    });
    expect(vm.offeringForm.curriculumModuleId).toBe("");
    wrapper.unmount();
  });
  it("keeps curriculum setup links out of the read-only view", async () => {
    hasPermission.mockReturnValue(false);
    request.mockImplementation(async (url: string) => lookupPage(url, overview.value));
    const wrapper = await render();
    expect(wrapper.text()).toContain("No curriculum versions");
    expect(wrapper.text()).not.toContain("Open curriculum");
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
    await wrapper.get('input[aria-label="Search requirements"]').setValue("CSC");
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
      url.includes("programmeId=expired")
        ? new Promise((resolve, reject) => {
            complete = () =>
              rejected ? reject(new Error("offline")) : resolve({ items: [{ id: "obsolete" }] });
          })
        : Promise.resolve({ items: [] }),
    );
    await wrapper.setProps({ programme: { id: "expired", code: "OLD", name: "Expired" } });
    await flushPromises();
    await wrapper.setProps({ programme: { id: "current", code: "NEW", name: "Current" } });
    await flushPromises();
    complete();
    await flushPromises();
    expect(vm.selectedVersionId).toBe("");
    expect(showError).not.toHaveBeenCalled();
    wrapper.unmount();
  });
});
