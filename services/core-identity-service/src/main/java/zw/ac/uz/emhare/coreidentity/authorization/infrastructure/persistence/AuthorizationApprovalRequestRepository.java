package zw.ac.uz.emhare.coreidentity.authorization.infrastructure.persistence;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationApprovalRequest;

/**
 * @author Tinashe K
 */
public interface AuthorizationApprovalRequestRepository
    extends JpaRepository<AuthorizationApprovalRequest, UUID> {
  boolean existsByTargetIdAndStatus(UUID targetId, AuthorizationApprovalRequest.Status status);

  List<AuthorizationApprovalRequest> findByStatusAndDeletedAtIsNullOrderByRequestedAtAsc(
      AuthorizationApprovalRequest.Status status);
}
