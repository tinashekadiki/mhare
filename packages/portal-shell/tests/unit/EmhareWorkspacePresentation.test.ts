// Author: Tinashe K
import { mount } from "@vue/test-utils";
import { computed } from "vue";
import { afterEach, describe, expect, it, vi } from "vitest";
import EmhareKpiCard from "../../components/display/EmhareKpiCard.vue";
import EmharePageHeader from "../../components/shell/EmharePageHeader.vue";
import EmhareAuthPanel from "../../components/shell/EmhareAuthPanel.vue";
import EmhareRegisterPanel from "../../components/tables/EmhareRegisterPanel.vue";
import EmhareFormSection from "../../components/forms/EmhareFormSection.vue";
import EmhareFeedbackState from "../../components/feedback/EmhareFeedbackState.vue";
import EmhareTopNav from "../../components/shell/EmhareTopNav.vue";

const stubs = {
  UIcon: { props: ["name"], template: '<span :data-icon="name" />' },
  UBadge: { props: ["label"], template: "<span>{{ label }}</span>" },
  UCard: { template: "<article><slot /></article>" },
  NuxtLink: { props: ["to"], template: '<a :href="to"><slot /></a>' },
};

afterEach(() => vi.unstubAllGlobals());

describe("Shared workspace presentation", () => {
  it("keeps the page title, status, and action visible inside the workspace header", async () => {
    const header = mount(EmharePageHeader, {
      props: {
        title: "Student workspace",
        description: "Registration and academic records",
        icon: "i-lucide-graduation-cap",
        badge: "STU-123",
      },
      slots: { actions: "<button>Start registration</button>" },
      global: { stubs },
    });

    expect(header.get("h1").text()).toBe("Student workspace");
    expect(header.get(".emhare-icon-tile [data-icon]").attributes("data-icon")).toBe(
      "i-lucide-graduation-cap",
    );
    expect(header.text()).toContain("STU-123");
    expect(header.get("button").text()).toBe("Start registration");
    await header.setProps({ icon: undefined, badge: undefined, description: undefined });
    expect(header.find(".emhare-icon-tile").exists()).toBe(false);
    expect(header.text()).toBe("Student workspaceStart registration");
  });

  it("renders the full KPI value with its source description", () => {
    vi.stubGlobal("computed", computed);
    const metric = mount(EmhareKpiCard, {
      props: {
        label: "Reconciled collections",
        value: "USD 123,456.99",
        hint: "Confirmed receipts",
        icon: "i-lucide-receipt-text",
        tone: "success",
      },
      global: { stubs },
    });

    expect(metric.get(".tabular-nums").text()).toBe("USD 123,456.99");
    expect(metric.text()).toContain("Confirmed receipts");
    expect(metric.get('[data-icon="i-lucide-receipt-text"]').attributes("data-icon")).toBe(
      "i-lucide-receipt-text",
    );
  });

  it("keeps the application breadcrumb and actions usable in the styled navigation", () => {
    const navigation = mount(EmhareTopNav, {
      props: {
        breadcrumbs: [{ label: "Applications", to: "/" }, { label: "APP-2026-001" }],
      },
      slots: { actions: "<button>Return to applications</button>" },
      global: { stubs },
    });

    expect(navigation.get('a[aria-label="eMhare home"]').attributes("href")).toBe("/");
    expect(navigation.get("a img").attributes("src")).toBe(
      "/images/brand/emhare-wordmark-blue-gold.png",
    );
    expect(navigation.get("a [data-emhare-institution-logo]").attributes("alt")).toBe(
      "University of Zimbabwe",
    );
    expect(navigation.get("nav a").text()).toBe("Applications");
    expect(navigation.get("nav").text()).toContain("APP-2026-001");
    expect(navigation.get("button").text()).toBe("Return to applications");
  });

  it("keeps register totals by the heading and leaves register actions available", async () => {
    const register = mount(EmhareRegisterPanel, {
      props: {
        title: "Module register",
        description: "Approved and draft Modules",
        recordCount: 0,
      },
      slots: { actions: "<button>New Module</button>", default: "<p>Register rows</p>" },
      global: { stubs },
    });

    expect(register.get("section").attributes("aria-label")).toBe("Module register");
    expect(register.get("h2").text()).toBe("Module register");
    expect(register.text()).toContain("0");
    expect(register.get("button").text()).toBe("New Module");
    await register.setProps({ recordCount: undefined, description: undefined, framed: true });
    expect(register.get("section").classes()).toContain("emhare-panel");
    expect(register.get("header").classes()).toContain("border-emhare-border");
    expect(register.text()).toContain("Register rows");
    expect(register.text()).not.toContain("Approved and draft Modules");
  });

  it("renders the styled authentication state with a clear action", () => {
    const panel = mount(EmhareAuthPanel, {
      props: { title: "You’re signed out", description: "Return to your workspace." },
      slots: { default: "<button>Sign in</button>" },
      global: { stubs },
    });
    expect(panel.get("h1").text()).toBe("You’re signed out");
    expect(panel.get("section").attributes("aria-labelledby")).toBe("auth-panel-title");
    expect(panel.get("button").text()).toBe("Sign in");
  });

  it("keeps form fields and retry controls visible inside shared panels", async () => {
    const form = mount(EmhareFormSection, {
      props: { title: "Student details", icon: "i-lucide-id-card", description: "Registry record" },
      slots: { default: "<label>Student number <input /></label>" },
      global: { stubs },
    });
    expect(form.get("h2").text()).toBe("Student details");
    expect(form.get("label").text()).toBe("Student number");
    expect(form.get("[data-icon]").attributes("data-icon")).toBe("i-lucide-id-card");
    await form.setProps({ icon: undefined, description: undefined });
    expect(form.find("[data-icon]").exists()).toBe(false);

    vi.stubGlobal("computed", computed);
    const feedback = mount(EmhareFeedbackState, {
      props: { state: "error", title: "Register unavailable", description: "Try refreshing." },
      slots: { default: "<button>Try again</button>" },
      global: { stubs },
    });
    expect(feedback.text()).toContain("Register unavailable");
    expect(feedback.get("button").text()).toBe("Try again");
    await feedback.setProps({ state: "loading", description: undefined });
    expect(feedback.get("[data-icon]").classes()).toContain("animate-spin");
  });
});
