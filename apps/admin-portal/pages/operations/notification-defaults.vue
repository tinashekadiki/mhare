<script setup lang="ts">
// Author: Tinashe K
import EmhareDeliveryDefaults from "@emhare/portal-shell/components/domain/notifications/EmhareDeliveryDefaults.vue";
definePageMeta({ layout: "dashboard" });
</script>
<template>
  <UDashboardPanel id="notification-defaults">
    <template #header><UDashboardNavbar title="Email and SMS defaults" /></template>
    <template #body>
      <p class="text-sm text-muted">
        These settings apply to queued notifications and retries. Sign-in and password reset emails
        are managed by Keycloak.
      </p>
      <div class="grid items-start gap-4 lg:grid-cols-2">
        <EmhareDeliveryDefaults channel="EMAIL" />
        <EmhareDeliveryDefaults channel="SMS" />
      </div>
    </template>
  </UDashboardPanel>
</template>
