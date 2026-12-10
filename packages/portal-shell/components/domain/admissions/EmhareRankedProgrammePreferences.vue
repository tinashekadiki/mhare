<script setup lang="ts">
// Author: Tinashe K
import type {
  AmendmentProgrammeOption,
  RankedProgrammePreference,
} from "../../../types/admissions";
const props = defineProps<{ options: AmendmentProgrammeOption[]; maximum?: number }>();
const selections = defineModel<RankedProgrammePreference[]>({ required: true });
function programme(id: string) {
  return props.options.find((item) => item.id === id);
}
</script>
<template>
  <div class="space-y-3">
    <div v-for="(choice, index) in selections" :key="index" class="grid gap-3 sm:grid-cols-2">
      <EmhareFormField
        :model-value="choice.programmeId"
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
      :disabled="selections.length >= Math.min(options.length, maximum ?? options.length)"
      @click="selections.push({ programmeId: '', entryOptionIds: [] })"
    />
  </div>
</template>
