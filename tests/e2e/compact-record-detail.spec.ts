import { financePageRoute, fulfillFinancePage } from "./finance-page-route";
import { academicPageRoute, fulfillAcademicPage } from "./academic-page-route";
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
    const viewer = await kit.createUser("audit-viewer", "system-admin");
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
    await page.locator("#username").fill(viewer.username);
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
    await expect(page.getByRole("region", { name: "Audit history" })).toContainText(
      /Actor · Postgrad records/i,
    );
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

test("opens a country by name and routes Edit and Delete to the existing workflows", async ({
  page,
}) => {
  test.setTimeout(60_000);
  const kit = await new UatIdentityKit().open();
  try {
    await kit.systemAdministrator();
    const operator = await kit.createUser("record-actions", "system-admin");
    await page.goto("/operations/core");
    await page.locator("#username").fill(operator.username);
    await page.locator("#password").fill(uatPassword);
    await page.locator("#kc-login").click();
    await page.getByRole("button", { name: "Reference Data", exact: true }).click();
    await page.getByRole("link", { name: "Zimbabwe", exact: true }).click();
    await expect(page.getByRole("heading", { name: "Zimbabwe", level: 1 })).toBeVisible();
    await page.getByRole("link", { name: "Edit", exact: true }).click();
    await expect(page.getByRole("dialog").getByRole("textbox", { name: /^Name/ })).toHaveValue(
      "Zimbabwe",
    );
    await page.goBack();
    await expect(page.getByRole("heading", { name: "Zimbabwe", level: 1 })).toBeVisible();
    await page.getByRole("link", { name: "Delete", exact: true }).click();
    await expect(page.getByRole("dialog")).toContainText("Delete country?");
    await page.getByRole("button", { name: "Cancel", exact: true }).click();
    await expect(page.getByRole("link", { name: "Zimbabwe", exact: true })).toBeVisible();
  } finally {
    await kit.close();
  }
});

