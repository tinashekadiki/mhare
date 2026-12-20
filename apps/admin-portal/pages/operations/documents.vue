<script setup lang="ts">
import { shallowRef, onScopeDispose, type Ref } from "vue";
import { columnParameters } from "@emhare/portal-shell/utils/table-records";
import Swal from "sweetalert2";
import { openRegisterDocument } from "../../utils/open-register-document";
import type {
  GeneratedDocumentStatus,
  OfficialDocumentSummary,
  UploadedDocumentSummary,
  UploadedDocumentVerificationStatus,
} from "@emhare/portal-shell/types/documents";
import type {
  EmhareDataTableColumn,
  EmhareDataTableState,
} from "@emhare/portal-shell/types/emhare-ui";

definePageMeta({ layout: "dashboard" });

type DocumentsTab = "uploaded" | "official";
type DocumentsDrawer = "upload" | "verification" | null;

const api = useEmhareApi();
const toast = useToast();
const { showError, showSuccess } = useEmhareConfirm();
const academicPeriodContext = useAcademicPeriodContext();
const route = useRoute();
const activeTab = ref<DocumentsTab>(
  route.query.recordKind === "official-documents" || route.query.tab === "official"
    ? "official"
    : "uploaded",
);
const downloadingDocumentId = ref<string | null>(null);
const retryingDocumentId = ref<string | null>(null);
const drawerOpen = ref(false);
const drawerKind = ref<DocumentsDrawer>(null);
const drawerSaving = ref(false);
const selectedUpload = ref<UploadedDocumentSummary | null>(null);
const uploadedStatusFilter = ref<"ALL" | UploadedDocumentVerificationStatus>("ALL");
const officialStatusFilter = ref<"ALL" | GeneratedDocumentStatus>("ALL");

const uploadedTableState = ref<EmhareDataTableState>({
  page: 1,
  pageSize: 25,
  search: "",
  selectedKeys: [],
  visibleColumns: [
    "documentTypeCode",
    "originalFileName",
    "ownerType",
    "ownerId",
    "uploadedAt",
    "fileSizeBytes",
    "verificationStatus",
  ],
});
const officialTableState = ref<EmhareDataTableState>({
  page: 1,
  pageSize: 25,
  search: "",
  selectedKeys: [],
  visibleColumns: [
    "documentNumber",
    "studentNumber",
    "academicPeriodCode",
    "decisionLabel",
    "status",
    "generatedAt",
    "sizeBytes",
  ],
});

const uploadForm = reactive<{
  ownerType: string;
  ownerId: string;
  documentTypeCode: string;
  replacesDocumentId: string;
  file: File | File[] | null;
}>({
  ownerType: "APPLICATION",
  ownerId: "",
  documentTypeCode: "",
  replacesDocumentId: "",
  file: null,
});
const verificationForm = reactive({
  decision: "VERIFIED" as "VERIFIED" | "REJECTED",
  comment: "",
  rejectionReason: "",
});

const tabs = computed(() => [
  {
    label: `Uploaded evidence ${uploadedCounts.value.total}`,
    value: "uploaded",
    icon: "i-lucide-files",
  },
  {
    label: `Official records ${officialCounts.value.total}`,
    value: "official",
    icon: "i-lucide-file-check-2",
  },
]);
const ownerTypeItems = [
  { label: "Application", value: "APPLICATION" },
  { label: "Applicant", value: "APPLICANT" },
  { label: "Student", value: "STUDENT" },
  { label: "Staff member", value: "STAFF" },
  { label: "Finance record", value: "FINANCE_RECORD" },
  { label: "Academic workflow", value: "ACADEMIC_WORKFLOW" },
];
const documentTypeItems = [
  { label: "National identity document", value: "NATIONAL_ID" },
  { label: "Birth certificate", value: "BIRTH_CERTIFICATE" },
  { label: "Academic certificate", value: "ACADEMIC_CERTIFICATE" },
  { label: "Academic transcript", value: "ACADEMIC_TRANSCRIPT" },
  { label: "Proof of payment", value: "PROOF_OF_PAYMENT" },
  { label: "Passport photograph", value: "PASSPORT_PHOTOGRAPH" },
  { label: "Supporting document", value: "SUPPORTING_DOCUMENT" },
];
const uploadedStatusItems = [
  { label: "All statuses", value: "ALL" },
  { label: "Pending verification", value: "PENDING" },
  { label: "Verified", value: "VERIFIED" },
  { label: "Rejected", value: "REJECTED" },
];
const officialStatusItems = [
  { label: "All statuses", value: "ALL" },
  { label: "Queued", value: "REQUESTED" },
  { label: "Generating", value: "GENERATING" },
  { label: "Stored", value: "STORED" },
  { label: "Failed", value: "FAILED" },
];
const verificationDecisionItems = [
  { label: "Verify document", value: "VERIFIED" },
  { label: "Reject and request replacement", value: "REJECTED" },
];

