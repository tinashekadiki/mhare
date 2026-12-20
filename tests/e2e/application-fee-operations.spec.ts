import { academicPageRoute, fulfillAcademicPage } from "./academic-page-route";
// Author: Tinashe K
import { expect, test } from "@playwright/test";
import { installStaffSession } from "./support/staff-session-fixture";

for (const canConfirm of [false, true]) {
  test(
    "application fee " +
      (canConfirm
        ? "checker reconciles a bank entry and checks an existing EcoCash attempt"
        : "reader can inspect references and cannot post payments"),
    async ({ page }) => {
      const id = "10000000-0000-4000-8000-000000000001";
      await installStaffSession(page, id, "accounts@example.test");
      await page.route("**/api/core/me", (route) =>
        route.fulfill({
          json: {
            user: {
              id,
              keycloakUserId: id,
              username: "accounts",
              email: "accounts@example.test",
              displayName: "Accounts",
              status: "ACTIVE",
            },
            realmRoles: [],
            roleAssignments: [],
            effectivePermissionCodes: canConfirm
              ? ["FINANCE_APPLICATION_PAYMENT_READ", "FINANCE_APPLICATION_PAYMENT_CONFIRM"]
              : ["FINANCE_APPLICATION_PAYMENT_READ"],
            operationalAccess: true,
          },
        }),
      );
      await page.route(academicPageRoute, (route) =>
        fulfillAcademicPage(route, {
          json: { academicYears: [], academicPeriods: [], intakes: [] },
        }),
      );
      const path = "**/api/finance/application-payment-references/";
      const fee = {
        applicationId: id,
        reference: "EMH-PAY-001",
        amountDue: 20,
        currencyCode: "USD",
        status: "PENDING",
        ratingStatus: "RATED",
        workflowCleared: false,
      };
      const attempt = {
        id,
        reference: "EMH-PAY-002",
        amount: 12,
        currency: "USD",
        correlator: "original-attempt",
        providerReference: null,
        state: "PENDING",
        phoneEnding: "4432",
      };
      let queries = 0,
        posts = 0;
      await page.route(path + "ecocash-reconciliation?*", (r) =>
        r.fulfill({ json: { items: [attempt], totalElements: 1 } }),
      );
      await page.route(path + "lookup?*", (r) => r.fulfill({ json: fee }));
      await page.route(path + "ecocash-reconciliation/*/check", (r) => {
        queries++;
        return r.fulfill({ json: { state: "PENDING" } });
      });
      await page.route(path + "reconciled-payments", (r) => {
        expect(r.request().postDataJSON()).toMatchObject({
          applicationId: id,
          amount: 20,
          currencyCode: "USD",
          providerCode: "BANK_TRANSFER",
          providerTransactionReference: "ST-890",
          providerEventFingerprint: "manual-bank-ST-890",
        });
        posts++;
        return r.fulfill({ json: { ...fee, status: "PAID", workflowCleared: true } });
      });
      await page.goto("/operations/application-fee-payments");
      await expect(page.getByText(/mobile ending 4432/)).toBeVisible({ timeout: 30000 });
      await page.getByPlaceholder("EMH-PAY-…").fill(fee.reference);
      await page.getByRole("button", { name: "Find reference" }).click();
      await expect(page.getByText(/EMH-PAY-001 · USD 20 · PENDING/)).toBeVisible();
      if (canConfirm) {
        await page.getByRole("button", { name: "Check with EcoCash" }).click();
        await expect(page.getByRole("status").filter({ hasText: "EMH-PAY-002" })).toBeVisible();
        await page.getByLabel("Bank transaction reference").fill("ST-890");
        await page.getByLabel("Statement currency").fill("USD");
        await page.getByLabel("Bank payment date and time (local)").fill("2026-01-11T12:30");
        await page.getByLabel("Amount received").fill("19");
        await expect(page.getByRole("button", { name: "Confirm bank payment" })).toBeDisabled();
        await page.getByLabel("Amount received").fill("20");
        await page.getByRole("button", { name: "Confirm bank payment" }).click();
        await page.getByRole("button", { name: "Confirm payment", exact: true }).click();
        await expect(page.getByText(/EMH-PAY-001 · USD 20 · PAID/)).toBeVisible();
        expect([posts, queries]).toEqual([1, 1]);
      } else {
        await expect(page.getByRole("button", { name: "Confirm bank payment" })).toHaveCount(0);
        await expect(page.getByRole("button", { name: "Check with EcoCash" })).toHaveCount(0);
        expect([posts, queries]).toEqual([0, 0]);
      }
    },
  );
}
