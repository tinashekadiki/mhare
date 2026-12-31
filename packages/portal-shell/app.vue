<script setup lang="ts">
// Author: Tinashe K
import { provide, ref } from "vue";
import { slowGatewayRequests } from "./utils/gateway";
import { contextualHelpDestination } from "./utils/business-help";
import EmhareAnalyticsConsent from "./components/shell/EmhareAnalyticsConsent.vue";

const clarityProjectId = import.meta.env.VITE_EMHARE_CLARITY_PROJECT_ID ?? "";
const consent = ref<InstanceType<typeof EmhareAnalyticsConsent>>();
if (clarityProjectId) provide("openAnalyticsSettings", () => consent.value?.openSettings());
</script>

<template>
  <UApp>
    <div
      v-if="slowGatewayRequests"
      role="progressbar"
      aria-label="Processing requests"
      class="pointer-events-none fixed inset-x-0 top-0 z-[100] h-1 overflow-hidden bg-primary/15"
    >
      <div class="request-indicator h-full w-1/3 rounded-full bg-primary" />
    </div>
    <NuxtLayout>
      <NuxtPage />
    </NuxtLayout>
    <footer
      v-if="$router.hasRoute('help') && !$route.meta?.ownFooter"
      class="flex flex-wrap justify-center gap-x-5 gap-y-2 border-t border-emhare-border bg-default px-5 py-3 text-sm"
    >
      <NuxtLink to="/help" class="font-semibold text-uzazure-800 underline"
        >Business process help</NuxtLink
      >
      <NuxtLink
        v-if="$route.name !== 'help'"
        :to="
          contextualHelpDestination(
            String($router.resolve({ name: 'help' }).meta.helpAudience),
            $route.path,
          )
        "
        class="text-uzazure-800 underline"
        >Help for this page</NuxtLink
      >
    </footer>
    <EmhareAnalyticsConsent ref="consent" v-if="clarityProjectId" :project-id="clarityProjectId" />
  </UApp>
</template>

<style src="./assets/css/main.css"></style>

<style scoped>
@media (prefers-reduced-motion: no-preference) {
  .request-indicator {
    animation: request-progress 1.3s ease-in-out infinite alternate;
  }
  @keyframes request-progress {
    to {
      transform: translateX(200%);
    }
  }
}
</style>
