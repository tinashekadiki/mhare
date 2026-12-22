<script lang="ts">
// Author: Tinashe K
const programmeSelectors = [
  {
    key: "programmeLevelIds",
    resource: "programmeLevels",
    label: "Programme levels",
    placeholder: "Select levels",
  },
  {
    key: "programmeTypeIds",
    resource: "programmeTypes",
    label: "Programme types",
    placeholder: "Select types",
  },
  {
    key: "academicUnitIds",
    resource: "academicUnits",
    label: "Academic units",
    placeholder: "Faculty or department",
  },
  {
    key: "excludedProgrammeIds",
    resource: "programmes",
    label: "Exclude programmes",
    placeholder: "Search by code or name",
  },
] as const;
export type ProgrammeScope = Record<(typeof programmeSelectors)[number]["key"], string[]>;
</script>
<script setup lang="ts">
import EmhareRemoteSelect from "@emhare/portal-shell/components/forms/EmhareRemoteSelect.vue";
import EmhareProgrammePicker from "@emhare/portal-shell/components/forms/EmhareProgrammePicker.vue";

const scope = defineModel<ProgrammeScope>("scope", { required: true });
const included = defineModel<string[]>("included", { required: true });
defineProps<{
  expandIndividual: boolean;
  closeOnSelect?: boolean;
  checking: boolean;
  preview?: { programmeIds: string[]; programmeLevelIds: string[] };
  previewError: boolean;
  sample: { id: string; code: string; name: string }[];
}>();
</script>
<template>
  <section class="min-w-0 space-y-3">
    <div>
      <h3 class="font-semibold text-highlighted">Programmes</h3>
      <p class="mt-1 text-sm text-muted">
        Match any group. Faculties include their departments. Excluded programmes are removed from
        all matches.
      </p>
    </div>
    <div class="grid min-w-0 gap-3 sm:grid-cols-2">
      <UFormField
        v-for="selector in programmeSelectors"
        :key="selector.key"
        :label="selector.label"
      >
        <EmhareRemoteSelect
          :close-on-select="closeOnSelect"
          :model-value="scope[selector.key]"
          @update:model-value="scope = { ...scope, [selector.key]: $event }"
          :aria-label="selector.label"
          :resource="selector.resource"
          :params="{ status: 'ACTIVE' }"
          multiple
          clear
          class="w-full min-w-0"
          :placeholder="selector.placeholder"
        />
      </UFormField>
    </div>
    <div v-if="checking" class="rounded-md border border-default p-3 text-sm" aria-live="polite">
      <p v-if="previewError" role="alert">Preview unavailable. Check Academic Setup and retry.</p>
      <template v-else-if="preview">
        <details v-if="preview.programmeIds.length">
          <summary class="cursor-pointer font-medium text-primary">
            {{
              preview.programmeIds.length === 1
                ? "1 active programme matches"
                : `${preview.programmeIds.length} active programmes match`
            }}
          </summary>
          <p v-if="preview.programmeIds.length > 25" class="mt-2 text-muted">
            Showing the first 25 programmes.
          </p>
          <ul class="mt-2 max-h-56 overflow-auto">
            <li v-for="row in sample" :key="row.id">{{ row.code }} · {{ row.name }}</li>
          </ul>
        </details>
        <p v-else>No active programmes match. Check the rules and exclusions.</p>
        <p v-if="preview.programmeLevelIds.length > 1" class="mt-1 text-warning">
          This route spans multiple programme levels. A priced route must cover one level.
        </p>
      </template>
      <p v-else>Checking active programmes…</p>
      <p class="mt-1 text-muted">
        Applicants can choose only programmes offered in their selected intake.
      </p>
    </div>
    <details :open="expandIndividual">
      <summary class="cursor-pointer text-sm font-medium text-highlighted">
        Include individual programmes ({{ included.length }})
      </summary>
      <UFormField
        class="mt-3"
        description="Add programmes outside the selected groups or keep an individual list."
      >
        <EmhareProgrammePicker
          label="Programme mappings"
          v-model="included"
          :params="{ status: 'ACTIVE' }"
        />
      </UFormField>
    </details>
  </section>
</template>
