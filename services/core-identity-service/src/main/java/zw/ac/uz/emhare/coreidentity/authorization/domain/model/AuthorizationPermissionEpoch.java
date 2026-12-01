package zw.ac.uz.emhare.coreidentity.authorization.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.envers.Audited;
import zw.ac.uz.emhare.common.persistence.AuditableEntity;

/** Monotonic invalidation marker for effective-access caches and sessions. @author Tinashe K */
@Audited
@Entity
@SQLRestriction("deleted_at IS NULL")
@Table(
    name = "authorization_permission_epochs",
    uniqueConstraints =
        @UniqueConstraint(
            name = "uk_authorization_permission_epoch",
            columnNames = {"principal_type", "principal_reference"}))
public class AuthorizationPermissionEpoch extends AuditableEntity {

  @Column(name = "principal_type", nullable = false, length = 20)
  private String principalType;

  @Column(name = "principal_reference", nullable = false, length = 200)
  private String principalReference;

  @Column(name = "permission_epoch", nullable = false)
  private long permissionEpoch;

  protected AuthorizationPermissionEpoch() {}

  public AuthorizationPermissionEpoch(String principalType, String principalReference) {
    this.principalType = requireText(principalType, "Principal type");
    this.principalReference = requireText(principalReference, "Principal reference");
    this.permissionEpoch = 1;
  }

  public void increment() {
    permissionEpoch++;
  }

  public String getPrincipalType() {
    return principalType;
  }

  public String getPrincipalReference() {
    return principalReference;
  }

  public long getPermissionEpoch() {
    return permissionEpoch;
  }

  private static String requireText(String value, String label) {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException(label + " is required.");
    }
    return value.trim();
  }
}
