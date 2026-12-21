import { installCatalogueJobs } from "./support/catalogue-import-jobs";
// Author: Tinashe K
import { test, expect } from "@playwright/test";
import { randomUUID } from "node:crypto";
import { mkdir } from "node:fs/promises";
import { join } from "node:path";
import { installStaffSession } from "./support/staff-session-fixture";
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
      await page.goto(admin + "/operations/programmes?tab=types");
      await page.locator("#username").fill(officer.username);
      await page.locator("#password").fill(uatPassword);
      await page.locator("#kc-login").click();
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
      await page.goto(admin + "/operations/programmes?tab=types");
      await page.getByRole("link", { name: "Import programme types", exact: true }).click();
      await expect(
        page.getByRole("heading", { name: "Import programme types", exact: true }),
      ).toBeVisible();
      await expect(page.getByLabel("Dataset")).toHaveCount(0);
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
        const response = await api.get(
          gatewayUrl +
            "/api/academic/registers/programmeTypes?size=1&code=" +
            encodeURIComponent(code),
        );
        expect(response.ok()).toBeTruthy();
        return (await response.json()).items.some((p: { code: string }) => p.code === code);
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

test("guides staff through choosing, previewing and removing a catalogue file", async ({
  page,
}) => {
  const staffId = "catalogue-upload-staff";
  await page.route("**/api/**", (route) => route.fulfill({ json: [] }));
  await page.route("**/api/core/me", (route) =>
    route.fulfill({
      json: {
        user: { id: staffId, displayName: "Catalogue staff" },
        roleAssignments: [],
        realmRoles: ["system-admin"],
        effectivePermissionCodes: [],
        operationalAccess: true,
      },
    }),
  );
  await installStaffSession(page, staffId, "catalogue-upload@example.test");
  await page.route("**/api/academic/catalogue-imports/templates", (route) =>
    route.fulfill({
      json: [
        {
          path: "units",
          label: "Academic units",
          columns: ["code", "name"],
          exampleCsv: "code,name\n",
          permission: "ACADEMIC_SETUP_UNIT_MANAGE",
        },
      ],
    }),
  );
  const requests = await installCatalogueJobs(page, "units", () => ({
    digest: "catalogue-preview",
    sample: [{ code: "SCI", name: "Science" }],
  }));
  await page.goto("/operations/catalogue-imports?dataset=units&root=1");
  const previewFile = page.getByRole("button", { name: "Preview file", exact: true });
  const pickFile = page.getByRole("button", { name: /Choose a file or drop it here/ });
  await expect(pickFile).toBeVisible({ timeout: 20_000 });
  const workspace = page.getByTestId("catalogue-import-workspace");
  await expect(workspace.getByRole("link", { name: "Download CSV template" })).toBeVisible();
  await expect(workspace.getByRole("link", { name: "Download Excel template" })).toBeVisible();
  await expect(
    workspace.getByRole("link", { name: "College setup and import guide" }),
  ).toBeVisible();
  await expect(page.getByText("CSV or Excel (.xlsx), up to 512 KiB")).toBeVisible();
  await expect(previewFile).toBeDisabled();

  const invalidDrop = await page.evaluateHandle(() => {
    const transfer = new DataTransfer();
    transfer.items.add(new File(["wrong format"], "catalogue.pdf", { type: "application/pdf" }));
    return transfer;
  });
  await pickFile.dispatchEvent("drop", { dataTransfer: invalidDrop });
  await expect(page.getByRole("alert")).toHaveText("Choose a CSV or Excel (.xlsx) file.");
  await expect(previewFile).toBeDisabled();

  const fileDialog = page.waitForEvent("filechooser");
  await pickFile.press("Enter");
  await (
    await fileDialog
  ).setFiles({
    name: "academic-units.csv",
    mimeType: "text/csv",
    buffer: Buffer.from("code,name\nSCI,Science\n"),
  });
  await expect(page.getByText("academic-units.csv", { exact: true })).toBeVisible();
  await expect(page.getByRole("alert")).toHaveCount(0);
  await expect(previewFile).toBeEnabled();
  await previewFile.click();
  await expect(page.getByRole("progressbar", { name: "Catalogue preview" })).toBeVisible();
  await expect(page).toHaveURL(/dataset=units&root=1&job=/);
  await expect(page.getByRole("heading", { name: "Preview complete" })).toBeVisible();

  expect(requests).toHaveLength(1);
  const link = page.url();
  await page.getByRole("button", { name: /Remove.*academic-units\.csv/i }).click();
  await expect(pickFile).toBeVisible();
  await expect(previewFile).toBeDisabled();
  await expect(page.getByRole("heading", { name: "Preview complete" })).toHaveCount(0);
  await page.goto(link);
  await expect(page.getByRole("heading", { name: "Preview complete" })).toBeVisible();
  await expect(page.getByRole("button", { name: "Import records" })).toBeEnabled();
  expect(requests).toHaveLength(1);
});
