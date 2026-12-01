package zw.ac.uz.emhare.studentrecords.security;

import java.util.Optional;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;
import zw.ac.uz.emhare.common.security.EmhareCurrentUser;
import zw.ac.uz.emhare.common.security.EmhareCurrentUserResolver;
import zw.ac.uz.emhare.studentrecords.integration.CoreIdentityClient;

/**
 * Enforces Core-owned semantic capabilities at Student Records service boundaries. @author Tinashe
 * K
 */
@Component("studentRecordsRbac")
public class StudentRecordsRbacGuard {
  private final EmhareCurrentUserResolver currentUserResolver;
  private final CoreIdentityClient coreIdentityClient;

  public StudentRecordsRbacGuard(
      EmhareCurrentUserResolver currentUserResolver, CoreIdentityClient coreIdentityClient) {
    this.currentUserResolver = currentUserResolver;
    this.coreIdentityClient = coreIdentityClient;
  }

  public boolean has(Authentication authentication, String capabilityCode) {
    Optional<EmhareCurrentUser> currentUser =
        currentUserResolver.fromAuthentication(authentication);
    if (currentUser.isEmpty()) {
      return false;
    }
    if (currentUser.get().hasRealmRole("system-admin")) {
      return true;
    }
    return coreIdentityClient.syncCurrentUser(authentication).hasCapability(capabilityCode);
  }
}
