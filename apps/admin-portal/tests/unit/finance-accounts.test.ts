// Author: Tinashe K
import { flushPromises, mount } from "@vue/test-utils";
import { afterEach, expect, it, vi } from "vitest";
import FinanceAccounts from "../../pages/operations/finance-accounts.vue";
import {
  operationalContext,
  operationalStubs,
  interactiveTableStubs,
  clickButton,
} from "../../../../tests/unit/support/operational-page";
const base = "/api/finance/collections/";
const account = {
  id: "account",
  accountNumber: "R123",
  studentNumber: "R123",
  primaryEmail: "student@example.org",
  baseBalance: 62,
  status: "ACTIVE",
};
afterEach(() => {
  vi.unstubAllGlobals();
  vi.useRealTimers();
});
async function render() {
  const context = operationalContext();
  const bindWorkflow = vi.fn();
  const query: { recordId?: string } = {};
  vi.stubGlobal("useCompactRegisterAction", () => ({ bindWorkflow }));
  vi.stubGlobal("useRoute", () => ({ query }));
  context.request.mockImplementation(async (path: string) => {
    if (path === base + "accounts/totals")
      return { active: 130, debtors: 40, credits: 10, credit: 100, debit: 10000 };
    if (path.startsWith(base + "registers/studentFinanceAccounts?"))
      return {
        items: [
          account,
          {
            ...account,
            id: "second",
            studentNumber: "R124",
            accountNumber: "ACC-124",
            baseBalance: -1,
            status: "ON_HOLD",
          },
          { ...account, id: "third", studentNumber: "R125", accountNumber: "R125", baseBalance: 0 },
        ],
        totalElements: 130,
      };
    if (path.includes("/statement"))
      return {
        account,
        latestClearance: {
          cleared: false,
          reason: "Balance exceeds threshold",
          outstandingBaseAmount: 93,
          maximumOutstandingBaseAmount: 15,
          evaluatedAt: "2026-08-01T09:00:00Z",
        },
        lines: ["INVOICE", "PAYMENT", "CREDIT_NOTE", "PAYMENT_REVERSAL"].map((lineType, index) => ({
          lineType,
          reference: "REF-" + index,
          description: "Entry " + index,
          occurredAt: "2026-08-03T09:00:00Z",
          transactionCurrencyCode: "ZWG",
          transactionDebit: index ? 0 : 200,
          transactionCredit: index ? 100 : 0,
          baseDebit: index ? 0 : 10,
          baseCredit: index ? 5 : 0,
          runningBaseBalance: 5,
        })),
        totalElements: 4,
      };
    throw new Error(path);
  });
  const wrapper = mount(FinanceAccounts, {
    global: { stubs: { ...operationalStubs, ...interactiveTableStubs } },
  });
  await flushPromises();
  return { ...context, wrapper, bindWorkflow, query };
}
it("shows full totals and queries subsequent pages, search and account statements independently", async () => {
  vi.useFakeTimers({ toFake: ["setTimeout", "clearTimeout"] });
  const { wrapper, request } = await render();
  expect(wrapper.text()).toContain("130");
  expect(wrapper.text()).toContain("10,000");
  await clickButton(wrapper, "Next");
  expect(request).toHaveBeenCalledWith(base + "registers/studentFinanceAccounts?page=1&size=25");
  await wrapper.get("input[type=search]").setValue(" R12 ");
  await vi.advanceTimersByTimeAsync(300);
  await flushPromises();
  expect(request).toHaveBeenCalledWith(
    base + "registers/studentFinanceAccounts?page=0&size=25&search=R12",
  );
  await wrapper.get("tbody button").trigger("click");
  await flushPromises();
  expect(wrapper.text()).toContain("USD balance");
  expect(wrapper.text()).toContain("Balance exceeds threshold");
  expect(wrapper.text()).toContain("93.00");
  expect(wrapper.text()).toContain("15.00");
  await clickButton(wrapper, "Refresh");
  expect(request.mock.calls.filter(([path]) => path.endsWith("/statement"))).toHaveLength(2);
  wrapper.unmount();
});
it("reports unavailable balances and accounts independently", async () => {
  const { wrapper, request, showError } = await render();
  request.mockRejectedValue(new Error("offline"));
  await wrapper.get("tbody button").trigger("click");
  await flushPromises();
  expect(showError).toHaveBeenCalledWith(
    "Student account statement could not be loaded",
    "offline",
  );
  await clickButton(wrapper, "Refresh");
  expect(showError).toHaveBeenCalledWith("Student account register could not be loaded", "offline");
  wrapper.unmount();
});

