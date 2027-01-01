<script setup lang="ts">
// Author: Tinashe K
import { contextualHelpDestination } from "../../utils/business-help";
</script>
<template>
  <footer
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
</template>
