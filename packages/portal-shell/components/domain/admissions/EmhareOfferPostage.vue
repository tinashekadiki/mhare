<script setup lang="ts">
// Author: Tinashe K
import type { AdmissionsOfferPublication } from "../../../types/admissions";

const props = defineProps<{
  offerId: string;
  publication: AdmissionsOfferPublication;
  address?: string | null;
  canRecord: boolean;
}>();
const emit = defineEmits<{ saved: [] }>();
const api = useEmhareApi();
const { showError } = useEmhareConfirm();
const busy = ref(false);
const entry = ref<{
  requestId: string;
  recipientAddress: string;
  trackingReference: string;
  postedAt: string;
} | null>(null);
function begin() {
  const now = new Date();
  const localTime = new Date(now.valueOf() - now.getTimezoneOffset() * 60000);
  entry.value = {
    requestId: crypto.randomUUID(),
    recipientAddress: props.address ?? "",
    trackingReference: "",
    postedAt: localTime.toISOString().slice(0, 19),
  };
}
async function save() {
  if (!entry.value || busy.value || !props.canRecord) return;
  const record = entry.value;
  busy.value = true;
  try {
    await api.request(
      `/api/admissions/offers/${props.offerId}/publications/${props.publication.id}/postal-dispatches`,
      { method: "POST", body: { ...record, postedAt: new Date(record.postedAt).toISOString() } },
    );
    entry.value = null;
    emit("saved");
  } catch (error) {
    await showError("Postage could not be recorded", api.errorMessage(error));
  } finally {
    busy.value = false;
  }
}
</script>
<template>
  <section
    v-if="canRecord || publication.postalDispatches?.length"
    class="space-y-2 rounded-lg border border-default p-3"
  >
    <h3 class="font-semibold">Postal dispatch · publication {{ publication.sequence }}</h3>
    <ul v-if="publication.postalDispatches?.length" class="space-y-2 text-sm">
      <li v-for="dispatch in publication.postalDispatches" :key="dispatch.id">
        {{ new Date(dispatch.postedAt).toLocaleString() }} · {{ dispatch.recipientAddress }}
        <span v-if="dispatch.trackingReference"> · {{ dispatch.trackingReference }}</span>
        <span class="block text-muted">Recorded by {{ dispatch.recordedByUserId }}</span>
      </li>
    </ul>
    <UButton v-if="canRecord && !entry" label="Record postage" variant="outline" @click="begin" />
    <div v-if="canRecord && entry" class="grid gap-3 sm:grid-cols-2">
      <EmhareFormField
        v-model="entry.recipientAddress"
        label="Recipient and postal address"
        required
      />
      <EmhareFormField v-model="entry.trackingReference" label="Tracking reference (optional)" />
      <label class="space-y-1 text-sm font-medium"
        >Date and time posted
        <input
          v-model="entry.postedAt"
          type="datetime-local"
          step="1"
          required
          class="block w-full rounded-md border border-default px-2 py-1.5"
        />
      </label>
      <div class="flex items-end gap-2">
        <UButton
          label="Save postage"
          :loading="busy"
          :disabled="busy || !entry.recipientAddress.trim() || !entry.postedAt"
          @click="save"
        />
        <UButton
          label="Cancel"
          color="neutral"
          variant="outline"
          :disabled="busy"
          @click="entry = null"
        />
      </div>
    </div>
  </section>
</template>
