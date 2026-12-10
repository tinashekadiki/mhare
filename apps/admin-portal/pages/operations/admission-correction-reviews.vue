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
  <main class="space-y-5 p-4">
    <h1 class="text-2xl font-semibold">Admission correction reviews</h1>
    <EmhareCorrectionHandoffs
      v-if="auth.hasPermission('STUDENT_RECORDS_ADMISSION_CORRECTION_CONFIRM')"
      owner="registry"
    />
    <EmhareCorrectionHandoffs
      v-if="auth.hasPermission('FINANCE_ADMISSION_CORRECTION_CONFIRM')"
      owner="finance"
    />
  </main>
</template>
