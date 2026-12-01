package zw.ac.uz.emhare.coreidentity.authorization.infrastructure.persistence;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationRoleVersion;

/**
 * @author Tinashe K
 */
public interface AuthorizationRoleVersionRepository
    extends JpaRepository<AuthorizationRoleVersion, UUID> {
  List<AuthorizationRoleVersion> findByRoleBundleIdAndDeletedAtIsNullOrderByVersionNumberDesc(
      UUID roleBundleId);

  Optional<AuthorizationRoleVersion>
      findFirstByRoleBundleIdAndDeletedAtIsNullOrderByVersionNumberDesc(UUID roleBundleId);
}
