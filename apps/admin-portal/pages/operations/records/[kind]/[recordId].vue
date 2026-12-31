<script setup lang="ts">
// Author: Tinashe K
import EmhareServiceCardArtwork from "@emhare/portal-shell/components/public/EmhareServiceCardArtwork.vue";
import type { AcademicModuleSummary, ProgrammeSummary } from "@emhare/portal-shell/types/academic";
import type { EditorialCommunicationDetail } from "@emhare/portal-shell/types/communications";
import type { RecordAudit } from "@emhare/portal-shell/types/record-audit";
import { mountedPublicPath } from "@emhare/portal-shell/utils/public-path";

import { resolveAuditActorNames } from "../../../../utils/compact-audit-actors";

definePageMeta({ layout: "dashboard", breadcrumbLabel: "Record details" });

const sources = {
  communications: {
    label: "Communications",
    path: "/operations/communications",
    api: "/api/communications/editorial/items",
    read: "COMMUNICATIONS_READ",
    edit: "COMMUNICATIONS_AUTHOR",
  },
  programmes: {
    label: "programmes",
    path: "/operations/programmes",
    api: "/api/academic/programmes",
    read: "ACADEMIC_SETUP_PROGRAMME_READ",
    edit: "ACADEMIC_SETUP_PROGRAMME_UPDATE",
  },
  modules: {
    label: "Modules",
    path: "/operations/modules",
    api: "/api/academic/modules",
    read: "ACADEMIC_SETUP_MODULE_READ",
    edit: "ACADEMIC_SETUP_MODULE_UPDATE",
  },
} as const;
type RecordKind = keyof typeof sources;
type AdminRecord = EditorialCommunicationDetail | ProgrammeSummary | AcademicModuleSummary;
const route = useRoute();
const api = useEmhareApi();
const auth = useEmhareAuth();
const toast = useToast();
const media = usePublicCommunications();
const { confirmAction, showError } = useEmhareConfirm();
const { durationLabel } = useProgrammeStudyPeriod();
const kind = computed(() => String(route.params.kind));
const source = computed(() =>
  Object.hasOwn(sources, kind.value) ? sources[kind.value as RecordKind] : null,
);
const recordId = computed(() => String(route.params.recordId));
const endpoint = computed(() =>
  source.value ? source.value.api + "/" + encodeURIComponent(recordId.value) : "",
);
const canRead = computed(() => source.value && auth.hasPermission(source.value.read));
const tab = computed(() => (route.query.tab === "audit" ? "audit" : "details"));
const deleting = ref(false);

const {
  data: record,
  pending,
  error,
  refresh,
} = await useAsyncData<AdminRecord | null>(
  computed(() => "compact-record:" + endpoint.value),
  () =>
    endpoint.value && canRead.value
      ? api.request<AdminRecord>(endpoint.value)
      : Promise.resolve(null),
  { server: false },
);
async function loadAuditPage(cursor = "") {
  if (!endpoint.value || !canRead.value || tab.value !== "audit") return null;
  const history = await api.request<RecordAudit | null>(
    endpoint.value + "/audit" + (cursor ? "?auditCursor=" + encodeURIComponent(cursor) : ""),
  );
  if (!history) return null;
  const actorNames = await resolveAuditActorNames(history, {
    currentUser: auth.currentUserProfile?.value?.user,
    canReadDirectory: auth.hasPermission("CORE_AUDIT_READ"),
    lookup: (ids) =>
      api.request<Record<string, string>>(
        "/api/core/audit-actors?ids=" + encodeURIComponent(ids.join(",")),
      ),
  });
  return { history, actorNames };
}
const {
  data: audit,
  pending: auditLoading,
  error: auditError,
  refresh: refreshAudit,
} = await useAsyncData<{ history: RecordAudit; actorNames: Record<string, string> } | null>(
  computed(() => "compact-record-audit:" + endpoint.value + ":" + tab.value),
  () => loadAuditPage(),
  { server: false },
);

const article = computed(() => (record.value && "item" in record.value ? record.value : null));
const academic = computed(() => (record.value && !("item" in record.value) ? record.value : null));
const programme = computed(() =>
  academic.value && "awardName" in academic.value ? academic.value : null,
);
const categoryId = computed(() => article.value?.categoryId);
const categories = await useAsyncData(
  "compact-record-communications-categories",
  async () => {
    if (kind.value !== "communications" || !canRead.value || !categoryId.value) return [];
    const page = await api.request<{ items: { id: string; name: string }[] }>(
      `/api/communications/editorial/lookups/categories?id=${encodeURIComponent(categoryId.value)}&size=1`,
    );
    return page.items;
  },
  { server: false, watch: [kind, categoryId] },
);

