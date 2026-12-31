import { financeRegisterPage } from "../../../../tests/unit/support/finance-register";
import "../../../../tests/unit/support/academic-register";
// Author: Tinashe K
import { requestRegisterPage } from "../../../../packages/portal-shell/utils/register-page";
import { compactRecordActionRoute } from "../../../../tests/unit/support/compact-record-action-route";
import { flushPromises, mount, type VueWrapper } from "@vue/test-utils";
import { defineComponent, ref } from "vue";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import FeePage from "../../pages/operations/finance-fees.vue";
import type {
  FinanceFeeCatalogueSummary,
  FinanceFeeRuleSummary,
  FinanceFeeStructureSummary,
  FinanceStudentDiscountSummary,
} from "../../../../packages/portal-shell/types/finance";
import {
  clickButton,
  operationalContext,
  operationalStubs,
  setField,
} from "../../../../tests/unit/support/operational-page";
import { registerStubs } from "../../../../tests/unit/support/register-page";
const { confirm } = vi.hoisted(() => ({ confirm: vi.fn() }));
vi.mock("sweetalert2", () => ({ default: { fire: confirm } }));
const StructureDrawer = defineComponent({
  props: ["open", "initialContext", "catalogues", "academicOverview", "applicantCategories"],
  emits: ["created", "update:open"],
  template:
    '<aside v-if="open" data-structure-drawer>{{initialContext}}<button @click="$emit(\'created\')">Saved structure</button><button @click="$emit(\'update:open\', false)">Close structure</button></aside>',
});
const stamp = "2026-08-01T00:00:00Z";
const rule = (changes: Partial<FinanceFeeRuleSummary> = {}): FinanceFeeRuleSummary => ({
  id: "rule",
  ruleVersion: 2,
  transactionCurrencyCode: "USD",
  transactionAmount: 100,
  baseCurrencyCode: "USD",
  baseAmount: 100,
  ratingStatus: "RATED",
  effectiveFrom: stamp,
  status: "DRAFT",
  preparedByUserId: "maker",
  version: 7,
  scopes: [{ id: "scope", scopeDimension: "GLOBAL" }],
  ...changes,
});
const catalogue = (
  changes: Partial<FinanceFeeCatalogueSummary> = {},
): FinanceFeeCatalogueSummary => ({
  id: "catalogue",
  code: "TUITION",
  name: "Tuition fee",
  chargeType: "PROGRAMME",
  receivableAccountCode: "AR-STUDENT",
  revenueAccountCode: "REV-TUITION",
  baseCurrencyCode: "USD",
  status: "ACTIVE",
  preparedByUserId: "maker",
  version: 3,
  rules: [],
  ...changes,
});
const structure = (
  changes: Partial<FinanceFeeStructureSummary> = {},
): FinanceFeeStructureSummary => ({
  id: "structure",
  code: "UG-2026",
  name: "Undergraduate schedule",
  feeContext: "APPLICATION",
  scopeType: "INSTITUTION",
  programmeLevelCode: "UG",
  programmeLevelName: "Undergraduate",
  transactionCurrencyCode: "USD",
  effectiveFrom: stamp,
  status: "DRAFT",
  preparedByUserId: "maker",
  version: 8,
  attachments: [],
  lines: [
    {
      feeRuleId: "line",
      lineNumber: 1,
      feeCatalogueId: "catalogue",
      feeCode: "TUITION",
      feeName: "Tuition",
      description: "Semester tuition",
      chargeType: "PROGRAMME",
      receivableAccountCode: "AR",
      revenueAccountCode: "REV",
      transactionAmount: 100,
      transactionCurrencyCode: "USD",
      baseAmount: 100,
      ratingStatus: "RATED",
      status: "DRAFT",
    },
  ],
  ...changes,
});
const discount = (
  changes: Partial<FinanceStudentDiscountSummary> = {},
): FinanceStudentDiscountSummary => ({
  id: "discount",
  code: "ATTACH",
  name: "Attachment reduction",
  scopeType: "INSTITUTION",
  academicUnitDepth: 0,
  programmeLevelId: "ug",
  programmeLevelCode: "UG",
  programmeLevelName: "Undergraduate",
  programmeStudyLevel: "1.1",
  targetType: "ALL_FEES",
  discountPercentage: 10,
  authorityReference: "Minute 7",
  effectiveFrom: stamp,
  status: "DRAFT",
  preparedByUserId: "maker",
  version: 9,
  ...changes,
});
let wrapper: VueWrapper;
let context: ReturnType<typeof operationalContext>;
let catalogues: FinanceFeeCatalogueSummary[];
let structures: FinanceFeeStructureSummary[];
let discounts: FinanceStudentDiscountSummary[];
let failPath: string | undefined;
let failWrites: boolean;
const academic = () => ({
  academicUnits: [
    { id: "faculty", code: "SCI", name: "Science", status: "ACTIVE", parentId: null },
    { id: "department", code: "CS", name: "Computing", status: "ACTIVE", parentId: "faculty" },
    { id: "retired", code: "OLD", name: "Old unit", status: "INACTIVE", parentId: null },
  ],
  programmeLevels: [
    { id: "ug", code: "UG", name: "Undergraduate", status: "ACTIVE" },
    { id: "pg", code: "PG", name: "Postgraduate", status: "ACTIVE" },
    { id: "short", code: "SHORT", name: "Short study", status: "ACTIVE" },
  ],
  programmes: [
    {
      id: "computing",
      code: "BSC",
      name: "Computing",
      programmeLevelId: "ug",
      owningAcademicUnitId: "department",
      status: "ACTIVE",
      maximumDurationPeriods: 8,
    },
    {
      id: "masters",
      code: "MSC",
      name: "Masters",
      programmeLevelId: "pg",
      owningAcademicUnitId: "faculty",
      status: "ACTIVE",
      maximumDurationPeriods: 2,
    },
    {
      id: "retired-programme",
      code: "OLD",
      name: "Retired programme",
      programmeLevelId: "ug",
      owningAcademicUnitId: "department",
      status: "INACTIVE",
      maximumDurationPeriods: 4,
    },
  ],
});
let overview: ReturnType<typeof ref<ReturnType<typeof academic> | null>>;
beforeEach(async () => {
  const actual = await vi.importActual<
    typeof import("../../../../packages/portal-shell/utils/register-page")
  >("../../../../packages/portal-shell/utils/register-page");

  vi.stubGlobal("useCompactRegisterAction", () => ({ bind: vi.fn(), bindWorkflow: vi.fn() }));
  vi.resetAllMocks();
  vi.mocked(requestRegisterPage).mockImplementation(actual.requestRegisterPage);
  context = operationalContext();
  catalogues = [catalogue()];
  structures = [structure()];
  discounts = [discount()];
  overview = ref(academic());
  failPath = undefined;
  failWrites = false;
  vi.stubGlobal("useAcademicSetup", () => ({
    overview,
    remember: vi.fn(),
    ensureOverview: vi.fn(),
  }));
  signedInAs({
    permissions: [
      "FINANCE_FEE_CATALOGUE_CREATE",
      "FINANCE_FEE_CATALOGUE_APPROVE",
      "FINANCE_FEE_PRICE_CREATE",
      "FINANCE_FEE_PRICE_APPROVE",
      "FINANCE_FEE_PRICE_RATE",
      "FINANCE_STUDENT_DISCOUNT_CREATE",
      "FINANCE_STUDENT_DISCOUNT_APPROVE",
      "FINANCE_FEE_STRUCTURE_READ",
      "FINANCE_FEE_STRUCTURE_CREATE",
      "FINANCE_FEE_STRUCTURE_APPROVE",
      "FINANCE_FEE_CATALOGUE_READ",
      "FINANCE_STUDENT_DISCOUNT_READ",
    ],
  });
  confirm.mockResolvedValue({ isConfirmed: true, value: "  Approved schedule  " });
  context.request.mockImplementation(async (path: string, options?: { method?: string }) => {
    if (path === failPath || path.split("?")[0] === failPath || (options?.method && failWrites))
      throw new Error("Unavailable");
    if (options?.method) return {};
    if (path.startsWith("/api/finance/registers/"))
      return financeRegisterPage(path, { catalogues, structures, discounts });
    if (path === "/api/admissions/applications/applicant-categories")
      return [{ code: "LOCAL", label: "Local applicants" }];
    throw new Error(`Unexpected ${path}`);
  });
});
function signedInAs({
  roles = [],
  permissions = [],
}: {
  roles?: string[];
  permissions?: string[];
}) {
  vi.stubGlobal("useEmhareAuth", () => ({
    isSystemAdministrator: ref(false),
    hasRole: (code: string) => roles.includes(code),
    hasPermission: (code: string) => permissions.includes(code),
  }));
}
afterEach(() => {
  wrapper?.unmount();
  vi.restoreAllMocks();
  vi.unstubAllGlobals();
});
async function render(tab?: string) {
  wrapper = mount(FeePage, {
    global: {
      stubs: {
        ...registerStubs,
        UDropdownMenu: defineComponent({
          props: ["items"],
          template:
            '<div><slot/><button v-for="item in items" @click="item.onSelect">{{item.label}}</button></div>',
        }),
        EmhareFeedbackState: operationalStubs.UAlert,
        EmhareRecordDrawer: operationalStubs.EmhareRecordDrawer,
        EmhareFeeStructureDrawer: StructureDrawer,
      },
    },
  });
  await flushPromises();
  if (tab) await clickButton(wrapper, tab);
}
const writes = () => context.request.mock.calls.filter(([, options]) => options?.method);
const field = (label: string) =>
  wrapper.findAll(".field").find((element) => element.attributes("data-label") === label)!;
