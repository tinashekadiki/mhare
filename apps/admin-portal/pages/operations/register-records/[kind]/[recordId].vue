<script setup lang="ts">
// Author: Tinashe K
import { compactRegisters } from "../../../../utils/compact-registers";
import { compactActionRule, type CompactAction } from "../../../../utils/compact-register-actions";
import type { RecordAudit } from "@emhare/portal-shell/types/record-audit";

import { resolveAuditActorNames } from "../../../../utils/compact-audit-actors";

definePageMeta({ layout: "dashboard" });

interface CompactRegisterRecord {
  details: { title: string; reference: string; facts: { label: string; value: string | null }[] };
  audit: RecordAudit | null;
}

const route = useRoute();
const api = useEmhareApi();
const auth = useEmhareAuth();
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
const recordFacts = computed(() => data.value?.details.facts ?? []);
const fact = (label: string) => recordFacts.value.find((item) => item.label === label)?.value;
const workspaceLink = computed(() => {
  const kind = String(route.params.kind);
  if (kind === "applicants") {
    return { path: "/operations/applicants", query: { applicantId: recordId.value } };
  }
  if (kind === "programme-versions") {
    const programmeId = fact("Programme ID");
    return programmeId
      ? { path: "/operations/curriculum", query: { programmeId, versionId: recordId.value } }
      : "";
  }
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
  data: audit,
  pending: auditLoading,
  error: auditError,
  refresh: refreshAudit,
} = await useAsyncData<{ history: RecordAudit; actorNames: Record<string, string> } | null>(
  computed(() => "compact-register-audit:" + endpoint.value + ":" + tab.value),
  async () => {
    if (!endpoint.value || tab.value !== "audit") return null;
    const { audit: history } = await api.request<CompactRegisterRecord>(
      endpoint.value + "?audit=true",
    );
    if (!history) return null;
    const actorNames = await resolveAuditActorNames(history, {
      currentUser: auth.currentUserProfile?.value?.user,
      canReadDirectory: auth.hasPermission("CORE_AUDIT_READ"),
      lookup: (ids) =>
        api.request<Record<string, string>>(
          "/api/core/audit-actors?ids=" + encodeURIComponent(ids.join(",")),
        ),
    });
    return { history, actorNames };
  },
  { server: false, dedupe: "cancel" },
);
const facts = computed(() =>
  recordFacts.value
    .filter(
      ({ label }) => !["Lookup set ID", "Programme ID", "Programme version ID"].includes(label),
    )
    .map(({ label, value }) => ({ label, value: value ?? "—" })),
);
const applicantEditLink = computed(() =>
  route.params.kind === "applicants" &&
  (auth.hasPermission("ADMISSIONS_APPLICANT_CORRECT") ||
    auth.hasPermission("ADMISSIONS_APPLICATION_REVIEW"))
    ? {
        path: "/operations/applicants",
        query: { applicantId: recordId.value, editProfile: "true" },
      }
    : undefined,
);
const recordActions = computed(() => {
  if (!register.value || !data.value) return [];
  const kind = String(route.params.kind);
  const status = fact("Status");
  const scope = fact("Lookup set ID");
  const programmeId = fact("Programme ID");
  const versionId = fact("Programme version ID");
  const actions: CompactAction[] = ["edit", "delete"];
  return actions.flatMap((action) => {
    const rule = compactActionRule(kind, action);
    if (!rule || !auth.hasPermission(rule.permission) || (rule.status && rule.status !== status)) {
      return [];
    }
    return [
      {
        action,
        label: rule.label,
        to: {
          path: register.value!.path,
          query: {
            recordKind: kind,
            recordId: recordId.value,
            recordAction: action,
            recordScope: scope,
            programmeId,
            versionId,
          },
        },
      },
    ];
  });
});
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
            v-if="applicantEditLink"
            :to="applicantEditLink"
            label="Edit profile"
            icon="i-lucide-pencil"
          />
          <UButton
            v-for="{ action, label, to } in recordActions"
            :key="action"
            :to="to"
            :label="label"
            :color="action === 'delete' ? 'error' : 'primary'"
            :variant="action === 'delete' ? 'outline' : 'solid'"
            :icon="action === 'delete' ? 'i-lucide-trash-2' : 'i-lucide-pencil'"
          />
          <UButton
            v-if="workspaceLink"
            :to="workspaceLink"
            :label="
              route.params.kind === 'applicants'
                ? 'Open applicant profile'
                : 'Open record workspace'
            "
            variant="outline"
            color="neutral"
            icon="i-lucide-arrow-up-right"
          />
        </template>
        <template #audit>
          <EmhareRecordAuditHistory v-if="audit" v-bind="audit" />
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
