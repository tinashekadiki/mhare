<script setup lang="ts">
// Author: Tinashe K
import EmhareReportPage from "@emhare/portal-shell/components/reports/EmhareReportPage.vue";
import EmhareRecentReports from "@emhare/portal-shell/components/reports/EmhareRecentReports.vue";
import { operationalDashboardModules } from "@emhare/portal-shell/utils/operational-dashboard";
import { useReportRuns } from "@emhare/portal-shell/composables/useReportRuns";
import EmhareRemoteSelect from "@emhare/portal-shell/components/forms/EmhareRemoteSelect.vue";
definePageMeta({ layout: "dashboard", key: (route) => route.fullPath });
const route = useRoute(),
  auth = useEmhareAuth();
const selectedModule = String(route.params.module);
const definition = operationalDashboardModules.find((item) => item.key === selectedModule);
const title = definition?.shortLabel || "Communications";
const { generate, starting, startError } = useReportRuns();
const period = ref(useAcademicPeriodContext().selectedAcademicPeriodId.value || "ALL");
const search = ref("");
const options =
  selectedModule === "finance"
    ? [
        ...(auth.hasPermission("FINANCE_STUDENT_ACCOUNT_READ")
          ? [{ label: "Student balances", value: "balances" }]
          : []),
        ...(auth.hasPermission("FINANCE_COLLECTIONS_READ")
          ? [{ label: "Payment reconciliation", value: "payments" }]
          : []),
        ...([
          "FINANCE_STUDENT_ACCOUNT_READ",
          "FINANCE_FEE_CATALOGUE_READ",
          "FINANCE_BILLING_READ",
          "FINANCE_COLLECTIONS_READ",
        ].every(auth.hasPermission)
          ? [{ label: "Finance overview", value: "finance" }]
          : []),
      ]
    : selectedModule === "communications"
      ? [{ label: "Editorial register", value: selectedModule }]
      : definition && selectedModule !== "admissions"
        ? [{ label: title + " overview", value: selectedModule }]
        : [];
if (!options.length) throw createError({ statusCode: 403, statusMessage: "Report unavailable" });
const code = ref(
  options.find((option) => option.value === route.query.report)?.value || options[0]!.value,
);
const searchable = computed(() => ["balances", "payments", "communications"].includes(code.value));
function start() {
  const parameters: Record<string, string> = {};
  if (searchable.value && search.value.trim()) parameters.search = search.value.trim();
  if (code.value === "student-records" && period.value !== "ALL")
    parameters.academicPeriodId = period.value;
  return generate("overview", code.value, parameters);
}
</script>
<template>
  <UDashboardPanel>
    <template #header
      ><UDashboardNavbar :title="title + ' reports'"
        ><template #leading
          ><UButton
            aria-label="Back to module"
            :to="definition?.dashboardPath || '/operations/communications'"
            icon="i-lucide-arrow-left"
            color="neutral"
            variant="ghost" /></template></UDashboardNavbar
    ></template>
    <template #body>
      <EmhareReportPage action="Generate" :loading="starting" :error="startError" @generate="start">
        <template #filters>
          <div class="grid gap-3 md:grid-cols-2">
            <UFormField label="Report"
              ><USelect v-model="code" aria-label="Report" :items="options" class="w-full"
            /></UFormField>
            <UFormField v-if="searchable" label="Search"
              ><UInput
                v-model="search"
                placeholder="All records"
                aria-label="Search records"
                icon="i-lucide-search"
                class="w-full"
                @keyup.enter="start"
            /></UFormField>
            <UFormField v-if="code === 'student-records'" label="Academic period"
              ><EmhareRemoteSelect
                v-model="period"
                aria-label="Academic period"
                resource="academicPeriods"
                :items="[{ label: 'All academic periods', value: 'ALL' }]"
                class="w-full"
            /></UFormField></div
        ></template>
        <EmhareRecentReports
          source="overview"
          :codes="options.map((item) => item.value)"
        /> </EmhareReportPage
    ></template>
  </UDashboardPanel>
</template>
