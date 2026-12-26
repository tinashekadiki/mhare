<script setup lang="ts">
// Author: Tinashe K
const props = defineProps<{ intakeId: string }>();
const api = useEmhareApi(),
  { showError } = useEmhareConfirm();
type Window = { opensAt: string | null; closesAt: string | null; version: number | null };
const editing = ref(false),
  busy = ref(false),
  from = ref(""),
  until = ref(""),
  reason = ref(""),
  version = ref<number | null>(null);
const path = computed(() => "/api/admissions/intakes/" + props.intakeId + "/choice-change-period");
function localDate(value: string | null) {
  if (!value) return "";
  const date = new Date(value);
  return new Date(+date - date.getTimezoneOffset() * 60000).toISOString().slice(0, 16);
}
async function open() {
  busy.value = true;
  try {
    const period = await api.request<Window>(path.value);
    from.value = localDate(period.opensAt);
    until.value = localDate(period.closesAt);
    version.value = period.version;
    reason.value = "";
    editing.value = true;
  } catch (error) {
    await showError("Choice-change period could not be opened", api.errorMessage(error));
  } finally {
    busy.value = false;
  }
}
async function save() {
  if (busy.value || (version.value !== null && reason.value.trim().length < 10)) return;
  busy.value = true;
  try {
    await api.request(path.value, {
      method: "PUT",
      body: {
        opensAt: from.value ? new Date(from.value).toISOString() : null,
        closesAt: until.value ? new Date(until.value).toISOString() : null,
        expectedVersion: version.value,
        ...(version.value !== null ? { reason: reason.value.trim() } : {}),
      },
    });
    editing.value = false;
  } catch (error) {
    await showError("Choice-change period could not be saved", api.errorMessage(error));
  } finally {
    busy.value = false;
  }
}
</script>
<template>
  <div class="space-y-2">
    <UButton
      v-if="!editing"
      type="button"
      label="Programme choice-change period"
      variant="outline"
      :loading="busy"
      @click="open"
    />
    <div v-else class="space-y-2">
      <p class="text-sm">
        Confirmed applicants can request revised preferences between these times. Clear both dates
        to close the period.
      </p>
      <label class="block"
        >Opens
        <input v-model="from" type="datetime-local" class="rounded border border-default px-2 py-1"
      /></label>
      <label class="block"
        >Closes
        <input
          v-model="until"
          type="datetime-local"
          class="rounded border border-default px-2 py-1"
      /></label>
      <EmhareFormField
        v-if="version !== null"
        v-model="reason"
        label="Reason for changing the period"
      />
      <UButton
        type="button"
        label="Save period"
        :disabled="
          (version !== null && reason.trim().length < 10) ||
          !!from !== !!until ||
          (!!from && from >= until)
        "
        :loading="busy"
        @click="save"
      />
      <UButton type="button" label="Cancel" variant="ghost" @click="editing = false" />
    </div>
  </div>
</template>
