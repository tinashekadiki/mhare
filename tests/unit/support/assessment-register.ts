// Author: Tinashe K
import "./academic-lookup";
import { vi } from "vitest";

export function assessmentFixtures(request: ReturnType<typeof vi.fn>) {
  vi.stubGlobal("useRoute", () => ({ query: {} }));
  const fixture = request.getMockImplementation() as (path: string, options?: any) => Promise<any>;
  request.mockImplementation(async (path: string, options?: any) => {
    if (
      path.startsWith("/api/assessment-results/calculation-jobs") ||
      path.startsWith("/api/academic/") ||
      options?.method
    )
      return fixture(path, options);
    const url = new URL(path, "http://localhost");
    const params = Object.fromEntries(url.searchParams);
    const [base, name] = url.pathname.split(/\/(?:lookups|registers)\//);
    if (!name) throw new Error("Expected a bounded query for " + path);
    const aliases: Record<string, string> = {
      approvedOfferings: "offerings",
      components: "offerings",
      schemes: "offerings",
      schemeComponents: "offerings",
      ruleOutcomes: "rule-sets",
      sources: "roster-sources",
      scopes: "rosters",
      rules: "rule-sets",
      approvedRules: "rule-sets",
      decisionResults: "decisions",
      roster: "components/" + params.parentId + "/roster",
    };
    let rows: any[] = await fixture(base + "/" + (aliases[name] ?? name));
    const period = params.academicPeriodId;
    if (period)
      rows = rows.filter((r) =>
        r.academicPeriodId
          ? r.academicPeriodId === period
          : period === "period-current" && r.academicPeriodCode === "2026-S1",
      );
    if (name === "schemes") rows = rows.find((r) => r.id === params.parentId)?.schemes ?? [];
    if (name === "schemeComponents")
      rows = rows.flatMap((r) => r.schemes).find((s) => s.id === params.parentId)?.components ?? [];
    if (name === "ruleOutcomes") rows = rows.find((r) => r.id === params.parentId)?.outcomes ?? [];
    if (name === "sources")
      rows = rows
        .filter((r) => !r.offeringCreated)
        .map((r) => ({ ...r, id: r.moduleId + ":" + r.academicPeriodId, name: r.moduleCode }));
    if (name === "components")
      rows =
        rows
          .find((r) => r.id === params.parentId)
          ?.schemes.find((s: any) => s.status === "APPROVED")?.components ?? [];
    if (name === "approvedOfferings")
      rows = rows.filter((r) => r.schemes.some((s: any) => s.status === "APPROVED"));
    if (name === "scopes")
      rows = rows.filter(
        (r, i, list) =>
          i ===
          list.findIndex(
            (a) =>
              a.programmeVersionId === r.programmeVersionId &&
              a.programmePeriodNumber === r.programmePeriodNumber,
          ),
      );
    if (name === "rosters") rows = rows.filter((r) => r.readyForProgression);
    if (name === "approvedRules") {
      const roster = (await fixture(base + "/rosters")).find((r: any) => r.id === params.rosterId);
      rows = rows
        .filter(
          (r) =>
            r.status === "APPROVED" &&
            roster &&
            r.programmeId === roster.programmeId &&
            r.programmeVersionId === roster.programmeVersionId &&
            r.programmePeriodNumber === roster.programmePeriodNumber,
        )
        .map((r) => ({ ...r, name: r.ruleCode }));
    }
    if (name === "decisionResults")
      rows = rows.find((r) => r.id === params.parentId)?.results ?? [];
    const metrics: Record<string, number> = { total: rows.length };
    if (name === "scopes")
      metrics.maximumPeriod = Math.max(0, ...rows.map((r) => r.programmePeriodNumber));
    for (const r of rows)
      if (r.status) {
        const key = r.status.toLowerCase();
        metrics[key] = (metrics[key] ?? 0) + 1;
      }
    return { items: rows.slice(0, Number(params.size ?? 25)), totalElements: rows.length, metrics };
  });
}
