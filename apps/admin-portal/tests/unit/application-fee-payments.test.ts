// Author: Tinashe K
import { mount, flushPromises } from "@vue/test-utils";
import { expect, vi, it, afterEach } from "vitest";
import Page from "../../pages/operations/application-fee-payments.vue";
import {
  operationalContext,
  operationalStubs,
} from "../../../../tests/unit/support/operational-page";
const endpoint = "/api/finance/application-payment-references";
const attempt = {
  id: "attempt",
  reference: "PAY-1",
  phoneEnding: "4432",
  correlator: "ABC",
  providerReference: "A",
  currency: "USD",
  amount: 20,
  state: "IN_PROGRESS",
};
const reference = {
  reference: "PAY-1",
  id: "fee",
  amountDue: 20,
  currencyCode: "USD",
  status: "PENDING",
  applicationId: "app",
  ratingStatus: "UNRATED",
};
const queue = { items: [attempt], totalElements: 31 };
afterEach(() => vi.unstubAllGlobals());
async function render(permission = true, query: unknown = "PAY-1") {
  const { request, showError } = operationalContext();
  const confirmAction = vi.fn();
  vi.stubGlobal("useRoute", () => ({ query: { reference: query } }));
  vi.stubGlobal("useEmhareAuth", () => ({ hasPermission: () => permission }));
  vi.stubGlobal("useEmhareConfirm", () => ({ confirmAction, showError }));
  request.mockImplementation(async (path: string) =>
    path.includes("/lookup?") ? reference : queue,
  );
  const view = mount(Page, {
    global: {
      stubs: {
        ...operationalStubs,
        EmhareFormField: operationalStubs.UInput,
        EmhareCompactRecordLink: { template: "<span><slot/></span>" },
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
it("asks the server to search across all pending mobile attempts and refreshes a checked payment", async () => {
  const { view, request, click, showError } = await render();
  expect(view.text()).toContain("mobile ending 4432");
  expect(view.text()).toContain("in progress");
  const table = view.getComponent(operationalStubs.EmharePaginatedTable);
  expect(table.props("totalRecords")).toBe(31);
  await table.props("loadPage")(1, 25, {
    search: "ABC",
    sort: "amount",
    direction: "desc",
    "filter.state": "progress",
  });
  expect(request).toHaveBeenLastCalledWith(
    endpoint +
      "/ecocash-reconciliation?page=1&size=25&search=ABC&sort=amount&direction=desc&filter.state=progress",
  );
  request
    .mockResolvedValueOnce({ state: "CONFIRMED" })
    .mockResolvedValueOnce({ items: [], totalElements: 0 });
  await click("Check with EcoCash");
  expect(request).toHaveBeenCalledWith(endpoint + "/ecocash-reconciliation/attempt/check", {
    method: "POST",
  });
  expect(view.text()).toContain("PAY-1 · confirmed");
  expect(view.text()).toContain("No pending attempts");
  request.mockRejectedValueOnce(Error("offline"));
  await click("Refresh");
  expect(showError).toHaveBeenCalledWith("Application fee payments", "offline");
});
it("only confirms matching reconciled payments after operator confirmation", async () => {
  const { view, request, confirmAction } = await render();
  expect(view.text()).toContain("Awaiting an effective exchange rate.");
  const bank = view.findAll("form")[1]!;
  await bank.trigger("submit");
  expect(confirmAction).not.toHaveBeenCalled();
  for (const [index, value] of ["BK-001", "20", "usd", "2026-12-16T13:00"].entries())
    await bank.findAll("input")[index]!.setValue(value);
  confirmAction.mockResolvedValueOnce(false).mockResolvedValueOnce(true);
  await bank.trigger("submit");
  await flushPromises();
  expect(request).toHaveBeenCalledTimes(2);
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
  await view.get("input").setValue("PAY #1");
  await view.get("form").trigger("submit");
  await flushPromises();
  expect(request).toHaveBeenCalledWith(endpoint + "/lookup?reference=PAY%20%231");
  expect(view.text()).not.toContain("Check with EcoCash");
  expect(view.text()).not.toContain("Reconcile a bank payment");
});
