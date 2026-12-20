<script setup lang="ts">
// Author: Tinashe K
import EmhareRegistrationFilters from "./EmhareRegistrationFilters.vue";
type Review = {
  id: string;
  applicationNumber: string;
  applicantName: string;
  programmeName: string;
  declaredStudentNumber: string | null;
};
const api = useEmhareApi();
const { showError } = useEmhareConfirm();
const emit = defineEmits<{ verified: [] }>();
const reviews = ref<Review[]>([]);
const selected = ref<Review | null>(null);
const number = ref("");
const evidence = ref("");
const loading = ref(false);
const errorMessage = ref("");
const path = "/api/student-records/conversions/identity-reviews";
const page = ref(1);
const total = ref(0);
const filters = ref("");
let generation = 0;
async function apply(query: string) {
  filters.value = query ? "&" + query : "";
  page.value = 1;
  await load();
}
async function changePage(next: number) {
  page.value = next;
  await load();
}
async function load(): Promise<void> {
  const ticket = ++generation;
  loading.value = true;
  errorMessage.value = "";
  try {
    const result = await api.request<{ items: Review[]; totalElements: number }>(
      `${path}?page=${page.value - 1}&size=25${filters.value}`,
    );
    if (ticket !== generation) return;
    reviews.value = result.items;
    total.value = result.totalElements;
    if (page.value > 1 && !reviews.value.length)
      await changePage(Math.max(1, Math.ceil(total.value / 25)));
  } catch (error) {
    if (ticket !== generation) return;
    reviews.value = [];
    total.value = 0;
    errorMessage.value = api.errorMessage(error);
  } finally {
    if (ticket === generation) loading.value = false;
  }
}
onMounted(load);
function inspect(item: Review) {
  selected.value = item;
  number.value = item.declaredStudentNumber ?? "";
  evidence.value = "";
}
async function verify() {
  if (!selected.value || loading.value || !number.value.trim() || evidence.value.trim().length < 10)
    return;
  loading.value = true;
  try {
    await api.request(path + "/" + selected.value.id + "/verify", {
      method: "POST",
      body: { permanentNumber: number.value.trim(), evidence: evidence.value.trim() },
    });
    selected.value = null;
    await load();
    emit("verified");
  } catch (error) {
    await showError("Student identity could not be verified", api.errorMessage(error));
  } finally {
    loading.value = false;
  }
}
</script>
<template>
  <section class="space-y-3 rounded-lg border border-default p-4" aria-label="Returning students">
    <div class="flex items-center justify-between">
      <h2 class="font-semibold">Returning students awaiting identity verification</h2>
      <UButton label="Refresh identity reviews" variant="ghost" :loading="loading" @click="load" />
    </div>
    <EmhareRegistrationFilters
      label="identity reviews"
      :fields="{
        applicationNumber: 'Application',
        applicantName: 'Applicant',
        programmeName: 'Programme',
        declaredStudentNumber: 'Previous number',
      }"
      @apply="apply"
    />
    <UPagination
      v-if="total > 25"
      :page="page"
      :total="total"
      :items-per-page="25"
      @update:page="changePage"
    />
    <p v-if="errorMessage" role="alert">{{ errorMessage }}</p>
    <p v-else-if="!loading && !reviews.length" class="text-sm text-muted">
      No identities await verification.
    </p>
    <div
      v-for="item in reviews"
      :key="item.id"
      class="flex flex-wrap items-center justify-between gap-2"
    >
      <span>
        <EmhareCompactRecordLink kind="returning-student-reviews" :record-id="item.id">
          {{ item.applicationNumber }} · {{ item.applicantName }} · {{ item.programmeName }}
        </EmhareCompactRecordLink></span
      ><UButton label="Review identity" variant="outline" @click="inspect(item)" />
    </div>
    <form v-if="selected" class="space-y-2" @submit.prevent="verify">
      <p class="font-medium">{{ selected.applicationNumber }} · {{ selected.applicantName }}</p>
      <EmhareFormField v-model="number" label="Verified permanent student number" required />
      <EmhareFormField
        v-model="evidence"
        label="Historical identity evidence checked"
        type="textarea"
        required
      />
      <UButton
        type="submit"
        label="Verify and link student"
        :disabled="!number.trim() || evidence.trim().length < 10"
        :loading="loading"
      />
      <UButton type="button" label="Cancel" variant="ghost" @click="selected = null" />
    </form>
  </section>
</template>