const uploadedColumns: EmhareDataTableColumn[] = [
  { key: "documentTypeCode", label: "Document type", sortable: true, frozen: true },
  { key: "originalFileName", label: "File", sortable: true },
  { key: "ownerType", label: "Record type", sortable: true },
  { key: "ownerId", label: "Record ID", sortable: true },
  { key: "uploadedAt", label: "Uploaded", sortable: true },
  { key: "fileSizeBytes", label: "Size", sortable: true, align: "right" },
  { key: "verificationStatus", label: "Verification", sortable: true },
  { key: "verifiedAt", label: "Decision time", sortable: true, hidden: true },
  { key: "uploadedByUserId", label: "Uploaded by", sortable: true, hidden: true },
];
const officialColumns: EmhareDataTableColumn[] = [
  { key: "documentNumber", label: "Document", sortable: true, frozen: true },
  { key: "studentNumber", label: "Student", sortable: true },
  { key: "academicPeriodCode", label: "Academic period", sortable: true },
  { key: "decisionLabel", label: "Decision", sortable: true },
  { key: "status", label: "Generation", sortable: true },
  { key: "generatedAt", label: "Stored", sortable: true },
  { key: "sizeBytes", label: "Size", sortable: true, align: "right" },
  {
    key: "generationAttemptCount",
    label: "Attempts",
    sortable: true,
    align: "right",
    hidden: true,
  },
];

const uploaded = documentTable<UploadedDocumentSummary>(
  "uploaded",
  "/api/documents/uploads",
  uploadedTableState,
  uploadedStatusFilter,
);
const official = documentTable<OfficialDocumentSummary>(
  "official",
  "/api/documents",
  officialTableState,
  officialStatusFilter,
);
const loading = computed(() => uploaded.loading.value || official.loading.value);
const uploadedCounts = computed(() => ({
  total: uploaded.totalCount.value,
  pending: uploaded.counts.value.PENDING ?? 0,
  verified: uploaded.counts.value.VERIFIED ?? 0,
  rejected: uploaded.counts.value.REJECTED ?? 0,
}));
const officialCounts = computed(() => ({
  total: official.totalCount.value,
  queued: (official.counts.value.REQUESTED ?? 0) + (official.counts.value.GENERATING ?? 0),
  stored: official.counts.value.STORED ?? 0,
  failed: official.counts.value.FAILED ?? 0,
}));
const drawerTitle = computed(() =>
  drawerKind.value === "upload" ? "Upload governed document" : "Review uploaded document",
);
const drawerDescription = computed(() =>
  drawerKind.value === "upload"
    ? "Store evidence against an owned business record. File content is inspected and checksum-protected."
    : "Record one auditable verification decision. Rejected evidence must be replaced with a new document version.",
);
const drawerSubmitDisabled = computed(() => {
  if (drawerKind.value === "upload") {
    return (
      !uploadForm.ownerType ||
      !uploadForm.ownerId.trim() ||
      !uploadForm.documentTypeCode ||
      !selectedFile.value
    );
  }
  if (!selectedUpload.value || selectedUpload.value.verificationStatus !== "PENDING") return true;
  return (
    verificationForm.decision === "REJECTED" && verificationForm.rejectionReason.trim().length < 10
  );
});
const selectedFile = computed(() =>
  Array.isArray(uploadForm.file) ? uploadForm.file[0] : uploadForm.file,
);

onMounted(load);

