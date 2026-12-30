// Author: Tinashe K
import { expect, test } from "@playwright/test";
import { installStaffSession } from "./support/staff-session-fixture";

test("manages email and SMS defaults without echoing credentials", async ({ page }) => {
  const id = "00000000-0000-4000-8000-000000000097";
  await installStaffSession(page, id, "operator@example.test");
  await page.route("**/api/**", (route) =>
    route.fulfill({ json: { items: [], totalElements: 0 } }),
  );
  await page.route("**/api/core/me", (route) =>
    route.fulfill({
      json: {
        user: { id, keycloakUserId: id, displayName: "Staff", status: "ACTIVE" },
        realmRoles: [],
        roleAssignments: [],
        operationalAccess: true,
        effectivePermissionCodes: ["NOTIFICATIONS_DEFAULTS_MANAGE"],
      },
    }),
  );
  const settings: Record<string, Record<string, unknown>> = {};
  for (const channel of ["EMAIL", "SMS"]) {
    const path = "**/api/notifications/defaults/" + channel;
    settings[channel] = {
      channel,
      mode: "DEFAULT",
      storageReady: true,
      credentialStored: false,
      provider: channel === "EMAIL" ? "SMTP" : "DISABLED",
      version: -1,
    };
    await page.route(path, (route) => {
      if (route.request().method() === "PUT") {
        const { credential, expectedVersion, ...form } = route.request().postDataJSON();
        expect(credential).toBe("test-only");
        expect(expectedVersion).toBe(-1);
        settings[channel] = {
          channel,
          ...form,
          provider: channel === "EMAIL" ? "SMTP" : "SMS_HTTPS",
          storageReady: true,
          credentialStored: true,
          version: 0,
        };
      }
      return route.fulfill({ json: settings[channel] });
    });
    await page.route(path + "/test", (route) => {
      expect(route.request().postDataJSON()).toEqual({
        recipient: channel === "SMS" ? "+263770000000" : null,
        expectedVersion: 0,
      });
      return route.fulfill({ json: { success: true, message: channel + " test passed" } });
    });
  }
  await page.goto("/operations/notification-defaults");
  await expect(page.getByRole("table")).toBeVisible({ timeout: 30000 });
  await expect(page.getByRole("row").filter({ hasText: "SMS" })).toBeVisible();
  for (const channel of ["EMAIL", "SMS"]) {
    await page
      .getByRole("button", {
        name: channel === "EMAIL" ? "Configure Email" : "Configure SMS",
        exact: true,
      })
      .click();
    const email = channel === "EMAIL";
    await page
      .getByLabel((email ? "Email" : "SMS") + " mode")
      .selectOption("CUSTOM", { timeout: 30000 });
    await page
      .locator("#" + channel + "-endpoint")
      .fill(email ? "smtp.example.org" : "https://gateway.example.org/send");
    if (email) {
      await page.getByLabel("SMTP username").fill("operator");
      await page.getByLabel("Sender name").fill("Registry");
    }
    await page.locator("#" + channel + "-sender").fill(email ? "admin@example.test" : "UZ");
    await page.locator("#" + channel + "-credential").fill("test-only");
    await page
      .getByRole("button", { name: email ? "Save email defaults" : "Save SMS defaults" })
      .click();
    await page.getByRole("dialog").getByRole("button", { name: "Save defaults" }).click();
    await expect(page.locator("#" + channel + "-credential")).toHaveValue("");
    await page.getByRole("button", { name: "Close", exact: true }).last().click();
  }
  await page.reload();
  await expect(page.getByText("https://gateway.example.org/send", { exact: true })).toBeVisible();
  await page.getByRole("button", { name: "Test Email", exact: true }).click();
  await page.getByRole("button", { name: "Check SMTP connection" }).click();
  await expect(page.getByText("EMAIL test passed")).toBeVisible();
  await page.getByRole("button", { name: "Close", exact: true }).last().click();
  await page.getByRole("button", { name: "Test SMS", exact: true }).click();
  await page.getByLabel("Test phone number").fill("+263770000000");
  await page.getByRole("button", { name: "Send test SMS" }).click();
  await page.getByRole("dialog").getByRole("button", { name: "Send test", exact: true }).click();
  await expect(page.getByText("SMS test passed")).toBeVisible();
});
