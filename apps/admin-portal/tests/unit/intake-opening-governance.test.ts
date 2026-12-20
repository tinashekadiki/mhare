// Author: Tinashe K

import { flushPromises, mount, type VueWrapper } from "@vue/test-utils";
import { defineComponent, ref } from "vue";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import IntakeOpening from "../../pages/operations/academic-calendar/intakes/[intakeId].vue";
import { campusStubs } from "../../../../tests/unit/support/campus-page";
import {
  clickButton,
  operationalContext,
  setField,
} from "../../../../tests/unit/support/operational-page";

const SelectMenu = defineComponent({
  props: { modelValue: null, items: Array, disabled: Boolean, multiple: Boolean },
  emits: ["update:modelValue"],
  methods: {
    changed(event: Event) {
      if (!this.multiple) {
        this.$emit("update:modelValue", (event.target as HTMLSelectElement).value);
        return;
      }
      this.$emit(
        "update:modelValue",
        Array.from((event.target as HTMLSelectElement).selectedOptions, (option) => option.value),
      );
    },
  },
  template:
    '<select :multiple="multiple" :disabled="disabled" :value="modelValue" @change="changed"><option v-if="!multiple" value="">Choose</option><option v-for="item in items" :key="item.value" :value="item.value">{{item.label}}</option></select>',
});
const GuidedAction = defineComponent({
  props: ["label", "guidanceInstructions", "guidanceActionLabel"],
  emits: ["click", "guidance-action"],
  template:
    '<div><p v-for="instruction in guidanceInstructions" :key="instruction">{{instruction}}</p><button @click="$emit(\'click\')">{{label}}</button><button v-if="guidanceActionLabel" @click="$emit(\'guidance-action\')">{{guidanceActionLabel}}</button></div>',
});
const AcademicSelectStub = defineComponent({
  props: {
    resource: { type: String, default: "programmes" },
    modelValue: null,
    disabled: Boolean,
    multiple: Boolean,
    params: Object,
    label: String,
  },
  emits: ["update:modelValue", "selected"],
  computed: {
    isMultiple(): boolean {
      return this.multiple || this.resource === "programmes";
    },
    rows(): any[] {
      return (overview.value?.[this.resource] ?? []).filter(
        (item: any) =>
          item.status !== "ARCHIVED" &&
          (!this.isMultiple || item.status === "ACTIVE" || this.modelValue.includes(item.id)) &&
          (!this.params?.programmeLevelIds ||
            this.params.programmeLevelIds.split(",").includes(item.programmeLevelId)),
      );
    },
  },
  methods: {
    changed(event: Event) {
      const node = event.target as HTMLSelectElement;
      const ids = Array.from(node.selectedOptions, (option) => option.value);
      const records = this.rows.filter((item) => ids.includes(item.id));
      this.$emit("update:modelValue", this.isMultiple ? ids : ids[0]);
      this.$emit("selected", this.isMultiple ? records : records[0]);
    },
  },
  template:
    '<select :multiple="isMultiple" :aria-label="label" :disabled="disabled" :value="modelValue" @change="changed"><option v-if="!isMultiple" value="">Choose</option><option v-for="item in rows" :key="item.id" :value="item.id">{{item.name}}</option></select>',
});
const stubs = {
  ...campusStubs,
  EmhareRemoteSelect: AcademicSelectStub,
  EmhareProgrammePicker: AcademicSelectStub,
  USelectMenu: SelectMenu,
  EmhareGuidedActionButton: GuidedAction,
  UDashboardToolbar: defineComponent({
    template: '<nav><slot name="left"/><slot name="right"/></nav>',
  }),
};
let context: ReturnType<typeof operationalContext>;
let wrapper: VueWrapper;
let routeId: string | string[] | undefined;
const overview = ref<any>(null);