function documentTable<T extends { id: string }>(
  kind: DocumentsTab,
  path: string,
  state: Ref<EmhareDataTableState>,
  status: Ref<string>,
) {
  type Page = { items: T[]; totalElements: number };
  const rows = shallowRef<T[]>([]);
  const actionRecord = shallowRef<T>();
  const total = ref(0);
  const counts = ref<Record<string, number>>({});
  const totalCount = computed(() =>
    Object.values(counts.value).reduce((sum, count) => sum + count, 0),
  );
  const countsLoaded = ref(false);
  const loading = ref(false);
  const error = ref("");
  const period = computed(() =>
    kind === "official" ? academicPeriodContext.selectedAcademicPeriodId.value : null,
  );
  const parameters = computed(() => {
    const { page, pageSize, search } = state.value;
    const query = new URLSearchParams({
      page: String(page - 1),
      size: String(pageSize),
      ...columnParameters(state.value),
    });
    if (search?.trim()) query.set("search", search.trim());
    if (status.value !== "ALL") query.set("status", status.value);
    if (period.value) query.set("academicPeriodId", period.value);
    return query.toString();
  });
  let controller: AbortController | undefined;
  let timer: ReturnType<typeof setTimeout>;
  function cancel() {
    clearTimeout(timer);
    controller?.abort();
  }
  onScopeDispose(cancel);
  async function refresh(includeCounts = false) {
    cancel();
    controller = new AbortController();
    const { signal } = controller;
    loading.value = true;
    error.value = "";
    try {
      const [page, summary] = await Promise.all([
        activeTab.value === kind
          ? api.request<Page>(path + "?" + parameters.value, { signal })
          : undefined,
        includeCounts || !countsLoaded.value
          ? api.request<{ statuses: Record<string, number> }>(path + "/counts", { signal })
          : undefined,
      ]);
      if (signal.aborted) return;
      if (summary) {
        counts.value = summary.statuses;
        countsLoaded.value = true;
      }
      if (!page) return;
      rows.value = page.items;
      total.value = page.totalElements;
      const target = route.query.recordId;
      if (
        route.query.recordKind === kind + "-documents" &&
        typeof target === "string" &&
        !page.items.some((item) => item.id === target)
      ) {
        const result = await api.request<Page>(
          path + "?page=0&size=1&id=" + encodeURIComponent(target),
          { signal },
        );
        if (!signal.aborted) actionRecord.value = result.items[0];
      }
      if (!page.items.length && state.value.page > 1) state.value.page = 1;
    } catch (reason) {
      if (signal.aborted) return;
      rows.value = [];
      total.value = 0;
      error.value = api.errorMessage(reason);
    } finally {
      if (!signal.aborted) loading.value = false;
    }
  }
  watch(
    [status, period],
    () => {
      state.value.page = 1;
    },
    { flush: "sync" },
  );
  watch([activeTab, parameters], ([tab, query], [previousTab, old]) => {
    if (tab !== kind) return;
    const previous = new URLSearchParams(old);
    const typing = [...new URLSearchParams(query)].some(
      ([key, value]) =>
        (key === "search" || key.startsWith("filter.")) && value !== previous.get(key),
    );
    cancel();
    if (typing && tab === previousTab) timer = setTimeout(() => refresh(), 250);
    else void refresh();
  });
  return {
    rows,
    total,
    loading,
    error,
    counts,
    totalCount,
    refresh,
    actionItems: () => (actionRecord.value ? [...rows.value, actionRecord.value] : rows.value),
  };
}
async function load() {
  await Promise.all([uploaded.refresh(true), official.refresh(true)]);
}

function openUploadDrawer() {
  Object.assign(uploadForm, {
    ownerType: "APPLICATION",
    ownerId: "",
    documentTypeCode: "",
    replacesDocumentId: "",
    file: null,
  });
  drawerKind.value = "upload";
  drawerOpen.value = true;
}

function openVerificationDrawer(document: UploadedDocumentSummary) {
  selectedUpload.value = document;
  Object.assign(verificationForm, {
    decision: document.verificationStatus === "REJECTED" ? "REJECTED" : "VERIFIED",
    comment: document.verificationComment ?? "",
    rejectionReason: document.rejectionReason ?? "",
  });
  drawerKind.value = "verification";
  drawerOpen.value = true;
}

function closeDrawer() {
  drawerKind.value = null;
  selectedUpload.value = null;
  Object.assign(verificationForm, { decision: "VERIFIED", comment: "", rejectionReason: "" });
}

