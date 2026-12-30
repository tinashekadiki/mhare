// Author: Tinashe K
import { expect, test } from "@playwright/test";
import { installStaffSession } from "./support/staff-session-fixture";

test("preview and send one test email from a saved notification template", async ({ page }) => {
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
        effectivePermissionCodes: [
          "NOTIFICATIONS_NOTIFICATION_READ",
          "NOTIFICATIONS_NOTIFICATION_QUEUE",
        ],
      },
    }),
  );
  await page.route("**/api/notifications/summary", (route) =>
    route.fulfill({ json: { templates: 3, active: 1 } }),
  );
  const items = ["EMAIL", "IN_APP", "SMS"].map((channel, index) => ({
    id: "template-" + index,
    name: "Offer " + channel,
    code: "OFFER_DISPATCHED_" + channel,
    templateVersion: 3 - index,
    channel,
    category: "TRANSACTIONAL",
    status: ["ACTIVE", "DRAFT", "RETIRED"][index],
    version: 4,
    eventType: "OFFER_DISPATCHED",
    locale: "en-ZW",
  }));
  await page.route("**/api/notifications/registers/templates**", (route) =>
    route.fulfill({ json: { items, totalElements: items.length } }),
  );
  const body = "Dear Tariro, your offer is ready.";
  const html =
    '<img width="66" alt="UZ" src="cid:uz-crest"><p>' +
    body +
    '</p><img width="93" alt="eMhare" src="cid:emhare-wordmark">';
  await page.route("**/api/notifications/templates/*/preview**", (route) => {
    expect(new URL(route.request().url()).searchParams.get("expectedVersion")).toBe("4");
    return route.fulfill({ json: { subject: "Admission offer", body, html } });
  });
  const sent: unknown[] = [];
  await page.route("**/api/notifications/templates/*/test-email", (route) => {
    sent.push([new URL(route.request().url()).pathname, route.request().postDataJSON()]);
    return route.fulfill({ json: { success: true, message: "SMTP accepted the test email." } });
  });
  await page.goto("/operations/notifications");
  await page.getByRole("tab", { name: /Templates/ }).click({ timeout: 30000 });
  const row = (channel: string) =>
    page.getByRole("row").filter({ hasText: "OFFER_DISPATCHED_" + channel });
  const button = (name: string) => page.getByRole("button", { name, exact: true });
  for (const channel of ["EMAIL", "IN_APP", "SMS"]) {
    await expect(
      row(channel).getByRole("button", { name: "Send test email", exact: true }),
    ).toBeVisible();
    await row(channel).getByRole("button", { name: "Preview", exact: true }).click();
    if (channel === "EMAIL") {
      const frame = page.frameLocator('iframe[title="Email preview"]');
      await expect(frame.getByText(body)).toBeVisible();
      for (const name of ["UZ", "eMhare"])
        await expect
          .poll(() =>
            frame
              .getByRole("img", { name, exact: true })
              .evaluate((img) => (img as HTMLImageElement).naturalWidth),
          )
          .toBeGreaterThan(0);
    } else await expect(page.getByText(body, { exact: true })).toBeVisible();
    await button("Close").last().click();
  }
  await row("IN_APP").getByRole("button", { name: "Send test email", exact: true }).click();
  const address = page.getByLabel("Test email address");
  await address.fill("first@example.test,second@example.test");
  const send = page
    .locator("form[data-email-test]")
    .getByRole("button", { name: "Send test email" });
  await expect(send).toBeDisabled();
  await address.fill("chosen+qa@example.test");
  await send.click();
  await expect(
    page.getByText(/Send a sample of Offer IN_APP .*chosen\+qa@example.test/),
  ).toBeVisible();
  await button("Cancel").last().click();
  await expect(button("Send test")).toHaveCount(0);
  await expect(address).toHaveValue("chosen+qa@example.test");
  expect(sent).toHaveLength(0);
  await send.click();
  await button("Send test").click({ timeout: 8000 });
  await expect(page.getByText("SMTP accepted the test email.")).toBeVisible();
  expect(sent).toHaveLength(1);
  expect(sent[0]).toEqual([
    expect.stringMatching(/\/templates\/template-1\/test-email$/),
    { recipient: "chosen+qa@example.test", expectedVersion: 4 },
  ]);
  await expect(address).toHaveValue("");
});
