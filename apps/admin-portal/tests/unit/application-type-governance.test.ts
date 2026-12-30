import "../../../../tests/unit/support/finance-register";
// Author: Tinashe K
import EmhareProgrammePicker from "../../../../packages/portal-shell/components/forms/EmhareProgrammePicker.vue";
import { flushPromises, mount, type VueWrapper } from "@vue/test-utils";
import { defineComponent, ref } from "vue";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import ApplicationTypes from "../../pages/operations/application-types.vue";
import { campusStubs } from "../../../../tests/unit/support/campus-page";
import {
  clickButton,
  operationalContext,
  setField,
} from "../../../../tests/unit/support/operational-page";

const SelectMenu = defineComponent({
  props: ["modelValue", "items", "multiple"],
  emits: ["update:modelValue"],
  methods: {
    changed(event: Event) {
      const target = event.target as HTMLSelectElement;
      this.$emit(
        "update:modelValue",
        this.multiple !== undefined && this.multiple !== false
          ? Array.from(target.selectedOptions, (option) => option.value)
          : target.value,
      );
    },
  },
  template:
    '<select :multiple="multiple !== undefined && multiple !== false" :value="modelValue" @change="changed"><option v-if="multiple === undefined" value="">Choose</option><option v-for="item in items" :key="item.value" :value="item.value">{{ item.label }}</option></select>',
});
const stubs = {
  ...campusStubs,
  EmhareRemoteSelect: defineComponent({
    props: ["modelValue", "resource"],
    emits: ["update:modelValue"],
    template:
      '<select multiple :value="modelValue" @change="$emit(\'update:modelValue\', Array.from($event.target.selectedOptions, option=>option.value))"><option v-for="key in [resource]" :value="key">{{key}}</option></select>',
  }),
  EmhareProgrammePicker,
  USelectMenu: SelectMenu,
  EmhareFeedbackState: campusStubs.UAlert,
  EmharePaginatedTable: defineComponent({
    props: ["data", "columns", "queryFields"],
    template:
      '<section class="records"><article v-for="record in data" :key="record.id" :data-record="record.id"><span v-for="column in columns" :key="column.accessorKey || column.id"><slot :name="(column.accessorKey || column.id)+\'-cell\'" :row="{original:record}">{{ record[column.accessorKey] }}</slot></span></article><slot v-if="!data.length" name="empty"/></section>',
  }),
};
let context: ReturnType<typeof operationalContext>;
let wrapper: VueWrapper;
const overview = ref<any>(null);
const ensureOverview = vi.fn();
let records: any[];
let fees: any[];
let configuration: any;
const typeFixture = (overrides = {}) => ({
  id: "undergrad",
  code: "UG",
  name: "Undergraduate",
  requiresEmploymentHistory: false,
  requiresReferees: false,
  financeFeeStructureId: "fee",
  financeFeeStructureCode: "APP",
  financeFeeStructureName: "Application fee",
  active: true,
  version: 8,
  ...overrides,
});
const programme = {
  id: "programme",
  code: "BSC",
  name: "Science",
  programmeLevelName: "Bachelor",
  owningAcademicUnitName: "Science faculty",
  status: "ACTIVE",
};
const routeFixture = (overrides = {}) => ({
  applicationTypeId: "undergrad",
  code: "UG",
  name: "Undergraduate",
  active: true,
  readyForActivation: true,
  readinessBlockers: [],
  activeProgrammeCount: 1,
  programmes: [{ programmeId: "programme", programmeCode: "BSC", programmeName: "Science" }],
  sections: [
    {
      code: "PERSONAL_DETAILS",
      name: "Personal details",
      repeatable: false,
      required: true,
      minimumRecords: 1,
      sortOrder: 10,
    },
    {
      code: "REFEREES",
      name: "Referees",
      repeatable: true,
      required: false,
      minimumRecords: 0,
      sortOrder: 20,
    },
  ],
  requiredDocumentCount: 1,
  documents: [
    {
      code: "ID",
      name: "Identity",
      required: true,
      sortOrder: 30,
      captureSectionCode: "PERSONAL_DETAILS",
      applicantCategoryCodes: ["LOCAL"],
    },
  ],
  feePolicyStatus: "FEE_STRUCTURE",
  version: 11,
  ...overrides,
});
beforeEach(() => {
  vi.stubGlobal("useCompactRegisterAction", () => ({ bind: vi.fn() }));
  context = operationalContext();
  overview.value = {
    programmes: [{ ...programme }, { ...programme, id: "inactive", status: "DRAFT" }],
  };
  ensureOverview.mockReset().mockResolvedValue(undefined);
  vi.stubGlobal("useAcademicSetup", () => ({ remember: vi.fn(), overview, ensureOverview }));
  records = [
    typeFixture(),
    typeFixture({
      id: "postgrad",
      code: "PG",
      name: "Postgraduate",
      active: false,
      requiresEmploymentHistory: true,
      requiresReferees: true,
      financeFeeStructureId: null,
      financeFeeStructureCode: null,
      financeFeeStructureName: null,
    }),
  ];
  fees = [
    {
      id: "fee",
      code: "APP",
      name: "Application fee",
      feeContext: "APPLICATION",
      status: "ACTIVE",
      programmeLevelCode: "UG",
      applicantCategoryCode: "LOCAL",
      transactionCurrencyCode: "USD",
      totalTransactionAmount: 25,
    },
    { id: "retired", code: "OLD", name: "Old fee", feeContext: "APPLICATION", status: "RETIRED" },
    { id: "tuition", code: "TUITION", name: "Tuition", feeContext: "TUITION", status: "ACTIVE" },
  ];
  configuration = routeFixture();
  context.request.mockImplementation(async (path: string, options?: any) => {
    if (path.endsWith("/applicant-categories"))
      return [
        { code: "MATURE_ENTRY", label: "Mature Entry" },
        { code: "LOCAL", label: "Local" },
        { code: "SADC", label: "SADC" },
        { code: "INTERNATIONAL", label: "International" },
      ];
    if (path.endsWith("/route-programmes")) {
      if (options.body.excludedProgrammeIds.length && !options.body.academicUnitIds.length)
        return { programmeIds: [], programmeLevelIds: [] };
      return { programmeIds: ["programme", "extra"], programmeLevelIds: ["ug", "pg"] };
    }
    if (options?.method)
      return path.endsWith("route-configuration")
        ? { ...configuration, active: options.body.activate }
        : records[0];
    if (path.startsWith("/api/academic/lookups/programmes?"))
      return { items: [programme], totalElements: 1 };
    if (path.endsWith("route-configuration")) return configuration;
    if (path.startsWith("/api/admissions/registers/applicationTypes?")) {
      const params = new URL(path, "https://test.invalid").searchParams;
      const items = records.filter(
        (type) =>
          (!params.has("active") || String(type.active) === params.get("active")) &&
          (type.code + " " + type.name)
            .toLowerCase()
            .includes(params.get("search")?.toLowerCase() ?? ""),
      );
      return {
        items,
        totalElements: items.length,
        counts: {
          total: records.length,
          active: records.filter((t) => t.active).length,
          additional: records.filter((t) => t.requiresEmploymentHistory || t.requiresReferees)
            .length,
        },
      };
    }
    if (path.startsWith("/api/admissions/application-fee-structures?")) {
      const params = new URL(path, "https://test.invalid").searchParams;
      const items = fees.filter(
        (item) =>
          item.status !== "RETIRED" &&
          item.feeContext === "APPLICATION" &&
          (!params.has("ids") || params.get("ids")!.split(",").includes(item.id)),
      );
      return { items, totalElements: items.length };
    }
    throw new Error(`Unexpected request ${path}`);
  });
});
afterEach(() => {
  wrapper?.unmount();
  vi.unstubAllGlobals();
});
async function render() {
  wrapper = mount(ApplicationTypes, { global: { stubs } });
  await flushPromises();
  return wrapper;
}
async function toggle(label: string, enabled: boolean) {
  const control = wrapper.get(`[aria-label="${label}"]`);
  await (control.element.tagName === "INPUT" ? control : control.get("input")).setValue(enabled);
  await flushPromises();
}
function writes() {
  return context.request.mock.calls.filter(([, options]) => options?.method);
}
async function validType() {
  await setField(wrapper, "Code", " diploma_1 ");
  await setField(wrapper, "Name", " Diploma route ");
}
async function configure() {
  await render();
  await clickButton(wrapper, "Configure");
}
function expectRoutineForm() {
  expect(wrapper.find('[data-label="Change reason"]').exists()).toBe(false);
}

