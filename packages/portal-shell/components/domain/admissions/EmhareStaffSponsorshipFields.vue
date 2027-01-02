<script setup lang="ts">
import type { StaffSponsorship } from "../../../types/admissions";

const sponsorship = defineModel<StaffSponsorship | null>({ required: true });
defineProps<{ disabled?: boolean; errors?: Record<string, string> }>();
const choices = [
  { label: "Yes", value: true },
  { label: "No", value: false },
];

function changeDeclaration(field: "staffMember" | "staffDependant", value: unknown) {
  const next: StaffSponsorship = {
    staffMember: null,
    staffDependant: null,
    employeeNumber: null,
    relationship: null,
    ...sponsorship.value,
    [field]: value === true,
  };
  if (!next.staffDependant) next.relationship = null;
  if (!next.staffMember && !next.staffDependant) next.employeeNumber = null;
  sponsorship.value = next;
}

function changeDetail(field: "employeeNumber" | "relationship", value: unknown) {
  if (sponsorship.value)
    sponsorship.value = { ...sponsorship.value, [field]: String(value ?? "") || null };
}
</script>

<template>
  <EmhareFormField
    label="University staff member"
    type="select"
    :items="choices"
    :model-value="sponsorship?.staffMember"
    :disabled="disabled"
    @update:model-value="changeDeclaration('staffMember', $event)"
  />
  <EmhareFormField
    label="Dependant of a University staff member"
    type="select"
    :items="choices"
    :model-value="sponsorship?.staffDependant"
    :disabled="disabled"
    @update:model-value="changeDeclaration('staffDependant', $event)"
  />
  <EmhareFormField
    v-if="sponsorship?.staffMember || sponsorship?.staffDependant"
    label="Staff employment code number"
    :model-value="sponsorship.employeeNumber"
    :error="errors?.['Staff employment code number']"
    required
    :disabled="disabled"
    @update:model-value="changeDetail('employeeNumber', $event)"
  />
  <EmhareFormField
    v-if="sponsorship?.staffDependant"
    label="Relationship to the staff member"
    :model-value="sponsorship.relationship"
    :error="errors?.['Relationship to the staff member']"
    required
    :disabled="disabled"
    @update:model-value="changeDetail('relationship', $event)"
  />
</template>
