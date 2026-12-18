// Author: Tinashe K
import { interactiveTableStubs } from "../../../../tests/unit/support/operational-page";
import { flushPromises, mount } from "@vue/test-utils";
import { computed, defineComponent, nextTick, onMounted, reactive, ref } from "vue";
import { beforeEach, describe, expect, it, vi } from "vitest";
import RegistrationGovernance from "../../pages/operations/registration-governance.vue";

const { fire } = vi.hoisted(() => ({ fire: vi.fn() }));
vi.mock("sweetalert2", () => ({ default: { fire } }));
const request = vi.fn();
const showError = vi.fn();
const notify = vi.fn();
const grantedPermissions = new Set<string>();

const windowRecord = {
  id: "window-1",
  code: "2026-NORMAL",
  name: "Normal registration",
  academicPeriodId: "period-1",
  windowType: "NORMAL",
  opensAt: "2026-08-01T00:00:00Z",
  closesAt: "2026-09-30T00:00:00Z",
  status: "DRAFT",
  programmeLevelId: null,
  academicUnitId: null,
  programmeId: null,
  studentType: null,
  studyStage: null,
  minimumModuleCount: 3,
  maximumModuleCount: 6,
  minimumCredits: 36,
  maximumCredits: 72,
  ruleConfigurationJson: "{}",
  requestedByUserId: "maker",
  requestedAt: "2026-07-01T00:00:00Z",
  approvedByUserId: null,
  approvedAt: null,
  approvalReason: null,
  retiredByUserId: null,
  retiredAt: null,
  retirementReason: null,
  version: 0,
};
const emptyOverrides = {
  content: [],
  totalElements: 0,
  totalPages: 0,
  number: 0,
  size: 25,
  first: true,
  last: true,
};

async function render() {
  const wrapper = mount(RegistrationGovernance, {
    global: {
      stubs: {
        ...interactiveTableStubs,
        UDashboardPanel: defineComponent({
          template: "<main><slot name='header' /><slot name='body' /><slot /></main>",
        }),
        UDashboardNavbar: defineComponent({
          template: "<header><slot name='leading' /><slot name='right' /></header>",
        }),
        UDashboardSidebarCollapse: true,
        UAlert: true,
        UButton: defineComponent({
          props: ["label"],
          emits: ["click"],
          template: "<button @click='$emit(`click`)'>{{ label }}</button>",
        }),
        UFormField: defineComponent({ template: "<label><slot /></label>" }),
        UInput: true,
        USelect: true,
        UTextarea: true,
        UCheckbox: true,
        EmhareStatusPill: true,
        EmhareRecordDrawer: defineComponent({
          props: ["open"],
          template: "<aside v-if='open'><slot name='body' /><slot name='footer' /></aside>",
        }),
      },
    },
  });
  await flushPromises();
  return wrapper;
}

beforeEach(() => {
  vi.resetAllMocks();
  grantedPermissions.clear();
  grantedPermissions.add("STUDENT_RECORDS_REGISTRATION_WINDOW_MANAGE");
  grantedPermissions.add("STUDENT_RECORDS_REGISTRATION_WINDOW_APPROVE");
  grantedPermissions.add("STUDENT_RECORDS_REGISTRATION_OVERRIDE_REQUEST");
  grantedPermissions.add("STUDENT_RECORDS_REGISTRATION_OVERRIDE_APPROVE");
  for (const [name, value] of Object.entries({ computed, onMounted, reactive, ref })) {
    vi.stubGlobal(name, value);
  }
  vi.stubGlobal("defineOptions", vi.fn());
  vi.stubGlobal("definePageMeta", vi.fn());
  vi.stubGlobal("useEmhareApi", () => ({ request, errorMessage: (error: Error) => error.message }));
  vi.stubGlobal("useEmhareAuth", () => ({
    hasPermission: (permission: string) => grantedPermissions.has(permission),
  }));
  vi.stubGlobal("useEmhareConfirm", () => ({ showError }));
  vi.stubGlobal("useToast", () => ({ add: notify }));
  request.mockImplementation(async (url: string, options?: { method?: string }) => {
    if (options?.method === "POST") return windowRecord;
    if (url.includes("/windows"))
      return { ...emptyOverrides, content: [windowRecord], totalElements: 1, totalPages: 1 };
    if (url.includes("/overrides")) return emptyOverrides;
    if (url === "/api/academic/overview")
      return {
        academicPeriods: [{ id: "period-1", code: "2026-S1", name: "Semester 1" }],
        programmeLevels: [],
        academicUnits: [],
        programmes: [],
      };
    if (url === "/api/student-records/conversions")
      return [
        {
          id: "conversion-1",
          status: "COMPLETED",
          programmeEnrolmentStatus: "ACTIVE",
          studentId: "student-1",
          studentNumber: "R260001",
          programmeEnrolmentId: "enrolment-1",
          programmeCode: "HCS",
        },
      ];
    throw new Error(`Unexpected URL: ${url}`);
  });
});

