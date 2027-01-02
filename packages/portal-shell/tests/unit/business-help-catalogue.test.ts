// Author: Tinashe K
import { existsSync, readdirSync, readFileSync } from "node:fs";
import { resolve, relative, join } from "node:path";

import { describe, it, expect } from "vitest";
import { compactRegisters } from "../../../../apps/admin-portal/utils/compact-registers";
import catalogueJson from "../../../../services/documents-reporting-service/src/main/resources/handbook/business-help.json";
import type { BusinessHelpTopic } from "../../utils/business-help";
const catalogue: BusinessHelpTopic[] = catalogueJson;

const root = existsSync(
  "services/documents-reporting-service/src/main/resources/handbook/business-help.json",
)
  ? resolve(".")
  : resolve("../..");
function files(directory: string): string[] {
  return readdirSync(directory, { withFileTypes: true }).flatMap((item) =>
    item.isDirectory() ? files(join(directory, item.name)) : [join(directory, item.name)],
  );
}
type Audience = "staff" | "applicant" | "student";
const portals: Record<Audience, string> = {
  staff: "admin",
  applicant: "applicant",
  student: "student",
};
describe("Business process documentation coverage", () => {
  for (const audience of Object.keys(portals) as Audience[]) {
    it("covers every business page in the " + audience + " portal", () => {
      const folder = resolve(root, "apps", portals[audience] + "-portal", "pages");
      const pages = files(folder)
        .filter((file) => file.endsWith(".vue"))
        .map(
          (file) =>
            "/" +
            relative(folder, file)
              .replace(/\.vue$/, "")
              .replace(/(^|\/)index$/, ""),
        )
        .filter((route) => route !== "/help" && !route.startsWith("/auth/"));
      const covered = catalogue
        .filter((t) => t.audience === audience)
        .flatMap((t) => t.processes.flatMap((p) => [p.path, ...(p.detailRoutes ?? [])]));
      const coveredPagePatterns = covered.map((path) =>
        path
          .replace(/^\/operations\/register-records\/([a-z-]+)\/\[recordId\]$/, (pattern, kind) =>
            compactRegisters.has(kind) ? "/operations/register-records/[kind]/[recordId]" : pattern,
          )
          .replace(
            /^\/operations\/records\/(communications|programmes|modules)\/\[recordId\]$/,
            "/operations/records/[kind]/[recordId]",
          ),
      );
      expect(pages.filter((path) => !coveredPagePatterns.includes(path))).toEqual([]);
      expect(coveredPagePatterns.filter((path) => path && !pages.includes(path))).toEqual([]);
    });
  }
  it("keeps staff navigation, article anchors, ownership, instructions and illustrated links valid", () => {
    const publishedRoutes = JSON.parse(
      readFileSync(
        resolve(root, "packages/portal-shell/content/business-help-routes.json"),
        "utf8",
      ),
    );
    expect(publishedRoutes).toEqual(
      catalogue.flatMap((t) =>
        t.processes.map((p) => ({
          audience: t.audience,
          topic: t.id,
          process: p.id,
          path: p.path,
          detailRoutes: p.detailRoutes ?? [],
        })),
      ),
    );
    const topics = catalogue.map((t) => t.id);
    expect(new Set(topics).size).toBe(topics.length);
    const navigation = readFileSync(
      resolve(root, "apps/admin-portal/layouts/dashboard.vue"),
      "utf8",
    ).split("const quickActions")[0]!;
    const destinations = [...navigation.matchAll(/to: "(\/operations[^"]*)"/g)].map((x) =>
      x[1]!
        .replace(/^\/operations\/module-reports\/.+$/, "/operations/module-reports/[module]")
        .replace(/^\/operations\/dashboard\/.+$/, "/operations/dashboard/[module]"),
    );
    const staff = catalogue
      .filter((t) => t.audience === "staff")
      .flatMap((t) => t.processes.flatMap((p) => [p.path, ...(p.detailRoutes ?? [])]));
    expect(destinations.filter((link) => !staff.includes(link))).toEqual([]);
    for (const topic of catalogue) {
      expect(topic.id).toMatch(/^[a-z][a-z0-9-]*$/);
      expect(topic.owner.length).toBeGreaterThan(2);
      expect(topic.reviewedOn).toMatch(/^\d{4}-\d{2}-\d{2}$/);
      const ids = topic.processes.map((p) => p.id);
      expect(new Set(ids).size).toBe(ids.length);
      for (const p of topic.processes) {
        expect(p.id).toMatch(/^[a-z][a-z0-9-]*$/);
        expect(p.steps.length).toBeGreaterThanOrEqual(2);
        expect(p.steps.every((s) => s.trim().length > 15)).toBe(true);
        expect(p.outcome.length).toBeGreaterThan(15);
        if (p.illustration) {
          expect(p.illustration.alt.length).toBeGreaterThan(15);
          expect(
            existsSync(
              resolve(
                root,
                "services/documents-reporting-service/src/main/resources/handbook/illustrations",
                p.illustration.file,
              ),
            ),
          ).toBe(true);
        }
      }
      for (const guide of topic.guides) {
        const [path, fragment] = guide.path.split("#");
        const file = resolve(
          root,
          "services/documents-reporting-service/src/main/resources/handbook",
          path!,
        );
        expect(existsSync(file)).toBe(true);
        if (fragment) expect(readFileSync(file, "utf8")).toContain('id="' + fragment + '"');
      }
    }
  });
});
