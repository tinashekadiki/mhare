<script setup lang="ts">
// Author: Tinashe K
definePageMeta({
  layout: "dashboard",
  requiredAnyPermissions: [
    "STUDENT_RECORDS_ADMISSION_CORRECTION_CONFIRM",
    "FINANCE_ADMISSION_CORRECTION_CONFIRM",
  ],
});
const auth = useEmhareAuth();
</script>
<template>
  <UDashboardPanel>
    <template #header><UDashboardNavbar title="Admission correction reviews" /></template>
    <template #body>
      <EmhareCorrectionHandoffs
        v-if="auth.hasPermission('STUDENT_RECORDS_ADMISSION_CORRECTION_CONFIRM')"
        owner="registry"
      />
      <EmhareCorrectionHandoffs
        v-if="auth.hasPermission('FINANCE_ADMISSION_CORRECTION_CONFIRM')"
        owner="finance"
      />
    </template>
  </UDashboardPanel>
</template>
