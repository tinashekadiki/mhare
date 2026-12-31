// Author: Tinashe K
import { interactiveTableStubs } from "../../../../tests/unit/support/operational-page";

import { flushPromises, shallowMount } from "@vue/test-utils";
import { computed, onMounted, reactive, ref } from "vue";
import { beforeEach, describe, expect, it, vi } from "vitest";

const request = vi.fn();
const showError = vi.fn();
const confirmAction = vi.fn();
const toastAdd = vi.fn();

vi.stubGlobal("computed", computed);
vi.stubGlobal("onMounted", onMounted);
vi.stubGlobal("reactive", reactive);
vi.stubGlobal("ref", ref);
vi.stubGlobal("definePageMeta", vi.fn());
vi.stubGlobal("useEmhareApi", () => ({
  request,
  errorMessage: (_error: unknown, fallback = "Request failed") => fallback,
}));
vi.stubGlobal("usePublicCommunications", () => ({
  mediaUrl: (assetId: string) => `/api/communications/public/media/${assetId}`,
}));
vi.stubGlobal("useToast", () => ({ add: toastAdd }));
vi.stubGlobal("useEmhareConfirm", () => ({ confirmAction, showError }));

async function mountEditor() {
  const Editor = (await import("../../pages/operations/communications/index.vue")).default;
  const wrapper = shallowMount(Editor, {
    global: {
      stubs: {
        ...interactiveTableStubs,
        UDashboardPanel: { template: "<div><slot name='header'/><slot name='body'/></div>" },
        UDashboardNavbar: { template: "<div><slot name='leading'/><slot name='right'/></div>" },
        UButton: { props: ["label"], template: "<button>{{ label }}</button>" },
        UInput: {
          name: "UInput",
          props: ["modelValue", "maxlength", "type"],
          template: "<input/>",
        },
        USelect: { name: "USelect", props: ["modelValue", "items"], template: "<select/>" },
        UTextarea: true,
        UFileUpload: true,
        USwitch: true,
        USkeleton: true,
        UFormField: { template: "<div><slot /></div>" },
        UAlert: true,
        UIcon: true,
        EmhareStatusPill: true,
        EmhareStructuredContent: true,
        EmhareStructuredContentEditor: true,
      },
    },
  });
  await flushPromises();
  return wrapper;
}

