<script setup lang="ts">
// Author: Tinashe K
import type { ApplicantSchoolAttendance } from "../../../types/admissions";

const props = withDefaults(
  defineProps<{
    applicationId: string;
    schools: ApplicantSchoolAttendance[];
    countries?: { iso2Code: string; name: string }[];
    readOnly?: boolean;
  }>(),
  { countries: () => [] },
);
const emit = defineEmits<{ saved: [] }>();
const api = useEmhareApi();
const { confirmAction, showError } = useEmhareConfirm();
const busy = ref(false);
const draft = ref<ApplicantSchoolAttendance | null>(null);
const countryOptions = computed(() =>
  props.countries.map((country) => ({ label: country.name, value: country.iso2Code })),
);
function edit(school?: ApplicantSchoolAttendance) {
  draft.value = school
    ? { ...school }
    : { id: "", schoolName: "", countryCode: "", startedOn: "", endedOn: null, version: 0 };
}
async function save() {
  const school = draft.value;
  if (!school || busy.value || props.readOnly) return;
  busy.value = true;
  const path = `/api/admissions/applications/${props.applicationId}/schools`;
  try {
    await api.request(school.id ? `${path}/${school.id}` : path, {
      method: school.id ? "PUT" : "POST",
      body: {
        schoolName: school.schoolName.trim(),
        countryCode: school.countryCode,
        startedOn: school.startedOn,
        endedOn: school.endedOn || null,
        expectedVersion: school.version,
      },
    });
    draft.value = null;
    emit("saved");
  } catch (error) {
    await showError("School could not be saved", api.errorMessage(error));
  } finally {
    busy.value = false;
  }
}
async function remove(school: ApplicantSchoolAttendance) {
  if (busy.value || props.readOnly) return;
  const confirmed = await confirmAction({
    title: "Remove school?",
    text: school.schoolName,
    confirmButtonText: "Remove",
    destructive: true,
  });
  if (!confirmed) return;
  busy.value = true;
  try {
    await api.request(
      `/api/admissions/applications/${props.applicationId}/schools/${school.id}?expectedVersion=${school.version}`,
      { method: "DELETE" },
    );
    emit("saved");
  } catch (error) {
    await showError("School could not be removed", api.errorMessage(error));
  } finally {
    busy.value = false;
  }
}
</script>
<template>
  <section class="space-y-3 rounded-lg border border-default p-4" aria-label="Schools attended">
    <h3 class="font-semibold text-highlighted">Schools attended</h3>
    <p v-if="!schools.length && !draft" class="text-sm text-muted">No schools recorded.</p>
    <ul v-if="schools.length" class="divide-y divide-default">
      <li v-for="school in schools" :key="school.id" class="flex flex-wrap items-center gap-2 py-2">
        <span class="grow"
          >{{ school.schoolName }} ({{ school.countryCode }}) · {{ school.startedOn }} –
          {{ school.endedOn || "Present" }}</span
        >
        <template v-if="!readOnly && !draft">
          <UButton size="sm" variant="ghost" label="Edit" :disabled="busy" @click="edit(school)" />
          <UButton
            size="sm"
            variant="ghost"
            color="error"
            label="Remove"
            :disabled="busy"
            @click="remove(school)"
          />
        </template>
      </li>
    </ul>
    <UButton
      v-if="!readOnly && !draft"
      label="Add school"
      color="neutral"
      variant="outline"
      :disabled="busy"
      @click="edit()"
    />
    <div v-if="!readOnly && draft" class="grid gap-3 sm:grid-cols-2">
      <EmhareFormField v-model="draft.schoolName" label="School name" required />
      <EmhareFormField
        v-model="draft.countryCode"
        label="Country"
        type="select"
        :items="countryOptions"
        required
      />
      <EmhareFormField v-model="draft.startedOn" label="From" type="date" required />
      <EmhareFormField
        v-model="draft.endedOn"
        label="To"
        type="date"
        description="Leave blank if still attending."
      />
      <div class="flex gap-2 sm:col-span-2">
        <UButton
          label="Save school"
          :loading="busy"
          :disabled="
            busy ||
            !draft.schoolName.trim() ||
            !draft.countryCode ||
            !draft.startedOn ||
            Boolean(draft.endedOn && draft.endedOn < draft.startedOn)
          "
          @click="save"
        />
        <UButton
          label="Cancel"
          color="neutral"
          variant="outline"
          :disabled="busy"
          @click="draft = null"
        />
      </div>
    </div>
  </section>
</template>