async function submitDrawer() {
  if (drawerSubmitDisabled.value) return;
  drawerSaving.value = true;
  try {
    if (drawerKind.value === "upload") await uploadDocument();
    if (drawerKind.value === "verification") await recordVerificationDecision();
    drawerOpen.value = false;
    closeDrawer();
    await load();
  } catch (error) {
    await showError(
      drawerKind.value === "upload"
        ? "Document could not be uploaded"
        : "Verification decision could not be recorded",
      api.errorMessage(error),
    );
  } finally {
    drawerSaving.value = false;
  }
}

async function uploadDocument() {
  const file = selectedFile.value;
  if (!file) return;
  const body = new FormData();
  body.append("ownerType", uploadForm.ownerType);
  body.append("ownerId", uploadForm.ownerId.trim());
  body.append("documentTypeCode", uploadForm.documentTypeCode);
  if (uploadForm.replacesDocumentId.trim())
    body.append("replacesDocumentId", uploadForm.replacesDocumentId.trim());
  body.append("file", file);
  const uploaded = await api.request<UploadedDocumentSummary>("/api/documents/uploads", {
    method: "POST",
    body,
  });
  await showSuccess(
    "Document uploaded",
    `${uploaded.originalFileName} is pending independent verification.`,
  );
}

async function recordVerificationDecision() {
  const document = selectedUpload.value;
  if (!document) return;
  if (verificationForm.decision === "VERIFIED") {
    await api.request(`/api/documents/uploads/${document.id}/verify`, {
      method: "POST",
      body: { expectedVersion: document.version, comment: verificationForm.comment.trim() || null },
    });
    await showSuccess(
      "Document verified",
      `${document.originalFileName} is now accepted evidence.`,
    );
  } else {
    await api.request(`/api/documents/uploads/${document.id}/reject`, {
      method: "POST",
      body: { expectedVersion: document.version, reason: verificationForm.rejectionReason.trim() },
    });
    await showSuccess(
      "Replacement requested",
      "The owner has been notified with the recorded rejection reason.",
    );
  }
}

async function openUploadedDocument(document: UploadedDocumentSummary) {
  downloadingDocumentId.value = document.id;
  try {
    await openRegisterDocument(api.request, document.id, true);
  } catch (error) {
    await showError("Uploaded document could not be opened", api.errorMessage(error));
  } finally {
    downloadingDocumentId.value = null;
  }
}

async function openOfficialDocument(document: OfficialDocumentSummary) {
  if (document.status !== "STORED") {
    toast.add({
      title: "Document is not stored yet",
      description: "Only successfully generated records can be opened.",
      color: "warning",
    });
    return;
  }
  downloadingDocumentId.value = document.id;
  try {
    await openRegisterDocument(api.request, document.id, false);
  } catch (error) {
    await showError("Official document could not be opened", api.errorMessage(error));
  } finally {
    downloadingDocumentId.value = null;
  }
}

async function retry(document: OfficialDocumentSummary) {
  if (!document.retryAvailable) {
    toast.add({
      title: "Retry is not available",
      description: "Only failed generation attempts can be queued again.",
      color: "warning",
    });
    return;
  }
  const confirmation = await Swal.fire({
    title: "Retry official document generation?",
    text: "The same immutable progression evidence and approved template version will be used. The failed attempt remains in the audit history.",
    icon: "question",
    showCancelButton: true,
    confirmButtonText: "Queue retry",
    confirmButtonColor: "#006633",
  });
  if (!confirmation.isConfirmed) return;
  retryingDocumentId.value = document.id;
  try {
    await api.request(`/api/documents/${document.id}/retry`, {
      method: "POST",
      body: { expectedVersion: document.version },
    });
    await load();
    toast.add({
      title: "Document retry queued",
      description: document.documentNumber,
      color: "success",
    });
  } catch (error) {
    await showError("Document retry could not be queued", api.errorMessage(error));
  } finally {
    retryingDocumentId.value = null;
  }
}

function uploadedRowAction(payload: { action: { id: string }; row: Record<string, unknown> }) {
  const document = payload.row as unknown as UploadedDocumentSummary;
  if (payload.action.id === "open") return openUploadedDocument(document);
  if (payload.action.id === "review") openVerificationDrawer(document);
}

