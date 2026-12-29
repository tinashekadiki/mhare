// Author: Tinashe K
import { mount, flushPromises } from "@vue/test-utils";
import { expect, it, vi, afterEach } from "vitest";
import Logo from "../../components/domain/finance/EmharePaymentMethodLogo.vue";
afterEach(() => vi.unstubAllGlobals());
it("loads a signed image and hides unsupported, broken or unavailable files", async () => {
  const request = vi
    .fn()
    .mockResolvedValueOnce({ mimeType: "image/png", downloadUrl: "/logo.png" })
    .mockResolvedValueOnce({ mimeType: "application/pdf", downloadUrl: "/private.pdf" })
    .mockRejectedValueOnce(new Error("Offline"));
  vi.stubGlobal("useEmhareApi", () => ({ request }));
  const page = mount(Logo, { props: { name: "EcoCash", documentId: "logo" } });
  await flushPromises();
  expect(request).toHaveBeenCalledWith("/api/documents/uploads/logo/download?disposition=inline");
  expect(page.get("img").attributes("src")).toBe("/logo.png");
  await page.get("img").trigger("error");
  expect(page.find("img").exists()).toBe(false);
  for (const documentId of ["wrong", "offline"]) {
    await page.setProps({ documentId });
    await flushPromises();
    expect(page.find("img").exists()).toBe(false);
  }
});
it("does not display a stale image after replacement", async () => {
  let finish!: (data: unknown) => void;
  const request = vi
    .fn()
    .mockImplementationOnce(
      () =>
        new Promise((resolve) => {
          finish = resolve;
        }),
    )
    .mockResolvedValueOnce({ mimeType: "image/jpeg", downloadUrl: "/new.jpg" });
  vi.stubGlobal("useEmhareApi", () => ({ request }));
  const page = mount(Logo, { props: { name: "iVeri", documentId: "old" } });
  await page.setProps({ documentId: "new" });
  finish({ mimeType: "image/png", downloadUrl: "/old.png" });
  await flushPromises();
  expect(page.get("img").attributes("src")).toBe("/new.jpg");
});
