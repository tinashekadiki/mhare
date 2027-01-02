// Author: Tinashe K

import { flushPromises, mount } from "@vue/test-utils";
import { computed, ref } from "vue";
import { beforeEach, describe, expect, it, vi } from "vitest";

const loadUser = vi.fn();
const logout = vi.fn();
vi.stubGlobal("useEmhareAuth", () => ({ loadUser, logout }));
const refresh = vi.fn();
const homePayload = {
  urgentNotices: [
    {
      publicationId: "notice-publication",
      itemId: "notice-item",
      versionId: "notice-version",
      kind: "NOTICE",
      slug: "registration-deadline",
      title: "Registration deadline",
      summary: "Complete registration on time.",
      schemaVersion: 1,
      structuredContent: [],
      publishFrom: "2026-08-17T08:00:00Z",
      pinned: true,
      featured: false,
    },
  ],
  serviceCards: ["Registration", "Examinations", "Applications", "Graduation"].map(
    (title, index) => ({
      publicationId: "card-" + index,
      title,
      summary: "Learn about " + title,
      kind: "SERVICE_CARD",
      externalUrl:
        "https://www.uz.ac.zw/index.php/current-students/student-records/" +
        ["registration", "examinations", "applications", "graduations"][index],
      mediaUrl: index === 0 ? "/api/communications/public/media/cover" : null,
      structuredContent: [
        {
          type: "SERVICE_CARD",
          image: "library-learning",
          style: ["navy", "ribbon", "gold", "ribbon"][index],
          label: ["REGISTER", "Examinations", "APPLY", "Graduation"][index],
          caption: ["at UZ", "", "to UZ", ""][index],
        },
      ],
    }),
  ),
  importantLinks: [
    {
      publicationId: "link-publication",
      itemId: "link-item",
      versionId: "link-version",
      kind: "LINK",
      slug: "library",
      title: "University library",
      summary: "Open the library.",
      externalUrl: "https://library.uz.ac.zw",
      schemaVersion: 1,
      structuredContent: [],
      publishFrom: "2026-08-17T08:00:00Z",
      pinned: false,
      featured: false,
    },
  ],
  featuredCampaign: {
    publicationId: "campaign-publication",
    itemId: "campaign-item",
    versionId: "campaign-version",
    kind: "CAMPAIGN",
    slug: "orientation",
    title: "New student orientation",
    summary: "Prepare for the academic year.",
    schemaVersion: 1,
    structuredContent: [],
    publishFrom: "2026-08-17T08:00:00Z",
    pinned: false,
    featured: true,
  },
  upcomingEvents: [],
  latestNews: [
    {
      publicationId: "news-publication",
      itemId: "news-item",
      versionId: "news-version",
      kind: "NEWS",
      slug: "research-week",
      title: "Research week opens",
      summary: "Public scholarship and discovery.",
      schemaVersion: 1,
      structuredContent: [],
      publishFrom: "2026-08-17T08:00:00Z",
      pinned: false,
      featured: false,
    },
  ],
};
const feedError = ref<Error | null>(null);
const loadingPublicHome = ref(false);
const publicHome = ref<Record<string, any> | null>(homePayload);

vi.stubGlobal("computed", computed);
vi.stubGlobal("definePageMeta", vi.fn());

vi.stubGlobal("usePublicCommunications", () => ({ home: vi.fn() }));
vi.stubGlobal("useAsyncData", async () => ({
  data: publicHome,
  pending: loadingPublicHome,
  error: feedError,
  refresh,
}));

