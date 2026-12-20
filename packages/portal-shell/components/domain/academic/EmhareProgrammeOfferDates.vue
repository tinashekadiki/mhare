<script setup lang="ts">
// Author: Tinashe K
const props = defineProps<{ intakeId: string }>();
type Dates = {
  registrationDate: string | null;
  orientationDate: string | null;
  commencementDate: string | null;
};
type ExceptionDates = Dates & { programmeId: string; version: number };
type Catalogue = Dates & {
  exception: ExceptionDates | null;
};
const api = useEmhareApi();
const { showError } = useEmhareConfirm();
const busy = ref(false);
const open = ref(false);
const catalogue = ref<Catalogue | null>(null);
const selectedProgramme = ref("");
const fields = [
  ["registrationDate", "Registration"],
  ["orientationDate", "Orientation"],
  ["commencementDate", "Commencement"],
] as const;
const form = reactive({
  registrationDate: "",
  orientationDate: "",
  commencementDate: "",
  reason: "",
});
const existing = computed(() => catalogue.value?.exception);
async function load(programmeId = "") {
  const query = programmeId ? "?programmeId=" + encodeURIComponent(programmeId) : "";
  catalogue.value = await api.request<Catalogue>(
    `/api/academic/intakes/${props.intakeId}/offer-dates${query}`,
  );
}
async function toggle() {
  if (open.value) {
    open.value = false;
    return;
  }
  busy.value = true;
  try {
    await load();
    resetProgramme("");
    open.value = true;
  } catch (error) {
    await showError("Programme dates could not be opened", api.errorMessage(error));
  } finally {
    busy.value = false;
  }
}
async function selectProgramme(id: string) {
  if (busy.value) return;
  busy.value = true;
  try {
    await load(id);
    resetProgramme(id);
  } catch (error) {
    await showError("Programme dates could not be opened", api.errorMessage(error));
  } finally {
    busy.value = false;
  }
}
function resetProgramme(id: string) {
  selectedProgramme.value = id;
  for (const [key] of fields) form[key] = existing.value?.[key] ?? "";
  form.reason = "";
}
async function save() {
  if (busy.value || !selectedProgramme.value || form.reason.trim().length < 10) return;
  busy.value = true;
  try {
    await api.request(
      `/api/academic/intakes/${props.intakeId}/programmes/${selectedProgramme.value}/offer-dates`,
      {
        method: "PUT",
        body: {
          registrationDate: form.registrationDate || null,
          orientationDate: form.orientationDate || null,
          commencementDate: form.commencementDate || null,
          expectedVersion: existing.value?.version ?? null,
          reason: form.reason.trim(),
        },
      },
    );
    await load(selectedProgramme.value);
    resetProgramme(selectedProgramme.value);
  } catch (error) {
    await showError("Programme dates could not be saved", api.errorMessage(error));
  } finally {
    busy.value = false;
  }
}
</script>
<template>
  <div class="space-y-3">
    <UButton
      type="button"
      variant="outline"
      :label="open ? 'Close programme exceptions' : 'Programme date exceptions'"
      :loading="busy"
      @click="toggle"
    />
    <div v-if="open && catalogue" class="space-y-3">
      <EmhareFormField
        :model-value="selectedProgramme"
        type="select"
        label="Offered programme"
        resource="programmes"
        :params="{ offeredIn: intakeId }"
        :disabled="busy"
        @update:model-value="selectProgramme(String($event))"
      />
      <template v-if="selectedProgramme">
        <p class="text-sm text-muted">
          Leave a date blank to use the intake date. Published letters keep their original dates.
        </p>
        <div class="grid gap-3 sm:grid-cols-3">
          <div v-for="[key, label] in fields" :key="key">
            <EmhareFormField v-model="form[key]" type="date" :label="label + ' exception'" />
            <p class="text-xs text-muted">Intake date · {{ catalogue[key] || "Unspecified" }}</p>
          </div>
        </div>
        <EmhareFormField v-model="form.reason" label="Reason for changing programme dates" />
        <UButton
          type="button"
          label="Save programme dates"
          :loading="busy"
          :disabled="form.reason.trim().length < 10"
          @click="save"
        />
      </template>
    </div>
  </div>
</template>
