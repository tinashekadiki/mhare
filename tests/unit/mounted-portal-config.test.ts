// Author: Tinashe K
import { afterEach, describe, expect, it, vi } from "vitest";

afterEach(() => {
  vi.unstubAllEnvs();
  vi.unstubAllGlobals();
});

describe("portal deployment URLs", () => {
  it.each([
    { mode: "development", mount: undefined, staff: "/", applicant: "/", student: "/" },
    {
      mode: "production",
      mount: undefined,
      staff: "/staff/",
      applicant: "/applicant/",
      student: "/",
    },
    {
      mode: "production",
      mount: "/mhare",
      staff: "/mhare/staff/",
      applicant: "/mhare/applicant/",
      student: "/mhare/",
    },
  ])(
    "configures each router and favicon for $mode under $mount",
    async ({ mode, mount, staff, applicant, student }) => {
      vi.resetModules();
      vi.stubGlobal("defineNuxtConfig", (config: unknown) => config);
      vi.stubEnv("NODE_ENV", mode);
      vi.stubEnv("VITE_EMHARE_MOUNT_PATH", mount);
      vi.stubEnv("NUXT_APP_BASE_URL", mount ? staff : undefined);
      expect((await import("../../apps/admin-portal/nuxt.config")).default.app.baseURL).toBe(staff);
      vi.stubEnv("NUXT_APP_BASE_URL", mount ? applicant : undefined);
      expect((await import("../../apps/applicant-portal/nuxt.config")).default.app.baseURL).toBe(
        applicant,
      );
      vi.stubEnv("NUXT_APP_BASE_URL", mount ? student : undefined);
      expect((await import("../../apps/student-portal/nuxt.config")).default.app.baseURL).toBe(
        student,
      );
      expect(
        (await import("../../packages/portal-shell/nuxt.config")).default.app.head.link[0].href,
      ).toBe((mount ?? "") + "/images/brand/emhare-emblem-blue.png");
    },
  );

  it("checks signed-in visitors before displaying private portal content", async () => {
    vi.resetModules();
    vi.stubEnv("VITE_EMHARE_MOUNT_PATH", "");
    vi.stubGlobal("window", { location: new URL("http://localhost:3001/") });
    vi.stubGlobal("defineNuxtRouteMiddleware", (guard: unknown) => guard);
    const route = { path: "/", fullPath: "/", meta: { applicantLanding: true } };
    const auth = {
      loadUser: vi.fn().mockResolvedValueOnce(null).mockResolvedValue({}),
      requireUser: vi.fn().mockResolvedValue(true),
      checkPortal: vi.fn().mockResolvedValue(false),
    };
    vi.stubGlobal("useEmhareAuth", () => auth);
    vi.stubGlobal("abortNavigation", () => false);
    vi.stubGlobal("useOperationsAccess", () => ({ canAccessNavigationItem: () => true }));
    const personal = (await import("../../packages/portal-shell/middleware/auth.global")).default;
    const staff = (await import("../../apps/admin-portal/middleware/auth.global")).default;
    expect(await personal(route)).toBeUndefined();
    expect(auth.requireUser).not.toHaveBeenCalled();
    expect(await personal(route)).toBe(false);
    expect(auth.checkPortal).toHaveBeenLastCalledWith("applicant");
    expect(await staff(route)).toBe(false);
    expect(auth.checkPortal).toHaveBeenLastCalledWith("staff");
    auth.checkPortal.mockResolvedValue(true);
    expect(await personal(route)).toBeUndefined();
    expect(await staff(route)).toBeUndefined();
  });

  it.each(["", "/mhare"])("preserves the original protected URL under '%s'", async (mount) => {
    vi.resetModules();
    vi.stubEnv("VITE_EMHARE_MOUNT_PATH", mount);
    vi.stubGlobal("defineNuxtRouteMiddleware", (guard: unknown) => guard);
    const requireUser = vi.fn().mockResolvedValue(false);
    vi.stubGlobal("useEmhareAuth", () => ({ requireUser }));
    vi.stubGlobal("abortNavigation", () => false);
    const route = { path: "/records", fullPath: "/records?year=2026", meta: {} };
    const guards = [
      [(await import("../../packages/portal-shell/middleware/auth.global")).default, ""],
      [(await import("../../apps/admin-portal/middleware/auth.global")).default, "/staff"],
    ] as const;
    for (const [guard, prefix] of guards) {
      vi.stubGlobal("useRouter", () => ({
        resolve: (path: string) => ({ href: mount + prefix + path }),
      }));
      expect(await guard(route)).toBe(false);
      expect(requireUser).toHaveBeenLastCalledWith(
        mount ? mount + prefix + route.fullPath : route.fullPath,
      );
    }
  });
});
