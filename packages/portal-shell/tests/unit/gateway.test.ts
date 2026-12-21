// Author: Tinashe K
import { afterEach, expect, it, vi } from "vitest";
import { ofetch } from "ofetch";
import { gatewayFetch, slowGatewayRequests } from "../../utils/gateway";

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

it("shows only slow requests and stays visible until the last one settles", async () => {
  vi.useFakeTimers();
  try {
    const first = Promise.withResolvers<string>();
    const second = Promise.withResolvers<string>();
    vi.stubGlobal(
      "$fetch",
      vi
        .fn()
        .mockResolvedValueOnce("quick")
        .mockReturnValueOnce(first.promise)
        .mockReturnValueOnce(second.promise),
    );
    await gatewayFetch("/quick");
    const report = gatewayFetch("/report");
    const save = gatewayFetch("/save", { method: "POST" });
    vi.advanceTimersByTime(299);
    expect(slowGatewayRequests.value).toBe(0);
    vi.advanceTimersByTime(1);
    expect(slowGatewayRequests.value).toBe(2);
    first.resolve("available");
    await expect(report).resolves.toBe("available");
    expect(slowGatewayRequests.value).toBe(1);
    second.reject(new Error("Offline"));
    await expect(save).rejects.toThrow("Offline");
    expect(slowGatewayRequests.value).toBe(0);
  } finally {
    vi.useRealTimers();
  }
});
