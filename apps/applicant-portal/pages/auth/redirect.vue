<script setup lang="ts">
import { publicMountPath } from "@emhare/portal-shell/utils/public-path";
definePageMeta({ public: true });

const route = useRoute();
const auth = useEmhareAuth();

onMounted(async () => {
  const storedReturnTo = localStorage.getItem("emhare:returnTo");
  const requestedReturnTo = typeof route.query.returnTo === "string" ? route.query.returnTo : "/";
  const candidate =
    requestedReturnTo === "/" && storedReturnTo ? storedReturnTo : requestedReturnTo;
  const returnTo = sanitizePortalReturnPath(
    candidate,
    window.location.origin,
    "applicant",
    window.location,
  );
  if (await auth.requireUser(returnTo)) {
    await navigateTo(returnTo, { replace: true, external: Boolean(publicMountPath()) });
  }
});
</script>

<template>
  <EmhareAuthPanel
    title="Taking you to sign in"
    description="Your eMhare Admissions sign-in page is opening."
  />
</template>
