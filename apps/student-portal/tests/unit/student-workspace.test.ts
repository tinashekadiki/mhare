import { lookupPage } from "../../../../tests/unit/support/academic-lookup";
// Author: Tinashe K

import { flushPromises, shallowMount } from "@vue/test-utils";
import { computed, onMounted, reactive, ref } from "vue";
import { beforeEach, describe, expect, it, vi } from "vitest";

const { swalFire } = vi.hoisted(() => ({ swalFire: vi.fn() }));
vi.mock("sweetalert2", () => ({ default: { fire: swalFire } }));

const request = vi.fn();
const errorMessage = vi.fn((_error: unknown, fallback = "Request failed") => fallback);
const syncCoreUser = vi.fn();
const logout = vi.fn();
const toastAdd = vi.fn();
const confirmAction = vi.fn();
const showError = vi.fn();

vi.stubGlobal("computed", computed);
vi.stubGlobal("reactive", reactive);
vi.stubGlobal("ref", ref);
vi.stubGlobal("onMounted", onMounted);
vi.stubGlobal("watch", vi.fn());
vi.stubGlobal("onWatcherCleanup", vi.fn());
vi.stubGlobal("definePageMeta", vi.fn());
vi.stubGlobal("useEmhareAuth", () => ({
  syncCoreUser,
  logout,
  displayName: ref("Student One"),
}));
vi.stubGlobal("useEmhareApi", () => ({ request, errorMessage }));
vi.stubGlobal("useToast", () => ({ add: toastAdd }));
vi.stubGlobal("useEmhareConfirm", () => ({ confirmAction, showError }));
vi.stubGlobal("useProgrammeStudyPeriod", () => ({
  semesterItems: [
    { label: "Semester 1", value: 1 },
    { label: "Semester 2", value: 2 },
  ],
  yearOfStudyItems: (maximum: number) =>
    Array.from({ length: maximum }, (_, index) => ({
      label: `Year ${index + 1}`,
      value: index + 1,
    })),
  studyPeriodLabel: (period: number) => `Stage ${period}`,
  toProgrammePeriodNumber: (year: number, semester: number) => (year - 1) * 2 + semester,
}));

const enrolment = {
  id: "enrolment-1",
  studentId: "student-1",
  programmeId: "programme-1",
  programmeVersionId: "programme-version-1",
  programmeCode: "HCS",
  programmeName: "Computer Science",
  commencementDate: "2025-08-01",
  status: "ACTIVE",
};

const workspace = {
  id: "student-1",
  studentNumber: "R123456A",
  firstName: "Student",
  middleNames: null,
  lastName: "One",
  primaryEmail: "student.one@uz.ac.zw",
  primaryPhone: "+263771000001",
  postalAddress: "PO Box MP 167",
  residentialAddress: "630 Churchill Avenue",
  emergencyContactName: "Guardian One",
  emergencyContactRelationship: "Parent",
  emergencyContactPhone: "+263772000001",
  emergencyContactEmail: "guardian@example.com",
  nextOfKinName: "Relative One",
  nextOfKinRelationship: "Sibling",
  nextOfKinPhone: "+263773000001",
  nextOfKinEmail: "relative@example.com",
  nextOfKinAddress: "Harare",
  medicalInformation: "Asthma inhaler",
  studentType: "REGULAR",
  status: "ACTIVE",
  photoDocumentId: "photo-document-1",
  version: 3,
  programmeEnrolments: [enrolment],
  programmeEnrolmentCount: 1,
  activeProgrammeEnrolmentCount: 1,
  defaultProgrammeEnrolment: enrolment,
};

const draftRegistration = {
  id: "registration-1",
  programmeEnrolmentId: "enrolment-1",
  academicPeriodId: "period-1",
  academicPeriodCode: "AUG-2026",
  academicPeriodName: "August 2026",
  programmeCode: "HCS",
  programmeName: "Computer Science",
  programmePeriodNumber: 1,
  totalCredits: 30,
  status: "DRAFT",
  version: 0,
  modules: [],
};

const overview = {
  programmes: [
    {
      id: "programme-1",
      code: "HCS",
      name: "Computer Science",
      maximumDurationPeriods: 8,
    },
  ],
  academicPeriods: [
    {
      id: "period-closed",
      code: "JAN-2026",
      name: "January 2026",
      startDate: "2026-01-01",
      endDate: "2026-06-30",
      status: "CLOSED",
    },
    {
      id: "period-1",
      code: "AUG-2026",
      name: "August 2026",
      startDate: "2026-08-01",
      endDate: "2026-12-20",
      status: "OPEN",
    },
    {
      id: "period-2",
      code: "JAN-2027",
      name: "January 2027",
      startDate: "2027-01-01",
      endDate: "2027-06-30",
      status: "OPEN",
    },
  ],
};

const catalogue = {
  programmeVersionId: "programme-version-1",
  academicPeriodId: "period-1",
  periodNumber: 1,
  modules: [
    {
      curriculumModuleId: "curriculum-module-1",
      moduleId: "module-1",
      moduleCode: "CT101",
      moduleName: "Programming",
      moduleType: "COMPULSORY",
      creditValue: 15,
    },
    {
      curriculumModuleId: "curriculum-module-2",
      moduleId: "module-2",
      moduleCode: "CT102",
      moduleName: "Web Systems",
      moduleType: "ELECTIVE",
      creditValue: 15,
    },
  ],
};

