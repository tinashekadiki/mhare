<script setup lang="ts">
// Author: Tinashe K
import EmhareRowAction from "@emhare/portal-shell/components/actions/EmhareRowAction.vue";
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
    if (request === statementRequest) {
      closeStatement();
      await showError("Student account statement could not be loaded", api.errorMessage(error));
    }
  } finally {
    if (request === statementRequest) statementLoading.value = false;
  }
}
function closeStatement() {
  statementRequest++;
  statementLoading.value = false;
  selectedAccountId.value = null;
  statement.value = null;
}
function money(value: number, currency = "USD") {
  return new Intl.NumberFormat("en-ZW", { style: "currency", currency }).format(value);
}
function date(value: string) {
  return new Intl.DateTimeFormat("en-ZW", { dateStyle: "medium", timeStyle: "short" }).format(
    new Date(value),
  );
}
function displayLabel(value: string) {
  return value
    .toLowerCase()
    .replaceAll("_", " ")
    .replace(/^./, (first) => first.toUpperCase());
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
  <UDashboardPanel>
    <template #header>
      <EmhareRegisterToolbar title="Student accounts">
        <template #actions
          ><UButton
            label="Reports"
            variant="outline"
            icon="i-lucide-file-chart-column"
            to="/operations/module-reports/finance?report=balances"
          />
          <UButton
            label="Refresh"
            icon="i-lucide-refresh-cw"
            color="neutral"
            variant="outline"
            :loading="loading"
            @click="load"
          />
        </template>
      </EmhareRegisterToolbar>
    </template>
    <template #body>
      <div class="min-w-0 space-y-3">
        <details v-if="totals" class="text-sm">
          <summary class="cursor-pointer text-primary">Account totals</summary>
          <dl class="flex flex-wrap gap-6 py-2 text-sm [&_dt]:text-muted [&_dd]:font-medium">
            <div>
              <dt>Active accounts</dt>
              <dd>{{ totals.active }}</dd>
            </div>
            <div>
              <dt>Student debtors</dt>
              <dd>{{ totals.debtors }} · {{ money(totals.debit) }}</dd>
            </div>
            <div>
              <dt>Student credits</dt>
              <dd>{{ totals.credits }} · {{ money(totals.credit) }}</dd>
            </div>
          </dl>
        </details>
        <UCard :ui="{ body: 'p-0' }">
          <EmharePaginatedTable
            report="accounts"
            :data="accounts"
            :loading="loading"
            :total-records="accountCount"
            :load-page="loadPage"
            :ui="{ th: 'px-3 py-2', td: 'px-3 py-2' }"
            sticky
            :columns="[
              { accessorKey: 'studentNumber', header: 'Student number', enableHiding: false },
              { accessorKey: 'primaryEmail', header: 'Email' },
              { accessorKey: 'status', header: 'Status' },
              { accessorKey: 'baseBalance', header: 'USD balance' },
              { id: 'actions', header: 'Actions', enableSorting: false, enableColumnFilter: false },
            ]"
          >
            <template #studentNumber-cell="{ row: { original: account } }">
              <button
                type="button"
                class="font-medium text-primary underline underline-offset-4"
                @click="selectAccount(account.id)"
              >
                {{ account.studentNumber }}
              </button>
              <p
                v-if="account.accountNumber !== account.studentNumber"
                class="font-mono text-xs text-muted"
              >
                {{ account.accountNumber }}
              </p>
            </template>
            <template #status-cell="{ row: { original: account } }">
              <EmhareStatusPill
                :label="displayLabel(account.status)"
                :tone="account.status === 'ACTIVE' ? 'success' : 'neutral'"
              />
            </template>
            <template #baseBalance-cell="{ row: { original: account } }">
              <div class="flex items-center gap-2 tabular-nums">
                <span class="font-semibold">{{ money(account.baseBalance) }}</span>
                <EmhareStatusPill
                  :tone="
                    account.baseBalance > 0
                      ? 'warning'
                      : account.baseBalance < 0
                        ? 'success'
                        : 'neutral'
                  "
                  :label="
                    account.baseBalance > 0 ? 'Due' : account.baseBalance < 0 ? 'Credit' : 'Settled'
                  "
                />
              </div>
            </template>
            <template #actions-cell="{ row: { original: account } }">
              <EmhareRowAction
                label="View statement"
                icon="i-lucide-notebook-tabs"
                @click="selectAccount(account.id)"
              />
            </template>
            <template #empty>No student finance accounts match.</template>
          </EmharePaginatedTable>
        </UCard>
      </div>
      <EmhareRecordDrawer
        :open="selectedAccountId !== null"
        title="Student statement"
        presentation="page"
        page-width="full"
        @update:open="closeStatement"
      >
        <template #body>
          <USkeleton v-if="statementLoading" class="h-48" />
          <UCard v-else-if="statement" :ui="{ body: 'p-0' }">
            <div class="flex flex-wrap items-start justify-between gap-4 border-b border-muted p-4">
              <div>
                <h2 class="mt-1 text-lg font-semibold">
                  <EmhareCompactRecordLink
                    kind="student-finance-accounts"
                    :record-id="statement.account.id"
                  >
                    {{ statement.account.studentNumber
                    }}<span
                      v-if="statement.account.accountNumber !== statement.account.studentNumber"
                    >
                      · {{ statement.account.accountNumber }}</span
                    >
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
            <section
              class="border-b border-muted px-4 py-3 text-sm"
              aria-label="Latest registration clearance"
            >
              <div class="flex flex-wrap items-center gap-x-4 gap-y-1">
                <h3 class="font-medium">Last registration clearance</h3>
                <template v-if="statement.latestClearance">
                  <EmhareStatusPill
                    :tone="statement.latestClearance.cleared ? 'success' : 'warning'"
                    :label="statement.latestClearance.cleared ? 'Cleared' : 'Not cleared'"
                  />
                  <span>Balance {{ money(statement.latestClearance.outstandingBaseAmount) }}</span>
                  <span v-if="statement.latestClearance.maximumOutstandingBaseAmount !== null"
                    >Limit {{ money(statement.latestClearance.maximumOutstandingBaseAmount) }}</span
                  >
                  <time class="text-muted" :datetime="statement.latestClearance.evaluatedAt">{{
                    date(statement.latestClearance.evaluatedAt)
                  }}</time>
                </template>
                <span v-else class="text-muted">No evaluation recorded</span>
              </div>
              <p v-if="statement.latestClearance" class="mt-1 text-muted">
                {{ statement.latestClearance.reason }}
              </p>
            </section>
            <EmharePaginatedTable
              report="accountEntries"
              :report-filters="{ recordId: selectedAccountId }"
              :data="statement.lines"
              :ui="{ th: 'px-3 py-2', td: 'px-3 py-2 tabular-nums' }"
              sticky
              :total-records="statement.totalElements"
              :load-page="statementPage"
              :columns="[
                { accessorKey: 'occurredAt', header: 'Date' },
                { accessorKey: 'reference', header: 'Reference' },
                { accessorKey: 'description', header: 'Entry' },
                { accessorKey: 'transactionDebit', header: 'Transaction debit', hidden: true },
                { accessorKey: 'transactionCredit', header: 'Transaction credit', hidden: true },
                { accessorKey: 'baseDebit', header: 'USD debit' },
                { accessorKey: 'baseCredit', header: 'USD credit' },
                { accessorKey: 'runningBaseBalance', header: 'USD balance' },
              ]"
            >
              <template #occurredAt-cell="{ row: { original: line } }">{{
                date(line.occurredAt)
              }}</template>
              <template #reference-cell="{ row: { original: line } }">
                <p class="mt-1 font-mono text-xs text-primary">{{ line.reference }}</p>
              </template>
              <template #description-cell="{ row: { original: line } }">
                <UBadge
                  :label="displayLabel(line.lineType)"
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
                  <p
                    v-if="line.transactionCurrencyCode !== 'USD' && line.transactionDebit"
                    class="text-xs text-muted"
                  >
                    {{ money(line.transactionDebit, line.transactionCurrencyCode) }}
                  </p>
                </div></template
              >
              <template #baseCredit-cell="{ row: { original: line } }"
                ><div class="text-right text-success">
                  {{ line.baseCredit ? money(line.baseCredit) : "—" }}
                  <p
                    v-if="line.transactionCurrencyCode !== 'USD' && line.transactionCredit"
                    class="text-xs text-muted"
                  >
                    {{ money(line.transactionCredit, line.transactionCurrencyCode) }}
                  </p>
                </div></template
              >
              <template #runningBaseBalance-cell="{ row: { original: line } }"
                ><div class="text-right font-semibold">
                  {{ money(line.runningBaseBalance) }}
                </div></template
              >
              <template #empty> No posted account entries. </template></EmharePaginatedTable
            >
          </UCard>
        </template>
        <template #footer>
          <div class="ml-auto flex items-center gap-2">
            <UButton
              label="Refresh statement"
              color="neutral"
              variant="outline"
              icon="i-lucide-refresh-cw"
              :loading="statementLoading"
              @click="selectAccount(selectedAccountId!)"
            />
            <UButton label="Close" color="neutral" variant="outline" @click="closeStatement" />
          </div>
        </template>
      </EmhareRecordDrawer>
    </template>
  </UDashboardPanel>
</template>
