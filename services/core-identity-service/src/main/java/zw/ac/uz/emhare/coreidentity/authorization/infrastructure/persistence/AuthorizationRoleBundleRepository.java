package zw.ac.uz.emhare.coreidentity.authorization.infrastructure.persistence;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationRoleBundle;

/**
 * @author Tinashe K
 */
public interface AuthorizationRoleBundleRepository
    extends JpaRepository<AuthorizationRoleBundle, UUID> {
  Optional<AuthorizationRoleBundle> findByCode(String code);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select bundle from AuthorizationRoleBundle bundle where bundle.id = :bundleId")
  Optional<AuthorizationRoleBundle> lockById(@Param("bundleId") UUID bundleId);

  List<AuthorizationRoleBundle> findByDeletedAtIsNullOrderByNameAsc();
}
