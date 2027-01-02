// Author: Tinashe K
import { operationalStubs } from "../../../../tests/unit/support/operational-page";

import { flushPromises, shallowMount, type VueWrapper } from "@vue/test-utils";
import { computed, onMounted, reactive, ref } from "vue";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import StudentRegisterPage from "../../pages/operations/students.vue";

const { fire } = vi.hoisted(() => ({ fire: vi.fn() }));
vi.mock("sweetalert2", () => ({ default: { fire } }));

const request = vi.fn();
const showError = vi.fn();
const errorMessage = vi.fn((_error: unknown, fallback = "Request failed") => fallback);
const permissions = new Set([
  "STUDENT_RECORDS_PROFILE_READ",
  "STUDENT_RECORDS_LIFECYCLE_REQUEST",
  "STUDENT_RECORDS_LIFECYCLE_APPROVE",
  "STUDENT_RECORDS_ID_CARD_MANAGE",
]);
let wrapper: VueWrapper;

const student = {
  id: "student-1",
  studentNumber: "R123456A",
  firstName: "Rudo",
  middleNames: "Tariro",
  lastName: "Moyo",
  primaryEmail: "rudo@uz.ac.zw",
  primaryPhone: "+263771000001",
  dateOfBirth: "2005-03-12",
  genderCode: "FEMALE",
  disabilityStatusCode: null,
  studentType: "REGULAR",
  status: "ACTIVE",
  statusEffectiveFrom: "2026-08-01",
  statusEffectiveUntil: null,
  photoDocumentId: null,
  postalAddress: "PO Box MP 167",
  residentialAddress: "630 Churchill Avenue",
  emergencyContactName: "Guardian Moyo",
  emergencyContactRelationship: "Parent",
  emergencyContactPhone: "+263772000001",
  emergencyContactEmail: "guardian@example.com",
  nextOfKinName: "Tendai Moyo",
  nextOfKinRelationship: "Sibling",
  nextOfKinPhone: "+263773000001",
  nextOfKinEmail: "tendai@example.com",
  nextOfKinAddress: "Harare",
  medicalInformation: "Asthma inhaler",
  expectedGraduationYear: 2030,
  currentSpecialisation: "Software Engineering",
  version: 4,
};

const lifecycleRequest = {
  id: "request-1",
  studentId: student.id,
  studentNumber: student.studentNumber,
  studentName: "Rudo Tariro Moyo",
  requestType: "STATUS_CHANGE",
  requestedStatus: "SUSPENDED",
  requestedStudentType: null,
  effectiveFrom: "2026-09-02",
  effectiveUntil: null,
  reason: "Approved disciplinary outcome",
  requestStatus: "PENDING",
  requestedByUserId: "maker-1",
  requestedAt: "2026-09-02T08:00:00Z",
  decidedByUserId: null,
  decidedAt: null,
  decisionReason: null,
  appliedAt: null,
  version: 0,
};

const issuedIdentityCard = {
  id: "card-1",
  studentId: student.id,
  studentNumber: student.studentNumber,
  cardholderName: "Rudo Tariro Moyo",
  cardNumber: "SID-R123456A-V1",
  cardVersion: 1,
  status: "ISSUED",
  programmeCode: "BSC-COMP",
  programmeName: "Computer Science",
  academicUnitCode: "CMP",
  academicUnitName: "Faculty of Computer Engineering",
  photoDocumentId: "portrait-1",
  barcodePayload: "EMHARE:STUDENT:R123456A:V1",
  issueDate: "2026-09-02",
  expiryDate: "2030-09-02",
  generatedDocumentId: "document-1",
  requestedAt: "2026-09-02T08:00:00Z",
  issuedAt: "2026-09-02T08:00:03Z",
  statusReason: "Official student identity card generated and stored.",
  version: 1,
};

function page<T>(content: T[]) {
  return {
    content,
    totalElements: content.length,
    totalPages: content.length ? 1 : 0,
    number: 0,
    size: 25,
    first: true,
    last: true,
  };
}

