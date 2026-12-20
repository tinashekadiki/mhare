<!-- Author: Tinashe K -->
<script setup lang="ts">
import { onMounted, ref } from "vue";
import type { InAppNotificationSummary } from "../../types/notifications";
import {
  collectionQuery,
  collectionParams,
  requestRegisterPage,
  type CollectionQuery,
} from "../../utils/register-page";
import EmhareCollectionControls from "../tables/EmhareCollectionControls.vue";

const api = useEmhareApi();
const endpoint = "/api/notifications/my-inbox";
const query = ref(collectionQuery("deliveredAt"));
const unread = ref(0);
const total = ref(0);
const items = ref<InAppNotificationSummary[]>([]);
const error = ref("");
const loading = ref(false);
const saving = ref(false);
let sequence = 0;
const timestamp = new Intl.DateTimeFormat("en-ZW", { dateStyle: "medium", timeStyle: "short" });
onMounted(async () => {
  try {
    const count = await api.request<number>(endpoint + "/unread-count");
    if (!sequence) unread.value = count;
  } catch {
    unread.value = 0;
  }
});
async function load(next: CollectionQuery) {
  const ticket = ++sequence;
  loading.value = true;
  error.value = "";
  try {
    const page = await requestRegisterPage<InAppNotificationSummary>(api, endpoint, {
      ...collectionParams(next),
      "filter.status": undefined,
      "filter.state": next.status === "ALL" ? undefined : next.status,
    });
    if (ticket !== sequence) return;
    query.value = next;
    total.value = page.totalElements;
    items.value = page.items;
  } catch (reason) {
    if (ticket === sequence)
      error.value = api.errorMessage(reason, "Notifications could not be loaded.");
  } finally {
    if (ticket === sequence) loading.value = false;
  }
}
async function read(item: InAppNotificationSummary) {
  if (item.readAt || saving.value) return;
  saving.value = true;
  try {
    const updated = await api.request<InAppNotificationSummary>(
      endpoint + "/" + item.id + "/read",
      { method: "PATCH", body: { expectedVersion: item.version } },
    );
    unread.value = Math.max(0, unread.value - 1);
    if (query.value.status === "UNREAD") await load({ ...query.value, page: 0 });
    else items.value = items.value.map((row) => (row.id === updated.id ? updated : row));
  } catch (reason) {
    error.value = api.errorMessage(reason, "Notification could not be marked read.");
  } finally {
    saving.value = false;
  }
}
</script>
<template>
  <UPopover @update:open="(open) => open && load(query)">
    <UButton
      icon="i-lucide-bell"
      color="neutral"
      variant="ghost"
      :label="unread ? String(unread) : undefined"
      aria-label="Notifications"
    />
    <template #content>
      <section class="max-h-[75vh] w-[min(94vw,38rem)] overflow-auto p-3">
        <EmhareCollectionControls
          label="notifications"
          :query="query"
          :total="total"
          :fields="{ deliveredAt: 'delivery time', title: 'title' }"
          :statuses="['UNREAD', 'READ']"
          @change="load"
        />
        <p v-if="loading" role="status">Loading notifications…</p>
        <div v-else-if="error" role="alert">
          {{ error }} <UButton label="Retry" @click="load(query)" />
        </div>
        <p v-else-if="!items.length" class="p-3 text-muted">No notifications</p>
        <button
          v-for="item in items"
          v-else
          :key="item.id"
          type="button"
          data-message
          class="block w-full border-b border-muted p-3 text-left hover:bg-elevated"
          :class="item.readAt ? 'text-muted' : 'text-primary'"
          @click="read(item)"
        >
          <strong>{{ item.title || "Notification" }}</strong>
          <span class="ml-2 text-xs text-muted">{{
            timestamp.format(new Date(item.deliveredAt))
          }}</span>
          <span class="mt-1 block text-sm">{{ item.body }}</span>
        </button>
      </section>
    </template>
  </UPopover>
</template>
