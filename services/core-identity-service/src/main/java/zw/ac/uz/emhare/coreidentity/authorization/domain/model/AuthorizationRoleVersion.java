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
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.envers.Audited;
import zw.ac.uz.emhare.common.persistence.AuditableEntity;

/** Reviewable, immutable-after-publication role definition. @author Tinashe K */
@Audited
@Entity
@SQLRestriction("deleted_at IS NULL")
@Table(
    name = "authorization_role_versions",
    uniqueConstraints =
        @UniqueConstraint(
            name = "uk_authorization_role_versions_number",
            columnNames = {"role_bundle_id", "version_number"}))
public class AuthorizationRoleVersion extends AuditableEntity {

  @ManyToOne(fetch = FetchType.LAZY, optional = false)
  @JoinColumn(name = "role_bundle_id", nullable = false)
  private AuthorizationRoleBundle roleBundle;

  @Column(name = "version_number", nullable = false)
  private int versionNumber;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false, length = 30)
  private AuthorizationRoleVersionStatus status;

  @Column(name = "change_summary", nullable = false, length = 1000)
  private String changeSummary;

  @Column(name = "submitted_by_user_id")
  private UUID submittedByUserId;

  @Column(name = "submitted_at")
  private Instant submittedAt;

  @Column(name = "approved_by_user_id")
  private UUID approvedByUserId;

  @Column(name = "approved_at")
  private Instant approvedAt;

  @Column(name = "published_at")
  private Instant publishedAt;

  @Column(name = "definition_checksum", length = 128)
  private String definitionChecksum;

  protected AuthorizationRoleVersion() {}

  public AuthorizationRoleVersion(
      AuthorizationRoleBundle roleBundle, int versionNumber, String changeSummary) {
    if (roleBundle == null) {
      throw new IllegalArgumentException("Role bundle is required.");
    }
    if (versionNumber < 1) {
      throw new IllegalArgumentException("Role version number must be positive.");
    }
    this.roleBundle = roleBundle;
    this.versionNumber = versionNumber;
    this.changeSummary = requireText(changeSummary, "Change summary");
    this.status = AuthorizationRoleVersionStatus.DRAFT;
  }

  public void replaceDefinition(
      List<ScopeSlotDefinition> scopeSlots, List<CapabilityGrantDefinition> grants) {
    requireDraft();
    if (scopeSlots == null || scopeSlots.isEmpty()) {
      throw new IllegalArgumentException("At least one scope slot is required.");
    }
    if (grants == null || grants.isEmpty()) {
      throw new IllegalArgumentException("At least one capability grant is required.");
    }
    Set<String> slotKeys = new HashSet<>();
    for (ScopeSlotDefinition slot : scopeSlots) {
      if (!slotKeys.add(slot.slotKey())) {
        throw new IllegalArgumentException("Scope slot keys must be unique.");
      }
    }
    Set<String> grantKeys = new HashSet<>();
    for (CapabilityGrantDefinition grant : grants) {
      if (!slotKeys.contains(grant.scopeSlotKey())) {
        throw new IllegalArgumentException(
            "Capability " + grant.capabilityCode() + " references an unknown scope slot.");
      }
      if (!grantKeys.add(grant.capabilityCode() + ":" + grant.scopeSlotKey())) {
        throw new IllegalArgumentException("Capability grants must be unique per scope slot.");
      }
    }
  }

  public void submit(UUID makerId, Instant now) {
    requireDraft();
    if (makerId == null) {
      throw new IllegalArgumentException("Submitting administrator is required.");
    }
    submittedByUserId = makerId;
    submittedAt = now;
    status = AuthorizationRoleVersionStatus.PENDING_APPROVAL;
  }

  public void approve(UUID checkerId, Instant now) {
    approve(checkerId, now, false);
  }

  /** ADR-0023: with {@code selfApprovalAllowed}, the submitter may approve their own version. */
  public void approve(UUID checkerId, Instant now, boolean selfApprovalAllowed) {
    if (status != AuthorizationRoleVersionStatus.PENDING_APPROVAL) {
      throw new IllegalStateException("Only a pending role version can be approved.");
    }
    if (checkerId == null || (!selfApprovalAllowed && checkerId.equals(submittedByUserId))) {
      throw new IllegalStateException(
          "A different administrator must approve the submitted role version.");
    }
    approvedByUserId = checkerId;
    approvedAt = now;
    status = AuthorizationRoleVersionStatus.APPROVED;
  }

  public void reject(UUID checkerId, Instant now) {
    reject(checkerId, now, false);
  }

  public void reject(UUID checkerId, Instant now, boolean selfApprovalAllowed) {
    if (status != AuthorizationRoleVersionStatus.PENDING_APPROVAL) {
      throw new IllegalStateException("Only a pending role version can be rejected.");
    }
    if (checkerId == null || (!selfApprovalAllowed && checkerId.equals(submittedByUserId))) {
      throw new IllegalStateException(
          "A different administrator must decide the submitted role version.");
    }
    approvedByUserId = checkerId;
    approvedAt = now;
    status = AuthorizationRoleVersionStatus.REJECTED;
  }

  public void publish(Instant now, String checksum) {
    if (status != AuthorizationRoleVersionStatus.APPROVED) {
      throw new IllegalStateException("Only an approved role version can be published.");
    }
    definitionChecksum = requireText(checksum, "Definition checksum");
    publishedAt = now;
    status = AuthorizationRoleVersionStatus.PUBLISHED;
  }

  public void supersede() {
    if (status != AuthorizationRoleVersionStatus.PUBLISHED) {
      throw new IllegalStateException("Only a published role version can be superseded.");
    }
    status = AuthorizationRoleVersionStatus.SUPERSEDED;
  }

  public boolean isPublished() {
    return status == AuthorizationRoleVersionStatus.PUBLISHED;
  }

  public AuthorizationRoleBundle getRoleBundle() {
    return roleBundle;
  }

  public int getVersionNumber() {
    return versionNumber;
  }

  public AuthorizationRoleVersionStatus getStatus() {
    return status;
  }

  public String getChangeSummary() {
    return changeSummary;
  }

  public UUID getSubmittedByUserId() {
    return submittedByUserId;
  }

  public Instant getSubmittedAt() {
    return submittedAt;
  }

  public UUID getApprovedByUserId() {
    return approvedByUserId;
  }

  public Instant getApprovedAt() {
    return approvedAt;
  }

  public Instant getPublishedAt() {
    return publishedAt;
  }

  public String getDefinitionChecksum() {
    return definitionChecksum;
  }

  private void requireDraft() {
    if (status != AuthorizationRoleVersionStatus.DRAFT) {
      throw new IllegalStateException("A submitted or published role version is immutable.");
    }
  }

  private static String requireText(String value, String label) {
    if (value == null || value.isBlank()) {
      throw new IllegalArgumentException(label + " is required.");
    }
    return value.trim();
  }

  public record ScopeSlotDefinition(
      String slotKey, AuthorizationScopeType scopeType, boolean required, String description) {
    public ScopeSlotDefinition {
      slotKey = requireText(slotKey, "Scope slot key");
      if (scopeType == null) {
        throw new IllegalArgumentException("Scope type is required.");
      }
    }
  }

  public record CapabilityGrantDefinition(String capabilityCode, String scopeSlotKey) {
    public CapabilityGrantDefinition {
      capabilityCode = requireText(capabilityCode, "Capability code");
      scopeSlotKey = requireText(scopeSlotKey, "Scope slot key");
    }
  }
}