async function fillDiscount() {
  await clickButton(wrapper, "New student discount");
  for (const [label, value] of [
    ["Discount code", "  ATTACH  "],
    ["Discount name", "  Attachment  "],
    ["Authority reference", "  Minute 9  "],
    ["Programme level", "ug"],
    ["Programme study level", "1.1"],
    ["Discount rate", "15"],
    ["Effective from", "2026-08-01T10:00"],
  ] as const)
    await setField(wrapper, label, value);
}
async function fillPrice() {
  await clickButton(wrapper, "Add price");
  await setField(wrapper, "Transaction amount", "120");
  await setField(wrapper, "Effective from", "2026-08-01T10:00");
}
describe("fee catalogue and effective price governance", () => {
  it.each(["TUITION", "tuition fee", "programme", "AR-STUDENT", "REV-TUITION"])(
    "searches governed definitions by %s",
    async (query) => {
      catalogues.push(
        catalogue({
          id: "other",
          code: "DINING",
          name: "Meals",
          chargeType: "DINING",
          receivableAccountCode: "AR-MEAL",
          revenueAccountCode: "REV-MEAL",
        }),
      );
      await render("Line-item catalogue");
      const page = await (wrapper.vm as any).feeLines.loadPage(0, 25, { search: query });
      expect(page.items.map((item: any) => item.catalogue.name)).toEqual(["Tuition fee"]);
      expect(context.request.mock.calls.at(-1)?.[0]).toContain(
        "search=" + encodeURIComponent(query).replaceAll("%20", "+"),
      );
    },
  );
  it("combines status and search filters and recovers an empty result", async () => {
    await render("Line-item catalogue");
    await wrapper.get("select").setValue("RETIRED");
    await flushPromises();
    expect(wrapper.text()).toContain("No fee definitions match");
    await wrapper.get("select").setValue("ACTIVE");
    await flushPromises();
    expect(wrapper.text()).toContain("No effective price");
  });
  it.each(["Fee code", "Fee name", "Receivable account code", "Revenue account code"])(
    "rejects a definition missing %s",
    async (missing) => {
      await render("Line-item catalogue");
      await clickButton(wrapper, "New line definition");
      for (const label of [
        "Fee code",
        "Fee name",
        "Receivable account code",
        "Revenue account code",
      ])
        await setField(wrapper, label, label === missing ? " " : "VALID");
      await clickButton(wrapper, "Create draft definition");
      expect(writes()).toHaveLength(0);
      expect(wrapper.find('[role="dialog"]').exists()).toBe(true);
    },
  );
  it.each([false, true])(
    "captures a definition with optional posting evidence present=%s",
    async (populated) => {
      await render("Line-item catalogue");
      await clickButton(wrapper, "New line definition");
      for (const label of [
        "Fee code",
        "Fee name",
        "Receivable account code",
        "Revenue account code",
      ])
        await setField(wrapper, label, "VALID");
      if (populated) {
        await setField(wrapper, "Tax code", " VAT ");
        await setField(wrapper, "Policy description", " Authority ");
      }
      await clickButton(wrapper, "Create draft definition");
      expect(writes()[0]).toEqual([
        "/api/finance/fee-catalogues",
        {
          method: "POST",
          body: expect.objectContaining({
            taxCode: populated ? "VAT" : null,
            description: populated ? "Authority" : null,
          }),
        },
      ]);
      expect(wrapper.find('[role="dialog"]').exists()).toBe(false);
    },
  );
  it("retains a rejected definition for retry and resets after cancellation", async () => {
    await render("Line-item catalogue");
    await clickButton(wrapper, "New line definition");
    for (const label of ["Fee code", "Fee name", "Receivable account code", "Revenue account code"])
      await setField(wrapper, label, "VALID");
    failWrites = true;
    await clickButton(wrapper, "Create draft definition");
    expect(context.showError).toHaveBeenCalledWith(
      "Fee definition could not be created",
      "Unavailable",
    );
    expect(field("Fee code").get("input").element.value).toBe("VALID");
    await clickButton(wrapper, "Cancel");
    await clickButton(wrapper, "New line definition");
    expect(field("Fee code").get("input").element.value).toBe("");
  });
  it.each([
    ["Activate", "catalogue", "/api/finance/fee-catalogues/catalogue/activate", 3],
    ["Approve", "draft", "/api/finance/fee-catalogues/rules/rule/approve", 7],
    ["Retire price", "approved", "/api/finance/fee-catalogues/rules/rule/retire", 7],
  ] as const)("requires evidence and version for %s", async (label, kind, path, version) => {
    catalogues = [
      catalogue({
        status: kind === "catalogue" ? "DRAFT" : "ACTIVE",
        rules:
          kind === "catalogue" ? [] : [rule({ status: kind === "draft" ? "DRAFT" : "APPROVED" })],
      }),
    ];
    await render("Line-item catalogue");
    await clickButton(wrapper, label);
    expect(writes()[0]).toEqual([
      path,
      { method: "POST", body: { reason: "Approved schedule", expectedVersion: version } },
    ]);
    const validator = confirm.mock.calls[0]![0].inputValidator;
    expect(validator(" ")).toBe("A complete reason is required.");
    expect(validator("Checked")).toBeUndefined();
  });
  it.each([{ isConfirmed: false }, { isConfirmed: true }, { isConfirmed: true, value: " " }])(
    "does not approve without confirmed evidence: %j",
    async (result) => {
      catalogues = [catalogue({ rules: [rule()] })];
      confirm.mockResolvedValue(result);
      await render("Line-item catalogue");
      await clickButton(wrapper, "Approve");
      expect(writes()).toHaveLength(0);
    },
  );
  it("applies effective rate with optimistic version and keeps unrated amounts explicit", async () => {
    catalogues = [
      catalogue({
        rules: [
          rule({
            status: "PENDING_RATE",
            ratingStatus: "UNRATED",
            baseAmount: null,
            transactionCurrencyCode: "ZWG",
          }),
        ],
      }),
    ];
    await render("Line-item catalogue");
    expect(wrapper.text()).toContain("Unrated");
    expect(wrapper.text()).toContain("Rate required");
    expect(wrapper.findAll("button").some((button) => button.text() === "Approve")).toBe(false);
    await clickButton(wrapper, "Apply rate");
    expect(writes()[0]).toEqual([
      "/api/finance/fee-catalogues/rules/rule/rate?expectedVersion=7",
      { method: "POST" },
    ]);
  });
  it("does not expose price changes on retired definitions or retired rules", async () => {
    catalogues = [
      catalogue({
        status: "RETIRED",
        taxCode: "VAT",
        rules: [
          rule({
            status: "RETIRED",
            effectiveUntil: stamp,
            scopes: [
              { id: "s1", scopeDimension: "PROGRAMME", referenceName: "Computing" },
              { id: "s2", scopeDimension: "MODULE", referenceCode: "CSC101" },
            ],
          }),
        ],
      }),
    ];
    await render("Line-item catalogue");
    expect(wrapper.text()).toContain("Programme · Computing");
    expect(wrapper.text()).toContain("Module · CSC101");
    expect(wrapper.text()).toContain("VAT");
    expect(wrapper.get("tbody").text()).not.toMatch(/Activate|Retire price/);
  });
  it.each(["USD", "ZWG"])(
    "creates a global %s price without inventing exchange evidence",
    async (currency) => {
      await render("Line-item catalogue");
      await fillPrice();
      await setField(wrapper, "Transaction currency", currency);
      await clickButton(wrapper, "Add dimension");
      expect(wrapper.findAll('.field[data-label="Dimension"]')).toHaveLength(1);
      await wrapper.get('button[aria-label="Remove scope"]').trigger("click");
      expect(wrapper.findAll('.field[data-label="Dimension"]')).toHaveLength(1);
      await clickButton(wrapper, "Create draft price");
      expect(writes()[0]).toEqual([
        "/api/finance/fee-catalogues/catalogue/rules",
        {
          method: "POST",
          body: {
            transactionCurrencyCode: currency,
            transactionAmount: 120,
            effectiveFrom: new Date("2026-08-01T10:00").toISOString(),
            effectiveUntil: null,
            scopes: [
              {
                scopeDimension: "GLOBAL",
                referenceId: null,
                referenceCode: null,
                referenceName: null,
              },
            ],
          },
        },
      ]);
      expect(context.notify).toHaveBeenCalledWith(
        expect.objectContaining({
          title:
            currency === "USD"
              ? "Draft effective price created"
              : "Foreign-currency price captured for rating",
        }),
      );
    },
  );
  it("validates non-global scope references, adds/removes dimensions, and clears identifiers on global scope", async () => {
    await render("Line-item catalogue");
    await fillPrice();
    await setField(wrapper, "Dimension", "PROGRAMME");
    await clickButton(wrapper, "Create draft price");
    expect(writes()).toHaveLength(0);
    await wrapper.get('input[placeholder="UUID"]').setValue(" programme-id ");
    await setField(wrapper, "Reference name", " Computing ");
    await clickButton(wrapper, "Add dimension");
    expect(wrapper.findAll('.field[data-label="Dimension"]')).toHaveLength(2);
    await wrapper.findAll('button[aria-label="Remove scope"]')[1]!.trigger("click");
    await setField(wrapper, "Effective until", "2026-09-01T10:00");
    await clickButton(wrapper, "Create draft price");
    expect(writes()[0]![1].body).toMatchObject({
      scopes: [
        {
          scopeDimension: "PROGRAMME",
          referenceId: "programme-id",
          referenceCode: null,
          referenceName: "Computing",
        },
      ],
      effectiveUntil: new Date("2026-09-01T10:00").toISOString(),
    });
    await fillPrice();
    await setField(wrapper, "Dimension", "MODULE");
    await clickButton(wrapper, "Add dimension");
    await setField(wrapper, "Dimension", "GLOBAL");
    expect(wrapper.findAll('.field[data-label="Dimension"]')).toHaveLength(1);
    expect(wrapper.find('input[placeholder="UUID"]').exists()).toBe(false);
  });
  it("retains failed price values, cancels without submission, and surfaces failed operations", async () => {
    catalogues = [catalogue({ rules: [rule()] })];
    await render("Line-item catalogue");
    await fillPrice();
    failWrites = true;
    await clickButton(wrapper, "Create draft price");
    expect(context.showError).toHaveBeenCalledWith(
      "Effective price could not be created",
      "Unavailable",
    );
    expect(field("Transaction amount").get("input").element.value).toBe("120");
    await clickButton(wrapper, "Cancel");
    await clickButton(wrapper, "Approve");
    expect(context.showError).toHaveBeenCalledWith(
      "Finance operation could not be completed",
      "Unavailable",
    );
  });
});
describe("complete schedules and governed student discounts", () => {
  it.each(["activate", "retire"] as const)(
    "governs complete schedule %s with immutable version evidence",
    async (action) => {
      structures = [
        structure({
          status: action === "activate" ? "DRAFT" : "ACTIVE",
          applicantCategoryCode: "LOCAL",
        }),
      ];
      await render();
      expect(wrapper.text()).toContain("Local applicants");
      await clickButton(wrapper, action === "activate" ? "Verify and activate" : "Retire");
      expect(writes()[0]).toEqual([
        `/api/finance/fee-structures/structure/${action}`,
        { method: "POST", body: { reason: "Approved schedule", expectedVersion: 8 } },
      ]);
    },
  );
  it("blocks unrated schedule activation and retains unknown applicant-category labels", async () => {
    const pending = structure({
      transactionCurrencyCode: "ZWG",
      applicantCategoryCode: "SPECIAL_CASE",
    });
    pending.lines[0]!.ratingStatus = "UNRATED";
    pending.lines[0]!.baseAmount = null;
    structures = [pending];
    await render();
    expect(wrapper.text()).toContain("Special Case");
    expect(wrapper.text()).toContain("Exchange rate required");
    expect(
      wrapper
        .findAll("button")
        .find((button) => button.text() === "Verify and activate")!
        .attributes("disabled"),
    ).toBeDefined();
    expect(writes()).toHaveLength(0);
  });
  it.each([{ isConfirmed: false }, { isConfirmed: true, value: " " }])(
    "cancels schedule changes without writes: %j",
    async (result) => {
      confirm.mockResolvedValue(result);
      await render();
      await clickButton(wrapper, "Verify and activate");
      expect(writes()).toHaveLength(0);
    },
  );
  it("renders precedence, totals, tax, rating and reversible line-item expansion", async () => {
    const academicSchedule = structure({
      feeContext: "ACADEMIC",
      scopeType: "PROGRAMME",
      scopeReferenceCode: "BSC",
      scopeReferenceName: "Computing",
      status: "RETIRED",
    });
    academicSchedule.lines[0]!.taxCode = "VAT";
    academicSchedule.lines[0]!.ratingStatus = "UNRATED";
    structures = [
      academicSchedule,
      structure({ id: "accommodation", feeContext: "ACCOMMODATION", status: "ACTIVE" }),
      structure({ id: "fallback", feeContext: "ACADEMIC", scopeType: "INSTITUTION" }),
    ];
    await render("Student fee structures");
    expect(wrapper.text()).toContain("Programme · BSC · Computing");
    expect(wrapper.text()).toContain("Global accommodation rate");
    expect(wrapper.text()).toContain("Institution default");
    await clickButton(wrapper, "Review charges");
    expect(wrapper.text()).toContain("Semester tuition");
    expect(wrapper.text()).toContain("VAT");
    expect(wrapper.text()).toContain("Rate required");
    expect(wrapper.text()).toContain("Total");
    await clickButton(wrapper, "Close");
    expect(wrapper.text()).not.toContain("Semester tuition");
  });
  it("passes the correct context to the shared structure drawer and reloads after creation", async () => {
    await render();
    await clickButton(wrapper, "Configure application fee");
    expect(wrapper.get("[data-structure-drawer]").text()).toContain("APPLICATION");
    const before = context.request.mock.calls.length;
    await clickButton(wrapper, "Saved structure");
    expect(context.request.mock.calls.length).toBe(before + 5);
    await clickButton(wrapper, "Close structure");
    await clickButton(wrapper, "Student fee structures");
    await clickButton(wrapper, "New student fee structure");
    expect(wrapper.get("[data-structure-drawer]").text()).toContain("ACADEMIC");
  });
  it.each([
    "Discount code",
    "Discount name",
    "Authority reference",
    "Discount rate",
    "Effective from",
  ])("does not persist discount missing %s", async (missing) => {
    await render("Student discounts");
    await fillDiscount();
    await setField(wrapper, missing, missing === "Discount rate" ? "100" : "");
    await clickButton(wrapper, "Create draft discount");
    expect(writes()).toHaveLength(0);
    expect(wrapper.find('[role="dialog"]').exists()).toBe(true);
  });
  it.each(["global", "unit", "programme"] as const)(
    "snapshots %s discount scope with authoritative hierarchy and optional dates",
    async (scope) => {
      await render("Student discounts");
      await fillDiscount();
      if (scope !== "global") await setField(wrapper, "Academic unit", "department");
      if (scope === "programme") {
        await setField(wrapper, "Programme", "computing");
        await setField(wrapper, "Apply reduction to", "FEE_LINE");
        await setField(wrapper, "Fee line", "catalogue");
        await setField(wrapper, "Effective until", "2026-09-01T10:00");
      }
      await clickButton(wrapper, "Create draft discount");
      expect(writes()[0]).toEqual([
        "/api/finance/student-discounts",
        {
          method: "POST",
          body: expect.objectContaining({
            code: "ATTACH",
            name: "Attachment",
            authorityReference: "Minute 9",
            academicUnitId: scope === "global" ? null : "department",
            academicUnitDepth: scope === "global" ? 0 : 2,
            programmeId: scope === "programme" ? "computing" : null,
            programmeLevelCode: "UG",
            programmeStudyLevel: "1.1",
            feeCatalogueId: scope === "programme" ? "catalogue" : null,
            effectiveUntil:
              scope === "programme" ? new Date("2026-09-01T10:00").toISOString() : null,
          }),
        },
      ]);
      expect(wrapper.find('[role="dialog"]').exists()).toBe(false);
    },
  );
  it("uses only active academic references and clears incompatible programme/study-level choices", async () => {
    await render("Student discounts");
    await fillDiscount();
    expect(field("Programme level").text()).not.toContain("Short study");
    expect(field("Academic unit").text()).not.toContain("Old unit");
    expect(field("Programme").text()).not.toContain("Retired programme");
    await setField(wrapper, "Programme", "computing");
    await setField(wrapper, "Programme study level", "4.2");
    await setField(wrapper, "Programme level", "pg");
    expect(field("Programme").get("select").element.value).toBe("");
    expect(field("Programme study level").get("select").element.value).toBe("");
    expect(field("Programme").text()).toContain("Masters");
    await setField(wrapper, "Programme", "masters");
    await setField(wrapper, "Academic unit", "department");
    expect(field("Programme").get("select").element.value).toBe("");
  });
  it("requires a targeted fee line and clears that target when changed to all fees", async () => {
    await render("Student discounts");
    await fillDiscount();
    await setField(wrapper, "Apply reduction to", "FEE_LINE");
    await clickButton(wrapper, "Create draft discount");
    expect(writes()).toHaveLength(0);
    await setField(wrapper, "Fee line", "catalogue");
    await setField(wrapper, "Apply reduction to", "ALL_FEES");
    await clickButton(wrapper, "Create draft discount");
    expect(writes()[0]![1].body.feeCatalogueId).toBeNull();
  });
  it("handles failed discount saves without losing inputs, then cancels and resets", async () => {
    await render("Student discounts");
    await fillDiscount();
    failWrites = true;
    await clickButton(wrapper, "Create draft discount");
    expect(context.showError).toHaveBeenCalledWith(
      "Student discount could not be created",
      "Unavailable",
    );
    expect(field("Discount code").get("input").element.value).toBe("  ATTACH  ");
    await clickButton(wrapper, "Cancel");
    await clickButton(wrapper, "New student discount");
    expect(field("Discount code").get("input").element.value).toBe("");
  });
  it.each(["activate", "retire"] as const)("requires evidence for discount %s", async (action) => {
    discounts = [
      discount({
        status: action === "activate" ? "DRAFT" : "ACTIVE",
        programmeId: "computing",
        programmeCode: "BSC",
        programmeName: "Computing",
        academicUnitId: "department",
        academicUnitCode: "CS",
        academicUnitName: "Computing Department",
        targetType: "FEE_LINE",
        feeCode: "TUITION",
        feeName: "Tuition",
      }),
    ];
    await render("Student discounts");
    expect(wrapper.text()).toContain("Computing Department");
    await clickButton(wrapper, action === "activate" ? "Activate" : "Retire");
    expect(writes()[0]).toEqual([
      `/api/finance/student-discounts/discount/${action}`,
      { method: "POST", body: { reason: "Approved schedule", expectedVersion: 9 } },
    ]);
  });
  it("cancels discount approval and leaves retired discounts immutable", async () => {
    confirm.mockResolvedValue({ isConfirmed: false });
    await render("Student discounts");
    await clickButton(wrapper, "Activate");
    expect(writes()).toHaveLength(0);
    discounts = [discount({ status: "RETIRED", academicUnitId: "department" })];
    await clickButton(wrapper, "Refresh");
    expect(wrapper.get("tbody").text()).toContain("Academic unit");
    expect(wrapper.get("tbody").text()).not.toMatch(/Activate|Retire price/);
  });
  it("surfaces register failure and recovers empty registers on refresh", async () => {
    failPath = "/api/finance/registers/structures";
    await render();
    expect(context.showError).toHaveBeenCalledWith(
      "Fee catalogue register could not be loaded",
      "Unavailable",
    );
    failPath = undefined;
    structures = [];
    discounts = [];
    await clickButton(wrapper, "Refresh");
    expect(wrapper.text()).toContain("No application fees configured");
    await clickButton(wrapper, "Student fee structures");
    expect(wrapper.text()).toContain("No student fee structures configured");
    await clickButton(wrapper, "Student discounts");
    expect(wrapper.text()).toContain("No student discounts configured");
  });
});

