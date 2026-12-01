package zw.ac.uz.emhare.academicsetup.security;

import java.util.Optional;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;
import zw.ac.uz.emhare.academicsetup.integration.CoreIdentityClient;
import zw.ac.uz.emhare.common.security.EmhareCurrentUser;
import zw.ac.uz.emhare.common.security.EmhareCurrentUserResolver;

/** Enforces Core-owned semantic capabilities at Academic Setup boundaries. @author Tinashe K */
@Component("academicSetupRbac")
public class AcademicSetupRbacGuard {
  private final EmhareCurrentUserResolver currentUserResolver;
  private final CoreIdentityClient coreIdentityClient;

  public AcademicSetupRbacGuard(
      EmhareCurrentUserResolver currentUserResolver, CoreIdentityClient coreIdentityClient) {
    this.currentUserResolver = currentUserResolver;
    this.coreIdentityClient = coreIdentityClient;
  }

  public boolean has(Authentication authentication, String capabilityCode) {
    Optional<EmhareCurrentUser> currentUser =
        currentUserResolver.fromAuthentication(authentication);
    if (currentUser.isEmpty()) return false;
    if (currentUser.get().hasRealmRole("system-admin")) return true;
    return coreIdentityClient.syncCurrentUser(authentication).hasCapability(capabilityCode);
  }
}
