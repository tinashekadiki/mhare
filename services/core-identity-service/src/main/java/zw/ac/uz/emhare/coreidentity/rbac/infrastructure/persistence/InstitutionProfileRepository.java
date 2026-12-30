package zw.ac.uz.emhare.coreidentity.rbac.infrastructure.persistence;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import zw.ac.uz.emhare.coreidentity.infrastructure.messaging.model.*;
import zw.ac.uz.emhare.coreidentity.provisioning.domain.model.*;
import zw.ac.uz.emhare.coreidentity.rbac.*;
import zw.ac.uz.emhare.coreidentity.rbac.domain.model.*;
import zw.ac.uz.emhare.coreidentity.rbac.domain.model.InstitutionProfile;
import zw.ac.uz.emhare.coreidentity.workflow.domain.model.*;

public interface InstitutionProfileRepository extends JpaRepository<InstitutionProfile, UUID> {
  Optional<InstitutionProfile> findFirstByDeletedAtIsNullOrderByCreatedAtAsc();

  @Query(
      value =
          """
SELECT
    (SELECT COUNT(*) FROM users WHERE deleted_at IS NULL) AS "userCount",
    (SELECT COUNT(*) FROM authorization_role_bundles WHERE deleted_at IS NULL AND status = 'PUBLISHED') AS "roleCount",
    (SELECT COUNT(*) FROM authorization_capabilities WHERE deleted_at IS NULL AND is_assignable) AS "permissionCount",
    (SELECT COUNT(*) FROM lookup_sets WHERE deleted_at IS NULL) AS "lookupSetCount"
""",
      nativeQuery = true)
  CoreStatisticsProjection loadCoreStatistics();

  interface CoreStatisticsProjection {
    long getUserCount();

    long getRoleCount();

    long getPermissionCount();

    long getLookupSetCount();
  }
}