it.each([
  ["fee-structures", "structure", "activate", "DRAFT", "Activate complete fee structure?"],
  ["fee-structures", "structure", "retire", "ACTIVE", "Retire fee structure?"],
  ["fee-catalogues", "catalogue", "activate", "DRAFT", "Activate fee definition?"],
  ["fee-rules", "rule", "rate", "PENDING_RATE", "Apply effective exchange rate?"],
  ["fee-rules", "rule", "approve", "DRAFT", "Approve effective price?"],
  ["fee-rules", "rule", "retire", "APPROVED", "Retire effective price?"],
  ["student-discount-rules", "discount", "activate", "DRAFT", "Activate student discount?"],
  ["student-discount-rules", "discount", "retire", "ACTIVE", "Retire student discount?"],
])("defers %s %s %s until its existing confirmation", async (kind, id, action, status, title) => {
  if (kind === "fee-structures") structures = [structure({ status: status as never })];
  if (kind === "fee-catalogues") catalogues = [catalogue({ status: status as never })];
  if (kind === "fee-rules")
    catalogues = [catalogue({ rules: [rule({ status: status as never })] })];
  if (kind === "student-discount-rules") discounts = [discount({ status: status as never })];
  confirm.mockResolvedValue({ isConfirmed: false });
  compactRecordActionRoute(kind!, id!, undefined, action);
  await render();
  expect(confirm).toHaveBeenCalledWith(expect.objectContaining({ title }));
  expect(context.request.mock.calls.some(([, options]) => options?.method)).toBe(false);
});