function officialRowAction(payload: { action: { id: string }; row: Record<string, unknown> }) {
  const document = payload.row as unknown as OfficialDocumentSummary;
  if (payload.action.id === "open") return openOfficialDocument(document);
  if (payload.action.id === "retry") return retry(document);
}

function uploadedStatusColour(status: UploadedDocumentVerificationStatus) {
  if (status === "VERIFIED") return "success";
  if (status === "REJECTED") return "error";
  return "warning";
}

function officialStatusColour(status: GeneratedDocumentStatus) {
  if (status === "STORED") return "success";
  if (status === "FAILED") return "error";
  if (status === "GENERATING") return "warning";
  return "neutral";
}

function formatTimestamp(value?: string | null) {
  return value
    ? new Intl.DateTimeFormat("en-ZW", { dateStyle: "medium", timeStyle: "short" }).format(
        new Date(value),
      )
    : "—";
}

function formatBytes(value?: number | null) {
  if (!value) return "—";
  if (value < 1024) return `${value} B`;
  if (value < 1024 * 1024) return `${(value / 1024).toFixed(1)} KB`;
  return `${(value / (1024 * 1024)).toFixed(1)} MB`;
}

const { bindWorkflow } = useCompactRegisterAction();
bindWorkflow(
  "uploaded-documents",
  uploaded.actionItems,
  {
    review: openVerificationDrawer,
  },
  (record) => ({ "Review available": String(record.verificationStatus === "PENDING") }),
  () => {
    activeTab.value = "uploaded";
  },
);
bindWorkflow(
  "official-documents",
  official.actionItems,
  { retry },
  (record) => ({ Status: record.status, "Retry available": String(record.retryAvailable) }),
  () => {
    activeTab.value = "official";
  },
);
</script>

