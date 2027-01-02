// Author: Tinashe K

import { flushPromises, mount, shallowMount } from "@vue/test-utils";
import { computed, defineComponent, onMounted, ref } from "vue";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import EmhareAuthPanel from "../../components/shell/EmhareAuthPanel.vue";

const recordAuthenticatedRead = vi.fn();
const home = vi.fn();
const item = vi.fn();
const loadUser = vi.fn();
const syncCoreUser = vi.fn();
const requireUser = vi.fn();
const login = vi.fn();
const navigateTo = vi.fn();

const publicItem = {
  publicationId: "publication-1",
  itemId: "item-1",
  versionId: "version-1",
  kind: "EVENT",
  slug: "open-day",
  title: "University Open Day",
  summary: "Meet the university community.",
  schemaVersion: 1,
  structuredContent: [{ type: "PARAGRAPH", text: "Applicants are welcome." }],
  heroMediaAssetId: "asset-1",
  publishFrom: "2026-08-17T08:00:00Z",
  pinned: false,
  featured: false,
  event: {
    startsAt: "2026-09-12T07:00:00Z",
    endsAt: "2026-09-12T13:00:00Z",
    timezone: "Africa/Harare",
    attendanceMode: "IN_PERSON",
    venueName: "Great Hall",
  },
};

vi.stubGlobal("computed", computed);
vi.stubGlobal("ref", ref);
vi.stubGlobal("onMounted", onMounted);
vi.stubGlobal("definePageMeta", vi.fn());
vi.stubGlobal("useRoute", () => ({ params: { slug: "open-day" }, query: {} }));
vi.stubGlobal("portalDestinationUrl", (kind: string) => `/${kind}`);
vi.stubGlobal("navigateTo", navigateTo);
vi.stubGlobal("sanitizePortalReturnPath", (value: string) => value);
vi.stubGlobal("inferPortalKind", () => "student");
vi.stubGlobal(
  "createError",
  (details: { statusMessage: string }) => new Error(details.statusMessage),
);
vi.stubGlobal("useEmhareAuth", () => ({ loadUser, syncCoreUser, login, requireUser }));
vi.stubGlobal("usePublicCommunications", () => ({
  home,
  item,
  recordAuthenticatedRead,
  calendarUrl: (slug: string) => `/events/${slug}/calendar.ics`,
  mediaUrl: (assetId: string) => `/media/${assetId}`,
}));
vi.stubGlobal("useAsyncData", async (_key: string, handler: () => Promise<unknown>) => {
  try {
    return { data: ref(await handler()), pending: ref(false), error: ref(null), refresh: vi.fn() };
  } catch (error) {
    return { data: ref(null), pending: ref(false), error: ref(error), refresh: vi.fn() };
  }
});

const commonStubs = {
  EmhareGatewayMasthead: true,
  EmharePublicGatewayFooter: {
    template: '<footer data-testid="institutional-public-footer">Institutional footer</footer>',
  },
  EmharePublicGatewaySlider: true,
  EmhareStructuredContent: { props: ["blocks"], template: "<div>Structured content</div>" },
  EmharePortalDestinationCard: true,
  EmharePublicContentCard: true,
  EmharePublicEventCard: true,
  UAlert: true,
  UButton: true,
  USkeleton: true,
  UIcon: true,
  NuxtLink: { props: ["to"], template: '<a :href="to"><slot /></a>' },
};

async function mountAsync(component: object, props: Record<string, unknown> = {}) {
  const Host = defineComponent({
    components: { Target: component },
    setup: () => ({ props }),
    template: '<Suspense><Target v-bind="props" /></Suspense>',
  });
  const wrapper = mount(Host, { global: { stubs: commonStubs } });
  await flushPromises();
  return wrapper;
}

