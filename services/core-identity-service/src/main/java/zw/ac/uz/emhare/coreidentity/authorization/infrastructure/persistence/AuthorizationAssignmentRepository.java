package zw.ac.uz.emhare.coreidentity.authorization.infrastructure.persistence;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationAssignment;

/**
 * @author Tinashe K
 */
public interface AuthorizationAssignmentRepository
    extends JpaRepository<AuthorizationAssignment, UUID>, AuthorizationAssignmentGrantQuery {
  List<AuthorizationAssignment>
      findByPrincipalTypeAndPrincipalReferenceAndDeletedAtIsNullOrderByStartsAtDesc(
          zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationPrincipalType
              principalType,
          String principalReference);

  List<AuthorizationAssignment> findByRoleBundleIdAndDeletedAtIsNull(UUID roleBundleId);

  Optional<AuthorizationAssignment> findByIdAndDeletedAtIsNull(UUID id);
}
