<script setup lang="ts">
// Author: Tinashe K
import { schoolCountryName } from "../../../utils/school-country";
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
const emit = defineEmits<{ saved: [schools: ApplicantSchoolAttendance[]] }>();
const api = useEmhareApi();
const { confirmAction, showError } = useEmhareConfirm();
const busy = ref(false);
const draft = ref<ApplicantSchoolAttendance | null>(null);
const stillAttending = ref(false);
const attendanceDate = new Intl.DateTimeFormat("en-GB", {
  day: "numeric",
  month: "short",
  year: "numeric",
  timeZone: "UTC",
});

function countryLabel(country: { name: string }) {
  return country.name;
}

function edit(school?: ApplicantSchoolAttendance) {
  stillAttending.value = Boolean(school && !school.endedOn);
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
    const saved = await api.request<ApplicantSchoolAttendance>(
      school.id ? `${path}/${school.id}` : path,
      {
        method: school.id ? "PUT" : "POST",
        body: {
          schoolName: school.schoolName.trim(),
          countryCode: school.countryCode,
          startedOn: school.startedOn,
          endedOn: stillAttending.value ? null : school.endedOn,
          expectedVersion: school.version,
        },
      },
    );
    draft.value = null;
    emit(
      "saved",
      school.id
        ? props.schools.map((item) => (item.id === school.id ? saved : item))
        : [...props.schools, saved],
    );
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
    emit(
      "saved",
      props.schools.filter((item) => item.id !== school.id),
    );
  } catch (error) {
    await showError("School could not be removed", api.errorMessage(error));
  } finally {
    busy.value = false;
  }
}
</script>
<template>
  <section
    aria-label="Schools attended"
    class="min-w-0 space-y-3 rounded-xl border border-default bg-default p-4"
  >
    <div class="flex flex-wrap items-center justify-between gap-1">
      <h3 class="text-base font-semibold text-highlighted">Schools attended</h3>
      <UButton
        v-if="!readOnly"
        icon="i-lucide-plus"
        label="Add school"
        variant="outline"
        size="sm"
        class="min-h-10"
        :disabled="busy"
        @click="edit()"
      />
    </div>
    <p v-if="!readOnly" class="text-sm text-muted">
      Include schools where you did not sit an exam.
    </p>
    <p v-if="!schools.length" class="text-sm text-muted">No schools recorded.</p>
    <ol v-else class="ml-1.5">
      <li
        v-for="school in schools"
        :key="school.id"
        class="relative flex flex-wrap items-start justify-between gap-x-3 border-l border-uzazure-200 pb-5 pl-4 last:border-transparent last:pb-0"
      >
        <span
          aria-hidden="true"
          class="absolute top-1 -left-1.5 size-3 rounded-full border-2 border-uzazure-100 bg-uzazure-700"
        ></span>
        <div class="min-w-0 flex-1 basis-52">
          <p class="font-semibold text-highlighted [overflow-wrap:anywhere]">
            {{ school.schoolName }}
          </p>
          <p class="mt-1 inline-block mr-3 text-sm text-muted">
            {{ schoolCountryName(school.countryCode, countries) }}
          </p>
          <p class="inline-block text-sm text-muted">
            <time :datetime="school.startedOn">{{
              attendanceDate.format(new Date(school.startedOn))
            }}</time>
            –
            <time v-if="school.endedOn" :datetime="school.endedOn">{{
              attendanceDate.format(new Date(school.endedOn))
            }}</time>
            <span v-else>Present</span>
          </p>
        </div>
        <div v-if="!readOnly" class="-ml-2 flex gap-1">
          <UButton
            label="Edit"
            variant="ghost"
            size="sm"
            class="min-h-10"
            :disabled="busy"
            @click="edit(school)"
          />
          <UButton
            label="Remove"
            color="error"
            variant="ghost"
            size="sm"
            class="min-h-10"
            :disabled="busy"
            @click="remove(school)"
          />
        </div>
      </li>
    </ol>
    <p
      v-if="!readOnly"
      class="border-l-2 border-uzazure-300 bg-uzazure-50 px-3 py-2 text-sm text-uzazure-900"
    >
      Adding or editing a school keeps your qualification draft open.
    </p>
    <UModal
      v-if="!readOnly && draft"
      open
      :title="draft.id ? 'Edit school' : 'Add school'"
      :dismissible="!busy"
      :close="!busy"
      @update:open="draft = null"
    >
      <template #body>
        <div class="grid gap-4">
          <EmhareFormField
            v-model="draft.schoolName"
            label="School name"
            required
            :disabled="busy"
          />
          <EmhareFormField
            v-model="draft.countryCode"
            label="Country"
            type="searchable-select"
            resource="countries"
            :params="{ byCode: true }"
            :format-label="countryLabel"
            required
            :disabled="busy"
          />
          <div class="grid gap-4 sm:grid-cols-2">
            <EmhareFormField
              v-model="draft.startedOn"
              label="From"
              type="date"
              required
              :disabled="busy"
            />
            <EmhareFormField
              v-model="draft.endedOn"
              label="To"
              type="date"
              :disabled="stillAttending || busy"
              :required="!stillAttending"
            />
          </div>
          <label class="flex items-center gap-2 text-sm font-medium"
            ><input
              v-model="stillAttending"
              type="checkbox"
              class="size-4 accent-uzazure-700"
              :disabled="busy"
            />I still attend this school</label
          >
          <p
            v-if="!stillAttending && draft.endedOn && draft.endedOn < draft.startedOn"
            role="alert"
            class="text-sm text-error"
          >
            End date cannot be earlier than the start date.
          </p>
        </div>
      </template>
      <template #footer>
        <div class="flex w-full justify-end gap-2">
          <UButton
            label="Cancel"
            color="neutral"
            variant="ghost"
            :disabled="busy"
            @click="draft = null"
          />
          <UButton
            label="Save school"
            :loading="busy"
            :disabled="
              busy ||
              !draft.schoolName.trim() ||
              !draft.countryCode ||
              !draft.startedOn ||
              (!stillAttending && (!draft.endedOn || draft.endedOn < draft.startedOn))
            "
            @click="save"
          />
        </div>
      </template>
    </UModal>
  </section>
</template>
