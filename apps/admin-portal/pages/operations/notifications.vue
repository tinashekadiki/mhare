<script setup lang="ts">
import { useServerRegister } from "@emhare/portal-shell/composables/useServerRegister";
import { requestRegisterPage } from "@emhare/portal-shell/utils/register-page";
import EmhareRemoteSelect from "@emhare/portal-shell/components/forms/EmhareRemoteSelect.vue";
import type { TableColumn } from "@nuxt/ui";
import Swal from "sweetalert2";
import type {
  InAppNotificationSummary,
  NotificationChannel,
  NotificationCategory,
  NotificationConsentSummary,
  NotificationDeliveryAttemptSummary,
  NotificationEventInboxSummary,
  NotificationProviderCallbackSummary,
  NotificationRequestSummary,
  NotificationTemplateSummary,
} from "@emhare/portal-shell/types/notifications";

definePageMeta({ layout: "dashboard" });
type DrawerMode = "template" | "consent" | "request";
type Recipient = { id: string; name: string; phoneNumber?: string };
const selectedRecipient = ref<Recipient>();
const api = useEmhareApi();
const toast = useToast();
const { showError } = useEmhareConfirm();
const loading = ref(false),
  saving = ref(false),
  drawerOpen = ref(false);
const loadError = ref("");
const activeDataset = ref("requests");
const drawerMode = ref<DrawerMode>("template");
const editingId = ref<string | null>(null);
const counts = ref<Record<string, number>>({});
const search = ref("");
const tables = {
  requests: useServerRegister(
    "requests",
    () => (activeDataset.value === "requests" ? {} : null),
    search,
  ),
  templates: useServerRegister(
    "templates",
    () => (activeDataset.value === "templates" ? {} : null),
    search,
  ),
  consents: useServerRegister(
    "consents",
    () => (activeDataset.value === "consents" ? {} : null),
    search,
  ),
  eventInbox: useServerRegister(
    "eventInbox",
    () => (activeDataset.value === "inbox" ? {} : null),
    search,
  ),
  providerCallbacks: useServerRegister(
    "providerCallbacks",
    () => (activeDataset.value === "callbacks" ? {} : null),
    search,
  ),
  deliveryAttempts: useServerRegister(
    "deliveryAttempts",
    () => (activeDataset.value === "attempts" ? {} : null),
    search,
  ),
  inAppNotifications: useServerRegister(
    "inAppNotifications",
    () => (activeDataset.value === "in-app" ? {} : null),
    search,
  ),
};
const currentTable = computed(
  () =>
    ({
      requests: tables.requests,
      templates: tables.templates,
      consents: tables.consents,
      inbox: tables.eventInbox,
      callbacks: tables.providerCallbacks,
      attempts: tables.deliveryAttempts,
      "in-app": tables.inAppNotifications,
    })[activeDataset.value] ?? tables.requests,
);
const templateForm = reactive({
  code: "",
  templateVersion: 1,
  name: "",
  eventType: "",
  channel: "EMAIL" as NotificationChannel,
  category: "TRANSACTIONAL" as NotificationCategory,
  locale: "en-ZW",
  subjectTemplate: "",
  bodyTemplate: "",
  expectedVersion: 0,
});
const consentForm = reactive({
  recipientUserId: "",
  recipientKey: "",
  channel: "EMAIL" as NotificationChannel,
  category: "MARKETING" as NotificationCategory,
  status: "OPTED_IN",
  source: "SELF_SERVICE",
  evidenceReference: "",
  expectedVersion: null as number | null,
});
const requestForm = reactive({
  idempotencyKey: "",
  sourceService: "operations-console",
  sourceEventId: "",
  eventType: "",
  templateCode: "",
  channel: "EMAIL" as NotificationChannel,
  locale: "en-ZW",
  recipientUserId: "",
  recipientKey: "",
  recipientAddress: "",
  priority: "NORMAL",
  scheduledAt: "",
  maxAttempts: 5,
  variablesJson: "{}",
});
const templateColumns: TableColumn<NotificationTemplateSummary>[] = [
  { accessorKey: "code", header: "Code" },
  { accessorKey: "templateVersion", header: "Version" },
  { accessorKey: "name", header: "Template" },
  { accessorKey: "eventType", header: "Event" },
  { accessorKey: "channel", header: "Channel" },
  { accessorKey: "category", header: "Category" },
  { accessorKey: "status", header: "Control state" },
  { accessorKey: "actions", header: "" },
];
const consentColumns: TableColumn<NotificationConsentSummary>[] = [
  { accessorKey: "recipientKey", header: "Recipient" },
  { accessorKey: "channel", header: "Channel" },
  { accessorKey: "category", header: "Category" },
  { accessorKey: "status", header: "Preference" },
  { accessorKey: "source", header: "Evidence source" },
  { accessorKey: "effectiveFrom", header: "Effective from" },
  { accessorKey: "actions", header: "" },
];
const requestColumns: TableColumn<NotificationRequestSummary>[] = [
  { accessorKey: "requestNumber", header: "Request" },
  { accessorKey: "eventType", header: "Event" },
  { accessorKey: "recipientAddress", header: "Recipient" },
  { accessorKey: "channel", header: "Channel" },
  { accessorKey: "priority", header: "Priority" },
  { accessorKey: "status", header: "Queue state" },
  { accessorKey: "providerDeliveryStatus", header: "Provider state" },
  { accessorKey: "attemptCount", header: "Attempts" },
  { accessorKey: "scheduledAt", header: "Scheduled" },
  { accessorKey: "actions", header: "" },
];
const attemptColumns: TableColumn<NotificationDeliveryAttemptSummary>[] = [
  { accessorKey: "notificationRequestId", header: "Request ID" },
  { accessorKey: "attemptNumber", header: "Attempt" },
  { accessorKey: "providerCode", header: "Provider" },
  { accessorKey: "outcome", header: "Outcome" },
  { accessorKey: "providerMessageId", header: "Provider reference" },
  { accessorKey: "completedAt", header: "Completed" },
  { accessorKey: "errorMessage", header: "Failure detail" },
];
const inboxColumns: TableColumn<NotificationEventInboxSummary>[] = [
  { accessorKey: "sourceService", header: "Source" },
  { accessorKey: "eventType", header: "Event" },
  { accessorKey: "status", header: "Processing state" },
  { accessorKey: "attemptCount", header: "Attempts" },
  { accessorKey: "receivedAt", header: "Received" },
  { accessorKey: "nextAttemptAt", header: "Next attempt" },
  { accessorKey: "processingError", header: "Failure detail" },
  { accessorKey: "actions", header: "" },
];
const callbackColumns: TableColumn<NotificationProviderCallbackSummary>[] = [
  { accessorKey: "providerCode", header: "Provider" },
  { accessorKey: "providerEventId", header: "Provider event" },
  { accessorKey: "providerMessageId", header: "Message reference" },
  { accessorKey: "deliveryStatus", header: "Delivery evidence" },
  { accessorKey: "occurredAt", header: "Occurred" },
  { accessorKey: "receivedAt", header: "Received" },
  { accessorKey: "errorMessage", header: "Failure detail" },
];
const inAppColumns: TableColumn<InAppNotificationSummary>[] = [
  { accessorKey: "title", header: "Notification" },
  { accessorKey: "recipientKey", header: "Recipient" },
  { accessorKey: "deliveredAt", header: "Delivered" },
  { accessorKey: "readAt", header: "Read" },
  { accessorKey: "notificationRequestId", header: "Request ID" },
];
const datasets = computed(() => [
  {
    label: "Delivery queue",
    value: "requests",
    icon: "i-lucide-send",
    badge: counts.value.requests ?? 0,
  },
  {
    label: "Event inbox",
    value: "inbox",
    icon: "i-lucide-inbox",
    badge: counts.value.eventInbox ?? 0,
  },
  {
    label: "Templates",
    value: "templates",
    icon: "i-lucide-file-code-2",
    badge: counts.value.templates ?? 0,
  },
  {
    label: "Consent preferences",
    value: "consents",
    icon: "i-lucide-shield-check",
    badge: counts.value.consents ?? 0,
  },
  {
    label: "Delivery attempts",
    value: "attempts",
    icon: "i-lucide-history",
    badge: counts.value.deliveryAttempts ?? 0,
  },
  {
    label: "Provider evidence",
    value: "callbacks",
    icon: "i-lucide-webhook",
    badge: counts.value.providerCallbacks ?? 0,
  },
  {
    label: "In-app delivery",
    value: "in-app",
    icon: "i-lucide-bell",
    badge: counts.value.inAppNotifications ?? 0,
  },
]);
const queuedCount = computed(() =>
  ["QUEUED", "PROCESSING", "RETRY_SCHEDULED"].reduce(
    (total, key) => total + (counts.value[key] ?? 0),
    0,
  ),
);
const failedCount = computed(() => counts.value.FAILED ?? 0);
const deadEventCount = computed(() => counts.value.dead ?? 0);
const suppressedCount = computed(() => counts.value.SUPPRESSED ?? 0);
const sentCount = computed(() => counts.value.SENT ?? 0);
const drawerTitle = computed(() =>
  editingId.value
    ? `Update ${title(drawerMode.value)}`
    : drawerMode.value === "request"
      ? "Queue notification"
      : `Create ${title(drawerMode.value)}`,
);
type TemplateOption = Pick<NotificationTemplateSummary, "channel" | "eventType" | "locale" | "id">;
function chooseTemplate(item?: TemplateOption) {
  if (!item) return;
  requestForm.templateCode = item.id;
  requestForm.channel = item.channel;
  requestForm.eventType = item.eventType;
  requestForm.locale = item.locale;
}
function selectRecipient(user?: Recipient) {
  selectedRecipient.value = user;
  requestForm.recipientKey = "";
  requestForm.recipientAddress = "";
  applyRequestRecipient();
}
function selectConsent(user?: Recipient) {
  if (!editingId.value) consentForm.recipientKey = user?.id ?? "";
}
watch(() => requestForm.channel, applyRequestRecipient);
const route = useRoute();
const target = route.query?.dataset;
if (typeof target === "string" && datasets.value.some((d) => d.value === target))
  activeDataset.value = target;
