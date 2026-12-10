// Author: Tinashe K
/** Prepare an authored illustrated guide for an isolated frame using authenticated file reads. */
export async function prepareIllustratedGuide(
  html: string,
  directory: string,
  portalBase: string,
  getText: (path: string) => Promise<string>,
  getImage: (path: string) => Promise<string>,
) {
  // Template contents stay inert while authenticated resources are being substituted.
  const template = document.createElement("template");
  template.innerHTML = html;
  const markup = template.content;
  const portalUrl = new URL(portalBase, window.location.origin);
  const links = markup.querySelectorAll<HTMLLinkElement>('link[rel="stylesheet"]');
  for (const link of links) {
    const style = document.createElement("style");
    style.textContent = await getText(
      link.getAttribute("href") === "../styles/guide.css"
        ? "styles/guide.css"
        : directory + "/guide.css",
    );
    link.replaceWith(style);
  }
  const images = new Map<string, string>();
  await Promise.all(
    [...markup.querySelectorAll("img")].map(async (image) => {
      const source = image.getAttribute("src") ?? "";
      if (!/^images\/[a-z0-9-]+\.(png|jpg)$/.test(source)) {
        image.remove();
        return;
      }
      const url = await getImage(directory + "/" + source);
      images.set(source, url);
      image.src = url;
    }),
  );
  for (const link of markup.querySelectorAll<HTMLAnchorElement>("a[href]")) {
    const href = link.getAttribute("href")!;
    if (href.startsWith("#")) continue;
    const image = images.get(href);
    if (image) {
      link.href = image;
      link.target = "_blank";
      continue;
    }
    if (href === "guide.pdf") {
      link.removeAttribute("download");
      link.href = new URL("help?asset=" + directory + "/guide.pdf", portalUrl).href;
      link.target = "_top";
      continue;
    }
    if (/^\.\.\/[a-z0-9-]+-guide\/guide\.html/.test(href)) {
      link.href = new URL("help?asset=" + href.slice(3), portalUrl).href;
      link.target = "_top";
      continue;
    }
    if (/^\.\.\/(operations|academic-import-templates)\//.test(href)) {
      link.href = new URL(href.slice(3), portalUrl).href;
      link.target = "_top";
      continue;
    }
    link.removeAttribute("href");
  }
  return new Blob(
    [
      '<!doctype html><html lang="en"><head><meta http-equiv="Content-Security-Policy" content="default-src &apos;none&apos;; img-src blob:; style-src &apos;unsafe-inline&apos;; script-src &apos;none&apos;"><meta name="viewport" content="width=device-width,initial-scale=1"></head><body>',
      template.innerHTML,
      "</body></html>",
    ],
    { type: "text/html" },
  );
}
