// Author: Tinashe K
import { tableRecords } from "../../packages/portal-shell/utils/table-records";
export function financeRegisterPage(path: string, fixture: any) {
  const url = new URL(path, "https://example.test");
  const params = Object.fromEntries(url.searchParams);
  const name = url.pathname.split("/").pop()!;
  let rows: any[] = structuredClone(fixture[name] ?? []);
  if (name === "invoices") for (const row of rows) row.lineCount = row.lines?.length;
  if (name === "creditNotes") for (const row of rows) row.lines = row.lines?.length;
  if (name === "structures")
    for (const row of rows) {
      row.amount = row.lines.reduce((sum: number, line: any) => sum + line.transactionAmount, 0);
      row.lineCount = row.lines.length;
      row.unrated = row.lines.some((line: any) => line.ratingStatus === "UNRATED");
      Object.assign(row, {
        receivableAccountCode: row.lines[0]?.receivableAccountCode,
        revenueAccountCode: row.lines[0]?.revenueAccountCode,
      });
    }
  if (name === "structureLines")
    rows = (fixture.structures.find((r: any) => r.id === params.structureId)?.lines ?? []).map(
      (line: any) => ({ ...line, id: line.feeRuleId }),
    );
  if (name === "feeLines")
    rows = fixture.catalogues.flatMap((catalogue: any) =>
      (catalogue.rules.length ? catalogue.rules : [null]).map((rule: any) => ({
        ...catalogue,
        id: rule?.id ?? catalogue.id,
        catalogueId: catalogue.id,
        ruleId: rule?.id,
        ruleRevision: rule?.version,
        ruleStatus: rule?.status,
        rule,
      })),
    );
  if (params.application)
    rows = rows.filter((row) => String(row.feeContext === "APPLICATION") === params.application);
  const counts: Record<string, number> = { total: rows.length };
  counts.unrated = rows.filter((row) => row.unrated).length;
  for (const row of rows) {
    if (row.status === "POSTED") counts.postedBase = (counts.postedBase ?? 0) + row.baseAmount;
    const status = row.status?.toLowerCase();
    if (status && status !== "retired") counts[status] = (counts[status] ?? 0) + 1;
  }
  let matches = rows.filter(
    (row) =>
      (!params.status || params.status === "ALL" || params.status === row.status) &&
      (!params.priceStatus || row.ruleStatus === params.priceStatus) &&
      (!params.rating ||
        (name === "structures" ? (row.unrated ? "UNRATED" : "RATED") : row.rule?.ratingStatus) ===
          params.rating) &&
      (!params.excludeStatus || params.excludeStatus !== row.status) &&
      (!params.chargeType || params.chargeType === row.chargeType) &&
      (!params.sourceCurrencyCode || params.sourceCurrencyCode === row.sourceCurrencyCode) &&
      (!params.id || params.id === row.id) &&
      (!params.ids || params.ids.split(",").includes(row.id)) &&
      (!params.accountId || params.accountId === row.studentFinanceAccountId) &&
      (params.openOnly !== "true" || row.outstandingAmount > 0) &&
      (!params.currency || params.currency === row.transactionCurrencyCode) &&
      (!params.reversed || row.reversed) &&
      (!params.application || String(row.feeContext === "APPLICATION") === params.application) &&
      (!params.queue ||
        params.queue === "ALL" ||
        (params.queue === "UNRATED" && row.ratingStatus === "UNRATED") ||
        (params.queue === "REVERSED" && row.reversed) ||
        (params.queue === "RECONCILED" &&
          !row.reversed &&
          row.reconciliationStatus === "RECONCILED") ||
        (params.queue === "PENDING" &&
          row.ratingStatus === "RATED" &&
          row.reconciliationStatus === "PENDING") ||
        (params.queue === "SUSPENSE" &&
          row.inSuspense &&
          row.reconciliationStatus === "RECONCILED")),
  );
  matches = tableRecords(matches, {
    search: params.search,
    sort: params.sort
      ? [{ key: params.sort, direction: params.direction === "desc" ? "desc" : "asc" }]
      : [],
  });
  const size = Number(params.size ?? 25),
    start = Number(params.page ?? 0) * size;
  return { items: matches.slice(start, start + size), totalElements: matches.length, counts };
}
