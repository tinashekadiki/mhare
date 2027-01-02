<script setup lang="ts">
import { qualificationCertificateLabel } from "../../../utils/admissions-document-evidence";
// Author: Tinashe K
import { computed, ref, watch } from "vue";
import type {
  ApplicantApplicationWorkspace,
  ApplicantDocumentPrefill,
} from "../../../types/admissions";
import {
  bestThree,
  blankSubject,
  effectiveRows,
  excludedSubjectIds,
  schoolReady,
  subjectRows,
  type QualificationDraft,
  type GradeOption,
} from "../../../utils/qualification-stage";
import { requestRegisterPage } from "../../../utils/register-page";

const props = defineProps<{
  workspace: ApplicantApplicationWorkspace;
  code: string;
  disabled: boolean;
}>();
const draft = defineModel<QualificationDraft>({ required: true });
const api = useEmhareApi();
const optional = computed(
  () => props.workspace.application.entryType === "MATURE" && props.code === "SECOND_QUALIFICATION",
);
const schoolLevel = computed(() => ["O_LEVEL", "A_LEVEL"].includes(draft.value.kind));
const qualificationTypes = computed(() =>
  props.workspace.qualificationTypes.filter(
    (option) => option.awardTypeCode || (optional.value && option.value === "A_LEVEL"),
  ),
);
const currentYear = new Date().getFullYear();
const years = Array.from({ length: currentYear - 1899 }, (_, index) => String(currentYear - index));
const gradeOptions = ref<GradeOption[]>([]);
const gradeError = ref(false);
const prefillWarning = ref("");
const effective = computed(() => effectiveRows(draft.value.rows));
const score = computed(() => bestThree(draft.value.rows, gradeOptions.value));
const locked = computed(() => props.disabled || draft.value.verified);

function chooseKind(kind: string) {
  if (kind === draft.value.kind) return;
  const keepPrefill = !draft.value.kind && kind !== "A_LEVEL";
  Object.assign(draft.value, {
    kind,
    rows: subjectRows(kind),
    documentId: "",
    qualificationName: keepPrefill ? draft.value.qualificationName : "",
    awardYear: keepPrefill ? draft.value.awardYear : "",
    durationMonths: null,
  });
  prefillWarning.value = "";
}
async function loadGrades() {
  const level = draft.value.kind;
  gradeOptions.value = [];
  gradeError.value = false;
  if (!schoolLevel.value) return;
  try {
    const page = await requestRegisterPage<GradeOption>(api, "/api/admissions/lookups/grades", {
      level,
      size: 100,
    });
    if (draft.value.kind === level) {
      gradeOptions.value = page.items.filter((grade) => grade.pass);
      gradeError.value = !gradeOptions.value.length;
    }
  } catch {
    gradeError.value = true;
  }
}
watch(() => draft.value.kind, loadGrades, { immediate: true });

