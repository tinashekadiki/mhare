// Author: Tinashe K
import { mount, flushPromises } from "@vue/test-utils";
import { beforeEach, vi, it, expect, afterEach } from "vitest";
import Payment from "../../components/domain/finance/EmhareZimSwitchPayment.vue";
const request = vi.fn(),
  showError = vi.fn();
const checkout = {
  checkoutId: "checkout-1",
  integrity: "sha384-" + "X".repeat(64),
  brands: "LOCAL",
};
function render() {
  return mount(Payment, {
    props: { applicationId: "case" },
    global: {
      stubs: {
        EmharePaymentMethodLogo: true,
        UButton: {
          props: ["label", "disabled"],
          template: '<button :disabled="disabled">{{label}}</button>',
        },
      },
    },
  });
}
let widget: HTMLScriptElement;
beforeEach(() => {
  vi.spyOn(document.head, "appendChild").mockImplementation(<T extends Node>(node: T) => {
    widget = node as unknown as HTMLScriptElement;
    return node;
  });
  vi.stubGlobal("useEmhareApi", () => ({ request, errorMessage: String }));
  vi.stubGlobal("useEmhareConfirm", () => ({ showError }));
  request.mockReset();
  showError.mockReset();
});
afterEach(() => {
  vi.restoreAllMocks();
  history.replaceState(null, "", "/");
  vi.unstubAllGlobals();
});
it("binds the widget to TEST with integrity and removes it after cancellation", async () => {
  const page = render();
  request.mockResolvedValueOnce(checkout);
  await page.get("button").trigger("click");
  await flushPromises();
  expect(page.get("form").attributes("data-brands")).toBe("LOCAL");
  const script = widget;
  const removed = vi.spyOn(script, "remove");
  expect(script.integrity).toBe(checkout.integrity);
  expect(script.src).toContain("checkoutId=checkout-1");
  expect(page.get("form").attributes("action")).toContain("section=PAYMENT");
  await page.findAll("button").at(-1)!.trigger("click");
  expect(removed).toHaveBeenCalled();
  expect(page.find("form").exists()).toBe(false);
  page.unmount();
});
it("never marks browser responses as paid and checks again only on request", async () => {
  history.replaceState(null, "", "/?gateway=ZIMSWITCH&id=checkout-1");
  request.mockResolvedValueOnce({ confirmed: false }).mockResolvedValueOnce({ confirmed: true });
  const page = render();
  await flushPromises();
  expect(request).toHaveBeenCalledWith(
    "/api/finance/application-payment-references/by-application/case/zimswitch/check?id=checkout-1",
    { method: "POST" },
  );
  expect(page.emitted("confirmed")).toBeUndefined();
  await page.get("button").trigger("click");
  await flushPromises();
  expect(page.emitted("confirmed")).toHaveLength(1);
  page.unmount();
});
it("handles a failed request, invalid checkout and an unavailable widget", async () => {
  const page = render();
  request
    .mockRejectedValueOnce(Error("offline"))
    .mockResolvedValueOnce({ ...checkout, integrity: "" })
    .mockResolvedValueOnce(checkout);
  for (let i = 0; i < 3; i++) {
    await page.get("button").trigger("click");
    await flushPromises();
  }
  widget.dispatchEvent(new Event("error"));
  await flushPromises();
  expect(showError).toHaveBeenCalledTimes(3);
  expect(page.find("form").exists()).toBe(false);
  page.unmount();
});

it("allows closing an inconclusive enquiry and ignores stale form responses", async () => {
  history.replaceState(null, "", "/?gateway=ZIMSWITCH&id=check");
  request.mockRejectedValueOnce(Error("offline"));
  const page = render();
  await flushPromises();
  expect(showError).toHaveBeenCalled();
  await page.findAll("button").at(-1)!.trigger("click");
  expect(location.search).toBe("?section=PAYMENT");
  request.mockResolvedValueOnce(checkout);
  void page.get("button").trigger("click");
  page.unmount();
  await flushPromises();
  expect(document.head.appendChild).not.toHaveBeenCalled();
});
