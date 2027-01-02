<script setup lang="ts">
// Author: Tinashe K
import EmhareProgrammeRegistrationRules from "@emhare/portal-shell/components/domain/academic/EmhareProgrammeRegistrationRules.vue";
import EmhareRegisterToolbar from "@emhare/portal-shell/components/tables/EmhareRegisterToolbar.vue";
import { useServerRegister } from "@emhare/portal-shell/composables/useServerRegister";
import type { ProgrammeSummary } from "@emhare/portal-shell/types/academic";

defineOptions({ name: "AcademicRegistrationRulesPage" });
definePageMeta({
  layout: "dashboard",
  requiredAnyPermissions: [
    "ACADEMIC_REGISTRATION_RULE_READ",
    "ACADEMIC_REGISTRATION_RULE_MANAGE",
    "ACADEMIC_REGISTRATION_RULE_APPROVE",
  ],
});

const route = useRoute();
const programmeSearch = ref("");
const programmes = useServerRegister("programmes", () => ({}), programmeSearch);
const programmeId = computed(() =>
  typeof route.query.programmeId === "string" ? route.query.programmeId : "",
);
const selectedProgramme = ref<ProgrammeSummary>();
const programmeError = ref("");
const api = useEmhareApi();
const programmeColumns = [
  { accessorKey: "code", header: "Code" },
  { accessorKey: "name", header: "Programme", enableHiding: false },
  { accessorKey: "owningAcademicUnitName", header: "Owner" },
  { accessorKey: "programmeLevelName", header: "Level" },
  { accessorKey: "status", header: "Status" },
];

function programmeLocation(id: string) {
  return { path: "/operations/academic-registration-rules", query: { programmeId: id } };
}

function selectProgramme(_event: Event, row: { original: ProgrammeSummary }) {
  return navigateTo(programmeLocation(row.original.id));
}

let registerStarted = false;
watch(
  programmeId,
  async (id, _, onCleanup) => {
    selectedProgramme.value = undefined;
    programmeError.value = "";
    if (!id) {
      if (!registerStarted) {
        registerStarted = true;
        await programmes.refresh();
      }
      return;
    }

    let current = true;
    onCleanup(() => {
      current = false;
    });
    try {
      const programme = await programmes.find(id);
      if (!current) return;
      if (programme) selectedProgramme.value = programme;
      else programmeError.value = "Programme not found.";
    } catch (error) {
      if (current) programmeError.value = api.errorMessage(error);
    }
  },
  { immediate: true },
);
</script>

<template>
  <UDashboardPanel id="academic-registration-rules">
    <template #header>
      <EmhareRegisterToolbar v-if="!programmeId" title="Programmes">
        <UInput
          v-model="programmeSearch"
          type="search"
          icon="i-lucide-search"
          aria-label="Search programmes"
          placeholder="Search programmes"
          class="min-w-44 grow sm:max-w-96"
        />
      </EmhareRegisterToolbar>
    </template>
    <template #body>
      <section v-show="!programmeId" class="emhare-panel min-w-0 shrink-0 overflow-hidden">
        <EmharePaginatedTable
          v-bind="programmes.table"
          :data="programmes.items"
          :columns="programmeColumns"
          :loading="programmes.loading"
          :ui="{ th: 'px-3 py-2', td: 'px-3 py-2' }"
          sticky
          @select="selectProgramme"
        >
          <template #code-cell="{ row }">
            <span class="font-mono font-semibold text-primary">{{ row.original.code }}</span>
          </template>
          <template #name-cell="{ row }">
            <NuxtLink
              :to="programmeLocation(row.original.id)"
              class="block min-w-48 max-w-xl whitespace-normal font-medium text-primary underline-offset-4 hover:underline"
              >{{ row.original.name }}</NuxtLink
            >
          </template>
          <template #owningAcademicUnitName-cell="{ row }">
            <span class="block max-w-xs whitespace-normal">{{
              row.original.owningAcademicUnitName
            }}</span>
          </template>
          <template #status-cell="{ row }">
            <EmhareStatusPill
              :label="row.original.status"
              :tone="row.original.status === 'ACTIVE' ? 'success' : 'neutral'"
            />
          </template>
          <template #empty>
            <div v-if="programmes.error" role="alert">
              {{ programmes.error }}
              <UButton label="Retry" variant="link" @click="programmes.refresh" />
            </div>
            <template v-else>{{
              programmes.filtered ? "No matching programmes." : "No programmes available."
            }}</template>
          </template>
        </EmharePaginatedTable>
      </section>
      <template v-if="programmeId">
        <NuxtLink
          to="/operations/academic-registration-rules"
          class="inline-flex w-fit items-center gap-1.5 text-sm font-medium text-primary hover:underline"
        >
          <UIcon name="i-lucide-arrow-left" class="size-4" />
          Back to programmes
        </NuxtLink>
        <p v-if="programmeError" role="alert" class="text-sm text-error">{{ programmeError }}</p>
        <EmhareProgrammeRegistrationRules
          v-else-if="selectedProgramme"
          :key="selectedProgramme.id"
          :programme="selectedProgramme"
        />
        <p v-else role="status" class="text-sm text-muted">Loading programme…</p>
      </template>
    </template>
  </UDashboardPanel>
</template>
