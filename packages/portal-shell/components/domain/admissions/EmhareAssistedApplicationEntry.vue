<script setup lang="ts">
import { qualificationCertificateLabel } from "../../../utils/admissions-document-evidence";
import { excludedSubjectIds } from "../../../utils/qualification-stage";
import { validOptionalPhone } from "../../../utils/phone-number";
import { registerRecordsById } from "../../../utils/register-page";
import type { AmendmentProgrammeOption } from "../../../types/admissions";
import EmhareRankedProgrammePreferences from "./EmhareRankedProgrammePreferences.vue";
// Author: Tinashe K
import type {
  ApplicantApplicationWorkspace,
  ApplicantQualificationSitting,
} from "../../../types/admissions";
const props = defineProps<{ workspace: ApplicantApplicationWorkspace }>();
const emit = defineEmits<{ saved: [] }>();
const api = useEmhareApi();
const { showError } = useEmhareConfirm();
type EntrySection = "profile" | "qualifications" | "programme-choices";
const editing = ref<EntrySection | null>(null);
const busy = ref(false);
const source = ref("");
const options = ref<AmendmentProgrammeOption[]>([]);
const casePath = computed(() => `/api/admissions/applications/${props.workspace.application.id}`);
const profile = ref({
  ...props.workspace.profile,
  staffSponsorship: props.workspace.profile.staffSponsorship ?? null,
});
const profileFields = [
  ["titleCode", "Title"],
  ["firstName", "First name"],
  ["middleNames", "Middle names"],
  ["lastName", "Last name"],
  ["dateOfBirth", "Date of birth"],
  ["genderCode", "Gender"],
  ["maritalStatusCode", "Marital status"],
  ["nationalIdNumber", "National ID number"],
  ["passportNumber", "Passport number"],
  ["placeOfBirth", "Place of birth"],
  ["primaryEmail", "Email"],
  ["primaryPhone", "Phone number"],
  ["postalAddress", "Postal address"],
  ["residentialAddress", "Residential address"],
  ["disabilityStatusCode", "Disability status"],
  ["specialNeeds", "Support requirements"],
  ["sponsorTypeCode", "Sponsor type"],
] as const;
const selections = ref<{ programmeId: string; entryOptionIds: string[] }[]>([]);
const blankResult = () => ({ subjectId: "", grade: "", principalSubject: true });
const sittingId = ref("");
function qualificationForm(sitting?: ApplicantQualificationSitting) {
  return {
    kind: sitting?.awardTypeCode ?? sitting?.level ?? "O_LEVEL",
    institutionName: sitting?.institutionName ?? "",
    examBodyId: sitting?.examBody?.id ?? null,
    centreNumber: sitting?.centreNumber ?? "",
    candidateNumber: sitting?.candidateNumber ?? "",
    yearWritten: sitting?.yearWritten ?? null,
    durationMonths: sitting?.durationMonths ?? null,
    countryId: sitting?.countryId ?? null,
    documentId: sitting?.documentId ?? null,
    qualificationName: sitting?.qualificationName ?? "",
    expectedVersion: sitting?.version ?? 0,
    results: sitting?.results.map((row) => ({
      subjectId: row.subject?.id ?? "",
      grade: row.grade,
      principalSubject: row.principalSubject ?? true,
    })) ?? [blankResult()],
  };
}
const qualification = ref(qualificationForm());
const school = computed(() => ["O_LEVEL", "A_LEVEL"].includes(qualification.value.kind));
const availableSittings = computed(() => [
  { label: "New qualification", value: "new" },
  ...props.workspace.qualifications.map((item) => ({
    value: item.id,
    label: [item.level, item.institutionName, item.yearWritten].filter(Boolean).join(" · "),
  })),
]);
function selectSitting(id: string) {
  sittingId.value = id;
  qualification.value = qualificationForm(
    props.workspace.qualifications.find((item) => item.id === id),
  );
}
function changeQualificationType(kind: string) {
  if (sittingId.value !== "new" || qualification.value.kind === kind) return;
  qualification.value = { ...qualificationForm(), kind };
}
async function open(section: EntrySection) {
  if (busy.value) return;
  busy.value = true;
  try {
    if (section === "programme-choices") {
      options.value = await registerRecordsById<AmendmentProgrammeOption>(
        api,
        "/api/admissions/lookups/assistedProgrammes",
        props.workspace.application.programmeChoices.map((choice) => choice.programmeId),
        true,
        { applicationId: props.workspace.application.id },
      );
      selections.value = props.workspace.application.programmeChoices.map((choice) => ({
        programmeId: choice.programmeId,
        entryOptionIds: props.workspace.programmeEntryPreferences
          .filter((entry) => entry.programmeChoiceId === choice.id)
          .map((entry) => entry.entryOptionId),
      }));
      if (!selections.value.length) selections.value.push({ programmeId: "", entryOptionIds: [] });
    } else {
      if (section === "qualifications") {
        selectSitting("new");
      } else {
        profile.value = {
          ...props.workspace.profile,
          staffSponsorship: props.workspace.profile.staffSponsorship ?? null,
        };
      }
    }
    source.value = "";
    editing.value = section;
  } catch (error) {
    await showError("Assisted entry could not be opened", api.errorMessage(error));
  } finally {
    busy.value = false;
  }
}
async function save() {
  if (!editing.value || busy.value || source.value.trim().length < 10) return;
  if (editing.value === "profile" && !validOptionalPhone(profile.value.primaryPhone)) return;
  busy.value = true;
  try {
    if (editing.value === "profile") {
      const {
        id,
        userId,
        applicantNumber,
        createdAt,
        updatedAt,
        completenessPercentage,
        missingRequiredFields,
        version,
        ...fields
      } = profile.value;
      await api.request(`${casePath.value}/assisted-entry/profile`, {
        method: "PUT",
        body: { source: source.value.trim(), profile: { ...fields, expectedVersion: version } },
      });
    } else if (editing.value === "qualifications") {
      const { kind, results, ...fields } = qualification.value;
      const level = kind === "MASTERS" ? "DEGREE" : kind === "CERTIFICATE" ? "OTHER" : kind;
      await api.request(`${casePath.value}/assisted-entry/qualifications`, {
        method: "POST",
        body: {
          source: source.value.trim(),
          sittingId: sittingId.value === "new" ? null : sittingId.value,
          qualification: {
            ...fields,
            level,
            awardTypeCode: school.value ? null : kind,
            results: school.value
              ? results.map((result) => ({
                  ...result,
                  principalSubject: kind === "A_LEVEL" && result.principalSubject,
                }))
              : [],
          },
        },
      });
    } else {
      await api.request(`${casePath.value}/programme-choices/staff-amendment`, {
        method: "PUT",
        body: { choices: selections.value, changeReason: source.value.trim() },
      });
    }
    editing.value = null;
    emit("saved");
  } catch (error) {
    await showError("Assisted entry could not be saved", api.errorMessage(error));
  } finally {
    busy.value = false;
  }
}
</script>

