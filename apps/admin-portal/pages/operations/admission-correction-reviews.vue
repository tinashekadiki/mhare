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
  <main class="min-w-0 flex-1 space-y-4 overflow-y-auto p-3 sm:p-4">
    <h1
      class="emhare-workspace-masthead rounded-lg px-4 py-3 text-xl font-semibold text-emhare-ink"
    >
      Admission correction reviews
    </h1>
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
