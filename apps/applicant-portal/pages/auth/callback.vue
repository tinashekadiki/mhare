<script setup lang="ts">
import { publicMountPath } from "@emhare/portal-shell/utils/public-path";
definePageMeta({ public: true });

const auth = useEmhareAuth();
const { query } = useRoute();
if (
  query.error === "temporarily_unavailable" &&
  query.error_description === "authentication_expired"
) {
  // Leave the pending sign-in for the tab that opened the verification email.
  await navigateTo("/", { replace: true });
} else {
  const targetPath = await auth.handleCallback();
  await navigateTo(targetPath, { replace: true, external: Boolean(publicMountPath()) });
}
</script>

<template>
  <EmhareAuthPanel
    title="Completing sign in"
    description="Your secure session is being established."
  />
</template>
