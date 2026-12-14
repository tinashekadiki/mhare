// Author: Tinashe K
import { mount } from "@vue/test-utils";
import { computed } from "vue";
import { afterEach, describe, expect, it, vi } from "vitest";
import EmhareKpiCard from "../../components/display/EmhareKpiCard.vue";
import EmharePageHeader from "../../components/shell/EmharePageHeader.vue";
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
    expect(navigation.get("nav a").text()).toBe("Applications");
    expect(navigation.get("nav").text()).toContain("APP-2026-001");
    expect(navigation.get("button").text()).toBe("Return to applications");
  });
});
