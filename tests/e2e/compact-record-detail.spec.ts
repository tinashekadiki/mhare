// Author: Tinashe K
import { randomUUID } from "node:crypto";
import { expect, test, type APIRequestContext } from "@playwright/test";
import { UatIdentityKit, uatPassword } from "./support/postgrad-uat-fixtures";

const editorialItems = "/api/communications/editorial/items";

test("opens a Communications record by title, shows revision history and keeps the existing editor", async ({
  page,
}) => {
  test.setTimeout(60_000);
  const kit = await new UatIdentityKit().open();
  let api: APIRequestContext | undefined;
  let draftId: string | undefined;
  try {
    await kit.systemAdministrator();
    const operator = await kit.createUser("records", "system-admin");
    api = await kit.apiFor(operator);
    const slug = "record-detail-" + randomUUID().slice(0, 8);
    const title = "Training publication " + slug;
    const draft = await api.post(editorialItems, {
      data: {
        kind: "NEWS",
        slug,
        title,
        summary: "Read-only detail preview test",
        structuredContent: [
          { type: "PARAGRAPH", text: "The full article should be visible here." },
        ],
      },
    });
    expect(draft.ok(), await draft.text()).toBeTruthy();
    draftId = (await draft.json()).itemId;
    await page.goto("/operations/communications");
    await page.locator("#username").fill(operator.username);
    await page.locator("#password").fill(uatPassword);
    await page.locator("#kc-login").click();
    const row = page.getByRole("row").filter({ hasText: title });
    await expect(row.getByRole("button", { name: "Open editor" })).toBeVisible();
    await row.getByRole("link", { name: title, exact: true }).click();
    await expect(page.getByRole("heading", { name: title, exact: true, level: 1 })).toBeVisible();
    await expect(
      page.getByText("The full article should be visible here.", { exact: true }),
    ).toBeVisible();
    await page.getByRole("tab", { name: "Audit" }).click();
    await expect(page.getByRole("heading", { name: "Article version created" })).toBeVisible();
    await page.reload();
    await expect(page.getByRole("heading", { name: "Audit history", exact: true })).toBeVisible();
    await page.getByRole("link", { name: "Edit", exact: true }).click();
    await expect(page.getByRole("heading", { name: "Content editor" })).toBeVisible();
    await page.goBack();
    const remove = page.getByRole("button", { name: "Delete draft", exact: true });
    await remove.click();
    await page
      .getByRole("dialog")
      .getByRole("button", { name: "Delete draft", exact: true })
      .click();
    await expect(page.getByRole("heading", { name: "Articles and updates" })).toBeVisible();
    expect((await api.get(editorialItems + "/" + draftId)).status()).toBe(404);
  } finally {
    if (api && draftId) {
      const entry = await api.get(editorialItems + "/" + draftId);
      if (entry.ok()) {
        const { item } = await entry.json();
        await api.delete(editorialItems + "/" + draftId, {
          data: { expectedVersion: item.expectedVersion },
        });
      }
    }
    await api?.dispose();
    await kit.close();
  }
});
