// Author: Tinashe K

import { computed, ref } from "vue";
import type { User } from "oidc-client-ts";
import { beforeEach, describe, expect, it, vi } from "vitest";

const oidc = vi.hoisted(() => ({
  settings: { redirect_uri: "http://localhost:3002/auth/callback" },
  readSigninResponseState: vi.fn(),
  currentUser: null as any,
  callbackUser: null as any,
  getUser: vi.fn(),
  removeUser: vi.fn(),
  signinRedirect: vi.fn(),
  signinSilent: vi.fn(),
  events: { addUserLoaded: vi.fn() },
  startSilentRenew: vi.fn(),
  stopSilentRenew: vi.fn(),
  signinCallback: vi.fn(),
  signoutRedirect: vi.fn(),
}));

vi.mock("oidc-client-ts", () => ({
  OidcClient: vi.fn(function () {
    return oidc;
  }),
  UserManager: vi.fn(function () {
    return oidc;
  }),
  WebStorageStateStore: vi.fn(function () {
    return {};
  }),
}));

const state = new Map<string, ReturnType<typeof ref>>();
const fetch = vi.fn();

vi.stubGlobal("computed", computed);
vi.stubGlobal("useState", (key: string, initializer: () => unknown) => {
  if (!state.has(key)) state.set(key, ref(initializer()));
  return state.get(key);
});
vi.stubGlobal("$fetch", fetch);

function user(overrides: Record<string, unknown> = {}): User {
  return {
    expired: false,
    access_token: "access-token",
    profile: { name: "Student One", email: "student@uz.ac.zw" },
    state: "/student/records",
    ...overrides,
  } as unknown as User;
}

function profile(overrides: Record<string, unknown> = {}) {
  return {
    user: {
      id: "user-1",
      keycloakUserId: "keycloak-1",
      username: "student",
      email: "student@uz.ac.zw",
      displayName: "Student One",
      status: "ACTIVE",
    },
    roleAssignments: [
      {
        id: "assignment-1",
        roleId: "role-1",
        roleCode: "STUDENT",
        roleName: "Student",
      },
    ],
    realmRoles: ["student"],
    effectivePermissionCodes: ["STUDENT_RECORDS_READ"],
    ...overrides,
  };
}

