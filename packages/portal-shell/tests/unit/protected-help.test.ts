// Author: Tinashe K
import { describe, expect, it, vi } from "vitest";
import { prepareIllustratedGuide } from "../../utils/protected-help";
describe("Authenticated illustrated guide rendering", () => {
  it("uses authenticated media and keeps local bookmarks, workspaces and downloads usable", async () => {
    const html =
      '<html><head><link rel="stylesheet" href="guide.css"></head><body><img src="images/sample.png"><img><img src="outside.jpg"><a href="#start">Start</a><a href="images/sample.png">Image</a><a href="guide.pdf">PDF</a><a href="../college-setup-guide/guide.html">College</a><a href="../operations/programmes/">Programmes</a><a href="../academic-import-templates/units.xlsx">Template</a><a href="unknown">Other</a></body></html>';
    const css = vi.fn().mockResolvedValue("h1{color:navy}"),
      image = vi.fn().mockResolvedValue("blob:inside");
    const blob = await prepareIllustratedGuide(
      html,
      "intake-setup-guide",
      "/mhare/staff/",
      css,
      image,
    );
    const doc = new DOMParser().parseFromString(await blob.text(), "text/html");
    await prepareIllustratedGuide(
      '<link rel="stylesheet" href="../styles/guide.css">',
      "access-guide",
      "/mhare/staff/",
      css,
      image,
    );
    expect(css).toHaveBeenCalledWith("styles/guide.css");
    expect(css).toHaveBeenCalledWith("intake-setup-guide/guide.css");
    expect(image).toHaveBeenCalledOnce();
    expect(doc.querySelectorAll("img").length).toBe(1);
    expect(doc.querySelector("img")?.getAttribute("src")).toBe("blob:inside");
    expect(doc.querySelector("style")?.textContent).toBe("h1{color:navy}");
    expect([...doc.querySelectorAll("a")].map((a) => a.getAttribute("href"))).toEqual([
      "#start",
      "blob:inside",
      window.location.origin + "/mhare/staff/help?asset=intake-setup-guide/guide.pdf",
      window.location.origin + "/mhare/staff/help?asset=college-setup-guide/guide.html",
      window.location.origin + "/mhare/staff/operations/programmes/",
      window.location.origin + "/mhare/staff/academic-import-templates/units.xlsx",
      null,
    ]);
  });
});
