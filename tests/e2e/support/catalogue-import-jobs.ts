// Author: Tinashe K
import { expect, type Page } from "@playwright/test";
import { randomUUID } from "node:crypto";

type Issue = { row: number; code: string; existingCode: boolean; message: string };
type Result = {
  digest: string;
  sample: Record<string, string>[];
  errors?: Issue[];
  skipped?: Issue[];
};
type Action = {
  id: string;
  path: string;
  body: string;
  mode: "PREVIEW" | "APPLY";
  skip: boolean;
  scopeId?: string;
  programmeId?: string;
  rootOnly: boolean;
  filename: string;
};

// Browser fixtures keep the workbook on the server. Only a preview may contain multipart data.
export async function installCatalogueJobs(
  page: Page,
  dataset: string,
  build: (action: Action) => Result,
) {
  const actions: Action[] = [];
  const jobs = new Map<string, { action: Action; result: Result; appliedJobId?: string }>();
  const base = "/api/academic/catalogue-imports/jobs";
  await page.route("**" + base + "?**", (route) =>
    route.fulfill({ json: { items: [], totalElements: 0, activeCount: 0 } }),
  );
  await page.route("**" + base + "/**", async (route) => {
    const request = route.request(),
      url = new URL(request.url());
    const [key, command] = url.pathname.split(base + "/")[1]!.split("/");
    const source = jobs.get(key!);
    if (key !== dataset && !source) return route.fallback();
    const submitting = request.method() === "POST";
    let current = source;
    if (submitting) {
      const body = request.postData() ?? "";
      const value = (name: string) =>
        new RegExp('name="' + name + '"\\r?\\n\\r?\\n([^\\r\\n]+)').exec(body)?.[1];
      const action: Action = {
        id: randomUUID(),
        body,
        path: url.pathname + url.search,
        skip: command === "skip" || Boolean(source?.action.skip),
        mode: command === "apply" ? "APPLY" : "PREVIEW",
        scopeId: source?.action.scopeId ?? value("scopeId"),
        programmeId: source?.action.programmeId ?? value("programmeId"),
        rootOnly: source?.action.rootOnly ?? value("rootOnly") === "true",
        filename: source?.action.filename ?? /filename="([^"]+)"/.exec(body)?.[1] ?? "",
      };
      if (source) {
        expect(body).toBe("");
        expect(["apply", "skip"]).toContain(command);
        if (command === "apply") {
          expect(url.searchParams.get("expectedDigest")).toBe(source.result.digest);
          expect(source.appliedJobId).toBeUndefined();
          source.appliedJobId = action.id;
        }
      } else {
        expect(body).toContain('name="file"');
        expect(action.filename).not.toBe("");
      }
      actions.push(action);
      current = { action, result: build(action) };
      jobs.set(action.id, current);
    }
    if (!current) return route.fallback();
    const { action, result, appliedJobId } = current;
    const { sample, skipped = [], errors = [], digest } = result;
    if (command === "rows") {
      const size = Number(url.searchParams.get("size")),
        pageNumber = Number(url.searchParams.get("page"));
      expect(size).toBeGreaterThan(0);
      expect(size).toBeLessThanOrEqual(100);
      const section = url.searchParams.get("section")!;
      expect(["sample", "errors", "skipped"]).toContain(section);
      const records = section === "sample" ? sample : section === "skipped" ? skipped : errors;
      const term = url.searchParams.get("search")?.toLowerCase();
      const matching = term
        ? records.filter((row) => Object.values(row).join(" ").toLowerCase().includes(term))
        : records;
      return route.fulfill({
        json: {
          items: matching.slice(pageNumber * size, (pageNumber + 1) * size),
          totalElements: matching.length,
        },
      });
    }
    return route.fulfill({
      status: submitting ? 202 : 200,
      json: {
        id: action.id,
        dataset,
        label: dataset,
        filename: action.filename,
        scopeId: action.scopeId,
        programmeId: action.programmeId,
        rootOnly: action.rootOnly,
        mode: action.mode,
        skipExistingCodes: action.skip,
        state: submitting ? "QUEUED" : "SUCCEEDED",
        completed: submitting ? 0 : sample.length,
        total: sample.length,
        rowCount: sample.length,
        sampleCount: sample.length,
        errorCount: errors.length,
        skippedCount: skipped.length,
        canSkip: errors.some((row) => row.existingCode),
        digest,
        appliedJobId,
        createdAt: new Date().toISOString(),
        updatedAt: new Date().toISOString(),
      },
    });
  });
  return actions;
}