it("opens Add price with the chosen fee definition", async () => {
  compactRecordActionRoute("fee-catalogues", "catalogue", undefined, "add-price");
  await render();
  expect(wrapper.text()).toContain("Add effective price · TUITION");
});

it("opens an academic fee structure in its existing register tab", async () => {
  structures = [structure({ feeContext: "ACADEMIC" })];
  confirm.mockResolvedValue({ isConfirmed: false });
  compactRecordActionRoute("fee-structures", "structure", undefined, "activate");
  await render();
  expect(wrapper.text()).toContain("Undergraduate schedule");
  expect(confirm).toHaveBeenCalledWith(
    expect.objectContaining({ title: "Activate complete fee structure?" }),
  );
});

it("applies the effective exchange rate only after confirming the fee price", async () => {
  const price = rule({ status: "PENDING_RATE" });
  catalogues = [catalogue({ rules: [price] })];
  confirm.mockResolvedValue({ isConfirmed: true });
  compactRecordActionRoute("fee-rules", price.id, undefined, "rate");
  await render();
  expect(context.request).toHaveBeenCalledWith(
    `/api/finance/fee-catalogues/rules/${price.id}/rate?expectedVersion=${price.version}`,
    { method: "POST" },
  );
});

it("matches fee scope and reduction columns to the visible description", async () => {
  await render("Student discounts");

  const query = wrapper.getComponent(registerStubs.EmharePaginatedTable).props("queryFields");
  expect(query.scope(discount())).toContain("Global");
  expect(query.scope(discount({ programmeId: "1", programmeCode: "BCS" }))).toContain(
    "Programme BCS",
  );
  expect(query.scope(discount({ academicUnitId: "1", academicUnitCode: "SCI" }))).toContain(
    "Academic unit SCI",
  );
  expect(query.targetType(discount())).toContain("All fee lines");
  expect(query.targetType({ targetType: "FEE", feeCode: "LAB", feeName: "Lab fee" })).toBe(
    "LAB Lab fee",
  );
});
it("skips all unrelated registers for a discount reader", async () => {
  signedInAs({ permissions: ["FINANCE_STUDENT_DISCOUNT_READ"] });
  await render();
  const requested = context.request.mock.calls
    .map(([path]) => path)
    .filter((path) => path.startsWith("/api/finance/"));
  expect(requested).toEqual([expect.stringContaining("/registers/discounts?")]);
});
it("skips discount lookup and tolerates denied applicant categories for a catalogue reader", async () => {
  signedInAs({ permissions: ["FINANCE_FEE_CATALOGUE_READ"] });
  failPath = "/api/admissions/applications/applicant-categories";
  await render();
  const requested = context.request.mock.calls
    .map(([path]) => path)
    .filter((path) => path.startsWith("/api/finance/"));
  expect(requested).toEqual([expect.stringContaining("/registers/feeLines?")]);
  expect(context.showError).not.toHaveBeenCalled();
});
it.each(["/api/finance/registers/feeLines", "/api/finance/registers/discounts"])(
  "still loads fee structures if %s is unavailable",
  async (path) => {
    failPath = path;
    await render();
    expect(context.showError).not.toHaveBeenCalled();
    expect(context.request).toHaveBeenCalledWith(expect.stringContaining("/registers/structures?"));
  },
);
it("loads a targeted fee definition outside the first page", async () => {
  window.history.replaceState(null, "", "/?recordKind=fee-catalogues&recordId=catalogue");
  try {
    compactRecordActionRoute("fee-catalogues", "catalogue", undefined, "add-price");
    failPath = "/api/finance/registers/feeLines";
    await render();
    expect(context.request).toHaveBeenCalledWith(
      expect.stringContaining("/registers/catalogues?page=0&size=25&id=catalogue"),
    );
    expect(wrapper.text()).toContain("Add effective price · TUITION");
  } finally {
    window.history.replaceState(null, "", "/");
  }
});
it("hydrates flattened price projections with and without scopes and ignores unpriced lines", async () => {
  const fallback = context.request.getMockImplementation()!;
  const flat = {
    ...catalogue(),
    ...rule(),
    catalogueId: "catalogue",
    ruleId: "rule",
    ruleRevision: 7,
    ruleStatus: "DRAFT",
  };
  context.request.mockImplementation(async (path: string, options?: any) => {
    if (path.startsWith("/api/finance/registers/feeLines?"))
      return {
        items: [
          { ...catalogue(), id: "no-price", catalogueId: "no-price" },
          flat,
          {
            ...flat,
            id: "scoped",
            ruleId: "scoped",
            scopeDetails: JSON.stringify([{ scopeDimension: "GLOBAL" }]),
          },
        ],
        totalElements: 3,
      };
    return fallback(path, options);
  });
  compactRecordActionRoute("fee-rules", "scoped", undefined, "approve");
  confirm.mockResolvedValue({ isConfirmed: false });
  await render();
  expect(confirm).toHaveBeenCalledWith(
    expect.objectContaining({ title: "Approve effective price?" }),
  );
  expect(writes()).toHaveLength(0);
});

