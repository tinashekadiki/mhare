// Author: Tinashe K
import { flushPromises, mount, type VueWrapper } from "@vue/test-utils";
import { defineComponent, ref } from "vue";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import Swal from "sweetalert2";
import ApplicantHome from "@emhare/portal-shell/components/self-service/admissions/EmhareApplications.vue";
import { campusStubs } from "../../../../tests/unit/support/campus-page";
import {
  clickButton,
  interactiveTableStubs,
  operationalContext,
  operationalStubs,
} from "../../../../tests/unit/support/operational-page";

vi.mock("sweetalert2", () => ({ default: { fire: vi.fn() } }));
const Alert = defineComponent({
  props: ["title", "description", "color"],
  template:
    '<aside :data-color="color"><strong>{{ title }}</strong>{{ description }}<slot name="description"/><slot name="actions"/><slot/></aside>',
});
const stubs = {
  ...campusStubs,
  EmharePaginatedTable: operationalStubs.EmharePaginatedTable,
  UContainer: defineComponent({ template: "<section><slot/></section>" }),
  UAlert: Alert,
  UEmpty: Alert,
  EmhareProductBrand: true,
  EmhareHelpFooter: true,
  EmhareStepList: true,
  USeparator: true,
  EmhareFormField: true,
  EmhareMarketingHero: defineComponent({
    props: ["description"],
    template:
      '<section><h1><slot name="title"/></h1>{{ description }}<slot name="actions"/></section>',
  }),
  UDropdownMenu: true,
  UPagination: interactiveTableStubs.UPagination,
};
let wrapper: VueWrapper;
let context: ReturnType<typeof operationalContext>;
let applications: any[];
let offers: any[];
let registers: Record<string, any>;
let auth: ReturnType<typeof authentication>;
const confirmAction = vi.fn();
const showSuccess = vi.fn();
function authentication() {
  return {
    authenticated: ref(true),
    displayName: ref("Applicant Example"),
    loadUser: vi.fn().mockResolvedValue(undefined),
    checkPortal: vi.fn().mockResolvedValue(false),
    syncCoreUser: vi.fn().mockResolvedValue(undefined),
    login: vi.fn(),
    signup: vi.fn(),
    logout: vi.fn(),
  };
}
function applicationFixture(overrides = {}) {
  return {
    id: "application",
    applicantNumber: "APPLICANT-001",
    applicationNumber: "APP-001",
    applicationTypeName: "Undergraduate",
    status: "DRAFT",
    paymentRequired: false,
    paymentClearanceStatus: "NOT_REQUIRED",
    canSubmit: true,
    programmeChoices: [
      {
        id: "choice",
        choiceRank: 1,
        programmeCode: "BSC",
        programmeName: "Science",
        owningAcademicUnitName: "Science Faculty",
        programmeVersionCode: "2026",
      },
    ],
    payment: null,
    ...overrides,
  };
}
function registerFixture(overrides = {}) {
  return {
    requiredDocumentsUploaded: true,
    requirements: [],
    missingRequirementCodes: [],
    rejectedRequirementCodes: [],
    pendingRequirementCodes: [],
    ...overrides,
  };
}
function offerFixture(overrides = {}) {
  return {
    id: "offer",
    offerNumber: "OFFER-001",
    programmeCode: "BSC",
    programmeName: "Science",
    status: "SENT",
    offerType: "FIRM",
    acceptanceDeadline: "2026-09-30T23:59:59Z",
    commencementDate: "2026-10-01",
    conditions: [],
    response: null,
    currentPublicationId: "publication",
    amendmentPending: false,
    convertedStudentNumber: null,
    conversionRequestedAt: null,
    ...overrides,
  };
}
beforeEach(() => {
  context = operationalContext();
  auth = authentication();
  confirmAction.mockReset().mockResolvedValue(true);
  showSuccess.mockReset().mockResolvedValue(undefined);
  vi.mocked(Swal.fire)
    .mockReset()
    .mockResolvedValue({ isConfirmed: true, value: "  Another opportunity  " } as any);
  vi.stubGlobal("useEmhareAuth", () => auth);
  vi.stubGlobal("useEmhareConfirm", () => ({
    confirmAction,
    showSuccess,
    showError: context.showError,
  }));
  applications = [applicationFixture()];
  offers = [];
  registers = { application: registerFixture() };
  context.request.mockImplementation(async (path: string, options?: any) => {
    if (options?.method === "POST")
      return {
        ...offers.find((offer) => path.includes(`/${offer.id}/`)),
        status: options.body.response,
        response: { respondedAt: "2026-08-30T10:00:00Z" },
      };
    if (path.startsWith("/api/admissions/registers/myApplications?"))
      return { items: applications, totalElements: applications.length };
    if (path.startsWith("/api/admissions/registers/myOffers?"))
      return { items: offers, totalElements: offers.length };
    const applicationId = path.match(/\/applications\/([^/]+)\/documents\/mine/)?.[1];
    if (applicationId) {
      if (registers[applicationId] instanceof Error) throw registers[applicationId];
      return registers[applicationId] ?? registerFixture();
    }
    throw new Error(`Unexpected request ${path}`);
  });
});
afterEach(() => {
  wrapper?.unmount();
  vi.unstubAllGlobals();
});
async function render(study?: import("@emhare/portal-shell/utils/portal-access").FurtherStudy) {
  wrapper = mount(ApplicantHome, {
    props: { study },
    global: { stubs, mocks: { navigateTo: context.navigateTo } },
  });
  await flushPromises();
  return wrapper;
}
async function refresh() {
  await wrapper.get('[aria-label="Refresh"]').trigger("click");
  await flushPromises();
}
function writes() {
  return context.request.mock.calls.filter(([, options]) => options?.method);
}
function offerCard(id = "offer") {
  return wrapper.get(`[data-testid="admission-offer-${id}"]`);
}