let applicationTypes: any[];
let feeStructures: any[];
let routeConfigurations: any[];
let quotas: any[];
function existingIntake(overrides = {}) {
  return {
    id: "intake",
    code: "AUG-2026",
    name: "August 2026 intake",
    status: "DRAFT",
    academicYearId: "year",
    startsOn: "2026-08-01",
    endsOn: "2026-08-30",
    offerAcceptanceDeadline: "2026-09-01T21:59:59Z",
    registrationDate: "2026-09-02",
    orientationDate: "2026-09-03",
    commencementDate: "2026-09-04",
    maximumProgrammeChoices: 3,
    programmeLevels: [{ id: "level" }],
    specificProgrammes: [],
    version: 5,
    ...overrides,
  };
}
beforeEach(() => {
  context = operationalContext();
  routeId = "new";

  vi.stubGlobal("useEmhareAuth", () => ({ hasPermission: () => true }));
  vi.stubGlobal("useRoute", () => ({ params: { intakeId: routeId } }));

  overview.value = {
    academicYears: [
      {
        id: "year",
        name: "2026 academic year",
        status: "OPEN",
        startDate: "2026-01-01",
        endDate: "2026-12-31",
      },
      { id: "archived", name: "Old academic year", status: "ARCHIVED" },
    ],
    programmeLevels: [
      { id: "level", code: "UG", name: "Undergraduate", status: "ACTIVE" },
      { id: "inactive-level", code: "OLD", name: "Old level", status: "INACTIVE" },
    ],
    programmes: [
      { id: "science", code: "BSC", name: "Science", programmeLevelId: "level", status: "ACTIVE" },
      { id: "arts", code: "BA", name: "Arts", programmeLevelId: "level", status: "ACTIVE" },
      {
        id: "inactive",
        code: "OLD",
        name: "Inactive programme",
        programmeLevelId: "level",
        status: "INACTIVE",
      },
      {
        id: "other-level",
        code: "OTHER",
        name: "Other level programme",
        programmeLevelId: "inactive-level",
        status: "ACTIVE",
      },
    ],
    intakes: [],
  };
  applicationTypes = [
    {
      id: "type",
      code: "UNDERGRAD",
      name: "Undergraduate applications",
      active: true,
      requiresEmploymentHistory: false,
      requiresReferees: true,
      financeFeeStructureId: "fee",
      financeFeeStructureCode: "APP",
      financeFeeStructureName: "Application fee",
      version: 6,
    },
    { id: "ignored", code: "UNSUPPORTED", name: "Unsupported route", active: false },
  ];
  feeStructures = [
    {
      id: "fee",
      code: "APP",
      name: "Application fee",
      programmeLevelCode: "UG",
      applicantCategoryCode: "LOCAL",
      feeContext: "APPLICATION",
      status: "ACTIVE",
    },
    {
      id: "new-fee",
      code: "NEW",
      name: "New application fee",
      programmeLevelCode: "UG",
      applicantCategoryCode: null,
      feeContext: "APPLICATION",
      status: "ACTIVE",
    },
    {
      id: "retired",
      code: "RETIRED",
      name: "Retired application fee",
      feeContext: "APPLICATION",
      status: "RETIRED",
    },
    { id: "tuition", code: "TUITION", name: "Tuition", feeContext: "TUITION", status: "ACTIVE" },
  ];
  routeConfigurations = [
    {
      applicationTypeId: "type",
      code: "UNDERGRAD",
      name: "Undergraduate applications",
      active: true,
      readyForActivation: true,
      readinessBlockers: [],
      programmes: [
        { programmeId: "science", programmeCode: "BSC", programmeName: "Science" },
        { programmeId: "arts", programmeCode: "BA", programmeName: "Arts" },
      ],
      sections: [{ code: "PROFILE", required: true }],
      documents: [{ code: "ID", required: true }],
      feePolicyStatus: "FEE_STRUCTURE",
      version: 6,
    },
  ];
  quotas = [
    {
      id: "quota",
      quotaTypeCode: "GENERAL",
      programmeId: "science",
      programmeCode: "BSC",
      programmeName: "Science",
      capacity: 50,
      reservedCapacity: 5,
      version: 9,
    },
  ];
  context.request.mockImplementation(async (path: string, options?: any) => {
    if (
      path.startsWith("/api/academic/registers/") ||
      path.startsWith("/api/academic/lookups/academicYears")
    ) {
      const url = new URL(path, "https://example.test");
      const rows = (overview.value?.[url.pathname.split("/").at(-1)!] ?? []).filter(
        (row: any) =>
          (!url.searchParams.has("status") || url.searchParams.get("status") === row.status) &&
          row.status !== url.searchParams.get("excludeStatus") &&
          (!url.searchParams.has("id") || url.searchParams.get("id") === row.id),
      );
      return { items: rows, totalElements: rows.length };
    }
    if (path.endsWith("/coverage") || path.endsWith("/lookups/intake-programmes")) {
      const { programmeLevelIds, programmeIds, search, page, size } = options.body;
      const rows = overview.value.programmes.filter(
        (row: any) =>
          row.status === "ACTIVE" &&
          programmeLevelIds.includes(row.programmeLevelId) &&
          (!programmeIds.length || programmeIds.includes(row.id)) &&
          (!search || row.code.includes(search)),
      );
      if (!path.endsWith("/coverage"))
        return { items: rows.slice(page * size, (page + 1) * size), totalElements: rows.length };
      const routes = routeConfigurations
        .map((configuration) => {
          const programmes = rows.filter((row: any) =>
            configuration.programmes.some((mapping: any) => mapping.programmeId === row.id),
          );
          return {
            applicationType: applicationTypes.find(
              (type) => type.id === configuration.applicationTypeId,
            ),
            configuration,
            programmes,
            total: programmes.length,
            allCoveredByActive: routeConfigurations[0].active,
          };
        })
        .filter((item) => item.total);
      return {
        total: rows.length,
        capacity: 0,
        unassignedCode: rows.find(
          (row: any) => !routes.some((route) => route.programmes.includes(row)),
        )?.code,
        routes,
      };
    }
    if (path.includes("/programme-quotas?programmeIds=")) return quotas;
    if (options?.method) {
      if (path === "/api/academic/intakes" || path === "/api/academic/intakes/intake")
        return existingIntake({ version: 7, name: options.body.name });
      if (path.endsWith("/programme-quotas")) return options.body.quotas;
      if (path.endsWith("/open")) return existingIntake({ status: "OPEN", version: 8 });
      if (path.endsWith("/route-configuration"))
        return { ...routeConfigurations[0], version: 14, active: options.body.activate };
      if (path === "/api/admissions/application-types/type")
        return { ...applicationTypes[0], ...options.body, version: 13 };
      return {};
    }
    if (path === "/api/admissions/application-types") return applicationTypes;
    if (path.startsWith("/api/admissions/application-fee-structures?"))
      return { items: feeStructures, totalElements: feeStructures.length };
    if (path.endsWith("/programme-quotas")) return quotas;
    if (path.endsWith("/route-configuration"))
      return (
        routeConfigurations.find((configuration) =>
          path.includes(`/${configuration.applicationTypeId}/`),
        ) ?? {
          ...routeConfigurations[0],
          applicationTypeId: "ignored",
          code: "UNSUPPORTED",
          programmes: [],
          active: false,
        }
      );
    throw new Error(`Unexpected request ${path}`);
  });
});
afterEach(() => {
  wrapper?.unmount();
  vi.unstubAllGlobals();
});
async function render() {
  wrapper = mount(IntakeOpening, { global: { stubs, mocks: { navigateTo: context.navigateTo } } });
  await flushPromises();
}
async function validDetails() {
  await setField(wrapper, "Intake code", "AUG-2026");
  await setField(wrapper, "Applicant-facing name", "August 2026 intake");
  await setField(wrapper, "Applications open", "2026-08-01");
  await setField(wrapper, "Applications close", "2026-08-30");
  await setField(wrapper, "Offer acceptance deadline", "2026-09-01");
  await setField(wrapper, "Commencement date", "2026-09-04");
}
async function chooseLevels(ids = ["level"]) {
  await wrapper.get('[aria-label="Programme Levels"]').setValue(ids);
  await flushPromises();
}
async function routesStep() {
  await render();
  if (routeId === "new" || routeId === undefined || (Array.isArray(routeId) && !routeId.length))
    await validDetails();
  await clickButton(wrapper, "Continue to eligibility");
  if (!overview.value.intakes.length) await chooseLevels();
  await clickButton(wrapper, "Continue to routes and fees");
}
async function quotasStep() {
  await routesStep();
  await clickButton(wrapper, "Continue to Programme quotas");
}
async function reviewStep() {
  await quotasStep();
  for (const input of wrapper.findAll('input[aria-label$="total capacity"]'))
    await input.setValue(100);
  await flushPromises();
  await clickButton(wrapper, "Review admissions opening");
  await setField(wrapper, "Opening reason", "  Approved admissions readiness  ");
}
function writes() {
  return context.request.mock.calls.filter(
    ([path, options]) =>
      options?.method &&
      !path.endsWith("/coverage") &&
      !path.endsWith("/lookups/intake-programmes"),
  );
}
async function revisitStep(label: string) {
  const button = wrapper
    .findAll('[aria-label="Intake setup progress"] button')
    .find((button) => button.text().includes(label));
  await button!.trigger("click");
  await flushPromises();
}