describe("application-type governance through public form controls", () => {
  it("puts the filters above the table and distinguishes an unpriced type from an approved free type", async () => {
    records.push(
      typeFixture({
        id: "free",
        financeFeeStructureId: null,
        financeFeeStructureCode: null,
        financeFeeStructureName: null,
        feePolicyStatus: "FEE_FREE",
      }),
    );
    await render();
    expect(wrapper.text()).not.toContain("Govern applicant routes");
    expect(wrapper.text()).not.toContain("With additional sections");
    expect(wrapper.get('[data-record="postgrad"]').text()).toContain("Not set");
    expect(wrapper.get('[data-record="free"]').text()).toContain("No fee");
  });
  it.each([
    [true, "Archive"],
    [false, "Delete"],
  ] as const)(
    "confirms the server-selected action when history is %s",
    async (hasHistory, action) => {
      records = [typeFixture({ hasHistory })];
      const confirmAction = vi.fn().mockResolvedValueOnce(false).mockResolvedValueOnce(true);
      vi.stubGlobal("useEmhareConfirm", () => ({ confirmAction, showError: context.showError }));
      await render();
      await clickButton(wrapper, action);
      expect(writes()).toHaveLength(0);
      await clickButton(wrapper, action);
      expect(writes()).toEqual([
        [
          "/api/admissions/application-types/undergrad/retire",
          { method: "POST", body: { action: action.toUpperCase(), expectedVersion: 8 } },
        ],
      ]);
      expect(context.notify).toHaveBeenCalled();
    },
  );
  it("keeps the archive read-only and refreshes stale history on a conflict", async () => {
    records = [typeFixture({ hasHistory: false })];
    vi.stubGlobal("useEmhareConfirm", () => ({
      confirmAction: async () => true,
      showError: context.showError,
    }));
    await render();
    records = [typeFixture({ hasHistory: true })];
    context.request.mockRejectedValueOnce(new Error("Refresh the register"));
    await clickButton(wrapper, "Delete");
    expect(context.showError).toHaveBeenCalled();
    expect(wrapper.get(".records").text()).toContain("Archive");
    records = [typeFixture({ archived: true, active: false })];
    await wrapper.get('[aria-label="Filter by status"]').setValue("ARCHIVED");
    await flushPromises();
    expect(context.request).toHaveBeenCalledWith(
      expect.stringContaining("archived=true"),
      expect.anything(),
    );
    expect(wrapper.get(".records").text()).toContain("Archived");
    expect(wrapper.get(".records").text()).not.toMatch(/Edit|Configure|Delete/);
  });
  it("hides write actions from staff with read-only access", async () => {
    vi.stubGlobal("useEmhareAuth", () => ({ hasPermission: () => false }));
    records = [
      typeFixture({
        hasHistory: false,
        financeFeeStructureCode: null,
        financeFeeStructureName: null,
      }),
    ];
    await render();
    expect(wrapper.text()).toContain("Linked");
    expect(wrapper.text()).not.toMatch(/New application type|Edit|Delete|Configure/);
  });
  it("still lists application types when Finance fee options cannot be loaded", async () => {
    const listTypes = context.request.getMockImplementation()!;
    context.request.mockImplementation(async (path: string, options?: any) => {
      if (path.startsWith("/api/admissions/application-fee-structures?")) {
        throw new Error("Finance unavailable");
      }
      return listTypes(path, options);
    });
    await render();
    expect(wrapper.findAll("[data-record]")).toHaveLength(2);
    expect(wrapper.text()).not.toContain("Application types unavailable");
    expect(context.request).not.toHaveBeenCalledWith("/api/finance/fee-structures");
  });

  it("renders rows, fee snapshots, requirements and combined status/search filters", async () => {
    records.push(
      typeFixture({
        id: "snapshot",
        code: "SNAP",
        name: "Archived snapshot",
        financeFeeStructureId: "missing",
        requiresReferees: true,
      }),
    );
    await render();
    const query = wrapper.getComponent(stubs.EmharePaginatedTable).props("queryFields");
    expect(query.active({ active: true })).toBe("Active");
    expect(query.active({ active: false })).toBe("Inactive");
    expect(query.requirements({})).toBe("None");
    expect(query.requirements({ requiresReferees: true })).toMatch(/referee/i);
    expect(wrapper.findAll("[data-record]")).toHaveLength(3);
    expect(wrapper.text()).toContain("UG · ACTIVE · LOCAL");
    expect(wrapper.text()).toContain("Stored Finance snapshot");
    expect(wrapper.text()).toContain("None");
    await wrapper.get('[placeholder="Search code or name"]').setValue(" postgraduate ");
    await new Promise((resolve) => setTimeout(resolve, 300));
    expect(context.request).toHaveBeenCalledWith(
      expect.stringContaining("search=postgraduate"),
      expect.anything(),
    );
    expect(wrapper.findAll("[data-record]")).toHaveLength(1);
    await wrapper.get('[aria-label="Filter by status"]').setValue("ACTIVE");
    await new Promise((resolve) => setTimeout(resolve, 300));
    expect(wrapper.text()).toContain("Adjust the search or status filter.");
    await wrapper.get('[placeholder="Search code or name"]').setValue("ug");
    await new Promise((resolve) => setTimeout(resolve, 300));
    expect(wrapper.get("[data-record]").attributes("data-record")).toBe("undergrad");
    await wrapper.get('[aria-label="Filter by status"]').setValue("INACTIVE");
    await new Promise((resolve) => setTimeout(resolve, 300));
    await wrapper.get('[placeholder="Search code or name"]').setValue("");
    await new Promise((resolve) => setTimeout(resolve, 300));
    expect(wrapper.get("[data-record]").attributes("data-record")).toBe("postgrad");
  });
  it("shows initial empty guidance and renders fee details without category", async () => {
    records = [];
    await render();
    expect(wrapper.text()).toContain(
      "Create the first application type before opening applications.",
    );
    records = [typeFixture()];
    fees[0].applicantCategoryCode = null;
    await clickButton(wrapper, "Refresh");
    expect(wrapper.text()).toContain("UG · ACTIVE");
  });
  it("recovers register loading failures on refresh", async () => {
    context.request.mockRejectedValueOnce(new Error("Admissions offline"));
    await render();
    expect(wrapper.text()).toContain("Admissions offline");
    expect(wrapper.text()).not.toMatch(
      /No application types found|Create the first application type|New application type/,
    );
    await clickButton(wrapper, "Refresh");
    expect(wrapper.text()).not.toContain("Application types unavailable");
    expect(wrapper.findAll("[data-record]")).toHaveLength(2);
  });
  it("blocks blank, malformed and unnamed route creation even on form submit", async () => {
    await render();
    await clickButton(wrapper, "New application type");
    await wrapper.get("#application-type-form").trigger("submit");
    expect(writes()).toHaveLength(0);
    await setField(wrapper, "Code", "invalid code!");
    await setField(wrapper, "Name", "New route");
    await wrapper.get("#application-type-form").trigger("submit");
    expect(writes()).toHaveLength(0);
    await setField(wrapper, "Code", "VALID");
    await setField(wrapper, "Name", "  ");
    expect(
      wrapper
        .findAll("button")
        .find((button) => button.text() === "Save draft")!
        .attributes("disabled"),
    ).toBeDefined();
  });
  it.each([true, false])(
    "creates a normalized inactive type with fee selection=%s",
    async (linked) => {
      await render();
      await clickButton(wrapper, "New application type");
      await validType();
      const options = wrapper.get('[data-label="Fee structure"]').text();
      expect(options).not.toContain("Old fee");
      expect(options).not.toContain("Tuition");
      if (linked) await setField(wrapper, "Fee structure", "fee");
      await toggle("Require employment history", true);
      await toggle("Require referees", true);
      await clickButton(wrapper, "Save draft");
      expect(writes()[0]).toEqual([
        "/api/admissions/application-types",
        {
          method: "POST",
          body: {
            code: "DIPLOMA_1",
            name: "Diploma route",
            requiresEmploymentHistory: true,
            requiresReferees: true,
            financeFeeStructureId: linked ? "fee" : null,
            financeFeeStructureCode: linked ? "APP" : null,
            financeFeeStructureName: linked ? "Application fee" : null,
            active: false,
          },
        },
      ]);
      expect(context.notify).toHaveBeenCalledWith(
        expect.objectContaining({
          title: "Application type created",
          description: "The route remains inactive until it is activated.",
        }),
      );
      expect(wrapper.find('[role="dialog"]').exists()).toBe(false);
    },
  );
  it("requires a single explanation when changing a type with recorded history", async () => {
    records[0].hasHistory = true;
    await render();
    await clickButton(wrapper, "Edit");
    await wrapper.get("#application-type-form").trigger("submit");
    expect(writes()).toHaveLength(0);
    await setField(wrapper, "Change reason", "Correct the published name");
    await clickButton(wrapper, "Save changes");
    expect(writes()[0]![1].body.changeReason).toBe("Correct the published name");
  });
  it.each([true, false])(
    "preserves locked code/version and active=%s in audited edits",
    async (active) => {
      records[0].active = active;
      if (!active) records[0].financeFeeStructureId = null;
      await render();
      await clickButton(wrapper, "Edit");
      expect(wrapper.get('[data-label="Code"] input').attributes("disabled")).toBeDefined();
      await setField(wrapper, "Name", "  Renamed route  ");
      expectRoutineForm();
      await clickButton(wrapper, "Save changes");
      expect(writes()[0]).toEqual([
        "/api/admissions/application-types/undergrad",
        {
          method: "PUT",
          body: expect.objectContaining({
            name: "Renamed route",
            expectedVersion: 8,
            active,
          }),
        },
      ]);
      expect(writes()[0]![1].body).not.toHaveProperty("code");
      expect(context.notify).toHaveBeenCalledWith(
        expect.objectContaining({
          title: "Application type updated",
          description: active
            ? "The route is available to applicants."
            : "The route remains inactive until it is activated.",
        }),
      );
    },
  );
  it.each(["created", "updated"])(
    "keeps recoverable form after type cannot be %s",
    async (action) => {
      fees = [];
      await render();
      await clickButton(wrapper, action === "created" ? "New application type" : "Edit");
      expect(wrapper.text()).toContain("No application fee structures found");
      if (action === "created") await validType();
      else expectRoutineForm();
      context.request.mockRejectedValueOnce(new Error("Version conflict"));
      await clickButton(wrapper, action === "created" ? "Save draft" : "Save changes");
      expect(context.showError).toHaveBeenCalledWith(
        `Application type could not be ${action}`,
        "Version conflict",
      );
      expect(wrapper.find('[role="dialog"]').exists()).toBe(true);
    },
  );
  it("resets an abandoned edit when creating a new route", async () => {
    await render();
    await clickButton(wrapper, "Edit");
    await clickButton(wrapper, "Cancel");
    await clickButton(wrapper, "New application type");
    expect((wrapper.get('[data-label="Code"] input').element as HTMLInputElement).value).toBe("");
    expect(wrapper.find('[data-label="Change reason"]').exists()).toBe(false);
  });
  it("locks the published postgraduate reference threshold and explains it", async () => {
    configuration = routeFixture({
      code: "POSTGRAD",
      mandatorySectionCodes: ["PERSONAL_DETAILS", "REFEREES"],
      fixedReferenceCount: 2,
    });
    await configure();
    expect(wrapper.text()).toContain("POSTGRAD requires 2 completed references");
    expect(
      wrapper.get('[aria-label="Require Referees"] input').attributes("disabled"),
    ).toBeDefined();
    expect(
      wrapper.get('[data-label="Minimum records"] input').attributes("disabled"),
    ).toBeDefined();
    expect(
      (wrapper.get('[data-label="Minimum records"] input').element as HTMLInputElement).value,
    ).toBe("2");
  });

  it("previews the union and saves only rules and individual overrides", async () => {
    configuration.programmes = [];
    await configure();
    expectRoutineForm();
    await wrapper.get('[aria-label="Programme levels"]').setValue(["programmeLevels"]);
    await flushPromises();
    expect(wrapper.text()).toContain("2 active programmes match");
    expect(wrapper.text()).toContain("multiple programme levels");
    await wrapper.get('[aria-label="Exclude programmes"]').setValue(["programmes"]);
    await flushPromises();
    expect(wrapper.text()).toContain("No active programmes match");
    await wrapper.get('[aria-label="Programme types"]').setValue(["programmeTypes"]);
    await wrapper.get('[aria-label="Academic units"]').setValue(["academicUnits"]);
    await flushPromises();
    await clickButton(wrapper, "Save route configuration");
    expect(writes().at(-1)?.[1]).toMatchObject({
      method: "PUT",
      body: {
        programmes: [],
        programmeScope: {
          programmeLevelIds: ["programmeLevels"],
          programmeTypeIds: ["programmeTypes"],
          academicUnitIds: ["academicUnits"],
          excludedProgrammeIds: ["programmes"],
        },
      },
    });
  });

  it("can clear saved rules and retain explicit mappings after a preview error", async () => {
    configuration.programmeScope = {
      programmeLevelIds: ["programmeLevels"],
      programmeTypeIds: [],
      academicUnitIds: [],
      excludedProgrammeIds: [],
    };
    await configure();
    expect(wrapper.text()).toContain("2 active programmes match");
    context.request.mockRejectedValueOnce(new Error("offline"));
    await wrapper.get('[aria-label="Programme types"]').setValue(["programmeTypes"]);
    await flushPromises();
    expect(wrapper.text()).toContain("Preview unavailable");
    await wrapper.get('[aria-label="Programme types"]').setValue([]);
    await wrapper.get('[aria-label="Programme levels"]').setValue([]);
    expectRoutineForm();
    await clickButton(wrapper, "Save route configuration");
    expect(writes().at(-1)?.[1]).toMatchObject({
      method: "PUT",
      body: {
        programmeScope: {
          programmeLevelIds: [],
          programmeTypeIds: [],
          academicUnitIds: [],
          excludedProgrammeIds: [],
        },
      },
    });
  });

  it("blocks unexplained changes to historical programme mappings", async () => {
    records = [typeFixture({ hasHistory: true })];
    await configure();
    await setField(wrapper, "Change reason", "short");
    await wrapper.get("#application-route-configuration-form").trigger("submit");
    expect(writes()).toHaveLength(0);
    await setField(wrapper, "Change reason", "  Correct published entry requirements  ");
    await clickButton(wrapper, "Save route configuration");
    expect(writes()[0]![1].body.changeReason).toBe("Correct published entry requirements");
  });

  it("records a new fee exemption on a historical route with one explanation", async () => {
    records = [typeFixture({ hasHistory: true })];
    configuration = routeFixture({ feePolicyStatus: "UNCONFIGURED" });
    await configure();
    await toggle("Record fee-free decision", true);
    expectRoutineForm();
    await setField(wrapper, "Fee-free reason", "Approved exemption for the intake");
    await clickButton(wrapper, "Save route configuration");
    expect(writes()[0]![1].body.feeFreeReason).toBe("Approved exemption for the intake");
    expect(writes()[0]![1].body).not.toHaveProperty("changeReason");
  });

  it("loads programme mappings, section thresholds and ready fee-governed configuration", async () => {
    await configure();
    expect(ensureOverview).toHaveBeenCalledOnce();
    expect(wrapper.text()).toContain("Route configuration is ready");
    expect(wrapper.text()).toContain("Finance fee structure linked");
    expect(
      wrapper.get('[aria-label="Programme mappings"]').findAll("[data-programme-option]"),
    ).toHaveLength(1);
    await setField(wrapper, "Minimum records", "2");
    await toggle("Require Referees", true);
    expectRoutineForm();
    await setField(wrapper, "Document code", " identity ");
    await setField(wrapper, "Applicant-facing name", " Identity proof ");
    await setField(wrapper, "Capture section", "QUALIFICATIONS");
    await wrapper
      .get('[data-label="Applicant categories"] select')
      .setValue(["SADC", "INTERNATIONAL"]);
    await clickButton(wrapper, "Save route configuration");
    expect(writes()[0]).toEqual([
      "/api/admissions/application-types/undergrad/route-configuration",
      {
        method: "PUT",
        body: {
          programmes: [
            { programmeId: "programme", programmeCode: "BSC", programmeName: "Science" },
          ],
          sections: [
            configuration.sections[0],
            { ...configuration.sections[1], required: true, minimumRecords: 2 },
          ],
          documents: [
            {
              code: "IDENTITY",
              name: "Identity proof",
              required: true,
              sortOrder: 10,
              captureSectionCode: "QUALIFICATIONS",
              applicantCategoryCodes: ["SADC", "INTERNATIONAL"],
            },
          ],
          feeFree: false,
          feeFreeReason: null,
          activate: true,
          expectedVersion: 11,
        },
      },
    ]);
    expect(context.notify).toHaveBeenCalledWith(
      expect.objectContaining({ title: "Application route activated" }),
    );
  });
  it("supports standard document defaults, category scopes and audited fee-free inactive saves", async () => {
    configuration = routeFixture({
      documents: [],
      suggestedDocuments: [
        {
          code: "NATIONAL_ID",
          name: "National ID",
          required: true,
          sortOrder: 10,
          captureSectionCode: "PERSONAL_DETAILS",
          applicantCategoryCodes: ["LOCAL"],
        },
        {
          code: "BIRTH_CERTIFICATE",
          name: "Birth certificate",
          required: true,
          sortOrder: 20,
          captureSectionCode: "PERSONAL_DETAILS",
          applicantCategoryCodes: ["LOCAL"],
        },
        {
          code: "PASSPORT",
          name: "Passport",
          required: true,
          sortOrder: 30,
          captureSectionCode: "PERSONAL_DETAILS",
          applicantCategoryCodes: ["SADC", "INTERNATIONAL"],
        },
      ],
      feePolicyStatus: "UNCONFIGURED",
      active: false,
      readyForActivation: false,
      readinessBlockers: ["Fee decision missing", "Evidence review required"],
    });
    await configure();
    expect(wrapper.text()).toContain("Fee decision missing · Evidence review required");
    expect(wrapper.text()).toContain("Mature Entry");
    expect(wrapper.findAll('[data-label="Document code"]')).toHaveLength(3);
    expectRoutineForm();
    await wrapper.get("#application-route-configuration-form").trigger("submit");
    expect(writes()).toHaveLength(0);
    await toggle("Record fee-free decision", true);
    await setField(wrapper, "Fee-free reason", "short");
    await wrapper.get("#application-route-configuration-form").trigger("submit");
    expect(writes()).toHaveLength(0);
    await setField(wrapper, "Fee-free reason", "  Approved scholarship route  ");
    await clickButton(wrapper, "Save route configuration");
    expect(writes()[0]![1].body).toMatchObject({
      feeFree: true,
      feeFreeReason: "Approved scholarship route",
      activate: false,
      documents: [
        expect.objectContaining({ code: "NATIONAL_ID", applicantCategoryCodes: ["LOCAL"] }),
        expect.objectContaining({ code: "BIRTH_CERTIFICATE", applicantCategoryCodes: ["LOCAL"] }),
        expect.objectContaining({
          code: "PASSPORT",
          applicantCategoryCodes: ["SADC", "INTERNATIONAL"],
        }),
      ],
    });
    expect(context.notify).toHaveBeenCalledWith(
      expect.objectContaining({
        title: "Route configuration saved",
        description: "Undergraduate remains inactive.",
      }),
    );
  });
  it("maps historical document defaults without repeating a recorded exemption", async () => {
    configuration = routeFixture({
      feePolicyStatus: "FEE_FREE",
      documents: [{ code: "OLD", name: "Historical proof", required: true, sortOrder: 100 }],
    });
    await configure();
    expect(wrapper.find('[data-label="Fee-free reason"]').exists()).toBe(false);
    expectRoutineForm();

    await clickButton(wrapper, "Save route configuration");
    expect(writes()[0]![1].body.feeFree).toBe(false);
    expect(writes()[0]![1].body.documents).toEqual([
      {
        code: "OLD",
        name: "Historical proof",
        required: true,
        sortOrder: 10,
        captureSectionCode: "SUPPORTING_DOCUMENTS",
        applicantCategoryCodes: [],
      },
    ]);
  });
  it("blocks missing programme/document evidence and supports removing and replacing requirements", async () => {
    configuration.programmes = [];
    await configure();
    expectRoutineForm();
    await wrapper.get("#application-route-configuration-form").trigger("submit");
    expect(writes()).toHaveLength(0);
    await wrapper.get('[aria-label="Programme mappings"] input[value="programme"]').setValue(true);
    await flushPromises();
    await wrapper.get('[aria-label="Remove document"]').trigger("click");
    await clickButton(wrapper, "Add document");
    await wrapper.get("#application-route-configuration-form").trigger("submit");
    expect(writes()).toHaveLength(0);
    await setField(wrapper, "Document code", " result ");
    await wrapper.get("#application-route-configuration-form").trigger("submit");
    expect(writes()).toHaveLength(0);
    await setField(wrapper, "Applicant-facing name", " Results ");
    await toggle("Require  Results ", false);
    await wrapper.get("#application-route-configuration-form").trigger("submit");
    expect(writes()).toHaveLength(0);
    await toggle("Require  Results ", true);
    await toggle("Activate application route", false);
    await clickButton(wrapper, "Save route configuration");
    expect(writes()[0]![1].body.feeFree).toBe(false);
    expect(writes()[0]![1].body.documents).toEqual([
      {
        code: "RESULT",
        name: "Results",
        required: true,
        sortOrder: 10,
        captureSectionCode: "SUPPORTING_DOCUMENTS",
        applicantCategoryCodes: [],
      },
    ]);
  });
  it("prevents stale programme mapping when Academic Setup withdraws a programme", async () => {
    await configure();
    expectRoutineForm();
    overview.value = { programmes: [] };
    await flushPromises();
    expect(wrapper.get('[aria-label="Programme mappings"]').text()).not.toContain("Computing");
    await clickButton(wrapper, "Save route configuration");
    expect(writes()).toHaveLength(0);
    expect(context.showError).toHaveBeenCalledWith(
      "Route configuration could not be saved",
      "A selected Programme is no longer active in Academic Setup.",
    );
  });
  it("handles absent overview, configuration fetch failures and save errors", async () => {
    overview.value = null;
    await configure();
    expect(wrapper.get('[aria-label="Programme mappings"]').text()).not.toContain("Computing");
    await clickButton(wrapper, "Cancel");
    context.request.mockRejectedValueOnce(new Error("Route unavailable"));
    await clickButton(wrapper, "Configure");
    expect(wrapper.find('[role="dialog"]').exists()).toBe(false);
    expect(context.showError).toHaveBeenCalledWith(
      "Route configuration could not be loaded",
      "Route unavailable",
    );
    overview.value = { programmes: [programme] };
    await clickButton(wrapper, "Configure");
    expectRoutineForm();
    context.request.mockRejectedValueOnce(new Error("Readiness changed"));
    await clickButton(wrapper, "Save route configuration");
    expect(context.showError).toHaveBeenCalledWith(
      "Route configuration could not be saved",
      "Readiness changed",
    );
    expect(wrapper.find('[role="dialog"]').exists()).toBe(true);
  });
  it("shows loading configuration before the route response arrives", async () => {
    await render();
    let resolve!: (value: any) => void;
    context.request.mockImplementationOnce(
      () =>
        new Promise((done) => {
          resolve = done;
        }),
    );
    await clickButton(wrapper, "Configure");
    expect(wrapper.text()).toContain("Loading route configuration");
    resolve(configuration);
    await flushPromises();
    expect(wrapper.text()).toContain("Configure Undergraduate");
  });
});
it("clears an application fee selection when adding a route", async () => {
  await render();
  await clickButton(wrapper, "New application type");
  await validType();
  await setField(wrapper, "Fee structure", "fee");
  await setField(wrapper, "Fee structure", "");
  await clickButton(wrapper, "Save draft");
  expect(writes()[0]?.[1].body.financeFeeStructureId).toBeNull();
});
it.each([true, false])("ignores an obsolete application fee lookup (fails %s)", async (fails) => {
  const original = context.request.getMockImplementation()!;
  let finish!: () => void;
  context.request.mockImplementation(async (path: string, opts?: any) => {
    if (path.includes("application-fee-structures?") && path.includes("ids="))
      return new Promise((resolve, reject) => {
        finish = () =>
          fails
            ? reject(new Error("obsolete lookup"))
            : resolve({ items: [{ ...fees[0], code: "STALE" }], totalElements: 1 });
      });
    return original(path, opts);
  });
  await render();
  records = [
    typeFixture({
      financeFeeStructureId: null,
      financeFeeStructureCode: null,
      financeFeeStructureName: null,
    }),
  ];
  await clickButton(wrapper, "Refresh");
  finish();
  await flushPromises();
  expect(wrapper.text()).not.toContain("obsolete lookup");
  expect(wrapper.text()).not.toContain("STALE");
});