describe("registration governance workspace", () => {
  it("loads only the queues and catalogue allowed by the current permission bundle", async () => {
    grantedPermissions.clear();
    grantedPermissions.add("STUDENT_RECORDS_REGISTRATION_WINDOW_MANAGE");

    const wrapper = await render();
    const page = wrapper.vm as unknown as Record<string, any>;

    expect(page.canManageWindows).toBe(true);
    expect(page.canApproveWindows).toBe(false);
    expect(page.canRequestOverrides).toBe(false);
    expect(page.canApproveOverrides).toBe(false);
    expect(request).not.toHaveBeenCalledWith(expect.stringContaining("/overrides"));
    expect(request).not.toHaveBeenCalledWith("/api/student-records/conversions");
    expect(page.overrides.content).toEqual([]);
    expect(page.conversions).toEqual([]);
  });

  it("reports a workspace load failure and always clears the loading state", async () => {
    request.mockRejectedValueOnce(new Error("governance offline"));

    const wrapper = await render();
    const page = wrapper.vm as unknown as Record<string, any>;

    expect(page.loadError).toBe("governance offline");
    expect(page.loading).toBe(false);
  });

  it("builds catalogue labels and filters conversions to active completed enrolments", async () => {
    request.mockImplementation(async (url: string) => {
      if (url.includes("/windows")) return emptyOverrides;
      if (url.includes("/overrides")) return emptyOverrides;
      if (url === "/api/academic/overview")
        return {
          academicPeriods: [{ id: "period-1", code: "2026-S1", name: "Semester 1" }],
          programmeLevels: [{ id: "level-1", code: "UG", name: "Undergraduate" }],
          academicUnits: [{ id: "unit-1", code: "CMP", name: "Computer Engineering" }],
          programmes: [{ id: "programme-1", code: "HCS", name: "Computer Science" }],
        };
      if (url === "/api/student-records/conversions")
        return [
          {
            id: "eligible",
            status: "COMPLETED",
            programmeEnrolmentStatus: "ACTIVE",
            studentNumber: "R260001",
            programmeCode: "HCS",
          },
          {
            id: "pending",
            status: "PENDING",
            programmeEnrolmentStatus: "ACTIVE",
            studentNumber: "R260002",
            programmeCode: "HCS",
          },
          {
            id: "inactive",
            status: "COMPLETED",
            programmeEnrolmentStatus: "INACTIVE",
            studentNumber: "R260003",
            programmeCode: "HCS",
          },
        ];
      throw new Error(`Unexpected URL: ${url}`);
    });

    const wrapper = await render();
    const page = wrapper.vm as unknown as Record<string, any>;

    expect(page.periodItems).toEqual([{ label: "2026-S1 · Semester 1", value: "period-1" }]);
    expect(page.levelItems).toContainEqual({ label: "UG · Undergraduate", value: "level-1" });
    expect(page.unitItems).toContainEqual({
      label: "CMP · Computer Engineering",
      value: "unit-1",
    });
    expect(page.programmeItems).toContainEqual({
      label: "HCS · Computer Science",
      value: "programme-1",
    });
    expect(page.conversionItems).toEqual([{ label: "R260001 · HCS", value: "eligible" }]);
  });

  it("creates a scoped draft registration window", async () => {
    const wrapper = await render();
    const page = wrapper.vm as unknown as Record<string, any>;
    page.openWindowDrawer();
    Object.assign(page.windowForm, {
      code: "2026-NORMAL",
      name: "Normal registration",
      academicPeriodId: "period-1",
    });

    await page.createWindow();

    expect(request).toHaveBeenCalledWith(
      "/api/student-records/registration-governance/windows",
      expect.objectContaining({
        method: "POST",
        body: expect.objectContaining({ code: "2026-NORMAL", academicPeriodId: "period-1" }),
      }),
    );
    expect(page.windowDrawerOpen).toBe(false);
    expect(notify).toHaveBeenCalledWith(expect.objectContaining({ title: "Window created" }));
  });

  it("normalizes optional window scope, limits, and policy switches", async () => {
    const wrapper = await render();
    const page = wrapper.vm as unknown as Record<string, any>;
    page.openWindowDrawer();
    Object.assign(page.windowForm, {
      code: "2026-LATE",
      name: "Late registration",
      academicPeriodId: "period-1",
      programmeLevelId: "level-1",
      academicUnitId: "unit-1",
      programmeId: "programme-1",
      studentType: "PART_TIME",
      studyStage: "2",
      minimumModuleCount: "",
      maximumModuleCount: "5",
      minimumCredits: "12.5",
      maximumCredits: "",
      requireProgression: true,
      requireFinancialClearance: true,
    });

    await page.createWindow();

    expect(request).toHaveBeenCalledWith(
      "/api/student-records/registration-governance/windows",
      expect.objectContaining({
        body: expect.objectContaining({
          programmeLevelId: "level-1",
          academicUnitId: "unit-1",
          programmeId: "programme-1",
          studentType: "PART_TIME",
          studyStage: 2,
          minimumModuleCount: null,
          maximumModuleCount: 5,
          minimumCredits: 12.5,
          maximumCredits: null,
          ruleConfigurationJson: JSON.stringify({
            requireProgression: true,
            requireFinancialClearance: true,
          }),
        }),
      }),
    );
  });

  it("guards incomplete windows and reports create failures", async () => {
    const wrapper = await render();
    const page = wrapper.vm as unknown as Record<string, any>;

    await page.createWindow();
    page.openWindowDrawer();
    Object.assign(page.windowForm, { code: "CODE", name: "Name", academicPeriodId: "period-1" });
    request.mockRejectedValueOnce(new Error("duplicate code"));
    await page.createWindow();

    expect(showError).toHaveBeenCalledWith(
      "Registration window could not be created",
      "duplicate code",
    );
    expect(page.saving).toBe(false);
  });

  it("records an independent window activation reason", async () => {
    const wrapper = await render();
    const page = wrapper.vm as unknown as Record<string, any>;
    fire.mockResolvedValue({ isConfirmed: true, value: "Calendar and scope verified." });

    await page.decide("window", windowRecord, "activate");

    expect(request).toHaveBeenCalledWith(
      "/api/student-records/registration-governance/windows/window-1/activate",
      {
        method: "POST",
        body: { expectedVersion: 0, reason: "Calendar and scope verified." },
      },
    );
  });

  it.each([
    ["retire", "warning", "Retire window?"],
    ["approve", "question", "Approve override?"],
    ["reject", "warning", "Reject override?"],
  ] as const)(
    "records a %s decision with the expected warning treatment",
    async (action, icon, title) => {
      const wrapper = await render();
      const page = wrapper.vm as unknown as Record<string, any>;
      fire.mockResolvedValue({ isConfirmed: true, value: "  Evidence checked.  " });
      const kind = action === "retire" ? "window" : "override";
      const record = { ...windowRecord, id: `${kind}-1`, version: 3 };

      await page.decide(kind, record, action);

      expect(fire).toHaveBeenCalledWith(expect.objectContaining({ icon, title }));
      expect(request).toHaveBeenCalledWith(
        `/api/student-records/registration-governance/${kind === "window" ? "windows" : "overrides"}/${kind}-1/${action}`,
        { method: "POST", body: { expectedVersion: 3, reason: "Evidence checked." } },
      );
    },
  );

  it("does not submit cancelled or blank governance decisions", async () => {
    const wrapper = await render();
    const page = wrapper.vm as unknown as Record<string, any>;
    request.mockClear();
    fire.mockResolvedValueOnce({ isConfirmed: false }).mockResolvedValueOnce({
      isConfirmed: true,
      value: "   ",
    });

    await page.decide("window", windowRecord, "activate");
    await page.decide("window", windowRecord, "activate");

    expect(request).not.toHaveBeenCalled();
  });

  it("reports decision failures and clears saving", async () => {
    const wrapper = await render();
    const page = wrapper.vm as unknown as Record<string, any>;
    fire.mockResolvedValue({ isConfirmed: true, value: "Verified" });
    request.mockRejectedValueOnce(new Error("stale version"));

    await page.decide("override", { ...windowRecord, id: "override-1" }, "approve");

    expect(showError).toHaveBeenCalledWith(
      "Override decision could not be recorded",
      "stale version",
    );
    expect(page.saving).toBe(false);
  });

  it("requests a student- and period-scoped deadline override", async () => {
    const wrapper = await render();
    const page = wrapper.vm as unknown as Record<string, any>;
    page.openOverrideDrawer();
    Object.assign(page.overrideForm, {
      conversionId: "conversion-1",
      academicPeriodId: "period-1",
      reason: "Documented exceptional access.",
    });

    await page.requestOverride();

    expect(request).toHaveBeenCalledWith(
      "/api/student-records/registration-governance/overrides",
      expect.objectContaining({
        method: "POST",
        body: expect.objectContaining({
          studentId: "student-1",
          programmeEnrolmentId: "enrolment-1",
          academicPeriodId: "period-1",
          ruleCode: "REGISTRATION_WINDOW",
          scopeType: "REGISTRATION",
        }),
      }),
    );
    expect(page.overrideDrawerOpen).toBe(false);
    expect(notify).toHaveBeenCalledWith(expect.objectContaining({ title: "Override requested" }));
  });

  it("guards incomplete overrides and reports request failures", async () => {
    const wrapper = await render();
    const page = wrapper.vm as unknown as Record<string, any>;

    await page.requestOverride();
    page.openOverrideDrawer();
    Object.assign(page.overrideForm, {
      conversionId: "conversion-1",
      academicPeriodId: "period-1",
      reason: "Documented exception",
    });
    request.mockRejectedValueOnce(new Error("maker checker violation"));
    await page.requestOverride();

    expect(showError).toHaveBeenCalledWith(
      "Registration override could not be requested",
      "maker checker violation",
    );
    expect(page.saving).toBe(false);
  });

  it("renders all window scopes, statuses, override states, and paginates both queues", async () => {
    const wrapper = await render();
    const page = wrapper.vm as unknown as Record<string, any>;
    const windows = [
      { ...windowRecord, id: "institution", status: "DRAFT" },
      { ...windowRecord, id: "level", programmeLevelId: "level-1", status: "ACTIVE" },
      { ...windowRecord, id: "unit", academicUnitId: "unit-1", studentType: "PART_TIME" },
      {
        ...windowRecord,
        id: "programme",
        programmeId: "programme-1",
        studyStage: 2,
        status: "RETIRED",
      },
    ];
    const overrideBase = {
      id: "override-1",
      studentName: "Ada Student",
      studentNumber: "R260001",
      programmeCode: "HCS",
      ruleCode: "MODULE_CAPACITY",
      requestReason: "Exceptional case",
      validFrom: "2026-08-01T00:00:00Z",
      validUntil: "2026-09-01T00:00:00Z",
      consumedUses: 0,
      maximumUses: 1,
      version: 0,
    };
    page.windows = { ...emptyOverrides, content: windows, totalPages: 3, totalElements: 54 };
    page.overrides = {
      ...emptyOverrides,
      content: [
        { ...overrideBase, id: "requested", status: "REQUESTED" },
        { ...overrideBase, id: "approved", status: "APPROVED" },
        { ...overrideBase, id: "rejected", status: "REJECTED" },
        { ...overrideBase, id: "expired", status: "EXPIRED" },
      ],
      totalPages: 3,
      totalElements: 54,
    };
    await nextTick();

    const scope = wrapper
      .getComponent(interactiveTableStubs.EmharePaginatedTable)
      .props("queryFields")!.scope;
    if (typeof scope !== "function") throw new Error("Window scope needs a label");
    expect(windows.map((row) => String(scope(row)).trim().split("  ")[0])).toEqual([
      "Institution",
      "Programme level",
      "Academic unit PART_TIME",
      "Programme",
    ]);
    expect(wrapper.text()).toContain("Institution");
    expect(wrapper.text()).toContain("Programme level");
    expect(wrapper.text()).toContain("Academic unit");
    expect(wrapper.text()).toContain("Ada Student");

    request.mockClear();
    let nextButtons = wrapper.findAll("button").filter((button) => button.text() === "Next");
    await nextButtons[1]!.trigger("click");
    await flushPromises();
    page.windows = { ...emptyOverrides, content: windows, totalPages: 3, totalElements: 54 };
    await nextTick();
    nextButtons = wrapper.findAll("button").filter((button) => button.text() === "Next");
    await nextButtons[0]!.trigger("click");
    await flushPromises();
    expect(wrapper.findAll("[data-emhare-pagination]").map((p) => p.text())).toEqual([
      expect.stringContaining("Page 2 of 3"),
      expect.stringContaining("Page 2 of 3"),
    ]);
    expect(request).toHaveBeenCalledWith(expect.stringContaining("windows?page=1"));
    expect(request).toHaveBeenCalledWith(expect.stringContaining("overrides?page=1"));
  });

  it("routes visible table, pagination, and drawer actions through their handlers", async () => {
    const wrapper = await render();
    const page = wrapper.vm as unknown as Record<string, any>;
    const override = {
      id: "override-requested",
      studentName: "Ada Student",
      studentNumber: "R260001",
      programmeCode: "HCS",
      ruleCode: "MODULE_CAPACITY",
      requestReason: "Exceptional case",
      validFrom: "2026-08-01T00:00:00Z",
      validUntil: "2026-09-01T00:00:00Z",
      consumedUses: 0,
      maximumUses: 1,
      status: "REQUESTED",
      version: 0,
    };
    page.windows = {
      ...emptyOverrides,
      content: [windowRecord, { ...windowRecord, id: "active", status: "ACTIVE" }],
      totalPages: 3,
      totalElements: 54,
    };
    page.overrides = {
      ...emptyOverrides,
      content: [override],
      totalPages: 3,
      totalElements: 54,
    };

    fire.mockResolvedValue({ isConfirmed: false });
    await nextTick();

    for (const label of ["Activate", "Retire", "Approve", "Reject"]) {
      await wrapper
        .findAll("button")
        .find((button) => button.text() === label)!
        .trigger("click");
    }
    expect(fire).toHaveBeenCalledTimes(4);

    for (const button of wrapper.findAll("button").filter((b) => b.text() === "Next"))
      await button.trigger("click");
    await flushPromises();
    for (const button of wrapper.findAll("button").filter((b) => b.text() === "Previous"))
      await button.trigger("click");
    expect(wrapper.findAll("[data-emhare-pagination]").map((p) => p.text())).toEqual([
      expect.stringContaining("Page 1 of 3"),
      expect.stringContaining("Page 1 of 3"),
    ]);

    page.openWindowDrawer();
    page.openOverrideDrawer();
    await nextTick();
    let cancelButtons = wrapper.findAll("button").filter((button) => button.text() === "Cancel");
    await cancelButtons[0]!.trigger("click");
    await nextTick();
    cancelButtons = wrapper.findAll("button").filter((button) => button.text() === "Cancel");
    await cancelButtons[0]!.trigger("click");
    expect(page.windowDrawerOpen).toBe(false);
    expect(page.overrideDrawerOpen).toBe(false);
  });

  it("exposes deterministic formatting and validation helpers", async () => {
    const wrapper = await render();
    const page = wrapper.vm as unknown as Record<string, any>;

    expect(page.numberOrNull("")).toBeNull();
    expect(page.numberOrNull("12.5")).toBe(12.5);
    expect(page.title("FINANCIAL_CLEARANCE")).toBe("Financial Clearance");
    expect(page.localDateTime(new Date("2026-08-30T10:15:00Z"))).toHaveLength(16);
    expect(page.formatDate("2026-08-30T10:15:00Z")).toContain("2026");

    const decisionOptions = fire.mock.calls[0]?.[0];
    expect(decisionOptions).toBeUndefined();
    fire.mockResolvedValue({ isConfirmed: false });
    await page.decide("window", windowRecord, "activate");
    expect(fire.mock.calls[0]![0].inputValidator(" ")).toBe("A decision reason is required.");
    expect(fire.mock.calls[0]![0].inputValidator("valid")).toBeUndefined();
  });
});
