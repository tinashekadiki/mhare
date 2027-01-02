<script setup lang="ts">
// Author: Tinashe K
import { compactRegisters } from "../../../../utils/compact-registers";
import {
  compactActionRule,
  compactWorkflowActions,
  type CompactAction,
  type CompactWorkflowAction,
} from "../../../../utils/compact-register-actions";
import type { RecordAudit } from "@emhare/portal-shell/types/record-audit";

import { checkEcoCashPayment } from "@emhare/portal-shell/utils/application-payment";
import { openRegisterDocument } from "../../../../utils/open-register-document";
import { resolveAuditActorNames } from "../../../../utils/compact-audit-actors";

definePageMeta({
  layout: "dashboard",
  breadcrumbLabel: "Record details",
  middleware: (to) => {
    if (
      to.params.kind !== "platform-users" ||
      to.query.includeDeleted === "true" ||
      !useEmhareAuth().hasPermission("CORE_USER_MANAGE")
    )
      return;

    return navigateTo({
      path: "/operations/core",
      query: {
        tab: "users",
        recordKind: "platform-users",
        recordId: to.params.recordId,
        recordAction: "edit",
        recordScope: to.query.tab === "audit" ? "audit" : undefined,
      },
    });
  },
});

interface CompactRegisterRecord {
  details: {
    title: string;
    reference: string;
    deleted?: boolean;
    facts: { label: string; value: string | null }[];
  };
  audit: RecordAudit | null;
  actionFacts?: Record<string, string>;
}