<template>
  <section class="space-y-3 rounded-lg border border-default p-4">
    <h2 class="font-semibold">Assisted draft entry</h2>
    <div v-if="!editing" class="flex flex-wrap gap-2">
      <UButton label="Enter profile" variant="outline" :disabled="busy" @click="open('profile')" />
      <UButton
        label="Enter qualifications"
        variant="outline"
        :disabled="busy"
        @click="open('qualifications')"
      />
      <UButton
        label="Amend ranked choices"
        variant="outline"
        :disabled="busy"
        @click="open('programme-choices')"
      />
    </div>
    <form v-else class="space-y-4" @submit.prevent="save">
      <div v-if="editing === 'profile'" class="grid gap-3 sm:grid-cols-2">
        <EmhareFormField
          v-for="[key, label] in profileFields"
          :key="key"
          v-model="profile[key]"
          :label="label"
          :type="
            key === 'dateOfBirth'
              ? 'date'
              : key === 'primaryEmail'
                ? 'email'
                : key === 'primaryPhone'
                  ? 'phone'
                  : 'text'
          "
        />
        <EmhareFormField
          v-model="profile.countryId"
          type="select"
          label="Country of residence"
          resource="countries"
        />
        <EmhareFormField
          v-model="profile.nationalityCountryId"
          type="select"
          label="Nationality"
          resource="countries"
        />
        <EmhareStaffSponsorshipFields v-model="profile.staffSponsorship" />
      </div>
      <div v-else-if="editing === 'qualifications'" class="grid gap-3 sm:grid-cols-2">
        <EmhareFormField
          type="select"
          label="Qualification record"
          :model-value="sittingId"
          :items="availableSittings"
          @update:model-value="selectSitting(String($event))"
        />
        <EmhareFormField
          :model-value="qualification.kind"
          @update:model-value="changeQualificationType(String($event))"
          type="select"
          label="Qualification type"
          :disabled="sittingId !== 'new'"
          :items="[
            'O_LEVEL',
            'A_LEVEL',
            'DIPLOMA',
            'CERTIFICATE',
            'DEGREE',
            'MASTERS',
            'PROFESSIONAL',
            'OTHER',
          ]"
        />
        <EmhareFormField
          v-model="qualification.institutionName"
          label="School or awarding institution"
          required
        />
        <EmhareFormField
          v-model="qualification.yearWritten"
          label="Year written or awarded"
          type="number"
          :grouping="false"
          required
        />
        <EmhareFormField
          v-model="qualification.countryId"
          type="select"
          label="Country"
          resource="countries"
        />
        <template v-if="school">
          <EmhareFormField
            v-model="qualification.examBodyId"
            type="select"
            label="Examination board"
            resource="/api/admissions/lookups/examBodies"
            required
          />
          <EmhareFormField v-model="qualification.centreNumber" label="Centre number" required />
          <EmhareFormField
            v-model="qualification.candidateNumber"
            label="Candidate number"
            required
          />
          <div
            v-for="(result, index) in qualification.results"
            :key="index"
            class="flex flex-wrap items-end gap-2 sm:col-span-2"
          >
            <EmhareFormField
              v-model="result.subjectId"
              label="Subject"
              type="select"
              resource="/api/admissions/lookups/subjects"
              :params="{
                level: qualification.kind,
                excludeIds: excludedSubjectIds(qualification.results, index),
              }"
              required
            />
            <EmhareFormField
              v-model="result.grade"
              label="Grade"
              type="select"
              resource="/api/admissions/lookups/grades"
              :params="{ level: qualification.kind }"
              required
            />
            <UCheckbox
              v-if="qualification.kind === 'A_LEVEL'"
              v-model="result.principalSubject"
              label="Principal subject"
            />
            <UButton
              type="button"
              label="Remove subject"
              variant="ghost"
              :disabled="qualification.results.length < 2"
              @click="qualification.results.splice(index, 1)"
            />
          </div>
          <UButton
            type="button"
            label="Add subject"
            variant="outline"
            :disabled="qualification.results.length >= 20"
            @click="qualification.results.push(blankResult())"
          />
        </template>
        <template v-else>
          <EmhareFormField
            v-model="qualification.qualificationName"
            label="Qualification title"
            required
          />
          <EmhareFormField
            v-model="qualification.durationMonths"
            label="Duration in months"
            type="number"
            required
          />
        </template>
        <EmhareEvidenceUploader
          :application-id="workspace.application.id"
          document-type-code="ACADEMIC_QUALIFICATIONS"
          :label="qualificationCertificateLabel(qualification.kind)"
          :existing-document-id="qualification.documentId"
          :existing-state="qualification.documentId ? 'PENDING' : 'MISSING'"
          @uploaded="qualification.documentId = $event.id"
        />
      </div>
      <EmhareRankedProgrammePreferences
        assisted
        v-else
        v-model="selections"
        :options="options"
        :application-id="workspace.application.id"
      />
      <EmhareFormField
        v-model="source"
        label="Source of this entry"
        placeholder="Identify the form, document or instruction supplied by the applicant"
        type="textarea"
        required
      />
      <div class="flex gap-2">
        <UButton
          label="Save assisted entry"
          type="submit"
          :loading="busy"
          :disabled="
            source.trim().length < 10 || (editing === 'qualifications' && !qualification.documentId)
          "
        /><UButton
          type="button"
          label="Cancel"
          variant="outline"
          :disabled="busy"
          @click="editing = null"
        />
      </div>
    </form>
  </section>
</template>
