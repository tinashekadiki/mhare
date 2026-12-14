<!-- Author: Tinashe K -->
<script setup lang="ts">
definePageMeta({ public: true });

const route = useRoute();
const auth = useEmhareAuth();

function signIn() {
  const returnTo = typeof route.query.returnTo === "string" ? route.query.returnTo : "/";
  return auth.login(returnTo);
}
</script>

<template>
  <EmhareAuthPanel
    title="You’re signed out"
    description="Sign in to return to your eMhare workspace."
  >
    <UButton color="primary" icon="i-lucide-log-in" @click="signIn">Sign in</UButton>
  </EmhareAuthPanel>
</template>
