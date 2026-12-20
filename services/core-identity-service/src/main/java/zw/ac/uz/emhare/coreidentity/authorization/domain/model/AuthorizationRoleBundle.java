package zw.ac.uz.emhare.coreidentity.authorization.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.util.Locale;
import java.util.UUID;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.envers.Audited;
import zw.ac.uz.emhare.common.persistence.AuditableEntity;

/**
 * Stable role identity whose published contents are held in immutable versions. @author Tinashe K
 */
@Audited
@Entity
@org.hibernate.annotations.BatchSize(size = 100)
@SQLRestriction("deleted_at IS NULL")
@Table(
    name = "authorization_role_bundles",
    uniqueConstraints =
        @UniqueConstraint(name = "uk_authorization_role_bundles_code", columnNames = "code"))
public class AuthorizationRoleBundle extends AuditableEntity {

  @Column(nullable = false, length = 100)
  private String code;

  @Column(nullable = false, length = 180)
  private String name;

  @Column(length = 1000)
  private String description;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 30)
  private AuthorizationRoleStatus status;

  @Column(name = "is_system_managed", nullable = false)
  private boolean systemManaged;

  @Column(name = "current_published_version_id")
  private UUID currentPublishedVersionId;

  protected AuthorizationRoleBundle() {}

  public AuthorizationRoleBundle(
      String code, String name, String description, boolean systemManaged) {
    this.code = normalizeCode(code);
    this.name = requireText(name, "Role name");
    this.description = normalizeOptional(description);
    this.status = AuthorizationRoleStatus.DRAFT;
    this.systemManaged = systemManaged;
  }

  public void updateDraftMetadata(String newName, String newDescription) {
    if (status == AuthorizationRoleStatus.RETIRED) {
      throw new IllegalStateException("A retired role bundle cannot be changed.");
    }
    name = requireText(newName, "Role name");
    description = normalizeOptional(newDescription);
  }

  public void publish(UUID publishedVersionId) {
    if (publishedVersionId == null) {
      throw new IllegalArgumentException("Published version id is required.");
    }
    currentPublishedVersionId = publishedVersionId;
    status = AuthorizationRoleStatus.PUBLISHED;
  }

  public void retire() {
    status = AuthorizationRoleStatus.RETIRED;
  }

  public String getCode() {
    return code;
  }

  public String getName() {
    return name;
  }

  public String getDescription() {
    return description;
  }

  public AuthorizationRoleStatus getStatus() {
    return status;
  }

  public boolean isSystemManaged() {
    return systemManaged;
  }

  public UUID getCurrentPublishedVersionId() {
    return currentPublishedVersionId;
  }

  private static String normalizeCode(String value) {
    return requireText(value, "Role code")
        .toUpperCase(Locale.ROOT)
        .replaceAll("[^A-Z0-9]+", "_")
        .replaceAll("^_+|_+$", "");
  }

  private static String requireText(String value, String label) {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException(label + " is required.");
    }
    return value.trim();
  }

  private static String normalizeOptional(String value) {
    return value == null || value.isBlank() ? null : value.trim();
  }
}
