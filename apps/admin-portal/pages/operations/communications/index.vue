<script setup lang="ts">
import EmhareServiceCardArtwork from "@emhare/portal-shell/components/public/EmhareServiceCardArtwork.vue";
import EmhareRowAction from "@emhare/portal-shell/components/actions/EmhareRowAction.vue";
import EmhareRemoteSelect from "@emhare/portal-shell/components/forms/EmhareRemoteSelect.vue";
import type {
  CommunicationContentKind,
  CommunicationMediaAsset,
  EditorialCommunicationDetail,
  EditorialCommunicationItem,
  EditorialCommunicationPage,
  EventAttendanceMode,
  StructuredContentBlock,
} from "@emhare/portal-shell/types/communications";
import { communicationSlugPreview } from "@emhare/portal-shell/utils/communication-slug";

definePageMeta({ layout: "dashboard" });

const api = useEmhareApi();
const publicCommunications = usePublicCommunications();
const toast = useToast();
const { confirmAction, showError } = useEmhareConfirm();
const loading = ref(false);
const saving = ref(false);
const search = ref("");
const kindFilter = ref<CommunicationContentKind | undefined>();
const appliedQuery = ref("");
const reportFilters = computed(() => {
  const params = new URLSearchParams(appliedQuery.value);
  return { search: params.get("query") ?? undefined, kind: params.get("kind") ?? undefined };
});
const queue = ref<EditorialCommunicationPage>({
  items: [],
  page: 0,
  size: 25,
  totalItems: 0,
  totalPages: 0,
});

const selected = ref<EditorialCommunicationDetail | null>(null);
const creating = ref(false);
const decisionReason = ref("");
const publishFrom = ref("");
const publishUntil = ref("");
const reinstating = ref(false);
const heroImageFile = ref<File | null>(null);
const heroAlternativeText = ref("");
const uploadingHeroImage = ref(false);

const form = reactive({
  kind: "NEWS" as CommunicationContentKind,
  slug: "",
  categoryId: "",
  title: "",
  summary: "",
  structuredContent: [{ type: "PARAGRAPH", text: "" }] as StructuredContentBlock[],
  heroMediaAssetId: "",
  externalUrl: "",
  eventStartsAt: "",
  eventEndsAt: "",
  eventTimezone: "Africa/Harare",
  attendanceMode: "IN_PERSON" as EventAttendanceMode,
  venueName: "",
  address: "",
  onlineUrl: "",
});

const kindItems: Array<{ label: string; value: CommunicationContentKind }> = [
  { label: "News", value: "NEWS" },
  { label: "Notice", value: "NOTICE" },
  { label: "Alert", value: "ALERT" },
  { label: "Campaign", value: "CAMPAIGN" },
  { label: "Homepage service card", value: "SERVICE_CARD" },
  { label: "Important link", value: "LINK" },
  { label: "Event", value: "EVENT" },
];

