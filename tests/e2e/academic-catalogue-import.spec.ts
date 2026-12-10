// Author: Tinashe K
import { test, expect } from "@playwright/test";
import { randomUUID } from "node:crypto";
import { mkdir } from "node:fs/promises";
import { join } from "node:path";
import {
  UatIdentityKit,
  executeSql,
  gatewayUrl,
  keycloakUrl,
  uatPassword,
} from "./support/postgrad-uat-fixtures";
test("imports a catalogue file with a real staff login and verifies the saved record", async ({
  page,
}, info) => {
  test.setTimeout(150_000);
  const admin = process.env.ADMIN_PORTAL_URL ?? "http://localhost:3100";
  for (const origin of [admin, gatewayUrl, keycloakUrl])
    expect(["localhost", "127.0.0.1"]).toContain(new URL(origin).hostname);
  const code = "CAT" + randomUUID().replaceAll("-", "").slice(0, 16).toUpperCase();
  const kit = await new UatIdentityKit().open();
  const capture = async (name: string) => {
    if (process.env.CATALOGUE_GUIDE_DIR && info.project.name === "chromium-desktop") {
      await mkdir(process.env.CATALOGUE_GUIDE_DIR, { recursive: true });
      await page
        .getByTestId("catalogue-import-workspace")
        .screenshot({ path: join(process.env.CATALOGUE_GUIDE_DIR, name + ".png") });
    }
  };
  try {
    const officer = await kit.createUser("catalogue", "system-admin");
    const api = await kit.apiFor(officer);
    try {
      await page.goto(admin + "/operations/catalogue-imports");
      await page.locator("#username").fill(officer.username);
      await page.locator("#password").fill(uatPassword);
      await page.locator("#kc-login").click();
      const menu = page.getByRole("link", { name: "Catalogue imports", exact: true });
      const heading = page.getByRole("heading", {
        name: "Academic catalogue imports",
        exact: true,
      });
      // A fresh staff login can return to the dashboard, on desktop or in the collapsed mobile layout.
      await page.waitForURL(admin + "/**");
      await expect
        .poll(
          async () =>
            await page.evaluate(() =>
              Object.keys(localStorage).some((k) => k.startsWith("oidc.user:")),
            ),
        )
        .toBeTruthy();
      if (!(await heading.isVisible())) {
        if (await menu.isVisible()) await menu.click();
        else await page.goto(admin + "/operations/catalogue-imports");
      }
      await expect(heading).toBeVisible();
      await page.getByLabel("Dataset").selectOption("programme-types");
      await expect(page.getByRole("link", { name: "Download Excel template" })).toHaveAttribute(
        "href",
        /programme-types\.xlsx$/,
      );
      const input = page.getByLabel("Catalogue file");
      await input.setInputFiles({
        name: "invalid.csv",
        mimeType: "text/csv",
        buffer: Buffer.from("code,name\nBAD!,Invalid\n"),
      });
      await page.getByRole("button", { name: "Preview file" }).click();
      await expect(page.getByRole("alert").filter({ hasText: "Row 2" })).toBeVisible();
      await capture("validation-error");
      await input.setInputFiles({
        name: "training-programme-types.csv",
        mimeType: "text/csv",
        buffer: Buffer.from("code,name\n" + code + ",Catalogue training example\n"),
      });
      await page.getByRole("button", { name: "Preview file" }).click();
      await expect(page.getByRole("heading", { name: "Preview complete" })).toBeVisible();
      await capture("preview");
      async function exists() {
        const response = await api.get(gatewayUrl + "/api/academic/overview");
        expect(response.ok()).toBeTruthy();
        return (await response.json()).programmeTypes.some(
          (p: { code: string }) => p.code === code,
        );
      }
      expect(await exists()).toBe(false);
      await page.getByRole("button", { name: "Import records" }).click();
      await page.getByRole("dialog").getByRole("button", { name: "Import records" }).click();
      await expect(page.getByRole("heading", { name: "Import complete" })).toBeVisible();
      expect(await exists()).toBe(true);
      await capture("complete");
    } finally {
      await api.dispose();
    }
  } finally {
    // Only this run's random test code in the isolated acceptance database.
    try {
      executeSql(
        "emhare_academic_setup",
        `BEGIN; DELETE FROM programme_types_aud WHERE id IN (SELECT id FROM programme_types WHERE code='${code}'); DELETE FROM programme_types WHERE code='${code}'; COMMIT;`,
      );
    } finally {
      await kit.close();
    }
  }
});
