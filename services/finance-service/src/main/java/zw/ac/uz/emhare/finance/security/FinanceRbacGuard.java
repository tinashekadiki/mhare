package zw.ac.uz.emhare.finance.security;

import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;
import zw.ac.uz.emhare.common.security.EmhareCurrentUserResolver;
import zw.ac.uz.emhare.finance.integration.CoreIdentityClient;

/** Enforces Core-composed semantic capabilities at Finance boundaries. @author Tinashe K */
@Component("financeRbac")
public class FinanceRbacGuard {
  private final EmhareCurrentUserResolver users;
  private final CoreIdentityClient core;

  public FinanceRbacGuard(EmhareCurrentUserResolver users, CoreIdentityClient core) {
    this.users = users;
    this.core = core;
  }

  public boolean has(Authentication authentication, String capability) {
    var user = users.fromAuthentication(authentication);
    if (user.isEmpty()) return false;
    if (user.get().hasRealmRole("system-admin")) return true;
    return core.syncCurrentUser(authentication).hasCapability(capability);
  }
}