function defaultCard() {
  return {
    type: "SERVICE_CARD" as const,
    image: "student-laptop",
    style: "ribbon",
    label: "",
    caption: "",
  };
}
const card = reactive(defaultCard());
const cardPosition = ref(0);
const cardImages = [
  { label: "Laptop", value: "student-laptop" },
  { label: "Library", value: "library-learning" },
  { label: "Research", value: "research-innovation" },
  { label: "Campus", value: "student-community" },
];
const cardStyles = [
  { label: "Gold ribbon", value: "ribbon" },
  { label: "Navy circle", value: "navy" },
  { label: "Gold circle", value: "gold" },
];
const cardDestinations = [
  { label: "Applicants", value: "/mhare/applicant" },
  { label: "Students", value: "/mhare/student#sign-in" },
  { label: "Staff & Faculty", value: "/mhare/staff#sign-in" },
  {
    label: "Registration",
    value: "https://www.uz.ac.zw/index.php/current-students/student-records/registration",
  },
  {
    label: "Examinations",
    value: "https://www.uz.ac.zw/index.php/current-students/student-records/examinations",
  },
  {
    label: "Graduation",
    value: "https://www.uz.ac.zw/index.php/current-students/student-records/graduations",
  },
  { label: "Fees", value: "https://www.uz.ac.zw/index.php/current-students/undergraduates/fees" },
  {
    label: "Accommodation",
    value:
      "https://www.uz.ac.zw/index.php/current-students/student-affairs/student-residential-services",
  },
  { label: "News", value: "https://www.uz.ac.zw/index.php/news/uz-main-news" },
  { label: "University contacts", value: "https://www.uz.ac.zw/index.php/contact-uz" },
];
const parsedBlocks = computed<StructuredContentBlock[]>(() => form.structuredContent);
const canEdit = computed(
  () => creating.value || ["DRAFT", "REJECTED"].includes(selected.value?.item.workflowStatus ?? ""),
);
const canReinstate = computed(
  () =>
    selected.value?.item.workflowStatus === "APPROVED" &&
    selected.value.item.publicationStatus === "WITHDRAWN" &&
    Boolean(selected.value.item.publicationId),
);
const needsNewPublicationEnd = computed(() => {
  const originalEnd = selected.value?.item.publicationEndsAt;
  return Boolean(originalEnd && new Date(originalEnd).getTime() <= Date.now());
});
const supportsHeroImage = computed(() => form.kind !== "LINK");
const generatedSlug = computed(() => form.slug || communicationSlugPreview(form.title));
const publicRoutePreview = computed(() => {
  if (form.kind === "SERVICE_CARD") return form.externalUrl;
  if (form.kind === "LINK") return `Internal key: ${generatedSlug.value}`;
  const routePrefix =
    form.kind === "NEWS"
      ? "news"
      : form.kind === "EVENT"
        ? "events"
        : form.kind === "CAMPAIGN"
          ? "campaigns"
          : "notices";
  return `/${routePrefix}/${generatedSlug.value}`;
});
const heroImageUrl = computed(() =>
  form.heroMediaAssetId ? publicCommunications.mediaUrl(form.heroMediaAssetId) : "",
);

onMounted(async () => {
  await load();
  const editId = new URLSearchParams(window.location.search).get("edit");
  if (editId) await openItem(editId);
});

async function load() {
  loading.value = true;
  try {
    const query = new URLSearchParams({ page: "0", size: "25" });
    if (search.value.trim()) query.set("query", search.value.trim());
    if (kindFilter.value) query.set("kind", kindFilter.value);
    queue.value = await api.request<EditorialCommunicationPage>(
      `/api/communications/editorial/items?${query}`,
    );
    appliedQuery.value = query.toString();
  } catch (error) {
    await showError("Communications could not be loaded", api.errorMessage(error));
  } finally {
    loading.value = false;
  }
}

async function applyFilters() {
  await load();
}

async function loadQueuePage(page: number, size: number, parameters: Record<string, string>) {
  const params = new URLSearchParams(appliedQuery.value);
  params.set("page", String(page));
  params.set("size", String(size));
  for (const [key, value] of Object.entries(parameters)) params.set(key, value);
  const result = await api.request<EditorialCommunicationPage>(
    `/api/communications/editorial/items?${params}`,
  );
  return { items: result.items, totalElements: result.totalItems };
}

function startDraft() {
  Object.assign(card, defaultCard());
  cardPosition.value = 0;
  creating.value = true;
  selected.value = null;
  decisionReason.value = "";
  publishFrom.value = toLocalDateTime(new Date());
  publishUntil.value = "";
  Object.assign(form, {
    kind: "NEWS",
    slug: "",
    categoryId: "",
    title: "",
    summary: "",
    structuredContent: [{ type: "PARAGRAPH", text: "" }],
    heroMediaAssetId: "",
    externalUrl: "",
    eventStartsAt: "",
    eventEndsAt: "",
    eventTimezone: "Africa/Harare",
    attendanceMode: "IN_PERSON",
    venueName: "",
    address: "",
    onlineUrl: "",
  });
  heroImageFile.value = null;
  heroAlternativeText.value = "";
}

function closeEditor() {
  creating.value = false;
  selected.value = null;
}

