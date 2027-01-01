// Author: Tinashe K
import { mount } from "@vue/test-utils";
import { ref } from "vue";
import { describe, expect, it, vi } from "vitest";
import EmharePublicGatewayHeader from "../../components/public/EmharePublicGatewayHeader.vue";
import EmhareApplicantPublicLanding from "../../components/public/EmhareApplicantPublicLanding.vue";

vi.stubGlobal("ref", ref);
vi.stubGlobal("useRuntimeConfig", () => ({ app: { baseURL: "/" } }));
const globalComponents = {
  stubs: {
    NuxtLink: { props: ["to"], template: '<a :href="to"><slot /></a>' },
    UIcon: true,
    EmhareProductBrand: true,
  },
};

describe("shared public admissions entry", () => {
  it("keeps the student navigation by default and supports applicant links and actions", async () => {
    const studentHeader = mount(EmharePublicGatewayHeader, { global: globalComponents });
    expect(
      studentHeader.findAll('nav[aria-label="Public gateway"] a').map((link) => link.text()),
    ).toEqual(["Home", "Notices", "Services", "Events", "News"]);

    const applicantHeader = mount(EmharePublicGatewayHeader, {
      props: {
        navigationItems: [
          { label: "Admissions", href: "#admissions" },
          { label: "Before you apply", href: "#before-you-apply" },
        ],
      },
      slots: { actions: '<button type="button">Sign in</button>' },
      global: globalComponents,
    });
    expect(applicantHeader.text()).not.toContain("Notices");
    expect(applicantHeader.get('a[href="#before-you-apply"]').text()).toBe("Before you apply");
    expect(applicantHeader.text()).toContain("Sign in");
    const toggle = applicantHeader.get('[aria-label="Toggle public navigation"]');
    await toggle.trigger("click");
    expect(toggle.attributes("aria-expanded")).toBe("true");
    const mobileNavigation = applicantHeader.get('nav[aria-label="Mobile public gateway"]');
    expect(mobileNavigation.findAll("a")).toHaveLength(2);
    await mobileNavigation.get('a[href="#before-you-apply"]').trigger("click");
    expect(toggle.attributes("aria-expanded")).toBe("false");
    await toggle.trigger("click");
    await applicantHeader.trigger("keydown", { key: "Escape" });
    expect(toggle.attributes("aria-expanded")).toBe("false");
  });

  it.each(["/", "/applicant/", "/mhare/applicant/"])(
    "links to the downloadable applicant guide under How to apply at %s",
    (baseURL) => {
      vi.stubGlobal("useRuntimeConfig", () => ({ app: { baseURL } }));
      const landing = mount(EmhareApplicantPublicLanding, { global: globalComponents });
      const guide = landing.get("#how-to-apply a[download]");
      expect(guide.attributes("href")).toBe(baseURL + "guides/how-to-apply-to-uz.pdf");
      expect(guide.attributes("download")).toBe("How to Apply to UZ.pdf");
      expect(guide.text()).toContain("Download application guide (PDF)");
    },
  );

  it("offers account creation and sign-in with concrete preparation and submission guidance", async () => {
    const landing = mount(EmhareApplicantPublicLanding, { global: globalComponents });
    expect(landing.findAll("h1")).toHaveLength(1);
    expect(landing.get("h1").text()).toBe("Apply to the University of Zimbabwe");
    expect(landing.get("#portal-access [aria-current=page]").text()).toContain("Applicants");
    expect(landing.findAll("#portal-access a").map((link) => link.attributes("href"))).toEqual([
      "#admissions",
      "http://localhost:3002/student#sign-in",
      "http://localhost:3000/#sign-in",
    ]);
    expect(landing.get("header a[href='#how-to-apply']").text()).toBe("How to apply");
    expect(landing.find("#gateway-login").exists()).toBe(false);
    expect(landing.findAll("footer")).toHaveLength(1);
    expect(landing.get("footer a[href='#before-you-apply']").text()).toBe("Before you apply");
    expect(landing.text()).not.toContain("Student email");
    await landing.get("header button").trigger("click");
    expect(landing.emitted("sign-in")).toHaveLength(1);
    expect(landing.text()).not.toMatch(/\beGate\b/i);
    for (const section of ["admissions", "before-you-apply", "how-to-apply", "questions"]) {
      expect(landing.find(`#${section}`).exists()).toBe(true);
    }
    await landing.get('[data-testid="create-applicant-account"]').trigger("click");
    await landing.get('[data-testid="applicant-sign-in"]').trigger("click");
    expect(landing.emitted("create-account")).toHaveLength(1);
    expect(landing.emitted("sign-in")).toHaveLength(2);
    expect(landing.text()).toContain("confirmed payment or an authorised waiver");
    expect(landing.text()).toContain("PDF, JPEG or PNG");
    expect(landing.findAll("details")).toHaveLength(4);
    expect(landing.findAll("#how-to-apply ol > li")).toHaveLength(4);
  });
});
