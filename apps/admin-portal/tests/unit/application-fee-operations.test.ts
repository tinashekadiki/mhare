// Author: Tinashe K
import { mount, flushPromises } from "@vue/test-utils";
import { computed, onMounted, reactive, ref } from "vue";
import { it, expect, vi, beforeEach } from "vitest";
import {
  operationalStubs,
  interactiveTableStubs,
} from "../../../../tests/unit/support/operational-page";
import FeeOperations from "../../pages/operations/application-fee-payments.vue";
const request = vi.fn(),
  confirmAction = vi.fn(),
  showError = vi.fn();
let checker = false;
Object.assign(globalThis, { computed, onMounted, reactive, ref });
vi.stubGlobal("definePageMeta", () => {});
vi.stubGlobal("useEmhareAuth", () => ({ hasPermission: () => checker }));
vi.stubGlobal("useEmhareApi", () => ({ request, errorMessage: String }));
vi.stubGlobal("useEmhareConfirm", () => ({ confirmAction, showError }));
const input = {
  props: ["modelValue", "label", "type"],
  emits: ["update:modelValue"],
  template: `<input :type="type" :aria-label="label" :value="modelValue" @input="$emit('update:modelValue',$event.target.value)">`,
};
const global = {
  stubs: {
    ...operationalStubs,
    ...interactiveTableStubs,
    UTooltip: { template: "<slot/>" },
    UButton: {
      props: ["label", "type", "disabled"],
      template: '<button :disabled="disabled" :type="type">{{label}}</button>',
    },
    EmhareFormField: input,
    UInput: input,
    UFormField: { template: "<label><slot/></label>" },
  },
};
const fee = {
  id: "fee",
  applicationId: "case",
  reference: "PF-1",
  currencyCode: "USD",
  amountDue: 10,
  status: "PENDING",
  ratingStatus: "RATED",
  workflowCleared: false,
};
const attempt = {
  id: "attempt",
  reference: "PF-1",
  currency: "USD",
  amount: 10,
  phoneEnding: "4321",
  providerReference: "EC-1",
  correlator: "original",
  status: "PENDING",
  provider: "EcoCash",
  kind: "Attempt",
  ecoCashAttemptId: "attempt",
  createdAt: "2026-12-01T11:02:00Z",
};
beforeEach(() => {
  vi.stubGlobal("useRoute", () => ({ query: {} }));
  vi.stubGlobal("useCompactRegisterAction", () => ({ bind: vi.fn(), bindWorkflow: vi.fn() }));
  checker = false;
  vi.resetAllMocks();
});
it("allows a read-only operator to inspect a reference, change pages and refresh the queue", async () => {
  request.mockResolvedValueOnce({
    items: Array.from({ length: 25 }, (_, i) => ({ ...attempt, id: String(i) })),
    totalElements: 26,
  });
  const view = mount(FeeOperations, { global });
  await flushPromises();
  expect(view.text()).not.toContain("Check with EcoCash");
  const button = (label: string) => view.findAll("button").find((b) => b.text() === label)!;
  request.mockResolvedValueOnce({
    items: [{ ...attempt, reference: "PF-2" }],
    totalElements: 26,
  });
  await button("Next").trigger("click");
  await flushPromises();
  expect(view.text()).toContain("PF-2");
  expect(request).toHaveBeenLastCalledWith(
    "/api/finance/registers/applicationPayments?page=1&size=25",
    expect.objectContaining({ signal: expect.anything() }),
  );
  request.mockResolvedValueOnce({ items: [attempt], totalElements: 26 });
  await button("Previous").trigger("click");
  await flushPromises();
  expect(view.text()).toContain("EcoCash");
  request.mockResolvedValueOnce({ ...fee, ratingStatus: "UNRATED" });
  await view.get("tbody button").trigger("click");
  await flushPromises();
  expect(view.text()).toContain("effective exchange rate");
  expect(view.findAll("form")).toHaveLength(0);
  await button("Close").trigger("click");
  request.mockRejectedValueOnce(Error("unavailable"));
  await button("Refresh").trigger("click");
  await flushPromises();
  expect(view.text()).toContain("unavailable");
});
it("requires matching statement evidence, respects cancellation and posts the original reference once", async () => {
  checker = true;
  request.mockResolvedValueOnce({ items: [attempt], totalElements: 1 });
  const view = mount(FeeOperations, { global });
  await flushPromises();
  request.mockResolvedValueOnce(fee);
  await view.get("tbody button").trigger("click");
  await flushPromises();
  const form = view.get("form");
  const confirm = () => form.trigger("submit");
  await confirm();
  expect(confirmAction).not.toHaveBeenCalled();
  await form.get('[aria-label="Bank transaction reference"]').setValue("BANK-9");
  await form.get('[aria-label="Amount received"]').setValue("10");
  await form.get('[aria-label="Statement currency"]').setValue("zwg");
  await form.get('[type="datetime-local"]').setValue("2026-12-01T15:00");
  await confirm();
  expect(confirmAction).not.toHaveBeenCalled();
  await form.get('[aria-label="Statement currency"]').setValue("usd");
  confirmAction.mockResolvedValueOnce(false);
  await confirm();
  await flushPromises();
  expect(request.mock.calls.some(([path]) => path.endsWith("reconciled-payments"))).toBe(false);
  confirmAction.mockResolvedValueOnce(true);
  request
    .mockResolvedValueOnce({ ...fee, status: "PAID", workflowCleared: true })
    .mockResolvedValueOnce({ items: [attempt], totalElements: 1 });
  await confirm();
  await flushPromises();
  expect(request).toHaveBeenCalledWith(
    "/api/finance/application-payment-references/reconciled-payments",
    {
      method: "POST",
      body: expect.objectContaining({
        amount: 10,
        applicationId: "case",
        currencyCode: "USD",
        providerTransactionReference: "BANK-9",
      }),
    },
  );
  expect(view.text()).toContain("Bank payment confirmed");
  await view
    .findAll("button")
    .find((b) => b.text() === "Close")!
    .trigger("click");
  request
    .mockResolvedValueOnce({ state: "RECONCILIATION_REQUIRED" })
    .mockResolvedValueOnce({ items: [], totalElements: 0 });
  await view
    .findAll("button")
    .find((b) => b.text() === "Check with EcoCash")!
    .trigger("click");
  await flushPromises();
  expect(view.text()).toContain("PF-1 · reconciliation required");
});

it("opens the selected reference for bank reconciliation without submitting any payment", async () => {
  checker = true;
  vi.stubGlobal("useRoute", () => ({ query: { reference: fee.reference } }));
  request
    .mockResolvedValueOnce({ items: [], totalElements: 0 })
    .mockResolvedValueOnce(fee)
    .mockResolvedValueOnce({ audit: null })
    .mockRejectedValueOnce(Error("offline"));
  const view = mount(FeeOperations, { global });
  await flushPromises();
  expect(view.text()).toContain("Reconcile a bank payment");
  expect(view.text()).toContain("Payment activity unavailable");
  request.mockResolvedValueOnce({
    items: [{ ...attempt, reference: "PF-10", correlator: "unrelated" }, attempt],
    totalElements: 2,
  });
  await view
    .findAll("button")
    .find((button) => button.text() === "Retry payment activity")!
    .trigger("click");
  await flushPromises();
  expect(view.text()).toContain("original");
  expect(view.text()).not.toContain("unrelated");
  expect(request).toHaveBeenCalledWith(
    "/api/finance/application-payment-references/lookup?reference=PF-1",
  );
  expect(confirmAction).not.toHaveBeenCalled();
});
