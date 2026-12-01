// Author: Tinashe K
import { afterEach, expect, it, vi } from "vitest";
import { ofetch } from "ofetch";
import { gatewayFetch } from "../../utils/gateway";

afterEach(() => {
  vi.unstubAllEnvs();
  vi.unstubAllGlobals();
});

it.each([
  [undefined, undefined, "http://localhost:8080/api/core/me"],
  [undefined, "/mhare", "/mhare/api/core/me"],
  ["https://gateway.example.test", "/mhare", "https://gateway.example.test/api/core/me"],
])(
  "overrides the portal mount with the configured gateway",
  async (nuxtBase, viteBase, expected) => {
    vi.stubEnv("NUXT_PUBLIC_API_BASE", nuxtBase);
    vi.stubEnv("VITE_EMHARE_API_BASE", viteBase);
    const transport = vi.fn().mockResolvedValue(Response.json({}));
    vi.stubGlobal("$fetch", ofetch.create({ baseURL: "/mhare/staff/" }, { fetch: transport }));

    await gatewayFetch("/api/core/me");

    expect(transport.mock.calls[0]?.[0]).toBe(expected);
  },
);
