<script setup lang="ts">
// Author: Tinashe K
import type { FurtherStudy } from "@emhare/portal-shell/utils/portal-access";
const props = defineProps<{ view: "home" | "start" | "application" }>();
const api = useEmhareApi();
const study = ref<FurtherStudy>();
const error = ref("");
async function load() {
  error.value = "";
  try {
    study.value = await api.request<FurtherStudy>("/api/student-records/me/further-study");
    if (props.view === "start" && !study.value.eligible) {
      await navigateTo("/student/admissions", { replace: true });
    }
  } catch (cause) {
    error.value = api.errorMessage(cause, "Unable to verify your programme status.");
  }
}
onMounted(load);
</script>

<template>
  <UContainer v-if="error" class="py-6">
    <UAlert color="error" :title="error" />
    <UButton class="mt-3" label="Try again" @click="load" />
  </UContainer>
  <USkeleton
    v-else-if="!study"
    class="mx-auto mt-6 h-20 max-w-5xl"
    aria-label="Checking programme status"
  />
  <EmhareApplications v-else-if="view === 'home'" :study="study" />
  <EmhareApplicationStart v-else-if="view === 'start' && study.eligible" student />
  <EmhareApplicationWorkspace v-else-if="view === 'application'" :study="study" />
</template>
