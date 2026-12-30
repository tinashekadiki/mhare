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
        id,
        applicationId: id,
        reference: "EMH-PAY-001",
        amountDue: 20,
        baseCurrencyCode: "USD",
        baseAmountDue: 20,
        requiredForSubmission: true,
        expiresAt: null,
        paidAt: null,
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
        kind: "Attempt",
        provider: "EcoCash",
        status: "PENDING",
        createdAt: "2026-12-15T10:22:00Z",
        ecoCashAttemptId: id,
        phoneEnding: "4432",
      };
      let queries = 0,
        posts = 0;
      const registerRequests: URLSearchParams[] = [];
      await page.route("**/api/finance/registers/applicationPayments?*", (route) => {
        const params = new URL(route.request().url()).searchParams;
        registerRequests.push(params);
        const rows = [
          attempt,
          {
            id: "fee",
            reference: fee.reference,
            amount: 20,
            baseAmount: 20,
            currency: "USD",
            kind: posts ? "Payment" : "Reference",
            provider: posts ? "Bank transfer" : "Unassigned",
            status: posts ? "CONFIRMED" : "PENDING",
            createdAt: "2026-12-14T10:22:00Z",
          },
          {
            id: "card",
            reference: "EMH-PAY-003",
            amount: 35,
            baseAmount: 35,
            currency: "USD",
            kind: "Payment",
            provider: "CBZ iVeri",
            status: "CONFIRMED",
            providerReference: "CBZ-901",
            receiptNumber: "RCT-700",
            createdAt: "2026-12-13T10:22:00Z",
          },
          {
            id: "switch",
            reference: "EMH-PAY-004",
            amount: 20,
            currency: "USD",
            kind: "Attempt",
            provider: "ZimSwitch",
            status: "FAILED",
            createdAt: "2026-12-12T10:22:00Z",
          },
        ];
        const items = rows.filter(
          (row) =>
            row.provider.includes(params.get("filter.provider") ?? "") &&
            row.reference.includes(params.get("search") ?? ""),
        );
        return route.fulfill({ json: { items, totalElements: items.length } });
      });
      await page.route(path + "lookup?*", (r) => {
        const reference = new URL(r.request().url()).searchParams.get("reference");
        return r.fulfill({
          json:
            reference === fee.reference
              ? fee
              : {
                  ...fee,
                  reference,
                  amountDue: 35,
                  baseAmountDue: 35,
                  status: "PAID",
                  paidAt: "2026-12-13T10:22:00Z",
                  workflowCleared: true,
                },
        });
      });
      await page.route(
        "**/api/finance/compact-records/application-payment-references/*?audit=true",
        (r) =>
          r.fulfill({
            json: {
              audit: {
                createdAt: "2026-12-13T10:15:00Z",
                updatedAt: "2026-12-13T10:22:00Z",
                createdBy: id,
                updatedBy: id,
                entries: [
                  {
                    occurredAt: "2026-12-13T10:22:00Z",
                    actor: id,
                    action: "Reference recorded",
                    changes: [],
                  },
                ],
              },
            },
          }),
      );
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
      await expect(page.getByText("RCT-700")).toBeVisible({ timeout: 30000 });
      await expect(page.getByRole("cell", { name: "ZimSwitch" })).toBeVisible();
      await page.getByRole("button", { name: "EMH-PAY-003", exact: true }).click();
      const drawer = page.getByRole("dialog", { name: "Application fee reference" });
      await expect(drawer.getByText("CBZ iVeri", { exact: true })).toBeVisible();
      await expect(drawer.getByText("Unrated")).toHaveCount(0);
      await expect(drawer.getByText("CBZ-901", { exact: true })).toBeVisible();
      await expect(drawer.getByText("RCT-700", { exact: true })).toBeVisible();
      await expect(drawer.getByRole("heading", { name: "Audit history" })).toBeVisible();
      await expect(drawer.getByText("Reference recorded")).toBeVisible();
      await expect(drawer.getByRole("link")).toHaveCount(0);
      await drawer.getByText("Close", { exact: true }).last().click();
      await expect(drawer).toHaveCount(0);
      await page.getByRole("button", { name: "Columns", exact: true }).click();
      await page.getByRole("checkbox", { name: "Mobile ending" }).check();
      await page.keyboard.press("Escape");
      await expect(page.getByRole("cell", { name: "4432" })).toBeVisible();
      await page.getByRole("button", { name: "Sort by Amount", exact: true }).click();
      await expect.poll(() => registerRequests.at(-1)?.get("sort")).toBe("amount");
      await page.getByRole("button", { name: "Filter Provider", exact: true }).click();
      await page.getByRole("searchbox", { name: "Filter Provider", exact: true }).fill("EcoCash");
      await expect(page.getByText("RCT-700")).toHaveCount(0);
      await expect(page.getByRole("cell", { name: "4432" })).toBeVisible();
      await page.getByRole("button", { name: "Clear filter for Provider", exact: true }).click();
      if (canConfirm) {
        await page.getByRole("button", { name: "Check with EcoCash" }).click();
        await expect(page.getByRole("status").filter({ hasText: "EMH-PAY-002" })).toBeVisible();
      } else {
        await expect(page.getByRole("button", { name: "Check with EcoCash" })).toHaveCount(0);
      }
      await page.getByLabel("Search payments").fill(fee.reference);
      await expect(page.getByText("RCT-700")).toHaveCount(0);
      await expect.poll(() => registerRequests.at(-1)?.get("search")).toBe(fee.reference);
      await page.getByRole("button", { name: fee.reference, exact: true }).click();
      await expect(drawer.getByRole("heading", { name: fee.reference })).toBeVisible();
      await expect(drawer.getByText("pending", { exact: true })).toBeVisible();
      if (canConfirm) {
        await page.getByLabel("Bank transaction reference").fill("ST-890");
        await page.getByLabel("Statement currency").fill("USD");
        await page.getByLabel("Bank payment date and time (local)").fill("2026-01-11T12:30");
        await page.getByLabel("Amount received").fill("19");
        await expect(page.getByRole("button", { name: "Confirm bank payment" })).toBeDisabled();
        await page.getByLabel("Amount received").fill("20");
        await page.getByRole("button", { name: "Confirm bank payment" }).click();
        await page.getByRole("button", { name: "Confirm payment", exact: true }).click();
        await expect(drawer.getByText("paid", { exact: true })).toBeVisible();
        await expect(drawer.getByText("Bank transfer", { exact: true })).toBeVisible();
        await expect(drawer.getByText("Reference recorded")).toBeVisible();
        expect([posts, queries]).toEqual([1, 1]);
      } else {
        await expect(page.getByRole("button", { name: "Confirm bank payment" })).toHaveCount(0);
        await expect(page.getByRole("button", { name: "Check with EcoCash" })).toHaveCount(0);
        expect([posts, queries]).toEqual([0, 0]);
      }
    },
  );
}

