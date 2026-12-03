package zw.ac.uz.emhare.common.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.MappedSuperclass;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.envers.Audited;
import org.hibernate.type.SqlTypes;
import org.springframework.security.core.context.SecurityContextHolder;
import zw.ac.uz.emhare.common.security.EmhareCurrentUser;
import zw.ac.uz.emhare.common.security.EmhareCurrentUserResolver;

/**
 * A governed record retaining the authenticated Sysadmin for each self-decision. @author Tinashe K
 */
@Audited
@MappedSuperclass
public abstract class MakerCheckerEntity extends AuditableEntity {
  private static final EmhareCurrentUserResolver CURRENT_USER = new EmhareCurrentUserResolver();

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "sysadmin_decisions", nullable = false, columnDefinition = "jsonb")
  private Map<String, UUID> sysadminDecisions = new LinkedHashMap<>();

  private static Optional<EmhareCurrentUser> authenticatedUser() {
    var authentication = SecurityContextHolder.getContext().getAuthentication();
    if (authentication == null || !authentication.isAuthenticated()) return Optional.empty();
    return CURRENT_USER.fromAuthentication(authentication);
  }

  public static boolean canOverrideMakerChecker(UUID actor) {
    return authenticatedUser().filter(user -> permitsOverride(user, actor)).isPresent();
  }

  private static boolean permitsOverride(EmhareCurrentUser user, UUID actor) {
    return actor != null && actor.equals(user.auditUserId()) && user.hasRealmRole("system-admin");
  }

  private enum DecisionAccess {
    DENIED,
    INDEPENDENT,
    SYSADMIN_OVERRIDE
  }

  private static DecisionAccess decisionAccess(UUID actor, UUID... priorActors) {
    if (actor == null) return DecisionAccess.DENIED;
    var participants = Arrays.asList(priorActors);
    var user = authenticatedUser();
    // Older decisions can store the Keycloak subject before a local audit ID was assigned.
    boolean ownRecord =
        participants.contains(actor)
            || user.filter(current -> actor.equals(current.auditUserId()))
                .map(EmhareCurrentUser::keycloakUserId)
                .filter(participants::contains)
                .isPresent();
    if (!ownRecord) return DecisionAccess.INDEPENDENT;
    return user.filter(current -> permitsOverride(current, actor)).isPresent()
        ? DecisionAccess.SYSADMIN_OVERRIDE
        : DecisionAccess.DENIED;
  }

  protected static boolean canDecide(UUID actor, UUID... priorActors) {
    return decisionAccess(actor, priorActors) != DecisionAccess.DENIED;
  }

  protected boolean recordDecisionIfAllowed(String decision, UUID actor, UUID... priorActors) {
    switch (decisionAccess(actor, priorActors)) {
      case DENIED -> {
        return false;
      }
      case SYSADMIN_OVERRIDE -> sysadminDecisions.put(decision, actor);
      case INDEPENDENT -> clearDecisionOverride(decision);
    }
    return true;
  }

  protected void requireDecisionActor(
      String decision, UUID actor, String message, UUID... priorActors) {
    if (!recordDecisionIfAllowed(decision, actor, priorActors))
      throw new IllegalStateException(message);
  }

  protected void clearDecisionOverride(String decision) {
    sysadminDecisions.remove(decision);
  }

  public Map<String, UUID> getSysadminDecisions() {
    return sysadminDecisions == null ? Map.of() : Map.copyOf(sysadminDecisions);
  }
}
