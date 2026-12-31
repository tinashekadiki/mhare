// Author: Tinashe K
import { expect, test } from "@playwright/test";
import { installStaffSession } from "./support/staff-session-fixture";

test("Finance defaults only offer configured methods and persist the selection", async ({
  page,
}) => {
  await installStaffSession(page, "manager", "manager@example.test");
  await page.route("**/api/core/me", (route) =>
    route.fulfill({
      json: {
        user: { id: "manager", displayName: "Finance Manager", status: "ACTIVE" },
        roleAssignments: [],
        realmRoles: ["finance-officer"],
        operationalAccess: true,
        effectivePermissionCodes: ["FINANCE_PAYMENT_DEFAULTS_MANAGE"],
      },
    }),
  );
  const method = {
    currencies: ["USD"],
    supportedCurrencies: ["USD"],
    logoDocumentId: null as string | null,
    configuredKeys: ["applicationId"],
    environmentReady: true,
  };
  let stored = {
    id: "defaults",
    methods: {
      IVERI: { ...method, supportedCurrencies: ["USD", "ZWG"] },
      ECOCASH: {
        ...method,
        currencies: ["USD", "ZWG"],
        supportedCurrencies: ["USD", "ZWG"],
        configuredKeys: ["password"],
        connection: {
          enabled: "true",
          baseUrl: "https://payonline.econet.co.zw/ecocashGateway-preprod/payment/v1",
          notifyUrl:
            "https://events.uz.ac.zw/mhare/api/finance/application-payment-returns/ecocash/notify",
        },
      },
      ZIMSWITCH: {
        ...method,
        supportedCurrencies: [],
        currencies: [],
        configuredKeys: [],
        environmentReady: false,
      },
    },
    credentialsWritable: true,
    configured: ["IVERI", "ECOCASH"],
    available: [] as string[],
    active: [] as string[],
    version: 0,
  };
  await page.route("**/api/documents/uploads", (route) => route.fulfill({ json: { id: "logo" } }));
  await page.route("**/api/documents/uploads/logo/download?disposition=inline", (route) =>
    route.fulfill({ json: { downloadUrl: "/test-logo.png", mimeType: "image/png" } }),
  );
  await page.route("**/test-logo.png", (route) =>
    route.fulfill({
      body: Buffer.from(
        "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jRZkAAAAASUVORK5CYII=",
        "base64",
      ),
      contentType: "image/png",
    }),
  );
  await page.route("**/api/finance/defaults/payment-methods/ECOCASH", async (route) => {
    expect(route.request().postDataJSON()).toEqual({
      version: 3,
      currencies: ["USD"],
      credentials: { password: "fixture" },
      connection: stored.methods.ECOCASH.connection,
      logoDocumentId: "logo",
    });
    stored.methods.ECOCASH.currencies = ["USD"];
    stored.methods.ECOCASH.logoDocumentId = "logo";
    stored.available = ["IVERI"];
    stored.active = ["IVERI"];
    stored.version = 4;
    await route.fulfill({ json: stored });
  });
  for (const [code, version, httpStatus, operation, response] of [
    [
      "IVERI",
      0,
      200,
      "POST /Lite/AuthoriseInfo.aspx",
      "iVeri status -255 — No transaction found, as expected for an unused reference. This checks connectivity only.",
    ],
    [
      "ECOCASH",
      1,
      200,
      "GET /{merchant}/transactions/amount/{reference}",
      "EcoCash returned an empty response. This checks connectivity only.",
    ],
  ] as const) {
    await page.route(
      `**/api/finance/defaults/payment-methods/${code}/test-connection`,
      async (route) => {
        expect(route.request().method()).toEqual("POST");
        expect(route.request().postDataJSON()).toEqual({ version });
        stored.available.push(code);
        stored.version = version + 1;
        await route.fulfill({
          json: {
            ...stored,
            testResult: { operation, passed: true, httpStatus, response },
          },
        });
      },
    );
  }
  await page.route("**/api/finance/defaults/payment-methods", async (route) => {
    if (route.request().method() === "PUT") {
      expect(route.request().postDataJSON()).toEqual({ active: ["IVERI", "ECOCASH"], version: 2 });
      stored = { ...stored, active: ["IVERI", "ECOCASH"], version: 3 };
    }
    await route.fulfill({ json: stored });
  });
  await page.goto(
    (process.env.ADMIN_PORTAL_URL ?? "http://localhost:3100") + "/operations/finance-defaults",
  );
  await expect(page.getByRole("checkbox", { name: "ZimSwitch" })).toBeDisabled();
  const wallet = page.getByRole("checkbox", { name: "EcoCash" });
  await expect(wallet).toBeDisabled();
  await expect(page.getByRole("button", { name: "Test connection for ZimSwitch" })).toBeDisabled();
  const card = page.getByRole("checkbox", { name: "iVeri" });
  await expect(card).toBeDisabled();
  await page.getByRole("button", { name: "Test connection for iVeri" }).click();
  await expect(page.getByText("POST /Lite/AuthoriseInfo.aspx")).toBeVisible();
  await expect(
    page.getByText(/Response · HTTP 200 · iVeri status -255.*connectivity only/),
  ).toBeVisible();
  await expect(card).toBeEnabled();
  await expect(card).not.toBeChecked();
  await expect(wallet).toBeDisabled();
  await page.getByRole("button", { name: "Test connection for EcoCash" }).click();
  await page.getByRole("button", { name: "About payment methods" }).focus();
  await expect(
    page.getByText(/These methods apply to applicants and students/).first(),
  ).toBeVisible();
  await page.keyboard.press("Escape");
  await expect(
    page.getByText(/Response · HTTP 200 · EcoCash returned an empty response/),
  ).toBeVisible();
  await expect(page.getByText(/GET .*transactions.*amount/)).toBeVisible();
  await expect(wallet).toBeEnabled();
  await expect(wallet).not.toBeChecked();
  await page.getByRole("button", { name: "Dismiss test result" }).click();
  await expect(page.getByText(/EcoCash returned an empty response/)).toHaveCount(0);
  await wallet.check();
  await page.getByRole("button", { name: "Undo" }).click();
  await expect(wallet).not.toBeChecked();
  const table = page.getByRole("table");
  const columns = page.getByRole("button", { name: "Columns", exact: true });
  await columns.click();
  await page.getByRole("checkbox", { name: "Payment type" }).uncheck();
  await page.getByRole("checkbox", { name: "Supported currencies" }).check();
  await page.keyboard.press("Escape");
  await expect(table.getByRole("columnheader", { name: /Payment type/ })).toHaveCount(0);
  await expect(table.getByRole("columnheader", { name: /Supported currencies/ })).toBeVisible();
  await table.getByRole("button", { name: "Sort by Payment method" }).click();
  const firstMethod = table.locator("tbody tr").first();
  await expect(firstMethod).toContainText("EcoCash");
  await firstMethod.getByRole("button", { name: "View EcoCash" }).click();
  const view = page.getByRole("dialog", { name: "EcoCash" });
  await expect(view.getByText("Stored", { exact: true })).toBeVisible();
  await expect(view.getByText(stored.methods.ECOCASH.connection.baseUrl)).toBeVisible();
  await expect(view.locator("input, select, form")).toHaveCount(0);
  await view.getByText("Close", { exact: true }).click();
  await page.getByRole("button", { name: "Select ready methods" }).click();
  await expect(firstMethod.getByRole("button", { name: "Configure EcoCash" })).toBeDisabled();
  await page.getByRole("button", { name: "Save defaults" }).click();
  await expect(page.getByText("Payment methods saved", { exact: true })).toBeVisible();
  await page.reload();
  await expect(table.getByRole("columnheader", { name: /Supported currencies/ })).toBeVisible();
  await columns.click();
  await page.getByRole("button", { name: "Reset to defaults" }).click();
  await page.keyboard.press("Escape");
  await expect(table.getByRole("columnheader", { name: /Payment type/ })).toBeVisible();
  await expect(table.getByRole("columnheader", { name: /Supported currencies/ })).toHaveCount(0);
  for (const name of ["iVeri", "EcoCash"])
    await expect(page.getByRole("checkbox", { name })).toBeChecked();
  await expect(page.getByRole("checkbox", { name: "ZimSwitch" })).not.toBeChecked();
  await expect(page.getByRole("button", { name: "Save defaults" })).toBeDisabled();
  await page.getByRole("button", { name: "Configure iVeri" }).click();
  await expect(page.getByLabel("USD", { exact: true })).toBeChecked();
  await page.getByLabel("ZWG", { exact: true }).check();
  await expect(page.getByLabel("USD", { exact: true })).toBeChecked();
  await expect(page.getByLabel("ZWG", { exact: true })).toBeChecked();
  await page.getByRole("button", { name: "Cancel", exact: true }).click();
  const configure = page.getByRole("button", { name: "Configure EcoCash" });
  await configure.click();
  await expect(page.getByLabel("Payment API URL")).toHaveValue(
    stored.methods.ECOCASH.connection.baseUrl,
  );
  await expect(page.getByLabel("Enable connector")).toBeChecked();
  await expect(page.locator('input[name="password"]')).toHaveAttribute("placeholder", "••••••••");
  await page.getByLabel("ZWG", { exact: true }).uncheck();
  await page.locator('input[name="password"]').fill("fixture");
  await page
    .locator("input[type=file]")
    .setInputFiles({ name: "logo.png", mimeType: "image/png", buffer: await page.screenshot() });
  await page.getByRole("button", { name: "Save method" }).click();
  await expect(page.getByText("EcoCash settings saved", { exact: true })).toBeVisible();
  await page.reload();
  await expect(wallet).toBeDisabled();
  await expect(wallet).not.toBeChecked();
  await configure.click();
  await expect(page.locator('input[name="password"]')).toHaveValue("");
  await expect(page.getByLabel("ZWG", { exact: true })).not.toBeChecked();
  await expect(page.getByText("Replace logo", { exact: true })).toBeVisible();
  await expect(page.getByAltText("EcoCash logo")).toBeVisible();
});
