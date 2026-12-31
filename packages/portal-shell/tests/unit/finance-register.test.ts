// Author: Tinashe K
import { afterEach, expect, it, vi } from "vitest";
import { mount, flushPromises } from "@vue/test-utils";
import { shallowReactive } from "vue";
import { useFinanceRegister } from "../../composables/useFinanceRegister";
import Collection from "../../components/domain/finance/EmhareFinanceCollection.vue";
import FinanceSelect from "../../components/domain/finance/EmhareFinanceSelect.vue";
import RemoteSelect from "../../components/forms/EmhareRemoteSelect.vue";
afterEach(() => {
  vi.unstubAllGlobals();
  vi.useRealTimers();
  window.history.replaceState(null, "", "/");
});
it("hydrates a deep link without changing the register and ignores obsolete scopes", async () => {
  const request = vi.fn();
  vi.stubGlobal("useEmhareApi", () => ({ request }));
  window.history.replaceState(null, "", "/?recordKind=invoices&recordId=target");
  const invoices = useFinanceRegister("invoices", "invoices");
  request
    .mockResolvedValueOnce({ items: [{ id: "other" }], totalElements: 200 })
    .mockResolvedValueOnce({ items: [{ id: "target" }], totalElements: 1 });
  await invoices.refresh();
  expect(invoices.action[0]?.id).toBe("target");
  expect(invoices.items[0]?.id).toBe("other");
  expect(request.mock.calls[1]?.[0]).toContain("size=1&id=target");
  let finish!: (value: any) => void;
  request
    .mockImplementationOnce(
      () =>
        new Promise((resolve) => {
          finish = resolve;
        }),
    )
    .mockResolvedValueOnce({ items: [{ id: "target" }], totalElements: 1 });
  const stale = invoices.refresh();
  await invoices.refresh();
  finish({ items: [], totalElements: 0 });
  await stale;
  expect(invoices.items[0]?.id).toBe("target");
});
it("queries card pages, debounces text, sorts, changes sizes and recovers from errors", async () => {
  vi.useFakeTimers({ toFake: ["setTimeout", "clearTimeout"] });
  const loadPage = vi.fn().mockResolvedValue({ items: [{ id: "filtered" }], totalElements: 64 });
  const register = shallowReactive({ items: [{ id: "first" }], total: 85, loadPage });
  const wrapper = mount(Collection, {
    props: { register, fields: ["paymentNumber"] },
    slots: { default: "<div>results</div>" },
    global: {
      stubs: {
        UPagination: {
          emits: ["update:page"],
          template: "<button @click=\"$emit('update:page',2)\">Next</button>",
        },
      },
    },
  });
  await wrapper.get("button").trigger("click");
  await flushPromises();
  expect(loadPage).toHaveBeenLastCalledWith(1, 25, expect.anything());
  await wrapper.get("input").setValue("ab");
  await wrapper.get("input").setValue("paid");
  await vi.advanceTimersByTimeAsync(300);
  await flushPromises();
  expect(loadPage).toHaveBeenLastCalledWith(0, 25, expect.objectContaining({ search: "paid" }));
  await wrapper.get("select").setValue("paymentNumber");
  await flushPromises();
  await wrapper.get("button").trigger("click");
  await flushPromises();
  expect(loadPage).toHaveBeenLastCalledWith(
    0,
    25,
    expect.objectContaining({ sort: "paymentNumber", direction: "desc" }),
  );
  await wrapper.get("button").trigger("click");
  await flushPromises();
  loadPage.mockRejectedValueOnce(new Error("Offline"));
  await wrapper.get('[aria-label="Records per page"]').setValue(50);
  await flushPromises();
  expect(wrapper.text()).toContain("Unable to load");
  loadPage.mockResolvedValueOnce({ items: [], totalElements: 0 });
  await wrapper.get("input").setValue("missing");
  await vi.advanceTimersByTimeAsync(300);
  await flushPromises();
  expect(wrapper.text()).toContain("No matches");
  wrapper.unmount();
});
it.each([
  ["exchangeRates", "ZWG · USD"],
  ["catalogues", "TUITION"],
  ["invoices", "USD 12.00 outstanding"],
  ["invoiceLines", "Line 3"],
  ["applicationOptions", "TUITION · Tuition · USD 15.00"],
])("formats %s with a scoped remote choice", async (resource, label) => {
  const wrapper = mount(FinanceSelect, {
    props: { resource },
    global: { stubs: { EmhareRemoteSelect: true } },
  });
  const props = wrapper.getComponent(RemoteSelect).props();
  expect(props.params).toEqual({ lookup: true });
  expect(
    props.formatLabel!({
      sourceCurrencyCode: "ZWG",
      baseCurrencyCode: "USD",
      code: "TUITION",
      name: "Tuition",
      invoiceNumber: "INV",
      outstandingAmount: 12,
      lineNumber: 3,
      transactionCurrencyCode: "USD",
      totalTransactionAmount: 15,
    }),
  ).toContain(label);
});
it("ignores late success and error responses when an operator has changed the sort", async () => {
  let resolveFirst!: (data: unknown) => void, rejectSecond!: (error: Error) => void;
  const loadPage = vi
    .fn()
    .mockImplementationOnce(
      () =>
        new Promise((resolve) => {
          resolveFirst = resolve;
        }),
    )
    .mockImplementationOnce(
      () =>
        new Promise((resolve, reject) => {
          rejectSecond = reject;
        }),
    )
    .mockResolvedValueOnce({ items: [{ id: "current" }], totalElements: 1 });
  const register = shallowReactive({ items: [{ id: "initial" }], total: 91, loadPage });
  const wrapper = mount(Collection, {
    props: { register, fields: ["paymentNumber", "studentNumber", "status"] },
    slots: { default: '<template #default="{items}">{{items[0].id}}</template>' },
    global: { stubs: { UPagination: true } },
  });
  await wrapper.get("select").setValue("paymentNumber");
  await wrapper.get("select").setValue("studentNumber");
  await wrapper.get("select").setValue("status");
  await flushPromises();
  resolveFirst({ items: [{ id: "obsolete" }], totalElements: 2 });
  rejectSecond(Error("expired scope"));
  await flushPromises();
  expect(wrapper.text()).toContain("current");
  expect(wrapper.text()).not.toContain("obsolete");
  expect(wrapper.find('[role="alert"]').exists()).toBe(false);
  wrapper.unmount();
});
it("does not overwrite a newer action when an older deep-link query resolves", async () => {
  let finish!: (response: unknown) => void;
  const request = vi
    .fn()
    .mockResolvedValueOnce({ items: [], totalElements: 0 })
    .mockImplementationOnce(
      () =>
        new Promise((resolve) => {
          finish = resolve;
        }),
    )
    .mockResolvedValueOnce({ items: [{ id: "new" }], totalElements: 1 });
  vi.stubGlobal("useEmhareApi", () => ({ request }));
  window.history.replaceState(null, "", "/?recordKind=invoices&recordId=old");
  const register = useFinanceRegister("invoices", "invoices");
  const previous = register.refresh();
  await flushPromises();
  window.history.replaceState(null, "", "/?recordKind=invoices&recordId=new");
  await register.refresh();
  finish({ items: [{ id: "old" }], totalElements: 1 });
  await previous;
  expect(register.action[0]?.id).toBe("new");
});
