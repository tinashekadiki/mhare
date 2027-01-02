// Author: Tinashe K
import { readdirSync, readFileSync } from "node:fs";
import { join, relative } from "node:path";
import { parse } from "@vue/compiler-sfc";
import { expect, it } from "vitest";

it("connects every saved staff table to shared report definitions or its existing report page", () => {
  const catalogue = readFileSync(
    "services/documents-reporting-service/src/main/resources/table-reports.txt",
    "utf8",
  );
  const resources = new Set(
    catalogue
      .split("\n")
      .filter((line) => /^[a-z]/.test(line))
      .map((line) => line.split(";")[0]),
  );
  const missing: string[] = [];
  const dedicatedPages = new Set([
    "admissions-reports/[reportCode].vue",
    "module-reports/[module].vue",
    "registration-reports.vue",
  ]);
  for (const root of [
    "apps/admin-portal/pages/operations",
    "packages/portal-shell/components/domain",
    "packages/portal-shell/components/tables",
  ]) {
    for (const name of readdirSync(root, { recursive: true, encoding: "utf8" })) {
      if (!name.endsWith(".vue")) continue;
      const filename = join(root, name);
      const source = readFileSync(filename, "utf8");
      if (source.includes("<EmhareReportPage") && !dedicatedPages.has(name))
        missing.push(filename + " uses an always-open generator outside a dedicated report page");
      if (!/<(?:Emhare(?:Paginated|Data)Table|UTable|table)\b/.test(source)) continue;
      // Only the workbench renders the generic diff, permissions and journal demos.
      if (
        [
          "audit/EmhareBeforeAfterViewer.vue",
          "audit/EmharePermissionMatrix.vue",
          "finance/EmhareJournalEntryGrid.vue",
        ].includes(name)
      )
        continue;
      const template = parse(source, { filename }).descriptor.template!.ast!;
      function inspect(node: typeof template | (typeof template.children)[number]) {
        if (
          node.type === 1 &&
          ["EmharePaginatedTable", "EmhareDataTable", "UTable", "table"].includes(node.tag)
        ) {
          const attributes = new Map(
            node.props.map((prop) =>
              prop.type === 6
                ? [prop.name, prop.value?.content]
                : [prop.arg?.loc.source ?? prop.name, prop.exp?.loc.source],
            ),
          );
          const report = attributes.get("report");
          const record = filename + " at line " + node.loc.start.line;
          if (report) {
            if (
              /\b(undefined|null|false)\b/.test(report) &&
              !source.includes("<EmhareReportGenerator")
            )
              missing.push(record + " disables its report without a shared generator");
            if (
              /^[a-zA-Z]+$/.test(report) &&
              report !== "workflowTaskEndpoint" &&
              !resources.has(report)
            )
              missing.push(record + " unknown resource " + report);
          } else if (
            !attributes.get("bind")?.endsWith(".table") &&
            !source.includes("<EmhareTableReport") &&
            !(attributes.get("data") === "report.rows" && source.includes("<EmhareReportPage")) &&
            !(
              attributes.get("data") === "form.lines" &&
              ["finance-corrections.vue", "finance/EmhareFeeStructureDrawer.vue"].includes(name)
            )
          )
            missing.push(record);
        }
        if (node.type === 0 || node.type === 1) node.children.forEach(inspect);
      }
      inspect(template);
      for (const call of source.matchAll(
        /use(?:Server|Finance)Register(?:<[^>]+>)?\(\s*"([a-zA-Z]+)"/g,
      )) {
        // catalogues only loads the single record for a direct action. The table uses feeLines.
        if (call[1] === "catalogues" && name === "finance-fees.vue") continue;
        if (!resources.has(call[1]))
          missing.push(relative(".", filename) + " unknown register " + call[1]);
      }
    }
  }
  expect(missing).toEqual([]);
});

it("uses the shared paginated layout for operational queues", () => {
  for (const page of [
    "grading-schemes",
    "assessment-schemes",
    "assessment-amendments",
    "progression-rules",
    "progression-decisions",
    "result-batches",
    "registration-changes",
    "students",
    "exam-invigilation",
  ]) {
    const source = readFileSync("apps/admin-portal/pages/operations/" + page + ".vue", "utf8");
    expect(source, page).not.toMatch(
      /<UCard\s+v-for=|<article\s+v-for="item in (?:amendments|transfers)\.content"/,
    );
    expect(source, page).toContain("<EmharePaginatedTable");
  }
});
