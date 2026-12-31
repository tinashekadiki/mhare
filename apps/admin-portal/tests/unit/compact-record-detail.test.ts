// Author: Tinashe K
import { flushPromises, mount } from "@vue/test-utils";
import { computed, defineComponent, h, ref, Suspense, watch } from "vue";
import { beforeEach, describe, expect, it, vi } from "vitest";
import Page from "../../pages/operations/records/[kind]/[recordId].vue";
import Layout from "../../../../packages/portal-shell/components/domain/EmhareCompactRecordDetail.vue";
import History from "../../../../packages/portal-shell/components/domain/EmhareRecordAuditHistory.vue";

const article = {
  item: {
    itemId: "item",
    title: "Example article",
    kind: "NEWS",
    slug: "example",
    summary: "Example summary",
    workflowStatus: "APPROVED",
    versionNumber: 1,
    publicationStatus: "LIVE",
    publicationId: "publication",
    expectedVersion: 4,
  },
  categoryId: "category",
  structuredContent: [],
  heroMediaAssetId: "cover",
  event: {
    startsAt: "2026-12-10T10:00:00Z",
    endsAt: "2026-12-10T11:00:00Z",
    attendanceMode: "IN_PERSON",
    venueName: "Hall",
    address: "Campus",
  },
};
const programme = {
  name: "Example programme",
  code: "EX",
  status: "ACTIVE",
  awardName: "Example award",
  owningAcademicUnitName: "College",
  programmeLevelName: "Undergraduate",
  programmeTypeName: "Degree",
  minimumDurationPeriods: 6,
  maximumDurationPeriods: 8,
};
const academicModule = {
  name: "Example Module",
  code: "MOD",
  status: "DRAFT",
  description: "Laboratory Module",
  owningAcademicUnitName: "College",
  creditValue: 15,
  academicLevel: 1,
};
const fixtureAudit = {
  createdAt: "2026-12-10T10:00:00Z",
  createdBy: "author",
  updatedAt: "2026-12-10T11:00:00Z",
  updatedBy: null,
  entries: [
    {
      occurredAt: "2026-12-10T11:00:00Z",
      actor: "checker",
      action: "PUBLICATION_REINSTATED",
      reason: "Approved for public view",
      changes: [{ field: "Status", previous: null, current: "Live" }],
    },
  ],
};
const request = vi.fn();
const confirmAction = vi.fn();
const showError = vi.fn();
const navigateTo = vi.fn();
let route = { params: { kind: "communications", recordId: "item" }, query: {} as { tab?: string } };
let allowed = true;
let permissions: string[] | null = null;
let selected: unknown = article;

const Button = defineComponent({
  props: ["label", "to", "href"],
  template: '<a v-if="to || href">{{label}}</a><button v-else>{{label}}</button>',
});
const Panel = { template: '<div><slot name="header"/><slot name="body"/></div>' };
const Tabs = defineComponent({
  props: ["modelValue"],
  emits: ["update:modelValue"],
  template:
    '<div><button @click="$emit(\'update:modelValue\', \'audit\')">Audit</button><slot name="content" :item="{value:modelValue}"/></div>',
});
const stubs = {
  UDashboardPanel: Panel,
  UDashboardNavbar: true,
  UDashboardSidebarCollapse: true,
  UButton: Button,
  UAlert: { props: ["title", "description"], template: "<div>{{title}} {{description}}</div>" },
  UTabs: Tabs,
  EmhareCompactRecordDetail: Layout,
  EmhareRecordAuditHistory: History,
  EmhareStatusPill: { props: ["label"], template: "<span>{{label}}</span>" },
  EmhareStructuredContent: true,
};

async function open() {
  const wrapper = mount(defineComponent({ setup: () => () => h(Suspense, () => h(Page)) }), {
    global: { stubs },
  });
  await flushPromises();
  return wrapper;
}