describe("applicant home authenticated workspace", () => {
  it("keeps a returning learner in Student Admissions through offer acceptance", async () => {
    offers = [offerFixture()];
    applications = [];
    await render({ eligible: true, studentNumber: "R270123A", completed: [] });
    expect(wrapper.text()).toContain("My admissions");
    expect(wrapper.text()).toContain("Apply for further studies");
    applications = [applicationFixture()];
    await refresh();
    await clickButton(wrapper, "Continue application");
    expect(context.navigateTo).toHaveBeenCalledWith("/student/admissions/applications/application");
    await clickButton(wrapper, "Accept offer");
    expect(writes()).toEqual([
      [
        "/api/admissions/offers/offer/response",
        {
          method: "POST",
          body: { response: "ACCEPTED", notes: "Accepted through the Student Portal." },
        },
      ],
    ]);
  });
  it("allows history and decline but blocks new applications and acceptance while enrolled", async () => {
    offers = [offerFixture()];
    await render({ eligible: false, studentNumber: "R270123A", completed: [] });
    expect(wrapper.text()).toContain("APP-001");
    expect(wrapper.text()).toContain("Further studies are unavailable");
    expect(wrapper.text()).not.toContain("Apply for further studies");
    expect(offerCard().text()).not.toContain("Accept offer");
    expect(offerCard().text()).toContain("Decline");
    applications = [];
    await refresh();
    expect(wrapper.text()).not.toContain("Apply for further studies");
  });
  it("requires account access before requesting any personal application data", async () => {
    auth.authenticated.value = false;
    vi.stubGlobal("useRuntimeConfig", () => ({ app: { baseURL: "/mhare/applicant/" } }));
    await render();
    expect(auth.loadUser).toHaveBeenCalledOnce();
    expect(auth.syncCoreUser).not.toHaveBeenCalled();
    expect(context.request).not.toHaveBeenCalled();
    expect(wrapper.text()).toContain("Apply to the University of Zimbabwe");
    expect(wrapper.get("#how-to-apply a[download]").attributes("href")).toBe(
      "/mhare/applicant/guides/how-to-apply-to-uz.pdf",
    );
    expect(wrapper.get("header button").text()).toBe("Sign in");
    expect(wrapper.get("#gateway-heading").classes()).not.toContain("sr-only");
    const actions = wrapper.findAll("#admissions button");
    expect(actions).toHaveLength(2);
    expect(actions[0]!.text()).toContain("Create account");
    expect(actions[1]!.text()).toContain("Sign in");
    await actions[0]!.trigger("click");
    await actions[1]!.trigger("click");
    expect(auth.login).toHaveBeenCalledExactlyOnceWith("/");
    expect(auth.signup).toHaveBeenCalledExactlyOnceWith("/");
    expect(wrapper.find('[aria-label="Refresh"]').exists()).toBe(false);
  });
  it("syncs signed-in identity, offers empty-state routes, refreshes and signs out", async () => {
    applications = [];
    await render();
    expect(auth.syncCoreUser).toHaveBeenCalledOnce();
    expect(wrapper.find("#portal-access").exists()).toBe(false);
    expect(wrapper.text()).toContain("No applications yet");
    expect(wrapper.get("header").text()).toContain("Sign out");
    expect(wrapper.find('input[type="search"]').exists()).toBe(false);
    expect(wrapper.text()).not.toContain("0 records");
    expect(wrapper.text()).toContain("Applicant Example");
    const starts = wrapper
      .findAll("button")
      .filter((button) => button.text() === "Start application");
    expect(starts).toHaveLength(1);
    expect(starts[0]?.attributes("to")).toBe("/applications/new");
    applications = [applicationFixture()];
    await refresh();
    expect(wrapper.text()).toContain("APP-001");
    expect(wrapper.text()).toContain("Start application");
    expect(wrapper.text()).not.toContain("No applications yet");
    await clickButton(wrapper, "Sign out");
    expect(auth.logout).toHaveBeenCalledOnce();
  });
  it("shows applications and offers without search, status or sort controls", async () => {
    offers = [offerFixture()];
    await render();
    expect(wrapper.text()).toContain("APP-001");
    expect(offerCard().text()).toContain("OFFER-001");
    expect(wrapper.find('input[type="search"], select, [aria-label^="Reverse "]').exists()).toBe(
      false,
    );
    expect(wrapper.find("nav").exists()).toBe(false);
  });
  it("keeps older applications and offers reachable when a list spans multiple pages", async () => {
    context.request
      .mockResolvedValueOnce({ items: applications, totalElements: 26 })
      .mockResolvedValueOnce({ items: [offerFixture()], totalElements: 26 });
    await render();
    await clickButton(wrapper, "Next", 0);
    expect(context.request).toHaveBeenCalledWith(
      "/api/admissions/registers/myOffers?page=1&size=25",
    );
    await clickButton(wrapper, "Next", 0);
    expect(context.request).toHaveBeenCalledWith(
      "/api/admissions/registers/myApplications?page=1&size=25",
    );
  });
  it("shows loading before application data arrives", async () => {
    let resolve!: (value: { items: any[]; totalElements: number }) => void;
    context.request.mockImplementationOnce(
      () =>
        new Promise((done) => {
          resolve = done;
        }),
    );
    await render();
    expect(wrapper.find('[aria-label="Loading applications"]').exists()).toBe(true);
    resolve({ items: applications, totalElements: applications.length });
    await flushPromises();
    expect(wrapper.find('[aria-label="Loading applications"]').exists()).toBe(false);
  });
  it.each(["applications", "offers"])(
    "reports %s fetch failure and clears it on refresh",
    async (resource) => {
      applications = [];
      const original = context.request.getMockImplementation()!;
      let failed = false;
      context.request.mockImplementation(async (path: string, options?: any) => {
        if (
          !failed &&
          path.startsWith(
            `/api/admissions/registers/my${resource === "applications" ? "Applications" : "Offers"}?`,
          )
        ) {
          failed = true;
          throw new Error(`${resource} offline`);
        }
        return original(path, options);
      });
      await render();
      expect(wrapper.text()).toContain(`${resource} offline`);
      expect(wrapper.text()).toContain("Applications unavailable");
      expect(wrapper.text().includes("Start application")).toBe(resource === "offers");
      await refresh();
      expect(wrapper.text()).not.toContain(`${resource} offline`);
    },
  );
  it.each([
    ["DRAFT", "Draft", "neutral"],
    ["SUBMITTED", "Submitted", "info"],
    ["UNDER_REVIEW", "Under Review", "info"],
    ["OFFERED", "Offered", "success"],
    ["ACCEPTED", "Accepted", "success"],
    ["DECLINED", "Declined", "error"],
    ["WITHDRAWN", "Withdrawn", "error"],
  ] as const)("renders %s once and navigates to its application", async (status, label, tone) => {
    applications = [applicationFixture({ status })];
    await render();
    expect(wrapper.findAll(`[data-tone="${tone}"]`).some((pill) => pill.text() === label)).toBe(
      true,
    );
    expect(wrapper.findAll("[data-tone]")).toHaveLength(2);
    expect(wrapper.text().split(label)).toHaveLength(2);
    expect(wrapper.text()).toContain("Science Faculty · Curriculum 2026");
    expect(wrapper.text()).toContain("1 application");
    await clickButton(wrapper, status === "DRAFT" ? "Continue application" : "View application");
    expect(context.navigateTo).toHaveBeenCalledWith("/applications/application");
  });
  it("shows the owning unit without a curriculum label before approval", async () => {
    applications = [
      applicationFixture({
        programmeChoices: [
          { ...applicationFixture().programmeChoices[0], programmeVersionCode: null },
        ],
      }),
    ];
    await render();
    expect(wrapper.text()).toContain("Science Faculty");
    expect(wrapper.text()).not.toContain("Curriculum");
  });

  it("lists blockers for missing choices, payment, missing and rejected evidence", async () => {
    applications = [
      applicationFixture({
        canSubmit: false,
        programmeChoices: [],
        paymentRequired: true,
        paymentClearanceStatus: "PENDING",
      }),
    ];
    registers.application = registerFixture({
      requiredDocumentsUploaded: false,
      missingRequirementCodes: ["ID"],
      rejectedRequirementCodes: ["TRANSCRIPT"],
    });
    await render();
    expect(wrapper.text()).toContain("Programme choices required");
    expect(wrapper.text()).toContain("Add at least one programme choice.");
    expect(wrapper.text()).toContain(
      "If you paid by bank, upload your proof of payment. You can submit while Finance checks it.",
    );
    expect(wrapper.text()).toContain("Upload the missing required documents: ID.");
    expect(wrapper.text()).toContain("Replace the rejected documents: TRANSCRIPT.");
    expect(wrapper.text()).not.toContain("pending verification");
  });
  it("explains unrated payments without fabricating a USD amount", async () => {
    applications = [
      applicationFixture({
        canSubmit: false,
        paymentRequired: true,
        paymentClearanceStatus: "UNRATED",
        payment: {
          reference: "ZWG-001",
          amountDue: 1000,
          currencyCode: "ZWG",
          baseAmountDue: null,
          baseCurrencyCode: "USD",
        },
      }),
    ];
    await render();
    expect(wrapper.text()).toContain("Finance needs an effective exchange rate to clear the fee.");
    expect(wrapper.text()).toContain("Rate pending");
    expect(wrapper.text()).not.toContain("ZWG-001");
  });
  it("explains pending clearance after submission without asking to submit again", async () => {
    applications = [
      applicationFixture({
        status: "SUBMITTED",
        paymentRequired: true,
        paymentClearanceStatus: "PENDING",
        canSubmit: false,
        payment: {
          reference: "PAY-001",
          amountDue: 25,
          currencyCode: "USD",
          baseAmountDue: 25,
          baseCurrencyCode: "USD",
        },
      }),
    ];
    await render();
    expect(wrapper.text()).toContain("Payment pending");
    for (const hidden of [
      "Before submission",
      "PAY-001",
      "Amount due",
      "Base amount",
      "25.00",
      "Payment confirmation pending",
      "Current stage",
      "pending verification",
    ])
      expect(wrapper.text()).not.toContain(hidden);
    await clickButton(wrapper, "Make payment");
    expect(context.navigateTo).toHaveBeenCalledWith("/applications/application?section=PAYMENT");
  });
  it("shows the original application number for legacy references", async () => {
    applications = [
      applicationFixture({
        applicationNumber: "EMH-AUG2027-00000121",
        applicantNumber: "A000123",
        intakeCode: "AUG2027",
      }),
    ];
    await render();
    expect(wrapper.text()).not.toContain("A000123");
    expect(wrapper.text()).toContain("EMH-AUG2027-00000121");
    expect(wrapper.text()).toContain("AUG2027 · Undergraduate");
  });
  it.each([null, "Waived for approved scholarship"])(
    "renders authorised waiver reason %s and clears fee guidance",
    async (reason) => {
      applications = [
        applicationFixture({
          paymentRequired: true,
          paymentClearanceStatus: "WAIVED",
          paymentWaiverReason: reason,
          canSubmit: false,
        }),
      ];
      await render();
      expect(wrapper.text()).toContain(reason || "An authorised finance officer waived this fee.");
      expect(wrapper.text()).not.toContain("Pay the application fee");
      expect(wrapper.text()).toContain(
        "Complete all required application sections before submission.",
      );
    },
  );
  it("displays only application and fee statuses even for pending documents", async () => {
    registers.application = registerFixture({ pendingRequirementCodes: ["ID"] });
    await render();
    expect(wrapper.findAll("[data-tone]")).toHaveLength(2);
    expect(wrapper.text()).not.toContain("pending verification");
  });
  it("isolates document failures to their application and retries on refresh", async () => {
    applications.push(applicationFixture({ id: "second", applicationNumber: "APP-002" }));
    registers.application = new Error("Documents offline");
    await render();
    expect(wrapper.text()).toContain("2 applications");
    expect(wrapper.text()).toContain("Document requirements unavailable");

    expect(wrapper.text()).toContain("Wait for the document requirements to finish loading.");

    registers.application = registerFixture();
    await refresh();
    expect(wrapper.text()).not.toContain("Documents offline");
    expect(wrapper.text()).not.toContain("Before submission");
  });
});

