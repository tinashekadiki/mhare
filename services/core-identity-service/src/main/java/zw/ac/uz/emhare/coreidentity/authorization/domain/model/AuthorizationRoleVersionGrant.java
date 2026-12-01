package zw.ac.uz.emhare.coreidentity.authorization.domain.model;

import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.envers.Audited;
import zw.ac.uz.emhare.common.persistence.AuditableEntity;

/** Semantic capability attached to one named scope slot in a role version. @author Tinashe K */
@Audited
@Entity
@SQLRestriction("deleted_at IS NULL")
@Table(
    name = "authorization_role_version_grants",
    uniqueConstraints =
        @UniqueConstraint(
            name = "uk_authorization_role_grants",
            columnNames = {"role_version_id", "capability_id", "scope_slot_id"}))
public class AuthorizationRoleVersionGrant extends AuditableEntity {

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "role_version_id", nullable = false)
  private AuthorizationRoleVersion roleVersion;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "capability_id", nullable = false)
  private AuthorizationCapability capability;

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "scope_slot_id", nullable = false)
  private AuthorizationRoleScopeSlot scopeSlot;

  protected AuthorizationRoleVersionGrant() {}

  public AuthorizationRoleVersionGrant(
      AuthorizationRoleVersion roleVersion,
      AuthorizationCapability capability,
      AuthorizationRoleScopeSlot scopeSlot) {
    if (roleVersion == null || capability == null || scopeSlot == null) {
      throw new IllegalArgumentException("Role version, capability, and scope slot are required.");
    }
    if (!capability.isAssignable()) {
      throw new IllegalArgumentException("Capability " + capability.getCode() + " is retired.");
    }
    if (!capability.allows(scopeSlot.getScopeType())) {
      throw new IllegalArgumentException(
          "Capability "
              + capability.getCode()
              + " does not allow "
              + scopeSlot.getScopeType()
              + " scope.");
    }
    this.roleVersion = roleVersion;
    this.capability = capability;
    this.scopeSlot = scopeSlot;
  }

  public AuthorizationRoleVersion getRoleVersion() {
    return roleVersion;
  }

  public AuthorizationCapability getCapability() {
    return capability;
  }

  public AuthorizationRoleScopeSlot getScopeSlot() {
    return scopeSlot;
  }
}
