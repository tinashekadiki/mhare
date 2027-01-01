<script setup lang="ts">
// Author: Tinashe K
import EmhareDeliveryDefaults from "@emhare/portal-shell/components/domain/notifications/EmhareDeliveryDefaults.vue";
import EmhareRowAction from "@emhare/portal-shell/components/actions/EmhareRowAction.vue";
import {
  providerNames,
  type ChannelSettings,
} from "@emhare/portal-shell/types/notification-defaults";
definePageMeta({ layout: "dashboard" });
const api = useEmhareApi();
const rows = ref<ChannelSettings[]>([]);
const busy = ref(false);
const errorMessage = ref("");
const modes = { DEFAULT: "Deployment default", CUSTOM: "Custom", DISABLED: "Disabled" };
const columns = [
  { accessorKey: "channel", header: "Channel" },
  { accessorKey: "mode", header: "Mode" },
  { accessorKey: "provider", header: "Provider" },
  { accessorKey: "endpoint", header: "Server" },
  { accessorKey: "sender", header: "Sender" },
  { id: "actions", header: "Actions" },
];
const selected = ref<ChannelSettings>();
const action = ref<"View" | "Configure" | "Test">("View");
function name(row: ChannelSettings) {
  return row.channel === "EMAIL" ? "Email" : "SMS";
}
function modeName(row: ChannelSettings) {
  return modes[row.mode];
}
function providerName(row: ChannelSettings) {
  return providerNames[row.provider];
}
function canTest(row: ChannelSettings) {
  return row.provider === "SMTP" || row.provider === "SMS_HTTPS";
}
function open(row: ChannelSettings, operation: typeof action.value) {
  action.value = operation;
  selected.value = row;
}
function saved(row: ChannelSettings) {
  rows.value = rows.value.map((item) => (item.channel === row.channel ? row : item));
  selected.value = row;
}
async function load() {
  busy.value = true;
  errorMessage.value = "";
  try {
    const results = await Promise.allSettled(
      ["EMAIL", "SMS"].map((channel) =>
        api.request<ChannelSettings>("/api/notifications/defaults/" + channel),
      ),
    );
    rows.value = results.flatMap((result) => {
      if (result.status === "fulfilled") return [result.value];
      errorMessage.value = api.errorMessage(result.reason, "Could not load delivery defaults.");
      return [];
    });
  } finally {
    busy.value = false;
  }
}
onMounted(load);
</script>
<template>
  <UDashboardPanel id="notification-defaults">
    <template #header
      ><UDashboardNavbar title="Email and SMS defaults"
        ><template #right>
          <UButton
            label="Refresh"
            icon="i-lucide-refresh-cw"
            color="neutral"
            variant="outline"
            :loading="busy"
            @click="load"
          /> </template></UDashboardNavbar
    ></template>
    <template #body>
      <p v-if="errorMessage" role="alert" class="text-sm text-error">{{ errorMessage }}</p>
      <section class="emhare-panel min-w-0 overflow-hidden" aria-label="Delivery channels">
        <EmharePaginatedTable
          report="channels"
          :columns="columns"
          :data="rows"
          :loading="busy"
          aria-label="Notification delivery defaults"
        >
          <template #toolbar
            ><div class="mr-auto min-w-0 px-2">
              <h2 class="font-semibold text-highlighted">Delivery channels</h2>
              <p class="text-sm text-muted">
                Changes apply to queued messages and retries. Keycloak manages sign-in emails
                separately.
              </p>
            </div></template
          >
          <template #channel-cell="{ row: { original: item } }"
            ><span class="font-semibold">{{ name(item) }}</span></template
          >
          <template #mode-cell="{ row: { original: item } }">{{ modeName(item) }}</template>
          <template #provider-cell="{ row: { original: item } }"
            ><EmhareStatusPill
              :label="providerName(item)"
              :tone="canTest(item) ? 'success' : 'neutral'"
          /></template>
          <template #endpoint-cell="{ row: { original: item } }"
            ><span class="block max-w-64 truncate" :title="item.endpoint">{{
              item.endpoint || "—"
            }}</span></template
          >
          <template #sender-cell="{ row: { original: item } }">{{ item.sender || "—" }}</template>
          <template #actions-cell="{ row: { original: item } }">
            <div class="flex items-center justify-end gap-1">
              <UButton
                label="Test"
                size="xs"
                variant="outline"
                :aria-label="'Test ' + name(item)"
                :disabled="!canTest(item)"
                @click="open(item, 'Test')"
              />
              <EmhareRowAction
                label="View"
                :aria-label="'View ' + name(item)"
                icon="i-lucide-eye"
                @click="open(item, 'View')"
              />
              <EmhareRowAction
                label="Configure"
                :aria-label="'Configure ' + name(item)"
                icon="i-lucide-sliders-horizontal"
                @click="open(item, 'Configure')"
              />
            </div>
          </template>
        </EmharePaginatedTable>
      </section>
    </template>
  </UDashboardPanel>
  <EmhareRecordDrawer
    v-if="selected"
    :open="true"
    :title="action + ' ' + name(selected)"
    @update:open="selected = undefined"
  >
    <dl v-if="action === 'View'" class="grid grid-cols-2 gap-3 text-sm">
      <dt>Mode</dt>
      <dd>{{ modes[selected.mode] }}</dd>
      <dt>Provider</dt>
      <dd>{{ providerNames[selected.provider] }}</dd>
      <dt>Server</dt>
      <dd class="break-all">{{ selected.endpoint || "—" }}</dd>
      <dt>Sender</dt>
      <dd class="break-all">{{ selected.sender || "—" }}</dd>
      <template v-if="selected.channel === 'EMAIL'">
        <dt>Port</dt>
        <dd>{{ selected.port || "—" }}</dd>
        <dt>Encryption</dt>
        <dd>{{ selected.security || "—" }}</dd>
        <dt>SMTP username</dt>
        <dd class="break-all">{{ selected.username || "—" }}</dd>
        <dt>Sender name</dt>
        <dd>{{ selected.displayName || "—" }}</dd>
      </template>
      <dt>Custom credential</dt>
      <dd>{{ selected.credentialStored ? "Stored" : "None" }}</dd>
    </dl>
    <EmhareDeliveryDefaults
      v-else
      :settings="selected"
      :testing="action === 'Test'"
      @saved="saved"
    />
    <template #footer
      ><UButton
        class="ml-auto"
        color="neutral"
        variant="outline"
        label="Close"
        @click="selected = undefined"
    /></template>
  </EmhareRecordDrawer>
</template>