beforeEach(() => {
  vi.resetAllMocks();
  allowed = true;
  permissions = null;
  selected = article;
  route = { params: { kind: "communications", recordId: "item" }, query: {} };
  vi.stubGlobal("definePageMeta", vi.fn());
  vi.stubGlobal("computed", computed);
  vi.stubGlobal("ref", ref);
  vi.stubGlobal("watch", watch);
  vi.stubGlobal("useState", () => ref());
  vi.stubGlobal("useRoute", () => route);
  vi.stubGlobal("useEmhareApi", () => ({ request, errorMessage: (error: Error) => error.message }));
  vi.stubGlobal("useEmhareAuth", () => ({
    hasPermission: (code: string) =>
      allowed && (permissions === null || permissions.includes(code)),
  }));
  vi.stubGlobal("useToast", () => ({ add: vi.fn() }));
  vi.stubGlobal("usePublicCommunications", () => ({ mediaUrl: (key: string) => "/media/" + key }));
  vi.stubGlobal("useEmhareConfirm", () => ({ confirmAction, showError }));
  vi.stubGlobal("useProgrammeStudyPeriod", () => ({ durationLabel: () => "3–4 years" }));
  vi.stubGlobal("navigateTo", navigateTo);
  vi.stubGlobal("useAsyncData", async (_key: unknown, handler: () => Promise<unknown>) => {
    try {
      return {
        data: ref(await handler()),
        pending: ref(false),
        error: ref(null),
        refresh: vi.fn(),
      };
    } catch (error) {
      return { data: ref(null), pending: ref(false), error: ref(error), refresh: vi.fn() };
    }
  });
  request.mockImplementation(async (url: string) => {
    if (url.endsWith("/audit")) return fixtureAudit;
    if (url.includes("/lookups/categories?"))
      return { items: [{ id: "category", name: "General" }] };
    return selected;
  });
  confirmAction.mockResolvedValue(true);
});