watch(activeDataset, () => {
  search.value = "";
  void currentTable.value.refresh();
});
onMounted(async () => {
  await load();
  const query = new URLSearchParams({
    recordKind: String(route.query?.recordKind),
    recordId: String(route.query?.recordId ?? ""),
  });
  await Promise.all([
    tables.requests.prepareAction(query, "notification-requests"),
    tables.templates.prepareAction(query, "notification-templates"),
    tables.consents.prepareAction(query, "notification-consents"),
    tables.eventInbox.prepareAction(query, "notification-event-inbox"),
  ]);
});
async function load() {
  loading.value = true;
  loadError.value = "";
  try {
    const [result] = await Promise.all([
      api.request<Record<string, number>>("/api/notifications/summary"),
      currentTable.value.refresh(),
    ]);
    counts.value = result;
  } catch (caught) {
    loadError.value = api.errorMessage(caught, "Notification operations could not be loaded.");
  } finally {
    loading.value = false;
  }
}
function applyRequestRecipient() {
  const user = selectedRecipient.value;
  if (!user || user.id !== requestForm.recipientUserId) return;
  requestForm.recipientKey = user.id;
  requestForm.recipientAddress =
    requestForm.channel === "EMAIL"
      ? user.name
      : requestForm.channel === "SMS"
        ? (user.phoneNumber ?? "")
        : user.id;
}
async function openCreate(mode: DrawerMode) {
  selectedRecipient.value = undefined;
  editingId.value = null;
  drawerMode.value = mode;
  if (mode === "template")
    Object.assign(templateForm, {
      code: "",
      templateVersion: 1,
      name: "",
      eventType: "",
      channel: "EMAIL",
      category: "TRANSACTIONAL",
      locale: "en-ZW",
      subjectTemplate: "",
      bodyTemplate: "",
      expectedVersion: 0,
    });
  if (mode === "consent")
    Object.assign(consentForm, {
      recipientUserId: "",
      recipientKey: "",
      channel: "EMAIL",
      category: "MARKETING",
      status: "OPTED_IN",
      source: "SELF_SERVICE",
      evidenceReference: "",
      expectedVersion: null,
    });
  if (mode === "request") {
    Object.assign(requestForm, {
      idempotencyKey: crypto.randomUUID(),
      sourceService: "operations-console",
      sourceEventId: "",
      eventType: "",
      templateCode: "",
      channel: "EMAIL",
      locale: "en-ZW",
      recipientUserId: "",
      recipientKey: "",
      recipientAddress: "",
      priority: "NORMAL",
      scheduledAt: "",
      maxAttempts: 5,
      variablesJson: "{}",
    });
    try {
      const first = await requestRegisterPage<TemplateOption>(api, "templates", { size: 1 }, true);
      chooseTemplate(first.items[0]);
      loadError.value = "";
    } catch (error) {
      loadError.value = api.errorMessage(error);
      return;
    }
  }
  drawerOpen.value = true;
}
function editTemplate(item: NotificationTemplateSummary) {
  drawerMode.value = "template";
  editingId.value = item.id;
  Object.assign(templateForm, {
    ...item,
    subjectTemplate: item.subjectTemplate ?? "",
    expectedVersion: item.version,
  });
  drawerOpen.value = true;
}
function editConsent(item: NotificationConsentSummary) {
  drawerMode.value = "consent";
  editingId.value = item.id;
  Object.assign(consentForm, {
    ...item,
    recipientUserId: item.recipientUserId ?? "",
    evidenceReference: item.evidenceReference ?? "",
    expectedVersion: item.version,
  });
  drawerOpen.value = true;
}
async function saveDrawer() {
  saving.value = true;
  try {
    if (drawerMode.value === "template") {
      if (editingId.value)
        await api.request(`/api/notifications/templates/${editingId.value}`, {
          method: "PUT",
          body: {
            name: templateForm.name,
            eventType: templateForm.eventType,
            category: templateForm.category,
            subjectTemplate: templateForm.subjectTemplate || null,
            bodyTemplate: templateForm.bodyTemplate,
            expectedVersion: templateForm.expectedVersion,
          },
        });
      else
        await api.request("/api/notifications/templates", {
          method: "POST",
          body: { ...templateForm, subjectTemplate: templateForm.subjectTemplate || null },
        });
    }
    if (drawerMode.value === "consent")
      await api.request("/api/notifications/consents", {
        method: "POST",
        body: {
          ...consentForm,
          recipientUserId: consentForm.recipientUserId || null,
          evidenceReference: consentForm.evidenceReference || null,
        },
      });
    if (drawerMode.value === "request") {
      let variables: Record<string, string>;
      try {
        variables = JSON.parse(requestForm.variablesJson);
      } catch {
        throw new Error("Template variables must be a valid JSON object.");
      }
      await api.request("/api/notifications/requests", {
        method: "POST",
        body: {
          ...requestForm,
          templateCode: requestForm.templateCode.split(":")[0],
          sourceEventId: requestForm.sourceEventId || null,
          recipientUserId: requestForm.recipientUserId || null,
          scheduledAt: requestForm.scheduledAt
            ? new Date(requestForm.scheduledAt).toISOString()
            : null,
          variables,
        },
      });
    }
    drawerOpen.value = false;
    toast.add({
      title: "Notification record saved",
      color: "success",
      icon: "i-lucide-circle-check",
    });
    await load();
  } catch (error) {
    await showError("Notification record was not saved", api.errorMessage(error));
  } finally {
    saving.value = false;
  }
}
async function transitionTemplate(
  item: NotificationTemplateSummary,
  targetStatus: "ACTIVE" | "RETIRED",
) {
  const result = await Swal.fire({
    title: `${title(targetStatus)} notification template`,
    input: "textarea",
    inputLabel: "Decision evidence",
    inputPlaceholder: "Record the review, authority, and reason…",
    showCancelButton: true,
    confirmButtonText: title(targetStatus),
    confirmButtonColor: "var(--color-uzazure-600)",
    inputValidator: (value) => (value.trim() ? undefined : "Decision evidence is required."),
  });
  if (!result.isConfirmed) return;
  try {
    await api.request(`/api/notifications/templates/${item.id}/transition`, {
      method: "POST",
      body: { targetStatus, reason: result.value, expectedVersion: item.version },
    });
    await load();
  } catch (error) {
    await showError("Template transition failed", api.errorMessage(error));
  }
}
async function requestAction(item: NotificationRequestSummary, action: "retry" | "cancel") {
  const result = await Swal.fire({
    title: `${title(action)} notification`,
    input: "textarea",
    inputLabel: "Operational evidence",
    showCancelButton: true,
    confirmButtonText: title(action),
    confirmButtonColor: action === "cancel" ? "#b91c1c" : "var(--color-uzazure-600)",
    inputValidator: (value) => (value.trim() ? undefined : "A reason is required."),
  });
  if (!result.isConfirmed) return;
  try {
    await api.request(`/api/notifications/requests/${item.id}/${action}`, {
      method: "POST",
      body: { reason: result.value, expectedVersion: item.version },
    });
    await load();
  } catch (error) {
    await showError("Notification action failed", api.errorMessage(error));
  }
}
async function retryEvent(item: NotificationEventInboxSummary) {
  const result = await Swal.fire({
    title: "Retry notification event",
    input: "textarea",
    inputLabel: "Operational evidence",
    inputPlaceholder: "Record the investigation, corrective action, and retry authority…",
    showCancelButton: true,
    confirmButtonText: "Retry event",
    confirmButtonColor: "var(--color-uzazure-600)",
    inputValidator: (value) =>
      value.trim().length >= 10 ? undefined : "Provide at least 10 characters of retry evidence.",
  });
  if (!result.isConfirmed) return;
  try {
    await api.request(`/api/notifications/event-inbox/${item.id}/retry`, {
      method: "POST",
      body: { reason: result.value, expectedVersion: item.version },
    });
    await load();
  } catch (error) {
    await showError("Notification event retry failed", api.errorMessage(error));
  }
}
function title(value: string) {
  return value
    .replaceAll("-", "_")
    .split("_")
    .map((part) => part.charAt(0).toUpperCase() + part.slice(1).toLowerCase())
    .join(" ");
}
function formatDateTime(value: string | null) {
  return value
    ? new Intl.DateTimeFormat("en-ZW", { dateStyle: "medium", timeStyle: "short" }).format(
        new Date(value),
      )
    : "—";
}
function tone(status: string): "success" | "warning" | "error" | "neutral" | "primary" {
  return ["ACTIVE", "SENT", "OPTED_IN", "PROCESSED", "DELIVERED"].includes(status)
    ? "success"
    : ["DRAFT", "QUEUED", "RETRY_SCHEDULED", "PROCESSING", "ACCEPTED", "RECEIVED"].includes(status)
      ? "warning"
      : ["FAILED", "PERMANENT_FAILURE", "OPTED_OUT", "DEAD", "BOUNCED"].includes(status)
        ? "error"
        : "neutral";
}

