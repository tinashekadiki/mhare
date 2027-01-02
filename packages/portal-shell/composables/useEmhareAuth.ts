import { mountedPublicPath } from "@emhare/portal-shell/utils/public-path";
import { gatewayFetch } from "@emhare/portal-shell/utils/gateway";
import type { SigninRedirectArgs, User, UserManager, UserManagerSettings } from "oidc-client-ts";
import {
  inferPortalKind,
  portalCallbackPath,
  portalDestinationUrl,
  portalSignInFragment,
  sanitizePortalReturnPath,
} from "@emhare/portal-shell/utils/portal-routing";

type CoreUserSummary = {
  id: string;
  keycloakUserId: string;
  username: string;
  email: string;
  displayName: string;
  status: string;
  phoneNumber?: string | null;
  lastLoginAt?: string | null;
};

import { assignedPortal } from "@emhare/portal-shell/utils/portal-access";
type CoreCurrentUserProfile = {
  portalAccess?: string;
  portalApprovalPending?: boolean;
  user: CoreUserSummary;
  roleAssignments: Array<{
    id: string;
    roleId: string;
    roleCode: string;
    roleName: string;
    academicUnitId?: string;
    startsAt?: string | null;
    endsAt?: string | null;
  }>;
  realmRoles?: string[];
  effectivePermissionCodes?: string[];
  operationalAccess?: boolean;
  institutionBrandingJson?: string;
};

const OPERATIONAL_REALM_ROLES = new Set([
  "system-admin",
  "academic-admin",
  "admissions-officer",
  "finance-officer",
  "registry-officer",
  "exams-officer",
  "exam-invigilator",
  "accommodation-officer",
  "dining-officer",
  "notifications-officer",
  "communications-author",
  "communications-approver",
]);
const SELF_SERVICE_ROLE_CODES = new Set(["APPLICANT", "STUDENT"]);

const RETURN_PATH_KEY = "emhare:returnTo";
const SIGN_OUT_KEY = "emhare:explicitSignOut";

let authUserManager: Promise<UserManager> | undefined;
let sessionRenewal: Promise<User | null> | undefined;
let signOutPending = false;
let signInRedirectPromise: Promise<void> | undefined;
let signInCallbackPromise: Promise<User | null> | undefined;
let rejectedSessionRecoveryPromise: Promise<void> | undefined;

type HttpErrorResponse = {
  status?: number;
  statusCode?: number;
};

type HttpError = {
  status?: number;
  statusCode?: number;
  response?: HttpErrorResponse;
};

function httpStatus(error: unknown) {
  const httpError = error as HttpError;
  return (
    httpError?.response?.status ??
    httpError?.response?.statusCode ??
    httpError?.status ??
    httpError?.statusCode
  );
}

function isAlreadyCompletedCallback(error: unknown) {
  return error instanceof Error && error.message.includes("No matching state found in storage");
}

// A password or verification link may finish in another tab. Read the original
// OIDC request without consuming it; signinCallback still validates the exchange.
async function matchesPendingSignIn(manager: UserManager, signOutMarker: string) {
  const { OidcClient } = await import("oidc-client-ts");
  const client = new OidcClient(manager.settings, manager.metadataService);
  try {
    const { state } = await client.readSigninResponseState(window.location.href);
    const data = state.data as { signOutMarker?: string } | undefined;
    return (
      state.redirect_uri === manager.settings.redirect_uri && data?.signOutMarker === signOutMarker
    );
  } catch {
    return false;
  }
}

async function completeSignInCallback(manager: UserManager): Promise<User | null> {
  if (!signInCallbackPromise) {
    signInCallbackPromise = manager
      .signinCallback()
      .then((callbackUser) => callbackUser ?? null)
      .catch(async (error: unknown) => {
        if (!isAlreadyCompletedCallback(error)) {
          throw error;
        }
        const establishedUser = await manager.getUser();
        if (!establishedUser || establishedUser.expired) {
          throw error;
        }
        return establishedUser;
      });
  }
  const currentCallbackPromise = signInCallbackPromise;
  try {
    return await currentCallbackPromise;
  } finally {
    if (signInCallbackPromise === currentCallbackPromise) {
      signInCallbackPromise = undefined;
    }
  }
}

function publicEnv(name: string, fallback: string) {
  const env = (import.meta as unknown as { env?: Record<string, string | undefined> }).env;
  // Vite exposes only VITE_-prefixed variables to the browser, so NUXT_PUBLIC_X is also read as VITE_EMHARE_X.
  const viteName = name.replace(/^NUXT_PUBLIC_/, "VITE_EMHARE_");
  return env?.[name] ?? env?.[viteName] ?? fallback;
}

