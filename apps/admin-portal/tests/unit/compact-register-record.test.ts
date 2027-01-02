// Author: Tinashe K
import { START_LOCATION } from "vue-router";
import { flushPromises, mount } from "@vue/test-utils";
import { computed, defineComponent, h, ref, Suspense, watch } from "vue";
import { beforeEach, describe, expect, it, vi } from "vitest";
import Page from "../../pages/operations/register-records/[kind]/[recordId].vue";
import { compactRegisters } from "../../utils/compact-registers";
import EvidencePreview from "../../../../packages/portal-shell/components/domain/admissions/EmhareEvidencePreview.vue";
import Layout from "../../../../packages/portal-shell/components/domain/EmhareCompactRecordDetail.vue";

const request = vi.fn();
const showError = vi.fn();
const confirmAction = vi.fn();
const notify = vi.fn();
const navigateTo = vi.fn();
const refresh = vi.fn();
const recordNavigation = ref();
let route: {
  params: { kind: string; recordId: string };
  path: string;
  query: { tab?: string; includeDeleted?: string };
};
let allowed: boolean;
let permissions: string[];
let loading: boolean;
const endpoint = "/api/academic/compact-records/intakes/id";
const details = {
  title: "January intake",
  reference: "JAN",
  facts: [
    { label: "Name", value: "January intake" },
    { label: "Code", value: "JAN" },
    { label: "Status", value: "ACTIVE" },
    { label: "Ends", value: null },
  ],
};
const audit = {
  createdAt: "2026-12-01T08:30:00Z",
  createdBy: "creator",
  updatedAt: "2026-12-01T09:00:00Z",
  updatedBy: "editor",
  entries: [],
};

const stubs = {
  UDashboardPanel: { template: '<div><slot name="header"/><slot name="body"/></div>' },
  UDashboardNavbar: true,
  UDashboardSidebarCollapse: true,
  UButton: {
    props: ["label", "to"],
    template: '<a v-if="to" :href="to">{{ label }}</a><button v-else>{{ label }}</button>',
  },
  EmhareStatusPill: { props: ["label"], template: "<span>{{ label }}</span>" },
  USkeleton: { template: '<div aria-label="Loading record" />' },
  UAlert: { props: ["title"], template: "<p>{{ title }}</p>" },
  EmhareCompactRecordDetail: Layout,
  EmhareEvidencePreview: EvidencePreview,
  EmhareAcademicUnitRecordActions: true,
  EmhareAcademicUnitRelations: {
    props: ["unitId"],
    template: "<div>Related records for {{unitId}}</div>",
  },
  EmhareRecordAuditHistory: {
    props: ["history", "actorNames", "loadPage"],
    template: "<p>History by {{ actorNames[history.createdBy] ?? history.createdBy }}</p>",
  },
  UTabs: defineComponent({
    props: ["modelValue"],
    emits: ["update:modelValue"],
    template: `<div><button @click="$emit('update:modelValue', 'details')">Details</button>
      <button @click="$emit('update:modelValue', 'audit')">Audit</button>
      <slot name="content" :item="{ value: modelValue }" /></div>`,
  }),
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
  route = {
    path: "/operations/register-records/intakes/id",
    params: { kind: "intakes", recordId: "id" },
    query: {},
  };
  allowed = true;
  permissions = [];
  loading = false;
  request.mockResolvedValue({ details, audit });
  vi.stubGlobal("computed", computed);
  vi.stubGlobal("ref", ref);
  vi.stubGlobal("watch", watch);
  recordNavigation.value = undefined;
  vi.stubGlobal("useState", () => recordNavigation);
  vi.stubGlobal("useEmhareConfirm", () => ({ showError, confirmAction }));
  vi.stubGlobal("useToast", () => ({ add: notify }));
  vi.stubGlobal("definePageMeta", vi.fn());
  vi.stubGlobal("useRoute", () => route);
  vi.stubGlobal("useEmhareAuth", () => ({
    hasPermission: (code: string) => permissions.includes(code),
  }));
  vi.stubGlobal("useEmhareApi", () => ({ request, errorMessage: String }));
  vi.stubGlobal("useOperationsAccess", () => ({ canAccessNavigationItem: () => allowed }));
  vi.stubGlobal("navigateTo", navigateTo);
  vi.stubGlobal("useAsyncData", async (_key: unknown, fetchResult: () => Promise<unknown>) => {
    if (loading) return { data: ref(null), pending: ref(true), error: ref(null), refresh };
    try {
      return { data: ref(await fetchResult()), pending: ref(false), error: ref(null), refresh };
    } catch (error) {
      return { data: ref(null), pending: ref(false), error: ref(error), refresh };
    }
  });
});

