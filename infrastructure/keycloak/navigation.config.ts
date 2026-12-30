// Author: Tinashe K
// Read-only checks for a deployed gateway. Never run the fixture-provisioning global setup here.
import { defineConfig } from "@playwright/test";

const publicRoot = process.env.EMHARE_PUBLIC_ROOT_URL;
if (!publicRoot || !publicRoot.endsWith("/")) {
  throw new Error("Set EMHARE_PUBLIC_ROOT_URL to the public gateway URL ending in /");
}
process.env.STUDENT_PORTAL_URL = publicRoot.replace(/\/$/, "");
process.env.APPLICANT_PORTAL_URL = new URL("applicant", publicRoot).href;
process.env.ADMIN_PORTAL_URL = new URL("staff", publicRoot).href;

export default defineConfig({
  testDir: "../../tests/e2e",
  testMatch: ["applicant-public-landing.spec.ts", "public-gateway.spec.ts"],
  grep: /downloads the application guide|shares the gateway header|sends (returning|new) applicants|sign-in directly after sign-out/,
  workers: 1,
  timeout: 35000,
  use: { viewport: { width: 1366, height: 900 } },
});