describe("Compact admin record details", () => {
  it.each(["cover", null])(
    "previews approved service card artwork with cover %s",
    async (heroMediaAssetId) => {
      selected = {
        ...article,
        item: { ...article.item, kind: "SERVICE_CARD" },
        heroMediaAssetId,
        externalUrl: "/mhare/applicant",
        event: null,
        structuredContent: [
          {
            type: "SERVICE_CARD",
            image: "student-laptop",
            style: "navy",
            label: "APPLY",
            caption: "at UZ",
          },
        ],
      };
      const page = await open();
      expect(page.text()).toContain("Create correction");
      expect(page.text()).toContain("/mhare/applicant");
      expect(page.get(".badge").text()).toContain("APPLY");
      expect(page.get(".photo > img").attributes("src")).toContain(
        heroMediaAssetId ? "/media/cover" : "/images/gateway/student-laptop.webp",
      );
      expect(page.text()).not.toContain("View public page");
    },
  );
  it("renders article facts with a clear publication link and governed correction action", async () => {
    const page = await open();
    expect(page.text()).toContain("General");
    expect(page.text()).toContain("View public page");
    expect(page.text()).toContain("Publication and review actions");
    expect(page.text()).toContain("Hall");
    expect(page.text()).not.toContain("Delete draft");
    await page
      .findAll("button")
      .find((button) => button.text() === "Create correction")!
      .trigger("click");
    expect(request).toHaveBeenCalledWith("/api/communications/editorial/items/item/corrections", {
      method: "POST",
    });
    expect(navigateTo).toHaveBeenCalledWith({
      path: "/operations/communications",
      query: { edit: "item" },
    });
  });

  it("shows publication windows and applies the current user's available actions", async () => {
    selected = {
      ...article,
      heroMediaAssetId: null,
      categoryId: null,
      item: {
        ...article.item,
        publicationStatus: "WITHDRAWN",
        publicationStartsAt: "2026-12-09T10:00:00Z",
        publicationEndsAt: "2026-12-10T10:00:00Z",
      },
      event: {
        ...article.event,
        venueName: null,
        address: null,
        onlineUrl: "https://example.test",
      },
    };
    permissions = ["COMMUNICATIONS_READ"];
    const page = await open();
    expect(page.text()).toContain("Withdrawn".toUpperCase());
    expect(page.text()).toContain("https://example.test");
    expect(page.text()).not.toContain("Publication and review actions");
    expect(page.text()).not.toContain("View public page");
    expect(page.text()).not.toContain("Create correction");
    permissions.push("COMMUNICATIONS_PUBLISH");
    expect((await open()).text()).toContain("Publication and review actions");
    permissions.push("COMMUNICATIONS_AUTHOR");
    const publisher = await open();
    const correction = publisher
      .findAll("button")
      .find((button) => button.text() === "Create correction")!;
    confirmAction.mockResolvedValueOnce(false);
    await correction.trigger("click");
    request.mockRejectedValueOnce(new Error("Another correction exists"));
    await correction.trigger("click");
    await flushPromises();
    expect(showError).toHaveBeenCalledWith(
      "Correction could not be created",
      "Another correction exists",
    );
  });

  it("loads additional audit pages on demand and allows returning to the latest entries", async () => {
    route.query.tab = "audit";
    const normal = request.getMockImplementation()!;
    request.mockImplementation(async (url: string) => {
      if (url.endsWith("/audit")) return { ...fixtureAudit, nextCursor: "25,0,0" };
      if (url.endsWith("/audit?auditCursor=25%2C0%2C0"))
        return {
          ...fixtureAudit,
          entries: [{ ...fixtureAudit.entries[0], reason: "Earlier event" }],
        };
      return normal(url);
    });
    const page = await open();
    expect(page.text()).not.toContain("Earlier event");
    const click = async (name: string) => {
      await page
        .findAll("button")
        .find((button) => button.text() === name)!
        .trigger("click");
      await flushPromises();
    };
    await click("Older revisions");
    expect(page.text()).toContain("Earlier event");
    expect(page.text()).not.toContain("Approved for public view");
    await click("Newer revisions");
    expect(page.text()).toContain("Approved for public view");
    request.mockRejectedValueOnce(new Error("offline"));
    await click("Older revisions");
    expect(page.text()).toContain("Could not load audit history");
  });

  it("discards a delayed audit page when record details change", async () => {
    let finish!: (value: { history: typeof fixtureAudit }) => void;
    const fetch = vi.fn(
      () =>
        new Promise<{ history: typeof fixtureAudit }>((resolve) => {
          finish = resolve;
        }),
    );
    const page = mount(History, {
      props: { history: { ...fixtureAudit, nextCursor: "25" }, loadPage: fetch },
      global: { stubs: { UButton: Button } },
    });
    await page.findAll("button")[1]!.trigger("click");
    await page.setProps({ history: { ...fixtureAudit, entries: [] } });
    finish({ history: fixtureAudit });
    await flushPromises();
    expect(page.text()).not.toContain("Approved for public view");
    expect(page.text()).toContain("No revision entries");
  });

  it("retains the current audit page when the next response has no history", async () => {
    const loadPage = vi.fn().mockResolvedValue(null);
    const page = mount(History, {
      props: { history: { ...fixtureAudit, nextCursor: "25" }, loadPage },
      global: { stubs: { UButton: Button } },
    });
    await page.findAll("button")[1]!.trigger("click");
    await flushPromises();
    expect(page.text()).toContain("Could not load audit history");
    expect(page.text()).toContain("Approved for public view");
    expect(page.text()).toContain("Page 1");
  });
  it("ignores a rejected audit request when the operator has changed records", async () => {
    const pending = Promise.withResolvers<null>();
    const page = mount(History, {
      props: { history: { ...fixtureAudit, nextCursor: "25" }, loadPage: () => pending.promise },
      global: { stubs: { UButton: Button } },
    });
    await page.findAll("button")[1]!.trigger("click");
    await page.setProps({ history: { ...fixtureAudit, entries: [] } });
    pending.reject(Error("Old record unavailable"));
    await flushPromises();
    expect(page.text()).not.toContain("Could not load audit history");
    expect(page.text()).toContain("No revision entries");
  });

  it("shows history only on the Audit tab and bookmarks the tab selection", async () => {
    route.query.tab = "audit";
    const page = await open();
    expect(page.text()).toContain("Audit history");
    expect(page.text()).toContain("Publication reinstated");
    expect(page.text()).toContain("Approved for public view");
    expect(page.text()).toContain("Actor not recorded");
    expect(page.text()).not.toContain("Record information");
    await page
      .findAll("button")
      .find((button) => button.text() === "Audit")!
      .trigger("click");
    expect(navigateTo).toHaveBeenCalledWith({ query: { tab: "audit" } }, { replace: true });
  });

  it("confirms a version-checked draft deletion and reports a failed request", async () => {
    selected = {
      ...article,
      item: {
        ...article.item,
        kind: "LINK",
        workflowStatus: "DRAFT",
        publicationId: null,
        publicationStatus: null,
      },
      externalUrl: "https://www.uz.ac.zw/",
    };
    const page = await open();
    expect(page.text()).toContain("https://www.uz.ac.zw/");
    const remove = page.findAll("button").find((button) => button.text() === "Delete draft")!;
    confirmAction.mockResolvedValueOnce(false);
    await remove.trigger("click");
    expect(request).not.toHaveBeenCalledWith(
      expect.any(String),
      expect.objectContaining({ method: "DELETE" }),
    );
    request.mockRejectedValueOnce(new Error("Draft changed"));
    await remove.trigger("click");
    await flushPromises();
    expect(showError).toHaveBeenCalledWith("Draft could not be deleted", "Draft changed");
    await remove.trigger("click");
    await flushPromises();
    expect(request).toHaveBeenCalledWith("/api/communications/editorial/items/item", {
      method: "DELETE",
      body: { expectedVersion: 4 },
    });
    expect(navigateTo).toHaveBeenCalledWith("/operations/communications");
  });

  it.each([
    ["programmes", programme, "3–4 years"],
    ["modules", academicModule, "Laboratory Module"],
  ])(
    "renders domain-specific fields for %s and links to its existing editor",
    async (kind, record, value) => {
      route.params.kind = kind;
      selected = record;
      const page = await open();
      expect(page.text()).toContain(value);
      expect(page.text()).toContain("Edit");
      expect(page.text()).not.toContain("Delete draft");
      expect(request).not.toHaveBeenCalledWith(expect.stringContaining("/audit"));
    },
  );

  it("still displays an unpublished item and generic audit entry without optional fields", async () => {
    selected = {
      ...article,
      event: null,
      heroMediaAssetId: null,
      item: {
        ...article.item,
        kind: "NOTICE",
        workflowStatus: "REJECTED",
        publicationStatus: null,
        publicationId: null,
      },
    };
    expect((await open()).text()).toContain("Unpublished");
    route.query.tab = "audit";
    request.mockImplementation(async (url: string) => {
      if (url.endsWith("/audit"))
        return {
          ...fixtureAudit,
          createdBy: null,
          updatedBy: "user",
          entries: [
            {
              occurredAt: fixtureAudit.updatedAt,
              actor: null,
              action: "Article version updated",
              reason: null,
              changes: [],
            },
          ],
        };
      if (url.includes("/lookups/categories?")) return { items: [] };
      return selected;
    });
    expect((await open()).text()).toContain("Article version updated");
    request.mockImplementation(async (url: string) =>
      url.endsWith("/audit")
        ? null
        : url.includes("/lookups/categories?")
          ? { items: [] }
          : selected,
    );
    const missing = await open();
    expect(missing.text()).toContain("Audit history unavailable");
    await missing
      .findAll("button")
      .find((button) => button.text() === "Try again")!
      .trigger("click");
  });

  it("handles unknown and unauthorized records without fetching their data", async () => {
    route.params.kind = "unsupported";
    expect((await open()).text()).toContain("Record unavailable");
    expect(request).not.toHaveBeenCalled();
    route.params.kind = "communications";
    allowed = false;
    expect((await open()).text()).toContain("Record unavailable");
    expect(request).not.toHaveBeenCalled();
  });

  it("shows endpoint errors and empty audit histories without replacing the record details", async () => {
    request.mockRejectedValueOnce(new Error("Item missing"));
    const missingRecord = await open();
    expect(missingRecord.text()).toContain("Item missing");
    await missingRecord
      .findAll("button")
      .find((button) => button.text() === "Try again")!
      .trigger("click");
    route.query.tab = "audit";
    request.mockImplementation(async (url: string) =>
      url.endsWith("/audit")
        ? { ...fixtureAudit, entries: [] }
        : url.includes("/lookups/categories?")
          ? []
          : article,
    );
    expect((await open()).text()).toContain("No revision entries");
    request.mockImplementation(async (url: string) => {
      if (url.endsWith("/audit")) throw new Error("History temporarily unavailable");
      return url.includes("/lookups/categories?") ? { items: [] } : article;
    });
    expect((await open()).text()).toContain("History temporarily unavailable");
  });
});