describe("useEmhareAuth path-scoped sessions", () => {
  beforeEach(() => {
    vi.resetModules();
    state.clear();
    vi.clearAllMocks();
    oidc.signinCallback.mockReset();
    oidc.readSigninResponseState.mockReset();
    fetch.mockReset();
    (window as unknown as { happyDOM: { setURL: (url: string) => void } }).happyDOM.setURL(
      "http://localhost:3002/student",
    );
    localStorage.clear();
    sessionStorage.clear();
    oidc.settings.redirect_uri = "http://localhost:3002/auth/callback";
    oidc.readSigninResponseState.mockImplementation(async () => ({
      state: { redirect_uri: oidc.settings.redirect_uri, data: oidc.callbackUser.state },
    }));
    oidc.currentUser = user();
    oidc.callbackUser = user();
    oidc.getUser.mockImplementation(async () => oidc.currentUser);
    oidc.signinCallback.mockImplementation(async () => oidc.callbackUser);
    fetch.mockResolvedValue(profile());
  });

  it("checks current portal access on every navigation, including stale learner sessions", async () => {
    const { useEmhareAuth } = await import("../../composables/useEmhareAuth");
    const auth = useEmhareAuth();
    auth.oidcUser.value = user();
    const denied = vi.fn();
    vi.stubGlobal("showError", denied);
    const replace = vi.spyOn(window.location, "replace").mockImplementation(() => {});
    fetch
      .mockResolvedValueOnce(profile({ portalAccess: "APPLICANT" }))
      .mockResolvedValueOnce(profile({ portalAccess: "STUDENT" }))
      .mockResolvedValueOnce(profile({ portalAccess: "NONE", operationalAccess: true }))
      .mockResolvedValueOnce(profile({ portalAccess: "ADMIN" }))
      .mockResolvedValueOnce(profile({ operationalAccess: true }));
    expect(await auth.checkPortal("applicant")).toBe(true);
    expect(await auth.checkPortal("applicant")).toBe(false);
    expect(replace).toHaveBeenCalledWith("http://localhost:3002/student");
    expect(await auth.checkPortal("staff")).toBe(false);
    expect(denied).not.toHaveBeenCalled();
    expect(replace).toHaveBeenCalledWith("/auth/access");
    expect(auth.operationalAccess.value).toBe(false);
    expect(await auth.checkPortal("staff")).toBe(true);
    expect(await auth.checkPortal("staff")).toBe(true);
    replace.mockRestore();
  });

  it("reserves self-decisions for Sysadmins under either stored actor identity", async () => {
    const { useEmhareAuth } = await import("../../composables/useEmhareAuth");
    const auth = useEmhareAuth();
    expect(auth.canCheckRecord("other")).toBe(false);
    auth.currentUserProfile.value = profile();
    expect(auth.canCheckRecord("other", null)).toBe(true);
    expect(auth.canCheckRecord("keycloak-1")).toBe(false);
    expect(auth.canCheckRecord("other", "user-1")).toBe(false);
    auth.currentUserProfile.value = profile({ realmRoles: ["system-admin"] });
    expect(auth.canCheckRecord("user-1")).toBe(true);
    expect(auth.isCurrentActor("keycloak-1")).toBe(true);
    expect(auth.isCurrentActor(null)).toBe(false);
  });

  it.each([null, "<html>Staff portal</html>", { user: {} }])(
    "rejects an invalid profile without caching it",
    async (invalidProfile) => {
      const { useEmhareAuth } = await import("../../composables/useEmhareAuth");
      const auth = useEmhareAuth();
      auth.oidcUser.value = user();
      fetch.mockResolvedValueOnce(invalidProfile);
      await expect(auth.syncCoreUser()).rejects.toThrow("invalid user profile");
      expect(auth.currentUserProfile.value).toBeNull();
    },
  );

  it("logs in to a safe student return path and synchronizes access", async () => {
    const { useEmhareAuth } = await import("../../composables/useEmhareAuth");
    const auth = useEmhareAuth();

    await auth.login("/student/records?year=2026");
    expect(oidc.signinRedirect).toHaveBeenCalledWith({
      redirectMethod: "assign",
      state: "/student/records?year=2026",
    });
    expect(sessionStorage.getItem("emhare:returnTo")).toBe("/student/records?year=2026");

    await auth.loadUser();
    await auth.syncCoreUser();
    expect(auth.authenticated.value).toBe(true);
    expect(auth.accessToken.value).toBe("access-token");
    expect(auth.displayName.value).toBe("Student One");
    expect(auth.hasRole("STUDENT")).toBe(true);
    expect(auth.hasPermission("STUDENT_RECORDS_READ")).toBe(true);
    expect(auth.hasPermissionPrefix("STUDENT_RECORDS")).toBe(true);
    expect(auth.operationalAccess.value).toBe(false);
    expect(await auth.requireUser("/student")).toBe(true);
  });

  it("handles callback, signup, rejected sessions, expiry, and logout", async () => {
    const { useEmhareAuth } = await import("../../composables/useEmhareAuth");
    const auth = useEmhareAuth();

    expect(await auth.handleCallback()).toBe("/student/records");
    expect(auth.loading.value).toBe(false);
    await auth.signup("https://attacker.test/student");
    expect(oidc.signinRedirect).toHaveBeenLastCalledWith({
      state: "/student",
      redirectMethod: "assign",
      prompt: "create",
    });

    fetch.mockRejectedValueOnce({ response: { status: 401 } });
    expect(await auth.syncCoreUser()).toBeNull();
    expect(oidc.removeUser).toHaveBeenCalled();

    oidc.currentUser = user({ expired: true });
    expect(await auth.loadUser()).toBeNull();
    await auth.restartLogin("/student");
    expect(oidc.signinRedirect).toHaveBeenCalled();

    await auth.logout();
    expect(oidc.signoutRedirect).toHaveBeenCalled();
  });

  it("uses the refreshed access token for the staff profile request", async () => {
    const { useEmhareAuth } = await import("../../composables/useEmhareAuth");
    const auth = useEmhareAuth();
    await auth.loadUser();

    const renewed = user({ access_token: "renewed-access-token" });
    const onUserLoaded = oidc.events.addUserLoaded.mock.calls.at(-1)?.[0];
    onUserLoaded?.(renewed);

    await auth.syncCoreUser();
    expect(fetch.mock.lastCall?.[1].headers.Authorization).toBe("Bearer renewed-access-token");
  });

  it("renews a sleeping tab's expired access token using the existing refresh token", async () => {
    const { useEmhareAuth } = await import("../../composables/useEmhareAuth");
    const auth = useEmhareAuth();
    oidc.currentUser = user({ expired: true, refresh_token: "still-valid-refresh-token" });
    const renewed = user({ access_token: "renewed-access-token" });
    oidc.signinSilent.mockResolvedValueOnce(renewed);

    await expect(auth.loadUser()).resolves.toEqual(renewed);
    expect(oidc.removeUser).not.toHaveBeenCalled();
  });

  it("blocks automatic sign-in while explicit sign-out is navigating to Keycloak", async () => {
    const { useEmhareAuth } = await import("../../composables/useEmhareAuth");
    const auth = useEmhareAuth();
    await auth.loadUser();
    let completeSignOut!: () => void;
    oidc.signoutRedirect.mockReturnValueOnce(
      new Promise<void>((resolve) => {
        completeSignOut = resolve;
      }),
    );

    const signOut = auth.logout();
    try {
      await auth.restartLogin("/student/records");
      await auth.logout();
      await expect(auth.requireUser()).resolves.toBe(false);
      expect(oidc.signoutRedirect).toHaveBeenCalledOnce();
      expect(oidc.signinRedirect).not.toHaveBeenCalled();
      expect(oidc.removeUser).not.toHaveBeenCalled();
      expect(auth.accessToken.value).toBeNull();
    } finally {
      completeSignOut();
      await signOut;
    }
  });

  it("replaces the gateway sign-in hop without changing the student return path", async () => {
    oidc.currentUser = null;
    const { useEmhareAuth } = await import("../../composables/useEmhareAuth");
    await expect(useEmhareAuth().requireUser("/student#sign-in")).resolves.toBe(false);
    expect(oidc.signinRedirect).toHaveBeenCalledExactlyOnceWith({
      redirectMethod: "replace",
      state: "/student",
    });
  });

  it.each(["student", "staff"])(
    "starts a fresh login from the %s gateway card after logout",
    async (portal) => {
      vi.stubEnv("VITE_EMHARE_MOUNT_PATH", "/mhare");
      const destination = "/mhare/" + portal + "/";
      (window as unknown as { happyDOM: { setURL: (url: string) => void } }).happyDOM.setURL(
        "https://events.uz.ac.zw" + destination + "#sign-in",
      );
      const replace = vi.spyOn(window.location, "replace").mockImplementation(() => {});
      try {
        localStorage.setItem("emhare:explicitSignOut", "previous-sign-out");
        const { useEmhareAuth } = await import("../../composables/useEmhareAuth");
        await expect(useEmhareAuth().requireUser(destination + "#sign-in")).resolves.toBe(false);
        expect(replace).not.toHaveBeenCalled();
        expect(oidc.signinRedirect).toHaveBeenCalledExactlyOnceWith({
          redirectMethod: "replace",
          prompt: "login",
          state: { returnTo: destination, signOutMarker: "previous-sign-out" },
        });
        expect(localStorage.getItem("emhare:explicitSignOut")).toBe("previous-sign-out");
      } finally {
        replace.mockRestore();
        vi.unstubAllEnvs();
      }
    },
  );

  it("requires a fresh sign-in after a browser reload following sign-out", async () => {
    const { useEmhareAuth } = await import("../../composables/useEmhareAuth");
    const auth = useEmhareAuth();
    const replace = vi.spyOn(window.location, "replace").mockImplementation(() => {});
    localStorage.setItem("emhare:explicitSignOut", "previous-sign-out");

    try {
      await expect(auth.requireUser("/student/records?year=2026")).resolves.toBe(false);
      expect(replace).toHaveBeenCalledWith(
        "/auth/signed-out?returnTo=%2Fstudent%2Frecords%3Fyear%3D2026",
      );
      expect(oidc.getUser).not.toHaveBeenCalled();
      expect(oidc.signinRedirect).not.toHaveBeenCalled();
      await expect(auth.handleCallback()).resolves.toBe("/auth/signed-out?returnTo=%2Fstudent");
      expect(oidc.signinCallback).not.toHaveBeenCalled();

      await auth.login("/student/records?year=2026");
      expect(oidc.signinRedirect).toHaveBeenCalledWith({
        redirectMethod: "assign",
        prompt: "login",
        state: { returnTo: "/student/records?year=2026", signOutMarker: "previous-sign-out" },
      });
      expect(localStorage.getItem("emhare:explicitSignOut")).toBe("previous-sign-out");

      oidc.callbackUser = user({
        state: { returnTo: "/student/records?year=2026", signOutMarker: "previous-sign-out" },
      });
      await expect(auth.handleCallback()).resolves.toBe("/student/records?year=2026");
      expect(auth.authenticated.value).toBe(true);
      expect(localStorage.getItem("emhare:explicitSignOut")).toBeNull();
      expect(oidc.startSilentRenew).toHaveBeenCalledOnce();
    } finally {
      replace.mockRestore();
    }
  });

  it("resumes applicant password setup in another tab using the pending sign-in", async () => {
    const { useEmhareAuth } = await import("../../composables/useEmhareAuth");
    const auth = useEmhareAuth();
    const browser = window as unknown as { happyDOM: { setURL: (url: string) => void } };
    browser.happyDOM.setURL("http://localhost:3001/");
    oidc.settings.redirect_uri = "http://localhost:3001/auth/callback";
    localStorage.setItem("emhare:explicitSignOut", "previous-logout");
    await auth.signup("/applications/new");
    oidc.callbackUser = user({ state: oidc.signinRedirect.mock.lastCall![0].state });
    sessionStorage.clear();
    browser.happyDOM.setURL(oidc.settings.redirect_uri + "?code=registration&state=pending");
    fetch.mockResolvedValueOnce(profile({ portalAccess: "APPLICANT" }));

    await expect(auth.handleCallback()).resolves.toBe("/applications/new");
    expect(auth.authenticated.value).toBe(true);
    expect(localStorage.getItem("emhare:explicitSignOut")).toBeNull();
    expect(oidc.startSilentRenew).toHaveBeenCalledOnce();
    expect(oidc.signinRedirect).toHaveBeenCalledOnce();
  });

  it.each([
    ["unknown", null],
    [
      "stale",
      {
        redirect_uri: "http://localhost:3002/auth/callback",
        data: { signOutMarker: "old-sign-out" },
      },
    ],
    [
      "other portal",
      {
        redirect_uri: "http://localhost:3001/auth/callback",
        data: { signOutMarker: "new-sign-out" },
      },
    ],
  ] as const)("blocks a %s callback before exchanging the code", async (_, pendingState) => {
    const { useEmhareAuth } = await import("../../composables/useEmhareAuth");
    const auth = useEmhareAuth();
    localStorage.setItem("emhare:explicitSignOut", "new-sign-out");
    if (pendingState) oidc.readSigninResponseState.mockResolvedValueOnce({ state: pendingState });
    else
      oidc.readSigninResponseState.mockRejectedValueOnce(
        new Error("No matching state found in storage"),
      );

    await expect(auth.handleCallback()).resolves.toBe("/auth/signed-out?returnTo=%2Fstudent");
    expect(oidc.signinCallback).not.toHaveBeenCalled();
    expect(localStorage.getItem("emhare:explicitSignOut")).toBe("new-sign-out");
  });

  it("rejects a newer logout during the code exchange", async () => {
    const { useEmhareAuth } = await import("../../composables/useEmhareAuth");
    const auth = useEmhareAuth();
    localStorage.setItem("emhare:explicitSignOut", "old-sign-out");
    oidc.signinCallback.mockImplementationOnce(async () => {
      localStorage.setItem("emhare:explicitSignOut", "new-sign-out");
      return oidc.callbackUser;
    });
    oidc.callbackUser = user({ state: { returnTo: "/student", signOutMarker: "old-sign-out" } });

    await expect(auth.handleCallback()).resolves.toBe("/auth/signed-out?returnTo=%2Fstudent");
    expect(oidc.removeUser).toHaveBeenCalledOnce();
    expect(localStorage.getItem("emhare:explicitSignOut")).toBe("new-sign-out");
    expect(auth.authenticated.value).toBe(false);
  });

  it.each([true, false])(
    "handles a concurrent refresh in another tab, usable token=%s",
    async (usable) => {
      const { useEmhareAuth } = await import("../../composables/useEmhareAuth");
      const auth = useEmhareAuth();
      const expired = user({ expired: true, refresh_token: "rotated-refresh-token" });
      const renewed = user({ access_token: "renewed-in-other-tab" });
      oidc.getUser.mockResolvedValueOnce(expired).mockResolvedValueOnce(usable ? renewed : expired);
      oidc.signinSilent.mockRejectedValueOnce(new Error("Refresh token already used"));

      await expect(auth.loadUser()).resolves.toEqual(usable ? renewed : null);
      expect(oidc.removeUser).not.toHaveBeenCalled();
    },
  );

  it("ignores a profile response and a token renewal that finish after sign-out", async () => {
    const { useEmhareAuth } = await import("../../composables/useEmhareAuth");
    const auth = useEmhareAuth();
    await auth.loadUser();
    let sendProfile!: (value: ReturnType<typeof profile>) => void;
    fetch.mockImplementationOnce(
      () =>
        new Promise<ReturnType<typeof profile>>((resolve) => {
          sendProfile = resolve;
        }),
    );
    const pendingProfile = auth.syncCoreUser();

    await auth.logout();
    oidc.events.addUserLoaded.mock.calls.at(-1)?.[0](user({ access_token: "late-token" }));
    sendProfile(profile());

    expect(await pendingProfile).toBeNull();
    expect(auth.currentUserProfile.value).toBeNull();
    expect(auth.accessToken.value).toBeNull();
  });

  it("ends the session in another open tab when the sign-out marker changes", async () => {
    const { useEmhareAuth } = await import("../../composables/useEmhareAuth");
    const addListener = vi.spyOn(window, "addEventListener");
    const replace = vi.spyOn(window.location, "replace").mockImplementation(() => {});
    try {
      const auth = useEmhareAuth();
      await auth.loadUser();
      const onStorage = addListener.mock.calls.find(
        ([name]) => String(name) === "storage",
      )?.[1] as (event: StorageEvent) => void;
      onStorage(new StorageEvent("storage", { key: "unrelated" }));
      onStorage(new StorageEvent("storage", { key: "emhare:explicitSignOut" }));
      expect(oidc.stopSilentRenew).not.toHaveBeenCalled();
      expect(auth.authenticated.value).toBe(true);

      onStorage(new StorageEvent("storage", { key: "emhare:explicitSignOut", newValue: "logout" }));
      expect(oidc.stopSilentRenew).toHaveBeenCalledOnce();
      expect(replace).toHaveBeenCalledWith("/auth/signed-out?returnTo=%2Fstudent");
      expect(auth.authenticated.value).toBe(false);

      replace.mockClear();
      onStorage(new StorageEvent("storage", { key: "emhare:explicitSignOut", newValue: "again" }));
      expect(replace).not.toHaveBeenCalled();
    } finally {
      addListener.mockRestore();
      replace.mockRestore();
    }
  });

  it("keeps the browser signed out when Keycloak's logout endpoint is unavailable", async () => {
    const { useEmhareAuth } = await import("../../composables/useEmhareAuth");
    const replace = vi.spyOn(window.location, "replace").mockImplementation(() => {});
    try {
      const auth = useEmhareAuth();
      await auth.loadUser();
      oidc.signoutRedirect.mockRejectedValueOnce(new Error("Keycloak unavailable"));
      await auth.logout();
      expect(oidc.removeUser).toHaveBeenCalledOnce();
      expect(replace).toHaveBeenCalledWith("/auth/signed-out?returnTo=%2Fstudent");
      await expect(auth.loadUser()).resolves.toBeNull();
    } finally {
      replace.mockRestore();
    }
  });

  it("uses the current staff route for guarded navigation after sign-out", async () => {
    const { useEmhareAuth } = await import("../../composables/useEmhareAuth");
    const replace = vi.spyOn(window.location, "replace").mockImplementation(() => {});
    try {
      const auth = useEmhareAuth();
      localStorage.setItem("emhare:explicitSignOut", "sign-out");
      await expect(auth.requireUser()).resolves.toBe(false);
      expect(replace).toHaveBeenCalledWith("/auth/signed-out?returnTo=%2Fstudent");
      await auth.signup("/student");
      expect(oidc.signinRedirect).toHaveBeenCalledWith({
        redirectMethod: "assign",
        prompt: "create",
        state: { returnTo: "/student", signOutMarker: "sign-out" },
      });
    } finally {
      replace.mockRestore();
    }
  });

  it("starts recovery when Core rejects a cached identity on a protected route", async () => {
    const { useEmhareAuth } = await import("../../composables/useEmhareAuth");
    const auth = useEmhareAuth();
    fetch.mockRejectedValueOnce({ statusCode: 401 });
    await expect(auth.requireUser("/student/records")).resolves.toBe(false);
    expect(oidc.signinRedirect).toHaveBeenCalledWith({ state: "/student/records" });
  });

  it("keeps a renewed session when a profile request sent with the old token returns 401", async () => {
    const { useEmhareAuth } = await import("../../composables/useEmhareAuth");
    const auth = useEmhareAuth();
    const renewed = user({ access_token: "renewed-token" });
    oidc.currentUser = user({ expired: true, refresh_token: "refresh-token" });
    auth.oidcUser.value = oidc.currentUser;
    auth.currentUserProfile.value = profile();
    oidc.signinSilent.mockResolvedValueOnce(renewed);
    fetch.mockImplementationOnce(async () => {
      auth.oidcUser.value = user({ access_token: "newer-token" });
      throw { statusCode: 401 };
    });
    await expect(auth.syncCoreUser()).resolves.toEqual(profile());
    expect(oidc.removeUser).not.toHaveBeenCalled();
  });

  it("recovers an already-completed OIDC callback from the established session", async () => {
    const { useEmhareAuth } = await import("../../composables/useEmhareAuth");
    const auth = useEmhareAuth();
    oidc.signinCallback.mockRejectedValueOnce(new Error("No matching state found in storage"));
    oidc.currentUser = user({ redirectMethod: "assign", state: "/student/finance" });

    expect(await auth.handleCallback()).toBe("/student/finance");
    expect(oidc.getUser).toHaveBeenCalled();
    expect(fetch).toHaveBeenCalled();
  });

  it("rejects callback recovery for unrelated errors and expired sessions", async () => {
    const { useEmhareAuth } = await import("../../composables/useEmhareAuth");
    const auth = useEmhareAuth();
    const exchangeFailure = new Error("Authorization code exchange failed");
    oidc.signinCallback.mockRejectedValueOnce(exchangeFailure);

    await expect(auth.handleCallback()).rejects.toBe(exchangeFailure);

    const missingState = new Error("No matching state found in storage");
    oidc.signinCallback.mockRejectedValueOnce(missingState);
    oidc.currentUser = user({ expired: true });

    await expect(auth.handleCallback()).rejects.toBe(missingState);
  });

  it("treats an empty callback result as an unauthenticated session", async () => {
    const { useEmhareAuth } = await import("../../composables/useEmhareAuth");
    const auth = useEmhareAuth();
    oidc.callbackUser = undefined;

    expect(await auth.handleCallback()).toBe("/student");
    expect(oidc.signinRedirect).toHaveBeenCalledWith({ state: "/student" });
  });

  it("recognizes operational and system administrator access", async () => {
    const { useEmhareAuth } = await import("../../composables/useEmhareAuth");
    const auth = useEmhareAuth();
    auth.currentUserProfile.value = profile({
      realmRoles: ["communications-author"],
      operationalAccess: true,
      roleAssignments: [],
    });
    expect(auth.operationalAccess.value).toBe(true);
    expect(auth.hasRole("communications-author")).toBe(true);

    auth.currentUserProfile.value = profile({ realmRoles: ["system-admin"] });
    expect(auth.isSystemAdministrator.value).toBe(true);
    expect(auth.hasPermission("ANY_PERMISSION")).toBe(true);
    expect(auth.hasPermissionPrefix("ANY")).toBe(true);
    expect(auth.hasRole("ANY_ROLE")).toBe(true);
  });

  it("covers profile fallbacks, inferred operations access, and guarded failures", async () => {
    const { useEmhareAuth } = await import("../../composables/useEmhareAuth");
    const auth = useEmhareAuth();

    auth.oidcUser.value = user({ profile: { email: "fallback@uz.ac.zw" } });
    expect(auth.displayName.value).toBe("fallback@uz.ac.zw");
    auth.oidcUser.value = user({ profile: {} });
    expect(auth.displayName.value).toBe("Operator");
    auth.currentUserProfile.value = profile({
      realmRoles: [],
      operationalAccess: undefined,
      roleAssignments: [
        { id: "assignment-1", roleId: "role-1", roleCode: "REGISTRY", roleName: "Registry" },
      ],
      effectivePermissionCodes: undefined,
    });
    expect(auth.operationalAccess.value).toBe(true);
    expect(auth.hasPermission("MISSING")).toBe(false);
    expect(auth.hasPermissionPrefix("MISSING")).toBe(false);
    expect(auth.hasRole("missing-role")).toBe(false);

    auth.oidcUser.value = null;
    expect(await auth.syncCoreUser()).toBeNull();
    fetch.mockRejectedValueOnce({ statusCode: 503 });
    auth.oidcUser.value = user();
    await expect(auth.syncCoreUser()).rejects.toEqual({ statusCode: 503 });

    oidc.currentUser = null;
    expect(await auth.requireUser("/student/records")).toBe(false);
    expect(oidc.signinRedirect).toHaveBeenCalledWith({ state: "/student/records" });
  });

  it("reuses stored portal paths and recovers when callback profile synchronization is rejected", async () => {
    const { useEmhareAuth } = await import("../../composables/useEmhareAuth");
    const auth = useEmhareAuth();
    localStorage.setItem("emhare:returnTo", "/student/finance");

    await auth.login("/");
    expect(oidc.signinRedirect).toHaveBeenCalledWith({
      redirectMethod: "assign",
      state: "/student/finance",
    });

    oidc.callbackUser = user({ state: undefined });
    sessionStorage.setItem("emhare:returnTo", "/student/modules");
    fetch.mockRejectedValueOnce({ response: { statusCode: 401 } });
    expect(await auth.handleCallback()).toBe("/student/modules");
    expect(oidc.removeUser).toHaveBeenCalled();
    expect(oidc.signinRedirect).toHaveBeenCalledWith({ state: "/student/modules" });
  });

  it("covers absent profile collections and default login and signup targets", async () => {
    const { useEmhareAuth } = await import("../../composables/useEmhareAuth");
    const auth = useEmhareAuth();
    auth.currentUserProfile.value = {
      ...profile(),
      roleAssignments: [],
      realmRoles: undefined,
      effectivePermissionCodes: undefined,
      operationalAccess: undefined,
    };
    expect([...auth.realmRoles.value]).toEqual([]);
    expect([...auth.localRoleCodes.value]).toEqual([]);
    expect([...auth.effectivePermissionCodes.value]).toEqual([]);
    expect(auth.operationalAccess.value).toBe(false);

    await auth.login();
    expect(oidc.signinRedirect).toHaveBeenCalledWith({
      redirectMethod: "assign",
      state: "/student",
    });
    localStorage.setItem("emhare:returnTo", "/student/finance");
    await auth.signup("/");
    expect(oidc.signinRedirect).toHaveBeenLastCalledWith({
      state: "/student/finance",
      redirectMethod: "assign",
      prompt: "create",
    });

    auth.currentUserProfile.value = profile({
      realmRoles: ["registry-officer"],
      operationalAccess: undefined,
      roleAssignments: [],
    });
    expect(auth.operationalAccess.value).toBe(true);
  });
});
