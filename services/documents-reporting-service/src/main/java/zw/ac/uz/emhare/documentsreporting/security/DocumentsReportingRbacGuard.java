package zw.ac.uz.emhare.documentsreporting.security;

import java.util.Optional;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;
import zw.ac.uz.emhare.common.security.EmhareCurrentUser;
import zw.ac.uz.emhare.common.security.EmhareCurrentUserResolver;
import zw.ac.uz.emhare.documentsreporting.integration.CoreIdentityClient;

/** Enforces Core-owned semantic capabilities for official documents. @author Tinashe K */
@Component("documentsRbac")
public class DocumentsReportingRbacGuard {
  private final EmhareCurrentUserResolver currentUserResolver;
  private final CoreIdentityClient coreIdentityClient;

  public DocumentsReportingRbacGuard(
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
