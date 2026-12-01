package zw.ac.uz.emhare.coreidentity.authorization;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationRoleVersion;

/**
 * @author Tinashe K
 */
public record AuthorizationRoleVersionSummary(
    UUID id,
    int versionNumber,
    String status,
    String changeSummary,
    UUID submittedByUserId,
    Instant submittedAt,
    UUID approvedByUserId,
    Instant approvedAt,
    Instant publishedAt,
    String definitionChecksum,
    List<AuthorizationScopeSlotSummary> scopeSlots,
    List<AuthorizationCapabilityGrantSummary> grants) {
  static AuthorizationRoleVersionSummary from(
      AuthorizationRoleVersion version,
      List<AuthorizationScopeSlotSummary> scopeSlots,
      List<AuthorizationCapabilityGrantSummary> grants) {
    return new AuthorizationRoleVersionSummary(
        version.getId(),
        version.getVersionNumber(),
        version.getStatus().name(),
        version.getChangeSummary(),
        version.getSubmittedByUserId(),
        version.getSubmittedAt(),
        version.getApprovedByUserId(),
        version.getApprovedAt(),
        version.getPublishedAt(),
        version.getDefinitionChecksum(),
        List.copyOf(scopeSlots),
        List.copyOf(grants));
  }
}