test("verifies a bank payment from the application and refreshes the Admissions gate", async ({
  page,
}) => {
  const userId = "10000000-0000-4000-8000-000000000001";
  const applicationId = "20000000-0000-4000-8000-000000000002";
  const fee = {
    id: "30000000-0000-4000-8000-000000000003",
    applicationId,
    reference: "EMH-PAY-012",
    currencyCode: "USD",
    amountDue: 20,
    status: "PENDING",
    ratingStatus: "RATED",
    workflowCleared: false,
  };
  await installStaffSession(page, userId, "accounts@example.test");
  await page.route("**/api/core/me", (route) =>
    route.fulfill({
      json: {
        user: {
          id: userId,
          keycloakUserId: userId,
          username: "accounts",
          displayName: "Accounts",
          status: "ACTIVE",
        },
        realmRoles: [],
        roleAssignments: [],
        operationalAccess: true,
        effectivePermissionCodes: [
          "ADMISSIONS_CASE_READ",
          "FINANCE_APPLICATION_PAYMENT_READ",
          "FINANCE_APPLICATION_PAYMENT_CONFIRM",
        ],
      },
    }),
  );
  await page.route(academicPageRoute, (route) =>
    fulfillAcademicPage(route, { json: { academicYears: [], academicPeriods: [], intakes: [] } }),
  );
  let posts = 0;
  await page.route("**/api/admissions/work-items/" + applicationId, (route) =>
    route.fulfill({
      json: {
        workspace: {
          application: {
            id: applicationId,
            applicationNumber: "APP-12",
            applicantName: "Ada Example",
            applicationTypeName: "Undergraduate",
            intakeCode: "AUG-2027",
            status: "SUBMITTED",
            paymentRequired: true,
            paymentClearanceStatus: fee.status,
            payment: { ...fee, financePaymentReferenceId: fee.id },
            programmeChoices: [],
          },
          profile: {
            firstName: "Ada",
            lastName: "Example",
            applicantNumber: "AP-12",
            applicantCategoryCode: "LOCAL",
            completenessPercentage: 100,
          },
          sections: [],
          qualifications: [],
          nextOfKin: [],
          referees: [],
          employmentHistory: [],
          missingRequirements: [],
          documents: {
            requirements: [],
            pendingRequirementCodes: [],
            missingRequirementCodes: [],
            rejectedRequirementCodes: [],
          },
          workflowProgress: { currentStageCode: "VERIFICATION", stages: [] },
        },
        availableActions: [],
        blockers: fee.workflowCleared ? [] : ["Waiting for Finance"],
        auditHistory: [],
        documentVersions: [],
        publications: [],
      },
    }),
  );
  const finance = "**/api/finance/application-payment-references/";
  await page.route(finance + "lookup?reference=" + fee.reference, (route) =>
    route.fulfill({ json: fee }),
  );
  await page.route(finance + "ecocash-reconciliation?**", (route) => {
    expect(new URL(route.request().url()).searchParams.get("filter.reference")).toBe(fee.reference);
    return route.fulfill({
      json: {
        items: [
          {
            id: "original",
            reference: fee.reference + "/1",
            phoneEnding: "2745",
            state: "PENDING",
          },
        ],
        totalElements: 1,
      },
    });
  });
  await page.route(finance + "ecocash-reconciliation/original/check", (route) => {
    expect(route.request().method()).toBe("POST");
    return route.fulfill({ json: { state: "FAILED" } });
  });
  await page.route("**/api/documents/uploads?**", (route) => {
    expect(new URL(route.request().url()).searchParams.get("ownerId")).toBe(fee.id);
    return route.fulfill({
      json: {
        items: [{ id: "proof", originalFileName: "deposit.png", verificationStatus: "PENDING" }],
        totalElements: 1,
      },
    });
  });
  await page.route("**/api/documents/uploads/proof/download?**", (route) =>
    route.fulfill({
      json: {
        originalFileName: "deposit.png",
        mimeType: "image/png",
        downloadUrl: "/images/brand/emhare-emblem-blue.png",
      },
    }),
  );
  await page.route(finance + "reconciled-payments", (route) => {
    expect(route.request().postDataJSON()).toMatchObject({
      applicationId,
      providerCode: "BANK_TRANSFER",
      providerTransactionReference: "ST-90",
      amount: 20,
      currencyCode: "USD",
    });
    posts++;
    fee.status = "PAID";
    fee.workflowCleared = true;
    return route.fulfill({ json: fee });
  });
  const expectOneApplicationNumber = async () => {
    await expect(page.getByText(/APP-12/)).toHaveCount(1);
    await expect(page.getByText(/AP-12|EMH-PAY-012/)).toHaveCount(0);
  };
  // The isolated case run can compile the entire staff shell on first navigation.
  test.setTimeout(90000);
  const path = "/operations/admissions/" + applicationId;
  await page.goto(path);
  await expect(page.getByText("Payment pending", { exact: true })).toBeVisible({ timeout: 60000 });
  await expectOneApplicationNumber();
  await page.getByRole("button", { name: "Verify payment" }).click();
  await expect(page.getByRole("img", { name: "Proof of payment preview" })).toBeVisible();
  await expectOneApplicationNumber();
  await page.getByRole("button", { name: "Check with EcoCash" }).click();
  await expect(page.getByText("EcoCash · failed")).toBeVisible();
  await expect(page.getByRole("button", { name: "Check with EcoCash" })).toHaveCount(0);
  await page.getByLabel("Bank transaction reference").fill("ST-90");
  await page.getByLabel("Statement currency").fill("USD");
  await page.getByLabel("Bank payment date and time (local)").fill("2026-12-11T13:00");
  await page.getByLabel("Amount received").fill("20");
  await page.getByRole("button", { name: "Confirm bank payment" }).click();
  await expectOneApplicationNumber();
  await page.getByRole("button", { name: "Cancel", exact: true }).click();
  expect(posts).toBe(0);
  await page.getByRole("button", { name: "Confirm bank payment" }).click();
  await page.getByRole("button", { name: "Confirm payment", exact: true }).click();
  await expect(page.getByText("Payment cleared", { exact: true })).toBeVisible();
  await expect(page.getByRole("button", { name: "Verify payment" })).toHaveCount(0);
  await expect(page.getByText("Waiting for Finance")).toHaveCount(0);
  await expectOneApplicationNumber();
  await expect(page).toHaveURL(new RegExp(path + "$"));
  expect(posts).toBe(1);
});

