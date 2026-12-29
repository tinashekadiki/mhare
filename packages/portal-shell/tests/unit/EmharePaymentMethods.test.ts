// Author: Tinashe K
import { flushPromises, mount } from "@vue/test-utils";
import { afterEach, expect, it, vi } from "vitest";
import Methods from "../../components/domain/finance/EmharePaymentMethods.vue";

afterEach(() => vi.unstubAllGlobals());
it("loads only Finance's active methods and distinguishes empty and unavailable results", async () => {
  const request = vi
    .fn()
    .mockRejectedValueOnce(new Error("offline"))
    .mockResolvedValueOnce([])
    .mockResolvedValueOnce([
      { code: "ECOCASH", currencies: ["USD", "ZWG"], logoDocumentId: "logo" },
      { code: "IVERI", currencies: ["USD"], logoDocumentId: null },
      { code: "ZIMSWITCH", currencies: ["ZWG"], logoDocumentId: null },
    ]);
  vi.stubGlobal("useEmhareApi", () => ({ request }));
  const page = mount(Methods, {
    global: { stubs: { EmharePaymentMethodLogo: true, UButton: { template: "<button/>" } } },
  });
  await flushPromises();
  expect(request).toHaveBeenCalledWith("/api/finance/payment-methods");
  expect(page.text()).toContain("could not be loaded");
  await page.get("button").trigger("click");
  await flushPromises();
  expect(page.text()).toContain("No online payment methods");
  await page.get("button").trigger("click");
  await flushPromises();
  expect(page.text()).toContain("EcoCash");
  expect(page.text()).toContain("USD · ZWG");
  expect(page.text()).toContain("iVeri");
  expect(page.text()).toContain("ZimSwitch");
  expect(page.findAll("emhare-payment-method-logo-stub")).toHaveLength(1);
});
