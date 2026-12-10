// Author: Tinashe K
import { flushPromises, mount } from "@vue/test-utils";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import Library from "../../components/domain/EmhareHelpLibrary.vue";
const request = vi.fn();
const content = [
  {
    id: "sample",
    audience: "staff",
    processes: [{ id: "one", illustration: { file: "picture.png" } }, { id: "two" }],
  },
];
const make = (asset = "", topicId = "sample") =>
  mount(Library, {
    props: { audience: "staff", asset, topicId, portalBase: "/staff/", fragment: "#example" },
    global: { stubs: { NuxtLink: true, EmhareBusinessHelp: true } },
  });
beforeEach(() => {
  request.mockReset();
  vi.stubGlobal("useEmhareApi", () => ({ request, errorMessage: (e: Error) => e.message }));
  vi.spyOn(URL, "createObjectURL").mockReturnValue("blob:sample");
  vi.spyOn(URL, "revokeObjectURL").mockImplementation(() => {});
});
afterEach(() => vi.restoreAllMocks());
describe("Protected help library", () => {
  it("loads a signed-in catalogue and fetches its selected topic illustrations", async () => {
    request.mockResolvedValueOnce(content).mockResolvedValueOnce(new Blob(["image"]));
    const w = make();
    expect(w.text()).toContain("Opening signed-in help");
    await flushPromises();
    expect(request).toHaveBeenCalledWith(
      "/api/documents/business-help/staff/illustrations/picture.png",
      { responseType: "blob" },
    );
    request.mockResolvedValueOnce(content);
    await w.setProps({ topicId: "none" });
    await flushPromises();
    expect(URL.revokeObjectURL).toHaveBeenCalledWith("blob:sample");
    expect(w.find("section").exists()).toBe(false);
  });
  it("renders protected HTML, PDF and enlarged images and only offers a validated file", async () => {
    request.mockResolvedValueOnce("<html><head></head><body>Example</body></html>");
    const w = make("intake-setup-guide/guide.html");
    await flushPromises();
    expect(w.get("iframe").attributes("src")).toBe("blob:sample#example");
    request.mockResolvedValueOnce(new Blob(["pdf"]));
    await w.setProps({ asset: "intake-setup-guide/guide.pdf" });
    await flushPromises();
    expect(w.get("a[download]").attributes("href")).toBe("blob:sample");
    request.mockResolvedValueOnce(new Blob(["image"]));
    await w.setProps({ asset: "college-setup-guide/images/preview.png" });
    await flushPromises();
    expect(w.get("img").attributes("src")).toBe("blob:sample");
    await w.setProps({ asset: "unknown" });
    await flushPromises();
    expect(w.get('[role="alert"]').text()).toContain("Unknown guide");
  });
  it("recovers from errors and discards work from a previous navigation", async () => {
    request.mockRejectedValueOnce(new Error("Access required"));
    const w = make();
    await flushPromises();
    expect(w.text()).toContain("Access required");
    let finish!: (value: unknown) => void;
    request.mockReturnValueOnce(
      new Promise((r) => {
        finish = r;
      }),
    );
    await w.get("button").trigger("click");
    request.mockResolvedValueOnce(content);
    await w.setProps({ topicId: "absent" });
    await flushPromises();
    finish([]);
    await flushPromises();
    expect(w.find('[role="alert"]').exists()).toBe(false);
    let finishImage!: (value: Blob) => void;
    request.mockReturnValueOnce(
      new Promise((r) => {
        finishImage = r;
      }),
    );
    await w.setProps({ asset: "intake-setup-guide/guide.pdf" });
    w.unmount();
    finishImage(new Blob());
    await flushPromises();
  });
});
