// Author: Tinashe K
import { mount, flushPromises } from "@vue/test-utils";
import { expect, vi, it, afterEach } from "vitest";
import EmhareCompactRecordLink from "@emhare/portal-shell/components/domain/EmhareCompactRecordLink.vue";
import Page from "../../pages/operations/application-fee-payments.vue";
import {
  operationalContext,
  operationalStubs,
} from "../../../../tests/unit/support/operational-page";
const endpoint = "/api/finance/application-payment-references";
const attempt = {
  id: "attempt",
  reference: "PAY-1",
  attemptReference: "PAY-1/2",
  phoneEnding: "4432",
  correlator: "ABC",
  providerReference: "A",
  currency: "USD",
  amount: 20,
  status: "RECONCILIATION_REQUIRED",
  provider: "EcoCash",
  kind: "Attempt",
  createdAt: "2026-12-11T11:12:13Z",
  ecoCashAttemptId: "attempt",
};
const reference = {
  reference: "PAY-1",
  id: "fee",
  amountDue: 20,
  currencyCode: "USD",
  status: "PENDING",
  applicationId: "app",
  ratingStatus: "UNRATED",
  baseCurrencyCode: "USD",
  baseAmountDue: null,
  requiredForSubmission: true,
  workflowCleared: false,
  expiresAt: "2026-12-31T09:00:00Z",
  paidAt: null,
};
const queue = {
  items: [
    attempt,
    {
      ...attempt,
      id: "bank",
      reference: "PAY #1",
      kind: "Payment",
      provider: "Bank transfer",
      status: "CONFIRMED",
      ecoCashAttemptId: null,
      phoneEnding: null,
      paidAt: attempt.createdAt,
      receiptNumber: "RCT-01",
    },
    { ...attempt, id: "card", provider: "CBZ iVeri", status: "FAILED", ecoCashAttemptId: null },
    {
      ...attempt,
      id: "unpaid",
      provider: "Unassigned",
      status: "PENDING",
      ecoCashAttemptId: null,
      kind: "Reference",
    },
  ],
  totalElements: 31,
};
const auditPath = "/api/finance/compact-records/application-payment-references/fee?audit=true";
const audit = {
  createdAt: attempt.createdAt,
  createdBy: "operator",
  updatedBy: "operator",
  updatedAt: attempt.createdAt,
  entries: [
    {
      occurredAt: attempt.createdAt,
      actor: "operator",
      action: "Reference updated",
      changes: [{ field: "Status", previous: "PENDING", current: "PAID" }],
    },
  ],
  nextCursor: "25,1",
};
afterEach(() => vi.unstubAllGlobals());
async function render(permission = true, query: unknown = "PAY-1") {
  const { request, showError } = operationalContext();
  const confirmAction = vi.fn();
  vi.stubGlobal("useRoute", () => ({ query: { reference: query } }));
  vi.stubGlobal("useEmhareAuth", () => ({ hasPermission: () => permission }));
  vi.stubGlobal("useEmhareConfirm", () => ({ confirmAction, showError }));
  request.mockImplementation(async (path: string) =>
    path.includes("/lookup?")
      ? reference
      : path === auditPath
        ? { audit }
        : path.includes("auditCursor=")
          ? { audit: { ...audit, entries: [], nextCursor: null } }
          : path.includes("audit-actors")
            ? { operator: "Finance officer" }
            : queue,
  );
  const view = mount(Page, {
    global: {
      stubs: {
        ...operationalStubs,
        EmhareFormField: operationalStubs.UInput,
        EmhareCompactRecordLink,
        UTooltip: { template: "<slot/>" },
        NuxtLink: { props: ["to"], template: '<a :href="to"><slot/></a>' },
      },
    },
  });
  await flushPromises();
  const click = async (label: string) => {
    await view
      .findAll("button")
      .find((button) => button.text() === label)!
      .trigger("click");
    await flushPromises();
  };
  return { view, request, showError, confirmAction, click };
}
it("shows all providers and exposes server-side filters and optional columns", async () => {
  const { view, request, click, showError } = await render(true, []);
  expect(view.text()).toContain("EcoCash");
  expect(view.get('a[href="/operations/register-records/ecocash-attempts/attempt"]').text()).toBe(
    "Attempt",
  );
  expect(view.text()).toContain("Bank transfer");
  expect(view.text()).toContain("CBZ iVeri");
  expect(view.text()).toContain("RCT-01");
  expect(
    view.findAll("button").filter((button) => button.text() === "Check with EcoCash"),
  ).toHaveLength(1);
  const table = view.getComponent(operationalStubs.EmharePaginatedTable);
  expect(table.props("totalRecords")).toBe(31);
  expect(table.props("columns")).toEqual(
    expect.arrayContaining([
      expect.objectContaining({ accessorKey: "phoneEnding", hidden: true }),
      expect.objectContaining({ accessorKey: "provider" }),
      expect.objectContaining({ accessorKey: "baseAmount", hidden: true }),
    ]),
  );
  await view.get('[aria-label="Payment provider"]').setValue("ECOCASH");
  await view.get('[aria-label="Payment activity"]').setValue("RECONCILIATION");
  await flushPromises();
  expect(request.mock.calls.at(-1)![0]).toContain("filter.providerCode=ECOCASH");
  expect(request.mock.calls.at(-1)![0]).toContain("queue=RECONCILIATION");
  request
    .mockResolvedValueOnce({ state: "CONFIRMED" })
    .mockResolvedValueOnce({ items: [], totalElements: 0 });
  await click("Check with EcoCash");
  expect(request).toHaveBeenCalledWith(endpoint + "/ecocash-reconciliation/attempt/check", {
    method: "POST",
  });
  expect(view.text()).toContain("PAY-1 · confirmed");
  expect(view.text()).toContain("No matching payments");
  request.mockRejectedValueOnce(Error("offline"));
  await click("Refresh");
  expect(view.text()).toContain("offline");
  await click("Refresh");
  request.mockRejectedValueOnce(Error("lookup unavailable"));
  await click("View reference");
  expect(showError).toHaveBeenCalledWith("Application fee payments", "lookup unavailable");
});
it("only confirms matching reconciled payments after operator confirmation", async () => {
  const { view, request, confirmAction } = await render();
  expect(view.text()).toContain("Awaiting an effective exchange rate.");
  const bank = view.get("form");
  await bank.trigger("submit");
  expect(confirmAction).not.toHaveBeenCalled();
  for (const [index, value] of ["BK-001", "20", "usd", "2026-12-16T13:00"].entries())
    await bank.findAll("input")[index]!.setValue(value);
  confirmAction.mockResolvedValueOnce(false).mockResolvedValueOnce(true);
  await bank.trigger("submit");
  await flushPromises();
  expect(request.mock.calls.some(([path]) => path.endsWith("reconciled-payments"))).toBe(false);
  request.mockResolvedValueOnce({ ...reference, status: "PAID" });
  await bank.trigger("submit");
  await flushPromises();
  expect(request).toHaveBeenCalledWith(endpoint + "/reconciled-payments", {
    method: "POST",
    body: expect.objectContaining({
      applicationId: "app",
      providerCode: "BANK_TRANSFER",
      amount: 20,
      currencyCode: "USD",
      providerTransactionReference: "BK-001",
      providerEventFingerprint: "manual-bank-BK-001",
    }),
  });
  expect(view.text()).toContain("Bank payment confirmed");
});
it("allows read-only reference search without confirmation actions", async () => {
  const { view, request } = await render(false, ["invalid"]);
  expect(request).toHaveBeenCalledTimes(1);
  await view
    .findAll("button")
    .find((b) => b.text() === "PAY #1")!
    .trigger("click");
  await flushPromises();
  expect(request).toHaveBeenCalledWith(endpoint + "/lookup?reference=PAY%20%231");
  expect(view.text()).not.toContain("Check with EcoCash");
  expect(view.text()).not.toContain("Reconcile a bank payment");
});

