// Author: Tinashe K
import { mount } from "@vue/test-utils";
import { beforeEach, describe, it, expect, vi } from "vitest";
import StaffHelp from "../../apps/admin-portal/pages/help.vue";
import ApplicantHelp from "../../apps/applicant-portal/pages/help.vue";
import StudentHelp from "../../apps/student-portal/pages/help.vue";
import Shell from "../../packages/portal-shell/app.vue";
import Help from "../../packages/portal-shell/components/domain/EmhareHelpLibrary.vue";

beforeEach(() => {
  vi.stubGlobal("definePageMeta", vi.fn());
  vi.stubGlobal("useHead", vi.fn());
  vi.stubGlobal("useRuntimeConfig", () => ({ app: { baseURL: "/mhare/staff/" } }));
});
describe("Portal help entry points", () => {
  for (const [page, audience] of [
    [StaffHelp, "staff"],
    [ApplicantHelp, "applicant"],
    [StudentHelp, "student"],
  ] as const) {
    it("opens the " + audience + " catalogue and keeps its base and topic", () => {
      for (const topic of [undefined, "intakes"]) {
        vi.stubGlobal("useRoute", () => ({ query: { topic, asset: topic }, hash: "" }));
        const wrapper = mount(page, {
          global: {
            components: { EmhareHelpLibrary: Help },
            stubs: {
              UDashboardPanel: { template: "<section><slot name='body' /></section>" },
              EmhareHelpLibrary: true,
            },
          },
        });
        expect(wrapper.getComponent(Help).props()).toMatchObject({
          audience,
          portalBase: "/mhare/staff/",
          topicId: topic ?? "",
        });
      }
    });
  }
  it("links to the right help from the shell without changing non-business apps", () => {
    const make = (exists: boolean, name: string) =>
      mount(Shell, {
        global: {
          mocks: {
            $router: {
              hasRoute: () => exists,
              resolve: () => ({ meta: { helpAudience: "applicant" } }),
            },
            $route: { name, path: "/references/private-value" },
          },
          stubs: {
            UApp: { template: "<div><slot /></div>" },
            NuxtLayout: { template: "<div><slot /></div>" },
            NuxtPage: true,
            NuxtLink: { props: ["to"], template: '<a :href="to"><slot /></a>' },
          },
        },
      });
    expect(make(false, "workbench").find("footer").exists()).toBe(false);
    expect(make(true, "help").findAll("footer a")).toHaveLength(1);
    expect(
      make(true, "references-token").get('a[href="/help?topic=references#respond"]').text(),
    ).toContain("Help for this page");
  });
});
