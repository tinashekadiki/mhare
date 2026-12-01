package zw.ac.uz.emhare.coreidentity.authorization.infrastructure.persistence;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import zw.ac.uz.emhare.coreidentity.authorization.EffectiveGrantProjection;

/**
 * Read model for resolving effective user and Keycloak-group capability grants. @author Tinashe K
 */
public interface AuthorizationAssignmentGrantQuery {
  List<EffectiveGrantProjection> findEffectiveGrants(
      String userReference, Set<String> groupReferences, Instant asOf);
}
