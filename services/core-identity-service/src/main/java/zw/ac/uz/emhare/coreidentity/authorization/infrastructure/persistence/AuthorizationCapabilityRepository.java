package zw.ac.uz.emhare.coreidentity.authorization.infrastructure.persistence;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationCapability;

/**
 * @author Tinashe K
 */
public interface AuthorizationCapabilityRepository
    extends JpaRepository<AuthorizationCapability, UUID> {
  Optional<AuthorizationCapability> findByCode(String code);

  List<AuthorizationCapability> findByDeletedAtIsNullOrderByServiceCodeAscCodeAsc();

  List<AuthorizationCapability> findByServiceCodeAndDeletedAtIsNull(String serviceCode);
}