const contentRoute = computed(() => {
  const item = article.value?.item;
  if (!item || item.kind === "LINK" || item.kind === "SERVICE_CARD") return "";
  const sections = {
    NEWS: "news",
    EVENT: "events",
    CAMPAIGN: "campaigns",
    NOTICE: "notices",
    ALERT: "notices",
  };
  return "/" + sections[item.kind] + "/" + encodeURIComponent(item.slug);
});
const facts = computed(() => {
  const value = article.value;
  if (value) {
    const item = value.item;
    const category = categories.data.value?.find((candidate) => candidate.id === value.categoryId);
    return [
      { label: "Content type", value: item.kind },
      { label: "Category", value: category?.name ?? "—" },
      { label: "Version", value: String(item.versionNumber) },
      { label: "Publication", value: item.publicationStatus ?? "Unpublished" },
      { label: "Public address", value: contentRoute.value || value.externalUrl || "—" },
      {
        label: "Publish from",
        value: item.publicationStartsAt ? shortDate(item.publicationStartsAt) : "—",
      },
      {
        label: "Publish until",
        value: item.publicationEndsAt ? shortDate(item.publicationEndsAt) : "—",
      },
    ];
  }
  const row = academic.value;
  if (!row) return [];
  const common = [
    { label: "Code", value: row.code },
    { label: "Owning unit", value: row.owningAcademicUnitName },
  ];
  return "awardName" in row
    ? [
        ...common,
        { label: "Award", value: row.awardName },
        { label: "Level", value: row.programmeLevelName },
        { label: "Programme type", value: row.programmeTypeName },
        {
          label: "Duration",
          value: durationLabel(row.minimumDurationPeriods, row.maximumDurationPeriods),
        },
      ]
    : [
        ...common,
        { label: "Credits", value: String(row.creditValue) },
        { label: "Academic level", value: String(row.academicLevel) },
      ];
});
const title = computed(() => article.value?.item.title ?? academic.value?.name ?? "");
const reference = computed(() =>
  article.value
    ? "Public content · Version " + article.value.item.versionNumber
    : (academic.value?.code ?? ""),
);
const state = computed(() => article.value?.item.workflowStatus ?? academic.value?.status ?? "");
const canEdit = computed(() => source.value && auth.hasPermission(source.value.edit));
const itemIsDraft = computed(
  () =>
    article.value?.item.workflowStatus === "DRAFT" &&
    article.value.item.versionNumber === 1 &&
    !article.value.item.publicationId,
);
const editTo = computed(() => ({
  path: source.value?.path ?? "/operations",
  query: { edit: recordId.value },
}));

function shortDate(value: string) {
  return new Intl.DateTimeFormat("en-ZW", {
    dateStyle: "medium",
    timeStyle: "short",
    timeZone: "Africa/Harare",
  }).format(new Date(value));
}
function statusTone(status: string) {
  if (["APPROVED", "ACTIVE", "LIVE"].includes(status)) return "success";
  if (["WITHDRAWN", "REJECTED", "RETIRED"].includes(status)) return "error";
  return "warning";
}
function setTab(value: "details" | "audit") {
  return navigateTo({ query: { tab: value === "audit" ? "audit" : undefined } }, { replace: true });
}
async function startCorrection() {
  if (!article.value) return;
  if (
    !(await confirmAction({
      title: "Create a correction draft?",
      text: "The approved publication remains available while the correction is reviewed.",
      confirmButtonText: "Create correction",
    }))
  )
    return;
  try {
    await api.request(endpoint.value + "/corrections", { method: "POST" });
    await navigateTo(editTo.value);
  } catch (problem) {
    await showError("Correction could not be created", api.errorMessage(problem));
  }
}
async function discardDraft() {
  const item = article.value?.item;
  if (!item || deleting.value || !itemIsDraft.value) return;
  deleting.value = true;
  try {
    if (
      !(await confirmAction({
        title: "Delete this draft?",
        text: "This removes the draft from the Communications register.",
        confirmButtonText: "Delete draft",
        destructive: true,
      }))
    )
      return;
    await api.request(endpoint.value, {
      method: "DELETE",
      body: { expectedVersion: item.expectedVersion },
    });
    toast.add({ title: "Draft deleted", color: "success" });
    await navigateTo(source.value!.path);
  } catch (problem) {
    await showError("Draft could not be deleted", api.errorMessage(problem));
  } finally {
    deleting.value = false;
  }
}
</script>