it("shows the selected payment, fee and paged audit in the same drawer", async () => {
  const { view, request, click } = await render(true, []);
  request.mockResolvedValueOnce({
    ...reference,
    reference: "PAY #1",
    status: "PAID",
    ratingStatus: "RATED",
    baseAmountDue: 20,
    paidAt: attempt.createdAt,
    workflowCleared: true,
  });
  await click("PAY #1");
  const panel = view.get('[role="dialog"]');
  expect(panel.find("a").exists()).toBe(false);
  for (const text of [
    "PAY #1",
    "Bank transfer",
    "RCT-01",
    "USD 20.00",
    "Required for submission",
    "Workflow cleared",
    "Application ID",
    "Audit history",
    "Finance officer",
    "Reference updated",
    "PAID",
  ])
    expect(panel.text()).toContain(text);
  expect(request).toHaveBeenCalledWith(auditPath);
  await click("Older revisions");
  expect(request).toHaveBeenCalledWith(auditPath + "&auditCursor=25%2C1");
  expect(panel.text()).toContain("No revision entries");
  await click("Newer revisions");
  expect(panel.text()).toContain("Reference updated");
  await click("Close");
  await click("View reference");
  expect(view.get('[role="dialog"]').text()).toContain("4432");
  expect(view.get('[role="dialog"]').text()).not.toContain("RCT-01");
});
it("keeps a pending reference usable when audit fails, then retries without directory access", async () => {
  const { view, request, click } = await render(false, []);
  request.mockResolvedValueOnce(reference).mockRejectedValueOnce(Error("unavailable"));
  await click("View reference");
  const panel = view.get('[role="dialog"]');
  expect(panel.text()).toContain("Audit history unavailable");
  expect(panel.text()).toContain("PAY-1/2");
  expect(panel.text()).toContain("ABC");
  await click("Retry audit history");
  expect(panel.text()).toContain("Reference updated");
  expect(panel.text()).toContain("operator");
  expect(request.mock.calls.some(([path]) => path.includes("audit-actors"))).toBe(false);
});
