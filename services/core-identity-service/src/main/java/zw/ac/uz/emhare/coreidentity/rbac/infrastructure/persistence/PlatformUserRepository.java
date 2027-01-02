package zw.ac.uz.emhare.coreidentity.rbac.infrastructure.persistence;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import zw.ac.uz.emhare.coreidentity.infrastructure.messaging.model.*;
import zw.ac.uz.emhare.coreidentity.provisioning.domain.model.*;
import zw.ac.uz.emhare.coreidentity.rbac.*;
import zw.ac.uz.emhare.coreidentity.rbac.domain.model.*;
import zw.ac.uz.emhare.coreidentity.rbac.domain.model.PlatformUser;
import zw.ac.uz.emhare.coreidentity.workflow.domain.model.*;

public interface PlatformUserRepository extends JpaRepository<PlatformUser, UUID> {
  @Query(
      value =
          """
          SELECT hashtextextended(CAST(:keycloakUserId AS text), 0)
          FROM pg_advisory_xact_lock(hashtextextended(CAST(:keycloakUserId AS text), 0))
          """,
      nativeQuery = true)
  long acquireIdentitySynchronizationLock(@Param("keycloakUserId") UUID keycloakUserId);

  Optional<PlatformUser> findByKeycloakUserId(UUID keycloakUserId);

  @Query("select user from PlatformUser user where user.id in :ids or user.keycloakUserId in :ids")
  List<PlatformUser> findAuditActors(@Param("ids") Collection<UUID> ids);

  @Query(
      """
      select distinct access.studentNumber from StudentPortalAccessProvisioning access
      where access.user.id = :userId and access.status = 'PROVISIONED'
      """)
  Optional<String> provisionedStudentNumber(@Param("userId") UUID userId);

  Optional<PlatformUser> findByEmail(String email);
}
