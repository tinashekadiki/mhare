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
const reviewTabs = computed(() => [
  ...(auth.hasPermission("STUDENT_RECORDS_ADMISSION_CORRECTION_CONFIRM")
    ? [{ label: "Registry", value: "registry" as const }]
    : []),
  ...(auth.hasPermission("FINANCE_ADMISSION_CORRECTION_CONFIRM")
    ? [{ label: "Finance", value: "finance" as const }]
    : []),
]);
const route = useRoute();
const activeReview = ref(reviewTabs.value[0]?.value);
watch(
  () => route.query.tab,
  (tab) => {
    const requested = reviewTabs.value.find((item) => item.value === tab);
    if (requested) activeReview.value = requested.value;
  },
  { immediate: true },
);
</script>
<template>
  <UDashboardPanel>
    <template #header><UDashboardNavbar title="Admission correction reviews" /></template>
    <template #body>
      <UTabs
        v-if="reviewTabs.length > 1"
        :items="reviewTabs"
        v-model="activeReview"
        :content="false"
      />
      <EmhareCorrectionHandoffs
        v-for="tab in reviewTabs.filter((item) => item.value === activeReview)"
        :key="tab.value"
        :owner="tab.value"
        :show-heading="reviewTabs.length === 1"
      />
    </template>
  </UDashboardPanel>
</template>