describe("Compact register details", () => {
  it.each([
    ["platform-users", {}, true, true],
    ["platform-users", { tab: "audit" }, true, true],
    ["platform-users", { includeDeleted: "true" }, true, false],
    ["platform-users", {}, false, false],
    ["countries", {}, true, false],
  ] as const)(
    "routes %s %j to the user editor only when permitted (%s)",
    async (kind, query, permitted, redirect) => {
      route.params.kind = kind;
      route.query = query;
      permissions = permitted ? ["CORE_USER_MANAGE"] : [];
      await open();
      const middleware = vi.mocked(definePageMeta).mock.calls[0]![0]!.middleware;
      if (typeof middleware !== "function") throw new Error("Missing record route guard");
      await middleware({ ...START_LOCATION, ...route }, START_LOCATION, vi.fn());
      if (redirect) {
        expect(navigateTo).toHaveBeenCalledWith({
          path: "/operations/core",
          query: {
            tab: "users",
            recordKind: "platform-users",
            recordId: "id",
            recordAction: "edit",
            recordScope: route.query.tab,
          },
        });
      } else {
        expect(navigateTo).not.toHaveBeenCalled();
      }
    },
  );

  it.each(["ACTIVE", "ARCHIVED"])(
    "checks application type edit access for %s records",
    async (status) => {
      route.params.kind = "application-types";
      permissions = ["ADMISSIONS_SETUP_MANAGE"];
      request.mockResolvedValue({
        details: { ...details, facts: [{ label: "Status", value: status }] },
        audit,
      });
      const wrapper = await open();
      expect(wrapper.findAll("a").some((link) => link.text() === "Edit")).toBe(status === "ACTIVE");
    },
  );
  it("shows related records only under current academic unit details", async () => {
    route.params.kind = "academic-units";
    expect((await open()).text()).toContain("Related records for id");
    route.query.tab = "audit";
    expect((await open()).text()).not.toContain("Related records for id");
  });
  it.each([
    ["academic-units", "/operations/academic-structure?status=deleted", undefined],
    [
      "curriculum-modules",
      "/operations/curriculum?status=deleted&programmeId=programme&versionId=version",
      undefined,
    ],
    ["curriculum-modules", "/operations/curriculum?status=deleted&programmeId=&versionId=", null],
    ["countries", "/operations/core?status=deleted&reference=countries", undefined],
    [
      "lookup-values",
      "/operations/core?status=deleted&reference=lookup-values&lookupSetId=set",
      undefined,
    ],
    ["lookup-values", "/operations/core?status=deleted&reference=lookup-values&lookupSetId=", null],
  ])(
    "keeps a deleted %s record read-only and preserves its register context",
    async (kind, back, missing) => {
      route.params.kind = kind;
      route.query = { includeDeleted: "true", tab: "audit" };
      request.mockResolvedValue({
        details: {
          ...details,
          deleted: true,
          facts: [
            { label: "Programme ID", value: missing === null ? null : "programme" },
            { label: "Programme version ID", value: missing === null ? null : "version" },
            { label: "Lookup set ID", value: missing === null ? null : "set" },
          ],
        },
        audit,
      });
      const wrapper = await open();
      expect(wrapper.get("header").text()).toContain("Deleted");
      expect(wrapper.get('nav[aria-label="Record navigation"] a').attributes("href")).toBe(back);
      expect(wrapper.text()).not.toContain("Edit");
      expect(wrapper.findAll("a").some((link) => link.text() === "Delete")).toBe(false);
      expect(request).toHaveBeenCalledWith(
        expect.stringContaining("?includeDeleted=true&audit=true"),
      );
      await wrapper
        .findAll("button")
        .find((button) => button.text() === "Details")!
        .trigger("click");
      expect(navigateTo).toHaveBeenCalledWith(
        { path: route.path, query: { includeDeleted: "true", tab: undefined } },
        { replace: true },
      );
      wrapper.unmount();
    },
  );

  it("opens one record with its existing workspace and loads revisions only on Audit", async () => {
    const wrapper = await open();
    expect(wrapper.get("h1").text()).toBe("January intake");
    expect(wrapper.get("header").text()).toContain("ACTIVE");
    const information = wrapper.get('[aria-label="Record information"]');
    expect(information.text()).toContain("Ends");
    expect(information.text()).not.toContain("ACTIVE");
    expect(information.text()).not.toContain("January intake");
    expect(information.text()).not.toContain("JAN");
    expect(recordNavigation.value).toMatchObject({ label: "January intake", path: route.path });
    expect(wrapper.text()).toContain("—");
    expect(wrapper.get('a[href="/operations/academic-calendar/intakes/id"]').text()).toBe(
      "Open record workspace",
    );
    expect(request.mock.calls).toEqual([[endpoint]]);
    await wrapper.get("button:last-of-type").trigger("click");
    expect(navigateTo).toHaveBeenCalledWith(
      { path: route.path, query: { tab: "audit" } },
      { replace: true },
    );
    wrapper.unmount();
    expect(recordNavigation.value).toBeUndefined();
  });

  it("offers a scoped curriculum import only for a known draft and authorized staff", async () => {
    route.params.kind = "programme-versions";
    const versionRecord = (status: string, programmeId: string | null = "programme") => ({
      details: {
        ...details,
        facts: [
          { label: "Status", value: status },
          { label: "Programme ID", value: programmeId },
        ],
      },
    });
    request.mockResolvedValue(versionRecord("DRAFT"));
    expect((await open()).text()).not.toContain("Import curriculum Modules");
    permissions = ["ACADEMIC_SETUP_CURRICULUM_MODULE_CREATE"];
    expect((await open()).text()).toContain("Import curriculum Modules");
    request.mockResolvedValue(versionRecord("APPROVED"));
    expect((await open()).text()).not.toContain("Import curriculum Modules");
    request.mockResolvedValue(versionRecord("DRAFT", null));
    expect((await open()).text()).not.toContain("Import curriculum Modules");
  });

  it("links only to the actions allowed for the selected record", async () => {
    route.params.kind = "countries";
    permissions = ["CORE_REFERENCE_MANAGE"];
    const restrictedCountry = await open();
    expect(restrictedCountry.text()).toContain("Edit");
    expect(restrictedCountry.text()).toContain("Delete");

    permissions = [];
    expect((await open()).text()).not.toContain("Delete");
  });

  it("previews the signed file below the uploaded document details", async () => {
    route.params.kind = "uploaded-documents";
    request
      .mockResolvedValueOnce({ details: { ...details, title: "NATIONAL_ID" }, audit })
      .mockResolvedValueOnce({
        mimeType: "application/pdf",
        originalFileName: "id.pdf",
        downloadUrl: "/signed/id",
      });
    const wrapper = await open();
    expect(request).toHaveBeenLastCalledWith(
      "/api/documents/uploads/id/download?disposition=inline",
    );
    const preview = wrapper.get('[aria-label="Record information"] + section iframe');
    expect(preview.attributes("src")).toBe("/signed/id#view=FitH");
    expect(preview.attributes("title")).toBe("NATIONAL_ID preview");
  });

  it.each([
    ["uploaded-documents", true, undefined],
    ["uploaded-documents", false, "audit"],
    ["intakes", false, undefined],
  ] as const)("skips inline file access for %s deleted=%s tab=%s", async (kind, deleted, tab) => {
    route.params.kind = kind;
    route.query = { tab };
    request.mockResolvedValue({ details: { ...details, deleted }, audit });
    const wrapper = await open();
    expect(wrapper.findComponent(EvidencePreview).exists()).toBe(false);
    expect(request).not.toHaveBeenCalledWith(expect.stringContaining("/download"));
  });

  it("opens signed evidence from Details and reports a download failure", async () => {
    route.params.kind = "uploaded-documents";
    const clickDownload = vi
      .spyOn(HTMLAnchorElement.prototype, "click")
      .mockImplementation(() => {});
    request
      .mockResolvedValueOnce({ details, audit })
      .mockRejectedValueOnce(new Error("Preview unavailable"))
      .mockResolvedValueOnce({ downloadUrl: "https://storage.example.test/evidence" });
    const wrapper = await open();
    const button = wrapper.findAll("button").find((entry) => entry.text() === "Open evidence")!;
    await button.trigger("click");
    await flushPromises();
    expect(request).toHaveBeenLastCalledWith("/api/documents/uploads/id/download");
    expect(clickDownload).toHaveBeenCalledOnce();
    request.mockRejectedValueOnce(new Error("Denied"));
    await button.trigger("click");
    await flushPromises();
    expect(showError).toHaveBeenCalledWith("Document could not be opened", "Error: Denied");
    clickDownload.mockRestore();
  });

  it.each([
    [
      "fee-structures",
      "FINANCE_FEE_STRUCTURE_APPROVE",
      [
        { label: "Status", value: "ACTIVE" },
        { label: "Fee context", value: "APPLICATION" },
      ],
      "Link to application types",
    ],
    [
      "application-payment-references",
      "FINANCE_APPLICATION_PAYMENT_CONFIRM",
      [
        { label: "Status", value: "PENDING" },
        { label: "Reference", value: "FEE-001" },
      ],
      "Reconcile bank payment",
    ],
    [
      "billing-events",
      "FINANCE_BILLING_EVENT_APPROVE",
      [{ label: "Status", value: "PENDING_APPROVAL" }],
      "Approve",
    ],
  ] as const)("offers the existing action for %s", async (kind, permission, facts, label) => {
    route.params.kind = kind;
    permissions = [permission];
    request.mockResolvedValueOnce({ details: { ...details, facts }, audit });
    expect((await open()).findAll("a").some((link) => link.text() === label)).toBe(true);
  });

  it.each([
    "ADMISSIONS_APPLICANT_CORRECT",
    "ADMISSIONS_APPLICATION_REVIEW",
    "ADMISSIONS_CASE_READ",
  ])("retains access to the selected applicant profile for %s", async (permission) => {
    route.params.kind = "applicants";
    permissions = [permission];
    const wrapper = await open();
    expect(wrapper.text()).toContain("Open applicant profile");
    expect(wrapper.text().includes("Edit profile")).toBe(permission !== "ADMISSIONS_CASE_READ");
  });

  it("opens a programme version in its own curriculum and omits routing IDs from Details", async () => {
    route.params.kind = "programme-versions";
    request.mockResolvedValueOnce({
      details: {
        ...details,
        facts: [...details.facts, { label: "Programme ID", value: "parent" }],
      },
      audit,
    });
    const selected = await open();
    expect(selected.text()).toContain("Open record workspace");
    expect(selected.text()).not.toContain("Programme ID");
    expect((await open()).text()).not.toContain("Open record workspace");
  });

  it.each(["DRAFT", "ACTIVE"])(
    "only offers editing for a %s notification template",
    async (status) => {
      route.params.kind = "notification-templates";
      permissions = ["NOTIFICATIONS_TEMPLATE_UPDATE"];
      request.mockResolvedValueOnce({
        details: { ...details, facts: [{ label: "Status", value: status }] },
        audit,
      });
      expect((await open()).text().includes("Edit")).toBe(status === "DRAFT");
    },
  );

  it("uses actor names from the directory and preserves records without history", async () => {
    route.query.tab = "audit";
    permissions = ["CORE_AUDIT_READ"];
    request
      .mockResolvedValueOnce({ details, audit: null })
      .mockResolvedValueOnce({ details, audit })
      .mockResolvedValueOnce({ creator: "Core Operator" });
    expect((await open()).text()).toContain("History by Core Operator");
    expect(request).toHaveBeenLastCalledWith("/api/core/audit-actors?ids=creator%2Ceditor");
    request.mockResolvedValue({ details, audit: null });
    expect((await open()).text()).not.toContain("History by");
  });

  it("retains historical scope when paging deleted register records", async () => {
    route.query = { tab: "audit", includeDeleted: "true" };
    const wrapper = await open();
    const view = wrapper.findComponent(stubs.EmhareRecordAuditHistory);
    const load = view.props("loadPage") as (cursor: string) => Promise<unknown>;
    await load("25");
    expect(request).toHaveBeenCalledWith(
      endpoint + "?includeDeleted=true&audit=true&auditCursor=25",
    );
  });
  it("loads a bookmarked audit tab and retains its record heading", async () => {
    route.query.tab = "audit";
    const wrapper = await open();
    expect(wrapper.get("h1").text()).toBe(details.title);
    expect(wrapper.text()).toContain("History by creator");
    expect(request.mock.calls).toEqual([[endpoint], [endpoint + "?audit=true"]]);
    await wrapper.get("button:first-of-type").trigger("click");
    expect(navigateTo).toHaveBeenCalledWith({ path: route.path, query: {} }, { replace: true });
  });

  it.each(["unsupported", "restricted"])("never requests %s records", async (scenario) => {
    if (scenario === "unsupported") route.params.kind = "some-table";
    else allowed = false;
    expect((await open()).text()).toContain("Record unavailable");
    expect(request).not.toHaveBeenCalled();
  });

  it("offers a retry for a failed record or audit request", async () => {
    request.mockRejectedValueOnce(new Error("Record failed"));
    const failedRecord = await open();
    expect(failedRecord.text()).toContain("Record unavailable");
    await failedRecord.get("button").trigger("click");
    expect(refresh).toHaveBeenCalledOnce();

    route.query.tab = "audit";
    request.mockReset();
    request
      .mockResolvedValueOnce({ details, audit: null })
      .mockRejectedValueOnce(new Error("Audit failed"));
    const failedAudit = await open();
    expect(failedAudit.text()).toContain("Audit history unavailable");
    await failedAudit
      .findAll("button")
      .find((button) => button.text() === "Retry audit history")!
      .trigger("click");
    expect(refresh).toHaveBeenCalledTimes(2);
  });

  it("renders an empty loading placeholder until the record responds", async () => {
    loading = true;
    const wrapper = await open();
    expect(wrapper.find('[aria-label="Loading record"]').exists()).toBe(true);
    expect(wrapper.find("h1").exists()).toBe(false);
  });

  it("uses service-owned endpoints for each enrolled register", () => {
    for (const [kind, register] of compactRegisters) {
      expect(register.api).toMatch(new RegExp("/compact-records/" + kind + "$"));
      expect(register.path).toMatch(/^\/operations\//);
    }
  });
});

it.each(["PENDING", "TIMEOUT"])(
  "checks the selected %s EcoCash attempt only on explicit confirmation",
  async (state) => {
    route.params.kind = "ecocash-attempts";
    permissions = ["FINANCE_APPLICATION_PAYMENT_CONFIRM"];
    request.mockResolvedValueOnce({
      details: { ...details, facts: [{ label: "State", value: state }] },
      audit,
    });
    const wrapper = await open();
    const check = wrapper
      .findAll("button")
      .find((button) => button.text() === "Check with EcoCash");
    expect(check).toBeDefined();

    confirmAction.mockResolvedValueOnce(false);
    await check!.trigger("click");
    await flushPromises();
    expect(request).toHaveBeenCalledTimes(1);

    confirmAction.mockResolvedValueOnce(true);
    request.mockResolvedValueOnce({ state: "CONFIRMED" });
    await check!.trigger("click");
    await flushPromises();
    expect(request).toHaveBeenLastCalledWith(
      "/api/finance/application-payment-references/ecocash-reconciliation/id/check",
      { method: "POST" },
    );
    expect(refresh).toHaveBeenCalledOnce();
    expect(notify).toHaveBeenCalledWith(expect.objectContaining({ description: "confirmed" }));

    confirmAction.mockResolvedValueOnce(true);
    request.mockRejectedValueOnce(new Error("Provider unavailable"));
    await check!.trigger("click");
    await flushPromises();
    expect(showError).toHaveBeenCalledWith(
      "EcoCash attempt could not be checked",
      expect.stringContaining("Provider unavailable"),
    );
  },
);

it("does not offer provider reconciliation for completed attempts", async () => {
  route.params.kind = "ecocash-attempts";
  permissions = ["FINANCE_APPLICATION_PAYMENT_CONFIRM"];
  request.mockResolvedValueOnce({
    details: { ...details, facts: [{ label: "State", value: "CONFIRMED" }] },
    audit,
  });
  expect((await open()).text()).not.toContain("Check with EcoCash");
});
