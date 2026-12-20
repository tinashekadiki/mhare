<script setup lang="ts">
// Author: Tinashe K
import type {
  AmendmentProgrammeOption,
  RankedProgrammePreference,
} from "../../../types/admissions";
const props = defineProps<{
  options: AmendmentProgrammeOption[];
  maximum?: number;
  applicationId?: string;
  assisted?: boolean;
}>();
const selections = defineModel<RankedProgrammePreference[]>({ required: true });
const chosen = ref<Record<string, AmendmentProgrammeOption>>({});
function remember(option?: AmendmentProgrammeOption) {
  if (option) chosen.value[option.id] = option;
}
function programme(id: string) {
  if (chosen.value[id]) return chosen.value[id];
  return props.options.find((item) => item.id === id);
}
</script>
<template>
  <div class="space-y-3">
    <div v-for="(choice, index) in selections" :key="index" class="grid gap-3 sm:grid-cols-2">
      <EmhareFormField
        :model-value="choice.programmeId"
        :resource="
          applicationId
            ? assisted
              ? '/api/admissions/lookups/assistedProgrammes'
              : '/api/admissions/lookups/myProgrammes'
            : undefined
        "
        :params="{ applicationId }"
        @selected="remember"
        :label="`Preference ${index + 1}`"
        type="select"
        :items="
          options.map((option) => ({
            value: option.id,
            label: `${option.code} · ${option.name} · ${option.academicUnit}`,
          }))
        "
        required
        @update:model-value="
          choice.programmeId = String($event);
          choice.entryOptionIds = [];
        "
      />
      <EmhareFormField
        v-if="programme(choice.programmeId)?.entryOptions.length"
        v-model="choice.entryOptionIds"
        label="Entry preferences in rank order"
        type="select"
        multiple
        :items="
          programme(choice.programmeId)?.entryOptions.map((option) => ({
            value: option.id,
            label: option.name,
          }))
        "
      />
      <UButton
        type="button"
        label="Remove preference"
        variant="ghost"
        :disabled="selections.length < 2"
        @click="selections.splice(index, 1)"
      />
    </div>
    <UButton
      type="button"
      label="Add preference"
      variant="outline"
      :disabled="
        selections.length >=
        (applicationId
          ? (maximum ?? Infinity)
          : Math.min(options.length, maximum ?? options.length))
      "
      @click="selections.push({ programmeId: '', entryOptionIds: [] })"
    />
  </div>
</template>
