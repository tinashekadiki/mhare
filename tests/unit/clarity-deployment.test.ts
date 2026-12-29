// Author: Tinashe K
import { readFileSync } from "node:fs";
import { expect, it } from "vitest";
const source = (path: string) => readFileSync(path, "utf8");
it("passes the Coolify project through the shared build stage to all three portals", () => {
  expect(source("docker-compose.coolify.portals.yml")).toContain(
    "EMHARE_CLARITY_PROJECT_ID: ${EMHARE_CLARITY_PROJECT_ID:-}",
  );
  const dependencies = source("infrastructure/coolify/edge.Dockerfile").split(
    "FROM portal-dependencies AS",
  )[0];
  expect(dependencies).toContain("ARG EMHARE_CLARITY_PROJECT_ID");
  expect(dependencies).toContain("VITE_EMHARE_CLARITY_PROJECT_ID=${EMHARE_CLARITY_PROJECT_ID}");
  for (const portal of ["student", "applicant", "admin"])
    expect(source("apps/" + portal + "-portal/nuxt.config.ts")).toContain(
      "../../packages/portal-shell",
    );
  expect(source("packages/portal-shell/app.vue")).toContain("VITE_EMHARE_CLARITY_PROJECT_ID");
  expect(source("packages/portal-shell/nuxt.config.ts")).toContain('"data-clarity-mask": "true"');
});
