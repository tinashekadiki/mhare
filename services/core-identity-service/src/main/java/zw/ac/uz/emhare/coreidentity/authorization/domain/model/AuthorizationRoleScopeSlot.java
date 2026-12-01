package zw.ac.uz.emhare.coreidentity.authorization.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.envers.Audited;
import zw.ac.uz.emhare.common.persistence.AuditableEntity;

/** Named scope placeholder resolved only when the role is assigned. @author Tinashe K */
@Audited
@Entity
@SQLRestriction("deleted_at IS NULL")
@Table(
    name = "authorization_role_scope_slots",
    uniqueConstraints =
        @UniqueConstraint(
            name = "uk_authorization_role_scope_slots_key",
            columnNames = {"role_version_id", "slot_key"}))
public class AuthorizationRoleScopeSlot extends AuditableEntity {

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "role_version_id", nullable = false)
  private AuthorizationRoleVersion roleVersion;

  @Column(name = "slot_key", nullable = false, length = 80)
  private String slotKey;

  @Enumerated(EnumType.STRING)
  @Column(name = "scope_type", nullable = false, length = 30)
  private AuthorizationScopeType scopeType;

  @Column(name = "is_required", nullable = false)
  private boolean required;

  @Column(length = 500)
  private String description;

  protected AuthorizationRoleScopeSlot() {}

  public AuthorizationRoleScopeSlot(
      AuthorizationRoleVersion roleVersion,
      String slotKey,
      AuthorizationScopeType scopeType,
      boolean required,
      String description) {
    if (roleVersion == null || scopeType == null) {
      throw new IllegalArgumentException("Role version and scope type are required.");
    }
    if (slotKey == null || slotKey.isBlank()) {
      throw new IllegalArgumentException("Scope slot key is required.");
    }
    this.roleVersion = roleVersion;
    this.slotKey = slotKey.trim();
    this.scopeType = scopeType;
    this.required = required;
    this.description = description == null || description.isBlank() ? null : description.trim();
  }

  public AuthorizationRoleVersion getRoleVersion() {
    return roleVersion;
  }

  public String getSlotKey() {
    return slotKey;
  }

  public AuthorizationScopeType getScopeType() {
    return scopeType;
  }

  public boolean isRequired() {
    return required;
  }

  public String getDescription() {
    return description;
  }
}
