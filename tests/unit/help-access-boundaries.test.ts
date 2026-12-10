// Author: Tinashe K
import { existsSync, readFileSync } from "node:fs";
import { describe, expect, it } from "vitest";
describe("Guide access boundaries", () => {
  it("requires sign-in in every portal while preserving the referee invitation", () => {
    for (const portal of ["admin", "applicant", "student"]) {
      expect(readFileSync("apps/" + portal + "-portal/pages/help.vue", "utf8")).not.toMatch(
        /public:\s*true/,
      );
    }
    expect(readFileSync("apps/applicant-portal/pages/references/[token].vue", "utf8")).toMatch(
      /public:\s*true/,
    );
  });
  it("redirects legacy staff bookmarks to the signed-in reader and drops old asset routes", () => {
    const nginx = readFileSync("infrastructure/coolify/nginx.conf", "utf8");
    expect(nginx).toContain("return 302 /mhare/staff/help/?asset=$1");
    expect(nginx).toContain(
      "(?:business-help-images|intake-setup-guide|college-setup-guide)/ { return 404; }",
    );
  });
  it("keeps guide files and the help catalogue outside all browser bundles", () => {
    for (const path of [
      "apps/admin-portal/public/intake-setup-guide",
      "apps/admin-portal/public/college-setup-guide",
      "packages/portal-shell/public/business-help-images",
      "packages/portal-shell/content/business-help.json",
    ]) {
      expect(existsSync(path), path).toBe(false);
    }
  });
});