it("uses a single schedule table and opens a review panel with approval history", async () => {
  structures = [
    {
      ...structure({ feeContext: "ACADEMIC", status: "ACTIVE", activatedAt: stamp }),
      activationReason: "Minute 12",
    } as FinanceFeeStructureSummary,
  ];
  await render("Student fee structures");
  expect(wrapper.find(".emhare-register-counts").exists()).toBe(false);
  expect(wrapper.get("thead").text()).toContain("Applies to");
  await clickButton(wrapper, "Undergraduate schedule");
  expect(wrapper.get("[role=dialog]").text()).toContain("Semester tuition");
  await clickButton(wrapper, "Approval history");
  expect(wrapper.get("[role=dialog]").text()).toContain("Minute 12");
  expect(writes()).toHaveLength(0);
});

it("filters price approval and exchange rates before pagination and isolates tabs", async () => {
  catalogues = [
    catalogue({
      rules: [rule(), rule({ id: "pending", status: "PENDING_RATE", ratingStatus: "UNRATED" })],
    }),
  ];
  await render("Line-item catalogue");
  await wrapper.get('[aria-label="Status"]').setValue("PRICE_DRAFT");
  await flushPromises();
  expect(wrapper.findAll("tbody tr")).toHaveLength(1);
  await wrapper.get('[aria-label="Exchange rate"]').setValue("UNRATED");
  await flushPromises();
  expect(wrapper.text()).toContain("No fee definitions match");
  await wrapper.get('[aria-label="Status"]').setValue("PRICE_PENDING_RATE");
  await flushPromises();
  expect(wrapper.text()).toContain("Apply rate");
  await clickButton(wrapper, "Application fees");
  expect(wrapper.get<HTMLSelectElement>('[aria-label="Status"]').element.value).toBe("ALL");
  expect(wrapper.get<HTMLSelectElement>('[aria-label="Exchange rate"]').element.value).toBe("ALL");
});
it("shows price scope, approval and retirement evidence without making changes", async () => {
  catalogues = [
    Object.assign(catalogue({ rules: [rule()] }), {
      createdAt: stamp,
      priceCreatedAt: stamp,
      approvedAt: stamp,
      approvalReason: "Minute 101",
      priceRetiredAt: stamp,
      priceRetirementReason: "Replaced price",
    }),
  ];
  await render("Line-item catalogue");
  await clickButton(wrapper, "Tuition fee");
  expect(wrapper.get("[role=dialog]").text()).toContain("All eligible records");
  await wrapper.get("[role=dialog] nav button:last-child").trigger("click");
  expect(wrapper.text()).toContain("Minute 101");
  expect(wrapper.text()).toContain("Replaced price");
  expect(writes()).toHaveLength(0);
});
it("keeps approval and edit actions off a read-only discount profile", async () => {
  signedInAs({ permissions: ["FINANCE_STUDENT_DISCOUNT_READ"] });
  discounts = [discount()];
  await render();
  await clickButton(wrapper, "View details");
  expect(wrapper.get("[role=dialog]").text()).toContain(discounts[0]!.authorityReference);
  expect(wrapper.text()).not.toContain("New student discount");
  expect(wrapper.text()).not.toContain("Activate");
  expect(writes()).toHaveLength(0);
});

it("keeps application fee filters separate and surfaces a failed refresh", async () => {
  await render();
  await wrapper.get('[aria-label="Exchange rate"]').setValue("UNRATED");
  await flushPromises();
  expect(context.request).toHaveBeenCalledWith(
    expect.stringMatching(/structures.*application=true.*rating=UNRATED/),
  );
  failPath = "/api/finance/registers/structures";
  await wrapper.get('[aria-label="Status"]').setValue("ACTIVE");
  await flushPromises();
  expect(context.showError).toHaveBeenCalledWith("Could not filter fees", "Unavailable");
});
