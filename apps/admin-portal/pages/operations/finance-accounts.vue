<script setup lang="ts">
import { requestRegisterPage } from "@emhare/portal-shell/utils/register-page";
import type {
  FinanceStudentAccountStatement,
  FinanceStudentAccountSummary,
} from "@emhare/portal-shell/types/finance";

definePageMeta({ layout: "dashboard" });
const api = useEmhareApi();
const { showError } = useEmhareConfirm();
const accounts = ref<FinanceStudentAccountSummary[]>([]);
type StatementPage = FinanceStudentAccountStatement & { totalElements: number };
const statement = ref<StatementPage | null>(null);
async function statementPage(page: number, size: number, parameters: Record<string, string>) {
  const id = selectedAccountId.value!;
  const result = await api.request<StatementPage>(
    "/api/finance/collections/accounts/" +
      encodeURIComponent(id) +
      "/statement?" +
      new URLSearchParams({ ...parameters, page: String(page), size: String(size) }),
  );
  return { items: result.lines, totalElements: result.totalElements };
}
const loading = ref(false);
const statementLoading = ref(false);
const selectedAccountId = ref<string | null>(null);
const accountCount = ref(0);
type AccountTotals = {
  active: number;
  debtors: number;
  credits: number;
  debit: number;
  credit: number;
};
const totals = ref<AccountTotals>();
function loadPage(page: number, size: number, parameters: Record<string, string>) {
  return requestRegisterPage<FinanceStudentAccountSummary>(api, "studentFinanceAccounts", {
    page,
    size,
    ...parameters,
  });
}
onMounted(load);
async function load() {
  loading.value = true;
  try {
    const [firstPage, summary] = await Promise.all([
      loadPage(0, 25, {}),
      api.request<AccountTotals>("/api/finance/collections/accounts/totals"),
    ]);
    accounts.value = firstPage.items;
    accountCount.value = firstPage.totalElements;
    totals.value = summary;
    if (selectedAccountId.value) await selectAccount(selectedAccountId.value);
  } catch (error) {
    await showError("Student account register could not be loaded", api.errorMessage(error));
  } finally {
    loading.value = false;
  }
}
let statementRequest = 0;
async function selectAccount(id: string) {
  const request = ++statementRequest;
  selectedAccountId.value = id;
  statementLoading.value = true;
  statement.value = null;
  try {
    const result = await api.request<StatementPage>(
      `/api/finance/collections/accounts/${encodeURIComponent(id)}/statement`,
    );
    if (request === statementRequest) statement.value = result;
  } catch (error) {
    if (request === statementRequest)
      await showError("Student account statement could not be loaded", api.errorMessage(error));
  } finally {
    if (request === statementRequest) statementLoading.value = false;
  }
}
function money(value: number, currency = "USD") {
  return new Intl.NumberFormat("en-ZW", { style: "currency", currency }).format(value);
}
function date(value: string) {
  return new Intl.DateTimeFormat("en-ZW", { dateStyle: "medium", timeStyle: "short" }).format(
    new Date(value),
  );
}
function lineLabel(value: string) {
  return value
    .toLowerCase()
    .split("_")
    .map((word) => word.charAt(0).toUpperCase() + word.slice(1))
    .join(" ");
}

const { bindWorkflow } = useCompactRegisterAction();
const route = useRoute();
bindWorkflow(
  "student-finance-accounts",
  () => (typeof route.query.recordId === "string" ? [{ id: route.query.recordId }] : []),
  {
    statement: (record) => selectAccount(record.id),
  },
);
</script>

