package zw.ac.uz.emhare.coreidentity.authorization.infrastructure.persistence;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationAssignment;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationAssignmentStatus;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationPrincipalType;

/**
 * @author Tinashe K
 */
public interface AuthorizationAssignmentRepository
    extends JpaRepository<AuthorizationAssignment, UUID>, AuthorizationAssignmentGrantQuery {
  boolean existsByPrincipalTypeAndPrincipalReferenceAndStatusInAndDeletedAtIsNull(
      AuthorizationPrincipalType principalType,
      String principalReference,
      List<AuthorizationAssignmentStatus> statuses);

  List<AuthorizationAssignment>
      findByPrincipalTypeAndPrincipalReferenceAndDeletedAtIsNullOrderByStartsAtDesc(
          AuthorizationPrincipalType principalType, String principalReference);

  List<AuthorizationAssignment> findByRoleBundleIdAndDeletedAtIsNull(UUID roleBundleId);

  Optional<AuthorizationAssignment> findByIdAndDeletedAtIsNull(UUID id);
}