const route = useRoute();
const api = useEmhareApi();
const auth = useEmhareAuth();
const access = useOperationsAccess();
const { confirmAction, showError } = useEmhareConfirm();
const toast = useToast();
const actionBusy = ref(false);
const register = computed(() => compactRegisters.get(String(route.params.kind)));
const recordId = computed(() => String(route.params.recordId));
const includeDeleted = computed(() => route.query.includeDeleted === "true");
const deleted = computed(() => data.value?.details.deleted === true);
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
const registerBackTarget = computed(() => {
  const path = register.value?.path ?? "/operations";
  if (!deleted.value) return path;
  const query = new URLSearchParams({ status: "deleted" });
  const kind = String(route.params.kind);
  if (kind === "curriculum-modules") {
    query.set("programmeId", fact("Programme ID") ?? "");
    query.set("versionId", fact("Programme version ID") ?? "");
  }
  if (["lookup-sets", "lookup-values", "countries"].includes(kind)) {
    query.set("reference", kind);
    if (kind === "lookup-values") query.set("lookupSetId", fact("Lookup set ID") ?? "");
  }
  return path + "?" + query.toString();
});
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
const draftCurriculumImport = computed(() => {
  if (
    route.params.kind !== "programme-versions" ||
    fact("Status") !== "DRAFT" ||
    !auth.hasPermission("ACADEMIC_SETUP_CURRICULUM_MODULE_CREATE")
  )
    return;
  const programmeId = fact("Programme ID");
  if (!programmeId) return;
  return {
    path: "/operations/catalogue-imports",
    query: {
      dataset: "curriculum-modules",
      programmeId,
      versionId: recordId.value,
      from: "version-record",
    },
  };
});
const tab = computed(() => (route.query.tab === "audit" ? "audit" : "details"));
const endpoint = computed(() =>
  readable.value && register.value
    ? `${register.value.api}/${encodeURIComponent(recordId.value)}${includeDeleted.value ? "?includeDeleted=true" : ""}`
    : "",
);
const { data, pending, error, refresh } = await useAsyncData<CompactRegisterRecord | null>(
  computed(() => "compact-register:" + endpoint.value),
  () =>
    endpoint.value ? api.request<CompactRegisterRecord>(endpoint.value) : Promise.resolve(null),
  { server: false, dedupe: "cancel" },
);
async function loadAuditPage(cursor = "") {
  if (!endpoint.value || tab.value !== "audit") return null;
  const { audit: history } = await api.request<CompactRegisterRecord>(
    endpoint.value +
      (includeDeleted.value ? "&audit=true" : "?audit=true") +
      (cursor ? "&auditCursor=" + encodeURIComponent(cursor) : ""),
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
}
const {
  data: audit,
  pending: auditLoading,
  error: auditError,
  refresh: refreshAudit,
} = await useAsyncData<{ history: RecordAudit; actorNames: Record<string, string> } | null>(
  computed(() => "compact-register-audit:" + endpoint.value + ":" + tab.value),
  () => loadAuditPage(),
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
  if (!register.value || !data.value || deleted.value) return [];
  const kind = String(route.params.kind);
  const status = fact("Status");
  if (kind === "application-types" && status === "ARCHIVED") return [];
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
const workflowActions = computed(() =>
  deleted.value
    ? []
    : compactWorkflowActions(
        String(route.params.kind),
        {
          ...Object.fromEntries(recordFacts.value.map(({ label, value }) => [label, value])),
          ...data.value?.actionFacts,
        },
        auth.hasPermission,
      ),
);
function workflowTarget(actionId: string) {
  if (actionId === "application-types") return "/operations/application-types";
  if (actionId === "bank-reconciliation") {
    return {
      path: "/operations/application-fee-payments",
      query: { reference: fact("Reference") },
    };
  }
  return {
    path: register.value!.path,
    query: {
      recordKind: String(route.params.kind),
      recordId: recordId.value,
      recordAction: actionId,
    },
  };
}
async function openDocument() {
  actionBusy.value = true;
  try {
    await openRegisterDocument(
      api.request,
      recordId.value,
      route.params.kind === "uploaded-documents",
    );
  } catch (error) {
    await showError("Document could not be opened", api.errorMessage(error));
  } finally {
    actionBusy.value = false;
  }
}
async function checkEcoCashAttempt() {
  actionBusy.value = true;
  try {
    const attemptId = recordId.value;
    const confirmed = await confirmAction({
      title: "Check this payment with EcoCash?",
      text: "A confirmed provider result can reconcile the payment against the application fee.",
      confirmButtonText: "Check with EcoCash",
    });
    if (!confirmed) return;
    const state = await checkEcoCashPayment(api.request, attemptId);
    toast.add({ title: "EcoCash payment status", description: state });
    await refresh();
  } catch (error) {
    await showError("EcoCash attempt could not be checked", api.errorMessage(error));
  } finally {
    actionBusy.value = false;
  }
}
const recordCommands = {
  download: openDocument,
  "check-ecocash": checkEcoCashAttempt,
};
function recordCommand(mode: CompactWorkflowAction["mode"]) {
  return mode && recordCommands[mode];
}
function selectTab(value: "details" | "audit") {
  const query = { ...route.query, tab: value === "audit" ? "audit" : undefined };
  return navigateTo({ path: route.path, query }, { replace: true });
}
</script>

<template>
  <UDashboardPanel>
    <template v-if="!data || !readable" #header>
      <UDashboardNavbar :title="register?.label ?? 'Record details'" />
    </template>
    <template #body>
      <EmhareCompactRecordDetail
        v-if="register && readable && data"
        :title="data.details.title"
        :reference="data.details.reference"
        :status="deleted ? 'Deleted' : (fact('Status') ?? undefined)"
        :register-label="register.label"
        :register-to="registerBackTarget"
        :tab="tab"
        :facts="facts"
        @update:tab="selectTab"
      >
        <template v-if="!deleted" #actions>
          <EmhareAcademicUnitRecordActions
            v-if="route.params.kind === 'academic-units'"
            :unit-id="recordId"
          />
          <UButton
            v-if="draftCurriculumImport"
            label="Import curriculum Modules"
            icon="i-lucide-upload"
            color="neutral"
            variant="outline"
            :to="draftCurriculumImport"
          />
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
            v-for="action in workflowActions"
            :key="action.id"
            :label="action.label"
            :to="recordCommand(action.mode) ? undefined : workflowTarget(action.id)"
            :loading="Boolean(recordCommand(action.mode)) && actionBusy"
            :color="
              ['reverse', 'reject', 'cancel', 'retire'].includes(action.id) ? 'error' : 'primary'
            "
            variant="outline"
            @click="recordCommand(action.mode)?.()"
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
        <section
          v-if="!deleted && route.params.kind === 'uploaded-documents'"
          aria-label="Document preview"
          class="emhare-panel p-3"
        >
          <EmhareEvidencePreview
            :document-id="encodeURIComponent(recordId)"
            :label="data.details.title"
            class="[&_iframe]:h-[70dvh] [&_img]:max-h-[70dvh]"
          />
        </section>
        <EmhareAcademicUnitRelations
          v-if="!deleted && route.params.kind === 'academic-units'"
          :unit-id="recordId"
          :can-read-programmes="access.canAccessNavigationItem('/operations/programmes')"
          :can-read-modules="access.canAccessNavigationItem('/operations/modules')"
        />
        <template #audit>
          <EmhareRecordAuditHistory v-if="audit" v-bind="audit" :load-page="loadAuditPage" />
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
      <div v-else class="min-w-0 space-y-3">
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
