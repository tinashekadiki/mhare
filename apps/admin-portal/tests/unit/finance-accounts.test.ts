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
          },
          { ...account, id: "third", studentNumber: "R125", accountNumber: "R125", baseBalance: 0 },
        ],
        totalElements: 130,
      };
    if (path.includes("/statement")) return { account, lines: [], totalElements: 0 };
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
  expect(wrapper.text()).toContain("Official account inquiry");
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
    await wrapper.findAll("tbody button")[0]!.trigger("click");
    await wrapper.findAll("tbody button")[1]!.trigger("click");
    await flushPromises();
    complete();
    await flushPromises();
    expect(showError).not.toHaveBeenCalled();
    expect(wrapper.text()).not.toContain("stale");
    expect(wrapper.text()).toContain("Official account inquiry");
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