vi.stubGlobal("ref", ref);
async function renderHome() {
  const PublicGateway = (await import("../../pages/index.vue")).default;
  const wrapper = mount(
    { components: { PublicGateway }, template: "<Suspense><PublicGateway /></Suspense>" },
    { global: { stubs: { UIcon: true } } },
  );
  await flushPromises();
  return wrapper;
}
describe("public gateway", () => {
  beforeEach(() => {
    loadUser.mockResolvedValue(null);
    publicHome.value = homePayload;
    loadingPublicHome.value = false;
    feedError.value = null;
  });
  it("ignores stale session checks and unrelated browser storage changes", async () => {
    let finish!: (user: object) => void;
    loadUser.mockReturnValueOnce(
      new Promise((resolve) => {
        finish = resolve;
      }),
    );
    const page = await renderHome();
    try {
      loadUser.mockClear();
      window.dispatchEvent(new StorageEvent("storage", { key: "unrelated" }));
      expect(loadUser).not.toHaveBeenCalled();
      window.dispatchEvent(new StorageEvent("storage", { key: "oidc.user:test:emhare-web" }));
      await flushPromises();
      finish({ expires_at: 100 });
      await flushPromises();
      expect(loadUser).toHaveBeenCalledOnce();
      expect(page.get("header .login").text()).toBe("Login");
    } finally {
      page.unmount();
    }
  });
  it("offers Logout for a restored session and restores Login on expiry", async () => {
    vi.useFakeTimers({ toFake: ["setTimeout", "clearTimeout"] });
    loadUser.mockImplementationOnce(async () => {
      return { expires_at: Math.floor(Date.now() / 1000) + 2 };
    });
    const page = await renderHome();
    try {
      expect(page.get("header .login").text()).toBe("Logout");
      expect(page.find("#gateway-login").exists()).toBe(false);
      await page.get("header .login").trigger("click");
      expect(logout).toHaveBeenCalledTimes(1);
      loadUser.mockImplementationOnce(async () => {
        return null;
      });
      await vi.advanceTimersByTimeAsync(2500);
      expect(page.get("header .login").text()).toBe("Login");
      loadUser.mockRejectedValueOnce(new Error("Session unavailable"));
      window.dispatchEvent(new Event("focus"));
      await flushPromises();
      expect(page.get("header .login").text()).toBe("Login");
    } finally {
      page.unmount();
      vi.useRealTimers();
    }
  });
  it("provides a single header and three direct portal links", async () => {
    const page = await renderHome();
    expect(
      page
        .get("header")
        .findAll("img")
        .map((image) => image.attributes("alt")),
    ).toEqual(["eMhare", "University of Zimbabwe"]);
    expect(page.findAll("#portal-access a").map((link) => link.attributes("href"))).toEqual([
      "http://localhost:3001/",
      "http://localhost:3002/student#sign-in",
      "http://localhost:3000/#sign-in",
    ]);
    expect(page.get(".announcement a").attributes("href")).toBe("/campaigns/orientation");
    expect(page.get("#notices a").attributes("href")).toBe("/notices/registration-deadline");
    expect(page.get("#news a").attributes("href")).toBe("/news/research-week");
    expect(page.get("footer").text()).toContain("University library");
    expect(page.get("footer a[href='http://localhost:3001/#how-to-apply']").text()).toBe(
      "How to apply",
    );
    expect(page.find("#portal-access [aria-current]").exists()).toBe(false);
    expect(page.findAll("#gateway-login a")).toHaveLength(3);
    expect(page.get(".hero").attributes("style")).toContain("student-laptop.webp");
  });
  it("reflects published cover images, badge changes and withdrawals without static cards", async () => {
    const page = await renderHome();
    expect(page.get(".track .photo > img").attributes("src")).toContain("/media/cover");
    expect(page.get(".track .gold").text()).toContain("APPLY");
    expect(page.get(".track .ribbon").text()).toBe("Examinations");
    publicHome.value = {
      ...homePayload,
      serviceCards: [
        { ...homePayload.serviceCards[1], summary: "New service", externalUrl: "/mhare/applicant" },
      ],
    };
    await flushPromises();
    expect(page.get(".track a").attributes("href")).toBe("/mhare/applicant");
    expect(page.get(".track").text()).toContain("New service");
    expect(page.find(".arrows").exists()).toBe(false);
    publicHome.value = { ...homePayload, serviceCards: [] };
    await flushPromises();
    expect(page.find(".track").exists()).toBe(false);
  });
  it("expands announcements and news and rotates all four service destinations", async () => {
    publicHome.value = {
      ...homePayload,
      urgentNotices: Array.from({ length: 6 }, (_, i) => ({
        ...homePayload.urgentNotices[0],
        publicationId: String(i),
        slug: "demo-" + i,
      })),
      latestNews: Array.from({ length: 6 }, (_, i) => ({
        ...homePayload.latestNews[0],
        publicationId: String(i),
        mediaUrl: i === 0 ? "/media/photo" : null,
      })),
      upcomingEvents: [
        {
          ...homePayload.latestNews[0],
          kind: "EVENT",
          event: { startsAt: "2027-02-02T09:30:00Z", timezone: "Africa/Harare" },
        },
      ],
    };
    const page = await renderHome();
    expect(page.get("#events time").text()).toContain("2027");
    expect(page.get("#news img").attributes("src")).toBe("/media/photo");
    expect(page.get("footer").text()).not.toContain("Sample content");
    for (const [section, initial] of [
      ["#notices", 5],
      ["#news", 3],
    ] as const) {
      const toggle = page.get(section + " button");
      expect(page.findAll(section + " a")).toHaveLength(initial);
      await toggle.trigger("click");
      expect(page.findAll(section + " a")).toHaveLength(6);
      await toggle.trigger("click");
      expect(page.findAll(section + " a")).toHaveLength(initial);
    }
    await page.get('[aria-label="Previous service"]').trigger("click");
    expect(page.get(".track a").attributes("href")).toContain("graduations");
    await page.get('[aria-label="Next service"]').trigger("click");
    expect(page.get(".track a").attributes("href")).toContain("registration");
  });
  it("keeps access during loading, empty and failed feed responses", async () => {
    publicHome.value = {
      urgentNotices: [],
      latestNews: [],
      upcomingEvents: [],
      importantLinks: [],
    };
    loadingPublicHome.value = true;
    const page = await renderHome();
    expect(page.get(".content").attributes("aria-busy")).toBe("true");
    publicHome.value = null;
    loadingPublicHome.value = false;
    await flushPromises();
    expect(page.find("#news,#notices,#events,.announcement").exists()).toBe(false);
    feedError.value = new Error("offline");
    await flushPromises();
    await page.get('[role="status"] button').trigger("click");
    expect(refresh).toHaveBeenCalled();
    expect(page.findAll("#portal-access a")).toHaveLength(3);
  });
  it("resolves all three direct links under the TEST mount and exposes the same login choices", async () => {
    vi.stubEnv("VITE_EMHARE_MOUNT_PATH", "/mhare");
    try {
      const page = await renderHome();
      for (const selector of ["#portal-access", "#gateway-login"]) {
        expect(page.findAll(selector + " a").map((link) => link.attributes("href"))).toEqual([
          "/mhare/applicant",
          "/mhare/student#sign-in",
          "/mhare/staff#sign-in",
        ]);
      }
      expect(page.get(".email").attributes("href")).toBe("/mhare/information/student-email");
    } finally {
      vi.unstubAllEnvs();
    }
  });
  it("provides each information page with a destination and rejects unknown topics", async () => {
    const route = { params: { topic: "terms" } };
    vi.stubGlobal("useRoute", () => route);
    vi.stubGlobal("createError", () => new Error("missing"));
    const component = (await import("../../pages/information/[topic].vue")).default;
    for (const topic of ["terms", "privacy", "student-email"]) {
      route.params.topic = topic;
      const wrapper = mount(component);
      expect(wrapper.get("h1").text()).toBeTruthy();
      expect(wrapper.get("article a").attributes("href")).toMatch(/^https?:\/\//);
    }
    route.params.topic = "missing";
    expect(() => mount(component)).toThrow("missing");
  });
});