vi.stubGlobal("computed", computed);
vi.stubGlobal("reactive", reactive);
vi.stubGlobal("ref", ref);
vi.stubGlobal("onMounted", onMounted);
vi.stubGlobal("definePageMeta", vi.fn());
vi.stubGlobal("open", vi.fn());
vi.stubGlobal("useEmhareApi", () => ({ request, errorMessage }));
vi.stubGlobal("useEmhareConfirm", () => ({ showError }));
vi.stubGlobal("useEmhareAuth", () => ({
  hasPermission: (permission: string) => permissions.has(permission),
}));

async function renderPage() {
  wrapper = shallowMount(StudentRegisterPage, {
    global: {
      stubs: {
        EmharePaginatedTable: operationalStubs.EmharePaginatedTable,
        EmhareRowAction: false,
        UTooltip: { template: "<slot />" },
        EmhareCompactRecordLink: { template: "<slot/>" },
        UDashboardPanel: { template: "<div><slot name='header'/><slot name='body'/></div>" },
        UDashboardNavbar: { template: "<header><slot name='right'/></header>" },
        UDashboardToolbar: { template: "<div><slot name='left'/></div>" },
        UCard: { template: "<article><slot name='header'/><slot /></article>" },
        UButton: {
          props: ["label", "disabled", "loading"],
          emits: ["click"],
          template:
            "<button :disabled='disabled' :aria-busy='loading' @click=\"$emit('click')\">{{ label }}</button>",
        },
        UAlert: true,
        UModal: { template: "<div><slot name='body'/><slot name='footer'/></div>" },
        UFormField: { template: "<label><slot /></label>" },
        USelect: true,
        UInput: true,
        UTextarea: true,
        EmhareStatusPill: true,
        EmhareDescriptionList: true,
        EmhareFeedbackState: true,
      },
    },
  });
  await flushPromises();
  return wrapper;
}