const { bind: bindCompactAction, bindWorkflow } = useCompactRegisterAction();
bindCompactAction(
  "notification-templates",
  () => tables.templates.actionItems,
  { edit: editTemplate },
  () => {
    activeDataset.value = "templates";
  },
);
bindCompactAction(
  "notification-consents",
  () => tables.consents.actionItems,
  { edit: editConsent },
  () => {
    activeDataset.value = "consents";
  },
);

bindWorkflow(
  "notification-templates",
  () => tables.templates.actionItems,
  {
    activate: (record) => transitionTemplate(record, "ACTIVE"),
    retire: (record) => transitionTemplate(record, "RETIRED"),
  },
  undefined,
  () => {
    activeDataset.value = "templates";
  },
);
bindWorkflow(
  "notification-requests",
  () => tables.requests.actionItems,
  {
    retry: (record) => requestAction(record, "retry"),
    cancel: (record) => requestAction(record, "cancel"),
  },
  undefined,
  () => {
    activeDataset.value = "requests";
  },
);
bindWorkflow(
  "notification-event-inbox",
  () => tables.eventInbox.actionItems,
  { retry: retryEvent },
  undefined,
  () => {
    activeDataset.value = "inbox";
  },
);
</script>

<template>
  <UDashboardPanel id="notifications"
    ><template #header
      ><UDashboardNavbar title="Notifications"
        ><template #leading><UDashboardSidebarCollapse /></template
        ><template #right
          ><UButton
            label="Refresh"
            icon="i-lucide-refresh-cw"
            color="neutral"
            variant="outline"
            :loading="loading || currentTable.loading"
            @click="load" /></template></UDashboardNavbar></template
    ><template #body
      ><div class="space-y-5">
        <div class="grid gap-3 sm:grid-cols-2 xl:grid-cols-5">
          <EmhareKpiCard
            label="In delivery queue"
            :value="queuedCount"
            icon="i-lucide-send"
            tone="primary"
          /><EmhareKpiCard
            label="Sent"
            :value="sentCount"
            icon="i-lucide-circle-check"
            tone="success"
          /><EmhareKpiCard
            label="Failed deliveries"
            :value="failedCount"
            icon="i-lucide-circle-alert"
            :tone="failedCount ? 'warning' : 'neutral'"
          /><EmhareKpiCard
            label="Dead events"
            :value="deadEventCount"
            icon="i-lucide-inbox"
            :tone="deadEventCount ? 'error' : 'neutral'"
          /><EmhareKpiCard
            label="Consent suppressed"
            :value="suppressedCount"
            icon="i-lucide-shield-off"
            tone="neutral"
          />
        </div>
        <UAlert
          color="primary"
          variant="soft"
          icon="i-lucide-shield-check"
          title="Delivery is independent of business state"
          description="Business workflows enqueue notifications idempotently. Provider failures are retried and audited without silently rolling back or advancing the originating business decision."
        />
        <UAlert
          v-if="loadError || currentTable.error"
          color="error"
          variant="soft"
          icon="i-lucide-circle-alert"
          title="Notifications unavailable"
          :description="loadError || currentTable.error"
        />
        <UInput
          v-model="search"
          placeholder="Search this register"
          aria-label="Search this register"
        />
        <UTabs
          v-model="activeDataset"
          :items="datasets"
          :content="false"
          color="primary"
          variant="pill"
        />
        <EmhareRegisterPanel
          v-if="activeDataset === 'requests'"
          title="Notification delivery queue"
          description="Rendered, recipient-specific delivery records with idempotency, retry, and provider evidence."
          :record-count="tables.requests.total"
          ><template #actions
            ><EmhareGuidedActionButton
              label="Queue notification"
              icon="i-lucide-plus"
              guidance-title="Notification template setup required"
              :guidance-instructions="
                counts.active
                  ? []
                  : [
                      'Create and activate at least one notification template before queueing a delivery.',
                    ]
              "
              guidance-action-label="Open Templates"
              @guidance-action="activeDataset = 'templates'"
              @click="openCreate('request')" /></template
          ><EmharePaginatedTable
            record-kind="notification-requests"
            record-column="requestNumber"
            v-bind="tables.requests.table"
            :data="tables.requests.items"
            :columns="requestColumns"
            :loading="loading || currentTable.loading"
            ><template #priority-cell="{ row }"
              ><EmhareStatusPill
                :label="title(row.original.priority)"
                :tone="
                  row.original.priority === 'URGENT'
                    ? 'error'
                    : row.original.priority === 'HIGH'
                      ? 'warning'
                      : 'neutral'
                " /></template
            ><template #status-cell="{ row }"
              ><EmhareStatusPill
                :label="title(row.original.status)"
                :tone="tone(row.original.status)" /></template
            ><template #providerDeliveryStatus-cell="{ row }"
              ><EmhareStatusPill
                v-if="row.original.providerDeliveryStatus"
                :label="title(row.original.providerDeliveryStatus)"
                :tone="tone(row.original.providerDeliveryStatus)"
              /><span v-else class="text-muted">—</span></template
            ><template #attemptCount-cell="{ row }"
              >{{ row.original.attemptCount }} / {{ row.original.maxAttempts }}</template
            ><template #scheduledAt-cell="{ row }">{{
              formatDateTime(row.original.scheduledAt)
            }}</template
            ><template #actions-cell="{ row }"
              ><div class="flex justify-end gap-1">
                <UButton
                  v-if="row.original.status === 'FAILED'"
                  label="Retry"
                  size="xs"
                  icon="i-lucide-refresh-cw"
                  @click="requestAction(row.original, 'retry')"
                /><UButton
                  v-if="
                    ['QUEUED', 'RETRY_SCHEDULED', 'SUPPRESSED', 'FAILED'].includes(
                      row.original.status,
                    )
                  "
                  label="Cancel"
                  size="xs"
                  color="error"
                  variant="ghost"
                  @click="requestAction(row.original, 'cancel')"
                /></div></template></EmharePaginatedTable
        ></EmhareRegisterPanel>
        <EmhareRegisterPanel
          v-if="activeDataset === 'inbox'"
          title="Integration event inbox"
          description="Durable notification intents received from business-service outboxes. Dead events require investigated, audited operator recovery."
          :record-count="tables.eventInbox.total"
          ><EmharePaginatedTable
            record-kind="notification-event-inbox"
            record-column="sourceService"
            v-bind="tables.eventInbox.table"
            :data="tables.eventInbox.items"
            :columns="inboxColumns"
            :loading="loading || currentTable.loading"
            ><template #status-cell="{ row }"
              ><EmhareStatusPill
                :label="title(row.original.status)"
                :tone="tone(row.original.status)" /></template
            ><template #attemptCount-cell="{ row }"
              >{{ row.original.attemptCount }} / {{ row.original.maxAttempts }}</template
            ><template #receivedAt-cell="{ row }">{{
              formatDateTime(row.original.receivedAt)
            }}</template
            ><template #nextAttemptAt-cell="{ row }">{{
              formatDateTime(row.original.nextAttemptAt)
            }}</template
            ><template #actions-cell="{ row }"
              ><div class="flex justify-end">
                <UButton
                  v-if="row.original.status === 'DEAD'"
                  label="Retry"
                  size="xs"
                  icon="i-lucide-refresh-cw"
                  @click="retryEvent(row.original)"
                /></div></template></EmharePaginatedTable
        ></EmhareRegisterPanel>
        <EmhareRegisterPanel
          v-if="activeDataset === 'templates'"
          title="Notification templates"
          description="Versioned channel templates with independent maker-checker activation."
          :record-count="tables.templates.total"
          ><template #actions
            ><UButton
              label="Prepare template"
              icon="i-lucide-plus"
              @click="openCreate('template')" /></template
          ><EmharePaginatedTable
            record-kind="notification-templates"
            record-column="name"
            v-bind="tables.templates.table"
            :data="tables.templates.items"
            :columns="templateColumns"
            :loading="loading || currentTable.loading"
            ><template #channel-cell="{ row }">{{ title(row.original.channel) }}</template
            ><template #category-cell="{ row }">{{ title(row.original.category) }}</template
            ><template #status-cell="{ row }"
              ><EmhareStatusPill
                :label="title(row.original.status)"
                :tone="tone(row.original.status)" /></template
            ><template #actions-cell="{ row }"
              ><div class="flex justify-end gap-1">
                <UButton
                  v-if="row.original.status === 'DRAFT'"
                  label="Edit"
                  size="xs"
                  icon="i-lucide-pencil"
                  color="neutral"
                  variant="ghost"
                  @click="editTemplate(row.original)"
                /><UButton
                  v-if="row.original.status === 'DRAFT'"
                  label="Activate"
                  size="xs"
                  icon="i-lucide-stamp"
                  @click="transitionTemplate(row.original, 'ACTIVE')"
                /><UButton
                  v-if="row.original.status === 'ACTIVE'"
                  label="Retire"
                  size="xs"
                  icon="i-lucide-archive"
                  color="neutral"
                  variant="ghost"
                  @click="transitionTemplate(row.original, 'RETIRED')"
                /></div></template></EmharePaginatedTable
        ></EmhareRegisterPanel>
        <EmhareRegisterPanel
          v-if="activeDataset === 'consents'"
          title="Consent preferences"
          description="Recipient, channel, and category-specific evidence. Marketing requires explicit opt-in."
          :record-count="tables.consents.total"
          ><template #actions
            ><UButton
              label="Record preference"
              icon="i-lucide-plus"
              @click="openCreate('consent')" /></template
          ><EmharePaginatedTable
            record-kind="notification-consents"
            record-column="recipientKey"
            v-bind="tables.consents.table"
            :data="tables.consents.items"
            :columns="consentColumns"
            :loading="loading || currentTable.loading"
            ><template #channel-cell="{ row }">{{ title(row.original.channel) }}</template
            ><template #category-cell="{ row }">{{ title(row.original.category) }}</template
            ><template #status-cell="{ row }"
              ><EmhareStatusPill
                :label="title(row.original.status)"
                :tone="tone(row.original.status)" /></template
            ><template #effectiveFrom-cell="{ row }">{{
              formatDateTime(row.original.effectiveFrom)
            }}</template
            ><template #actions-cell="{ row }"
              ><UButton
                label="Update"
                size="xs"
                icon="i-lucide-pencil"
                color="neutral"
                variant="ghost"
                @click="editConsent(row.original)" /></template></EmharePaginatedTable
        ></EmhareRegisterPanel>
        <EmhareRegisterPanel
          v-if="activeDataset === 'attempts'"
          title="Delivery attempt evidence"
          description="Append-only provider attempts retained for operational audit and failure analysis."
          :record-count="tables.deliveryAttempts.total"
          ><EmharePaginatedTable
            record-kind="notification-delivery-attempts"
            record-column="notificationRequestId"
            v-bind="tables.deliveryAttempts.table"
            :data="tables.deliveryAttempts.items"
            :columns="attemptColumns"
            :loading="loading || currentTable.loading"
            ><template #outcome-cell="{ row }"
              ><EmhareStatusPill
                :label="title(row.original.outcome)"
                :tone="tone(row.original.outcome)" /></template
            ><template #completedAt-cell="{ row }">{{
              formatDateTime(row.original.completedAt)
            }}</template></EmharePaginatedTable
          ></EmhareRegisterPanel
        >
        <EmhareRegisterPanel
          v-if="activeDataset === 'callbacks'"
          title="Provider delivery evidence"
          description="Signature-verified, append-only callbacks linked to the original notification request without rewriting its originating business workflow."
          :record-count="tables.providerCallbacks.total"
          ><EmharePaginatedTable
            record-kind="notification-provider-callbacks"
            record-column="providerCode"
            v-bind="tables.providerCallbacks.table"
            :data="tables.providerCallbacks.items"
            :columns="callbackColumns"
            :loading="loading || currentTable.loading"
            ><template #deliveryStatus-cell="{ row }"
              ><EmhareStatusPill
                :label="title(row.original.deliveryStatus)"
                :tone="tone(row.original.deliveryStatus)" /></template
            ><template #occurredAt-cell="{ row }">{{
              formatDateTime(row.original.occurredAt)
            }}</template
            ><template #receivedAt-cell="{ row }">{{
              formatDateTime(row.original.receivedAt)
            }}</template></EmharePaginatedTable
          ></EmhareRegisterPanel
        >
        <EmhareRegisterPanel
          v-if="activeDataset === 'in-app'"
          title="In-app delivery register"
          description="Recipient-owned messages delivered to the authenticated user inbox with read evidence and optimistic locking."
          :record-count="tables.inAppNotifications.total"
          ><EmharePaginatedTable
            record-kind="in-app-notifications"
            record-column="title"
            v-bind="tables.inAppNotifications.table"
            :data="tables.inAppNotifications.items"
            :columns="inAppColumns"
            :loading="loading || currentTable.loading"
            ><template #deliveredAt-cell="{ row }">{{
              formatDateTime(row.original.deliveredAt)
            }}</template
            ><template #readAt-cell="{ row }"
              ><EmhareStatusPill
                v-if="row.original.readAt"
                label="Read"
                tone="success" /><EmhareStatusPill
                v-else
                label="Unread"
                tone="warning" /></template></EmharePaginatedTable
        ></EmhareRegisterPanel></div></template
  ></UDashboardPanel>
  <EmhareRecordDrawer
    v-model:open="drawerOpen"
    presentation="page"
    :title="drawerTitle"
    description="Complete the controlled record. State changes preserve optimistic-lock and audit evidence."
    :busy="saving"
    @submit="saveDrawer"
  >
    <div v-if="drawerMode === 'template'" class="grid gap-4 sm:grid-cols-2">
      <UAlert
        color="warning"
        variant="soft"
        icon="i-lucide-shield-check"
        title="Maker-checker controlled"
        description="The preparer may activate this template with a Sysadmin override."
        class="sm:col-span-2"
      /><UFormField label="Code" required
        ><UInput v-model="templateForm.code" :readonly="!!editingId" class="w-full" /></UFormField
      ><UFormField label="Version" required
        ><UInput
          v-model.number="templateForm.templateVersion"
          type="number"
          min="1"
          :readonly="!!editingId"
          class="w-full" /></UFormField
      ><UFormField label="Name" required class="sm:col-span-2"
        ><UInput v-model="templateForm.name" class="w-full" /></UFormField
      ><UFormField label="Event type" required
        ><UInput v-model="templateForm.eventType" class="w-full" /></UFormField
      ><UFormField label="Locale" required
        ><UInput v-model="templateForm.locale" :readonly="!!editingId" class="w-full" /></UFormField
      ><UFormField label="Channel" required
        ><USelect
          v-model="templateForm.channel"
          :items="['EMAIL', 'SMS', 'IN_APP'].map((value) => ({ label: title(value), value }))"
          value-key="value"
          :disabled="!!editingId"
          class="w-full" /></UFormField
      ><UFormField label="Category" required
        ><USelect
          v-model="templateForm.category"
          :items="
            ['TRANSACTIONAL', 'WORKFLOW', 'SECURITY', 'MARKETING'].map((value) => ({
              label: title(value),
              value,
            }))
          "
          value-key="value"
          class="w-full" /></UFormField
      ><UFormField label="Subject template" hint="Email only" class="sm:col-span-2"
        ><UInput v-model="templateForm.subjectTemplate" class="w-full" /></UFormField
      ><UFormField
        label="Body template"
        description="Use {{variableName}} placeholders. Every placeholder must be supplied by the event."
        required
        class="sm:col-span-2"
        ><UTextarea v-model="templateForm.bodyTemplate" :rows="8" class="w-full font-mono"
      /></UFormField>
    </div>
    <div v-else-if="drawerMode === 'consent'" class="grid gap-4 sm:grid-cols-2">
      <UFormField
        label="Recipient user"
        description="Select a governed user when this preference belongs to an eMhare identity."
        class="sm:col-span-2"
        ><EmhareRemoteSelect
          aria-label="Recipient user"
          resource="users"
          :params="{ status: 'ACTIVE' }"
          v-model="consentForm.recipientUserId"
          @selected="selectConsent"
          :disabled="!!editingId" /></UFormField
      ><UFormField label="Recipient key" required class="sm:col-span-2"
        ><UInput
          v-model="consentForm.recipientKey"
          :readonly="!!editingId"
          class="w-full"
          placeholder="email, phone, or user key" /></UFormField
      ><UFormField label="Channel" required
        ><USelect
          v-model="consentForm.channel"
          :items="['EMAIL', 'SMS', 'IN_APP'].map((value) => ({ label: title(value), value }))"
          value-key="value"
          :disabled="!!editingId"
          class="w-full" /></UFormField
      ><UFormField label="Category" required
        ><USelect
          v-model="consentForm.category"
          :items="
            ['TRANSACTIONAL', 'WORKFLOW', 'SECURITY', 'MARKETING'].map((value) => ({
              label: title(value),
              value,
            }))
          "
          value-key="value"
          :disabled="!!editingId"
          class="w-full" /></UFormField
      ><UFormField label="Preference" required
        ><USelect
          v-model="consentForm.status"
          :items="
            ['OPTED_IN', 'OPTED_OUT', 'NOT_REQUIRED'].map((value) => ({
              label: title(value),
              value,
            }))
          "
          value-key="value"
          class="w-full" /></UFormField
      ><UFormField label="Evidence source" required
        ><UInput v-model="consentForm.source" class="w-full" /></UFormField
      ><UFormField label="Evidence reference" class="sm:col-span-2"
        ><UInput v-model="consentForm.evidenceReference" class="w-full"
      /></UFormField>
    </div>
    <div v-else class="grid gap-4 sm:grid-cols-2">
      <UFormField label="Active template" required class="sm:col-span-2"
        ><EmhareRemoteSelect
          resource="templates"
          v-model="requestForm.templateCode"
          @selected="chooseTemplate" /></UFormField
      ><UFormField
        label="Recipient user"
        :required="requestForm.channel === 'IN_APP'"
        description="Selecting a governed user fills the stable recipient key and channel address."
        class="sm:col-span-2"
        ><EmhareRemoteSelect
          aria-label="Recipient user"
          resource="users"
          :params="{ status: 'ACTIVE', contact: true }"
          v-model="requestForm.recipientUserId"
          @selected="selectRecipient" /></UFormField
      ><UFormField label="Recipient key" required
        ><UInput v-model="requestForm.recipientKey" class="w-full" /></UFormField
      ><UFormField label="Delivery address" required
        ><UInput v-model="requestForm.recipientAddress" class="w-full" /></UFormField
      ><UFormField label="Priority" required
        ><USelect
          v-model="requestForm.priority"
          :items="
            ['LOW', 'NORMAL', 'HIGH', 'URGENT'].map((value) => ({ label: title(value), value }))
          "
          value-key="value"
          class="w-full" /></UFormField
      ><UFormField label="Scheduled at"
        ><UInput
          v-model="requestForm.scheduledAt"
          type="datetime-local"
          class="w-full" /></UFormField
      ><UFormField label="Idempotency key" required class="sm:col-span-2"
        ><UInput v-model="requestForm.idempotencyKey" class="w-full font-mono" /></UFormField
      ><UFormField label="Template variables (JSON)" required class="sm:col-span-2"
        ><UTextarea v-model="requestForm.variablesJson" :rows="7" class="w-full font-mono"
      /></UFormField>
    </div>
  </EmhareRecordDrawer>
</template>
