package zw.ac.uz.emhare.coreidentity.authorization;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationAssignment;

/**
 * @author Tinashe K
 */
public record AuthorizationAssignmentSummary(
    UUID id,
    String principalType,
    String principalReference,
    UUID roleBundleId,
    String roleCode,
    String roleName,
    UUID roleVersionId,
    String versionPolicy,
    Map<String, String> scopeBindings,
    Instant startsAt,
    Instant endsAt,
    String status,
    UUID requestedByUserId,
    UUID approvedByUserId) {
  static AuthorizationAssignmentSummary from(AuthorizationAssignment assignment) {
    return new AuthorizationAssignmentSummary(
        assignment.getId(),
        assignment.getPrincipalType().name(),
        assignment.getPrincipalReference(),
        assignment.getRoleBundle().getId(),
        assignment.getRoleBundle().getCode(),
        assignment.getRoleBundle().getName(),
        assignment.getRoleVersion() == null ? null : assignment.getRoleVersion().getId(),
        assignment.getVersionPolicy().name(),
        assignment.getScopeBindings(),
        assignment.getStartsAt(),
        assignment.getEndsAt(),
        assignment.getStatus().name(),
        assignment.getRequestedByUserId(),
        assignment.getApprovedByUserId());
  }
}
