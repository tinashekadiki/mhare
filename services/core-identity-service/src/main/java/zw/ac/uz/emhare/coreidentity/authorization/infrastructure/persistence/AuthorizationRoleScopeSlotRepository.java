package zw.ac.uz.emhare.coreidentity.authorization.infrastructure.persistence;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import zw.ac.uz.emhare.coreidentity.authorization.domain.model.AuthorizationRoleScopeSlot;

/**
 * @author Tinashe K
 */
public interface AuthorizationRoleScopeSlotRepository
    extends JpaRepository<AuthorizationRoleScopeSlot, UUID> {
  List<AuthorizationRoleScopeSlot> findByRoleVersionIdAndDeletedAtIsNullOrderBySlotKeyAsc(
      UUID roleVersionId);
}