test("opens existing Finance, Documents and Registration actions for the selected records", async ({
  page,
}) => {
  test.setTimeout(75_000);
  const eventId = randomUUID();
  const attemptId = randomUUID();
  const registrationId = randomUUID();
  const documentId = randomUUID();
  const writes: string[] = [];
  const issuer = (process.env.KEYCLOAK_URL ?? "http://localhost:8099") + "/realms/emhare";
  await page.addInitScript(
    ({ issuer, operator }) => {
      localStorage.setItem(
        `oidc.user:${issuer}:emhare-web`,
        JSON.stringify({
          access_token: "compact-actions-browser-fixture",
          token_type: "Bearer",
          expires_at: Math.floor(Date.now() / 1000) + 600,
          profile: { sub: operator },
        }),
      );
    },
    { issuer, operator: randomUUID() },
  );
  await page.route("**/api/**", (route) =>
    route.fulfill({ status: 403, json: { detail: "Unavailable to the browser fixture" } }),
  );
  await page.route(financePageRoute("fee-catalogues"), (route) =>
    route.fulfill({ json: { catalogues: [] } }),
  );
  await page.route("**/api/documents/counts", (route) =>
    route.fulfill({ json: { statuses: {}, retryAvailable: 0 } }),
  );
  await page.route("**/api/documents?**", (route) =>
    route.fulfill({ json: { items: [], totalElements: 0 } }),
  );
  await page.route("**/api/core/me", (route) =>
    route.fulfill({
      json: {
        user: { id: randomUUID(), displayName: "Compact operator", status: "ACTIVE" },
        realmRoles: ["system-admin"],
        roleAssignments: [],
        effectivePermissionCodes: [],
        operationalAccess: true,
      },
    }),
  );

  await page.route(financePageRoute("billing"), (route) => {
    if (route.request().method() !== "GET") writes.push(route.request().url());
    return fulfillFinancePage(route, {
      json: {
        invoices: [],
        billingPolicies: [],
        billingEvents: [
          {
            id: eventId,
            eventNumber: "EV-COMPACT",
            sourceService: "REGISTRATION",
            sourceEventType: "REGISTRATION_CONFIRMED",
            description: "Selected finance event",
            studentNumber: "R-COMPACT",
            status: "PENDING_APPROVAL",
            transactionAmount: 12,
            transactionCurrencyCode: "USD",
            baseAmount: 12,
            version: 4,
          },
        ],
      },
    });
  });
  await page.route(`**/api/finance/compact-records/billing-events/${eventId}`, (route) =>
    route.fulfill({
      json: {
        details: {
          title: "Selected finance event",
          reference: "EV-COMPACT",
          facts: [{ label: "Status", value: "PENDING_APPROVAL" }],
        },
        audit: null,
      },
    }),
  );
  await page.route(`**/api/finance/compact-records/ecocash-attempts/${attemptId}`, (route) =>
    route.fulfill({
      json: {
        details: {
          title: "EcoCash payment attempt",
          reference: "REF-COMPACT",
          facts: [{ label: "State", value: "PENDING" }],
        },
        audit: null,
      },
    }),
  );
  await page.route(
    `**/api/finance/application-payment-references/ecocash-reconciliation/${attemptId}/check`,
    (route) => {
      writes.push(route.request().url());
      return route.fulfill({ json: { state: "CONFIRMED" } });
    },
  );
  await page.route("**/api/documents/uploads**", (route) => {
    if (route.request().method() !== "GET") writes.push(route.request().url());
    if (route.request().url().endsWith("/counts"))
      return route.fulfill({ json: { statuses: { PENDING: 1 }, retryAvailable: 0 } });
    return route.fulfill({
      json: {
        items: [
          {
            id: documentId,
            documentTypeCode: "TRANSCRIPT",
            originalFileName: "selected-transcript.pdf",
            ownerType: "APPLICATION",
            ownerId: randomUUID(),
            fileSizeBytes: 512,
            version: 7,
            uploadedAt: "2026-12-01T08:00:00Z",
            verificationStatus: "PENDING",
          },
        ],
        totalElements: 1,
      },
    });
  });
  await page.setContent("<h1>Academic transcript</h1>");
  const transcript = await page.pdf();
  await page.route("**/signed/selected-transcript.pdf", (route) =>
    route.fulfill({ contentType: "application/pdf", body: transcript }),
  );
  await page.route(`**/api/documents/uploads/${documentId}/download?disposition=inline`, (route) =>
    route.fulfill({
      json: {
        originalFileName: "selected-transcript.pdf",
        mimeType: "application/pdf",
        downloadUrl: "/signed/selected-transcript.pdf",
      },
    }),
  );
  await page.route(`**/api/documents/compact-records/uploaded-documents/${documentId}`, (route) =>
    route.fulfill({
      json: {
        details: {
          title: "TRANSCRIPT",
          reference: "APPLICATION",
          facts: [{ label: "Original file name", value: "selected-transcript.pdf" }],
        },
        audit: null,
        actionFacts: { "Review available": "true" },
      },
    }),
  );
  await page.route(academicPageRoute, (route) =>
    fulfillAcademicPage(route, {
      json: { academicYears: [], academicPeriods: [], programmes: [] },
    }),
  );
  await page.route("**/api/student-records/conversions/lookups/studentEnrolments?**", (route) =>
    route.fulfill({ json: { items: [], totalElements: 0 } }),
  );
  await page.route("**/api/student-records/registrations**", (route) => {
    if (route.request().method() !== "GET") writes.push(route.request().url());
    return route.fulfill({
      json: {
        items: [
          {
            id: registrationId,
            studentName: "Compact registration student",
            studentNumber: "R-REG-COMPACT",
            programmeCode: "COMPACT",
            programmePeriodNumber: 1,
            academicPeriodCode: "TEST-S1",
            registrationType: "NORMAL",
            status: "DRAFT",
            modules: [],
            totalCredits: 12,
            financialClearanceRequestSequence: 1,
            version: 4,
          },
        ],
        totalElements: 1,
        counts: { DRAFT: 1 },
      },
    });
  });
  await page.route(
    `**/api/student-records/compact-records/student-registrations/${registrationId}`,
    (route) =>
      route.fulfill({
        json: {
          details: {
            title: "Compact registration student",
            reference: "R-REG-COMPACT",
            facts: [
              { label: "Status", value: "DRAFT" },
              { label: "Finance clearance requested", value: "true" },
            ],
          },
          audit: null,
        },
      }),
  );

  await page.goto(`/operations/register-records/billing-events/${eventId}`);
  await page.getByRole("link", { name: "Approve", exact: true }).click();
  const approval = page.getByRole("dialog", { name: "Approve billing event?" });
  await expect(approval).toBeVisible();
  await approval.getByRole("button", { name: "Cancel" }).click();

  await page.goto(`/operations/register-records/ecocash-attempts/${attemptId}`);
  await page.getByRole("button", { name: "Check with EcoCash", exact: true }).click();
  const settlementCheck = page.getByRole("dialog", { name: "Check this payment with EcoCash?" });
  await expect(settlementCheck).toBeVisible();
  await settlementCheck.getByRole("button", { name: "Cancel" }).click();

  await page.goto(`/operations/register-records/uploaded-documents/${documentId}`);
  const preview = page.getByTitle("TRANSCRIPT preview", { exact: true });
  await expect(preview).toBeVisible();
  await expect(preview).toHaveAttribute("src", "/signed/selected-transcript.pdf#view=FitH");
  const information = page.getByRole("region", { name: "Record information" });
  const bounds = await information.boundingBox();
  expect((await preview.boundingBox())!.y).toBeGreaterThan(bounds!.y + bounds!.height);
  await page.getByRole("link", { name: "Review decision", exact: true }).click();
  const review = page.getByRole("region", { name: "Review uploaded document" });
  await expect(review).toContainText("selected-transcript.pdf");
  await page.goto(`/operations/register-records/student-registrations/${registrationId}`);
  await page.getByRole("link", { name: "Complete registration", exact: true }).click();
  const complete = page.getByRole("dialog", { name: "Complete student registration?" });
  await expect(complete).toBeVisible();
  await complete.getByRole("button", { name: "Cancel" }).click();
  await expect(writes).toEqual([]);
});