it("links to a statement outside the page and distinguishes credit, debit and settled balances", async () => {
  const { wrapper, request, bindWorkflow, query } = await render();
  expect(wrapper.text()).toContain("ACC-124");
  expect(wrapper.text()).toContain("Credit");
  expect(wrapper.text()).toContain("Due");
  expect(wrapper.text()).toContain("Settled");
  const [, records, actions] = bindWorkflow.mock.calls[0]!;
  expect(records()).toEqual([]);
  query.recordId = "off-page";
  expect(records()).toEqual([{ id: "off-page" }]);
  await actions.statement(records()[0]);
  expect(request).toHaveBeenCalledWith(base + "accounts/off-page/statement");
  wrapper.unmount();
});
it.each([true, false])(
  "ignores obsolete statement responses after another student is selected (error=%s)",
  async (rejected) => {
    const { wrapper, request, showError } = await render();
    let complete = () => {};
    request.mockImplementationOnce(
      () =>
        new Promise((resolve, reject) => {
          complete = () =>
            rejected
              ? reject(new Error("stale"))
              : resolve({ account: { ...account, studentNumber: "stale" }, lines: [] });
        }),
    );
    await wrapper.findAll("tbody tr td:first-child button")[0]!.trigger("click");
    await wrapper.findAll("tbody tr td:first-child button")[1]!.trigger("click");
    await flushPromises();
    complete();
    await flushPromises();
    expect(showError).not.toHaveBeenCalled();
    expect(wrapper.text()).not.toContain("stale");
    expect(wrapper.text()).toContain("USD balance");
    wrapper.unmount();
  },
);

it("requests the selected statement page with server filtering and sorting", async () => {
  const { wrapper, request } = await render();
  await wrapper.get("tbody button").trigger("click");
  await flushPromises();
  await (wrapper.vm as any).statementPage(1, 25, {
    "filter.reference": "CR",
    sort: "reference",
    direction: "desc",
  });
  expect(request).toHaveBeenCalledWith(
    base +
      "accounts/account/statement?filter.reference=CR&sort=reference&direction=desc&page=1&size=25",
  );
});

it("uses the standard register and opens statements without replacing account search", async () => {
  const { wrapper, request } = await render();
  expect(wrapper.get("h1").text()).toBe("Student accounts");
  expect(wrapper.text()).not.toContain("Select a student account");
  expect(wrapper.findAll("table")).toHaveLength(1);
  for (const name of ["Student number", "Email", "Status", "USD balance"]) {
    expect(wrapper.find('[aria-label="Sort by ' + name + '"]').exists()).toBe(true);
    expect(wrapper.find('[aria-label="Filter ' + name + '"]').exists()).toBe(true);
  }
  expect(wrapper.text()).toContain("On hold");
  await wrapper.get('[aria-label="View statement"]').trigger("click");
  await flushPromises();
  const panel = wrapper.get('[role="dialog"]');
  expect(panel.text()).toContain("Student statement");
  expect(panel.text()).not.toContain("R123 · R123");
  expect(panel.text()).toContain("Payment reversal");
  expect(panel.text()).toContain("REF-3");
  expect(panel.text()).toContain("200.00");
  await clickButton(wrapper, "Close");
  expect(wrapper.find('[role="dialog"]').exists()).toBe(false);
  await clickButton(wrapper, "Refresh");
  expect(request.mock.calls.filter(([path]) => path.endsWith("/statement"))).toHaveLength(1);
  wrapper.unmount();
});

it("keeps USD balances visible without duplicating transactions and retains foreign amounts", async () => {
  const { wrapper, request } = await render();
  await clickButton(wrapper, "R123");
  const panel = wrapper.get('[role="dialog"]');
  expect(panel.findAll("th")).toHaveLength(6);
  expect(panel.text()).toContain("ZWG");
  expect(panel.text()).toContain("200.00");
  request.mockResolvedValueOnce({
    account: { ...account, accountNumber: "LEGACY", baseBalance: -10 },
    lines: [],
    totalElements: 0,
  });
  await clickButton(wrapper, "Refresh statement");
  expect(panel.text()).toContain("LEGACY");
  expect(panel.text()).toContain("Student credit");
  expect(panel.text()).toContain("No posted account entries");
  request.mockResolvedValueOnce({
    account: { ...account, baseBalance: 0 },
    lines: [],
    totalElements: 0,
  });
  await clickButton(wrapper, "Refresh statement");
  expect(panel.text()).toContain("Settled");
  wrapper.unmount();
});

it("shows clearance history separately from the current balance and omits an unavailable limit", async () => {
  const { wrapper, request } = await render();
  request.mockResolvedValueOnce({
    account,
    lines: [],
    totalElements: 0,
    latestClearance: {
      cleared: true,
      reason: "Previously within the limit",
      outstandingBaseAmount: 0,
      maximumOutstandingBaseAmount: null,
      evaluatedAt: "2026-08-01T09:00:00Z",
    },
  });
  await (wrapper.vm as any).selectAccount(account.id);
  const history = wrapper.get('[aria-label="Latest registration clearance"]');
  expect(history.text()).toContain("Cleared");
  expect(history.text()).not.toContain("Limit");
  expect(wrapper.text()).toContain("62.00");
  wrapper.unmount();
});