test("paid elsewhere keeps the wallet history without another payment prompt", async ({ page }) => {
  const id = "10000000-0000-4000-8000-000000000001";
  await installStaffSession(page, id, "accounts@example.test");
  await page.route("**/api/core/me", (route) =>
    route.fulfill({
      json: {
        user: { id, displayName: "Accounts", status: "ACTIVE" },
        operationalAccess: true,
        roleAssignments: [],
        realmRoles: [],
        effectivePermissionCodes: [
          "FINANCE_APPLICATION_PAYMENT_READ",
          "FINANCE_APPLICATION_PAYMENT_CONFIRM",
        ],
      },
    }),
  );
  await page.route(academicPageRoute, (route) =>
    fulfillAcademicPage(route, { json: { academicYears: [], academicPeriods: [], intakes: [] } }),
  );
  const fee = {
    reference: "A2600999",
    currency: "USD",
    amount: 100,
    feeStatus: "PAID",
    createdAt: "2026-12-29T21:50:00Z",
  };
  await page.route("**/api/finance/registers/applicationPayments?*", (route) =>
    route.fulfill({
      json: {
        items: [
          {
            ...fee,
            id: "wallet",
            kind: "Attempt",
            provider: "EcoCash",
            status: "PAID_ELSEWHERE",
            ecoCashAttemptId: null,
          },
          {
            ...fee,
            id: "bank",
            kind: "Payment",
            provider: "Bank transfer",
            status: "CONFIRMED",
            receiptNumber: "RCT-901",
          },
        ],
        totalElements: 2,
      },
    }),
  );
  await page.goto("/operations/application-fee-payments");
  const wallet = page.getByRole("row").filter({ hasText: "EcoCash" });
  await expect(wallet).toContainText(/paid elsewhere/i);
  await expect(wallet.getByRole("button", { name: "Check with EcoCash" })).toHaveCount(0);
  await expect(page.getByRole("row").filter({ hasText: "Bank transfer" })).toContainText("RCT-901");
});
