<script setup lang="ts">
import { useFinanceRegister } from "@emhare/portal-shell/composables/useFinanceRegister";
import EmhareFinanceCollection from "@emhare/portal-shell/components/domain/finance/EmhareFinanceCollection.vue";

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

async function createPolicy() {
  if (!form.code.trim() || !form.name.trim() || form.maximumOutstandingBaseAmount < 0) return;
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
        <template #leading><UDashboardSidebarCollapse /></template>
        <template #right>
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
      <div class="mx-auto flex w-full max-w-none flex-col gap-5 p-4 sm:p-6">
        <div
          class="rounded-xl border border-emerald-200 bg-emerald-50 p-4 dark:border-emerald-900 dark:bg-emerald-950/30"
        >
          <p class="text-sm font-semibold text-emerald-950 dark:text-emerald-100">
            Finance owns clearance
          </p>
          <p class="mt-1 text-sm text-emerald-800 dark:text-emerald-200">
            Registration requests a fresh evaluation. Finance calculates the live USD account
            balance and returns immutable policy evidence; no balance is copied or overridden in
            Student Records.
          </p>
        </div>
        <UAlert
          v-if="loadError"
          color="error"
          icon="i-lucide-triangle-alert"
          :description="loadError"
        />
        <div v-if="loading" class="grid gap-3 md:grid-cols-2 xl:grid-cols-3">
          <USkeleton v-for="index in 3" :key="index" class="h-44" />
        </div>
        <EmhareFinanceCollection
          v-else-if="policies.total"
          :register="policies"
          :fields="['code', 'name', 'maximumOutstandingBaseAmount', 'validFrom', 'status']"
          v-slot="{ items }"
          ><div class="grid gap-4 md:grid-cols-2 xl:grid-cols-3">
            <article
              v-for="policy in items"
              :key="policy.id"
              class="rounded-xl border border-default bg-default p-5 shadow-sm"
            >
              <div class="flex items-start justify-between gap-3">
                <div>
                  <p class="text-xs font-semibold uppercase tracking-wide text-muted">
                    <EmhareCompactRecordLink kind="clearance-policies" :record-id="policy.id">
                      {{ policy.code }}
                    </EmhareCompactRecordLink>
                  </p>
                  <h2 class="mt-1 text-base font-semibold text-highlighted">{{ policy.name }}</h2>
                </div>
                <EmhareStatusPill :label="policy.status" :tone="statusTone(policy.status)" />
              </div>
              <dl class="mt-4 grid grid-cols-2 gap-3 text-sm">
                <div>
                  <dt class="text-muted">USD threshold</dt>
                  <dd class="font-semibold text-highlighted">
                    {{ money(policy.maximumOutstandingBaseAmount) }}
                  </dd>
                </div>
                <div>
                  <dt class="text-muted">Scope</dt>
                  <dd class="font-medium text-highlighted">
                    {{ periodLabel(policy.academicPeriodId) }}
                  </dd>
                </div>
                <div>
                  <dt class="text-muted">Valid from</dt>
                  <dd class="text-highlighted">
                    {{ new Date(policy.validFrom).toLocaleString() }}
                  </dd>
                </div>
                <div>
                  <dt class="text-muted">Valid until</dt>
                  <dd class="text-highlighted">
                    {{
                      policy.validUntil
                        ? new Date(policy.validUntil).toLocaleString()
                        : "Open ended"
                    }}
                  </dd>
                </div>
              </dl>
              <div
                v-if="canApprove"
                class="mt-4 flex justify-end gap-2 border-t border-default pt-4"
              >
                <UButton
                  v-if="policy.status === 'DRAFT'"
                  label="Activate"
                  size="sm"
                  color="primary"
                  :loading="saving"
                  @click="decide(policy, 'activate')"
                />
                <UButton
                  v-if="policy.status === 'ACTIVE'"
                  label="Retire"
                  size="sm"
                  color="error"
                  variant="outline"
                  :loading="saving"
                  @click="decide(policy, 'retire')"
                />
              </div>
            </article></div
        ></EmhareFinanceCollection>
        <UAlert
          v-else
          color="warning"
          icon="i-lucide-shield-alert"
          title="No clearance policy configured"
          description="Registration windows that require Finance clearance fail closed until an independently activated policy exists."
        />
      </div>
    </template>
  </UDashboardPanel>

  <EmhareRecordDrawer
    v-model:open="drawerOpen"
    title="Create clearance policy"
    description="Define the maximum permitted outstanding USD balance. A second officer must activate it."
  >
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
          ><UInput v-model="form.validUntil" class="w-full" type="datetime-local"
        /></UFormField>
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
          color="primary"
          :loading="saving"
          @click="createPolicy"
        />
      </div>
    </template>
  </EmhareRecordDrawer>
</template>