describe("intake date and eligibility governance", () => {
  it("starts a new intake in the open year, hides archived years and blocks skipping stages", async () => {
    await render();
    expect(wrapper.text()).toContain("Create and open an intake");
    expect(
      (wrapper.get('[data-label="Academic year"] select').element as HTMLSelectElement).value,
    ).toBe("year");
    expect(wrapper.get('[data-label="Academic year"]').text()).not.toContain("Old academic year");
    await clickButton(wrapper, "Continue to eligibility");
    expect(wrapper.text()).toContain("Define the intake");
    expect(
      wrapper.findAll('[aria-label="Intake setup progress"] button')[1]!.attributes("disabled"),
    ).toBeDefined();
  });
  it.each([
    ["Applications close", "2026-07-31", "end date"],
    ["Offer acceptance deadline", "", "offer acceptance deadline"],
    ["Commencement date", "", "commencement date"],
    ["Registration date", "2026-09-05", "Registration cannot"],
    ["Orientation date", "2026-09-05", "Orientation cannot"],
    ["Applications open", "2025-12-31", "Keep the application window"],
    ["Applications close", "2027-01-01", "Keep the application window"],
    ["Maximum Programme choices", "0", "between 1 and 20"],
    ["Maximum Programme choices", "21", "between 1 and 20"],
  ] as const)("blocks invalid %s=%s before advancing", async (label, value, message) => {
    await render();
    await validDetails();
    await setField(wrapper, label, value);
    await clickButton(wrapper, "Continue to eligibility");
    expect(wrapper.text()).toContain(message);
    expect(wrapper.text()).toContain("Define the intake");
    expect(writes()).toHaveLength(0);
  });
  it.each([[], undefined])(
    "handles absent intake parameter %j and an empty academic catalogue",
    async (id) => {
      routeId = id;
      overview.value = null;
      await render();
      expect(wrapper.text()).toContain("Create and open an intake");
      expect(wrapper.findAll('[data-label="Academic year"] option')).toHaveLength(1);
      await clickButton(wrapper, "Continue to eligibility");
      expect(wrapper.text()).toContain("Complete the academic year");
    },
  );
  it("uses the first available year when no open year exists", async () => {
    overview.value.academicYears = [
      {
        id: "draft-year",
        name: "Draft year",
        status: "DRAFT",
        startDate: "2026-01-01",
        endDate: "2026-12-31",
      },
    ];
    await render();
    expect(
      (wrapper.get('[data-label="Academic year"] select').element as HTMLSelectElement).value,
    ).toBe("draft-year");
  });
  it.each(["missing", "OPEN"])("refuses unavailable or non-draft intake %s", async (status) => {
    routeId = ["intake", "ignored"];
    if (status !== "missing") overview.value.intakes = [existingIntake({ status })];
    await render();
    expect(wrapper.text()).toContain("Intake setup unavailable");
    expect(wrapper.text()).toContain(
      status === "missing" ? "no longer exists" : "Only draft intakes",
    );
    expect(context.request).toHaveBeenCalledExactlyOnceWith(
      "/api/academic/registers/intakes?page=0&size=1&id=intake",
    );
  });
  it("shows initial loading and reports Academic Setup failures", async () => {
    let reject!: (error: Error) => void;
    context.request.mockImplementationOnce(
      () =>
        new Promise((_resolve, fail) => {
          reject = fail;
        }),
    );
    await render();
    expect(wrapper.text()).toContain("Loading intake configuration…");
    reject(new Error("Academic Setup unavailable"));
    await flushPromises();
    expect(wrapper.text()).toContain("Academic Setup unavailable");
  });
  it("retains selected inactive programme references while filtering unselected inactive records", async () => {
    routeId = "intake";
    overview.value.intakes = [
      existingIntake({
        programmeLevels: [{ id: "level" }, { id: "inactive-level" }],
        specificProgrammes: [{ id: "inactive", programmeLevelId: "level" }],
      }),
    ];
    await render();
    await clickButton(wrapper, "Continue to eligibility");
    expect(wrapper.get('[aria-label="Programme Levels"]').text()).toContain("Old level");
    expect(wrapper.get('[aria-label="Specific Programmes"]').text()).toContain(
      "Inactive programme",
    );
    expect(wrapper.text()).toContain("Only the 1 selected Programme will be available.");
    await chooseLevels(["inactive-level"]);
    expect(
      wrapper.get('[aria-label="Specific Programmes"]').findAll("option:checked"),
    ).toHaveLength(0);
    expect(wrapper.text()).toContain("Programme Level coverage");
  });
  it("requires a level and clears stale programme whitelists when their level is removed", async () => {
    await render();
    await validDetails();
    await clickButton(wrapper, "Continue to eligibility");
    await clickButton(wrapper, "Continue to routes and fees");
    expect(wrapper.text()).toContain("Select at least one Programme Level");
    expect(wrapper.get('[aria-label="Specific Programmes"]').attributes("disabled")).toBeDefined();
    await chooseLevels();
    expect(wrapper.get('[aria-label="Specific Programmes"]').text()).not.toContain(
      "Inactive programme",
    );
    await wrapper.get('[aria-label="Specific Programmes"]').setValue(["science"]);
    await wrapper.get('[aria-label="Specific Programmes"]').setValue(["science", "arts"]);
    expect(wrapper.text()).toContain("Only the 2 selected Programmes will be available.");
    await chooseLevels([]);
    expect(
      wrapper.get('[aria-label="Specific Programmes"]').findAll("option:checked"),
    ).toHaveLength(0);
  });
  it("loads optional draft dates safely and keeps setup blocked until required dates are completed", async () => {
    routeId = "intake";
    overview.value.intakes = [
      existingIntake({
        offerAcceptanceDeadline: null,
        registrationDate: null,
        orientationDate: null,
        commencementDate: null,
      }),
    ];
    await render();
    expect(
      (wrapper.get('[data-label="Offer acceptance deadline"] input').element as HTMLInputElement)
        .value,
    ).toBe("");
    await clickButton(wrapper, "Continue to eligibility");
    expect(wrapper.text()).toContain("Set the offer acceptance deadline");
  });
});