describe("public content pages", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    home.mockResolvedValue({
      urgentNotices: [],
      importantLinks: [],
      featuredCampaign: null,
      upcomingEvents: [publicItem],
      latestNews: [],
    });
    item.mockResolvedValue(publicItem);
    recordAuthenticatedRead.mockResolvedValue(undefined);
    loadUser.mockResolvedValue(null);
    syncCoreUser.mockResolvedValue(undefined);
    login.mockResolvedValue(undefined);
    navigateTo.mockResolvedValue(undefined);
    localStorage.clear();
  });

  it("renders the public home and event detail while recording only authenticated reads", async () => {
    const PublicHome = (await import("../../../../apps/student-portal/pages/index.vue")).default;
    const homeWrapper = await mountAsync(PublicHome);
    expect(home).toHaveBeenCalled();
    expect(homeWrapper.text()).toContain("Your UZ journey starts here");
    expect(homeWrapper.find('[data-testid="institutional-public-footer"]').exists()).toBe(false);

    const PublicDetail = (
      await import("../../components/domain/communications/EmharePublicContentDetail.vue")
    ).default;
    const detailWrapper = await mountAsync(PublicDetail, {
      slug: "open-day",
      allowedKinds: ["EVENT"],
    });
    expect(item).toHaveBeenCalledWith("open-day");
    expect(detailWrapper.text()).toContain("University Open Day");
    expect(detailWrapper.text()).toContain("Download calendar event");
    expect(detailWrapper.find('[data-testid="institutional-public-footer"]').exists()).toBe(false);
    expect(recordAuthenticatedRead).toHaveBeenCalledWith("publication-1");
  });

  it("keeps important links and featured media inside a mounted public portal", async () => {
    vi.stubEnv("VITE_EMHARE_MOUNT_PATH", "/mhare");
    try {
      const kinds = ["NEWS", "EVENT", "CAMPAIGN", "NOTICE", "LINK"];
      const importantLinks = kinds.map((kind) => ({
        ...publicItem,
        kind,
        slug: kind.toLowerCase(),
        publicationId: kind,
        externalUrl: kind === "LINK" ? "https://library.example.org/" : null,
      }));
      home.mockResolvedValue({
        urgentNotices: [],
        latestNews: [],
        upcomingEvents: [],
        importantLinks,
        featuredCampaign: { ...publicItem, mediaUrl: "/api/communications/public/media/photo" },
      });
      const PublicHome = (await import("../../../../apps/student-portal/pages/index.vue")).default;
      const wrapper = await mountAsync(PublicHome);
      for (const href of [
        "/mhare/news/news",
        "/mhare/events/event",
        "/mhare/campaigns/campaign",
        "/mhare/notices/notice",
        "https://library.example.org/",
      ]) {
        expect(wrapper.find(`a[href="${href}"]`).exists()).toBe(true);
      }
    } finally {
      vi.unstubAllEnvs();
    }
  });

  it("wires each canonical slug page to its public detail component", async () => {
    for (const path of [
      "../../../../apps/student-portal/pages/news/[slug].vue",
      "../../../../apps/student-portal/pages/notices/[slug].vue",
      "../../../../apps/student-portal/pages/events/[slug].vue",
      "../../../../apps/student-portal/pages/campaigns/[slug].vue",
    ]) {
      const Page = (await import(/* @vite-ignore */ path)).default;
      const wrapper = shallowMount(Page, {
        global: { stubs: { EmharePublicContentDetail: true } },
      });
      expect(wrapper.findComponent({ name: "EmharePublicContentDetail" }).exists()).toBe(true);
    }
  });

  it("renders unavailable and minimal content without event or media assumptions", async () => {
    const PublicDetail = (
      await import("../../components/domain/communications/EmharePublicContentDetail.vue")
    ).default;
    item.mockRejectedValueOnce(new Error("expired"));
    const unavailable = await mountAsync(PublicDetail, {
      slug: "expired-item",
      allowedKinds: ["NOTICE"],
    });
    expect(unavailable.text()).toContain("Return to eMhare");

    item.mockResolvedValueOnce({
      ...publicItem,
      kind: "NOTICE",
      event: undefined,
      heroMediaAssetId: undefined,
    });
    recordAuthenticatedRead.mockRejectedValueOnce(new Error("anonymous"));
    const minimal = await mountAsync(PublicDetail, {
      slug: "simple-notice",
      allowedKinds: ["NOTICE"],
    });
    expect(minimal.text()).toContain("University Open Day");
    expect(minimal.text()).not.toContain("Download calendar event");
  });
});