it("creates and activates with group scope and a single audited exemption in one submit", async () => {
  await render();
  await clickButton(wrapper, "New application type");
  await validType();
  const activate = () =>
    wrapper.findAll("button").find((button) => button.text() === "Create and activate")!;
  expect(activate().attributes("disabled")).toBeDefined();
  await wrapper.get('[aria-label="Programme levels"]').setValue(["programmeLevels"]);
  await flushPromises();
  expect(wrapper.text()).toContain("2 active programmes match");
  await toggle("Record fee-free decision", true);
  await toggle("Require referees", true);
  await toggle("Require a confidential reference letter", true);
  await toggle("Research-only route", true);
  await setField(wrapper, "Fee-free reason", "short");
  expect(activate().attributes("disabled")).toBeDefined();
  await setField(wrapper, "Fee-free reason", "  Approved scholarship intake  ");
  await clickButton(wrapper, "Create and activate");
  expect(writes().at(-1)).toEqual([
    "/api/admissions/application-types/configured",
    {
      method: "POST",
      body: {
        type: expect.objectContaining({
          code: "DIPLOMA_1",
          active: false,
          requiresReferees: true,
          financeFeeStructureId: null,
        }),
        programmeScope: {
          programmeLevelIds: ["programmeLevels"],
          programmeTypeIds: [],
          academicUnitIds: [],
          excludedProgrammeIds: [],
        },
        programmes: [],
        activate: true,
        feeFree: true,
        changeReason: "Approved scholarship intake",
        referenceLetterRequired: true,
        researchOnly: true,
      },
    },
  ]);
  expect(wrapper.find('[role="dialog"]').exists()).toBe(false);
});