<template>
  <UDashboardPanel
    ><template #header
      ><UDashboardNavbar title="Student account inquiry"
        ><template #leading><UDashboardSidebarCollapse /></template
        ><template #right
          ><UButton
            label="Refresh"
            icon="i-lucide-refresh-cw"
            color="neutral"
            variant="outline"
            :loading="loading"
            @click="load" /></template></UDashboardNavbar></template
    ><template #body
      ><div class="space-y-5 p-4 sm:p-6">
        <UAlert
          color="primary"
          variant="soft"
          icon="i-lucide-notebook-tabs"
          title="One chronological USD subledger"
          description="Invoices debit the student account. Reconciled payments and posted credit notes credit it. Payment reversals restore the debit. Allocations settle open items without changing the account total."
        />
        <section v-if="totals" class="grid gap-3 sm:grid-cols-2 xl:grid-cols-4">
          <UCard :ui="{ body: 'p-4' }"
            ><p class="text-xs uppercase text-muted">Active accounts</p>
            <p class="mt-2 text-2xl font-semibold">{{ totals.active }}</p></UCard
          ><UCard :ui="{ body: 'p-4' }"
            ><p class="text-xs uppercase text-muted">Student debtors</p>
            <p class="mt-2 text-2xl font-semibold text-warning">
              {{ totals.debtors }} · {{ money(totals.debit) }}
            </p></UCard
          ><UCard :ui="{ body: 'p-4' }"
            ><p class="text-xs uppercase text-muted">Student credits</p>
            <p class="mt-2 text-2xl font-semibold text-success">
              {{ totals.credits }} · {{ money(totals.credit) }}
            </p></UCard
          ><UCard :ui="{ body: 'p-4' }"
            ><p class="text-xs uppercase text-muted">Base currency</p>
            <p class="mt-2 text-2xl font-semibold text-primary">USD</p></UCard
          >
        </section>
        <div class="grid gap-5 xl:grid-cols-[minmax(410px,2fr)_minmax(0,3fr)]">
          <UCard :ui="{ body: 'p-0' }"
            ><div class="space-y-3 border-b border-muted p-4">
              <div>
                <p class="text-xs uppercase text-primary">Account register</p>
                <h2 class="mt-1 text-lg font-semibold">Students</h2>
              </div>
            </div>
            <EmharePaginatedTable
              :data="accounts"
              :loading="loading"
              :total-records="accountCount"
              :load-page="loadPage"
              :columns="[
                { accessorKey: 'studentNumber', header: 'Student' },
                { accessorKey: 'baseBalance', header: 'USD balance' },
              ]"
            >
              <template #studentNumber-cell="{ row: { original: account } }">
                <button
                  type="button"
                  class="block text-left hover:underline"
                  :class="selectedAccountId === account.id ? 'font-bold text-primary' : ''"
                  @click="selectAccount(account.id)"
                >
                  <span class="block">{{ account.studentNumber }}</span>
                  <span
                    v-if="account.accountNumber !== account.studentNumber"
                    class="block font-mono text-xs text-primary"
                    >{{ account.accountNumber }}</span
                  >
                  <span class="block text-xs text-muted">{{ account.primaryEmail }}</span>
                </button>
              </template>
              <template #baseBalance-cell="{ row: { original: account } }">
                <p
                  class="font-semibold"
                  :class="
                    account.baseBalance > 0
                      ? 'text-warning'
                      : account.baseBalance < 0
                        ? 'text-success'
                        : ''
                  "
                >
                  {{ money(account.baseBalance) }}
                </p>
                <p class="text-xs text-muted">
                  {{
                    account.baseBalance > 0 ? "Due" : account.baseBalance < 0 ? "Credit" : "Settled"
                  }}
                </p>
              </template>
              <template #empty>No student finance accounts match.</template>
            </EmharePaginatedTable></UCard
          >
          <UCard :ui="{ body: 'p-0' }"
            ><template v-if="statement"
              ><div
                class="flex flex-wrap items-start justify-between gap-4 border-b border-muted p-4"
              >
                <div>
                  <p class="text-xs uppercase text-primary">Official account inquiry</p>
                  <h2 class="mt-1 text-lg font-semibold">
                    <EmhareCompactRecordLink
                      kind="student-finance-accounts"
                      :record-id="statement.account.id"
                    >
                      {{ statement.account.studentNumber }} · {{ statement.account.accountNumber }}
                    </EmhareCompactRecordLink>
                  </h2>
                  <p class="mt-1 text-sm text-muted">{{ statement.account.primaryEmail }}</p>
                </div>
                <div class="text-right">
                  <p class="text-xs uppercase text-muted">USD balance</p>
                  <p
                    class="mt-1 text-2xl font-semibold"
                    :class="
                      statement.account.baseBalance > 0
                        ? 'text-warning'
                        : statement.account.baseBalance < 0
                          ? 'text-success'
                          : ''
                    "
                  >
                    {{ money(statement.account.baseBalance) }}
                  </p>
                  <p class="text-xs text-muted">
                    {{
                      statement.account.baseBalance > 0
                        ? "Amount due"
                        : statement.account.baseBalance < 0
                          ? "Student credit"
                          : "Settled"
                    }}
                  </p>
                </div>
              </div>
              <EmharePaginatedTable
                :data="statement.lines"
                :total-records="statement.totalElements"
                :load-page="statementPage"
                :columns="[
                  { accessorKey: 'reference', header: 'Date and reference' },
                  { accessorKey: 'description', header: 'Entry' },
                  { accessorKey: 'transactionDebit', header: 'Transaction debit' },
                  { accessorKey: 'transactionCredit', header: 'Transaction credit' },
                  { accessorKey: 'baseDebit', header: 'USD debit' },
                  { accessorKey: 'baseCredit', header: 'USD credit' },
                  { accessorKey: 'runningBaseBalance', header: 'USD balance' },
                ]"
                :query-fields="{ reference: ['occurredAt', 'reference'] }"
                ><template #reference-cell="{ row: { original: line } }">
                  <p>{{ date(line.occurredAt) }}</p>
                  <p class="mt-1 font-mono text-xs text-primary">{{ line.reference }}</p>
                </template>
                <template #description-cell="{ row: { original: line } }">
                  <UBadge
                    :label="lineLabel(line.lineType)"
                    :color="
                      line.lineType === 'PAYMENT_REVERSAL'
                        ? 'error'
                        : line.lineType === 'PAYMENT' || line.lineType === 'CREDIT_NOTE'
                          ? 'success'
                          : 'neutral'
                    "
                    variant="subtle"
                  />
                  <p class="mt-1 text-xs text-muted">{{ line.description }}</p>
                </template>
                <template #transactionDebit-cell="{ row: { original: line } }"
                  ><div class="text-right">
                    {{
                      line.transactionDebit
                        ? money(line.transactionDebit, line.transactionCurrencyCode)
                        : "—"
                    }}
                  </div></template
                >
                <template #transactionCredit-cell="{ row: { original: line } }"
                  ><div class="text-right">
                    {{
                      line.transactionCredit
                        ? money(line.transactionCredit, line.transactionCurrencyCode)
                        : "—"
                    }}
                  </div></template
                >
                <template #baseDebit-cell="{ row: { original: line } }"
                  ><div class="text-right">
                    {{ line.baseDebit ? money(line.baseDebit) : "—" }}
                  </div></template
                >
                <template #baseCredit-cell="{ row: { original: line } }"
                  ><div class="text-right text-success">
                    {{ line.baseCredit ? money(line.baseCredit) : "—" }}
                  </div></template
                >
                <template #runningBaseBalance-cell="{ row: { original: line } }"
                  ><div class="text-right font-semibold">
                    {{ money(line.runningBaseBalance) }}
                  </div></template
                >
                <template #empty> No posted account entries. </template></EmharePaginatedTable
              ></template
            >
            <div v-else class="flex min-h-[420px] items-center justify-center p-8 text-center">
              <div>
                <UIcon name="i-lucide-notebook-tabs" class="mx-auto size-10 text-muted" />
                <h2 class="mt-3 font-semibold">Select a student account</h2>
                <p class="mt-1 max-w-sm text-sm text-muted">
                  Open the chronological transaction and USD base-currency statement without
                  changing ledger evidence.
                </p>
              </div>
            </div>
            <USkeleton v-if="statementLoading" class="m-4 h-48"
          /></UCard>
        </div></div></template
  ></UDashboardPanel>
</template>
