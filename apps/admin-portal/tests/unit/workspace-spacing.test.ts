// Author: Tinashe K
import { parse } from "@vue/compiler-sfc";
import { expect, it } from "vitest";

const pages = import.meta.glob("../../pages/operations/**/*.vue", {
  eager: true,
  query: "?raw",
  import: "default",
}) as Record<string, string>;
it("lets the staff shell own sidebar controls and the panel own the page gutters", () => {
  const violations: string[] = [];
  for (const [name, source] of Object.entries(pages)) {
    const template = parse(source).descriptor.template?.ast;
    if (!template) continue;
    if (source.includes("UDashboardSidebarCollapse"))
      violations.push(name + " duplicate sidebar control");
    for (const panel of template.children) {
      if (panel.type !== 1) continue;
      if (panel.tag === "main") violations.push(name + " bypasses dashboard panel");
      if (panel.tag !== "UDashboardPanel") continue;
      for (const slot of panel.children) {
        if (slot.type !== 1 || !slot.loc.source.trimStart().startsWith("<template #body")) continue;
        for (const child of slot.children) {
          if (child.type !== 1) continue;
          const classes = child.props.find((prop) => prop.type === 6 && prop.name === "class");
          if (classes?.type === 6 && classes.value?.content.split(" ").includes("emhare-panel"))
            continue;
          if (
            child.tag === "UContainer" ||
            (classes?.type === 6 && /(?:^|\s|:)p[xy]?-[1-9]/.test(classes.value?.content ?? ""))
          )
            violations.push(name + " extra body gutter");
        }
      }
    }
  }
  expect(Object.keys(pages).length).toBeGreaterThan(50);
  expect(violations).toEqual([]);
});