it("keeps individual mappings and a linked fee when activation fails and the user saves a draft", async () => {
  await render();
  await clickButton(wrapper, "New application type");
  await validType();
  await setField(wrapper, "Fee structure", "fee");
  await wrapper.findComponent(EmhareProgrammePicker).vm.$emit("update:modelValue", ["programme"]);
  await flushPromises();
  expectRoutineForm();
  context.request.mockRejectedValueOnce(new Error("Fee does not match"));
  await clickButton(wrapper, "Create and activate");
  expect(context.showError).toHaveBeenCalledWith(
    "Application type could not be created",
    "Fee does not match",
  );
  expect(wrapper.find('[role="dialog"]').exists()).toBe(true);
  await clickButton(wrapper, "Save draft");
  expect(writes().at(-1)?.[1].body).toMatchObject({
    type: { financeFeeStructureId: "fee" },
    activate: false,
    feeFree: false,
    programmes: [{ programmeId: "programme", programmeCode: "BSC", programmeName: "Science" }],
  });
});

it("shows fixed requirements and clears abandoned programme rules on reopen", async () => {
  await render();
  await clickButton(wrapper, "New application type");
  await setField(wrapper, "Code", "mba");
  expect(wrapper.text()).toContain("3 referees");
  await wrapper.get('[aria-label="Programme levels"]').setValue(["programmeLevels"]);
  await flushPromises();
  await clickButton(wrapper, "Cancel");
  await clickButton(wrapper, "New application type");
  expect(wrapper.text()).not.toContain("active programmes match");
  await setField(wrapper, "Code", "POSTGRAD");
  expect(wrapper.text()).toContain("2 referees");
});

it("shows a singular match and rechecks the fee when the scope changes", async () => {
  const original = context.request.getMockImplementation()!;
  context.request.mockImplementation(async (path: string, opts?: any) =>
    path.endsWith("route-programmes")
      ? { programmeIds: ["programme"], programmeLevelIds: ["ug"] }
      : original(path, opts),
  );
  await render();
  await clickButton(wrapper, "New application type");
  await validType();
  await wrapper.get('[aria-label="Programme levels"]').setValue(["programmeLevels"]);
  await flushPromises();
  expect(wrapper.text()).toContain("1 active programme matches");
  await setField(wrapper, "Fee structure", "fee");
  expectRoutineForm();
  await clickButton(wrapper, "Create and activate");
  expect(writes().at(-1)?.[1].body).toMatchObject({
    type: { financeFeeStructureId: "fee" },
    activate: true,
    feeFree: false,
  });
});
