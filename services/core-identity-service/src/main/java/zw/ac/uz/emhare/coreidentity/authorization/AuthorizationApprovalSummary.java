package zw.ac.uz.emhare.coreidentity.authorization;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationApprovalRequest;

/**
 * @author Tinashe K
 */
public record AuthorizationApprovalSummary(
    UUID id,
    String targetType,
    UUID targetId,
    String actionCode,
    String status,
    UUID requestedByUserId,
    Instant requestedAt,
    UUID decidedByUserId,
    String decisionComment,
    Map<String, Object> requestSnapshot) {
  static AuthorizationApprovalSummary from(AuthorizationApprovalRequest request) {
    var details = new LinkedHashMap<>(request.getRequestSnapshot());
    details.remove("originalVersions");
    details.remove("assignmentVersion");
    return new AuthorizationApprovalSummary(
        request.getId(),
        request.getTargetType(),
        request.getTargetId(),
        request.getActionCode(),
        request.getStatus().name(),
        request.getRequestedByUserId(),
        request.getRequestedAt(),
        request.getDecidedByUserId(),
        request.getDecisionComment(),
        details);
  }
}