function browserOrigin() {
  if (import.meta.server) {
    return "http://localhost:3000";
  }
  return window.location.origin;
}

async function createUserManager() {
  const { UserManager, WebStorageStateStore } = await import("oidc-client-ts");
  const origin = browserOrigin();
  const portalKind = inferPortalKind(window.location);
  const settings: UserManagerSettings = {
    authority: publicEnv("NUXT_PUBLIC_OIDC_ISSUER", "http://localhost:8099/realms/emhare"),
    client_id: publicEnv("NUXT_PUBLIC_OIDC_CLIENT_ID", "emhare-web"),
    redirect_uri: `${origin}${portalCallbackPath(portalKind, window.location)}`,
    post_logout_redirect_uri: origin + mountedPublicPath("/"),
    response_type: "code",
    scope: "openid profile email",
    automaticSilentRenew: !localStorage.getItem(SIGN_OUT_KEY),
    userStore: new WebStorageStateStore({ store: window.localStorage }),
  };
  return new UserManager(settings);
}

function signedOutPath(returnTo?: string) {
  const location = window.location;
  const portalKind = inferPortalKind(location);
  const path = portalCallbackPath(portalKind, location).replace(/callback$/, "signed-out");
  const target = sanitizePortalReturnPath(returnTo, location.origin, portalKind, location);
  return `${path}?${new URLSearchParams({ returnTo: target })}`;
}

function renewExpiredSession(manager: UserManager) {
  sessionRenewal ??= manager
    .signinSilent()
    .catch(async () => {
      // Another tab can rotate the refresh token while this request is in flight.
      const latestUser = await manager.getUser();
      return latestUser?.expired ? null : latestUser;
    })
    .finally(() => {
      sessionRenewal = undefined;
    });
  return sessionRenewal;
}