<template>
  <UDashboardPanel>
    <template v-if="!record || !canRead" #header>
      <UDashboardNavbar>
        <template #title
          ><span class="font-semibold text-highlighted">Record details</span></template
        >
      </UDashboardNavbar>
    </template>
    <template #body>
      <div v-if="!source || !canRead" class="min-w-0">
        <UAlert
          title="Record unavailable"
          description="Check the record address and your access to its register."
        />
      </div>
      <div v-else-if="pending" class="min-w-0" role="status">Loading record…</div>
      <div v-else-if="error || !record" class="space-y-2">
        <UAlert
          title="Record could not be opened"
          :description="error ? api.errorMessage(error) : 'The record could not be found.'"
          color="error"
        />
        <UButton label="Try again" @click="refresh()" />
        <UButton :to="source.path" :label="'Back to ' + source.label" variant="ghost" />
      </div>
      <EmhareCompactRecordDetail
        v-else
        :title="title"
        :reference="reference"
        :register-label="source.label"
        :register-to="source.path"
        :facts="facts"
        :tab="tab"
        @update:tab="setTab"
      >
        <template #status>
          <EmhareStatusPill :label="state" :tone="statusTone(state)" />
          <EmhareStatusPill
            v-if="article?.item.publicationStatus"
            :label="article.item.publicationStatus"
            :tone="statusTone(article.item.publicationStatus)"
          />
        </template>
        <template #actions>
          <UButton
            v-if="article?.item.publicationStatus === 'LIVE' && contentRoute"
            :href="mountedPublicPath(contentRoute)"
            target="_blank"
            rel="noopener"
            label="View public page"
            color="neutral"
            variant="outline"
          />
          <UButton
            v-if="canEdit && (academic || ['DRAFT', 'REJECTED'].includes(state))"
            :to="editTo"
            label="Edit"
            icon="i-lucide-pencil"
          />
          <UButton
            v-if="article && canEdit && state === 'APPROVED'"
            label="Create correction"
            icon="i-lucide-pencil"
            @click="startCorrection"
          />
          <UButton
            v-if="
              article &&
              !itemIsDraft &&
              !(state === 'DRAFT' || state === 'REJECTED') &&
              (auth.hasPermission('COMMUNICATIONS_APPROVE') ||
                auth.hasPermission('COMMUNICATIONS_PUBLISH') ||
                auth.hasPermission('COMMUNICATIONS_WITHDRAW'))
            "
            :to="editTo"
            label="Publication and review actions"
            color="neutral"
            variant="outline"
          />
          <UButton
            v-if="canEdit && itemIsDraft"
            label="Delete draft"
            color="error"
            variant="outline"
            :loading="deleting"
            @click="discardDraft"
          />
        </template>
        <EmhareProgrammeCurriculumVersions
          v-if="programme"
          :programme="programme"
          :initial-version-id="
            typeof route.query.versionId === 'string' ? route.query.versionId : undefined
          "
          :show-drafts="route.query.showDrafts === '1'"
          from-programme-record
        />
        <section v-if="article" class="rounded-lg border border-default bg-default p-4">
          <div v-if="article.item.kind === 'SERVICE_CARD'" class="max-w-sm">
            <EmhareServiceCardArtwork
              :layout="article.structuredContent[0]!"
              :cover="
                article.heroMediaAssetId ? media.mediaUrl(article.heroMediaAssetId) : undefined
              "
            />
            <p class="my-3 text-sm text-muted">{{ article.item.summary }}</p>
          </div>
          <template v-else>
            <h2 class="font-semibold text-highlighted">Article content</h2>
            <p class="my-3 text-sm text-muted">{{ article.item.summary }}</p>
            <img
              v-if="article.heroMediaAssetId"
              class="mb-4 max-h-72 max-w-full rounded object-contain"
              :src="media.mediaUrl(article.heroMediaAssetId)"
              alt="Article cover image"
            />
            <EmhareStructuredContent :blocks="article.structuredContent" />
          </template>
          <dl
            v-if="article.event"
            class="mt-4 grid gap-3 border-t border-default pt-4 sm:grid-cols-3"
          >
            <div>
              <dt class="text-xs text-muted">Starts</dt>
              <dd>{{ shortDate(article.event.startsAt) }}</dd>
            </div>
            <div>
              <dt class="text-xs text-muted">Ends</dt>
              <dd>{{ shortDate(article.event.endsAt) }}</dd>
            </div>
            <div>
              <dt class="text-xs text-muted">Attendance</dt>
              <dd>{{ article.event.attendanceMode }}</dd>
            </div>
            <div v-if="article.event.venueName">
              <dt class="text-xs text-muted">Venue</dt>
              <dd>{{ article.event.venueName }}</dd>
            </div>
            <div v-if="article.event.address">
              <dt class="text-xs text-muted">Address</dt>
              <dd>{{ article.event.address }}</dd>
            </div>
            <div v-if="article.event.onlineUrl">
              <dt class="text-xs text-muted">Online address</dt>
              <dd class="break-all">{{ article.event.onlineUrl }}</dd>
            </div>
          </dl>
        </section>
        <section
          v-else-if="academic && 'description' in academic"
          class="rounded-lg border border-default bg-default p-4"
        >
          <h2 class="font-semibold text-highlighted">Module description</h2>
          <p class="mt-2 whitespace-pre-wrap text-sm">{{ academic.description }}</p>
        </section>
        <UButton
          v-else-if="academic"
          to="/operations/curriculum"
          label="Open curriculum"
          variant="outline"
        />
        <template #audit>
          <p v-if="auditLoading" role="status">Loading audit history…</p>
          <div v-else-if="auditError || !audit" class="space-y-2">
            <UAlert
              title="Audit history unavailable"
              :description="auditError ? api.errorMessage(auditError) : undefined"
              color="error"
            />
            <UButton label="Try again" @click="refreshAudit()" />
          </div>
          <EmhareRecordAuditHistory v-else v-bind="audit" :load-page="loadAuditPage" />
        </template>
      </EmhareCompactRecordDetail>
    </template>
  </UDashboardPanel>
</template>
