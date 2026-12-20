// Author: Tinashe K
import type { Route } from "@playwright/test";
import { financeRegisterPage } from "../support/finance-page-fixture";
export function financePageRoute(
  kind: "billing" | "collections" | "fee-catalogues" | "fee-structures" | "student-discounts",
) {
  const datasets = {
    billing: "billingPolicies|billingEvents|invoices|invoiceLines",
    collections: "payments|allocations|exchangeRates|creditNotes",
    "fee-catalogues": "catalogues|feeLines",
    "fee-structures": "structures|structureLines",
    "student-discounts": "discounts",
  };
  return new RegExp(
    "/api/finance/(?:" + kind + "|registers/(?:" + datasets[kind] + ")(?:[?].*)?)$",
  );
}
export function fulfillFinancePage(route: Route, options: Parameters<Route["fulfill"]>[0]) {
  const url = route.request().url();
  if (url.includes("/api/finance/registers/") && options?.json)
    return route.fulfill({ ...options, json: financeRegisterPage(url, options.json) });
  return route.fulfill(options);
}
