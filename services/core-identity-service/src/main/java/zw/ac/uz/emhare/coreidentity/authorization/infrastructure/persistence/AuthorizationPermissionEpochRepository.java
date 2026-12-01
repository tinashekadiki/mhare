package zw.ac.uz.emhare.coreidentity.authorization.infrastructure.persistence;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationPermissionEpoch;

/**
 * @author Tinashe K
 */
public interface AuthorizationPermissionEpochRepository
    extends JpaRepository<AuthorizationPermissionEpoch, UUID> {
  Optional<AuthorizationPermissionEpoch> findByPrincipalTypeAndPrincipalReference(
      String principalType, String principalReference);

  default long findEpoch(String principalType, String principalReference) {
    return findByPrincipalTypeAndPrincipalReference(principalType, principalReference)
        .map(AuthorizationPermissionEpoch::getPermissionEpoch)
        .orElse(0L);
  }
}
