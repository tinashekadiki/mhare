// Author: Tinashe K
import { readFileSync, writeFileSync } from "node:fs";
import prettier from "prettier";
const handbook = JSON.parse(
  readFileSync(
    "services/documents-reporting-service/src/main/resources/handbook/business-help.json",
    "utf8",
  ),
);
const routes = handbook.flatMap((topic) =>
  topic.processes.map((process) => ({
    audience: topic.audience,
    topic: topic.id,
    process: process.id,
    path: process.path,
    detailRoutes: process.detailRoutes ?? [],
  })),
);
const file = "packages/portal-shell/content/business-help-routes.json";
writeFileSync(file, await prettier.format(JSON.stringify(routes), { parser: "json" }));