async function mountWorkspace() {
  const StudentWorkspace = (await import("../../pages/student/index.vue")).default;
  const wrapper = shallowMount(StudentWorkspace, {
    global: {
      stubs: {
        UContainer: { template: "<div><slot /></div>" },
        UButton: { props: ["label"], template: "<button>{{ label }}<slot /></button>" },
        UAlert: true,
        UBadge: true,
        UCard: { template: "<div><slot name='header'/><slot /></div>" },
        UTable: true,
        USelect: true,
        USelectMenu: true,
        UInput: true,
        UTextarea: true,
        UFormField: { template: "<div><slot /></div>" },
        USkeleton: true,
        UIcon: true,
        UTabs: {
          props: ["modelValue"],
          emits: ["update:modelValue"],
          template: `<div>
            <button aria-label="My registrations" @click="$emit('update:modelValue', 'REGISTRATIONS')">My registrations</button>
            <button aria-label="My ID card" @click="$emit('update:modelValue', 'IDENTITY_CARD')">My ID card</button>
          </div>`,
        },
        EmhareProductBrand: true,
        EmhareFeedbackState: true,
        EmhareKpiCard: true,
        EmhareDescriptionList: true,
        EmhareErrorSummary: true,
        UCheckboxGroup: true,
        EmharePageHeader: { template: "<div><slot name='actions'/><slot /></div>" },
        EmhareGuidedActionButton: true,
        EmhareStatusPill: true,
        EmhareSectionNav: true,
        EmhareRecordDrawer: { template: "<div><slot name='body'/><slot name='footer'/></div>" },
        EmharePaginatedTable: {
          props: ["data"],
          template: `<div>
            <slot name="programmeCode-cell" :row="{ original: data?.[0] || {} }" />
            <slot name="commencementDate-cell" :row="{ original: data?.[0] || {} }" />
            <slot name="programmePeriodNumber-cell" :row="{ original: data?.[0] || {} }" />
            <slot name="totalCredits-cell" :row="{ original: data?.[0] || {} }" />
            <slot name="status-cell" :row="{ original: data?.[0] || {} }" />
            <slot name="actions-cell" :row="{ original: data?.[0] || {} }" />
            <slot name="moduleCode-cell" :row="{ original: data?.[0] || {} }" />
            <slot name="curriculumModuleType-cell" :row="{ original: data?.[0] || {} }" />
            <slot name="creditValue-cell" :row="{ original: data?.[0] || {} }" />
            <slot name="minimumMarkRequired-cell" :row="{ original: data?.[0] || {} }" />
            <slot name="empty" />
          </div>`,
        },
      },
    },
  });
  await flushPromises();
  return wrapper;
}

