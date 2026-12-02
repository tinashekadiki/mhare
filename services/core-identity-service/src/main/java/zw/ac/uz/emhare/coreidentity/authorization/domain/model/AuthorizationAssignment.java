package zw.ac.uz.emhare.coreidentity.authorization.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.envers.Audited;
import org.hibernate.type.SqlTypes;
import zw.ac.uz.emhare.common.persistence.AuditableEntity;

/** Time-bound user or Keycloak-group role binding with concrete scope values. @author Tinashe K */
@Audited
@Entity
@SQLRestriction("deleted_at IS NULL")
@Table(name = "authorization_assignments")
public class AuthorizationAssignment extends AuditableEntity {

  @Enumerated(EnumType.STRING)
  @Column(name = "principal_type", nullable = false, length = 20)
  private AuthorizationPrincipalType principalType;

  @Column(name = "principal_reference", nullable = false, length = 200)
  private String principalReference;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "role_bundle_id", nullable = false)
  private AuthorizationRoleBundle roleBundle;

  @ManyToOne(fetch = FetchType.LAZY)
  @JoinColumn(name = "role_version_id")
  private AuthorizationRoleVersion roleVersion;

  @Enumerated(EnumType.STRING)
  @Column(name = "version_policy", nullable = false, length = 20)
  private AuthorizationVersionPolicy versionPolicy;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "scope_bindings", nullable = false, columnDefinition = "jsonb")
  private Map<String, String> scopeBindings;

  @Column(name = "starts_at", nullable = false)
  private Instant startsAt;

  @Column(name = "ends_at")
  private Instant endsAt;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 30)
  private AuthorizationAssignmentStatus status;

  @Column(name = "requested_by_user_id", nullable = false)
  private UUID requestedByUserId;

  @Column(name = "approved_by_user_id")
  private UUID approvedByUserId;

  @Column(name = "approved_at")
  private Instant approvedAt;

  @Column(name = "revoked_by_user_id")
  private UUID revokedByUserId;

  @Column(name = "revoked_at")
  private Instant revokedAt;

  protected AuthorizationAssignment() {}

  public AuthorizationAssignment(
      AuthorizationPrincipalType principalType,
      String principalReference,
      AuthorizationRoleBundle roleBundle,
      AuthorizationRoleVersion roleVersion,
      AuthorizationVersionPolicy versionPolicy,
      Map<String, String> scopeBindings,
      List<AuthorizationRoleVersion.ScopeSlotDefinition> requiredScopeSlots,
      Instant startsAt,
      Instant endsAt,
      UUID requestedByUserId) {
    if (principalType == null || roleBundle == null || versionPolicy == null) {
      throw new IllegalArgumentException(
          "Principal, role bundle, and version policy are required.");
    }
    if (principalReference == null || principalReference.isBlank()) {
      throw new IllegalArgumentException("Principal reference is required.");
    }
    if (requestedByUserId == null) {
      throw new IllegalArgumentException("Requesting administrator is required.");
    }
    if (versionPolicy == AuthorizationVersionPolicy.PINNED && roleVersion == null) {
      throw new IllegalArgumentException("A pinned assignment requires a role version.");
    }
    if (versionPolicy == AuthorizationVersionPolicy.FLOATING && roleVersion != null) {
      throw new IllegalArgumentException(
          "A floating assignment follows the published bundle version.");
    }
    if (startsAt == null || (endsAt != null && !endsAt.isAfter(startsAt))) {
      throw new IllegalArgumentException("Assignment dates are invalid.");
    }
    Map<String, String> normalizedBindings =
        scopeBindings == null ? new LinkedHashMap<>() : new LinkedHashMap<>(scopeBindings);
    if (requiredScopeSlots != null) {
      requiredScopeSlots.stream()
          .filter(AuthorizationRoleVersion.ScopeSlotDefinition::required)
          .forEach(
              slot -> {
                String value = normalizedBindings.get(slot.slotKey());
                if (value == null || value.isBlank()) {
                  throw new IllegalArgumentException(
                      "Required scope binding " + slot.slotKey() + " is missing.");
                }
                validateBinding(slot.scopeType(), value, principalReference);
              });
    }
    this.principalType = principalType;
    this.principalReference = principalReference.trim();
    this.roleBundle = roleBundle;
    this.roleVersion = roleVersion;
    this.versionPolicy = versionPolicy;
    this.scopeBindings = normalizedBindings;
    this.startsAt = startsAt;
    this.endsAt = endsAt;
    this.status = AuthorizationAssignmentStatus.PENDING_APPROVAL;
    this.requestedByUserId = requestedByUserId;
  }

  public void approve(UUID checkerId, Instant now) {
    approve(checkerId, now, false);
  }

  /** ADR-0023: with {@code selfApprovalAllowed}, the requester may approve their own request. */
  public void approve(UUID checkerId, Instant now, boolean selfApprovalAllowed) {
    requirePending();
    if (checkerId == null || (!selfApprovalAllowed && checkerId.equals(requestedByUserId))) {
      throw new IllegalStateException(
          "A different administrator must approve the role assignment.");
    }
    approvedByUserId = checkerId;
    approvedAt = now;
    status = AuthorizationAssignmentStatus.ACTIVE;
  }

  public void reject(UUID checkerId, Instant now) {
    reject(checkerId, now, false);
  }

  public void reject(UUID checkerId, Instant now, boolean selfApprovalAllowed) {
    requirePending();
    if (checkerId == null || (!selfApprovalAllowed && checkerId.equals(requestedByUserId))) {
      throw new IllegalStateException("A different administrator must decide the role assignment.");
    }
    approvedByUserId = checkerId;
    approvedAt = now;
    status = AuthorizationAssignmentStatus.REJECTED;
  }

  public void revoke(UUID actorId, Instant now) {
    if (status != AuthorizationAssignmentStatus.ACTIVE) {
      throw new IllegalStateException("Only an active assignment can be revoked.");
    }
    status = AuthorizationAssignmentStatus.REVOKED;
    revokedByUserId = actorId;
    revokedAt = now;
    endsAt = now;
  }

  public boolean isActiveAt(Instant instant) {
    return status == AuthorizationAssignmentStatus.ACTIVE
        && !startsAt.isAfter(instant)
        && (endsAt == null || endsAt.isAfter(instant));
  }

  public AuthorizationPrincipalType getPrincipalType() {
    return principalType;
  }

  public String getPrincipalReference() {
    return principalReference;
  }

  public AuthorizationRoleBundle getRoleBundle() {
    return roleBundle;
  }

  public AuthorizationRoleVersion getRoleVersion() {
    return roleVersion;
  }

  public AuthorizationVersionPolicy getVersionPolicy() {
    return versionPolicy;
  }

  public Map<String, String> getScopeBindings() {
    return Map.copyOf(scopeBindings);
  }

  public Instant getStartsAt() {
    return startsAt;
  }

  public Instant getEndsAt() {
    return endsAt;
  }

  public AuthorizationAssignmentStatus getStatus() {
    return status;
  }

  public UUID getRequestedByUserId() {
    return requestedByUserId;
  }

  public UUID getApprovedByUserId() {
    return approvedByUserId;
  }

  private void requirePending() {
    if (status != AuthorizationAssignmentStatus.PENDING_APPROVAL) {
      throw new IllegalStateException("Only a pending role assignment can be decided.");
    }
  }

  private static void validateBinding(
      AuthorizationScopeType scopeType, String value, String principalReference) {
    switch (scopeType) {
      case INSTITUTION -> {
        if (!"INSTITUTION".equals(value)) {
          throw new IllegalArgumentException("Institution scope must bind to INSTITUTION.");
        }
      }
      case ACADEMIC_UNIT -> {
        try {
          UUID.fromString(value);
        } catch (IllegalArgumentException exception) {
          throw new IllegalArgumentException("Academic-unit scope must bind to a UUID.", exception);
        }
      }
      case SELF -> {
        if (!"SELF".equals(value) && !principalReference.equals(value)) {
          throw new IllegalArgumentException("Self scope must bind to SELF or the principal.");
        }
      }
    }
  }
}
