<script setup lang="ts">
// Author: Tinashe K
import EmhareRemoteSelect from "../../forms/EmhareRemoteSelect.vue";
import type { RegisterParams } from "../../../utils/register-page";
const props = defineProps<{ resource: string; params?: RegisterParams }>();
function label(row: Record<string, unknown>) {
  if (props.resource === "applicationOptions")
    return [
      row.code,
      row.name,
      row.transactionCurrencyCode + " " + Number(row.totalTransactionAmount).toFixed(2),
    ].join(" · ");
  if (props.resource === "exchangeRates")
    return [row.sourceCurrencyCode, row.baseCurrencyCode, row.rateToBase, row.effectiveFrom].join(
      " · ",
    );
  if (props.resource === "invoices")
    return [
      row.invoiceNumber,
      row.studentNumber,
      row.transactionCurrencyCode + " " + Number(row.outstandingAmount).toFixed(2) + " outstanding",
    ].join(" · ");
  if (props.resource === "invoiceLines")
    return [
      "Line " + row.lineNumber,
      row.feeCode,
      row.transactionCurrencyCode + " " + row.transactionAmount,
    ].join(" · ");
  return [row.code, row.name].filter(Boolean).join(" · ");
}
</script>
<template>
  <EmhareRemoteSelect
    :resource="
      resource === 'applicationOptions'
        ? '/api/admissions/application-fee-structures'
        : '/api/finance/registers/' + resource
    "
    :params="{ ...params, lookup: true }"
    :format-label="label"
  />
</template>