async function extract({ documentId }: { documentId: string }) {
  const form = draft.value;
  if (!schoolLevel.value || documentId !== form.documentId) return;
  const level = form.kind;
  try {
    const result = await api.request<ApplicantDocumentPrefill>(
      `/api/admissions/applications/${props.workspace.application.id}/documents/${documentId}/prefill?qualificationLevel=${level}`,
      { cache: "no-store" },
    );
    const fields = result.personalFields;
    const code = String(fields.examBodyCode ?? "").toUpperCase();
    const exam = code
      ? (
          await requestRegisterPage<{ id: string; code: string }>(
            api,
            "/api/admissions/lookups/examBodies",
            { code, size: 1 },
          )
        ).items.find((body) => body.code.toUpperCase() === code)
      : null;
    if (
      form !== draft.value ||
      documentId !== form.documentId ||
      form.rows.some((row) => row.subjectId || row.grade)
    )
      return;
    prefillWarning.value = result.warnings.join(" ");
    const first = form.rows[0]!;
    if (exam && !first.examBodyId) first.examBodyId = exam.id;
    const year = String(fields.yearWritten);
    if (years.includes(year) && !first.yearWritten) first.yearWritten = year;
    result.qualificationResults.slice(0, 20).forEach((proposal, index) => {
      const row = form.rows[index] ?? (form.rows[index] = blankSubject());
      if (!proposal.confirmationRequired && proposal.subjectId) {
        row.subjectId = proposal.subjectId;
        row.subjectName = proposal.subjectName;
      }
      if (gradeOptions.value.some((option) => option.id === proposal.grade))
        row.grade = proposal.grade;
    });
  } catch {
    prefillWarning.value = "Enter your results manually. The certificate could not be read.";
  }
}
function removeRow(index: number) {
  const next = draft.value.rows[index + 1];
  if (next) {
    next.examBodyId ||= effective.value[index]!.examBodyId;
    next.yearWritten ||= effective.value[index]!.yearWritten;
  }
  draft.value.rows.splice(index, 1);
}
</script>
<template>
  <div class="space-y-6">
    <div v-if="code === 'SECOND_QUALIFICATION'" class="flex flex-wrap items-end gap-3">
      <EmhareFormField
        class="max-w-md"
        type="select"
        :model-value="draft.kind"
        :items="qualificationTypes"
        :required="!optional"
        label="Qualification type"
        :disabled="locked"
        @update:model-value="chooseKind(String($event))"
      />
      <span v-if="optional" class="pb-2 text-sm text-muted">Optional</span>
    </div>
    <template v-if="draft.kind">
      <div class="grid grid-cols-2 gap-4 lg:grid-cols-[minmax(0,2fr)_minmax(0,1.4fr)_7rem_7rem]">
        <EmhareFormField
          v-model="draft.schoolName"
          class="col-span-2 lg:col-span-1"
          :label="schoolLevel ? 'School attended' : 'Institution attended'"
          required
          :disabled="locked"
        />
        <EmhareFormField
          v-model="draft.countryId"
          class="col-span-2 lg:col-span-1"
          type="searchable-select"
          resource="countries"
          label="Country"
          required
          :disabled="locked"
          @selected="draft.countryCode = $event?.iso2Code ?? ''"
        />
        <EmhareFormField
          v-model="draft.from"
          type="select"
          :items="years"
          label="From"
          required
          :disabled="locked"
        />
        <EmhareFormField
          v-model="draft.to"
          type="select"
          :items="['Present', ...years.filter((year) => year >= draft.from)]"
          label="To"
          required
          :disabled="locked"
        />
      </div>
      <template v-if="schoolReady(draft)">
        <EmhareEvidenceUploader
          :key="draft.kind"
          :linked-document-ids="workspace.qualifications.map((item) => item.documentId)"
          :application-id="workspace.application.id"
          :document-type-code="draft.kind"
          :label="qualificationCertificateLabel(draft.kind)"
          :existing-document-id="draft.documentId || null"
          :existing-state="draft.documentId ? 'PENDING' : 'MISSING'"
          :disabled="locked"
          @uploaded="draft.documentId = $event.id"
          @extraction-ready="extract"
        />
        <template v-if="draft.documentId">
          <div v-if="!schoolLevel" class="grid gap-4 sm:grid-cols-[2fr_1fr_1fr]">
            <EmhareFormField
              v-model="draft.qualificationName"
              label="Qualification title"
              required
              :disabled="locked"
            />
            <EmhareFormField
              v-model="draft.awardYear"
              label="Award year"
              type="select"
              :items="years"
              required
              :disabled="locked"
            />
            <EmhareFormField
              v-model="draft.durationMonths"
              type="number"
              :min="1"
              label="Duration (months)"
              required
              :disabled="locked"
            />
          </div>
          <section class="space-y-3">
            <div class="flex items-center justify-between gap-3">
              <h2 class="font-semibold text-highlighted">
                Subjects
                <span v-if="!schoolLevel" class="ml-1 text-sm font-normal text-muted"
                  >Optional</span
                >
              </h2>
              <UButton
                v-if="!locked && draft.rows.length < 20"
                label="Add subject"
                color="neutral"
                variant="outline"
                icon="i-lucide-plus"
                @click="draft.rows.push(blankSubject())"
              />
            </div>
            <UAlert v-if="prefillWarning" color="warning" :title="prefillWarning" />
            <p v-if="gradeError" role="alert" class="text-sm text-error">
              Grades unavailable. <UButton label="Retry" variant="link" @click="loadGrades" />
            </p>
            <div
              v-for="(row, index) in draft.rows"
              :key="row.key"
              class="grid grid-cols-2 items-end gap-3 rounded-lg border border-muted p-3 md:grid-cols-[minmax(0,1.3fr)_6rem_minmax(0,1.6fr)_6rem_2rem] md:border-0 md:p-0"
              :class="{ 'following-subject': index > 0 }"
            >
              <EmhareFormField
                :model-value="effective[index]?.examBodyId"
                type="searchable-select"
                label="Exam body"
                resource="/api/admissions/lookups/examBodies"
                :disabled="locked"
                @update:model-value="row.examBodyId = String($event ?? '')"
              />
              <EmhareFormField
                :model-value="effective[index]?.yearWritten"
                type="select"
                :items="years"
                label="Year"
                :disabled="locked"
                @update:model-value="row.yearWritten = String($event ?? '')"
              />
              <EmhareFormField
                v-if="schoolLevel"
                v-model="row.subjectId"
                type="searchable-select"
                label="Subject"
                resource="/api/admissions/lookups/subjects"
                :params="{ level: draft.kind, excludeIds: excludedSubjectIds(effective, index) }"
                :disabled="locked"
                @selected="row.subjectName = $event?.name ?? ''"
              />
              <EmhareFormField
                v-else
                v-model="row.subjectName"
                label="Subject"
                :disabled="locked"
              />
              <EmhareFormField
                v-if="schoolLevel"
                v-model="row.grade"
                type="select"
                label="Grade"
                :items="gradeOptions.map((option) => option.id)"
                :disabled="locked"
              />
              <EmhareFormField v-else v-model="row.grade" label="Grade" :disabled="locked" />
              <UButton
                v-if="!locked"
                icon="i-lucide-trash-2"
                color="error"
                variant="ghost"
                :disabled="schoolLevel && draft.rows.length === 1"
                :aria-label="'Remove subject ' + (index + 1)"
                @click="removeRow(index)"
              />
            </div>
            <div
              v-if="draft.kind === 'A_LEVEL'"
              class="flex flex-wrap items-center justify-between gap-2 rounded-lg bg-uzazure-50 px-4 py-3 text-uzazure-950"
              aria-live="polite"
            >
              <div>
                <h3 class="text-sm font-semibold">Best 3 A Level subjects</h3>
                <p v-if="score.counted.length" class="mt-1 text-sm">
                  {{
                    score.counted
                      .map((item) => (item.subjectName || item.grade) + " (" + item.points + ")")
                      .join(" · ")
                  }}
                </p>
              </div>
              <strong class="text-lg">{{ score.total }} points</strong>
            </div>
          </section>
        </template>
      </template>
    </template>
  </div>
</template>
<style scoped>
@media (min-width: 48rem) {
  .following-subject :deep([data-slot="labelWrapper"]) {
    position: absolute;
    width: 1px;
    height: 1px;
    overflow: hidden;
    clip-path: inset(50%);
  }
}
</style>