async function openItem(item: EditorialCommunicationItem | string) {
  loading.value = true;
  try {
    const detail = await api.request<EditorialCommunicationDetail>(
      `/api/communications/editorial/items/${encodeURIComponent(typeof item === "string" ? item : item.itemId)}`,
    );
    selected.value = detail;
    cardPosition.value = 0;
    if (detail.item.kind === "SERVICE_CARD")
      Object.assign(card, defaultCard(), detail.structuredContent[0]);
    creating.value = false;
    decisionReason.value = "";
    publishFrom.value = toLocalDateTime(new Date());
    publishUntil.value = "";
    Object.assign(form, {
      kind: detail.item.kind,
      slug: detail.item.slug,
      categoryId: detail.categoryId ?? "",
      title: detail.item.title,
      summary: detail.item.summary,
      structuredContent: structuredClone(detail.structuredContent),
      heroMediaAssetId: detail.heroMediaAssetId ?? "",
      externalUrl: detail.externalUrl ?? "",
      eventStartsAt: detail.event ? toLocalDateTime(new Date(detail.event.startsAt)) : "",
      eventEndsAt: detail.event ? toLocalDateTime(new Date(detail.event.endsAt)) : "",
      eventTimezone: detail.event?.timezone ?? "Africa/Harare",
      attendanceMode: detail.event?.attendanceMode ?? "IN_PERSON",
      venueName: detail.event?.venueName ?? "",
      address: detail.event?.address ?? "",
      onlineUrl: detail.event?.onlineUrl ?? "",
    });
    heroImageFile.value = null;
    heroAlternativeText.value = detail.item.title;
  } catch (error) {
    await showError("Content item could not be opened", api.errorMessage(error));
  } finally {
    loading.value = false;
  }
}

async function save() {
  saving.value = true;
  try {
    const structuredContent =
      form.kind === "SERVICE_CARD"
        ? [{ ...card }]
        : form.structuredContent.map((block) => normalizeBlock(block));
    const body = {
      kind: form.kind,
      slug: creating.value ? null : form.slug,
      categoryId: form.categoryId || null,
      title: form.title,
      summary: form.summary,
      structuredContent,
      heroMediaAssetId: form.heroMediaAssetId || null,
      externalUrl: form.externalUrl || null,
      event: eventBody(),
    };
    let saved: EditorialCommunicationItem;
    if (creating.value) {
      saved = await api.request("/api/communications/editorial/items", { method: "POST", body });
    } else if (selected.value) {
      saved = await api.request(
        `/api/communications/editorial/versions/${selected.value.item.versionId}`,
        {
          method: "PUT",
          body: { ...body, expectedVersion: selected.value.item.expectedVersion },
        },
      );
    } else return;
    toast.add({ title: "Draft saved", color: "success", icon: "i-lucide-circle-check" });
    await load();
    await openItem(saved);
  } catch (error) {
    await showError(
      "Draft was not saved",
      api.errorMessage(error, "Check the required title, summary, and article blocks."),
    );
  } finally {
    saving.value = false;
  }
}

function normalizeBlock(block: StructuredContentBlock): StructuredContentBlock {
  const normalized = { ...block };
  if (Array.isArray(normalized.items)) {
    normalized.items = normalized.items
      .filter((item): item is string => typeof item === "string" && item.trim().length > 0)
      .map((item) => item.trim());
  }
  if (Array.isArray(normalized.links)) {
    normalized.links = normalized.links.filter(
      (link) =>
        link &&
        typeof link === "object" &&
        "label" in link &&
        "url" in link &&
        String(link.label).trim() &&
        String(link.url).trim(),
    );
  }
  return normalized;
}

async function uploadHeroImage() {
  if (!heroImageFile.value || !heroAlternativeText.value.trim()) {
    await showError(
      "Image details required",
      "Choose an image and describe it for people who use screen readers.",
    );
    return;
  }
  uploadingHeroImage.value = true;
  try {
    const body = new FormData();
    body.set("file", heroImageFile.value);
    body.set("alternativeText", heroAlternativeText.value.trim());
    const media = await api.request<CommunicationMediaAsset>(
      "/api/communications/editorial/media",
      { method: "POST", body },
    );
    form.heroMediaAssetId = media.id;
    heroImageFile.value = null;
    toast.add({ title: "Cover image uploaded", color: "success", icon: "i-lucide-image-up" });
  } catch (error) {
    await showError("Cover image was not uploaded", api.errorMessage(error));
  } finally {
    uploadingHeroImage.value = false;
  }
}

async function transition(action: "submit" | "approve" | "reject") {
  if (!selected.value) return;
  if (action === "reject" && !decisionReason.value.trim()) {
    await showError(
      "Rejection reason required",
      "Record clear correction guidance before rejecting this version.",
    );
    return;
  }
  const confirmed = await confirmAction({
    title:
      action === "submit"
        ? "Submit for independent review?"
        : action === "approve"
          ? "Approve this public version?"
          : "Reject this version?",
    text:
      action === "approve"
        ? "Approval makes this version immutable. Publishing remains a separate action."
        : undefined,
    confirmButtonText: action === "submit" ? "Submit" : action === "approve" ? "Approve" : "Reject",
    destructive: action === "reject",
  });
  if (!confirmed) return;
  try {
    const body =
      action === "reject"
        ? {
            expectedVersion: selected.value.item.expectedVersion,
            reason: decisionReason.value.trim(),
          }
        : { expectedVersion: selected.value.item.expectedVersion };
    const updated = await api.request<EditorialCommunicationItem>(
      `/api/communications/editorial/versions/${selected.value.item.versionId}/${action}`,
      { method: "POST", body },
    );
    await load();
    await openItem(updated);
  } catch (error) {
    await showError("Workflow action failed", api.errorMessage(error));
  }
}

