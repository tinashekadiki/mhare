<script setup lang="ts">
// Author: Tinashe K
import { compactRegisters } from "../../../../utils/compact-registers";
import type { RecordAudit } from "@emhare/portal-shell/types/record-audit";

definePageMeta({ layout: "dashboard" });

interface CompactRegisterRecord {
  details: { title: string; reference: string; facts: { label: string; value: string | null }[] };
  audit: RecordAudit | null;
}

const route = useRoute();
const api = useEmhareApi();
const access = useOperationsAccess();
const register = computed(() => compactRegisters.get(String(route.params.kind)));
const recordId = computed(() => String(route.params.recordId));
const readable = computed(
  () => register.value && access.canAccessNavigationItem(register.value.path),
);
const workspacePaths: Record<string, string> = {
  applications: "/operations/admissions/",
  intakes: "/operations/academic-calendar/intakes/",
  "admission-requirement-sets": "/operations/programme-requirements/",
};
const workspaceLink = computed(() => {
  const base = workspacePaths[String(route.params.kind)];
  return base ? base + encodeURIComponent(recordId.value) : "";
});
const tab = computed(() => (route.query.tab === "audit" ? "audit" : "details"));
const endpoint = computed(() =>
  readable.value && register.value
    ? `${register.value.api}/${encodeURIComponent(recordId.value)}`
    : "",
);
const { data, pending, error, refresh } = await useAsyncData<CompactRegisterRecord | null>(
  computed(() => "compact-register:" + endpoint.value),
  () =>
    endpoint.value ? api.request<CompactRegisterRecord>(endpoint.value) : Promise.resolve(null),
  { server: false, dedupe: "cancel" },
);
const {
  data: history,
  pending: auditLoading,
  error: auditError,
  refresh: refreshAudit,
} = await useAsyncData<RecordAudit | null>(
  computed(() => "compact-register-audit:" + endpoint.value + ":" + tab.value),
  async () => {
    if (!endpoint.value || tab.value !== "audit") return null;
    const result = await api.request<CompactRegisterRecord>(endpoint.value + "?audit=true");
    return result.audit;
  },
  { server: false, dedupe: "cancel" },
);
const facts = computed(
  () => data.value?.details.facts.map(({ label, value }) => ({ label, value: value ?? "—" })) ?? [],
);
function selectTab(value: "details" | "audit") {
  return navigateTo(
    { path: route.path, query: value === "audit" ? { tab: "audit" } : {} },
    { replace: true },
  );
}
</script>

<template>
  <UDashboardPanel>
    <template #header>
      <UDashboardNavbar :title="register?.label ?? 'Record details'">
        <template #leading><UDashboardSidebarCollapse /></template>
      </UDashboardNavbar>
    </template>
    <template #body>
      <EmhareCompactRecordDetail
        v-if="register && readable && data"
        :title="data.details.title"
        :reference="data.details.reference"
        :register-label="register.label"
        :register-to="register.path"
        :tab="tab"
        :facts="facts"
        @update:tab="selectTab"
      >
        <template #actions>
          <UButton
            v-if="workspaceLink"
            :to="workspaceLink"
            label="Open record workspace"
            variant="outline"
            color="neutral"
            icon="i-lucide-arrow-up-right"
          />
        </template>
        <template #audit>
          <EmhareRecordAuditHistory v-if="history" :history="history" />
          <USkeleton v-else-if="auditLoading" class="h-28 w-full" />
          <div v-else-if="auditError" class="space-y-3">
            <UAlert title="Audit history unavailable" color="neutral" variant="soft" />
            <UButton
              label="Retry audit history"
              color="neutral"
              variant="outline"
              @click="refreshAudit()"
            />
          </div>
        </template>
      </EmhareCompactRecordDetail>
      <div v-else class="mx-auto w-full max-w-7xl space-y-4 p-4 sm:p-6">
        <UButton
          v-if="register && readable"
          :to="register.path"
          :label="'Back to ' + register.label"
          color="neutral"
          variant="ghost"
          icon="i-lucide-arrow-left"
        />
        <USkeleton v-if="pending" class="h-40 w-full" />
        <UAlert
          v-else
          title="Record unavailable"
          description="You may need permission to view this record, or it may no longer be available."
          color="neutral"
          variant="soft"
        />
        <UButton v-if="error" label="Retry" color="neutral" variant="outline" @click="refresh()" />
      </div>
    </template>
  </UDashboardPanel>
</template>
