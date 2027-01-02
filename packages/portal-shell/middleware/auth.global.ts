import { inferPortalKind } from "@emhare/portal-shell/utils/portal-routing";
import { publicMountPath } from "@emhare/portal-shell/utils/public-path";
export default defineNuxtRouteMiddleware(async (to) => {
  if (to.path === "/auth/callback" || to.path === "/auth/redirect" || to.meta.public === true) {
    return;
  }
  if (import.meta.server) {
    return;
  }
  const auth = useEmhareAuth();
  if (to.meta.applicantLanding === true && !(await auth.loadUser())) return;
  const isAuthenticated = await auth.requireUser(
    publicMountPath() ? useRouter().resolve(to.fullPath).href : to.fullPath,
  );
  if (!isAuthenticated || !(await auth.checkPortal(inferPortalKind(window.location)))) {
    return abortNavigation();
  }
});
