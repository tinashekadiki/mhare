<script setup lang="ts">
// Author: Tinashe K
definePageMeta({ helpAudience: "staff", layout: "dashboard" });
const route = useRoute();
const portalBase = useRuntimeConfig().app.baseURL;
useHead({ title: "Business process help · eMhare" });
</script>

<template>
  <UDashboardPanel>
    <template #body>
      <EmhareHelpLibrary
        audience="staff"
        :topic-id="String(route.query.topic ?? '')"
        :portal-base="portalBase"
        :asset="String(route.query.asset ?? '')"
        :fragment="route.hash"
      />
    </template>
  </UDashboardPanel>
</template>
