package zw.ac.uz.emhare.admissions.security;

import java.util.Optional;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;
import zw.ac.uz.emhare.admissions.integration.CoreIdentityClient;
import zw.ac.uz.emhare.common.security.EmhareCurrentUser;
import zw.ac.uz.emhare.common.security.EmhareCurrentUserResolver;

@Component("admissionsRbac")
public class AdmissionsRbacGuard {

  private final EmhareCurrentUserResolver currentUserResolver;
  private final CoreIdentityClient coreIdentityClient;

  public AdmissionsRbacGuard(
      EmhareCurrentUserResolver currentUserResolver, CoreIdentityClient coreIdentityClient) {
    this.currentUserResolver = currentUserResolver;
    this.coreIdentityClient = coreIdentityClient;
  }

  public boolean has(Authentication authentication, String permissionCode) {
    Optional<EmhareCurrentUser> currentUser =
        currentUserResolver.fromAuthentication(authentication);
    if (currentUser.isEmpty()) {
      return false;
    }
    if (currentUser.get().hasRealmRole("system-admin")) {
      return true;
    }
    return coreIdentityClient.syncCurrentUser(authentication).hasCapability(permissionCode);
  }
}
