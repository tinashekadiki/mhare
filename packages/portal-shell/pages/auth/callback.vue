<script setup lang="ts">
import { publicMountPath } from "@emhare/portal-shell/utils/public-path";
definePageMeta({ public: true });

const auth = useEmhareAuth();
const targetPath = await auth.handleCallback();
await navigateTo(targetPath, { replace: true, external: Boolean(publicMountPath()) });
</script>

<template>
  <UContainer class="py-10">
    <UAlert
      color="primary"
      variant="soft"
      icon="i-lucide-shield-check"
      title="Completing sign in"
      description="Your secure session is being established."
    />
  </UContainer>
</template>
