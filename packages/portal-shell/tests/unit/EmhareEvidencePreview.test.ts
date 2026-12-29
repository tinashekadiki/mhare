// Author: Tinashe K
import { flushPromises, mount } from "@vue/test-utils";
import { afterEach, expect, it, vi } from "vitest";
import Preview from "../../components/domain/admissions/EmhareEvidencePreview.vue";

const request = vi.fn();
function render() {
  vi.stubGlobal("useEmhareApi", () => ({ request }));
  return mount(Preview, { props: { documentId: "stored", label: "National ID" } });
}
afterEach(() => {
  vi.unstubAllGlobals();
  request.mockReset();
});
it("renders an inline PDF and replaces it with the new image", async () => {
  request
    .mockResolvedValueOnce({
      mimeType: "application/pdf",
      downloadUrl: "/signed/document",
      originalFileName: "scan.pdf",
    })
    .mockResolvedValueOnce({
      mimeType: "image/jpeg",
      downloadUrl: "/signed/replacement",
      originalFileName: "id.jpg",
    });
  const wrapper = render();
  await flushPromises();
  expect(request).toHaveBeenCalledWith("/api/documents/uploads/stored/download?disposition=inline");
  expect(wrapper.get("iframe").attributes("src")).toContain("/signed/document");
  await wrapper.setProps({ documentId: "new" });
  await flushPromises();
  expect(wrapper.find("iframe").exists()).toBe(false);
  expect(wrapper.get("img").attributes("src")).toBe("/signed/replacement");
  expect(wrapper.get("a").attributes("href")).toBe("/signed/replacement");
  await wrapper.get("img").trigger("error");
  expect(wrapper.text()).toContain("Retry preview");
});
it("recovers failed previews without uploading again or showing stale links", async () => {
  let resolveOld!: (value: unknown) => void;
  request
    .mockImplementationOnce(
      () =>
        new Promise((resolve) => {
          resolveOld = resolve;
        }),
    )
    .mockRejectedValueOnce(new Error("unavailable"))
    .mockResolvedValueOnce({
      mimeType: "image/png",
      downloadUrl: "/signed/new",
      originalFileName: "new.png",
    });
  const wrapper = render();
  await wrapper.setProps({ documentId: "new" });
  await flushPromises();
  resolveOld({ mimeType: "image/jpeg", downloadUrl: "/signed/old" });
  await flushPromises();
  expect(wrapper.find("img").exists()).toBe(false);
  await wrapper.get("button").trigger("click");
  await flushPromises();
  expect(wrapper.get("img").attributes("src")).toBe("/signed/new");
});
