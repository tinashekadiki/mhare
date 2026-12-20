// Author: Tinashe K
import type { Route } from "@playwright/test";
import { academicPageFixture } from "../support/academic-page-fixture";
export const academicPageRoute = /\/api\/academic\/(?:registers|lookups)\/[^/?]+\?/;
export function fulfillAcademicPage(
  route: Route,
  fixture: { json?: any; body?: string; status?: number; contentType?: string },
) {
  const url = new URL(route.request().url());
  const source = fixture.json ?? JSON.parse(fixture.body!);
  const params = Object.fromEntries(url.searchParams);
  const resource = url.pathname.split("/").pop()!;
  if (!params.size || Number(params.size) > 100) throw new Error("Unbounded academic page");
  const catalogue = Array.isArray(source) ? { [resource]: source } : source;
  if (params.deleted === "true" && resource !== "academicUnits")
    return route.fulfill({ json: { items: [], totalElements: 0 } });
  return route.fulfill({ json: academicPageFixture(catalogue, resource, params) });
}