describe("student workspace at /student", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    syncCoreUser.mockResolvedValue({});
    confirmAction.mockResolvedValue(true);
    showError.mockResolvedValue(undefined);
    swalFire.mockResolvedValue({ isConfirmed: true, value: "LOST" });
    request.mockImplementation(async (url: string, options?: { method?: string }) => {
      if (url === "/api/student-records/me") return workspace;
      if (url === "/api/student-records/identity-cards/mine" && options?.method === "POST") {
        return {
          id: "card-1",
          studentId: workspace.id,
          studentNumber: workspace.studentNumber,
          cardholderName: "Student One",
          cardNumber: "SID-R123456A-V1",
          cardVersion: 1,
          status: "REQUESTED",
          programmeCode: "HCS",
          programmeName: "Computer Science",
          photoDocumentId: "photo-document-1",
          issueDate: "2026-09-02",
          expiryDate: "2030-09-02",
          generatedDocumentId: null,
          statusReason: "Student requested first issue",
          requestedAt: "2026-09-02T08:00:00Z",
          issuedAt: null,
          version: 0,
        };
      }
      if (url === "/api/student-records/identity-cards/mine") return [];
      if (url.startsWith("/api/documents/uploads?ownerType=STUDENT"))
        return { items: [], totalElements: 0 };
      if (url === "/api/student-records/me/photo" && options?.method === "PUT") {
        return { ...workspace, photoDocumentId: "verified-photo-1", version: 4 };
      }
      if (url === "/api/student-records/me/profile" && options?.method === "PUT") {
        return { ...workspace, primaryPhone: "+263774000001", version: 4 };
      }
      if (url === "/api/student-records/registrations/mine" && options?.method === "POST") {
        return draftRegistration;
      }
      if (url.startsWith("/api/student-records/registrations/mine?"))
        return {
          items: [draftRegistration],
          totalElements: 1,
          counts: { DRAFT: 1 },
          context: { periods: [], latestConfirmed: null, confirmedCredits: 0 },
        };
      if (/^\/api\/academic\/(registers|lookups)\//.test(url)) return lookupPage(url, overview);
      if (url.startsWith("/api/academic/registration-catalogue")) return catalogue;
      if (url.startsWith("/api/student-records/registrations/mine/access"))
        return {
          allowed: true,
          registrationType: "NORMAL",
          registrationWindowId: "window-1",
          registrationWindowCode: "2026-NORMAL",
          closesAt: "2026-09-30T23:59:59Z",
          overrideId: null,
          explanation: "The applicable registration window is open.",
        };
      if (url.endsWith("/complete"))
        return {
          ...draftRegistration,
          status: "CONFIRMED",
          automaticallyConfirmed: true,
          version: 1,
        };
      throw new Error(`Unexpected URL ${url}`);
    });
  });

  it("keeps registration totals and periods outside the initial register page", async () => {
    const wrapper = await mountWorkspace();
    const page = wrapper.vm as unknown as Record<string, any>;
    const previous = {
      ...draftRegistration,
      id: "previous",
      programmeEnrolmentId: "previous-enrolment",
      academicPeriodId: "previous-period",
      status: "CONFIRMED",
      programmePeriodNumber: 4,
      totalCredits: 45,
    };
    request.mockResolvedValueOnce({
      items: [draftRegistration],
      totalElements: 26,
      counts: { CONFIRMED: 25 },
      context: {
        periods: [previous, draftRegistration],
        latestConfirmed: previous,
        confirmedCredits: 45,
      },
    });
    await page.loadRegistrations();
    expect(page.previousCount).toBe(25);
    expect(page.totalConfirmedCredits).toBe(45);
    expect(page.latestConfirmedRegistration.id).toBe("previous");
    expect(page.nextProgrammePeriodNumber("previous-enrolment")).toBe(5);
    expect(page.registrationTotal).toBe(26);
    await page.registrationPage(1, 10, { sort: "status", direction: "desc", search: "HCS" });
    expect(request).toHaveBeenCalledWith(
      "/api/student-records/registrations/mine?page=1&size=10&sort=status&direction=desc&search=HCS",
    );
    await page.replaceRegistration(previous);
    expect(page.registrationTotal).toBe(1);
    wrapper.unmount();
  });
  it("requests a governed official identity card from the student workspace", async () => {
    const wrapper = await mountWorkspace();
    const page = wrapper.vm as unknown as Record<string, any>;
    await wrapper.get('[aria-label="My ID card"]').trigger("click");
    expect(page.activeSection).toBe("IDENTITY_CARD");
    await page.requestIdentityCard();
    expect(confirmAction).toHaveBeenCalledWith(
      expect.objectContaining({ confirmButtonText: "Request ID card" }),
    );
    expect(request).toHaveBeenCalledWith("/api/student-records/identity-cards/mine", {
      method: "POST",
      body: { reason: "Student requested first or replacement issue." },
    });
    expect(page.identityCards[0].cardNumber).toBe("SID-R123456A-V1");
    wrapper.unmount();
  });

  it.each(["DRAFT", "SUBMITTED", "ACADEMIC_APPROVED"])(
    "completes %s through the declaration action without staff approval",
    async (status) => {
      const originalRequest = request.getMockImplementation()!;
      request.mockImplementation(async (url: string, options?: { method?: string }) => {
        if (url.startsWith("/api/student-records/registrations/mine?") && !options?.method)
          return {
            items: [{ ...draftRegistration, status }],
            totalElements: 1,
            counts: { [status]: 1 },
            context: { periods: [], latestConfirmed: null, confirmedCredits: 0 },
          };
        return originalRequest(url, options);
      });
      const wrapper = await mountWorkspace();
      await wrapper.get('[aria-label="My registrations"]').trigger("click");
      await wrapper.get('[aria-label="Complete August 2026 registration"]').trigger("click");
      await flushPromises();
      expect(confirmAction).toHaveBeenCalledWith(
        expect.objectContaining({
          confirmButtonText: "Accept declaration and complete",
          text: expect.stringContaining("no staff approval is needed"),
        }),
      );
      expect(request).toHaveBeenCalledWith(
        "/api/student-records/registrations/mine/registration-1/complete",
        {
          method: "POST",
          body: { expectedVersion: 0, declarationAccepted: true },
        },
      );
      expect(toastAdd).toHaveBeenCalledWith(
        expect.objectContaining({ title: "Registration completed" }),
      );
      expect(wrapper.find('[aria-label="Complete August 2026 registration"]').exists()).toBe(false);
      wrapper.unmount();
    },
  );

  it("does not complete registration when the student cancels the declaration", async () => {
    confirmAction.mockResolvedValueOnce(false);
    const wrapper = await mountWorkspace();
    await wrapper.get('[aria-label="My registrations"]').trigger("click");
    await wrapper.get('[aria-label="Complete August 2026 registration"]').trigger("click");
    await flushPromises();
    expect(request.mock.calls.filter(([, options]) => options?.method === "POST")).toHaveLength(0);
    expect(toastAdd).not.toHaveBeenCalled();
    wrapper.unmount();
  });

  it("reloads the first page and totals when adding a 26th registration", async () => {
    const wrapper = await mountWorkspace();
    const page = wrapper.vm as unknown as Record<string, any>;
    page.openRegistrationDrawer();
    await page.loadRegistrationCatalogue();
    page.registrations = Array.from({ length: 25 }, (_, index) => ({
      ...draftRegistration,
      id: "row-" + index,
    }));
    request.mockClear();
    await page.createRegistration();
    expect(request).toHaveBeenCalledWith(
      "/api/student-records/registrations/mine?page=0&size=25&includeContext=true",
    );
    expect(page.registrations).toHaveLength(1);
    wrapper.unmount();
  });
  it("switches to an active enrolment outside the current history page", async () => {
    const wrapper = await mountWorkspace();
    const page = wrapper.vm as unknown as Record<string, any>;
    request.mockResolvedValueOnce({ items: [], totalElements: 50 });
    await page.enrolmentPage(2, 25, { search: "HCS", sort: "programmeName" });
    expect(request).toHaveBeenCalledWith(
      "/api/student-records/me/registers/programmeEnrolments?page=2&size=25&search=HCS&sort=programmeName",
    );
    page.registrationForm.selectedElectiveCurriculumModuleIds = ["previous"];
    await page.selectEnrolment({ ...enrolment, id: "other", programmeId: "other-programme" });
    expect(page.selectedEnrolment.id).toBe("other");
    expect(page.registrationForm.selectedElectiveCurriculumModuleIds).toEqual([]);
    await page.selectEnrolment(undefined);
    expect(page.selectedEnrolment).toBeNull();
    wrapper.unmount();
  });
  it("looks up the curriculum by programme when conversion had no assigned version", async () => {
    const wrapper = await mountWorkspace();
    const page = wrapper.vm as unknown as Record<string, any>;
    page.workspace = {
      ...workspace,
      defaultProgrammeEnrolment: { ...enrolment, programmeVersionId: null },
    };
    page.openRegistrationDrawer();
    await page.loadRegistrationCatalogue();
    expect(request).toHaveBeenCalledWith(
      expect.stringContaining("&programmeId=programme-1&periodNumber="),
    );
    wrapper.unmount();
  });

  it("loads the owned record and completes registration preparation and submission", async () => {
    const wrapper = await mountWorkspace();
    const page = wrapper.vm as unknown as Record<string, any>;
    expect(syncCoreUser).toHaveBeenCalled();
    expect(page.workspace.studentNumber).toBe("R123456A");
    expect(page.activeEnrolmentCount).toBe(1);
    expect(page.openAcademicPeriods).toHaveLength(2);
    expect(page.availableAcademicPeriods).toHaveLength(2);
    expect(page.enrolmentLabel(enrolment)).toContain("HCS");

    page.openRegistrationDrawer();
    expect(page.registrationDrawerOpen).toBe(true);
    expect(page.registrationForm.programmeEnrolmentId).toBe("enrolment-1");
    expect(page.registrationForm.academicPeriodId).toBe("period-2");
    expect(page.availableAcademicPeriods).toHaveLength(1);
    expect(page.academicPeriodItems[0].label).toContain("JAN-2027");
    await page.loadRegistrationCatalogue();
    expect(page.registrationCatalogue.modules).toHaveLength(2);
    expect(page.compulsoryModules[0].moduleCode).toBe("CT101");
    expect(page.electiveItems[0].label).toContain("CT102");
    expect(page.registrationFormReady).toBe(true);

    page.registrationForm.selectedElectiveCurriculumModuleIds = ["curriculum-module-2"];
    await page.createRegistration();
    expect(page.activeSection).toBe("REGISTRATIONS");
    expect(toastAdd).toHaveBeenCalledWith(
      expect.objectContaining({ title: "Draft registration created" }),
    );

    await page.submitRegistration(draftRegistration);
    expect(request).toHaveBeenCalledWith(
      "/api/student-records/registrations/mine/registration-1/complete",
      expect.objectContaining({ method: "POST" }),
    );
    expect(toastAdd).toHaveBeenCalledWith(
      expect.objectContaining({ title: "Registration completed" }),
    );
    page.openRegistrationDetails(draftRegistration);
    expect(page.registrationDetailsOpen).toBe(true);
  });

  it("updates student-owned contact, emergency, next-of-kin, and wellbeing details", async () => {
    const wrapper = await mountWorkspace();
    const page = wrapper.vm as unknown as Record<string, any>;

    page.openProfileDrawer();
    expect(page.profileDrawerOpen).toBe(true);
    expect(page.profileForm.emergencyContactName).toBe("Guardian One");
    expect(page.profileForm.nextOfKinName).toBe("Relative One");
    page.profileForm.primaryPhone = "+263774000001";
    await page.saveProfile();

    expect(request).toHaveBeenCalledWith("/api/student-records/me/profile", {
      method: "PUT",
      body: expect.objectContaining({
        primaryPhone: "+263774000001",
        emergencyContactName: "Guardian One",
        nextOfKinName: "Relative One",
        medicalInformation: "Asthma inhaler",
        expectedVersion: 3,
      }),
    });
    expect(page.workspace.primaryPhone).toBe("+263774000001");
    expect(page.profileDrawerOpen).toBe(false);
    expect(toastAdd).toHaveBeenCalledWith(
      expect.objectContaining({ title: "Student profile updated" }),
    );
    wrapper.unmount();
  });

  it("captures and uploads a replacement portrait for document verification", async () => {
    const originalRequest = request.getMockImplementation()!;
    request.mockImplementation(
      async (url: string, options?: { method?: string; body?: unknown }) => {
        if (url === "/api/documents/uploads" && options?.method === "POST") return {};
        return originalRequest(url, options);
      },
    );
    const wrapper = await mountWorkspace();
    const page = wrapper.vm as unknown as Record<string, any>;
    page.portraitDocuments = [
      {
        id: "rejected-photo",
        documentTypeCode: "STUDENT_PHOTO",
        verificationStatus: "REJECTED",
      },
    ];
    const file = new File(["portrait"], "portrait.jpg", { type: "image/jpeg" });

    page.capturePortraitFile({ target: { files: [file] } } as unknown as Event);
    await page.uploadPortrait();

    const uploadCall = request.mock.calls.find(
      ([url, options]) => url === "/api/documents/uploads" && options?.method === "POST",
    );
    expect(uploadCall).toBeDefined();
    const body = uploadCall?.[1]?.body as FormData;
    expect(body.get("ownerId")).toBe("student-1");
    expect(body.get("documentTypeCode")).toBe("STUDENT_PHOTO");
    expect(body.get("replacesDocumentId")).toBe("rejected-photo");
    expect((body.get("file") as File).name).toBe("portrait.jpg");
    expect(page.portraitFile).toBeNull();
    expect(swalFire).toHaveBeenCalledWith(expect.objectContaining({ title: "Portrait uploaded" }));
    expect(page.identityCardWorking).toBe(false);
    wrapper.unmount();
  });

  it("guards portrait upload and reports storage failures", async () => {
    const wrapper = await mountWorkspace();
    const page = wrapper.vm as unknown as Record<string, any>;
    request.mockClear();
    page.portraitFile = null;
    await page.uploadPortrait();
    expect(request).not.toHaveBeenCalled();

    page.capturePortraitFile({ target: { files: [] } } as unknown as Event);
    expect(page.portraitFile).toBeNull();
    page.portraitFile = new File(["portrait"], "portrait.jpg", { type: "image/jpeg" });
    request.mockRejectedValueOnce(new Error("Object storage unavailable."));
    await page.uploadPortrait();
    expect(showError).toHaveBeenCalledWith("Portrait could not be uploaded", "Request failed");
    expect(page.identityCardWorking).toBe(false);
    wrapper.unmount();
  });

  it("links only verified portrait evidence and handles optimistic conflicts", async () => {
    const wrapper = await mountWorkspace();
    const page = wrapper.vm as unknown as Record<string, any>;
    request.mockClear();
    page.portraitDocuments = [];
    await page.linkVerifiedPortrait();
    expect(request).not.toHaveBeenCalled();

    page.portraitDocuments = [
      {
        id: "verified-photo-1",
        documentTypeCode: "STUDENT_PHOTO",
        verificationStatus: "VERIFIED",
      },
    ];
    const originalRequest = request.getMockImplementation()!;
    request.mockImplementation(async (url: string, options?: { method?: string }) => {
      if (url === "/api/student-records/me/photo" && options?.method === "PUT")
        return { ...workspace, photoDocumentId: "verified-photo-1", version: 4 };
      return originalRequest(url, options);
    });
    await page.linkVerifiedPortrait();
    expect(request).toHaveBeenCalledWith("/api/student-records/me/photo", {
      method: "PUT",
      body: { photoDocumentId: "verified-photo-1", expectedVersion: 3 },
    });
    expect(toastAdd).toHaveBeenCalledWith(
      expect.objectContaining({ title: "Verified portrait linked" }),
    );

    page.workspace = { ...workspace, version: undefined };
    request.mockResolvedValueOnce({
      ...workspace,
      photoDocumentId: "verified-photo-1",
      version: 1,
    });
    await page.linkVerifiedPortrait();
    expect(request).toHaveBeenCalledWith(
      "/api/student-records/me/photo",
      expect.objectContaining({ body: expect.objectContaining({ expectedVersion: 0 }) }),
    );

    request.mockRejectedValueOnce(new Error("Stale student profile."));
    await page.linkVerifiedPortrait();
    expect(showError).toHaveBeenCalledWith("Portrait could not be linked", "Request failed");
    wrapper.unmount();
  });

  it("guards, cancels, creates, and recovers identity-card requests", async () => {
    const wrapper = await mountWorkspace();
    const page = wrapper.vm as unknown as Record<string, any>;
    request.mockClear();
    page.workspace = { ...workspace, photoDocumentId: null };
    await page.requestIdentityCard();
    expect(confirmAction).not.toHaveBeenCalled();

    page.workspace = workspace;
    page.identityCards = [{ id: "existing", status: "REQUESTED" }];
    await page.requestIdentityCard();
    expect(confirmAction).not.toHaveBeenCalled();

    page.identityCards = [];
    confirmAction.mockResolvedValueOnce(false);
    await page.requestIdentityCard();
    expect(request).not.toHaveBeenCalled();

    confirmAction.mockResolvedValueOnce(true);
    request.mockRejectedValueOnce(new Error("Card request conflict."));
    await page.requestIdentityCard();
    expect(showError).toHaveBeenCalledWith(
      "Identity card could not be requested",
      "Request failed",
    );
    expect(page.identityCardWorking).toBe(false);
    wrapper.unmount();
  });

  it("opens only generated identity cards and reports document failures", async () => {
    const wrapper = await mountWorkspace();
    const page = wrapper.vm as unknown as Record<string, any>;
    request.mockClear();
    await page.downloadIdentityCard({ id: "pending", generatedDocumentId: null });
    expect(request).not.toHaveBeenCalled();

    const open = vi.spyOn(window, "open").mockImplementation(() => null);
    request.mockResolvedValueOnce({ downloadUrl: "https://documents.example/card.pdf" });
    await page.downloadIdentityCard({ id: "issued", generatedDocumentId: "document-1" });
    expect(request).toHaveBeenCalledWith(
      "/api/documents/document-1/student-download?disposition=inline",
    );
    expect(open).toHaveBeenCalledWith(
      "https://documents.example/card.pdf",
      "_blank",
      "noopener,noreferrer",
    );

    request.mockRejectedValueOnce(new Error("Document unavailable."));
    await page.downloadIdentityCard({ id: "issued", generatedDocumentId: "document-1" });
    expect(showError).toHaveBeenCalledWith("Identity card could not be opened", "Request failed");
    expect(page.identityCardWorking).toBe(false);
    wrapper.unmount();
  });

  it("invalidates lost and stolen cards only after complete evidence", async () => {
    const wrapper = await mountWorkspace();
    const page = wrapper.vm as unknown as Record<string, any>;
    const card = { id: "card-1", status: "ISSUED", generatedDocumentId: "document-1" };
    page.identityCards = [card];
    request.mockClear();
    swalFire.mockResolvedValueOnce({ isConfirmed: false, value: "LOST" });
    await page.reportIdentityCardUnavailable(card);
    expect(request).not.toHaveBeenCalled();

    swalFire
      .mockResolvedValueOnce({ isConfirmed: true, value: "STOLEN" })
      .mockResolvedValueOnce({ isConfirmed: true, value: "   " });
    await page.reportIdentityCardUnavailable(card);
    expect(request).not.toHaveBeenCalled();

    swalFire
      .mockResolvedValueOnce({ isConfirmed: true, value: "LOST" })
      .mockResolvedValueOnce({ isConfirmed: true, value: " Lost on campus. " })
      .mockResolvedValueOnce({ isConfirmed: true });
    request.mockResolvedValueOnce({ ...card, status: "LOST" });
    await page.reportIdentityCardUnavailable(card);
    expect(request).toHaveBeenCalledWith(
      "/api/student-records/identity-cards/mine/card-1/unavailable",
      { method: "POST", body: { status: "LOST", reason: "Lost on campus." } },
    );
    expect(page.identityCards[0].status).toBe("LOST");
    expect(swalFire).toHaveBeenCalledWith(expect.objectContaining({ title: "Card invalidated" }));

    swalFire
      .mockResolvedValueOnce({ isConfirmed: true, value: "STOLEN" })
      .mockResolvedValueOnce({ isConfirmed: true, value: "Reported to security." });
    request.mockRejectedValueOnce(new Error("Concurrent update."));
    await page.reportIdentityCardUnavailable({ ...card, id: "missing" });
    expect(showError).toHaveBeenCalledWith("Card could not be reported", "Request failed");
    expect(page.identityCardWorking).toBe(false);
    wrapper.unmount();
  });

  it("guards profile updates and reports stale student versions", async () => {
    const wrapper = await mountWorkspace();
    const page = wrapper.vm as unknown as Record<string, any>;
    page.workspace = null;
    page.openProfileDrawer();
    await page.saveProfile();
    expect(page.profileDrawerOpen).toBe(false);

    page.workspace = workspace;
    page.openProfileDrawer();
    request.mockRejectedValueOnce(new Error("Stale profile."));
    await page.saveProfile();
    expect(showError).toHaveBeenCalledWith("Profile could not be updated", "Request failed");
    expect(page.savingProfile).toBe(false);
    wrapper.unmount();
  });

  it("refreshes Finance clearance once and replaces registration evidence", async () => {
    const wrapper = await mountWorkspace();
    const page = wrapper.vm as unknown as Record<string, any>;
    page.registrations = [draftRegistration];
    const updated = {
      ...draftRegistration,
      financialClearanceStatus: "CLEARED",
      financialClearanceExplanation: "USD balance is within policy.",
    };
    request.mockResolvedValueOnce(updated);

    await page.refreshFinancialClearance(draftRegistration);

    expect(request).toHaveBeenCalledWith(
      "/api/student-records/registrations/mine/registration-1/refresh-financial-clearance",
      { method: "POST" },
    );
    expect(page.registrations[0].financialClearanceStatus).toBe("CLEARED");
    expect(toastAdd).toHaveBeenCalledWith(
      expect.objectContaining({ title: "Finance clearance requested" }),
    );
    expect(page.refreshingClearanceId).toBeNull();

    page.refreshingClearanceId = "busy";
    request.mockClear();
    await page.refreshFinancialClearance(draftRegistration);
    expect(request).not.toHaveBeenCalled();
    page.refreshingClearanceId = null;
    request.mockRejectedValueOnce(new Error("Finance unavailable."));
    await page.refreshFinancialClearance(draftRegistration);
    expect(showError).toHaveBeenCalledWith(
      "Finance clearance could not be refreshed",
      "Request failed",
    );
    wrapper.unmount();
  });

  it("derives stages, guidance, credits, date labels, and all status tones", async () => {
    const wrapper = await mountWorkspace();
    const page = wrapper.vm as unknown as Record<string, any>;
    expect(page.nextProgrammePeriodNumber("missing")).toBe(1);
    page.registrations = [
      { ...draftRegistration, status: "CONFIRMED", programmePeriodNumber: 2, totalCredits: 30 },
      { ...draftRegistration, id: "registration-2", status: "CONFIRMED", totalCredits: 15 },
    ];
    expect(page.nextProgrammePeriodNumber("enrolment-1")).toBe(3);
    expect(page.fromInternalPeriod(3)).toEqual({ yearOfStudy: 2, semesterNumber: 1 });
    expect(page.totalConfirmedCredits).toBe(45);
    expect(page.latestConfirmedRegistration.status).toBe("CONFIRMED");
    const periods = overview.academicPeriods.filter((p) => p.status === "OPEN");
    vi.useFakeTimers({ toFake: ["Date"] });
    try {
      vi.setSystemTime(new Date("2026-12-20T23:59:59Z"));
      expect(page.currentOrNextOpenPeriod(periods)?.id).toBe("period-1");
      vi.setSystemTime(new Date("2026-12-21T00:00:00Z"));
      expect(page.currentOrNextOpenPeriod(periods)?.id).toBe("period-2");
    } finally {
      vi.useRealTimers();
    }
    expect(page.currentOrNextOpenPeriod([])).toBeUndefined();
    expect(page.statusTone("ACTIVE")).toBe("success");
    expect(page.statusTone("DRAFT")).toBe("info");
    expect(page.statusTone("REJECTED")).toBe("error");
    expect(page.statusTone("UNKNOWN")).toBe("neutral");
    expect(page.formatDate(null)).toBe("Not captured");
    expect(page.formatDate("2026-08-01")).toContain("2026");

    page.workspace = {
      ...workspace,
      programmeEnrolments: [],
      programmeEnrolmentCount: 0,
      activeProgrammeEnrolmentCount: 0,
      defaultProgrammeEnrolment: null,
    };
    page.academicOverview = { ...overview, academicPeriods: [] };
    expect(page.registrationStartGuidance).toHaveLength(2);
    expect(page.registrationFormGuidance.length).toBeGreaterThan(0);
  });

  it("surfaces loading, catalogue, creation, and submission failures safely", async () => {
    const wrapper = await mountWorkspace();
    const page = wrapper.vm as unknown as Record<string, any>;

    request.mockRejectedValueOnce(new Error("offline"));
    await page.loadWorkspace();
    expect(page.loadError).toBe("The student workspace could not be loaded.");

    page.openRegistrationDrawer();
    request.mockRejectedValueOnce(new Error("catalogue missing"));
    await page.loadRegistrationCatalogue();
    expect(page.registrationFormError).toContain("No approved curriculum");

    page.registrationCatalogue = catalogue;
    page.registrationAccess = {
      allowed: true,
      registrationType: "NORMAL",
      explanation: "The applicable registration window is open.",
    };
    request.mockRejectedValueOnce(new Error("create failed"));
    await page.createRegistration();
    expect(page.registrationFormError).toBe("Registration could not be created.");

    confirmAction.mockResolvedValueOnce(false);
    await page.submitRegistration(draftRegistration);
    request.mockRejectedValueOnce(new Error("submit failed"));
    await page.submitRegistration(draftRegistration);
    expect(showError).toHaveBeenCalledWith("Registration could not be completed", "Request failed");

    page.registrationDrawerOpen = false;
    await page.loadRegistrationCatalogue();
    page.registrationCatalogue = null;
    await page.createRegistration();
  });

  it("covers empty ownership, pending stages, replacement, and stale catalogue responses", async () => {
    const wrapper = await mountWorkspace();
    const page = wrapper.vm as unknown as Record<string, any>;

    page.workspace = null;
    page.academicOverview = null;
    page.registrationCatalogue = null;
    expect(page.activeEnrolmentCount).toBe(0);
    expect(page.selectedEnrolment).toBeNull();
    expect(page.selectedProgramme).toBeNull();
    expect(page.yearOfStudyOptions).toHaveLength(2);
    expect(page.compulsoryModules).toEqual([]);
    expect(page.electiveModules).toEqual([]);
    expect(page.currentModules).toEqual([]);
    page.openRegistrationDrawer();
    expect(page.registrationForm.programmeEnrolmentId).toBe("");
    expect(page.registrationForm.academicPeriodId).toBe("");

    page.workspace = workspace;
    page.academicOverview = overview;
    page.registrations = [{ ...draftRegistration, status: "SUBMITTED", programmePeriodNumber: 2 }];
    expect(page.nextProgrammePeriodNumber("enrolment-1")).toBe(2);
    page.registrations = [{ ...draftRegistration, status: "CANCELLED" }];
    expect(page.nextProgrammePeriodNumber("enrolment-1")).toBe(1);

    page.registrations = [draftRegistration];
    page.selectedRegistration = draftRegistration;
    const updated = { ...draftRegistration, status: "SUBMITTED", version: 1 };
    page.replaceRegistration(updated);
    expect(page.selectedRegistration.status).toBe("SUBMITTED");
    page.replaceRegistration({ ...updated, id: "missing" });

    expect(
      page.currentOrNextOpenPeriod([
        { ...overview.academicPeriods[1], id: "future", startDate: "2027-01-01" },
      ]).id,
    ).toBe("future");
    expect(
      page.currentOrNextOpenPeriod([
        {
          ...overview.academicPeriods[1],
          id: "past",
          startDate: "2025-01-01",
          endDate: "2025-02-01",
        },
      ]).id,
    ).toBe("past");

    page.openRegistrationDrawer();
    let resolveFirst!: (value: typeof catalogue) => void;
    let resolveSecond!: (value: typeof catalogue) => void;
    let catalogueRequestCount = 0;
    request.mockImplementation((url: string) => {
      if (url.startsWith("/api/student-records/registrations/mine/access"))
        return Promise.resolve({
          allowed: true,
          registrationType: "NORMAL",
          explanation: "The applicable registration window is open.",
        });
      if (url.startsWith("/api/academic/registration-catalogue")) {
        catalogueRequestCount += 1;
        return new Promise((resolve) => {
          if (catalogueRequestCount === 1)
            resolveFirst = resolve as (value: typeof catalogue) => void;
          else resolveSecond = resolve as (value: typeof catalogue) => void;
        });
      }
      throw new Error(`Unexpected URL ${url}`);
    });
    const firstRequest = page.loadRegistrationCatalogue();
    const secondRequest = page.loadRegistrationCatalogue();
    resolveSecond({ ...catalogue, periodNumber: 2 });
    await secondRequest;
    resolveFirst(catalogue);
    await firstRequest;
    expect(page.registrationCatalogue.periodNumber).toBe(2);
  });

  it("renders all workspace sections and registration drawer states", async () => {
    const wrapper = await mountWorkspace();
    const page = wrapper.vm as unknown as Record<string, any>;
    page.registrations = [
      {
        ...draftRegistration,
        status: "CONFIRMED",
        registrationType: "STANDARD",
        statusReason: "Approved",
        modules: [
          {
            moduleCode: "CT101",
            moduleName: "Programming",
            curriculumModuleType: "COMPULSORY",
            creditValue: 15,
            minimumMarkRequired: 50,
          },
        ],
      },
    ];
    page.openRegistrationDetails(page.registrations[0]);
    page.registrationCatalogue = catalogue;
    page.registrationDrawerOpen = true;
    page.activeSection = "REGISTRATIONS";
    await wrapper.vm.$nextTick();
    expect(wrapper.text()).toContain("Registration history");
    page.activeSection = "MODULES";
    await wrapper.vm.$nextTick();
    expect(wrapper.text()).toContain("My confirmed Modules");
    page.loadingCatalogue = true;
    await wrapper.vm.$nextTick();
    page.loadingCatalogue = false;
    page.selectedRegistration.modules[0].minimumMarkRequired = null;
    await wrapper.vm.$nextTick();
    expect(wrapper.text()).toContain("Institution rule");
  });

  it("renders profile, portrait, card replacement, inactive account, and Finance states", async () => {
    const wrapper = await mountWorkspace();
    const page = wrapper.vm as unknown as Record<string, any>;

    page.activeSection = "PROFILE";
    await wrapper.vm.$nextTick();
    expect(wrapper.text()).toContain("Contact and addresses");
    expect(wrapper.text()).toContain("Emergency and wellbeing");

    page.workspace = { ...workspace, photoDocumentId: null };
    page.activeSection = "IDENTITY_CARD";
    page.portraitDocuments = [
      {
        id: "pending-photo",
        documentTypeCode: "STUDENT_PHOTO",
        verificationStatus: "PENDING",
        originalFileName: "pending.jpg",
      },
    ];
    await wrapper.vm.$nextTick();
    expect(page.pendingPortrait.id).toBe("pending-photo");

    page.portraitDocuments = [
      {
        id: "verified-photo",
        documentTypeCode: "STUDENT_PHOTO",
        verificationStatus: "VERIFIED",
        originalFileName: "verified.jpg",
      },
    ];
    await wrapper.vm.$nextTick();
    expect(page.verifiedPortrait.id).toBe("verified-photo");

    page.workspace = workspace;
    page.identityCards = [
      {
        id: "issued-card",
        status: "ISSUED",
        cardholderName: "Student One",
        studentNumber: "R123456A",
        programmeName: "Computer Science",
        academicUnitName: "Computer Engineering",
        cardNumber: "SID-R123456A-V1",
        expiryDate: "2030-09-02",
        statusReason: "Issued",
        generatedDocumentId: "document-1",
      },
    ];
    await wrapper.vm.$nextTick();
    expect(wrapper.text()).toContain("SID-R123456A-V1");
    expect(wrapper.text()).toContain("Open official PDF");
    expect(wrapper.text()).toContain("Report lost or stolen");
    expect(page.currentIdentityCard.status).toBe("ISSUED");

    page.identityCards = [{ ...page.identityCards[0], status: "LOST" }];
    await wrapper.vm.$nextTick();
    expect(wrapper.text()).toContain("Request replacement");

    page.identityCards = [];
    await wrapper.vm.$nextTick();
    expect(wrapper.text()).toContain("Request first ID card");
    expect(page.latestIdentityCard).toBeNull();

    page.workspace = { ...workspace, status: "SUSPENDED" };
    page.activeSection = "OVERVIEW";
    await wrapper.vm.$nextTick();
    expect(wrapper.text()).toContain("Student identity");

    page.workspace = workspace;
    page.registrations = [
      {
        ...draftRegistration,
        status: "SUBMITTED",
        financialClearanceRequestSequence: 1,
      },
    ];
    page.activeSection = "REGISTRATIONS";
    await wrapper.vm.$nextTick();
    expect(wrapper.text()).toContain("Refresh Finance clearance");
    expect(wrapper.text()).toContain("Complete registration");
    wrapper.unmount();
  });

  it("normalizes absent profile fields and explains closed registration choices", async () => {
    const wrapper = await mountWorkspace();
    const page = wrapper.vm as unknown as Record<string, any>;
    page.workspace = {
      ...workspace,
      primaryPhone: null,
      postalAddress: null,
      residentialAddress: null,
      emergencyContactName: null,
      emergencyContactRelationship: null,
      emergencyContactPhone: null,
      emergencyContactEmail: null,
      nextOfKinName: null,
      nextOfKinRelationship: null,
      nextOfKinPhone: null,
      nextOfKinEmail: null,
      nextOfKinAddress: null,
      medicalInformation: null,
      version: undefined,
    };
    page.openProfileDrawer();
    expect(Object.values(page.profileForm).every((value) => value === "")).toBe(true);
    request.mockRejectedValueOnce(new Error("profile unavailable"));
    await page.saveProfile();
    expect(showError).toHaveBeenCalledWith("Profile could not be updated", "Request failed");

    page.workspace = workspace;
    page.registrations = [
      { ...draftRegistration, academicPeriodId: "period-1" },
      { ...draftRegistration, id: "registration-2", academicPeriodId: "period-2" },
    ];
    page.registrationForm.programmeEnrolmentId = "enrolment-1";
    expect(page.registrationStartGuidance).toContain(
      "You already have a registration for every open academic period.",
    );
    page.registrationForm.programmeEnrolmentId = "enrolment-1";
    page.registrationForm.academicPeriodId = "period-1";
    page.registrationCatalogue = catalogue;
    page.registrationAccess = {
      allowed: false,
      registrationType: "NORMAL",
      explanation: "The registration window is closed.",
    };
    expect(page.registrationFormGuidance).toContain("The registration window is closed.");
    expect(page.registrationFormReady).toBe(false);

    page.submittingRegistrationId = "busy";
    request.mockClear();
    await page.submitRegistration(draftRegistration);
    expect(request).not.toHaveBeenCalled();
    page.refreshingClearanceId = "busy";
    await page.refreshFinancialClearance(draftRegistration);
    expect(request).not.toHaveBeenCalled();

    const card = { id: "missing-card", status: "ISSUED", generatedDocumentId: "document-1" };
    page.identityCards = [];
    swalFire
      .mockResolvedValueOnce({ isConfirmed: true, value: "LOST" })
      .mockResolvedValueOnce({ isConfirmed: true, value: "Complete evidence" })
      .mockResolvedValueOnce({ isConfirmed: true });
    request.mockResolvedValueOnce({ ...card, status: "LOST" });
    await page.reportIdentityCardUnavailable(card);
    expect(page.identityCards).toEqual([]);
    wrapper.unmount();
  });
});