describe("Communications editor release-gate branches", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    confirmAction.mockResolvedValue(true);
    request.mockImplementation(async (url: string) => {
      if (url.includes("/editorial/items?")) {
        return { items: [], page: 0, size: 10, totalItems: 0, totalPages: 0 };
      }
      if (url.endsWith("/categories")) return [];
      return {};
    });
  });

  it("saves and reopens a homepage card with its own presentation and destination", async () => {
    const wrapper = await mountEditor();
    const editor = wrapper.vm as any;
    editor.startDraft();
    editor.form.kind = "SERVICE_CARD";
    editor.form.title = "Exams";
    editor.form.summary = "Exam schedule";
    editor.form.heroMediaAssetId = "photo-id";
    await flushPromises();
    const select = (value: string) =>
      wrapper
        .findAllComponents({ name: "USelect" })
        .find((field) =>
          field.props("items").some((option: { value: string }) => option.value === value),
        )!
        .vm.$emit("update:modelValue", value);
    const input = (maxlength: number) =>
      wrapper
        .findAllComponents({ name: "UInput" })
        .find((field) => field.props("maxlength") === maxlength)!;
    expect(input(22).exists()).toBe(true);
    select("/mhare/student#sign-in");
    select("student-community");
    select("gold");
    await flushPromises();
    input(8).vm.$emit("update:modelValue", "EXAMS");
    input(12).vm.$emit("update:modelValue", "at UZ");
    await flushPromises();
    expect(wrapper.text()).not.toContain("Article body");
    expect(editor.publicRoutePreview).toBe("/mhare/student#sign-in");
    const item = {
      itemId: "card-id",
      kind: "SERVICE_CARD",
      title: "Exams",
      workflowStatus: "DRAFT",
    };
    request
      .mockResolvedValueOnce(item)
      .mockResolvedValueOnce({ items: [item] })
      .mockResolvedValueOnce({ item, structuredContent: [{ ...editor.card }] });
    await editor.save();
    const body = request.mock.calls.find(
      ([url, options]) => url.endsWith("/items") && options?.method === "POST",
    )![1].body;
    expect(body).toMatchObject({
      kind: "SERVICE_CARD",
      heroMediaAssetId: "photo-id",
      externalUrl: "/mhare/student#sign-in",
      structuredContent: [
        {
          type: "SERVICE_CARD",
          image: "student-community",
          style: "gold",
          label: "EXAMS",
          caption: "at UZ",
        },
      ],
    });
    editor.startDraft();
    expect(editor.card.label).toBe("");
    request.mockResolvedValueOnce({ item, ...body });
    await editor.openItem(item);
    expect(editor.card.label).toBe("EXAMS");
    expect(editor.form.externalUrl).toBe("/mhare/student#sign-in");
    editor.selected.item.workflowStatus = "APPROVED";
    await flushPromises();
    wrapper
      .findAllComponents({ name: "UInput" })
      .find((field) => field.props("type") === "number")!
      .vm.$emit("update:modelValue", 5);
    expect(editor.cardPosition).toBe(5);
  });
  it("opens the existing editor from a compact-details edit link", async () => {
    const item = {
      itemId: "item-1",
      kind: "NEWS",
      title: "Linked article",
      slug: "linked-article",
      workflowStatus: "DRAFT",
      versionNumber: 1,
      publicationId: null,
    };
    request.mockImplementation(async (url: string) => {
      if (url.endsWith("/item-1")) return { item, structuredContent: [] };
      if (url.endsWith("/categories")) return [];
      return { items: [], page: 0, size: 10, totalItems: 0, totalPages: 0 };
    });
    window.history.replaceState({}, "", "?edit=item-1");
    try {
      const wrapper = await mountEditor();
      expect(wrapper.text()).toContain("Content editor");
      expect(request).toHaveBeenCalledWith("/api/communications/editorial/items/item-1");
      wrapper.unmount();
    } finally {
      window.history.replaceState({}, "", "/");
    }
  });

  it("offers reinstatement only for approved withdrawn content and restores its publication", async () => {
    const wrapper = await mountEditor();
    const editor = wrapper.vm as unknown as Record<string, any>;
    const item = {
      itemId: "item-1",
      publicationId: "publication-1",
      publicationExpectedVersion: 3,
      workflowStatus: "APPROVED",
      publicationStatus: "LIVE",
      publicationEndsAt: new Date(Date.now() - 86_400_000).toISOString(),
      kind: "NEWS",
      slug: "training-news",
      title: "Training news",
    };
    const detail = { item, structuredContent: [] };
    editor.selected = detail;
    await wrapper.vm.$nextTick();
    expect(wrapper.text()).not.toContain("Reinstate publication");
    await editor.reinstate();

    editor.selected = { ...detail, item: { ...item, publicationStatus: "WITHDRAWN" } };
    await wrapper.vm.$nextTick();
    expect(wrapper.text()).toContain("Reinstate publication");
    expect(editor.needsNewPublicationEnd).toBe(true);
    await editor.reinstate();
    expect(showError).toHaveBeenLastCalledWith("Reinstatement reason required", expect.any(String));
    editor.decisionReason = "  The notice is current again. ";
    await editor.reinstate();
    expect(showError).toHaveBeenLastCalledWith("New publication end required", expect.any(String));

    editor.publishUntil = "2099-06-01T10:00";
    confirmAction.mockResolvedValueOnce(false);
    await editor.reinstate();
    const endpoint = "/api/communications/editorial/publications/publication-1/reinstate";
    expect(request).not.toHaveBeenCalledWith(endpoint, expect.anything());
    request.mockRejectedValueOnce(new Error("Conflict"));
    await editor.reinstate();
    expect(showError).toHaveBeenLastCalledWith(
      "Publication could not be reinstated",
      "Request failed",
    );

    request.mockResolvedValueOnce(item).mockResolvedValueOnce({
      items: [item],
      page: 0,
      size: 10,
      totalItems: 1,
      totalPages: 1,
    });
    await editor.reinstate();
    expect(request).toHaveBeenCalledWith(endpoint, {
      method: "POST",
      body: {
        expectedVersion: 3,
        reason: "The notice is current again.",
        publishUntil: new Date("2099-06-01T10:00").toISOString(),
      },
    });
    expect(toastAdd).toHaveBeenCalledWith(
      expect.objectContaining({ title: "Publication reinstated" }),
    );
    expect(wrapper.text()).not.toContain("Reinstate publication");
  });

  it("keeps an open-ended publication window unless a new end is requested", async () => {
    const wrapper = await mountEditor();
    const editor = wrapper.vm as unknown as Record<string, any>;
    const item = {
      itemId: "item-1",
      publicationId: "publication-1",
      publicationExpectedVersion: 0,
      workflowStatus: "APPROVED",
      publicationStatus: "WITHDRAWN",
    };
    editor.selected = { item, structuredContent: [] };
    editor.decisionReason = "Current again";
    await wrapper.vm.$nextTick();
    expect(wrapper.text()).toContain("Reinstate publication");
    expect(editor.needsNewPublicationEnd).toBe(false);
    request.mockRejectedValueOnce(new Error("Stop after request"));
    await editor.reinstate();
    expect(request).toHaveBeenCalledWith(expect.stringMatching(/\/reinstate$/), {
      method: "POST",
      body: { expectedVersion: 0, reason: "Current again", publishUntil: null },
    });
  });

  it("keeps the register open when the editor closes during reinstatement", async () => {
    const wrapper = await mountEditor();
    const editor = wrapper.vm as unknown as Record<string, any>;
    const item = {
      itemId: "item-1",
      publicationId: "publication-1",
      publicationExpectedVersion: 3,
      workflowStatus: "APPROVED",
      publicationStatus: "WITHDRAWN",
    };
    await editor.reinstate();
    editor.selected = {
      item: { ...item, publicationExpectedVersion: null },
      structuredContent: [],
    };
    await editor.reinstate();
    expect(confirmAction).not.toHaveBeenCalled();
    editor.selected = { item, structuredContent: [] };
    editor.decisionReason = "Current again";
    let respond!: (item: unknown) => void;
    request.mockReturnValueOnce(
      new Promise((resolve) => {
        respond = resolve;
      }),
    );
    const pending = editor.reinstate();
    await flushPromises();
    await editor.reinstate();
    editor.closeEditor();
    respond({ ...item, publicationStatus: "LIVE" });
    await pending;
    expect(confirmAction).toHaveBeenCalledTimes(1);
    expect(editor.selected).toBeNull();
    expect(wrapper.text()).toContain("Articles and updates");
  });

  it("normalizes collection blocks and covers every public route and event fallback", async () => {
    const wrapper = await mountEditor();
    const editor = wrapper.vm as unknown as Record<string, any>;
    editor.startDraft();

    editor.form.title = "University Update";
    for (const [kind, route] of [
      ["LINK", "Internal key: university-update"],
      ["EVENT", "/events/university-update"],
      ["CAMPAIGN", "/campaigns/university-update"],
      ["NOTICE", "/notices/university-update"],
      ["ALERT", "/notices/university-update"],
    ]) {
      editor.form.kind = kind;
      expect(editor.publicRoutePreview).toBe(route);
    }
    editor.form.slug = "governed-address";
    expect(editor.generatedSlug).toBe("governed-address");

    expect(editor.normalizeBlock({ type: "LIST", items: [" First ", "", 42, " Second "] })).toEqual(
      { type: "LIST", items: ["First", "Second"] },
    );
    expect(
      editor.normalizeBlock({
        type: "LINKS",
        links: [
          null,
          "invalid",
          { label: "", url: "/empty" },
          { label: "UZ", url: "https://www.uz.ac.zw" },
        ],
      }),
    ).toEqual({
      type: "LINKS",
      links: [{ label: "UZ", url: "https://www.uz.ac.zw" }],
    });

    editor.form.kind = "EVENT";
    editor.form.eventStartsAt = "2026-09-12T09:00";
    editor.form.eventEndsAt = "2026-09-12T12:00";
    editor.form.eventTimezone = "Africa/Harare";
    editor.form.attendanceMode = "HYBRID";
    editor.form.venueName = "";
    editor.form.address = "";
    editor.form.onlineUrl = "";
    expect(editor.eventBody()).toEqual(
      expect.objectContaining({ venueName: null, address: null, onlineUrl: null }),
    );
    editor.form.venueName = "Great Hall";
    editor.form.address = "Mount Pleasant";
    editor.form.onlineUrl = "https://meet.example.test";
    expect(editor.eventBody()).toEqual(
      expect.objectContaining({
        venueName: "Great Hall",
        address: "Mount Pleasant",
        onlineUrl: "https://meet.example.test",
      }),
    );
    expect(editor.statusTone("LIVE")).toBe("success");
    expect(editor.statusTone("REJECTED")).toBe("error");
    expect(editor.statusTone("DRAFT")).toBe("warning");

    const item = {
      itemId: "item-1",
      versionId: "version-1",
      kind: "EVENT",
      slug: "university-update",
      title: "University Update",
      summary: "Summary",
      workflowStatus: "DRAFT",
      versionNumber: 1,
      expectedVersion: 0,
      authoredByUserId: "author-1",
      updatedAt: "2026-08-17T08:00:00Z",
    };
    request.mockResolvedValueOnce({
      item,
      categoryId: null,
      structuredContent: [],
      heroMediaAssetId: null,
      externalUrl: null,
      event: null,
    });
    await editor.openItem(item);
    expect(editor.form).toEqual(
      expect.objectContaining({
        eventStartsAt: "",
        eventEndsAt: "",
        eventTimezone: "Africa/Harare",
        attendanceMode: "IN_PERSON",
        venueName: "",
      }),
    );

    request.mockResolvedValueOnce({
      item,
      categoryId: "category-1",
      structuredContent: [{ type: "PARAGRAPH", text: "Event details" }],
      heroMediaAssetId: "media-1",
      externalUrl: "https://example.test",
      event: {
        startsAt: "2026-09-12T07:00:00Z",
        endsAt: "2026-09-12T10:00:00Z",
        timezone: "Africa/Harare",
        attendanceMode: "HYBRID",
        venueName: "Great Hall",
        address: "Mount Pleasant",
        onlineUrl: "https://meet.example.test",
      },
    });
    await editor.openItem(item);
    expect(editor.form).toEqual(
      expect.objectContaining({
        eventTimezone: "Africa/Harare",
        attendanceMode: "HYBRID",
        venueName: "Great Hall",
      }),
    );
  });

  it("keeps cover uploads, filters, and editor closing safe across empty states", async () => {
    const wrapper = await mountEditor();
    const editor = wrapper.vm as unknown as Record<string, any>;
    editor.startDraft();

    await editor.uploadHeroImage();
    editor.heroImageFile = new File(["image"], "cover.webp", { type: "image/webp" });
    editor.heroAlternativeText = "";
    await editor.uploadHeroImage();
    expect(showError).toHaveBeenCalledWith("Image details required", expect.any(String));

    editor.heroAlternativeText = "Students learning";
    request.mockRejectedValueOnce(new Error("offline"));
    await editor.uploadHeroImage();
    expect(showError).toHaveBeenCalledWith("Cover image was not uploaded", "Request failed");

    editor.search = "  ";
    editor.kindFilter = undefined;
    await editor.applyFilters();
    expect(editor.queue.page).toBe(0);
    editor.closeEditor();
    expect(editor.creating).toBe(false);
    expect(editor.selected).toBeNull();
  });

  it("renders queue, draft, review, approved, live, and withdrawn template states", async () => {
    const wrapper = await mountEditor();
    const editor = wrapper.vm as unknown as Record<string, any>;
    const baseItem = {
      itemId: "item-1",
      versionId: "version-1",
      kind: "NEWS",
      slug: "update",
      title: "Update",
      summary: "Summary",
      workflowStatus: "DRAFT",
      versionNumber: 1,
      expectedVersion: 0,
      authoredByUserId: "author-1",
      updatedAt: "2026-08-17T08:00:00Z",
    };

    editor.queue = {
      items: [baseItem, { ...baseItem, itemId: "item-2", publicationStatus: "LIVE" }],
      page: 0,
      size: 10,
      totalItems: 27,
      totalPages: 2,
    };
    await wrapper.vm.$nextTick();
    expect(wrapper.text()).toContain("Page 1 of 2");

    for (const workflowStatus of ["DRAFT", "REJECTED", "IN_REVIEW", "APPROVED"]) {
      editor.selected = {
        item: { ...baseItem, workflowStatus },
        structuredContent: [],
      };
      await wrapper.vm.$nextTick();
      expect(wrapper.text()).toContain("Content editor");
    }
    editor.selected = {
      item: { ...baseItem, workflowStatus: "APPROVED", publicationId: "publication-1" },
      structuredContent: [],
    };
    editor.form.heroMediaAssetId = "media-1";
    editor.heroAlternativeText = "Gateway image";
    await wrapper.vm.$nextTick();
    expect(wrapper.find('img[src*="media-1"]').exists()).toBe(true);

    editor.heroAlternativeText = "";
    editor.form.kind = "LINK";
    editor.form.externalUrl = "https://example.test";
    editor.form.structuredContent = [];
    await wrapper.vm.$nextTick();
    expect(editor.publicRoutePreview).toContain("Internal key:");
    expect(wrapper.text()).toContain("Add a content block to preview the article body.");

    editor.form.kind = "EVENT";
    editor.form.structuredContent = [{ type: "PARAGRAPH", text: "Event details" }];
    await wrapper.vm.$nextTick();
    expect(editor.publicRoutePreview).toContain("/events/");
    expect(wrapper.text()).not.toContain("Add a content block to preview the article body.");
  });
});
