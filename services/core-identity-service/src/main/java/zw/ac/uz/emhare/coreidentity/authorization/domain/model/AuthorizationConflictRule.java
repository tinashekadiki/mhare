package zw.ac.uz.emhare.coreidentity.authorization.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.envers.Audited;
import zw.ac.uz.emhare.common.persistence.AuditableEntity;

/** Segregation-of-duties warning or blocking rule. @author Tinashe K */
@Audited
@Entity
@SQLRestriction("deleted_at IS NULL")
@Table(
    name = "authorization_conflict_rules",
    uniqueConstraints =
        @UniqueConstraint(
            name = "uk_authorization_conflict_rule",
            columnNames = {"capability_a_code", "capability_b_code"}))
public class AuthorizationConflictRule extends AuditableEntity {

  @Column(name = "capability_a_code", nullable = false, length = 160)
  private String capabilityACode;

  @Column(name = "capability_b_code", nullable = false, length = 160)
  private String capabilityBCode;

  @Column(nullable = false, length = 20)
  private String severity;

  @Column(nullable = false, length = 1000)
  private String message;

  @Column(name = "is_blocking", nullable = false)
  private boolean blocking;

  protected AuthorizationConflictRule() {}

  public AuthorizationConflictRule(
      String capabilityACode,
      String capabilityBCode,
      String severity,
      String message,
      boolean blocking) {
    this.capabilityACode = requireText(capabilityACode, "First capability");
    this.capabilityBCode = requireText(capabilityBCode, "Second capability");
    this.severity = requireText(severity, "Conflict severity");
    this.message = requireText(message, "Conflict message");
    this.blocking = blocking;
  }

  public boolean matches(java.util.Set<String> capabilityCodes) {
    return capabilityCodes.contains(capabilityACode) && capabilityCodes.contains(capabilityBCode);
  }

  public String getCapabilityACode() {
    return capabilityACode;
  }

  public String getCapabilityBCode() {
    return capabilityBCode;
  }

  public String getSeverity() {
    return severity;
  }

  public String getMessage() {
    return message;
  }

  public boolean isBlocking() {
    return blocking;
  }

  private static String requireText(String value, String label) {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException(label + " is required.");
    }
    return value.trim();
  }
}