describe("Student register and lifecycle workspace", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    permissions.clear();
    permissions.add("STUDENT_RECORDS_PROFILE_READ");
    permissions.add("STUDENT_RECORDS_LIFECYCLE_REQUEST");
    permissions.add("STUDENT_RECORDS_LIFECYCLE_APPROVE");
    permissions.add("STUDENT_RECORDS_ID_CARD_MANAGE");
    fire.mockResolvedValue({ isConfirmed: true, value: "Independent evidence checked" });
    request.mockImplementation(async (path: string, options?: { method?: string }) => {
      if (path === "/api/student-records/students?page=0&size=25") return page([student]);
      if (path === "/api/student-records/students/lifecycle-requests/pending?page=0&size=25")
        return page([lifecycleRequest]);
      if (path === `/api/student-records/identity-cards/students/${student.id}/latest`) return [];
      if (
        path === `/api/student-records/identity-cards/students/${student.id}` &&
        options?.method === "POST"
      )
        return {
          id: "card-1",
          studentId: student.id,
          studentNumber: student.studentNumber,
          cardholderName: "Rudo Tariro Moyo",
          cardNumber: "SID-R123456A-V1",
          status: "REQUESTED",
          programmeName: "Computer Science",
          expiryDate: "2030-09-02",
        };
      if (path === "/api/student-records/identity-cards/card-1/cancel")
        return { ...issuedIdentityCard, status: "CANCELLED" };
      if (path === "/api/student-records/identity-cards/card-1/reprint") return issuedIdentityCard;
      if (path === "/api/documents/document-1/download?disposition=inline")
        return { downloadUrl: "https://objects.example.test/card.pdf" };
      if (path === `/api/student-records/students/${student.id}/lifecycle-requests?page=0&size=25`)
        return page([lifecycleRequest]);
      if (path === `/api/student-records/students/${student.id}`)
        return { ...student, status: "SUSPENDED", version: 5 };
      if (path.includes("/lifecycle-requests/status") && options?.method === "POST")
        return lifecycleRequest;
      if (path.includes("/lifecycle-requests/type") && options?.method === "POST")
        return { ...lifecycleRequest, requestType: "STUDENT_TYPE_CHANGE" };
      if (path.endsWith("/approve") && options?.method === "POST")
        return { ...lifecycleRequest, requestStatus: "APPLIED", version: 1 };
      if (path.endsWith("/reject") && options?.method === "POST")
        return { ...lifecycleRequest, requestStatus: "REJECTED", version: 1 };
      throw new Error(`Unexpected request: ${path}`);
    });
  });

  afterEach(() => wrapper?.unmount());

  it("loads paginated students and pending maker-checker decisions", async () => {
    const mounted = await renderPage();
    const viewModel = mounted.vm as unknown as Record<string, any>;

    expect(viewModel.students.totalElements).toBe(1);
    expect(request).not.toHaveBeenCalledWith("/api/student-records/identity-cards");
    expect(viewModel.pendingRequests.content[0].studentNumber).toBe("R123456A");
    expect(mounted.text()).toContain("Rudo Tariro Moyo");
    await mounted.get('tbody button[aria-label="Open"]').trigger("click");
    await flushPromises();
    expect(viewModel.selectedStudent.studentNumber).toBe("R123456A");
    expect(viewModel.studentRequests.content).toHaveLength(1);
    expect(request).toHaveBeenCalledWith(
      `/api/student-records/identity-cards/students/${student.id}/latest`,
    );
    const pending = mounted.findAllComponents(operationalStubs.EmharePaginatedTable)[0]!;
    const endpoint = "/api/student-records/students/lifecycle-requests/pending?";
    request.mockClear();
    request.mockImplementation(async (path: string) =>
      path.startsWith(endpoint) ? page([lifecycleRequest]) : page([student]),
    );
    pending.vm.$emit("update:page", 2);
    await flushPromises();
    expect(request).toHaveBeenCalledWith(endpoint + "page=1&size=25");
    pending.vm.$emit("update:pageSize", 50);
    pending.vm.$emit("update:page", 1);
    await flushPromises();
    expect(request).toHaveBeenCalledWith(endpoint + "page=0&size=50");
    expect(request.mock.calls.filter(([path]) => path.startsWith(endpoint))).toHaveLength(2);
    for (const label of ["Reject", "Approve and apply"]) {
      fire.mockResolvedValueOnce({ isConfirmed: false });
      await pending
        .findAll("button")
        .find((button) => button.text() === label)!
        .trigger("click");
      await flushPromises();
      expect(fire).toHaveBeenLastCalledWith(
        expect.objectContaining({ title: expect.stringContaining(label.split(" ")[0]!) }),
      );
    }
    expect(viewModel.title("BLOCK_RELEASE")).toBe("Block Release");
    expect(viewModel.tone("ACTIVE")).toBe("success");
    expect(viewModel.tone("REJECTED")).toBe("error");
    expect(viewModel.tone("PENDING")).toBe("warning");
    expect(viewModel.tone("REGULAR")).toBe("neutral");
  });

  it("submits status and student-type changes for independent approval", async () => {
    const mounted = await renderPage();
    const viewModel = mounted.vm as unknown as Record<string, any>;
    await viewModel.selectStudent(student);

    viewModel.openLifecycleRequest("STATUS_CHANGE");
    viewModel.requestForm.requestedStatus = "SUSPENDED";
    viewModel.requestForm.reason = "Approved leave of absence";
    await viewModel.submitLifecycleRequest();
    expect(request).toHaveBeenCalledWith(
      `/api/student-records/students/${student.id}/lifecycle-requests/status`,
      expect.objectContaining({
        method: "POST",
        body: expect.objectContaining({ requestedStatus: "SUSPENDED" }),
      }),
    );

    viewModel.openLifecycleRequest("STUDENT_TYPE_CHANGE");
    viewModel.requestForm.requestedStudentType = "PART_TIME";
    viewModel.requestForm.reason = "Approved study-mode adjustment";
    await viewModel.submitLifecycleRequest();
    expect(request).toHaveBeenCalledWith(
      `/api/student-records/students/${student.id}/lifecycle-requests/type`,
      expect.objectContaining({
        body: expect.objectContaining({ requestedStudentType: "PART_TIME" }),
      }),
    );
    expect(fire).toHaveBeenCalledWith(
      expect.objectContaining({ title: "Lifecycle change requested" }),
    );
  });

  it("requests a photo-gated official card with the dynamic identity-card capability", async () => {
    const mounted = await renderPage();
    const viewModel = mounted.vm as unknown as Record<string, any>;
    viewModel.selectedStudent = { ...student, photoDocumentId: "portrait-1" };

    await viewModel.requestIdentityCardForSelectedStudent();

    expect(request).toHaveBeenCalledWith(
      `/api/student-records/identity-cards/students/${student.id}`,
      {
        method: "POST",
        body: { reason: "Registry requested official student identity-card issue." },
      },
    );
    expect(viewModel.identityCards[0].cardNumber).toBe("SID-R123456A-V1");
    expect(fire).toHaveBeenCalledWith(
      expect.objectContaining({ title: "Identity card requested" }),
    );
  });

  it("records governed cancellation and reprint actions for the selected card", async () => {
    const mounted = await renderPage();
    const viewModel = mounted.vm as unknown as Record<string, any>;
    viewModel.selectedStudent = { ...student, photoDocumentId: "portrait-1" };
    viewModel.identityCards = [issuedIdentityCard];

    await viewModel.recordSelectedIdentityCardReprint();
    expect(request).toHaveBeenCalledWith("/api/student-records/identity-cards/card-1/reprint", {
      method: "POST",
      body: { reason: "Independent evidence checked" },
    });

    await viewModel.cancelSelectedIdentityCard();
    expect(request).toHaveBeenCalledWith("/api/student-records/identity-cards/card-1/cancel", {
      method: "POST",
      body: { reason: "Independent evidence checked" },
    });
    expect(viewModel.identityCards[0].status).toBe("CANCELLED");
  });

  it("approves and rejects through SweetAlert evidence prompts", async () => {
    const mounted = await renderPage();
    const viewModel = mounted.vm as unknown as Record<string, any>;
    await viewModel.selectStudent(student);

    await viewModel.decideRequest(lifecycleRequest, "approve");
    expect(request).toHaveBeenCalledWith(
      "/api/student-records/students/lifecycle-requests/request-1/approve",
      {
        method: "POST",
        body: { reason: "Independent evidence checked", expectedVersion: 0 },
      },
    );
    expect(viewModel.selectedStudent.status).toBe("SUSPENDED");

    await viewModel.decideRequest(lifecycleRequest, "reject");
    expect(request).toHaveBeenCalledWith(
      "/api/student-records/students/lifecycle-requests/request-1/reject",
      expect.objectContaining({ method: "POST" }),
    );

    fire.mockResolvedValueOnce({ isConfirmed: false });
    const callsBeforeCancellation = request.mock.calls.length;
    await viewModel.decideRequest(lifecycleRequest, "approve");
    expect(request).toHaveBeenCalledTimes(callsBeforeCancellation);
  });

  it("fails closed by permission and surfaces loading and action errors", async () => {
    permissions.clear();
    permissions.add("STUDENT_RECORDS_LIFECYCLE_APPROVE");
    request.mockImplementation(async (path: string) => {
      if (path.includes("/pending")) return page([]);
      throw new Error("offline");
    });
    const mounted = await renderPage();
    const viewModel = mounted.vm as unknown as Record<string, any>;
    expect(viewModel.students.content).toEqual([]);
    expect(viewModel.canRead).toBe(false);

    request.mockRejectedValueOnce(new Error("offline"));
    await viewModel.loadWorkspace();
    expect(viewModel.loadError).toBe("The student register could not be loaded.");

    viewModel.selectedStudent = student;
    request.mockRejectedValueOnce(new Error("history offline"));
    await viewModel.selectStudent(student);
    expect(showError).toHaveBeenCalledWith("Student history could not be loaded", "Request failed");

    viewModel.requestForm.reason = "";
    await viewModel.submitLifecycleRequest();
    expect(viewModel.saving).toBe(false);
  });

  it("keeps every card and lifecycle action safe on cancellation, invalid state, and API failure", async () => {
    const mounted = await renderPage();
    const viewModel = mounted.vm as unknown as Record<string, any>;

    viewModel.openLifecycleRequest("STATUS_CHANGE");
    expect(viewModel.requestModalOpen).toBe(false);
    await viewModel.requestIdentityCardForSelectedStudent();
    await viewModel.cancelSelectedIdentityCard();
    await viewModel.recordSelectedIdentityCardReprint();

    viewModel.selectedStudent = {
      ...student,
      status: "PROVISIONING",
      photoDocumentId: "portrait-1",
    };
    viewModel.openLifecycleRequest("STATUS_CHANGE");
    expect(viewModel.requestForm.requestedStatus).toBe("ACTIVE");
    viewModel.requestForm.effectiveFrom = "";
    viewModel.requestForm.effectiveUntil = "";
    viewModel.requestForm.reason = "Approved status correction";
    request.mockRejectedValueOnce(new Error("lifecycle unavailable"));
    await viewModel.submitLifecycleRequest();
    expect(showError).toHaveBeenCalledWith(
      "Lifecycle request could not be created",
      "Request failed",
    );

    fire.mockResolvedValueOnce({ isConfirmed: false });
    const beforeCancelledCardRequest = request.mock.calls.length;
    await viewModel.requestIdentityCardForSelectedStudent();
    expect(request).toHaveBeenCalledTimes(beforeCancelledCardRequest);
    fire.mockResolvedValueOnce({ isConfirmed: true });
    request.mockRejectedValueOnce(new Error("card unavailable"));
    await viewModel.requestIdentityCardForSelectedStudent();
    expect(showError).toHaveBeenCalledWith(
      "Identity card could not be requested",
      "Request failed",
    );

    viewModel.identityCards = [issuedIdentityCard];
    fire.mockResolvedValueOnce({ isConfirmed: false });
    await viewModel.cancelSelectedIdentityCard();
    fire.mockResolvedValueOnce({ isConfirmed: true, value: "Cancel invalid card" });
    request.mockRejectedValueOnce(new Error("cancel unavailable"));
    await viewModel.cancelSelectedIdentityCard();
    expect(showError).toHaveBeenCalledWith(
      "Identity card could not be cancelled",
      "Request failed",
    );

    fire.mockResolvedValueOnce({ isConfirmed: false });
    await viewModel.recordSelectedIdentityCardReprint();
    fire.mockResolvedValueOnce({ isConfirmed: true, value: "Damaged card" });
    request.mockRejectedValueOnce(new Error("reprint unavailable"));
    await viewModel.recordSelectedIdentityCardReprint();
    expect(showError).toHaveBeenCalledWith(
      "Identity-card reprint could not be opened",
      "Request failed",
    );

    fire.mockResolvedValueOnce({ isConfirmed: true, value: "Independent decision" });
    request.mockRejectedValueOnce(new Error("decision unavailable"));
    await viewModel.decideRequest({ ...lifecycleRequest, studentId: "other-student" }, "reject");
    expect(showError).toHaveBeenCalledWith(
      "Lifecycle request could not be decided",
      "Request failed",
    );
    expect(viewModel.title(null)).toBe("Not captured");
    expect(
      viewModel.formatRequestTarget({
        requestedStatus: null,
        requestedStudentType: null,
        requestType: "STATUS_CHANGE",
      }),
    ).toBe("Status Change");
    request.mockResolvedValueOnce({ content: [student], totalElements: 26 });
    expect(await viewModel.loadStudentPage(1, 25, {})).toEqual({
      items: [student],
      totalElements: 26,
    });
    expect(request).toHaveBeenCalledWith("/api/student-records/students?page=1&size=25");
  });
});
