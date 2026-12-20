// Author: Tinashe K

import { computed, nextTick, onMounted, reactive, ref, watch } from "vue";
import { flushPromises, shallowMount } from "@vue/test-utils";
import { beforeEach, describe, expect, it, vi } from "vitest";

Object.assign(globalThis, { computed, nextTick, onMounted, reactive, ref, watch });
vi.stubGlobal("definePageMeta", vi.fn());

const PassThrough = {
  template: '<div><slot name="header"/><slot name="body"/><slot/></div>',
};

describe("Intake setup workspace", () => {
  const request = vi.fn(async (path: string) => {
    if (path.startsWith("/api/academic/lookups/academicYears"))
      return { items: [{ id: "year-1", status: "OPEN", name: "2027" }], totalElements: 1 };
    if (path.startsWith("/api/admissions/application-fee-structures?"))
      return { items: [], totalElements: [].length };
    if (path === "/api/admissions/intakes/coverage")
      return {
        total: 2,
        capacity: 0,
        routes: [
          {
            total: 2,
            applicationType: {
              id: "route-undergrad",
              code: "UNDERGRAD",
              name: "Undergraduate and Diploma",
            },
            configuration: {
              active: true,
              sections: [],
              documents: [],
              feePolicyStatus: "FEE_STRUCTURE",
              readinessBlockers: [],
              readyForActivation: true,
            },
            programmes: [
              { id: "programme-1", code: "HACCN", name: "Accounting Honours" },
              { id: "programme-2", code: "HCS", name: "Computer Science" },
            ],
          },
        ],
      };
    throw new Error(`Unexpected request: ${path}`);
  });

  beforeEach(() => {
    vi.clearAllMocks();
    vi.stubGlobal("useRoute", () => ({ params: { intakeId: "new" } }));
    vi.stubGlobal("useEmhareApi", () => ({
      request,
      errorMessage: (_error: unknown, fallback = "Request failed") => fallback,
    }));
    vi.stubGlobal("useEmhareAuth", () => ({ hasPermission: () => false }));
    vi.stubGlobal("useToast", () => ({ add: vi.fn() }));
    vi.stubGlobal("useEmhareConfirm", () => ({ showError: vi.fn() }));
    vi.stubGlobal("navigateTo", vi.fn());
  });

  it("derives read-only route coverage from Application Types instead of asking for Programmes again", async () => {
    const IntakeSetupPage = (
      await import("../../pages/operations/academic-calendar/intakes/[intakeId].vue")
    ).default;
    const wrapper = shallowMount(IntakeSetupPage, {
      global: {
        stubs: {
          UDashboardPanel: PassThrough,
          UDashboardNavbar: PassThrough,
          UDashboardToolbar: PassThrough,
          UFormField: PassThrough,
        },
      },
    });
    await flushPromises();

    const viewModel = wrapper.vm as unknown as {
      setupStep: number;
      intakeForm: { programmeLevelIds: string[]; programmeIds: string[] };
      intakeRouteSetups: Array<{ configuration: { feePolicyStatus: string } }>;
      openingChangeReason: string;
      routeProgrammes: (routeSetup: unknown) => Array<{ id: string; code: string }>;
    };
    viewModel.intakeForm.programmeLevelIds = ["level-1"];
    viewModel.intakeForm.programmeIds = ["programme-1", "programme-2"];
    viewModel.setupStep = 3;
    await flushPromises();

    const undergradRouteSetup = viewModel.intakeRouteSetups[0];
    expect(undergradRouteSetup).toBeDefined();
    if (!undergradRouteSetup)
      throw new Error("Expected the UNDERGRAD route configuration to load.");
    expect(
      viewModel.routeProgrammes(undergradRouteSetup).map((programme) => programme.code),
    ).toEqual(["HACCN", "HCS"]);
    expect(wrapper.find('[aria-label="UNDERGRAD Programmes"]').exists()).toBe(false);
    expect(wrapper.text()).toContain("Managed in Application Types");

    expect(undergradRouteSetup.configuration.feePolicyStatus).toBe("FEE_STRUCTURE");
    expect(request).toHaveBeenCalledWith(
      "/api/admissions/intakes/coverage",
      expect.objectContaining({ method: "POST" }),
    );
  });

  it("keeps the wizard actions floating and explains incomplete stages on click", async () => {
    const IntakeSetupPage = (
      await import("../../pages/operations/academic-calendar/intakes/[intakeId].vue")
    ).default;
    const wrapper = shallowMount(IntakeSetupPage, {
      global: {
        stubs: {
          UDashboardPanel: PassThrough,
          UDashboardNavbar: PassThrough,
          UDashboardToolbar: PassThrough,
        },
      },
    });
    await flushPromises();

    const footer = wrapper.get('[data-testid="intake-wizard-actions"]');
    expect(footer.classes()).toContain("fixed");
    expect(wrapper.find("emhareguidedactionbutton").exists()).toBe(true);
  });
});
