// Author: Tinashe K
import { randomUUID } from "node:crypto";
import { expect, test, type APIRequestContext, type APIResponse } from "@playwright/test";
import type { EditorialCommunicationItem } from "../../packages/portal-shell/types/communications";
import { gatewayUrl, UatIdentityKit, uatPassword } from "./support/postgrad-uat-fixtures";

const editorial = "/api/communications/editorial";
const publicItems = "/api/communications/public/items";

async function editorialItem(response: APIResponse): Promise<EditorialCommunicationItem> {
  expect(response.ok(), await response.text()).toBeTruthy();
  return await response.json();
}

test("reinstates an approved withdrawn news item from the editor and restores its public URL", async ({
  page,
  request,
}) => {
  test.setTimeout(60_000);
  const kit = await new UatIdentityKit().open();
  let publisher: APIRequestContext | undefined;
  let author: APIRequestContext | undefined;
  let item: EditorialCommunicationItem | undefined;
  try {
    await kit.systemAdministrator();
    const authorIdentity = await kit.createUser("comauthor", "system-admin");
    const publisherIdentity = await kit.createUser("compublisher", "system-admin");
    author = await kit.apiFor(authorIdentity);
    publisher = await kit.apiFor(publisherIdentity);
    const suffix = randomUUID().slice(0, 8);
    const slug = "training-reinstatement-" + suffix;
    const title = "Training reinstatement " + suffix;
    const draft = await editorialItem(
      await author.post(editorial + "/items", {
        data: {
          kind: "NEWS",
          slug,
          title,
          summary: "Synthetic publication for browser acceptance.",
          structuredContent: [{ type: "PARAGRAPH", text: "The original approved content." }],
        },
      }),
    );
    const workflow = editorial + "/versions/" + draft.versionId;
    const submitted = await editorialItem(
      await author.post(workflow + "/submit", { data: { expectedVersion: draft.expectedVersion } }),
    );
    await editorialItem(
      await publisher.post(workflow + "/approve", {
        data: { expectedVersion: submitted.expectedVersion },
      }),
    );
    item = await editorialItem(
      await publisher.post(workflow + "/publications", {
        data: {
          publishFrom: new Date(Date.now() - 60_000).toISOString(),
          pinned: false,
          featured: false,
          displayOrder: 0,
        },
      }),
    );
    const publication = editorial + "/publications/" + item.publicationId;
    const withdrawal = await editorialItem(
      await publisher.post(publication + "/withdraw", {
        data: {
          expectedVersion: item.publicationExpectedVersion,
          reason: "Verify temporary withdrawal",
        },
      }),
    );
    expect(withdrawal.publicationStatus).toBe("WITHDRAWN");
    const publicUrl = gatewayUrl + publicItems + "/" + slug;
    expect((await request.get(publicUrl)).status()).toBe(404);

    await page.goto("/operations/communications");
    await page.locator("#username").fill(publisherIdentity.username);
    await page.locator("#password").fill(uatPassword);
    await page.locator("#kc-login").click();
    const row = page.getByRole("row").filter({ hasText: title });
    await row.getByRole("button", { name: "Open editor" }).click();
    await page
      .getByLabel("Reinstatement reason")
      .fill("Training content can return to public view");
    await page.getByRole("button", { name: "Reinstate publication", exact: true }).click();
    await page.getByRole("dialog").getByRole("button", { name: "Reinstate publication" }).click();
    await expect(page.getByText("Publication reinstated", { exact: true })).toBeVisible();
    await page.getByRole("button", { name: "Back to articles" }).click();
    await expect(row).toContainText("LIVE");
    const restored = await request.get(publicUrl);
    expect(restored.ok()).toBeTruthy();
    expect(await restored.json()).toMatchObject({
      title,
      versionId: draft.versionId,
      publicationId: item.publicationId,
    });
  } finally {
    if (publisher && item?.publicationId) {
      const detail = await publisher.get(editorial + "/items/" + item.itemId);
      if (detail.ok()) {
        const current: EditorialCommunicationItem = (await detail.json()).item;
        if (current.publicationStatus === "LIVE") {
          await publisher.post(editorial + "/publications/" + current.publicationId + "/withdraw", {
            data: {
              expectedVersion: current.publicationExpectedVersion,
              reason: "Hide completed acceptance fixture",
            },
          });
        }
      }
    }
    await author?.dispose();
    await publisher?.dispose();
    await kit.close();
  }
});