describe("applicant home offer decisions", () => {
  it("shows the reserved number before acceptance without claiming registration is complete", async () => {
    offers = [offerFixture({ applicantName: "Test Applicant", registrationNumber: "R270014D" })];
    await render();
    expect(offerCard().text()).toContain("Test Applicant (R270014D)");
    expect(offerCard().text()).not.toContain("Student registration complete");
    expect(offerCard().text()).toContain("Accept offer");
  });
  it.each([
    ["SENT", "Sent", "info"],
    ["ACCEPTED", "Accepted", "success"],
    ["CONVERTED", "Converted", "success"],
    ["DECLINED", "Declined", "error"],
    ["EXPIRED", "Expired", "error"],
    ["WITHDRAWN", "Withdrawn", "error"],
    ["DRAFT", "Draft", "neutral"],
  ] as const)(
    "renders %s and only exposes responses for actionable published offers",
    async (status, label, tone) => {
      offers = [offerFixture({ status })];
      await render();
      expect(
        offerCard()
          .findAll(`[data-tone="${tone}"]`)
          .some((pill) => pill.text() === label),
      ).toBe(true);
      expect(
        offerCard()
          .findAll("button")
          .some((button) => button.text() === "Accept offer"),
      ).toBe(status === "SENT");
      expect(offerCard().text()).not.toMatch(/preview|download/i);
    },
  );
  it("does not expose response or document actions before publication", async () => {
    offers = [
      offerFixture({ currentPublicationId: null }),
      offerFixture({ id: "draft", status: "DRAFT", currentPublicationId: null }),
    ];
    await render();
    expect(offerCard().text()).toContain("Offer being prepared");
    expect(offerCard().findAll("button")).toHaveLength(0);
    expect(offerCard("draft").text()).not.toContain("Offer being prepared");
  });
  it("blocks responses during an amendment", async () => {
    offers = [offerFixture({ amendmentPending: true })];
    await render();
    expect(offerCard().text()).toContain("Updated offer pending");
    expect(offerCard().text()).not.toContain("Accept offer");
    expect(offerCard().findAll("button")).toHaveLength(0);
  });
  it.each([null, "Provide certified final results"])(
    "shows conditional evidence and conversion progress with condition text %s",
    async (conditionsText) => {
      offers = [
        offerFixture({
          offerType: "CONDITIONAL",
          conditionsText,
          conditions: [
            { code: "RESULT", description: "Certified results", status: "PENDING" },
            { code: "ID", description: "Identity verified", status: "SATISFIED" },
          ],
          response: { respondedAt: "2026-08-20T12:00:00Z" },
          conversionRequestedAt: "2026-08-21T12:00:00Z",
        }),
      ];
      await render();
      expect(offerCard().text()).toContain(
        conditionsText || "Review the listed conditions before responding.",
      );
      expect(offerCard().text()).toContain("Certified results");
      expect(offerCard().text()).toContain("This record cannot be changed.");
      expect(offerCard().text()).toContain("Student conversion in progress");
      expect(offerCard().find('[data-tone="warning"]').text()).toBe("Pending");
    },
  );
  it("refreshes the portal decision when conversion completes during a session", async () => {
    vi.useFakeTimers();
    try {
      offers = [
        offerFixture({ status: "ACCEPTED", conversionRequestedAt: "2027-01-02T00:00:00Z" }),
      ];
      await render();
      await vi.advanceTimersByTimeAsync(21000);
      expect(auth.checkPortal).toHaveBeenCalledExactlyOnceWith("applicant");
    } finally {
      vi.useRealTimers();
    }
  });

  it("shows completed student conversion instead of progress", async () => {
    offers = [
      offerFixture({
        status: "CONVERTED",
        convertedStudentNumber: "R260001",
        conversionRequestedAt: "2026-08-21T12:00:00Z",
      }),
    ];
    await render();
    expect(offerCard().text()).toContain("Your student number is R260001");
    expect(offerCard().text()).not.toContain("Student conversion in progress");
  });
  it("does not send a response when acceptance confirmation is cancelled", async () => {
    offers = [offerFixture()];
    confirmAction.mockResolvedValue(false);
    await render();
    await clickButton(wrapper, "Accept offer");
    expect(writes()).toHaveLength(0);
    expect(confirmAction).toHaveBeenCalledWith(
      expect.objectContaining({ title: "Accept this offer?", confirmButtonText: "Accept offer" }),
    );
  });
  it("records permanent acceptance, refreshes applications and preserves other offers", async () => {
    offers = [
      offerFixture(),
      offerFixture({ id: "other", offerNumber: "OFFER-002", status: "EXPIRED" }),
    ];
    await render();
    await clickButton(wrapper, "Accept offer");
    expect(writes()).toEqual([
      [
        "/api/admissions/offers/offer/response",
        {
          method: "POST",
          body: {
            response: "ACCEPTED",
            notes: "Accepted by applicant through the applicant portal.",
          },
        },
      ],
    ]);
    expect(showSuccess).toHaveBeenCalledWith(
      "Offer accepted",
      "OFFER-001 now records your permanent response.",
    );
    expect(offerCard().text()).not.toContain("Accept offer");
    expect(offerCard("other").text()).toContain("OFFER-002");
    expect(
      context.request.mock.calls.filter(([path]) =>
        path.startsWith("/api/admissions/registers/myApplications?"),
      ),
    ).toHaveLength(2);
  });
  it.each(["  Changed plans  ", "  ", undefined])(
    "records confirmed decline with optional note %s",
    async (value) => {
      offers = [offerFixture()];
      vi.mocked(Swal.fire).mockResolvedValue({ isConfirmed: true, value } as any);
      await render();
      await clickButton(wrapper, "Decline");
      expect(writes()[0]).toEqual([
        "/api/admissions/offers/offer/response",
        { method: "POST", body: { response: "DECLINED", notes: value?.trim() || null } },
      ]);
      expect(showSuccess).toHaveBeenCalledWith(
        "Offer declined",
        "OFFER-001 now records your permanent response.",
      );
      expect(offerCard().text()).not.toContain("Accept offer");
    },
  );
  it("keeps the offer when decline is cancelled", async () => {
    offers = [offerFixture()];
    vi.mocked(Swal.fire).mockResolvedValue({ isConfirmed: false } as any);
    await render();
    await clickButton(wrapper, "Decline");
    expect(writes()).toHaveLength(0);
    expect(offerCard().text()).toContain("Accept offer");
  });
  it("keeps response actions recoverable after a server conflict", async () => {
    offers = [offerFixture()];
    await render();
    context.request.mockRejectedValueOnce(new Error("Offer amendment published"));
    await clickButton(wrapper, "Accept offer");
    expect(context.showError).toHaveBeenCalledWith(
      "Offer response could not be recorded",
      "Offer amendment published",
    );
    expect(offerCard().text()).toContain("Accept offer");
    expect(showSuccess).not.toHaveBeenCalled();
  });
});

it("keeps upload, replacement and verified document actions on their own rows", async () => {
  registers.application = registerFixture({
    requirements: [
      { requirementCode: "ID", requirementName: "Identity", state: "MISSING", required: true },
      {
        requirementCode: "CERT",
        requirementName: "Certificate",
        state: "REJECTED",
        fileName: "scan.pdf",
        rejectionReason: "Blurred",
        required: false,
      },
      { requirementCode: "PHOTO", requirementName: "Photo", state: "VERIFIED", required: true },
    ],
  });
  await render();
  const vm = wrapper.vm as any;
  await vm.openDocumentDrawer(applicationFixture());
  await flushPromises();
  const table = wrapper.get("tbody");
  expect(table.text()).toContain("Upload");
  expect(table.text()).toContain("Replace");
  expect(table.text()).toContain("No action");
  await table.findAll("button")[1]!.trigger("click");
  expect(vm.documentUploadForm.requirementCode).toBe("CERT");
  await table.findAll("button")[0]!.trigger("click");
  expect(vm.documentUploadForm.requirementCode).toBe("ID");
});
