// Author: Tinashe K
import { readFileSync } from "node:fs";
import { expect, it } from "vitest";
it.each([
  "fees",
  "billing",
  "collections",
  "corrections",
  "accounts",
  "clearance-policies",
  "defaults",
])("uses the shared table without duplicate summaries for Finance %s", (page) => {
  const view = readFileSync(
    new URL("../../pages/operations/finance-" + page + ".vue", import.meta.url),
    "utf8",
  );
  expect(view.match(/EmhareFinanceCollection|emhare-register-counts/g)).toBeNull();
  expect(view.includes("<EmharePaginatedTable")).toBe(true);
});

import { mount } from "@vue/test-utils";
import { vi, afterEach } from "vitest";
import { ref, computed } from "vue";
import Reviews from "../../pages/operations/admission-correction-reviews.vue";
import { operationalStubs } from "../../../../tests/unit/support/operational-page";
afterEach(() => vi.unstubAllGlobals());
it.each([true, false])("keeps one correction queue on screen with dual access %s", async (dual) => {
  vi.stubGlobal("useEmhareAuth", () => ({
    hasPermission: (key: string) => dual || key.startsWith("FINANCE"),
  }));
  vi.stubGlobal("definePageMeta", () => {});
  vi.stubGlobal("ref", ref);
  vi.stubGlobal("computed", computed);
  const view = mount(Reviews, {
    global: {
      stubs: {
        ...operationalStubs,
        EmhareCorrectionHandoffs: { props: ["owner"], template: "<strong>{{owner}}</strong>" },
      },
    },
  });
  expect(view.findAll("strong")).toHaveLength(1);
  expect(view.find("nav").exists()).toBe(dual);
  if (dual) await view.findAll("nav button")[1]!.trigger("click");
  expect(view.get("strong").text()).toBe("finance");
});
