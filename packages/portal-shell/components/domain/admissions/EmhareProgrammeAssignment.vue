<script setup lang="ts">
// Author: Tinashe K
// ADR-0034/ADR-0035: Admissions adds a programme; the applicant's other programmes stay open.
type EntryOption = { id: string; code: string; name: string };
type AssignableProgramme = {
  id: string;
  code: string;
  name: string;
  owningAcademicUnitName?: string;
  minimumEntryOptionSelections: number;
  maximumEntryOptionSelections: number;
  entryOptions: EntryOption[];
};
const props = defineProps<{ applicationId: string }>();
const emit = defineEmits<{ assigned: [] }>();
const api = useEmhareApi(),
  { confirmAction, showError } = useEmhareConfirm();
const open = ref(false),
  busy = ref(false),
  programmeId = ref(""),
  programme = ref<AssignableProgramme | null>(null),
  entryOptionIds = ref<string[]>([]),
  reason = ref("");
const lookupParams = computed(() => ({ applicationId: props.applicationId }));
const entryLimits = computed(() => ({
  minimum: programme.value?.minimumEntryOptionSelections ?? 0,
  maximum: programme.value?.maximumEntryOptionSelections ?? 0,
}));
const entryOptionsValid = computed(
  () =>
    entryOptionIds.value.length >= entryLimits.value.minimum &&
    entryOptionIds.value.length <= entryLimits.value.maximum,
);
const ready = computed(
  () =>
    Boolean(programmeId.value && programme.value) &&
    entryOptionsValid.value &&
    reason.value.trim().length >= 10,
);

function start() {
  programmeId.value = "";
  programme.value = null;
  entryOptionIds.value = [];
  reason.value = "";
  open.value = true;
}
function selectProgramme(record: AssignableProgramme | undefined) {
  programme.value = record ?? null;
  entryOptionIds.value = [];
}
function toggleEntryOption(id: string, checked: boolean) {
  entryOptionIds.value = checked
    ? [...entryOptionIds.value, id]
    : entryOptionIds.value.filter((value) => value !== id);
}
async function assign() {
  if (busy.value || !ready.value || !programme.value) return;
  busy.value = true;
  try {
    const confirmed = await confirmAction({
      title: "Assign this programme?",
      text: `${programme.value.code} · ${programme.value.name}. The other programmes stay open and faculty selection opens for this programme alongside them.`,
      confirmButtonText: "Assign programme",
    });
    if (!confirmed) return;
    await api.request(`/api/admissions/applications/${props.applicationId}/programme-assignment`, {
      method: "POST",
      body: {
        programmeId: programmeId.value,
        entryOptionIds: entryOptionIds.value,
        reason: reason.value.trim(),
      },
    });
    open.value = false;
    emit("assigned");
  } catch (error) {
    await showError("Programme not assigned", api.errorMessage(error));
  } finally {
    busy.value = false;
  }
}
</script>
<template>
  <section class="space-y-2">
    <UButton
      v-if="!open"
      label="Assign programme"
      icon="i-lucide-route"
      variant="outline"
      @click="start"
    />
    <form
      v-else
      class="max-w-xl space-y-3 rounded-lg border border-default p-4"
      aria-labelledby="programme-assignment-heading"
      @submit.prevent="assign"
    >
      <h3 id="programme-assignment-heading" class="font-semibold">Assign programme</h3>
      <UFormField label="Programme" required>
        <EmhareRemoteSelect
          v-model="programmeId"
          resource="/api/admissions/lookups/assignableProgrammes"
          :params="lookupParams"
          role="combobox"
          aria-label="Programme"
          placeholder="Select a programme offered in this intake"
          @selected="selectProgramme"
        />
      </UFormField>
      <fieldset v-if="programme && entryLimits.maximum > 0" class="space-y-1">
        <legend class="text-sm font-medium">
          Entry options
          <span class="text-muted"
            >(select {{ entryLimits.minimum
            }}<template v-if="entryLimits.maximum !== entryLimits.minimum">
              to {{ entryLimits.maximum }}</template
            >)</span
          >
        </legend>
        <UCheckbox
          v-for="option in programme.entryOptions"
          :key="option.id"
          :label="`${option.code} · ${option.name}`"
          :model-value="entryOptionIds.includes(option.id)"
          @update:model-value="toggleEntryOption(option.id, Boolean($event))"
        />
      </fieldset>
      <EmhareFormField
        v-model="reason"
        type="textarea"
        label="Reason"
        placeholder="Authority and reason for assigning this programme"
        :maxlength="1000"
        required
      />
      <div class="flex gap-2">
        <UButton type="submit" label="Review assignment" :loading="busy" :disabled="!ready" />
        <UButton type="button" label="Cancel" variant="ghost" @click="open = false" />
      </div>
    </form>
  </section>
</template>
