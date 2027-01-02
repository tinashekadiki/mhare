import { operationalStubs } from "../../../../tests/unit/support/operational-page";
import { lookupPage } from "../../../../tests/unit/support/academic-lookup";
// Author: Tinashe K
import { flushPromises, mount } from "@vue/test-utils";
import { computed, defineComponent, onMounted, reactive, ref, watch } from "vue";
import { beforeEach, describe, expect, it, vi } from "vitest";
import RegistrationChanges from "../../pages/operations/registration-changes.vue";

const { fire } = vi.hoisted(() => ({ fire: vi.fn() }));
vi.mock("sweetalert2", () => ({ default: { fire } }));
const request = vi.fn();
const showError = vi.fn();
const notify = vi.fn();
const hasPermission = vi.fn((_permission: string) => true);
const page = {
  content: [],
  totalElements: 0,
  totalPages: 0,
  number: 0,
  size: 25,
  first: true,
  last: true,
};

async function render() {
  const wrapper = mount(RegistrationChanges, {
    global: {
      stubs: {
        UDashboardPanel: defineComponent({
          template: "<main><slot name='header'/><slot name='body'/><slot/></main>",
        }),
        UDashboardNavbar: defineComponent({
          template: "<header><slot name='leading'/><slot name='right'/></header>",
        }),
        UDashboardSidebarCollapse: true,
        UAlert: true,
        EmhareStatusPill: true,
        EmharePaginatedTable: operationalStubs.EmharePaginatedTable,
        UButton: defineComponent({
          props: ["label"],
          emits: ["click"],
          template: "<button @click='$emit(`click`)'>{{label}}</button>",
        }),
        UFormField: defineComponent({ template: "<label><slot/></label>" }),
        UInput: true,
        USelect: true,
        USelectMenu: operationalStubs.USelectMenu,
        UTextarea: true,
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
  vi.stubGlobal("useEmhareApi", () => ({ request, errorMessage: (error: Error) => error.message }));
  vi.stubGlobal("useEmhareAuth", () => ({ hasPermission }));
  vi.stubGlobal("useEmhareConfirm", () => ({ showError }));
  vi.stubGlobal("useToast", () => ({ add: notify }));
  request.mockImplementation(async (url: string, options?: { method?: string }) => {
    if (options?.method === "POST") return {};
    if (
      url.includes("registration-amendments") ||
      (url.includes("programme-transfers") && !url.includes("eligible"))
    )
      return page;
    if (url.endsWith("/modules")) return [];
    if (url.startsWith("/api/student-records/lookups/"))
      return lookupPage(url, {
        transferEnrolments: [
          { id: "enrolment-1", studentId: "student-1", code: "R260001A", name: "OLD" },
        ],
        confirmedRegistrations: [
          {
            id: "registration-1",
            code: "REG-1",
            name: "BCS · 2027-S1",
            programmeVersionId: "version-1",
            programmePeriodNumber: 1,
            academicPeriodId: "period-1",
          },
        ],
      });
    if (/^\/api\/academic\/(registers|lookups)\//.test(url))
      return lookupPage(url, {
        programmeVersions: [
          { id: "version-2", programmeCode: "NEW", versionCode: "2026", status: "APPROVED" },
        ],
        programmes: [{ id: "programme-2", code: "NEW", name: "New programme", status: "ACTIVE" }],
      });
    throw new Error(`Unexpected URL: ${url}`);
  });
});

describe("registration changes workspace", () => {
  it("applies search and sort across the entire request queue", async () => {
    const wrapper = await render();
    const vm = wrapper.vm as unknown as Record<string, any>;
    await vm.applyAmendmentQuery("search=Ada&sort=status&direction=asc");
    expect(request).toHaveBeenCalledWith(
      "/api/student-records/registration-amendments?page=0&size=25&search=Ada&sort=status&direction=asc",
    );

    await vm.applyAmendmentQuery("");
    expect(request).toHaveBeenCalledWith(
      "/api/student-records/registration-amendments?page=0&size=25",
    );
    await vm.applyTransferQuery("search=Ada&sort=studentNumber&direction=asc");
    expect(request).toHaveBeenCalledWith(
      "/api/student-records/programme-transfers?page=0&size=25&search=Ada&sort=studentNumber&direction=asc",
    );
    await vm.applyTransferQuery("");
    expect(request).toHaveBeenCalledWith("/api/student-records/programme-transfers?page=0&size=25");
    wrapper.unmount();
  });
  it("renders paginated amendment and transfer histories across governed statuses", async () => {
    const amendmentHistory = {
      ...page,
      totalElements: 4,
      totalPages: 2,
      last: false,
      content: [
        {
          id: "amendment-applied",
          registrationNumber: "REG-1",
          amendmentNumber: 1,
          reason: "Applied change",
          status: "APPLIED",
          approvalRequired: false,
        },
        {
          id: "amendment-requested",
          registrationNumber: "REG-2",
          amendmentNumber: 2,
          reason: "Pending change",
          status: "REQUESTED",
          approvalRequired: true,
        },
        {
          id: "amendment-rejected",
          registrationNumber: "REG-3",
          amendmentNumber: 3,
          reason: "Rejected change",
          status: "REJECTED",
          approvalRequired: true,
        },
        {
          id: "amendment-review",
          registrationNumber: "REG-4",
          amendmentNumber: 4,
          reason: "Reviewing change",
          status: "IN_REVIEW",
          approvalRequired: true,
        },
      ],
    };
    const transferHistory = {
      ...page,
      totalElements: 4,
      totalPages: 2,
      last: false,
      content: ["APPLIED", "REQUESTED", "REJECTED", "IN_REVIEW"].map((status, index) => ({
        id: `transfer-${index}`,
        studentNumber: `R27000${index}`,
        sourceProgrammeCode: "OLD",
        targetProgrammeCode: "NEW",
        effectiveDate: "2027-02-10",
        transferKind: index ? "INTERNAL_TRANSFER" : "PROGRAMME_CHANGE",
        status,
        reason: `${status} transfer`,
        currentDecisionStage:
          status === "REQUESTED"
            ? "SOURCE_DEPARTMENT"
            : status === "IN_REVIEW"
              ? "REGISTRY_FINAL_APPROVAL"
              : null,
        decisions: [
          { id: `decision-${index}`, decisionStage: "SOURCE_DEPARTMENT", status: "APPROVED" },
        ],
      })),
    };
    request.mockImplementation(async (url: string) => {
      if (url.includes("registration-amendments")) return amendmentHistory;
      if (url.includes("programme-transfers") && !url.includes("eligible")) return transferHistory;
      if (/^\/api\/academic\/(registers|lookups)\//.test(url))
        return lookupPage(url, { programmes: [] });
      throw new Error(`Unexpected URL: ${url}`);
    });

    const wrapper = await render();

    expect(wrapper.text()).toContain("REG-2 · Amendment 2");
    expect(wrapper.text()).toContain("Independent approval required");
    expect(wrapper.text()).toContain("Applied in open add/drop window");
    expect(wrapper.text()).toContain("OLD → NEW");
    expect(wrapper.text()).toContain("Current: Source Department");
    const tables = wrapper.findAllComponents(operationalStubs.EmharePaginatedTable);
    expect(tables).toHaveLength(2);
    for (const table of tables) {
      table.vm.$emit("update:page", 2);
      table.vm.$emit("update:pageSize", 50);
    }
    await flushPromises();
    expect((wrapper.vm as any).transferSize).toBe(50);
    expect((wrapper.vm as any).amendmentSize).toBe(50);

    fire.mockResolvedValue({ isConfirmed: false });
    for (const button of wrapper
      .findAll("button")
      .filter((candidate) =>
        ["Approve", "Reject", "Previous", "Next"].includes(candidate.text()),
      )) {
      await button.trigger("click");
    }
    await flushPromises();
  });

  it("filters target programmes and versions while resetting stale selections", async () => {
    request.mockImplementation(async (url: string) => {
      if (url.includes("registration-amendments")) return page;
      if (url.includes("programme-transfers") && !url.includes("eligible")) return page;
      if (/^\/api\/academic\/(registers|lookups)\//.test(url))
        return lookupPage(url, {
          programmeVersions: [
            { id: "draft-version", programmeCode: "ACT", versionCode: "2028", status: "DRAFT" },
            { id: "approved", programmeCode: "ACT", versionCode: "2027", status: "APPROVED" },
          ],
          programmes: [
            { id: "active", code: "ACT", name: "Active", status: "ACTIVE" },
            { id: "draft", code: "DFT", name: "Draft", status: "DRAFT" },
          ],
        });
      throw new Error(`Unexpected URL: ${url}`);
    });
    const wrapper = await render();
    const vm = wrapper.vm as unknown as Record<string, any>;

    expect(request.mock.calls.some(([url]) => url.includes("/academic/"))).toBe(false);
    vm.transferForm.targetProgrammeId = "active";
    await flushPromises();
    expect(request).toHaveBeenCalledWith(
      "/api/academic/lookups/programmeVersions?page=0&size=1&programmeId=active&status=APPROVED",
      expect.objectContaining({ signal: expect.any(AbortSignal) }),
    );
    expect(vm.transferForm.targetProgrammeVersionId).toBe("approved");

    vm.transferForm.targetProgrammeId = "";
    await flushPromises();

    expect(vm.transferForm.targetProgrammeVersionId).toBe("");
  });

  it("loads only the queues allowed by the operator's permissions", async () => {
    hasPermission.mockReturnValue(false);

    const wrapper = await render();
    const vm = wrapper.vm as unknown as Record<string, any>;

    expect(request).toHaveBeenCalledTimes(1);
    expect(request).toHaveBeenCalledWith("/api/student-records/programme-transfers?page=0&size=25");
    expect(vm.amendments.content).toEqual([]);
    expect(wrapper.text()).not.toContain("Registration amendments");
    expect(wrapper.findAll("table")).toHaveLength(1);
    expect(vm.selectedRegistration).toBeUndefined();
    expect(vm.selectedEnrolment).toBeUndefined();
    expect(request.mock.calls.some(([url]) => url.includes("/academic/"))).toBe(false);
  });

  it("surfaces a workspace load failure without leaving the page busy", async () => {
    request.mockRejectedValueOnce(new Error("Student Records is unavailable."));

    const wrapper = await render();
    const vm = wrapper.vm as unknown as Record<string, any>;

    expect(vm.loadError).toBe("Student Records is unavailable.");
    expect(vm.loading).toBe(false);
  });

  it("loads the selected confirmed registration catalogue and existing Modules", async () => {
    const registration = {
      id: "registration-1",
      status: "CONFIRMED",
      registrationNumber: "REG-1",
      programmeCode: "BCS",
      academicPeriodCode: "2027-S1",
      academicPeriodId: "period-1",
      programmeVersionId: "version-1",
      programmePeriodNumber: 2,
      modules: [{ curriculumModuleId: "curriculum-module-1" }],
    };
    request.mockImplementation(async (url: string) => {
      if (url.includes("registration-amendments")) return page;
      if (url.includes("programme-transfers") && !url.includes("eligible")) return page;
      if (url.endsWith("/modules"))
        return url.includes("registration-1") ? ["curriculum-module-1"] : [];
      if (url.startsWith("/api/student-records/lookups/"))
        return lookupPage(url, { confirmedRegistrations: [registration] });
      if (/^\/api\/academic\/(registers|lookups)\//.test(url))
        return lookupPage(url, { programmes: [] });
      throw new Error(`Unexpected URL: ${url}`);
    });
    const wrapper = await render();
    const vm = wrapper.vm as unknown as Record<string, any>;

    await vm.openAmendment();
    await flushPromises();

    expect(vm.moduleParams).toEqual({
      registrationPeriodId: "period-1",
      programmeVersionId: "version-1",
      periodNumber: 2,
    });
    expect(vm.amendmentForm.curriculumModuleIds).toEqual(["curriculum-module-1"]);
    vm.selectedRegistration = undefined;
    vm.amendmentForm.registrationId = "missing";
    await flushPromises();
    expect(vm.selectedRegistration).toBeUndefined();
    expect(vm.amendmentForm.curriculumModuleIds).toEqual([]);
  });

  it("opens clean amendment and transfer forms with sensible defaults", async () => {
    const wrapper = await render();
    const vm = wrapper.vm as unknown as Record<string, any>;
    expect(request.mock.calls.some(([url]) => url.includes("/lookups/"))).toBe(false);
    vm.openAmendment();
    vm.openTransfer();
    await flushPromises();

    expect(vm.amendmentDrawerOpen).toBe(true);
    expect(vm.amendmentForm.registrationId).toBe("registration-1");
    expect(vm.transferDrawerOpen).toBe(true);
    expect(vm.transferForm.programmeEnrolmentId).toBe("enrolment-1");
    expect(vm.transferForm.transferKind).toBe("INTERNAL_TRANSFER");
    await wrapper.get('select[aria-label="Confirmed registration"]').setValue("");
    await wrapper.get('select[aria-label="Student enrolment"]').setValue("");
    expect(vm.selectedRegistration).toBeUndefined();
    expect(vm.selectedEnrolment).toBeUndefined();
    expect(vm.transferForm.effectiveDate).toMatch(/^\d{4}-\d{2}-\d{2}$/);

    for (const button of wrapper
      .findAll("button")
      .filter((candidate) => candidate.text() === "Cancel")) {
      await button.trigger("click");
    }
    expect(vm.amendmentDrawerOpen).toBe(false);
    expect(vm.transferDrawerOpen).toBe(false);
  });

  it("requests an immutable Module amendment and refreshes the workspace", async () => {
    const wrapper = await render();
    const vm = wrapper.vm as unknown as Record<string, any>;
    Object.assign(vm.amendmentForm, {
      registrationId: "registration-1",
      curriculumModuleIds: ["curriculum-module-1", "curriculum-module-2"],
      reason: "Replace the withdrawn elective.",
    });

    await vm.requestAmendment();

    expect(request).toHaveBeenCalledWith("/api/student-records/registration-amendments", {
      method: "POST",
      body: {
        registrationSessionId: "registration-1",
        proposedCurriculumModuleIds: ["curriculum-module-1", "curriculum-module-2"],
        reason: "Replace the withdrawn elective.",
      },
    });
    expect(notify).toHaveBeenCalledWith(expect.objectContaining({ title: "Amendment recorded" }));
    expect(vm.amendmentDrawerOpen).toBe(false);
    expect(vm.saving).toBe(false);
  });

  it("shows governed errors when amendment or transfer requests fail", async () => {
    const wrapper = await render();
    const vm = wrapper.vm as unknown as Record<string, any>;
    Object.assign(vm.amendmentForm, { registrationId: "registration-1", reason: "Reason" });
    request.mockRejectedValueOnce(new Error("Amendment conflict."));
    await vm.requestAmendment();
    expect(showError).toHaveBeenCalledWith(
      "Amendment could not be requested",
      "Amendment conflict.",
    );

    vm.selectedEnrolment = { id: "enrolment-1", studentId: "student-1" };
    Object.assign(vm.transferForm, {
      programmeEnrolmentId: "enrolment-1",
      targetProgrammeId: "programme-2",
      targetProgrammeVersionId: "version-2",
      reason: "Transfer reason",
    });
    request.mockRejectedValueOnce(new Error("Transfer conflict."));
    await vm.requestTransfer();
    expect(showError).toHaveBeenCalledWith("Transfer could not be requested", "Transfer conflict.");
    expect(vm.saving).toBe(false);
  });

  it("does not submit a transfer until both source enrolment and target programme exist", async () => {
    const wrapper = await render();
    const vm = wrapper.vm as unknown as Record<string, any>;
    request.mockClear();
    vm.transferForm.programmeEnrolmentId = "missing";
    vm.transferForm.targetProgrammeId = "programme-2";

    await vm.requestTransfer();

    expect(request).not.toHaveBeenCalledWith(
      "/api/student-records/programme-transfers",
      expect.anything(),
    );
    expect(vm.saving).toBe(false);
  });

  it("requests a historical programme transfer", async () => {
    const wrapper = await render();
    const vm = wrapper.vm as unknown as Record<string, any>;
    vm.selectedEnrolment = { id: "enrolment-1", studentId: "student-1" };
    Object.assign(vm.transferForm, {
      programmeEnrolmentId: "enrolment-1",
      targetProgrammeId: "programme-2",
      targetProgrammeVersionId: "version-2",
      effectiveDate: "2026-09-03",
      equivalenceNotes: "Credits checked",
      reason: "Student meets transfer requirements.",
    });
    await vm.requestTransfer();
    expect(request).toHaveBeenCalledWith(
      "/api/student-records/programme-transfers",
      expect.objectContaining({
        method: "POST",
        body: expect.objectContaining({
          sourceEnrolmentId: "enrolment-1",
          targetProgrammeId: "programme-2",
          targetProgrammeVersionId: "version-2",
        }),
      }),
    );
    expect(notify).toHaveBeenCalledWith(expect.objectContaining({ title: "Transfer requested" }));
  });
  it("records a checker decision through SweetAlert", async () => {
    const wrapper = await render();
    const vm = wrapper.vm as unknown as Record<string, any>;
    fire.mockResolvedValue({ isConfirmed: true, value: "Evidence independently verified." });
    await vm.decide("amendment", "amendment-1", true);
    expect(request).toHaveBeenCalledWith(
      "/api/student-records/registration-amendments/amendment-1/decision",
      { method: "POST", body: { approve: true, reason: "Evidence independently verified." } },
    );
    const options = fire.mock.calls[0]?.[0];
    expect(options.inputValidator(" ")).toBe("A decision reason is required.");
    expect(options.inputValidator("Evidence")).toBeUndefined();
  });

  it.each([
    ["SOURCE_DEPARTMENT", "department-decision", true],
    ["TARGET_FACULTY", "faculty-decision", true],
    ["REGISTRY_CREDIT_EVALUATION", "credit-evaluation", false],
    ["REGISTRY_FINAL_APPROVAL", "final-decision", false],
  ])("routes %s transfer decisions to %s", async (stage, path, includesStage) => {
    const wrapper = await render();
    const vm = wrapper.vm as unknown as Record<string, any>;
    fire.mockResolvedValue({ isConfirmed: true, value: " Evidence verified. " });

    await vm.decide("transfer", "transfer-1", false, stage);

    expect(request).toHaveBeenCalledWith(
      `/api/student-records/programme-transfers/transfer-1/${path}`,
      {
        method: "POST",
        body: {
          ...(includesStage ? { stage } : {}),
          approve: false,
          reason: "Evidence verified.",
          evidence: { recordedFrom: "REGISTRATION_CHANGES_WORKSPACE" },
        },
      },
    );
  });

  it("cancels blank decisions and reports decision failures", async () => {
    const wrapper = await render();
    const vm = wrapper.vm as unknown as Record<string, any>;
    request.mockClear();
    fire.mockResolvedValueOnce({ isConfirmed: false, value: "Not used" });
    await vm.decide("amendment", "amendment-1", true);
    expect(request).not.toHaveBeenCalled();

    fire.mockResolvedValueOnce({ isConfirmed: true, value: "   " });
    await vm.decide("amendment", "amendment-1", true);
    expect(request).not.toHaveBeenCalled();

    fire.mockResolvedValueOnce({ isConfirmed: true, value: "Rejected with evidence." });
    request.mockRejectedValueOnce(new Error("Concurrent decision."));
    await vm.decide("transfer", "transfer-1", false, "REGISTRY_FINAL_APPROVAL");
    expect(showError).toHaveBeenCalledWith(
      "Transfer decision could not be recorded",
      "Concurrent decision.",
    );
    expect(vm.saving).toBe(false);
  });

  it("fails explicitly when a transfer has no actionable workflow stage", async () => {
    const wrapper = await render();
    const vm = wrapper.vm as unknown as Record<string, any>;

    expect(() => vm.transferDecisionPath(undefined)).toThrow(
      "The programme-transfer decision stage is unavailable.",
    );
  });

  it("derives transfer decision authority from the current workflow stage", async () => {
    hasPermission.mockImplementation((permission: string) =>
      [
        "STUDENT_RECORDS_TRANSFER_DEPARTMENT_DECIDE",
        "STUDENT_RECORDS_TRANSFER_CREDIT_EVALUATE",
      ].includes(permission),
    );
    const wrapper = await render();
    const vm = wrapper.vm as unknown as Record<string, any>;

    expect(vm.canDecideTransfer({ currentDecisionStage: "SOURCE_DEPARTMENT" })).toBe(true);
    expect(vm.canDecideTransfer({ currentDecisionStage: "TARGET_FACULTY" })).toBe(false);
    expect(vm.canDecideTransfer({ currentDecisionStage: "REGISTRY_CREDIT_EVALUATION" })).toBe(true);
    expect(vm.canDecideTransfer({ currentDecisionStage: "REGISTRY_FINAL_APPROVAL" })).toBe(false);
    expect(vm.canDecideTransfer({ currentDecisionStage: null })).toBe(false);
  });

  it("paginates each queue independently and formats workflow labels", async () => {
    const wrapper = await render();
    const vm = wrapper.vm as unknown as Record<string, any>;
    request.mockClear();

    await vm.changePage("amendment", 1);
    await vm.changePage("amendment", 2);
    await vm.changePage("transfer", 2);

    expect(vm.amendmentPage).toBe(1);
    expect(vm.transferPage).toBe(1);
    expect(vm.title("REGISTRY_FINAL_APPROVAL")).toBe("Registry Final Approval");
    expect(vm.formatDate("2027-02-10")).toBeTruthy();
    expect(vm.formatDate("2027-02-10T08:30:00Z")).toBeTruthy();
  });

  it("leaves empty lookups unselected and reports lookup failures without creating records", async () => {
    const wrapper = await render();
    const vm = wrapper.vm as any;
    request.mockRejectedValueOnce(new Error("offline")).mockRejectedValueOnce(new Error("offline"));
    await vm.openAmendment();
    await vm.openTransfer();
    expect(showError).toHaveBeenCalledWith("Registrations could not be loaded", "offline");
    expect(showError).toHaveBeenCalledWith("Enrolments could not be loaded", "offline");
    request.mockResolvedValue({ items: [], totalElements: 0 });
    await vm.openAmendment();
    await vm.openTransfer();
    await flushPromises();
    expect(vm.amendmentForm.registrationId).toBe("");
    expect(vm.transferForm.programmeEnrolmentId).toBe("");
    vm.transferForm.targetProgrammeId = "no-version";
    await flushPromises();
    expect(vm.transferForm.targetProgrammeVersionId).toBe("");
    request.mockRejectedValue(new Error("offline"));
    vm.transferForm.targetProgrammeId = "inaccessible";
    vm.amendmentForm.registrationId = "unavailable";
    await flushPromises();
    expect(showError).toHaveBeenCalledWith("Target versions could not be loaded", "offline");
    expect(showError).toHaveBeenCalledWith("Registered Modules could not be loaded", "offline");
    expect(vm.loadingModules).toBe(false);
    await vm.requestAmendment();
    expect(request.mock.calls.some(([, options]) => options?.method === "POST")).toBe(false);
    wrapper.unmount();
  });
  it.each([true, false])(
    "ignores stale lookup responses and blocks submission during a change (error=%s)",
    async (rejected) => {
      const wrapper = await render();
      const vm = wrapper.vm as any;
      const pending: Array<() => void> = [];
      request.mockImplementation(
        () =>
          new Promise((resolve, reject) =>
            pending.push(() =>
              rejected ? reject(new Error("offline")) : resolve({ items: [{ id: "stale" }] }),
            ),
          ),
      );
      vm.amendmentForm.registrationId = "stale";
      vm.transferForm.targetProgrammeId = "stale";
      await flushPromises();
      expect(vm.loadingModules).toBe(true);
      await vm.requestAmendment();
      expect(pending).toHaveLength(2);
      vm.amendmentForm.registrationId = "";
      vm.transferForm.targetProgrammeId = "";
      await flushPromises();
      for (const complete of pending) complete();
      await flushPromises();
      expect(vm.loadingModules).toBe(false);
      expect(vm.amendmentForm.curriculumModuleIds).toEqual([]);
      expect(vm.transferForm.targetProgrammeVersionId).toBe("");
      expect(showError).not.toHaveBeenCalled();
      wrapper.unmount();
    },
  );
});