describe("authentication redirect page", () => {
  it("continues an existing session to the stored safe path", async () => {
    localStorage.setItem("emhare:returnTo", "/student/records");
    requireUser.mockResolvedValue(true);
    const RedirectPage = (await import("../../pages/auth/redirect.vue")).default;
    mount(RedirectPage, { global: { stubs: commonStubs } });
    await flushPromises();
    expect(requireUser).toHaveBeenCalledWith("/student/records");
    expect(navigateTo).toHaveBeenCalledWith("/student/records", { replace: true, external: false });
  });

  it("lets the session guard handle sign-in when there is no reusable session", async () => {
    localStorage.clear();
    requireUser.mockResolvedValue(false);
    const RedirectPage = (await import("../../pages/auth/redirect.vue")).default;
    mount(RedirectPage, { global: { stubs: commonStubs } });
    await flushPromises();
    expect(requireUser).toHaveBeenCalledWith("/");
    expect(login).not.toHaveBeenCalled();
  });
});

describe("mounted sign-in returns", () => {
  afterEach(() => vi.unstubAllEnvs());
  it.each(["student", "applicant"])(
    "returns the %s callback to its validated public path",
    async (portal) => {
      vi.stubEnv("VITE_EMHARE_MOUNT_PATH", "/mhare");
      const target = "/mhare/" + portal + "/records";
      const handleCallback = vi.fn().mockResolvedValue(target);
      vi.stubGlobal("useEmhareAuth", () => ({ handleCallback }));
      try {
        const page =
          portal === "applicant"
            ? (await import("../../../../apps/applicant-portal/pages/auth/callback.vue")).default
            : (await import("../../pages/auth/callback.vue")).default;
        await mountAsync(page);
        expect(handleCallback).toHaveBeenCalledOnce();
        expect(navigateTo).toHaveBeenCalledWith(target, { replace: true, external: true });
      } finally {
        vi.stubGlobal("useEmhareAuth", () => ({ loadUser, syncCoreUser, login, requireUser }));
      }
    },
  );

  it("returns an expired verification tab to applicant home without consuming the sign-in", async () => {
    const handleCallback = vi.fn();
    vi.stubGlobal("useEmhareAuth", () => ({ handleCallback }));
    vi.stubGlobal("useRoute", () => ({
      query: { error: "temporarily_unavailable", error_description: "authentication_expired" },
    }));
    try {
      const page = (await import("../../../../apps/applicant-portal/pages/auth/callback.vue"))
        .default;
      await mountAsync(page);
      expect(handleCallback).not.toHaveBeenCalled();
      expect(navigateTo).toHaveBeenLastCalledWith("/", { replace: true });
    } finally {
      vi.stubGlobal("useEmhareAuth", () => ({ loadUser, syncCoreUser, login, requireUser }));
      vi.stubGlobal("useRoute", () => ({ query: {} }));
    }
  });

  it.each([true, false])(
    "resumes an applicant sign-in with existing session %s",
    async (existing) => {
      vi.stubEnv("VITE_EMHARE_MOUNT_PATH", "/mhare");
      vi.clearAllMocks();
      const target = "/mhare/applicant/applications/42";
      const query = existing ? {} : { returnTo: target };
      vi.stubGlobal("useRoute", () => ({ query }));
      localStorage.setItem("emhare:returnTo", target);
      requireUser.mockResolvedValue(existing);
      const page = (await import("../../../../apps/applicant-portal/pages/auth/redirect.vue"))
        .default;
      const wrapper = mount(page, { global: { stubs: commonStubs } });
      await flushPromises();
      if (existing)
        expect(navigateTo).toHaveBeenCalledWith(target, { replace: true, external: true });
      else expect(navigateTo).not.toHaveBeenCalled();
      expect(requireUser).toHaveBeenCalledWith(target);
      wrapper.unmount();
    },
  );
});

describe("signed-out page", () => {
  it.each([undefined, "/mhare/staff/operations/core"])(
    "waits for deliberate sign-in before passing the return path %s",
    async (returnTo) => {
      vi.clearAllMocks();
      vi.stubGlobal("useRoute", () => ({ query: { returnTo } }));
      const SignedOutPage = (await import("../../pages/auth/signed-out.vue")).default;
      const wrapper = mount(SignedOutPage, {
        global: {
          stubs: {
            EmhareAuthPanel,
            UIcon: true,
            UButton: { template: "<button><slot /></button>" },
          },
        },
      });
      expect(wrapper.text()).toContain("You’re signed out");
      expect(login).not.toHaveBeenCalled();
      await wrapper.get("button").trigger("click");
      expect(login).toHaveBeenCalledWith(returnTo ?? "/");
      wrapper.unmount();
    },
  );
});