export function useEmhareAuth() {
  const oidcUser = useState<User | null>("emhare-oidc-user", () => null);
  const currentUserProfile = useState<CoreCurrentUserProfile | null>(
    "emhare-core-user-profile",
    () => null,
  );
  const loading = useState("emhare-auth-loading", () => false);

  const authenticated = computed(() => Boolean(oidcUser.value && !oidcUser.value.expired));
  const accessToken = computed(() => oidcUser.value?.access_token ?? null);
  const displayName = computed(
    () =>
      currentUserProfile.value?.user.displayName ??
      oidcUser.value?.profile.name ??
      oidcUser.value?.profile.email ??
      "Operator",
  );
  const realmRoles = computed(() => new Set(currentUserProfile.value?.realmRoles ?? []));
  const localRoleCodes = computed(
    () =>
      new Set(
        currentUserProfile.value?.roleAssignments.map((assignment) => assignment.roleCode) ?? [],
      ),
  );
  const effectivePermissionCodes = computed(
    () => new Set(currentUserProfile.value?.effectivePermissionCodes ?? []),
  );
  const isSystemAdministrator = computed(() => realmRoles.value.has("system-admin"));
  function isCurrentActor(actorId?: string | null) {
    const user = currentUserProfile.value?.user;
    return Boolean(actorId && user && (actorId === user.id || actorId === user.keycloakUserId));
  }
  function canCheckRecord(...priorActors: Array<string | null | undefined>) {
    return (
      Boolean(currentUserProfile.value) &&
      (isSystemAdministrator.value || !priorActors.some(isCurrentActor))
    );
  }
  const operationalAccess = computed(() => {
    if (currentUserProfile.value?.portalAccess !== undefined)
      return assignedPortal(currentUserProfile.value.portalAccess) === "staff";
    if (currentUserProfile.value?.operationalAccess !== undefined) {
      return currentUserProfile.value.operationalAccess;
    }
    return (
      [...realmRoles.value].some((role) => OPERATIONAL_REALM_ROLES.has(role)) ||
      Boolean(
        currentUserProfile.value?.roleAssignments.some(
          (assignment) => !SELF_SERVICE_ROLE_CODES.has(assignment.roleCode),
        ),
      )
    );
  });

  function hasPermission(permissionCode: string) {
    return isSystemAdministrator.value || effectivePermissionCodes.value.has(permissionCode);
  }

  function hasRole(roleCode: string) {
    if (isSystemAdministrator.value) {
      return true;
    }
    const normalizedRoleCode = roleCode.trim().toUpperCase().replaceAll("-", "_");
    const realmRoleCode = normalizedRoleCode.toLowerCase().replaceAll("_", "-");
    return localRoleCodes.value.has(normalizedRoleCode) || realmRoles.value.has(realmRoleCode);
  }

  function hasPermissionPrefix(permissionPrefix: string) {
    if (isSystemAdministrator.value) {
      return true;
    }
    return [...effectivePermissionCodes.value].some((permissionCode) =>
      permissionCode.startsWith(permissionPrefix),
    );
  }

  function redirectToAssignedPortal() {
    if (import.meta.server) return;
    const portal = assignedPortal(currentUserProfile.value?.portalAccess);
    if (!portal) {
      const callback = portalCallbackPath(inferPortalKind(window.location), window.location);
      window.location.replace(callback.replace(/callback$/, "access"));
      return;
    }
    window.location.replace(portalDestinationUrl(portal));
  }

  async function checkPortal(expected: "staff" | "applicant" | "student") {
    const profile = await syncCoreUser();
    if (assignedPortal(profile?.portalAccess) === expected) return true;
    if (
      expected === "staff" &&
      profile?.portalAccess === undefined &&
      profile?.operationalAccess === true
    )
      return true;
    redirectToAssignedPortal();
    return false;
  }

  function clearSessionState() {
    currentUserProfile.value = null;
    oidcUser.value = null;
  }

  function userManager() {
    authUserManager ??= createUserManager().then((manager) => {
      manager.events.addUserLoaded((user) => {
        if (!localStorage.getItem(SIGN_OUT_KEY)) {
          oidcUser.value = user;
        }
      });
      window.addEventListener("storage", (event) => {
        if (event.key !== SIGN_OUT_KEY || !event.newValue) return;
        manager.stopSilentRenew();
        const wasSignedIn = Boolean(oidcUser.value);
        clearSessionState();
        if (wasSignedIn) {
          window.location.replace(signedOutPath(window.location.pathname + window.location.search));
        }
      });
      return manager;
    });
    return authUserManager;
  }

  async function loadUser() {
    if (import.meta.server) return null;
    if (localStorage.getItem(SIGN_OUT_KEY)) {
      clearSessionState();
      return null;
    }
    const manager = await userManager();
    let user = await manager.getUser();
    if (user?.expired && user.refresh_token && !localStorage.getItem(SIGN_OUT_KEY)) {
      user = await renewExpiredSession(manager);
    }
    if (!user || user.expired || localStorage.getItem(SIGN_OUT_KEY)) {
      clearSessionState();
      return null;
    }
    oidcUser.value = user;
    return user;
  }

  async function beginSignIn(
    returnTo?: string,
    intent?: "login" | "create",
    redirectMethod?: SigninRedirectArgs["redirectMethod"],
  ) {
    if (import.meta.server) return;
    const signOutMarker = localStorage.getItem(SIGN_OUT_KEY);
    if (signOutMarker && !intent) {
      if (!signOutPending) {
        window.location.replace(
          signedOutPath(returnTo || window.location.pathname + window.location.search),
        );
      }
      return;
    }

    if (!signInRedirectPromise) {
      signInRedirectPromise = (async () => {
        const location = window.location;
        const portalKind = inferPortalKind(location);
        const requestedTarget = returnTo || location.pathname + location.search;
        const previousTarget = localStorage.getItem(RETURN_PATH_KEY);
        const candidate =
          requestedTarget === "/" && previousTarget ? previousTarget : requestedTarget;
        const targetPath = sanitizePortalReturnPath(
          candidate,
          location.origin,
          portalKind,
          location,
        );
        const manager = await userManager();
        if (signOutMarker !== localStorage.getItem(SIGN_OUT_KEY) || signOutPending) return;

        const args: SigninRedirectArgs = { state: targetPath };
        if (redirectMethod) args.redirectMethod = redirectMethod;
        if (intent === "create") args.prompt = "create";
        if (signOutMarker) {
          args.state = { returnTo: targetPath, signOutMarker };
          if (intent === "login") args.prompt = "login";
        }
        sessionStorage.setItem(RETURN_PATH_KEY, targetPath);
        localStorage.setItem(RETURN_PATH_KEY, targetPath);
        await manager.signinRedirect(args);
      })();
    }
    try {
      await signInRedirectPromise;
    } finally {
      signInRedirectPromise = undefined;
    }
  }

  // Keep the public page in history when a user opens sign-in or registration from it.
  function login(returnTo?: string) {
    return beginSignIn(returnTo, "login", "assign");
  }

  function signup(returnTo?: string) {
    return beginSignIn(returnTo, "create", "assign");
  }

  async function logout() {
    if (import.meta.server || signOutPending) return;
    signOutPending = true;
    localStorage.setItem(SIGN_OUT_KEY, crypto.randomUUID());
    localStorage.removeItem(RETURN_PATH_KEY);
    sessionStorage.removeItem(RETURN_PATH_KEY);
    const idToken = oidcUser.value?.id_token;
    clearSessionState();
    const manager = await userManager();
    manager.stopSilentRenew();
    try {
      await manager.signoutRedirect({ id_token_hint: idToken });
    } catch {
      await manager.removeUser();
      window.location.replace(signedOutPath("/"));
    } finally {
      signOutPending = false;
    }
  }

  async function discardRejectedSession() {
    if (import.meta.server || localStorage.getItem(SIGN_OUT_KEY)) return;
    clearSessionState();
    await (await userManager()).removeUser();
  }

  async function restartLogin(returnTo?: string) {
    if (import.meta.server || localStorage.getItem(SIGN_OUT_KEY)) return;
    if (!rejectedSessionRecoveryPromise) {
      rejectedSessionRecoveryPromise = (async () => {
        await discardRejectedSession();
        await beginSignIn(returnTo);
      })();
    }
    try {
      await rejectedSessionRecoveryPromise;
    } finally {
      rejectedSessionRecoveryPromise = undefined;
    }
  }

  async function handleCallback() {
    if (import.meta.server) {
      return "/";
    }
    const signOutMarker = localStorage.getItem(SIGN_OUT_KEY);
    loading.value = true;
    try {
      const manager = await userManager();
      if (signOutMarker && !(await matchesPendingSignIn(manager, signOutMarker))) {
        return signedOutPath();
      }
      const user = await completeSignInCallback(manager);
      const latestSignOutMarker = localStorage.getItem(SIGN_OUT_KEY);
      const callbackState = user?.state as
        string | { returnTo?: string; signOutMarker?: string } | undefined;
      if (latestSignOutMarker) {
        if (
          typeof callbackState !== "object" ||
          callbackState.signOutMarker !== latestSignOutMarker
        ) {
          await manager.removeUser();
          return signedOutPath();
        }
        localStorage.removeItem(SIGN_OUT_KEY);
        manager.startSilentRenew();
      }
      oidcUser.value = user;
      const returnTo = sanitizePortalReturnPath(
        (typeof callbackState === "string" ? callbackState : callbackState?.returnTo) ||
          sessionStorage.getItem(RETURN_PATH_KEY) ||
          localStorage.getItem(RETURN_PATH_KEY),
        window.location.origin,
        inferPortalKind(window.location),
        window.location,
      );
      const currentProfile = await syncCoreUser();
      if (!currentProfile) {
        await beginSignIn(returnTo);
        return returnTo;
      }
      sessionStorage.removeItem(RETURN_PATH_KEY);
      localStorage.removeItem(RETURN_PATH_KEY);
      return returnTo;
    } finally {
      loading.value = false;
    }
  }

  async function syncCoreUser() {
    if (oidcUser.value?.expired) await loadUser();
    const token = accessToken.value;
    if (!token) {
      currentUserProfile.value = null;
      return null;
    }
    try {
      const profile = await gatewayFetch<CoreCurrentUserProfile>("/api/core/me", {
        headers: { Authorization: `Bearer ${token}` },
      });
      if (!profile?.user || !Array.isArray(profile.roleAssignments)) {
        throw new Error("The profile service returned an invalid user profile.");
      }
      if (!oidcUser.value || localStorage.getItem(SIGN_OUT_KEY)) return null;
      currentUserProfile.value = profile;
      return currentUserProfile.value;
    } catch (error) {
      if (httpStatus(error) === 401) {
        if (token !== accessToken.value) return currentUserProfile.value;
        await discardRejectedSession();
        return null;
      }
      throw error;
    }
  }

  async function requireUser(returnTo?: string) {
    const user = await loadUser();
    if (!user) {
      if (returnTo?.endsWith(portalSignInFragment)) {
        // Back from Keycloak should skip this protected entry and return to the portal chooser.
        await beginSignIn(returnTo.slice(0, -portalSignInFragment.length), "login", "replace");
      } else {
        await beginSignIn(returnTo);
      }
      return false;
    }
    if (!currentUserProfile.value) {
      const currentProfile = await syncCoreUser();
      if (!currentProfile) {
        await beginSignIn(returnTo);
        return false;
      }
    }
    return true;
  }

  return {
    oidcUser,
    currentUserProfile,
    authenticated,
    accessToken,
    displayName,
    realmRoles,
    localRoleCodes,
    effectivePermissionCodes,
    isSystemAdministrator,
    isCurrentActor,
    canCheckRecord,
    operationalAccess,
    loading,
    loadUser,
    login,
    signup,
    logout,
    handleCallback,
    syncCoreUser,
    restartLogin,
    requireUser,
    hasPermission,
    hasRole,
    hasPermissionPrefix,
    checkPortal,
    redirectToAssignedPortal,
  };
}