async function schedule() {
  if (!selected.value || !publishFrom.value) return;
  const confirmed = await confirmAction({
    title: "Publish this approved version?",
    text: "The configured window controls when it appears on the one public gateway.",
    confirmButtonText: "Schedule publication",
  });
  if (!confirmed) return;
  try {
    const updated = await api.request<EditorialCommunicationItem>(
      `/api/communications/editorial/versions/${selected.value.item.versionId}/publications`,
      {
        method: "POST",
        body: {
          publishFrom: new Date(publishFrom.value).toISOString(),
          publishUntil: publishUntil.value ? new Date(publishUntil.value).toISOString() : null,
          pinned: false,
          featured: form.kind === "CAMPAIGN",
          displayOrder: cardPosition.value,
        },
      },
    );
    await load();
    await openItem(updated);
  } catch (error) {
    await showError("Publication could not be scheduled", api.errorMessage(error));
  }
}

async function withdraw() {
  if (!selected.value?.item.publicationId || !decisionReason.value.trim()) {
    await showError("Withdrawal reason required", "Record why the public item must be withdrawn.");
    return;
  }
  const confirmed = await confirmAction({
    title: "Withdraw this public item?",
    text: "It will stop appearing on the gateway immediately.",
    confirmButtonText: "Withdraw",
    destructive: true,
  });
  if (!confirmed) return;
  try {
    await api.request(
      `/api/communications/editorial/publications/${selected.value.item.publicationId}/withdraw`,
      {
        method: "POST",
        body: {
          expectedVersion: selected.value.item.publicationExpectedVersion ?? 0,
          reason: decisionReason.value.trim(),
        },
      },
    );
    await load();
    await openItem(selected.value.item);
  } catch (error) {
    await showError("Publication could not be withdrawn", api.errorMessage(error));
  }
}

async function reinstate() {
  const detail = selected.value;
  const item = detail?.item;
  if (
    !detail ||
    !canReinstate.value ||
    !item?.publicationId ||
    item.publicationExpectedVersion == null ||
    reinstating.value
  )
    return;
  const reason = decisionReason.value.trim();
  if (!reason) {
    await showError(
      "Reinstatement reason required",
      "Record why this item should return to the public gateway.",
    );
    return;
  }
  if (needsNewPublicationEnd.value && !publishUntil.value) {
    await showError(
      "New publication end required",
      "Enter a future date and time for this publication to end.",
    );
    return;
  }
  const newEnd = publishUntil.value;
  reinstating.value = true;
  try {
    const confirmed = await confirmAction({
      title: "Reinstate this publication?",
      text: "The approved version will return to the public gateway during its publication window.",
      confirmButtonText: "Reinstate publication",
    });
    if (!confirmed) return;
    const updated = await api.request<EditorialCommunicationItem>(
      `/api/communications/editorial/publications/${item.publicationId}/reinstate`,
      {
        method: "POST",
        body: {
          expectedVersion: item.publicationExpectedVersion,
          reason,
          publishUntil: newEnd ? new Date(newEnd).toISOString() : null,
        },
      },
    );
    if (selected.value === detail) {
      selected.value = { ...detail, item: updated };
      decisionReason.value = "";
      publishUntil.value = "";
    }
    await load();
    toast.add({ title: "Publication reinstated", color: "success", icon: "i-lucide-check" });
  } catch (error) {
    await showError("Publication could not be reinstated", api.errorMessage(error));
  } finally {
    reinstating.value = false;
  }
}

function eventBody() {
  if (form.kind !== "EVENT") return null;
  return {
    startsAt: new Date(form.eventStartsAt).toISOString(),
    endsAt: new Date(form.eventEndsAt).toISOString(),
    timezone: form.eventTimezone,
    attendanceMode: form.attendanceMode,
    venueName: form.venueName || null,
    address: form.address || null,
    onlineUrl: form.onlineUrl || null,
  };
}

