<script setup lang="ts">
import EmhareRowAction from "@emhare/portal-shell/components/actions/EmhareRowAction.vue";
import { useFinanceRegister } from "@emhare/portal-shell/composables/useFinanceRegister";

import EmhareRemoteSelect from "@emhare/portal-shell/components/forms/EmhareRemoteSelect.vue";

// Author: Tinashe K
import Swal from "sweetalert2";
import type { StudentFinancialClearancePolicySummary } from "@emhare/portal-shell/types/finance";

defineOptions({ name: "FinanceClearancePoliciesPage" });
definePageMeta({
  layout: "dashboard",
  requiredAnyPermissions: [
    "FINANCE_CLEARANCE_POLICY_READ",
    "FINANCE_CLEARANCE_POLICY_MANAGE",
    "FINANCE_CLEARANCE_POLICY_APPROVE",
  ],
});

const api = useEmhareApi();
const auth = useEmhareAuth();
const { showError } = useEmhareConfirm();
const toast = useToast();
const loading = ref(false);
const saving = ref(false);
const loadError = ref("");

const drawerOpen = ref(false);
const canManage = computed(() => auth.hasPermission("FINANCE_CLEARANCE_POLICY_MANAGE"));
const canApprove = computed(() => auth.hasPermission("FINANCE_CLEARANCE_POLICY_APPROVE"));
const form = reactive({
  code: "",
  name: "",
  academicPeriodId: "",
  maximumOutstandingBaseAmount: 0,
  validFrom: "",
  validUntil: "",
});
const academicSetup = useAcademicSetup();
const policies = useFinanceRegister<StudentFinancialClearancePolicySummary>(
  "clearancePolicies",
  "clearance-policies",
  undefined,
  undefined,
  async (rows) => {
    await academicSetup.ensureOverview({
      academicPeriods: rows.map((policy) => policy.academicPeriodId),
    });
  },
);
onMounted(loadWorkspace);

async function loadWorkspace() {
  loading.value = true;
  loadError.value = "";
  try {
    await policies.refresh();
  } catch (error) {
    loadError.value = api.errorMessage(error, "Finance clearance policies could not be loaded.");
  } finally {
    loading.value = false;
  }
}

function openDrawer() {
  const now = new Date();
  Object.assign(form, {
    code: "",
    name: "",
    academicPeriodId: "",
    maximumOutstandingBaseAmount: 0,
    validFrom: localDateTime(now),
    validUntil: "",
  });
  drawerOpen.value = true;
}

const invalidValidity = computed(() => !!form.validUntil && form.validUntil <= form.validFrom);
const canCreate = computed(
  () =>
    !!form.code.trim() &&
    !!form.name.trim() &&
    !!form.validFrom &&
    Number.isFinite(form.maximumOutstandingBaseAmount) &&
    form.maximumOutstandingBaseAmount >= 0 &&
    !invalidValidity.value,
);
async function createPolicy() {
  if (!canCreate.value || saving.value) return;
  saving.value = true;
  try {
    await api.request("/api/finance/registration-clearance-policies", {
      method: "POST",
      body: {
        code: form.code.trim().toUpperCase(),
        name: form.name.trim(),
        academicPeriodId: form.academicPeriodId || null,
        maximumOutstandingBaseAmount: form.maximumOutstandingBaseAmount,
        validFrom: new Date(form.validFrom).toISOString(),
        validUntil: form.validUntil ? new Date(form.validUntil).toISOString() : null,
      },
    });
    drawerOpen.value = false;
    toast.add({
      title: "Clearance policy created",
      description: "Activation by the requester requires a Sysadmin override.",
      color: "success",
    });
    await loadWorkspace();
  } catch (error) {
    await showError("Clearance policy could not be created", api.errorMessage(error));
  } finally {
    saving.value = false;
  }
}

async function decide(
  policy: StudentFinancialClearancePolicySummary,
  action: "activate" | "retire",
) {
  const result = await Swal.fire({
    title: `${action === "activate" ? "Activate" : "Retire"} clearance policy?`,
    text:
      action === "activate"
        ? "Finance account balances in USD will be evaluated against this threshold."
        : "New registration-clearance evaluations will stop using this policy.",
    icon: action === "activate" ? "question" : "warning",
    input: "textarea",
    inputLabel: "Decision evidence",
    showCancelButton: true,
    confirmButtonText: action === "activate" ? "Activate policy" : "Retire policy",
    confirmButtonColor: action === "activate" ? "#006633" : "#b42318",
    inputValidator: (value) => (value.trim() ? undefined : "A decision reason is required."),
  });
  if (!result.isConfirmed || !result.value?.trim()) return;
  saving.value = true;
  try {
    await api.request(`/api/finance/registration-clearance-policies/${policy.id}/${action}`, {
      method: "POST",
      body: { reason: result.value.trim() },
    });
    toast.add({
      title: `Policy ${action === "activate" ? "activated" : "retired"}`,
      color: "success",
    });
    await loadWorkspace();
  } catch (error) {
    await showError(`Policy could not be ${action}d`, api.errorMessage(error));
  } finally {
    saving.value = false;
  }
}

function localDateTime(value: Date) {
  const offset = value.getTimezoneOffset() * 60_000;
  return new Date(value.getTime() - offset).toISOString().slice(0, 16);
}

function periodLabel(id: string | null) {
  if (!id) return "Institution default";
  const period = academicSetup.overview.value.academicPeriods.find((item) => item.id === id);
  return period ? `${period.code} · ${period.name}` : id;
}

function money(value: number) {
  return new Intl.NumberFormat("en-ZW", { style: "currency", currency: "USD" }).format(value);
}