describe("intake route coverage and capacity safeguards", () => {
  it("searches quotas on the server, retries failures and ignores stale matches", async () => {
    await routesStep();
    context.request.mockRejectedValueOnce(new Error("Quota service offline"));
    await clickButton(wrapper, "Continue to Programme quotas");
    expect(wrapper.text()).toContain("Quota service offline");
    await clickButton(wrapper, "Retry quotas");
    expect(wrapper.get('[aria-label="BSC total capacity"]')).toBeDefined();
    let resolveStale!: (response: any) => void;
    context.request.mockImplementationOnce(
      () =>
        new Promise((resolve) => {
          resolveStale = resolve;
        }),
    );
    vi.useFakeTimers({ toFake: ["setTimeout", "clearTimeout"] });
    try {
      const field = wrapper.get('[aria-label="Search eligible programmes"]');
      await field.setValue("BSC");
      await vi.advanceTimersByTimeAsync(300);
      await field.setValue("BA");
      await vi.advanceTimersByTimeAsync(300);
      resolveStale({ items: [], totalElements: 0 });
      await vi.advanceTimersByTimeAsync(0);
      expect(wrapper.find('[aria-label="BSC total capacity"]').exists()).toBe(false);
      expect(wrapper.get('[aria-label="BA total capacity"]')).toBeDefined();
      await field.setValue("NONE");
      await vi.advanceTimersByTimeAsync(300);
      expect(wrapper.text()).toContain("No eligible programmes match this search.");
    } finally {
      vi.useRealTimers();
    }
  });

  it("drops edits outside refined coverage and skips unchanged quotas", async () => {
    await quotasStep();
    await wrapper.get('[aria-label="BSC total capacity"]').setValue("45");
    await wrapper.get('[aria-label="BA total capacity"]').setValue("90");
    await wrapper.get('[aria-label="BA total capacity"]').setValue("0");
    await revisitStep("Programme eligibility");
    await wrapper.get('[aria-label="Specific Programmes"]').setValue(["arts"]);
    await clickButton(wrapper, "Continue to routes and fees");
    await clickButton(wrapper, "Continue to Programme quotas");
    await clickButton(wrapper, "Review admissions opening");
    await setField(wrapper, "Opening reason", "A revised programme scope");
    await clickButton(wrapper, "Save draft");
    expect(writes().map(([path]) => path)).toEqual(["/api/academic/intakes"]);
  });
  it("keeps edited capacities across quota pages and sends just the changed rows", async () => {
    const more = Array.from({ length: 25 }, (_, i) => ({
      id: "extra" + i,
      code: "X" + i,
      name: "Extra " + i,
      programmeLevelId: "level",
      status: "ACTIVE",
    }));
    overview.value.programmes.push(...more);
    routeConfigurations[0].programmes.push(...more.map((row) => ({ programmeId: row.id })));
    await quotasStep();
    expect(wrapper.findAll('input[aria-label$="total capacity"]')).toHaveLength(25);
    await wrapper.get('[aria-label="BSC total capacity"]').setValue("12");
    await clickButton(wrapper, "Next programmes");
    expect(wrapper.findAll('input[aria-label$="total capacity"]')).toHaveLength(2);
    await wrapper.get('[aria-label="X24 total capacity"]').setValue("34");
    await clickButton(wrapper, "Previous programmes");
    expect(
      (wrapper.get('[aria-label="BSC total capacity"]').element as HTMLInputElement).value,
    ).toBe("12");
    await clickButton(wrapper, "Review admissions opening");
    await setField(wrapper, "Opening reason", "Planning capacity changes");
    await clickButton(wrapper, "Save draft");
    expect(writes()[1]![1].body.quotas.map((item: any) => item.capacity)).toEqual([12, 34]);
  });
  it("uses a configured research route and ignores a draft alternative covering the same programme", async () => {
    applicationTypes[0].code = "RESEARCH";
    routeConfigurations[0].code = "RESEARCH";
    routeConfigurations.push({
      ...routeConfigurations[0],
      applicationTypeId: "ignored",
      code: "UNSUPPORTED",
      active: false,
    });
    await quotasStep();
    expect(wrapper.find('[aria-label="BSC total capacity"]').exists()).toBe(true);
    expect(context.request).toHaveBeenCalledWith(
      "/api/admissions/intakes/coverage",
      expect.objectContaining({ method: "POST" }),
    );
    expect(writes()).toEqual([]);
  });

  it("shows the published fee policy and thresholds without a second route editor", async () => {
    await routesStep();
    expect(wrapper.text()).toContain("Application fee");
    expect(wrapper.text()).toContain("Required references");
    expect(wrapper.find('[aria-label="UNDERGRAD fee policy"]').exists()).toBe(false);
    expect(context.request).toHaveBeenCalledWith(
      "/api/admissions/intakes/coverage",
      expect.objectContaining({ method: "POST" }),
    );
  });
  it("reports missing programme-to-route mappings and links to their owning setup", async () => {
    routeConfigurations[0].programmes = [];
    await routesStep();
    expect(wrapper.text()).toContain("BSC has no application route");
    await clickButton(wrapper, "Continue to Programme quotas");
    expect(wrapper.text()).toContain("Confirm routes and application fees");
    await clickButton(wrapper, "Open Application Types");
    expect(context.navigateTo).toHaveBeenCalledWith("/operations/application-types");
  });
  it("requires an active programme within the selected level", async () => {
    overview.value.programmes = [];
    await routesStep();
    expect(wrapper.text()).toContain("Select at least one active Programme");
    await clickButton(wrapper, "Continue to Programme quotas");
    expect(wrapper.text()).toContain("Confirm routes and application fees");
  });
  it("surfaces opening configuration failures without concealing the intake form", async () => {
    const original = context.request.getMockImplementation()!;
    context.request.mockImplementation(async (path: string, options?: any) => {
      if (path.endsWith("/coverage")) throw new Error("Admissions configuration offline");
      return original(path, options);
    });
    await routesStep();
    expect(wrapper.text()).toContain("Admissions configuration unavailable");
    expect(wrapper.text()).toContain("Admissions configuration offline");
    await clickButton(wrapper, "Continue to Programme quotas");
    expect(wrapper.text()).toContain("Confirm routes and application fees");
  });
  it("names the owner and missing setup on a route that cannot open", async () => {
    routeConfigurations[0].readinessBlockers = ["required document threshold missing"];
    await routesStep();
    expect(wrapper.text()).toContain(
      "Admissions must resolve UNDERGRAD in Application Types: required document threshold missing",
    );
  });
  it.each(["FEE_FREE", "UNCONFIGURED"])("uses the published fee decision %s", async (policy) => {
    applicationTypes[0].financeFeeStructureId = null;
    routeConfigurations[0].feePolicyStatus = policy;
    await routesStep();
    await clickButton(wrapper, "Continue to Programme quotas");
    if (policy === "FEE_FREE")
      expect(wrapper.text()).toContain("Planning and reassignment capacity");
    else expect(wrapper.text()).toContain("UNDERGRAD needs an active Finance fee");
  });
  it.each([
    ["BSC total capacity", "-1"],
    ["BSC total capacity", "1.5"],
    ["BSC reserved capacity", "-1"],
    ["BSC reserved capacity", "0.5"],
    ["BSC reserved capacity", "101"],
  ] as const)("blocks invalid quota %s=%s", async (label, value) => {
    await quotasStep();
    await wrapper.get('[aria-label="BSC total capacity"]').setValue("100");
    await wrapper.get('[aria-label="BA total capacity"]').setValue("100");
    await wrapper.get(`[aria-label="${label}"]`).setValue(value);
    await clickButton(wrapper, "Review admissions opening");
    expect(wrapper.text()).toContain("Enter a valid total and reserved capacity for BSC.");
    expect(wrapper.text()).toContain("Set Programme planning quotas");
  });
  it("preserves existing quotas when coverage is refined and rebuilds newly included programme rows", async () => {
    routeId = "intake";
    overview.value.intakes = [existingIntake()];
    await quotasStep();
    expect(
      (wrapper.get('[aria-label="BSC total capacity"]').element as HTMLInputElement).value,
    ).toBe("50");
    expect(
      (wrapper.get('[aria-label="BA total capacity"]').element as HTMLInputElement).value,
    ).toBe("0");
    await revisitStep("Programme eligibility");
    await wrapper.get('[aria-label="Specific Programmes"]').setValue(["science"]);
    await clickButton(wrapper, "Continue to routes and fees");
    expect(wrapper.text()).toContain("1 Programme");
    await clickButton(wrapper, "Continue to Programme quotas");
    expect(wrapper.find('[aria-label="BA total capacity"]').exists()).toBe(false);
    expect(
      (wrapper.get('[aria-label="BSC total capacity"]').element as HTMLInputElement).value,
    ).toBe("50");
    await clickButton(wrapper, "Back");
    expect(wrapper.text()).toContain("Confirm routes and application fees");
  });
});

