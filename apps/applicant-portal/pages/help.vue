<script setup lang="ts">
// Author: Tinashe K
definePageMeta({ helpAudience: "applicant" });
const route = useRoute();
const portalBase = useRuntimeConfig().app.baseURL;
useHead({ title: "Business process help · eMhare" });
</script>

<template>
  <EmhareHelpLibrary
    audience="applicant"
    :topic-id="String(route.query.topic ?? '')"
    :portal-base="portalBase"
    :asset="String(route.query.asset ?? '')"
    :fragment="route.hash"
  />
</template>
