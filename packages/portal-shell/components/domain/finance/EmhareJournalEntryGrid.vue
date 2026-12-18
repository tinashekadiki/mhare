<script setup lang="ts">
type JournalLine = {
  id: string;
  account: string;
  description?: string;
  debit?: number;
  credit?: number;
};

const props = defineProps<{
  lines: JournalLine[];
}>();

const totalDebit = computed(() =>
  props.lines.reduce((sum, line) => sum + Number(line.debit ?? 0), 0),
);
const totalCredit = computed(() =>
  props.lines.reduce((sum, line) => sum + Number(line.credit ?? 0), 0),
);
const balanced = computed(() => totalDebit.value === totalCredit.value);
</script>

<template>
  <EmharePaginatedTable
    :data="lines"
    :columns="[
      { accessorKey: 'account', header: 'Account' },
      { accessorKey: 'description', header: 'Description' },
      { accessorKey: 'debit', header: 'Debit' },
      { accessorKey: 'credit', header: 'Credit' },
    ]"
    ><template #account-cell="{ row: { original: line } }"
      ><div class="font-medium text-highlighted">{{ line.account }}</div></template
    >
    <template #debit-cell="{ row: { original: line } }"
      ><div class="text-right"><EmhareMoneyDisplay :amount="line.debit ?? 0" /></div
    ></template>
    <template #credit-cell="{ row: { original: line } }"
      ><div class="text-right"><EmhareMoneyDisplay :amount="line.credit ?? 0" /></div
    ></template>
  </EmharePaginatedTable>
  <div class="flex items-center justify-end gap-4 border-t border-muted p-3 font-semibold">
    <EmhareStatusPill
      :label="balanced ? 'Balanced' : 'Out of balance'"
      :tone="balanced ? 'success' : 'error'"
    />
    <EmhareMoneyDisplay :amount="totalDebit" debit-credit="debit" />
    <EmhareMoneyDisplay :amount="totalCredit" debit-credit="credit" />
  </div>
</template>