describe("audited intake draft and opening persistence", () => {
  it("opens with a published route and no capacity without changing shared setup", async () => {
    applicationTypes[0].active = true;
    routeConfigurations[0].active = true;
    await quotasStep();
    await clickButton(wrapper, "Review admissions opening");
    await setField(wrapper, "Opening reason", "Reuse the published intake route");
    await clickButton(wrapper, "Create and open intake");
    expect(writes().map(([path]) => path)).toEqual([
      "/api/academic/intakes",
      "/api/academic/intakes/intake/open",
    ]);
  });

  it.each([false, true])(
    "creates a governed intake with open=%s after route and quota configuration",
    async (open) => {
      await reviewStep();
      expect(wrapper.text()).toContain("Ready to open applications");
      await clickButton(wrapper, open ? "Create and open intake" : "Save draft");
      const calls = writes();
      expect(calls[0]).toEqual([
        "/api/academic/intakes",
        {
          method: "POST",
          body: expect.objectContaining({
            academicYearId: "year",
            code: "AUG-2026",
            offerAcceptanceDeadline: "2026-09-01T21:59:59Z",
            registrationDate: null,
            orientationDate: null,
            maximumProgrammeChoices: 3,
            programmeLevelIds: ["level"],
            programmeIds: [],
          }),
        },
      ]);
      expect(calls[1]).toEqual([
        "/api/admissions/intakes/intake/programme-quotas",
        {
          method: "PATCH",
          body: {
            quotas: [
              {
                programmeId: "science",
                programmeCode: "BSC",
                programmeName: "Science",
                quotaTypeCode: "GENERAL",
                capacity: 100,
                reservedCapacity: 0,
                expectedVersion: 0,
              },
              {
                programmeId: "arts",
                programmeCode: "BA",
                programmeName: "Arts",
                quotaTypeCode: "GENERAL",
                capacity: 100,
                reservedCapacity: 0,
                expectedVersion: 0,
              },
            ],
            changeReason: "Approved admissions readiness",
          },
        },
      ]);
      expect(calls.some(([path]) => path.endsWith("/open"))).toBe(open);
      if (open)
        expect(calls[2]).toEqual([
          "/api/academic/intakes/intake/open",
          { method: "POST", body: { expectedVersion: 7 } },
        ]);
      expect(context.request.mock.calls.some(([path]) => path.includes("/overview"))).toBe(false);
      expect(context.navigateTo).toHaveBeenCalledWith("/operations/academic-calendar");
      expect(context.notify).toHaveBeenCalledWith(
        expect.objectContaining({
          title: open ? "August 2026 intake configured and opened" : "Intake saved as draft",
        }),
      );
    },
  );
  it("updates only edited general quotas and keeps the programme version", async () => {
    routeId = "intake";
    overview.value.intakes = [existingIntake()];
    quotas.push({ ...quotas[0], quotaTypeCode: "SPORT", capacity: 8, version: 99 });
    await quotasStep();
    await wrapper.get('[aria-label="BSC total capacity"]').setValue("0");
    await wrapper.get('[aria-label="BSC reserved capacity"]').setValue("0");
    await clickButton(wrapper, "Review admissions opening");
    await setField(wrapper, "Opening reason", "Updated general capacity");
    await clickButton(wrapper, "Save draft");
    expect(writes()[1]![1].body.quotas).toEqual([
      expect.objectContaining({
        quotaTypeCode: "GENERAL",
        expectedVersion: 9,
        capacity: 0,
        reservedCapacity: 0,
      }),
    ]);
  });
  it("requires Admissions to publish the route in Application Types", async () => {
    routeConfigurations[0].active = false;
    await routesStep();
    expect(wrapper.text()).toContain("Admissions must activate UNDERGRAD in Application Types.");
    expect(writes()).toEqual([]);
  });
  it("requires an open academic year and audited opening reason", async () => {
    await reviewStep();
    await setField(wrapper, "Opening reason", "short");
    expect(wrapper.text()).toContain("at least 10 characters");
    expect(
      wrapper
        .findAll("button")
        .find((button) => button.text() === "Create and open intake")!
        .attributes("disabled"),
    ).toBeDefined();
    await setField(wrapper, "Opening reason", "Complete opening review");
    overview.value.academicYears[0].status = "DRAFT";
    await flushPromises();
    expect(wrapper.text()).toContain("Open the selected academic year before opening this intake.");
    expect(
      wrapper
        .findAll("button")
        .find((button) => button.text() === "Create and open intake")!
        .attributes("disabled"),
    ).toBeDefined();
  });
  it.each([false, true])(
    "reports initial save failure for existing=%s without claiming success",
    async (existing) => {
      if (existing) {
        routeId = "intake";
        overview.value.intakes = [existingIntake()];
      }
      await reviewStep();
      context.request.mockRejectedValueOnce(new Error("Intake version conflict"));
      await clickButton(wrapper, "Save draft");
      expect(context.showError).toHaveBeenCalledWith(
        existing ? "Intake could not be updated" : "Intake could not be created",
        existing
          ? "Intake version conflict The intake remains saved as a draft so you can correct the issue and retry."
          : "Intake version conflict",
      );
      expect(context.navigateTo).not.toHaveBeenCalled();
      expect(context.notify).not.toHaveBeenCalled();
    },
  );
  it("keeps partial setup saved as a draft and retries with its returned version", async () => {
    await reviewStep();
    const original = context.request.getMockImplementation()!;
    let fail = true;
    context.request.mockImplementation(async (path: string, options?: any) => {
      if (fail && options?.method && path.endsWith("programme-quotas")) {
        fail = false;
        throw new Error("Programme quota conflict");
      }
      return original(path, options);
    });
    await clickButton(wrapper, "Create and open intake");
    expect(context.showError).toHaveBeenCalledWith(
      "Admissions opening could not be completed",
      expect.stringContaining("intake remains saved as a draft"),
    );
    expect(writes().some(([path]) => path.endsWith("/open"))).toBe(false);
    await clickButton(wrapper, "Save and open intake");
    const update = writes().find(([path]) => path === "/api/academic/intakes/intake");
    expect(update![1].body.expectedVersion).toBe(7);
    expect(context.navigateTo).toHaveBeenCalledWith("/operations/academic-calendar");
  });
  it("blocks a route with a retired fee before persisting a change", async () => {
    feeStructures[0].status = "RETIRED";
    await routesStep();
    expect(wrapper.text()).toContain("UNDERGRAD needs an active Finance fee");
    expect(writes()).toEqual([]);
  });
});

