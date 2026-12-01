package zw.ac.uz.emhare.coreidentity.authorization;

import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationScopeType;

/**
 * Application-owned effective access; Keycloak is only a projection of this result. @author Tinashe
 * K
 */
public record EffectiveAccessSummary(
    UUID userId,
    List<EffectiveCapabilityGrant> grants,
    List<EffectiveAccessConflict> conflicts,
    long permissionEpoch) {

  public EffectiveAccessSummary {
    grants = grants == null ? List.of() : List.copyOf(grants);
    conflicts = conflicts == null ? List.of() : List.copyOf(conflicts);
  }

  public Set<String> capabilityCodes() {
    Set<String> codes = new TreeSet<>();
    grants.forEach(grant -> codes.add(grant.capabilityCode()));
    return Set.copyOf(codes);
  }

  public boolean allows(
      String capabilityCode, AuthorizationScopeType scopeType, UUID requestedScopeId) {
    return grants.stream()
        .anyMatch(grant -> grant.allows(capabilityCode, scopeType, requestedScopeId));
  }
}
