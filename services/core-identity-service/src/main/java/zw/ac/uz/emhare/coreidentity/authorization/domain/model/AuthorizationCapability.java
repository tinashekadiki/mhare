package zw.ac.uz.emhare.coreidentity.authorization.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.envers.Audited;
import org.hibernate.type.SqlTypes;
import zw.ac.uz.emhare.common.persistence.AuditableEntity;

/** Code-owned semantic capability aggregated by Core Identity. @author Tinashe K */
@Audited
@Entity
@SQLRestriction("deleted_at IS NULL")
@Table(
    name = "authorization_capabilities",
    uniqueConstraints =
        @UniqueConstraint(name = "uk_authorization_capabilities_code", columnNames = "code"))
public class AuthorizationCapability extends AuditableEntity {

  @Column(nullable = false, length = 160)
  private String code;

  @Column(name = "service_code", nullable = false, length = 80)
  private String serviceCode;

  @Column(nullable = false, length = 180)
  private String name;

  @Column(nullable = false, length = 1000)
  private String description;

  @Enumerated(EnumType.STRING)
  @Column(name = "risk_level", nullable = false, length = 20)
  private AuthorizationRiskLevel riskLevel;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "allowed_scope_types", nullable = false, columnDefinition = "jsonb")
  private Set<String> allowedScopeTypes;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(name = "permission_groups", nullable = false, columnDefinition = "jsonb")
  private List<AuthorizationPermissionGroup> permissionGroups = new ArrayList<>();

  @Column(name = "manifest_version", nullable = false, length = 80)
  private String manifestVersion;

  @Column(name = "is_assignable", nullable = false)
  private boolean assignable;

  @Column(name = "registered_at", nullable = false)
  private Instant registeredAt;

  protected AuthorizationCapability() {}

  public AuthorizationCapability(
      String code,
      String serviceCode,
      String name,
      String description,
      AuthorizationRiskLevel riskLevel,
      Set<AuthorizationScopeType> allowedScopeTypes,
      String manifestVersion,
      Instant registeredAt) {
    this.code = normalizeCode(code);
    refresh(
        serviceCode,
        name,
        description,
        riskLevel,
        allowedScopeTypes,
        manifestVersion,
        true,
        registeredAt);
  }

  public void refresh(
      String newServiceCode,
      String newName,
      String newDescription,
      AuthorizationRiskLevel newRiskLevel,
      Set<AuthorizationScopeType> newAllowedScopeTypes,
      String newManifestVersion,
      boolean newAssignable,
      Instant now) {
    serviceCode = normalizeCode(newServiceCode);
    name = requireText(newName, "Capability name");
    description = requireText(newDescription, "Capability description");
    if (newRiskLevel == null) {
      throw new IllegalArgumentException("Capability risk level is required.");
    }
    if (newAllowedScopeTypes == null || newAllowedScopeTypes.isEmpty()) {
      throw new IllegalArgumentException("At least one allowed scope type is required.");
    }
    riskLevel = newRiskLevel;
    allowedScopeTypes = new LinkedHashSet<>();
    newAllowedScopeTypes.forEach(scopeType -> allowedScopeTypes.add(scopeType.name()));
    manifestVersion = requireText(newManifestVersion, "Capability manifest version");
    assignable = newAssignable;
    registeredAt = now;
  }

  /** Replaces the controller groups the capability is assigned from, sorted by code. */
  public void assignGroups(List<AuthorizationPermissionGroup> groups) {
    List<AuthorizationPermissionGroup> sorted =
        new ArrayList<>(new LinkedHashSet<>(groups == null ? List.of() : groups));
    sorted.sort(Comparator.comparing(AuthorizationPermissionGroup::code));
    permissionGroups = sorted;
  }

  public List<AuthorizationPermissionGroup> getPermissionGroups() {
    return permissionGroups == null ? List.of() : List.copyOf(permissionGroups);
  }

  public boolean allows(AuthorizationScopeType scopeType) {
    return scopeType != null && allowedScopeTypes.contains(scopeType.name());
  }

  public String getCode() {
    return code;
  }

  public String getServiceCode() {
    return serviceCode;
  }

  public String getName() {
    return name;
  }

  public String getDescription() {
    return description;
  }

  public AuthorizationRiskLevel getRiskLevel() {
    return riskLevel;
  }

  public Set<String> getAllowedScopeTypes() {
    return Set.copyOf(allowedScopeTypes);
  }

  public String getManifestVersion() {
    return manifestVersion;
  }

  public boolean isAssignable() {
    return assignable;
  }

  public Instant getRegisteredAt() {
    return registeredAt;
  }

  private static String normalizeCode(String value) {
    return requireText(value, "Code").trim().toUpperCase(Locale.ROOT).replace('-', '_');
  }

  private static String requireText(String value, String label) {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException(label + " is required.");
    }
    return value.trim();
  }
}