describe("bounded intake dependencies", () => {
  it.each(["new", "intake"])("keeps %s blocked when academic years are unavailable", async (id) => {
    routeId = id;
    if (id === "intake") overview.value.intakes = [existingIntake()];
    overview.value.academicYears = [];
    await render();
    expect(context.request).toHaveBeenCalledWith(
      expect.stringContaining("/api/academic/lookups/academicYears?page=0&size=1&"),
    );
    expect(wrapper.text()).not.toContain("2026 academic year");
    expect(wrapper.text()).not.toContain("Intake setup unavailable");
    expect(writes()).toHaveLength(0);
  });
  it.each([false, true])(
    "ignores late stored quota results after search, failed=%s",
    async (failed) => {
      routeId = "intake";
      overview.value.intakes = [existingIntake()];
      await routesStep();
      let finish!: () => void;
      const original = context.request.getMockImplementation()!;
      context.request.mockImplementation((path, ...args) => {
        if (path.endsWith("programme-quotas?programmeIds=science,arts"))
          return new Promise((resolve, reject) => {
            finish = () => (failed ? reject(new Error("Stale quota error")) : resolve(quotas));
          });
        return original(path, ...args);
      });
      await clickButton(wrapper, "Continue to Programme quotas");
      await wrapper.get('[aria-label="Search eligible programmes"]').setValue("BA");
      await new Promise((resolve) => setTimeout(resolve, 300));
      expect(context.request).toHaveBeenCalledWith(
        "/api/admissions/intakes/intake/programme-quotas?programmeIds=arts",
      );
      finish();
      await flushPromises();
      expect(wrapper.find('[aria-label="BA total capacity"]').exists()).toBe(true);
      expect(wrapper.find('[aria-label="BSC total capacity"]').exists()).toBe(false);
      expect(wrapper.text()).not.toContain("Stale quota error");
    },
  );
  it.each([false, true])(
    "rejects superseded route checks when eligibility changes, failed=%s",
    async (failed) => {
      await render();
      await validDetails();
      await clickButton(wrapper, "Continue to eligibility");
      await chooseLevels();
      let finish!: () => void;
      context.request.mockImplementationOnce(
        () =>
          new Promise((resolve, reject) => {
            finish = () =>
              failed
                ? reject(new Error("Stale configuration"))
                : resolve({ total: 1, capacity: 0, unassignedCode: "OUTDATED", routes: [] });
          }),
      );
      await clickButton(wrapper, "Continue to routes and fees");
      await revisitStep("Programme eligibility");
      await wrapper.get('[aria-label="Specific Programmes"]').setValue(["science"]);
      await clickButton(wrapper, "Continue to routes and fees");
      finish();
      await flushPromises();
      expect(wrapper.text()).not.toContain("OUTDATED");
      expect(wrapper.text()).not.toContain("Stale configuration");
      await clickButton(wrapper, "Continue to Programme quotas");
      expect(wrapper.find('[aria-label="BSC total capacity"]').exists()).toBe(true);
    },
  );
});