function statusTone(status: string) {
  if (status === "ACTIVE") return "success" as const;
  if (status === "DRAFT") return "info" as const;
  return "neutral" as const;
}

const { bindWorkflow } = useCompactRegisterAction();
bindWorkflow(
  "clearance-policies",
  () => policies.action,
  {
    activate: (record) => decide(record, "activate"),
    retire: (record) => decide(record, "retire"),
  },
  undefined,
);
</script>

<template>
  <UDashboardPanel class="min-w-0">
    <template #header>
      <UDashboardNavbar title="Registration clearance policies">
        <template #right>
          <UButton
            label="Refresh"
            icon="i-lucide-refresh-cw"
            color="neutral"
            variant="outline"
            :loading="loading"
            @click="loadWorkspace"
          />
          <UButton
            v-if="canManage"
            label="New policy"
            icon="i-lucide-plus"
            color="primary"
            @click="openDrawer"
          />
        </template>
      </UDashboardNavbar>
    </template>
    <template #body>
      <div class="mx-auto flex w-full max-w-none flex-col gap-3">
        <UAlert
          v-if="loadError"
          color="error"
          icon="i-lucide-triangle-alert"
          :description="loadError"
        />
        <EmharePaginatedTable
          class="rounded-lg border border-default"
          :data="policies.items"
          :total-records="policies.total"
          :load-page="policies.loadPage"
          :report="policies.report"
          :report-filters="policies.reportFilters"
          :loading="loading"
          :columns="[
            { accessorKey: 'name', header: 'Policy' },
            { id: 'scope', header: 'Scope' },
            { accessorKey: 'maximumOutstandingBaseAmount', header: 'USD threshold' },
            { accessorKey: 'validFrom', header: 'Valid from' },
            { accessorKey: 'validUntil', header: 'Valid until' },
            { accessorKey: 'status', header: 'Status' },
            ...(canApprove ? [{ id: 'actions', header: 'Actions' }] : []),
          ]"
          ><template #name-cell="{ row: { original: policy } }"
            ><EmhareCompactRecordLink kind="clearance-policies" :record-id="policy.id">{{
              policy.name
            }}</EmhareCompactRecordLink>
            <p class="text-xs text-muted">{{ policy.code }}</p></template
          ><template #scope-cell="{ row: { original: policy } }">{{
            periodLabel(policy.academicPeriodId)
          }}</template
          ><template #maximumOutstandingBaseAmount-cell="{ row: { original: policy } }">{{
            money(policy.maximumOutstandingBaseAmount)
          }}</template
          ><template #validFrom-cell="{ row: { original: policy } }">{{
            new Date(policy.validFrom).toLocaleString()
          }}</template
          ><template #validUntil-cell="{ row: { original: policy } }">{{
            policy.validUntil ? new Date(policy.validUntil).toLocaleString() : "Open ended"
          }}</template
          ><template #status-cell="{ row: { original: policy } }"
            ><EmhareStatusPill :label="policy.status" :tone="statusTone(policy.status)" /></template
          ><template #actions-cell="{ row: { original: policy } }"
            ><div class="flex justify-end gap-1">
              <EmhareRowAction
                v-if="canApprove && policy.status === 'DRAFT'"
                label="Activate"
                icon="i-lucide-circle-check"
                :loading="saving"
                @click="decide(policy, 'activate')"
              /><EmhareRowAction
                v-if="canApprove && policy.status === 'ACTIVE'"
                label="Retire"
                icon="i-lucide-archive"
                :loading="saving"
                @click="decide(policy, 'retire')"
              /></div></template
          ><template #empty>
            <span v-if="!loadError"
              >No clearance policy configured. Registrations requiring clearance remain
              blocked.</span
            >
          </template></EmharePaginatedTable
        >
      </div>
    </template>
  </UDashboardPanel>

  <EmhareRecordDrawer v-model:open="drawerOpen" title="Create clearance policy">
    <template #body>
      <div class="grid gap-4 sm:grid-cols-2">
        <UFormField label="Policy code" required
          ><UInput v-model="form.code" class="w-full" placeholder="REG-CLR-2026"
        /></UFormField>
        <UFormField label="Policy name" required
          ><UInput v-model="form.name" class="w-full" placeholder="2026 registration clearance"
        /></UFormField>
        <UFormField label="Academic period"
          ><EmhareRemoteSelect
            role="combobox"
            aria-label="Academic period"
            v-model="form.academicPeriodId"
            class="w-full"
            resource="academicPeriods"
            :items="[{ label: 'All academic periods (institution default)', value: '' }]"
        /></UFormField>
        <UFormField label="Maximum outstanding amount (USD)" required
          ><UInput
            v-model.number="form.maximumOutstandingBaseAmount"
            class="w-full"
            type="number"
            min="0"
            step="0.01"
        /></UFormField>
        <UFormField label="Valid from" required
          ><UInput v-model="form.validFrom" class="w-full" type="datetime-local"
        /></UFormField>
        <UFormField label="Valid until"
          ><UInput
            :min="form.validFrom"
            v-model="form.validUntil"
            class="w-full"
            type="datetime-local"
        /></UFormField>
        <p v-if="invalidValidity" role="alert" class="text-sm text-error sm:col-span-2">
          End date must be after the start date.
        </p>
      </div>
    </template>
    <template #footer>
      <div class="flex w-full justify-end gap-2">
        <UButton
          label="Cancel"
          color="neutral"
          variant="outline"
          @click="drawerOpen = false"
        /><UButton
          label="Create draft policy"
          :disabled="!canCreate"
          color="primary"
          :loading="saving"
          @click="createPolicy"
        />
      </div>
    </template>
  </EmhareRecordDrawer>
</template>