function toLocalDateTime(date: Date) {
  const offset = date.getTimezoneOffset() * 60_000;
  return new Date(date.getTime() - offset).toISOString().slice(0, 16);
}

function statusTone(status: string) {
  return status === "APPROVED" || status === "LIVE"
    ? "success"
    : status === "REJECTED" || status === "WITHDRAWN"
      ? "error"
      : "warning";
}
</script>

<template>
  <UDashboardPanel id="communications">
    <template #header>
      <UDashboardNavbar title="Communications">
        <template #right
          ><UButton
            label="Reports"
            variant="outline"
            icon="i-lucide-file-chart-column"
            to="/operations/module-reports/communications" /><UButton
            label="New public item"
            icon="i-lucide-plus"
            @click="startDraft"
        /></template>
      </UDashboardNavbar>
    </template>
    <template #body>
      <div class="space-y-5">
        <template v-if="!creating && !selected">
          <section class="overflow-hidden rounded-2xl border border-default bg-default">
            <div class="border-b border-default p-5">
              <div class="flex flex-col gap-4 lg:flex-row lg:items-end lg:justify-between">
                <div>
                  <p class="text-xs font-extrabold uppercase tracking-[0.16em] text-uzazure-700">
                    Public content
                  </p>
                  <h2 class="mt-1 text-xl font-bold text-highlighted">Articles and updates</h2>
                  <p class="mt-1 text-sm text-muted">
                    {{ queue.totalItems }} item{{ queue.totalItems === 1 ? "" : "s" }} across all
                    publication stages
                  </p>
                </div>
                <div class="grid gap-2 sm:grid-cols-[minmax(14rem,1fr)_12rem_auto]">
                  <UInput
                    v-model="search"
                    icon="i-lucide-search"
                    placeholder="Search title or URL"
                    @keyup.enter="applyFilters"
                  />
                  <USelect
                    v-model="kindFilter"
                    :items="[{ label: 'All content', value: undefined }, ...kindItems]"
                    value-key="value"
                  />
                  <UButton
                    label="Apply"
                    icon="i-lucide-filter"
                    color="neutral"
                    variant="outline"
                    :loading="loading"
                    @click="applyFilters"
                  />
                </div>
              </div>
            </div>

            <div v-if="loading" class="grid gap-3 p-5">
              <USkeleton v-for="index in 5" :key="index" class="h-16 w-full" />
            </div>
            <div v-else-if="queue.items.length" class="overflow-x-auto">
              <EmharePaginatedTable
                report="editorial"
                :report-filters="reportFilters"
                :data="queue.items"
                :columns="[
                  { accessorKey: 'title', header: 'Title' },
                  { accessorKey: 'kind', header: 'Placement' },
                  { accessorKey: 'workflowStatus', header: 'Workflow' },
                  { accessorKey: 'publicationStatus', header: 'Publication' },
                  { id: 'actions', header: 'Action' },
                ]"
                :total-records="queue.totalItems"
                :load-page="loadQueuePage"
                ><template #title-cell="{ row: { original: item } }">
                  <NuxtLink
                    :to="'/operations/records/communications/' + item.itemId"
                    class="font-semibold text-primary underline-offset-4 hover:underline"
                    >{{ item.title }}</NuxtLink
                  >
                  <p class="mt-1 text-xs text-muted">
                    /{{ item.slug }} · version {{ item.versionNumber }}
                  </p>
                </template>
                <template #kind-cell="{ row: { original: item } }"
                  ><div class="text-muted">
                    {{ kindItems.find((kind) => kind.value === item.kind)?.label }}
                  </div></template
                >
                <template #workflowStatus-cell="{ row: { original: item } }">
                  <EmhareStatusPill
                    :label="item.workflowStatus.replace('_', ' ')"
                    :tone="statusTone(item.workflowStatus)"
                  />
                </template>
                <template #publicationStatus-cell="{ row: { original: item } }">
                  <EmhareStatusPill
                    v-if="item.publicationStatus"
                    :label="item.publicationStatus"
                    :tone="statusTone(item.publicationStatus)"
                  />
                  <span v-else class="text-xs text-muted">Not published</span>
                </template>
                <template #actions-cell="{ row: { original: item } }"
                  ><div class="text-right">
                    <EmhareRowAction
                      label="Open editor"
                      icon="i-lucide-pencil-line"
                      color="neutral"
                      @click="openItem(item)"
                    /></div
                ></template>
              </EmharePaginatedTable>
            </div>
            <div v-else class="grid place-items-center px-6 py-16 text-center">
              <UIcon name="i-lucide-newspaper" class="size-10 text-uzazure-700" />
              <h3 class="mt-4 font-semibold text-highlighted">No matching public content</h3>
              <p class="mt-1 text-sm text-muted">Change the filters or create the first item.</p>
            </div>
          </section>
        </template>

        <template v-else>
          <div class="flex flex-wrap items-center justify-between gap-3">
            <UButton
              label="Back to articles"
              icon="i-lucide-arrow-left"
              color="neutral"
              variant="ghost"
              @click="closeEditor"
            />
            <p class="text-sm text-muted">{{ publicRoutePreview }}</p>
          </div>
          <section class="grid min-w-0 gap-5 2xl:grid-cols-[minmax(0,1fr)_minmax(20rem,.72fr)]">
            <div class="rounded-2xl border border-default bg-default p-5">
              <div class="flex flex-wrap items-start justify-between gap-4">
                <div>
                  <p class="text-xs font-bold uppercase tracking-wide text-primary">
                    {{ creating ? "New draft" : `Version ${selected?.item.versionNumber}` }}
                  </p>
                  <h2 class="mt-1 text-xl font-semibold text-highlighted">Content editor</h2>
                </div>
                <EmhareStatusPill
                  v-if="selected"
                  :label="selected.item.workflowStatus.replace('_', ' ')"
                  :tone="statusTone(selected.item.workflowStatus)"
                />
              </div>
              <div class="mt-5 grid gap-4 sm:grid-cols-2">
                <UFormField label="Content kind" required
                  ><USelect
                    v-model="form.kind"
                    :items="kindItems"
                    value-key="value"
                    :disabled="!creating"
                    class="w-full"
                /></UFormField>
                <UFormField label="Category"
                  ><EmhareRemoteSelect
                    aria-label="Category"
                    v-model="form.categoryId"
                    resource="/api/communications/editorial/lookups/categories"
                    :format-label="(category) => category.name"
                    :disabled="!canEdit"
                    class="w-full"
                /></UFormField>
                <UFormField label="Title" required class="sm:col-span-2"
                  ><UInput v-model="form.title" :disabled="!canEdit" class="w-full"
                /></UFormField>
                <UFormField
                  v-if="form.kind !== 'SERVICE_CARD'"
                  label="Public address"
                  description="Generated automatically from the title; duplicate titles receive a numeric suffix."
                  class="sm:col-span-2"
                >
                  <div
                    class="rounded-lg border border-default bg-elevated px-3 py-2 font-mono text-sm text-muted"
                  >
                    {{ publicRoutePreview }}
                  </div>
                </UFormField>
                <UFormField label="Summary" required class="sm:col-span-2"
                  ><UTextarea v-model="form.summary" :rows="3" :disabled="!canEdit" class="w-full"
                /></UFormField>
                <UFormField
                  v-if="form.kind === 'LINK'"
                  label="Destination URL"
                  required
                  class="sm:col-span-2"
                  ><UInput v-model="form.externalUrl" :disabled="!canEdit" class="w-full"
                /></UFormField>
                <template v-if="form.kind === 'SERVICE_CARD'">
                  <UFormField label="Read more destination" required class="sm:col-span-2"
                    ><USelect
                      v-model="form.externalUrl"
                      :items="cardDestinations"
                      :disabled="!canEdit"
                      placeholder="Choose a portal or UZ page"
                      class="w-full"
                  /></UFormField>
                  <UFormField label="Default image"
                    ><USelect
                      v-model="card.image"
                      :items="cardImages"
                      :disabled="!canEdit"
                      class="w-full"
                  /></UFormField>
                  <UFormField label="Badge style"
                    ><USelect
                      v-model="card.style"
                      :items="cardStyles"
                      :disabled="!canEdit"
                      class="w-full"
                  /></UFormField>
                  <UFormField label="Badge text" required
                    ><UInput
                      v-model="card.label"
                      :maxlength="card.style === 'ribbon' ? 22 : 8"
                      :disabled="!canEdit"
                      class="w-full"
                  /></UFormField>
                  <UFormField v-if="card.style !== 'ribbon'" label="Badge caption"
                    ><UInput
                      v-model="card.caption"
                      :maxlength="12"
                      :disabled="!canEdit"
                      class="w-full"
                  /></UFormField>
                </template>
                <template v-if="form.kind === 'EVENT'">
                  <UFormField label="Starts" required
                    ><UInput
                      v-model="form.eventStartsAt"
                      type="datetime-local"
                      :disabled="!canEdit"
                      class="w-full" /></UFormField
                  ><UFormField label="Ends" required
                    ><UInput
                      v-model="form.eventEndsAt"
                      type="datetime-local"
                      :disabled="!canEdit"
                      class="w-full"
                  /></UFormField>
                  <UFormField label="Timezone" required
                    ><UInput
                      v-model="form.eventTimezone"
                      :disabled="!canEdit"
                      class="w-full" /></UFormField
                  ><UFormField label="Attendance mode" required
                    ><USelect
                      v-model="form.attendanceMode"
                      :items="
                        ['IN_PERSON', 'ONLINE', 'HYBRID'].map((value) => ({
                          label: value.replace('_', ' '),
                          value,
                        }))
                      "
                      value-key="value"
                      :disabled="!canEdit"
                      class="w-full"
                  /></UFormField>
                  <UFormField label="Venue"
                    ><UInput
                      v-model="form.venueName"
                      :disabled="!canEdit"
                      class="w-full" /></UFormField
                  ><UFormField label="Online URL"
                    ><UInput v-model="form.onlineUrl" :disabled="!canEdit" class="w-full"
                  /></UFormField>
                </template>
                <div
                  v-if="supportsHeroImage"
                  class="sm:col-span-2 rounded-xl border border-default p-4"
                >
                  <div class="flex flex-wrap items-start justify-between gap-3">
                    <div>
                      <h3 class="font-semibold text-highlighted">Cover image</h3>
                      <p v-if="form.kind !== 'SERVICE_CARD'" class="mt-1 text-sm text-muted">
                        Used on the gateway card and at the top of the public article.
                      </p>
                    </div>
                    <UButton
                      v-if="form.heroMediaAssetId && canEdit"
                      label="Remove"
                      icon="i-lucide-x"
                      color="error"
                      variant="ghost"
                      size="sm"
                      @click="form.heroMediaAssetId = ''"
                    />
                  </div>
                  <img
                    v-if="heroImageUrl"
                    :src="heroImageUrl"
                    :alt="heroAlternativeText || form.title"
                    class="mt-4 max-h-72 w-full rounded-lg bg-slate-100 object-contain"
                  />
                  <div v-if="canEdit" class="mt-4 grid gap-3 sm:grid-cols-2">
                    <UFileUpload
                      v-model="heroImageFile"
                      accept="image/jpeg,image/png,image/webp"
                      label="Choose a cover image"
                      description="JPEG, PNG or WebP"
                      class="sm:col-span-2 w-full"
                    />
                    <UInput
                      v-model="heroAlternativeText"
                      placeholder="Describe the image for screen readers"
                      class="w-full"
                    />
                    <UButton
                      label="Upload cover"
                      icon="i-lucide-upload"
                      class="w-fit"
                      :loading="uploadingHeroImage"
                      :disabled="!heroImageFile"
                      @click="uploadHeroImage"
                    />
                  </div>
                </div>
              </div>

              <div v-if="form.kind !== 'SERVICE_CARD'" class="mt-6 border-t border-default pt-6">
                <div class="mb-4">
                  <h3 class="text-lg font-semibold text-highlighted">Article body</h3>
                  <p class="mt-1 text-sm text-muted">
                    Add blocks with the buttons, write normally, then drag tiles to change their
                    order.
                  </p>
                </div>
                <EmhareStructuredContentEditor
                  v-model="form.structuredContent"
                  :disabled="!canEdit"
                />
              </div>
              <div class="mt-5 flex flex-wrap items-center gap-3 border-t border-default pt-5">
                <UButton
                  v-if="canEdit"
                  label="Save draft"
                  icon="i-lucide-save"
                  :loading="saving"
                  @click="save"
                />
                <UButton
                  v-if="selected?.item.workflowStatus === 'DRAFT'"
                  label="Submit for review"
                  icon="i-lucide-send"
                  color="neutral"
                  variant="outline"
                  @click="transition('submit')"
                />
              </div>
              <div
                v-if="selected && selected.item.workflowStatus !== 'DRAFT'"
                class="mt-5 rounded-xl bg-elevated p-4"
              >
                <UFormField
                  :label="canReinstate ? 'Reinstatement reason' : 'Decision or withdrawal evidence'"
                  :required="canReinstate"
                >
                  <UTextarea v-model="decisionReason" :rows="3" :maxlength="1000" class="w-full" />
                </UFormField>
                <div class="mt-3 flex flex-wrap gap-2">
                  <UButton
                    v-if="selected.item.workflowStatus === 'IN_REVIEW'"
                    label="Approve"
                    icon="i-lucide-check"
                    @click="transition('approve')"
                  /><UButton
                    v-if="selected.item.workflowStatus === 'IN_REVIEW'"
                    label="Reject"
                    icon="i-lucide-x"
                    color="error"
                    variant="soft"
                    @click="transition('reject')"
                  />
                </div>
                <div
                  v-if="selected.item.workflowStatus === 'APPROVED' && !selected.item.publicationId"
                  class="mt-4 grid gap-3 sm:grid-cols-2"
                >
                  <UFormField
                    v-if="form.kind === 'SERVICE_CARD'"
                    label="Display order (lowest first)"
                    class="sm:col-span-2"
                    ><UInput v-model.number="cardPosition" type="number" :min="0"
                  /></UFormField>
                  <UFormField label="Publish from" required
                    ><UInput
                      v-model="publishFrom"
                      type="datetime-local"
                      class="w-full" /></UFormField
                  ><UFormField label="Publish until"
                    ><UInput
                      v-model="publishUntil"
                      type="datetime-local"
                      class="w-full" /></UFormField
                  ><UButton
                    label="Schedule publication"
                    icon="i-lucide-calendar-days"
                    class="sm:col-span-2 sm:w-fit"
                    @click="schedule"
                  />
                </div>
                <div v-if="canReinstate" class="mt-4 space-y-3">
                  <UFormField
                    label="New publication end"
                    :required="needsNewPublicationEnd"
                    :help="
                      needsNewPublicationEnd
                        ? 'The original publication window has ended. Enter a future date and time.'
                        : 'Leave blank to keep the original publication end.'
                    "
                  >
                    <UInput
                      v-model="publishUntil"
                      type="datetime-local"
                      class="w-full sm:max-w-xs"
                    />
                  </UFormField>
                  <UButton
                    label="Reinstate publication"
                    icon="i-lucide-rotate-ccw"
                    :loading="reinstating"
                    @click="reinstate"
                  />
                </div>
                <UButton
                  v-if="
                    selected.item.publicationId && selected.item.publicationStatus !== 'WITHDRAWN'
                  "
                  label="Withdraw publication"
                  icon="i-lucide-x-circle"
                  color="error"
                  variant="soft"
                  class="mt-4"
                  @click="withdraw"
                />
              </div>
            </div>

            <aside class="rounded-2xl border border-default bg-[#f6f4ee] p-5">
              <p class="text-xs font-bold uppercase tracking-[0.18em] text-uzazure-700">
                Responsive public preview
              </p>
              <div
                v-if="form.kind === 'SERVICE_CARD'"
                class="mt-4 rounded-md bg-white p-4 text-slate-950"
              >
                <EmhareServiceCardArtwork :layout="card" :cover="heroImageUrl" />
                <p class="my-4">{{ form.summary }}</p>
                <a
                  v-if="form.externalUrl"
                  :href="form.externalUrl"
                  target="_blank"
                  rel="noopener noreferrer"
                  class="inline-block rounded-md bg-[#001f6e] px-4 py-2 text-white"
                  >Read more</a
                >
              </div>
              <template v-else>
                <h2 class="mt-3 font-serif text-3xl font-semibold text-slate-950">
                  {{ form.title || "Untitled public item" }}
                </h2>
                <p class="mt-3 text-sm leading-6 text-slate-600">
                  {{ form.summary || "Add a concise summary for the public listing." }}
                </p>
                <img
                  v-if="heroImageUrl"
                  :src="heroImageUrl"
                  :alt="heroAlternativeText || form.title"
                  class="mt-6 max-h-80 w-full rounded-xl object-cover"
                />
                <div class="mt-6 rounded-2xl bg-white p-5">
                  <EmhareStructuredContent :blocks="parsedBlocks" />
                  <p v-if="!parsedBlocks.length" class="text-sm text-slate-500">
                    Add a content block to preview the article body.
                  </p>
                </div>
              </template>
            </aside>
          </section>
        </template>
      </div>
    </template>
  </UDashboardPanel>
</template>
