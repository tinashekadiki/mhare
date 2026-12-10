// Author: Tinashe K
import { createHash } from "node:crypto";
import { existsSync, readFileSync, readdirSync } from "node:fs";
import { resolve } from "node:path";
import { describe, expect, it } from "vitest";
import topics from "../../services/documents-reporting-service/src/main/resources/handbook/business-help.json";

const root = resolve("services/documents-reporting-service/src/main/resources/handbook");
const publications = readdirSync(root, { withFileTypes: true })
  .filter((entry) => entry.isDirectory() && entry.name.endsWith("-guide"))
  .map((entry) => entry.name);
describe("HTML guides in the signed-in handbook", () => {
  it("lists every publication in a business topic and every Markdown manual in HTML", () => {
    const listed = topics
      .flatMap((topic) => topic.guides)
      .filter((guide) => guide.path.endsWith("/guide.html"))
      .map((guide) => guide.path.split("/")[0]!);
    expect([...new Set(listed)].sort()).toEqual(publications.sort());
    for (const file of readdirSync("docs/guides").filter((file) => file.endsWith(".md"))) {
      const sha = createHash("sha256")
        .update(readFileSync("docs/guides/" + file))
        .digest("hex");
      expect(
        readFileSync(resolve(root, file.slice(0, -3) + "-guide", "guide.html"), "utf8"),
      ).toContain('name="source-sha256" content="' + sha + '"');
    }
  });
  it.each(publications)(
    "%s has working contents, section navigation and accessible media",
    (name) => {
      const file = readFileSync(resolve(root, name, "guide.html"), "utf8");
      const template = document.createElement("template");
      template.innerHTML = file;
      const doc = template.content;
      expect(doc.querySelectorAll("h1")).toHaveLength(1);
      expect(doc.querySelector("#contents")).toBeTruthy();
      const sections = [...doc.querySelectorAll("main section[id]")];
      expect(sections.length).toBeGreaterThan(1);
      for (const [i, section] of sections.entries()) {
        expect(
          doc.querySelector('#contents a[href="#' + section.id + '"]'),
          section.id,
        ).toBeTruthy();
        expect(section.querySelector('nav a[href="#contents"]')).toBeTruthy();
        if (i > 0)
          expect(section.querySelector('nav a[href="#' + sections[i - 1]!.id + '"]')).toBeTruthy();
        if (i + 1 < sections.length)
          expect(section.querySelector('nav a[href="#' + sections[i + 1]!.id + '"]')).toBeTruthy();
      }
      for (const link of doc.querySelectorAll<HTMLAnchorElement>('a[href^="#"]')) {
        expect(
          doc.getElementById(link.getAttribute("href")!.slice(1)),
          link.getAttribute("href")!,
        ).toBeTruthy();
      }
      for (const media of doc.querySelectorAll("img, link[rel=stylesheet]")) {
        expect(
          existsSync(resolve(root, name, media.getAttribute("src") ?? media.getAttribute("href")!)),
        ).toBe(true);
        if (media.tagName === "IMG")
          expect(media.getAttribute("alt")?.trim().length).toBeGreaterThan(8);
      }
    },
  );
});
