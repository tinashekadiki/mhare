// Author: Tinashe K
import { mount, flushPromises } from "@vue/test-utils";
import { ref, computed, watch, defineComponent } from "vue";
import { beforeEach, vi, it, expect } from "vitest";
import EmhareEcoCashPayment from "../../components/domain/finance/EmhareEcoCashPayment.vue";
const request = vi.fn(),
  showError = vi.fn();
Object.assign(globalThis, { ref, computed, watch });
vi.stubGlobal("useEmhareApi", () => ({ request, errorMessage: String }));
vi.stubGlobal("useEmhareConfirm", () => ({ showError }));
function render(
  state: null | "PENDING" | "FAILED" | "RECONCILIATION_REQUIRED" | "CONFIRMED" = null,
  available = true,
) {
  return mount(EmhareEcoCashPayment, {
    props: {
      applicationId: "case",
      amountLabel: "USD 20",
      initialStatus: { state, available, phoneEnding: "4567" },
    },
    global: {
      stubs: {
        UButton: {
          props: ["label", "disabled", "type"],
          template: '<button :type="type" :disabled="disabled">{{label}}</button>',
        },
        EmhareFormField: defineComponent({
          props: ["modelValue"],
          emits: ["update:modelValue"],
          template:
            '<input :value="modelValue" @input="$emit(\'update:modelValue\',$event.target.value)">',
        }),
      },
    },
  });
}
beforeEach(() => {
  request.mockReset();
  showError.mockClear();
});
it("preserves the request after a lost response and polls without resending the charge", async () => {
  const page = render();
  await page.get("input").setValue("0771234567");
  request
    .mockRejectedValueOnce(Error("Timeout"))
    .mockResolvedValueOnce({ available: true, state: "PENDING", phoneEnding: "4567" })
    .mockResolvedValueOnce({ available: false, state: "CONFIRMED", phoneEnding: "4567" });
  await page.get("form").trigger("submit");
  await flushPromises();
  expect(showError).toHaveBeenCalled();
  await page.get("form").trigger("submit");
  await flushPromises();
  expect(request.mock.calls[0]).toEqual(request.mock.calls[1]);
  expect(page.text()).toContain("4567");
  expect(page.find("form").exists()).toBe(false);
  await page.get("button").trigger("click");
  await flushPromises();
  expect(request).toHaveBeenLastCalledWith(
    "/api/finance/application-payment-references/by-application/case/ecocash/check",
    { method: "POST" },
  );
  expect(page.emitted("confirmed")).toHaveLength(1);
});
it("offers another deliberate payment only after a definitive failure", async () => {
  const page = render();
  await page.get("input").setValue("0771234567");
  request.mockResolvedValue({ available: true, state: "FAILED" });
  await page.get("form").trigger("submit");
  await flushPromises();
  expect(page.text()).toContain("declined");
  await page.get("form").trigger("submit");
  await flushPromises();
  expect(request.mock.calls[0]?.[1].body.requestId).not.toBe(
    request.mock.calls[1]?.[1].body.requestId,
  );
  await page.setProps({
    initialStatus: { available: false, state: "RECONCILIATION_REQUIRED", phoneEnding: "4567" },
  });
  expect(page.text()).toContain("Finance needs to reconcile");
  expect(page.find("form").exists()).toBe(false);
});
it("hides the debit action when the channel is disabled or payment already confirmed", () => {
  expect(render(null, false).find("form").exists()).toBe(false);
  expect(render("CONFIRMED").find("button").exists()).toBe(false);
});
it("closes an obsolete wallet prompt after payment by another method", async () => {
  const page = render("PENDING");
  request.mockResolvedValueOnce({ available: false, state: "PAID_ELSEWHERE", phoneEnding: "4567" });
  await page.get("button").trigger("click");
  await flushPromises();
  expect(page.text()).toContain("paid by another method");
  expect(page.text()).not.toContain("Approve the payment");
  expect(page.find("button").exists()).toBe(false);
  expect(page.emitted("confirmed")).toHaveLength(1);
});
