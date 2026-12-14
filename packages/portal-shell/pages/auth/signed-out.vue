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
  <UContainer class="py-12">
    <h1 class="text-2xl font-semibold text-highlighted">You’re signed out</h1>
    <UButton class="mt-4" color="primary" @click="signIn">Sign in</UButton>
  </UContainer>
</template>
