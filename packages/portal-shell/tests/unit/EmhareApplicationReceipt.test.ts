// Author: Tinashe K
import { mount, flushPromises } from "@vue/test-utils";
import { ref } from "vue";
import { vi, it, expect, beforeEach } from "vitest";
import EmhareApplicationReceipt from "../../components/domain/finance/EmhareApplicationReceipt.vue";
const request = vi.fn(),
  showError = vi.fn();
Object.assign(globalThis, { ref });
vi.stubGlobal("useEmhareApi", () => ({ request, errorMessage: String }));
vi.stubGlobal("useEmhareConfirm", () => ({ showError }));
function render() {
  return mount(EmhareApplicationReceipt, {
    props: { applicationId: "app" },
    global: { stubs: { UButton: { props: ["label"], template: "<button>{{label}}</button>" } } },
  });
}
beforeEach(() => {
  request.mockReset();
  showError.mockClear();
});
it("can revisit a pending receipt and retrieve the issued document", async () => {
  const click = vi.spyOn(HTMLAnchorElement.prototype, "click").mockImplementation(() => {});
  request
    .mockResolvedValueOnce({
      receiptNumber: "RCT-4",
      documentId: null,
      status: "PENDING_GENERATION",
    })
    .mockResolvedValueOnce({ receiptNumber: "RCT-4", documentId: "doc", status: "ISSUED" })
    .mockResolvedValueOnce({ downloadUrl: "https://example.test/RCT-4.pdf" });
  const page = render();
  await page.get("button").trigger("click");
  await flushPromises();
  expect(page.text()).toContain("Preparing receipt RCT-4");
  await page.get("button").trigger("click");
  await flushPromises();
  expect(click).toHaveBeenCalledTimes(1);
  expect(request).toHaveBeenLastCalledWith(
    "/api/documents/doc/applicant-download?disposition=attachment",
  );
  click.mockRestore();
});
it("shows a void or access failure without generating another payment", async () => {
  request
    .mockResolvedValueOnce({ status: "VOIDED", documentId: null })
    .mockRejectedValueOnce(Error("Access denied"));
  const page = render();
  await page.get("button").trigger("click");
  await flushPromises();
  expect(page.text()).toContain("voided");
  await page.get("button").trigger("click");
  await flushPromises();
  expect(showError).toHaveBeenCalled();
});
