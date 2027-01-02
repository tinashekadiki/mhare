// Author: Tinashe K
import { readFileSync, readdirSync } from "node:fs";
import { compactRegisters } from "../../../../apps/admin-portal/utils/compact-registers";
import { it, expect } from "vitest";
import { approvalSources, permittedApprovalSources } from "../../utils/approval-tasks";

it("connects every service queue to its own decision permissions and staff routes", () => {
  const services = readdirSync("services").filter(
    (name) => !["api-gateway", "discovery-server"].includes(name),
  );
  expect(Object.keys(approvalSources)).toHaveLength(services.length);
  for (const service of services) {
    const root = "services/" + service + "/src/main/resources/";
    const path = readFileSync(root + "application.yml", "utf8").match(
      /approval-path: ([\w-]+)/,
    )![1]!;
    const sql = readFileSync(root + "approval-tasks.sql", "utf8");
    const source = approvalSources[path]!;
    expect(source.label).toBeTruthy();
    for (const permission of source.permissions) {
      expect(sql).toContain("'" + permission + "'");
      expect(permittedApprovalSources((key) => key === permission)).toContain(path);
    }
    expect(sql).toContain("deleted_at is null");
    for (const [, kind] of sql.matchAll(/'\/operations\/register-records\/([\w-]+)\//g)) {
      expect(compactRegisters.get(kind!)?.api).toBe("/api/" + path + "/compact-records/" + kind);
    }
    for (const [, route] of sql.matchAll(/'\/operations\/([\w-]+)/g))
      expect(readdirSync("apps/admin-portal/pages/operations")).toContain(
        ["register-records", "communications", "admissions", "programme-requirements"].includes(
          route!,
        )
          ? route
          : route + ".vue",
      );
  }
  expect(permittedApprovalSources(() => false)).toEqual([]);
});