<template>
  <UDashboardPanel>
    <template #header>
      <UDashboardNavbar title="Documents and records">
        <template #leading><UDashboardSidebarCollapse /></template>
        <template #right>
          <UButton
            v-if="activeTab === 'uploaded'"
            label="Upload document"
            icon="i-lucide-upload"
            color="primary"
            @click="openUploadDrawer"
          />
          <UButton
            label="Refresh"
            icon="i-lucide-refresh-cw"
            color="neutral"
            variant="outline"
            :loading="loading"
            @click="load"
          />
        </template>
      </UDashboardNavbar>
      <UDashboardToolbar>
        <template #left>
          <UTabs
            v-model="activeTab"
            :items="tabs"
            :content="false"
            color="primary"
            variant="pill"
          />
        </template>
      </UDashboardToolbar>
    </template>

    <template #body>
      <div class="space-y-4 p-4">
        <section v-if="activeTab === 'uploaded'" class="space-y-4">
          <div class="grid gap-3 sm:grid-cols-2 xl:grid-cols-4">
            <EmhareKpiCard label="Uploaded" :value="uploadedCounts.total" icon="i-lucide-files" />
            <EmhareKpiCard
              label="Pending verification"
              :value="uploadedCounts.pending"
              icon="i-lucide-clock-3"
              tone="warning"
            />
            <EmhareKpiCard
              label="Verified"
              :value="uploadedCounts.verified"
              icon="i-lucide-shield-check"
              tone="success"
            />
            <EmhareKpiCard
              label="Rejected"
              :value="uploadedCounts.rejected"
              icon="i-lucide-file-x-2"
              tone="error"
            />
          </div>

          <UAlert
            v-if="uploaded.error.value"
            color="error"
            variant="soft"
            title="Uploaded evidence could not be loaded"
            :description="uploaded.error.value"
          />
          <EmhareRegisterPanel
            title="Uploaded evidence"
            description="Private source documents awaiting, or retaining, an auditable verification decision."
            :record-count="uploaded.total.value"
          >
            <template #actions>
              <USelect v-model="uploadedStatusFilter" :items="uploadedStatusItems" class="w-52" />
            </template>
            <EmhareDataTable
              record-kind="uploaded-documents"
              record-column="originalFileName"
              :columns="uploadedColumns"
              :rows="uploaded.rows.value as unknown as Record<string, unknown>[]"
              :total="uploaded.total.value"
              :state="uploadedTableState"
              :loading="loading"
              :row-actions="[
                { id: 'open', label: 'Open evidence', icon: 'i-lucide-external-link' },
                { id: 'review', label: 'Review decision', icon: 'i-lucide-shield-check' },
              ]"
              @update:state="uploadedTableState = $event"
              @row-action="uploadedRowAction"
            >
              <template #documentTypeCode-cell="{ value }"
                ><span class="font-medium">{{ String(value).replaceAll("_", " ") }}</span></template
              >
              <template #ownerType-cell="{ value }">{{
                String(value).replaceAll("_", " ")
              }}</template>
              <template #ownerId-cell="{ value }"
                ><code class="text-xs">{{ value }}</code></template
              >
              <template #uploadedAt-cell="{ value }">{{ formatTimestamp(String(value)) }}</template>
              <template #verifiedAt-cell="{ value }">{{
                formatTimestamp(value ? String(value) : null)
              }}</template>
              <template #fileSizeBytes-cell="{ value }">{{ formatBytes(Number(value)) }}</template>
              <template #verificationStatus-cell="{ value }">
                <EmhareStatusPill
                  :label="String(value)"
                  :tone="uploadedStatusColour(value as UploadedDocumentVerificationStatus)"
                />
              </template>
            </EmhareDataTable>
          </EmhareRegisterPanel>
        </section>

        <section v-else class="space-y-4">
          <div class="grid gap-3 sm:grid-cols-2 xl:grid-cols-4">
            <EmhareKpiCard
              label="Official records"
              :value="officialCounts.total"
              icon="i-lucide-file-check-2"
            />
            <EmhareKpiCard
              label="In generation"
              :value="officialCounts.queued"
              icon="i-lucide-loader-circle"
              tone="warning"
            />
            <EmhareKpiCard
              label="Stored"
              :value="officialCounts.stored"
              icon="i-lucide-archive"
              tone="success"
            />
            <EmhareKpiCard
              label="Failed"
              :value="officialCounts.failed"
              icon="i-lucide-file-warning"
              tone="error"
            />
          </div>

          <UAlert
            v-if="official.error.value"
            color="error"
            variant="soft"
            title="Official records could not be loaded"
            :description="official.error.value"
          />
          <EmhareRegisterPanel
            title="Generated official records"
            description="Immutable institution-issued records generated from approved workflow evidence."
            :record-count="official.total.value"
          >
            <template #actions>
              <USelect v-model="officialStatusFilter" :items="officialStatusItems" class="w-48" />
            </template>
            <EmhareDataTable
              record-kind="official-documents"
              record-column="documentNumber"
              :columns="officialColumns"
              :rows="official.rows.value as unknown as Record<string, unknown>[]"
              :total="official.total.value"
              :state="officialTableState"
              :loading="loading"
              :row-actions="[
                { id: 'open', label: 'Open PDF', icon: 'i-lucide-file-down' },
                {
                  id: 'retry',
                  label: 'Retry generation',
                  icon: 'i-lucide-rotate-ccw',
                  tone: 'warning',
                },
              ]"
              @update:state="officialTableState = $event"
              @row-action="officialRowAction"
            >
              <template #documentNumber-cell="{ value }"
                ><code class="text-xs font-medium text-primary">{{ value }}</code></template
              >
              <template #status-cell="{ value }">
                <EmhareStatusPill
                  :label="String(value)"
                  :tone="officialStatusColour(value as GeneratedDocumentStatus)"
                />
              </template>
              <template #generatedAt-cell="{ value }">{{
                formatTimestamp(value ? String(value) : null)
              }}</template>
              <template #sizeBytes-cell="{ value }">{{
                formatBytes(value ? Number(value) : null)
              }}</template>
            </EmhareDataTable>
          </EmhareRegisterPanel>
        </section>

        <EmhareRecordDrawer
          v-model:open="drawerOpen"
          presentation="page"
          :title="drawerTitle"
          :description="drawerDescription"
          :submit-label="
            drawerKind === 'upload'
              ? 'Upload document'
              : verificationForm.decision === 'VERIFIED'
                ? 'Verify document'
                : 'Reject document'
          "
          :submit-icon="
            drawerKind === 'upload'
              ? 'i-lucide-upload'
              : verificationForm.decision === 'VERIFIED'
                ? 'i-lucide-shield-check'
                : 'i-lucide-file-x-2'
          "
          :busy="drawerSaving"
          :submit-disabled="drawerSubmitDisabled"
          width="lg"
          @submit="submitDrawer"
          @close="closeDrawer"
        >
          <div v-if="drawerKind === 'upload'" class="space-y-4">
            <UAlert
              color="primary"
              variant="soft"
              icon="i-lucide-lock-keyhole"
              title="Private governed evidence"
              description="Only genuine PDF, JPEG, and PNG files up to 10 MB are accepted. A SHA-256 checksum is recorded at intake."
            />
            <EmhareFormField
              v-model="uploadForm.ownerType"
              type="select"
              name="ownerType"
              label="Record type"
              :items="ownerTypeItems"
              required
            />
            <EmhareFormField
              v-model="uploadForm.ownerId"
              name="ownerId"
              label="Record ID"
              placeholder="UUID of the application, student, staff member, or workflow"
              required
            />
            <EmhareFormField
              v-model="uploadForm.documentTypeCode"
              type="searchable-select"
              name="documentTypeCode"
              label="Document type"
              :items="documentTypeItems"
              placeholder="Select the evidence type"
              required
            />
            <EmhareFormField
              v-model="uploadForm.replacesDocumentId"
              name="replacesDocumentId"
              label="Rejected document being replaced"
              description="Leave blank for a new document. A replacement must point to rejected evidence for the same record and document type."
              placeholder="Rejected document UUID"
            />
            <EmhareFormField
              v-model="uploadForm.file"
              type="drop-file"
              name="file"
              label="Document file"
              required
            />
          </div>

          <div v-else-if="drawerKind === 'verification' && selectedUpload" class="space-y-4">
            <UAlert
              :color="uploadedStatusColour(selectedUpload.verificationStatus)"
              variant="soft"
              :title="selectedUpload.originalFileName"
              :description="`${selectedUpload.documentTypeCode.replaceAll('_', ' ')} · ${selectedUpload.verificationStatus}`"
            />
            <EmhareDescriptionList
              :items="[
                {
                  label: 'Business record',
                  value: `${selectedUpload.ownerType.replaceAll('_', ' ')} · ${selectedUpload.ownerId}`,
                },
                { label: 'Uploaded', value: formatTimestamp(selectedUpload.uploadedAt) },
                {
                  label: 'Content',
                  value: `${selectedUpload.mimeType} · ${formatBytes(selectedUpload.fileSizeBytes)}`,
                },
                { label: 'SHA-256', value: selectedUpload.checksumSha256 },
              ]"
            />
            <UButton
              label="Open evidence in a new tab"
              icon="i-lucide-external-link"
              color="neutral"
              variant="outline"
              :loading="downloadingDocumentId === selectedUpload.id"
              @click="openUploadedDocument(selectedUpload)"
            />

            <template v-if="selectedUpload.verificationStatus === 'PENDING'">
              <EmhareFormField
                v-model="verificationForm.decision"
                type="select"
                name="verificationDecision"
                label="Decision"
                :items="verificationDecisionItems"
                required
              />
              <EmhareFormField
                v-if="verificationForm.decision === 'VERIFIED'"
                v-model="verificationForm.comment"
                type="textarea"
                name="verificationComment"
                label="Verification comment"
                placeholder="Record the checks performed and evidence matched"
              />
              <EmhareFormField
                v-else
                v-model="verificationForm.rejectionReason"
                type="textarea"
                name="rejectionReason"
                label="Rejection reason"
                description="Be specific enough for the owner to correct the evidence. At least 10 characters."
                placeholder="Explain exactly what must be replaced or corrected"
                required
              />
            </template>
            <UAlert
              v-else
              color="neutral"
              variant="soft"
              title="Decision is final"
              :description="
                selectedUpload.verificationStatus === 'REJECTED'
                  ? (selectedUpload.rejectionReason ?? 'No rejection reason recorded.')
                  : (selectedUpload.verificationComment ?? 'Evidence verified.')
              "
            />
          </div>
        </EmhareRecordDrawer>
      </div>
    </template>
  </UDashboardPanel>
</template>
